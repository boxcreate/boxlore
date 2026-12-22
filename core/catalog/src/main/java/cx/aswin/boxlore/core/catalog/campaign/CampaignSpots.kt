package cx.aswin.boxlore.core.catalog.campaign

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * A PostHog [flag] that can put a campaign on Home, each with its own payload, dates, page and stored
 * state. [ALL] fills whichever entries its payload lists; the others fill one place each, ahead of it.
 * [flag] also names the state folder under `noBackupFilesDir`; never rename.
 */
enum class CampaignSpot(val flag: String) {
    ALL(CampaignFlagRead.FLAG),
    LOGO("campaign_logo"),
    HERO("campaign_hero"),
    STRIP("campaign_strip"),
}

/** One campaign as Home shows it: where its hero is and whether its pill shows, and the boundary of its own repository it came with. */
data class ShownCampaign(val campaign: ActiveCampaign, val presence: CampaignPresence, val boundary: Int)

/**
 * What Home shows in each place since presentation boundary [number] (0 until the first): at most one
 * [logo] and one [hero], and every pill in [strips], in the order they sit in the row.
 */
data class CampaignLineup(
    val number: Int = 0,
    val logo: ShownCampaign? = null,
    val hero: ShownCampaign? = null,
    val strips: List<ShownCampaign> = emptyList(),
)

/**
 * The phone's campaigns, one [CampaignRepository] per [CampaignSpot], as one [lineup]. A boundary
 * reaches every repository before the lineup changes, so Home never sees half of one. Who fills the
 * logo and the hero is settled at the boundary: a × empties its place until the next one, and never
 * brings another campaign forward.
 *
 * Every call is suspending and serialized, except [runPendingWork], which may download; call them off
 * the main thread. Calls about a campaign name it by key, and do nothing once it has left.
 */
@Suppress("TooManyFunctions") // Each Home action is one entry point, as on the repository.
class CampaignSpots(private val repositories: Map<CampaignSpot, CampaignRepository>) {
    private val mutex = Mutex()
    private val shown = MutableStateFlow(CampaignLineup())
    private var logoFrom: CampaignRepository? = null
    private var heroFrom: CampaignRepository? = null

    val lineup: StateFlow<CampaignLineup> = shown.asStateFlow()

    /** Applies one read of [spot]'s flag; what is on screen stays until the next boundary. */
    suspend fun onFlagsLoaded(spot: CampaignSpot, read: CampaignFlagRead) {
        repositories[spot]?.onFlagsLoaded(read)
    }

    /** See [CampaignRepository.onActivityCreated]. */
    suspend fun onActivityCreated(restoredState: Boolean) = atBoundary { it.onActivityCreated(restoredState) }

    /** See [CampaignRepository.onAppStarted]. */
    suspend fun onAppStarted() = atBoundary { it.onAppStarted() }

    suspend fun onAppStopped() = repositories.values.forEach { it.onAppStopped() }

    /** Debug builds: finish every spot's pending work and apply a boundary now. */
    suspend fun applyNow() = atBoundary { it.applyNow() }

    /** Runs each spot's [CampaignRepository.runPendingWork] in turn; the shortest wait any of them asks for. */
    suspend fun runPendingWork(): Long? = repositories.values.mapNotNull { it.runPendingWork() }.minOrNull()

    /** See [CampaignRepository.onPageSignal]; only a spot that knows [digest] changes. */
    suspend fun onPageSignal(digest: String, signal: CampaignPageSignal) = repositories.values.forEach { it.onPageSignal(digest, signal) }

    /** True the first time [entry] of [key] is shown at this id and rev; false once it left Home. */
    suspend fun markShown(entry: CampaignEntry, key: CampaignSpecKey): Boolean = mutex.withLock { owner(key)?.markShown(entry) != null }

    /** See [CampaignRepository.noteHint]. */
    suspend fun noteHint(event: CampaignHint, key: CampaignSpecKey): Boolean = mutex.withLock { owner(key)?.noteHint(event) == true }

    /** See [CampaignRepository.noteHeroSeen]; [boundary] is [ShownCampaign.boundary]. */
    suspend fun noteHeroSeen(key: CampaignSpecKey, boundary: Int): CampaignSpecKey? = mutex.withLock { owner(key, boundary)?.noteHeroSeen(key, boundary) }

    /** See [CampaignRepository.markOpened]; a campaign that left Home meanwhile is marked where it is stored. */
    suspend fun markOpened(key: CampaignSpecKey) =
        mutex.withLock {
            val home = owner(key) ?: repositories.values.firstOrNull { repository -> repository.snapshot().records.any { it.key == key } }
            (home ?: repositories.values.first()).markOpened(key)
        }

    /**
     * See [CampaignRepository.close]; [boundary] is [ShownCampaign.boundary]. A campaign two flags carry
     * closes in both, or its copy would take the place it left.
     */
    suspend fun close(surface: CampaignSurface, key: CampaignSpecKey, boundary: Int): CampaignClosed? =
        mutex.withLock {
            val owner = owner(key, boundary)
            val closed = owner?.close(surface, key, boundary) ?: return@withLock null
            copies(key).filter { it !== owner }.forEach { copy ->
                copy.activeCampaign.value?.let { copy.close(surface, it.key, copy.boundaries.value.number) }
            }
            refresh()
            closed
        }

    /** Reverses [surface]'s last × on [key], in every flag that carries it; see [CampaignRepository.undoClose]. */
    suspend fun undoClose(surface: CampaignSurface, key: CampaignSpecKey): CampaignSpecKey? =
        mutex.withLock { copies(key).mapNotNull { it.undoClose(surface) }.firstOrNull()?.also { refresh() } }

    /** Where [key]'s hero is and whether its pill shows; null once it left Home. */
    fun presenceOf(key: CampaignSpecKey): CampaignPresence? = owner(key)?.presence?.value

    /**
     * The campaign with [id] since the last boundary, waiting for this process's first one: a route
     * restored after process death opens before any campaign is on Home.
     */
    suspend fun presentedCampaign(id: String): ActiveCampaign? {
        lineup.first { it.number > 0 }
        return active().firstOrNull { it.key.id == id }
    }

    /** Every campaign any spot holds since the last boundary, on Home or not. */
    fun active(): List<ActiveCampaign> = repositories.values.mapNotNull { it.activeCampaign.value }

    /** Each spot's stored state, for the Debug tab. */
    suspend fun snapshots(): Map<CampaignSpot, CampaignState> = repositories.mapValues { it.value.snapshot() }

    /** The repository holding [key], the one at [boundary] when two flags carry the same payload. */
    private fun owner(key: CampaignSpecKey, boundary: Int? = null): CampaignRepository? {
        val holding = repositories.values.filter { it.activeCampaign.value?.key == key }
        return holding.firstOrNull { it.boundaries.value.number == boundary } ?: holding.firstOrNull()
    }

    private fun copies(key: CampaignSpecKey): List<CampaignRepository> = repositories.values.filter { it.activeCampaign.value?.key?.id == key.id }

    private suspend fun atBoundary(step: suspend (CampaignRepository) -> Unit) =
        mutex.withLock {
            val before = repositories.values.map { it.boundaries.value.number }
            repositories.values.forEach { step(it) }
            if (repositories.values.map { it.boundaries.value.number } == before) return@withLock
            logoFrom = first(CampaignSpot.LOGO, CampaignSpot.ALL) { it.campaign.logo != null }
            heroFrom = first(CampaignSpot.HERO, CampaignSpot.ALL) { it.campaign.hero != null && it.presence.heroShown }
            refresh(shown.value.number + 1)
        }

    private fun first(vararg spots: CampaignSpot, fits: (ShownCampaign) -> Boolean): CampaignRepository? =
        spots.firstNotNullOfOrNull { spot -> repositories[spot]?.takeIf { it.shown()?.let(fits) == true } }

    private fun refresh(number: Int = shown.value.number) {
        val strips = STRIP_ORDER.mapNotNull { repositories[it]?.shown() }.filter { it.campaign.pill != null && it.presence.pill }
        shown.value = CampaignLineup(number, logoFrom?.shown(), heroFrom?.shown(), strips.distinctBy { it.campaign.key.id })
    }

    private fun CampaignRepository.shown(): ShownCampaign? {
        val campaign = activeCampaign.value ?: return null
        return presence.value?.let { ShownCampaign(campaign, it, boundaries.value.number) }
    }

    private companion object {
        /** The strip's own flag first; a hero's pill (where its rules may send it) last. */
        val STRIP_ORDER = listOf(CampaignSpot.STRIP, CampaignSpot.ALL, CampaignSpot.HERO)
    }
}
