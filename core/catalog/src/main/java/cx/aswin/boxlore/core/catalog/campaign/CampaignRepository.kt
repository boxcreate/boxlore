package cx.aswin.boxlore.core.catalog.campaign

import java.util.concurrent.TimeUnit
import kotlin.random.Random
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * One [CampaignSpot]'s campaign: what its flag offered, its files, and the [activeCampaign] shown
 * from one presentation boundary to the next. State survives process death in [CampaignStore], so
 * the first boundary of a launch shows what the last launch armed, before flags load.
 *
 * - [onFlagsLoaded] learns, withdraws or rejects ([CampaignLifecycle.learn]); it never changes what is
 *   on screen.
 * - [runPendingWork] downloads, checks and arms after startup; the caller runs it after the startup
 *   gate. Nothing downloads or arms without an [artDecoder].
 * - Boundaries ([onActivityCreated], [onAppStarted] after [AWAY_BOUNDARY_MS], [applyNow]) are the
 *   only moments [activeCampaign] changes. Each one is also a new [boundaries] value, even when it
 *   keeps the same campaign.
 * - [presence] says where the hero is and whether the pill shows, from the listener's state kept by
 *   campaign id ([CampaignListener]): it changes at boundaries and at once after a × ([close]).
 *
 * Every call is suspending and serialized; call it off the main thread.
 */
// The repository takes each seam its tests replace, and each Home action is one serialized entry point.
@Suppress("LongParameterList", "TooManyFunctions")
class CampaignRepository(
    private val store: CampaignStore,
    private val files: CampaignAssetStore,
    private val source: CampaignAssetSource,
    private val artDecoder: CampaignArtDecoder?,
    private val webViewProbe: CampaignWebViewProbe,
    private val events: CampaignEvents,
    private val versionCode: Int,
    private val languageTag: () -> String?,
    private val clock: () -> Long = System::currentTimeMillis,
    private val random: Random = Random.Default,
) {
    private val mutex = Mutex()
    private var loaded: CampaignState? = null
    private var stoppedAtMs: Long? = null
    private var skipDelay = false
    private val active = MutableStateFlow<ActiveCampaign?>(null)
    private val shownPresence = MutableStateFlow<CampaignPresence?>(null)
    private val boundary = MutableStateFlow(CampaignBoundary(0, null))

    /** The record behind [activeCampaign]; its spec holds the hero's rules. */
    private var activeRecord: CampaignRecord? = null

    /** The boundary whose session already counted toward the hero's `maxSessions`. */
    private var heroCountedAt = 0

    /**
     * Per element, the active campaign's id and its listener state before that element's last ×, until
     * its Undo or the next boundary. Each × has its own snackbar, so each keeps its own Undo.
     */
    private var undo: Map<CampaignSurface, Pair<String, CampaignListener>> = emptyMap()
    private val preparer = CampaignPreparer(files, source, webViewProbe, events, random, clock, ::save)

    /** The campaign shown since the last presentation boundary; null shows the normal wordmark and hero. */
    val activeCampaign: StateFlow<ActiveCampaign?> = active.asStateFlow()

    /**
     * Where [activeCampaign]'s hero is and whether its pill shows; null without a campaign. Set with
     * each boundary, and at once by [close] and [undoClose].
     */
    val presence: StateFlow<CampaignPresence?> = shownPresence.asStateFlow()

    /** The latest presentation boundary of this process; number 0 until the first one. */
    val boundaries: StateFlow<CampaignBoundary> = boundary.asStateFlow()

    /**
     * [activeCampaign], from this process's first presentation boundary on. Before that boundary
     * [activeCampaign] is null whatever the last launch armed, so a route restored after process
     * death takes its first value from here instead.
     */
    val presentedCampaign: Flow<ActiveCampaign?> = boundary.filter { it.number > 0 }.map { active.value }

    /** Applies one flag read; see [CampaignFlagRead.interpret]. */
    suspend fun onFlagsLoaded(read: CampaignFlagRead) {
        mutex.withLock {
            val change = CampaignLifecycle.learn(state(), read, clock()) { record -> canRearm(record) }
            // Reported only once saved: an unsaved change is learned again, and reported, on the next read.
            if (save(change.state)) change.report?.let { events.rejected(change.reportFor?.id, change.reportFor?.rev, it.reason) }
        }
    }

    /**
     * `MainActivity` was created: a boundary when it starts without saved state, or as the first
     * Activity of this process.
     */
    suspend fun onActivityCreated(restoredState: Boolean) {
        mutex.withLock { if (!restoredState || boundary.value.number == 0) present() }
    }

    /** The app went to the background. */
    suspend fun onAppStopped() {
        mutex.withLock { stoppedAtMs = clock() }
    }

    /** The app came back; a boundary after [AWAY_BOUNDARY_MS] or more away. */
    suspend fun onAppStarted() {
        mutex.withLock {
            val away = stoppedAtMs?.let { clock() - it }
            stoppedAtMs = null
            if (away != null && away >= AWAY_BOUNDARY_MS) present()
        }
    }

    /** Debug builds: skip the download delay, finish pending work and apply a boundary now. */
    suspend fun applyNow() {
        mutex.withLock { skipDelay = true }
        runPendingWork()
        mutex.withLock { present() }
    }

    /** A page-side signal for the spec with [digest]; it shows at the next boundary. */
    suspend fun onPageSignal(digest: String, signal: CampaignPageSignal) {
        mutex.withLock { save(CampaignLifecycle.pageSignal(state(), digest, signal, clock())) }
    }

    /**
     * Marks [entry] of the active campaign as shown. Returns that campaign's key only the first time
     * per id, rev and entry (null otherwise), so the caller reports the same campaign it marked even
     * when a boundary changes the active one meanwhile.
     */
    suspend fun markShown(entry: CampaignEntry): CampaignSpecKey? =
        mutex.withLock {
            val key = active.value?.key ?: return@withLock null
            val mark = "${key.id}|${key.rev}|${entry.wire}"
            val state = state()
            if (mark in state.shown) return@withLock null
            // Reported only once the mark is kept, so a failed save never sends the event twice.
            key.takeIf { save(state.copy(shown = state.shown + mark)) }
        }

    /**
     * The active campaign's tap hint: [CampaignHint.SHOWING] counts one showing and returns true
     * while fewer than [HINT_LIMIT] were shown for its digest; [CampaignHint.TAPPED] uses up the rest
     * (the listener found the logo) and returns false.
     */
    suspend fun noteHint(event: CampaignHint): Boolean =
        mutex.withLock {
            val digest = active.value?.key?.digest ?: return@withLock false
            val state = state()
            val count = state.hintsShown[digest] ?: 0
            val next = if (event == CampaignHint.TAPPED) HINT_LIMIT else count + 1
            if (count >= HINT_LIMIT) return@withLock false
            save(state.copy(hintsShown = state.hintsShown + (digest to next)))
            event == CampaignHint.SHOWING
        }

    /**
     * The hero of [key], shown at boundary number [boundary], was the main card on screen. Counts this
     * session toward its `maxSessions` once; returns [key] only for the count that first reaches it
     * (the cap applies from the next boundary). Nothing counts when a boundary came meanwhile (another
     * campaign, or a new session of this one, is on screen now) or the count can't be saved.
     */
    suspend fun noteHeroSeen(key: CampaignSpecKey, boundary: Int): CampaignSpecKey? =
        mutex.withLock {
            val record = presented(key, boundary) ?: return@withLock null
            if (boundary == heroCountedAt || shownPresence.value?.heroShown != true) return@withLock null
            val seen = CampaignListenerRules.seen(record.spec, listenerOf(record))
            if (!saveListener(record.key, seen.listener)) return@withLock null
            heroCountedAt = boundary
            record.key.takeIf { seen.capped }
        }

    /**
     * The page of [key] was opened (from any entry); its hero's `afterOpen` applies from the next
     * boundary. Marks that campaign even when a boundary brought another one meanwhile.
     */
    suspend fun markOpened(key: CampaignSpecKey) {
        mutex.withLock {
            val listener = state().listeners[key.id] ?: CampaignListener()
            if (!listener.opened) saveListener(key, listener.copy(opened = true))
        }
    }

    /**
     * [surface]'s × on [key], shown at boundary number [boundary], applied at once: the hero goes where
     * its `onClose` says, the pill hides for good. Returns the campaign it closed and where the element
     * went (the pill's is [CampaignHeroOutcome.HIDE]), or null when it isn't showing, the × changes
     * nothing, a boundary came since the tap, or the change can't be saved (nothing moves then).
     * [undoClose] with the same [surface] reverses it.
     */
    suspend fun close(surface: CampaignSurface, key: CampaignSpecKey, boundary: Int): CampaignClosed? =
        mutex.withLock {
            val record = presented(key, boundary) ?: return@withLock null
            val before = listenerOf(record)
            val after = CampaignListenerRules.close(record.spec, before, surface) ?: return@withLock null
            if (!saveListener(record.key, after)) return@withLock null
            undo = undo + (surface to (record.key.id to before))
            shownPresence.value = CampaignListenerRules.presence(record.key, record.spec, after)
            CampaignClosed(record.key, if (surface == CampaignSurface.HERO) after.hero else CampaignHeroOutcome.HIDE)
        }

    /**
     * Reverses [surface]'s last [close] of this boundary, and only what that × changed, so the other
     * element's × stands. Returns the campaign it restored, or null when there is none, or when the
     * reversal can't be saved (its Undo stays for another try).
     */
    suspend fun undoClose(surface: CampaignSurface): CampaignSpecKey? =
        mutex.withLock {
            val record = activeRecord ?: return@withLock null
            val before = undo[surface]?.takeIf { it.first == record.key.id }?.second ?: return@withLock null
            val current = listenerOf(record)
            val restored = when (surface) {
                CampaignSurface.HERO -> current.copy(hero = before.hero)
                CampaignSurface.PILL -> current.copy(pillHidden = before.pillHidden)
            }
            if (!saveListener(record.key, restored)) return@withLock null
            undo = undo - surface
            shownPresence.value = CampaignListenerRules.presence(record.key, record.spec, restored)
            record.key
        }

    /** The stored state, for the Debug tab. */
    suspend fun snapshot(): CampaignState = mutex.withLock { state() }

    /**
     * Downloads, checks and arms the newest pending spec, and re-probes the armed one when the web view
     * changed. Returns how long to wait before calling again in this process, or null when there is
     * nothing to do until the next flag load or launch.
     */
    suspend fun runPendingWork(): Long? =
        mutex.withLock {
            val now = clock()
            var state = CampaignLifecycle.prune(state(), now, activeRecord?.key?.id)
            if (state != state()) save(state)
            // The campaign on screen keeps its files until the next boundary, even when superseded.
            val onScreen = active.value?.files.orEmpty().map { it.name.substringBefore('.') }
            files.retainOnly(CampaignLifecycle.keptHashes(state) + onScreen)
            // Clean-up runs on every build; preparing needs the art decoder.
            val decoder = artDecoder ?: return@withLock null
            preparer.reprobeArmed(state)?.let { state = it }
            val pending = state.records.lastOrNull { it.status == CampaignStatus.PENDING && now < it.spec.endsAtMs }
            pending?.let { preparer.prepare(state, it, decoder, now, skipDelay) }
        }

    /**
     * Sets [activeCampaign] from the stored state; the only place it changes. The hero's rules whose
     * facts were met since the last boundary (an open, the session cap) apply here.
     */
    private fun present() {
        val record = state().armed?.takeIf { CampaignLifecycle.showable(it, clock(), versionCode) }
        val campaign = record?.let { ActiveCampaign.from(it, languageTag(), files::fileFor) }
        val shown = record?.takeIf { campaign != null }
        activeRecord = shown
        undo = emptyMap()
        shownPresence.value =
            shown?.let { current ->
                val listener = CampaignListenerRules.atBoundary(current.spec, listenerOf(current))
                // A failed save shows the same: the next boundary works this out again from the stored facts.
                if (listener != state().listeners[current.key.id]) saveListener(current.key, listener)
                CampaignListenerRules.presence(current.key, current.spec, listener)
            }
        active.value = campaign
        boundary.value = CampaignBoundary(boundary.value.number + 1, campaign)
    }

    /** The campaign on screen when it is still [key] at boundary number [boundary]; null once a boundary came since. */
    private fun presented(key: CampaignSpecKey, boundary: Int): CampaignRecord? =
        activeRecord?.takeIf { it.key == key && this.boundary.value.number == boundary }

    private fun listenerOf(record: CampaignRecord): CampaignListener = state().listeners[record.key.id] ?: CampaignListener()

    /** Saves [listener] for [key]'s campaign; false when the write failed and the last saved state stays current. */
    private fun saveListener(key: CampaignSpecKey, listener: CampaignListener): Boolean {
        val state = state()
        return save(state.copy(listeners = state.listeners + (key.id to listener)))
    }

    /** A withdrawn spec re-arms with no download when its files and checks are still good. */
    private fun canRearm(record: CampaignRecord): Boolean =
        record.art != null && record.art != CampaignArtCheck.BROKEN && record.pageCanOpen && record.spec.assets.all(files::has)

    private fun state(): CampaignState = loaded ?: store.read().also { loaded = it }

    /** Saves [state] and makes it current; false when the write failed and the last saved state stays current. */
    private fun save(state: CampaignState): Boolean {
        val written = store.write(state)
        if (written) loaded = state
        return written
    }

    companion object {
        /** A return after this long in the background is a presentation boundary. */
        val AWAY_BOUNDARY_MS: Long = TimeUnit.MINUTES.toMillis(30)

        /** The logo's tap hint shows at most this many times per campaign digest. */
        const val HINT_LIMIT: Int = 2
    }
}

/**
 * One presentation boundary: its [number] in this process and the [campaign] it shows. A boundary
 * that keeps the same campaign is still a new value, so entries get their next chance to show.
 */
data class CampaignBoundary(val number: Int, val campaign: ActiveCampaign?)

/** What happened to the logo's tap hint; see [CampaignRepository.noteHint]. */
enum class CampaignHint { SHOWING, TAPPED }
