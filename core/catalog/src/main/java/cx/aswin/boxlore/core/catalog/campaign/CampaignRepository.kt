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
 * The phone's campaign: what the `campaign` flag offered, its files, and the [activeCampaign] shown
 * from one presentation boundary to the next. State survives process death in [CampaignStore], so
 * the first boundary of a launch shows what the last launch armed, before flags load.
 *
 * - [onFlagsLoaded] learns, withdraws or rejects ([CampaignLifecycle.learn]); it never changes what is
 *   on screen.
 * - [runPendingWork] downloads, checks and arms after startup; the caller runs it after the startup
 *   gate. Nothing downloads or arms without an [artDecoder].
 * - Boundaries ([onActivityCreated], [onAppStarted] after [AWAY_BOUNDARY_MS], [applyNow]) are the
 *   only moments [activeCampaign] changes.
 *
 * Every call is suspending and serialized; call it off the main thread.
 */
@Suppress("LongParameterList") // The repository takes each seam its tests replace.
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
    private var boundaries = 0
    private var stoppedAtMs: Long? = null
    private var skipDelay = false
    private val active = MutableStateFlow<ActiveCampaign?>(null)
    private val presented = MutableStateFlow(false)
    private val preparer = CampaignPreparer(files, source, webViewProbe, events, random, clock, ::save)

    /** The campaign shown since the last presentation boundary; null shows the normal wordmark and hero. */
    val activeCampaign: StateFlow<ActiveCampaign?> = active.asStateFlow()

    /**
     * [activeCampaign], from this process's first presentation boundary on. Before that boundary
     * [activeCampaign] is null whatever the last launch armed, so a route restored after process
     * death takes its first value from here instead.
     */
    val presentedCampaign: Flow<ActiveCampaign?> = presented.filter { it }.map { active.value }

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
        mutex.withLock { if (!restoredState || boundaries == 0) present() }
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

    /** Marks [entry] of the active campaign as shown; true only the first time per id, rev and entry. */
    suspend fun markShown(entry: CampaignEntry): Boolean =
        mutex.withLock {
            val key = active.value?.key ?: return@withLock false
            val mark = "${key.id}|${key.rev}|${entry.wire}"
            val state = state()
            if (mark in state.shown) return@withLock false
            save(state.copy(shown = state.shown + mark))
            true
        }

    /** Counts one tap-hint showing for the active campaign's digest and returns the new count. */
    suspend fun noteHintShown(): Int =
        mutex.withLock {
            val digest = active.value?.key?.digest ?: return@withLock 0
            val state = state()
            val count = (state.hintsShown[digest] ?: 0) + 1
            save(state.copy(hintsShown = state.hintsShown + (digest to count)))
            count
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
            var state = CampaignLifecycle.prune(state(), now)
            save(state)
            // The campaign on screen keeps its files until the next boundary, even when superseded.
            val onScreen = active.value?.files.orEmpty().map { it.name.substringBefore('.') }
            files.retainOnly(CampaignLifecycle.keptHashes(state) + onScreen)
            // Clean-up runs on every build; preparing needs the art decoder.
            val decoder = artDecoder ?: return@withLock null
            preparer.reprobeArmed(state)?.let { state = it }
            val pending = state.records.lastOrNull { it.status == CampaignStatus.PENDING && now < it.spec.endsAtMs }
            pending?.let { preparer.prepare(state, it, decoder, now, skipDelay) }
        }

    /** Sets [activeCampaign] from the stored state; the only place it changes. */
    private fun present() {
        boundaries++
        val record = state().armed?.takeIf { CampaignLifecycle.showable(it, clock(), versionCode) }
        active.value = record?.let { ActiveCampaign.from(it, languageTag(), files::fileFor) }
        presented.value = true
    }

    /** A withdrawn spec re-arms with no download when its files and checks are still good. */
    private fun canRearm(record: CampaignRecord): Boolean =
        record.art != null && record.art != CampaignArtCheck.BROKEN && record.probe?.passed == true && record.spec.assets.all(files::has)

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
    }
}
