package cx.aswin.boxlore.feature.home

import androidx.lifecycle.viewModelScope
import cx.aswin.boxlore.core.catalog.HomeRecommendations
import cx.aswin.boxlore.core.catalog.PodcastRepository
import cx.aswin.boxlore.core.catalog.content.ContentDaypart
import cx.aswin.boxlore.core.catalog.homeSection
import cx.aswin.boxlore.core.catalog.homesection.HomeSectionAnswer
import cx.aswin.boxlore.core.catalog.homesection.HomeSectionKey
import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.core.network.NetworkModule
import cx.aswin.boxlore.core.playback.getHistoryForRecommendations
import cx.aswin.boxlore.core.prefs.DiscoverySections
import cx.aswin.boxlore.core.prefs.collectDiscoverySection
import cx.aswin.boxlore.feature.home.logic.HomeSectionController
import cx.aswin.boxlore.feature.home.logic.HomeSectionDisplay
import cx.aswin.boxlore.feature.home.logic.HomeSectionLogic
import cx.aswin.boxlore.feature.home.logic.HomeSectionPort
import cx.aswin.boxlore.feature.home.logic.HomeSectionUi
import cx.aswin.boxlore.feature.home.logic.buildHomeEditorialRows
import cx.aswin.boxlore.feature.home.logic.editorialRowDefinitionsFor
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** What the region-, language- and daypart-keyed Home sections load for. */
internal data class HomeSectionRequest(
    val region: String,
    val languages: List<String>,
    val daypart: ContentDaypart,
)

/** Whether the listener keeps one switchable Home section on. */
internal fun HomeViewModel.sectionOn(pick: (DiscoverySections) -> Boolean): Flow<Boolean> =
    userPrefs.discoverySectionsStream.map(pick).distinctUntilChanged()

private fun HomeViewModel.sectionRequests(): Flow<HomeSectionRequest> =
    combine(
        userPrefs.regionStream,
        userPrefs.contentLanguagesStream,
        clockContextFlow.map { clock -> clock.daypart }.distinctUntilChanged(),
    ) { region, languages, daypart -> HomeSectionRequest(region, languages, daypart) }
        .distinctUntilChanged()

/**
 * The key Home's section answer is stored under: the phone's zone and UTC offset (both follow
 * [clockContextFlow], so travel and DST changes ask again), the region and the languages.
 */
private fun HomeViewModel.sectionKeys(): Flow<HomeSectionKey> =
    combine(
        userPrefs.regionStream,
        userPrefs.contentLanguagesStream,
        clockContextFlow.map { clock -> clock.zone to clock.offsetMinutes }.distinctUntilChanged(),
    ) { region, languages, (zone, _) ->
        HomeSectionKey.current(
            region = region,
            languages = languages,
            appVersion = NetworkModule.appVersion.orEmpty(),
            zone = runCatching { ZoneId.of(zone) }.getOrDefault(ZoneId.systemDefault()),
        )
    }.distinctUntilChanged()

/** [PodcastRepository.homeSection] for [HomeSectionController]. */
internal class RepositoryHomeSectionPort(private val repository: PodcastRepository) : HomeSectionPort {
    override suspend fun local(key: HomeSectionKey, nowMs: Long): HomeSectionAnswer? = repository.homeSection(key, allowNetwork = false, nowMs = nowMs)

    override suspend fun fetch(key: HomeSectionKey, nowMs: Long): HomeSectionAnswer =
        repository.homeSection(key, allowNetwork = true, nowMs = nowMs) ?: HomeSectionAnswer.Unavailable(HomeSectionAnswer.ERROR, nowMs)
}

/**
 * What Home's time-of-day section draws while [on]: the `home_server_rows` switch is read only
 * once the section is on (so listeners who turned it off never count in the rollout), and only
 * then does [controller] read the stored answer or ask the server. With the switch off this is
 * the built-in section, with no request and no file read.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun homeSectionDisplays(
    on: Flow<Boolean>,
    switchOn: () -> Boolean,
    controller: () -> HomeSectionController,
    keys: Flow<HomeSectionKey>,
    dayparts: Flow<ContentDaypart>,
): Flow<HomeSectionDisplay> = on.flatMapLatest { enabled ->
    if (!enabled || !switchOn()) {
        flowOf(HomeSectionDisplay.BuiltIn(HomeSectionSource.BUILT_IN_SWITCH_OFF))
    } else {
        val section = controller()
        flow<HomeSectionDisplay> {
            coroutineScope {
                val inputs =
                    launch {
                        launch { keys.collect { section.onKey(it) } }
                        dayparts.distinctUntilChanged().drop(1).collect { section.onDaypartChanged() }
                    }
                try {
                    emitAll(section.display)
                } finally {
                    inputs.cancel()
                    section.onKey(null)
                }
            }
        }
    }
}

/** What Home's time-of-day section loads: the server's section, a wait for it, or the built-in section. */
internal sealed interface HomeEditorialLoad {
    /** The server's section. Not keyed on the request, so a change of the app's daypart doesn't reload it. */
    data class Server(val section: HomeSectionUi) : HomeEditorialLoad

    /** Waiting for the server's first answer: the built-in header over skeleton rows. */
    data class Pending(val request: HomeSectionRequest) : HomeEditorialLoad

    /** The built-in section for [request]'s daypart, its rows read from the curated collections as always. */
    data class BuiltIn(val request: HomeSectionRequest, val source: HomeSectionSource) : HomeEditorialLoad
}

/**
 * The load for [request] while Home's section shows [display]. A server section with fewer than
 * two drawable rows is the built-in section ([HomeSectionSource.BUILT_IN_TOO_FEW_ROWS]), header
 * and rows together.
 */
internal fun editorialLoadFor(request: HomeSectionRequest, display: HomeSectionDisplay, toUi: (HomeSectionAnswer.Section) -> HomeSectionUi?,): HomeEditorialLoad =
    when (display) {
        HomeSectionDisplay.Pending -> HomeEditorialLoad.Pending(request)
        is HomeSectionDisplay.Server ->
            toUi(display.answer)?.let(HomeEditorialLoad::Server)
                ?: HomeEditorialLoad.BuiltIn(request, HomeSectionSource.BUILT_IN_TOO_FEW_ROWS)
        is HomeSectionDisplay.BuiltIn -> HomeEditorialLoad.BuiltIn(request, display.source)
    }

/** Home's time-of-day section as one value, so its header, rows and analytics always change together. */
internal data class HomeEditorialSection(
    val rows: List<HomeEditorialRow> = emptyList(),
    val loading: Boolean = true,
    /** The server section's header; null draws the built-in greeting. */
    val header: HomeSectionHeaderUi? = null,
    /** Null while the first answer is awaited, so nothing is reported for those few seconds. */
    val analytics: HomeSectionAnalytics? = null,
)

/**
 * Curated rows load apart from recommendations, so a slow personal request never leaves the
 * greeting empty. Off clears them without a request. With `home_server_rows` on, header and rows
 * come from boxlore's server ([HomeSectionController]); otherwise, and whenever the server's
 * section can't be drawn, from the section built into the app.
 */
internal fun HomeViewModel.loadEditorialRows() {
    viewModelScope.launch(Dispatchers.Default) {
        homeCacheRestoreGate.awaitRestore()
        val on = sectionOn { it.curatedRows }
        val displays =
            homeSectionDisplays(
                on = on,
                switchOn = podcastRepository.rolloutSwitches.homeServerRows,
                controller = { homeSection },
                keys = sectionKeys(),
                dayparts = clockContextFlow.map { clock -> clock.daypart },
            )
        collectHomeEditorialSection(
            loads = homeEditorialLoads(sectionRequests(), displays),
            on = on,
            state = _editorialSection,
            fetch = { vibeIds, request ->
                podcastRepository.getCuratedVibes(
                    vibeIds = vibeIds,
                    country = request.region,
                    languages = request.languages,
                )
            },
            onFailure = { request, error ->
                android.util.Log.w(
                    "HomeViewModel",
                    "Curated Home rows failed for region=${request.region} and daypart=${request.daypart}",
                    error,
                )
            },
        )
    }
}

/**
 * [requests] paired with [displays] as loads. Each server answer is turned into what Home draws
 * once ([HomeSectionLogic.ui], outlines parsed on the collector's dispatcher), not per request.
 */
internal fun homeEditorialLoads(requests: Flow<HomeSectionRequest>, displays: Flow<HomeSectionDisplay>,): Flow<HomeEditorialLoad> {
    var lastAnswer: HomeSectionAnswer.Section? = null
    var lastUi: HomeSectionUi? = null
    return combine(requests, displays) { request, display ->
        editorialLoadFor(request, display) { answer ->
            if (answer !== lastAnswer) {
                lastAnswer = answer
                lastUi = HomeSectionLogic.ui(answer.section, HomeOutlineIcons::parse)
            }
            lastUi
        }
    }.distinctUntilChanged()
}

/**
 * Loads Home's time-of-day section for each load in [loads] while [on], always writing header,
 * rows and analytics in one value ([HomeEditorialSection]). A server section draws as it came. The
 * built-in rows are read through [fetch]; matching rows stay during a background reload, and the
 * result replaces them only when the request finishes. Off clears the section without a request.
 */
internal suspend fun collectHomeEditorialSection(
    loads: Flow<HomeEditorialLoad>,
    on: Flow<Boolean>,
    state: MutableStateFlow<HomeEditorialSection>,
    fetch: suspend (vibeIds: List<String>, request: HomeSectionRequest) -> Map<String, List<Podcast>>,
    onFailure: (HomeSectionRequest, Exception) -> Unit,
) {
    var rowsRegion: String? = null
    collectDiscoverySection(
        keys = loads,
        on = on,
        clear = {
            rowsRegion = null
            state.value = HomeEditorialSection(loading = false)
        },
    ) { load ->
        when (load) {
            is HomeEditorialLoad.Server -> {
                rowsRegion = null
                state.value =
                    HomeEditorialSection(
                        rows = load.section.rows,
                        loading = false,
                        header = load.section.header,
                        analytics = HomeSectionAnalytics(load.section.sectionId, HomeSectionSource.SERVER),
                    )
            }
            is HomeEditorialLoad.Pending -> {
                rowsRegion = null
                state.value = HomeEditorialSection(loading = true)
            }
            is HomeEditorialLoad.BuiltIn -> {
                val request = load.request
                val previous = state.value
                val definitions = editorialRowDefinitionsFor(request.daypart)
                val activeProviderIds = definitions.map { it.providerId }.toSet()
                // A server section's rows never stay under the built-in header.
                val kept =
                    if (rowsRegion != request.region || previous.header != null) emptyList() else previous.rows.filter { it.providerId in activeProviderIds }
                rowsRegion = request.region
                val analytics = HomeSectionAnalytics(null, load.source)
                state.value = HomeEditorialSection(rows = kept, loading = true, header = null, analytics = analytics)
                try {
                    val podcasts = fetch(definitions.map { it.providerId }, request)
                    state.value = HomeEditorialSection(buildHomeEditorialRows(request.daypart, podcasts), loading = false, analytics = analytics)
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    onFailure(request, error)
                    state.value = state.value.copy(loading = false)
                }
            }
        }
    }
}

/**
 * Picked for you loads after trending so the hero and charts are not queued behind the slower
 * personal request. Off clears it without a request, and Daily Mix then fills from your shows.
 */
internal fun HomeViewModel.loadRecommendations() {
    viewModelScope.launch(Dispatchers.Default) {
        homeCacheRestoreGate.awaitRestore()
        collectDiscoverySection(
            keys = sectionRequests(),
            on = sectionOn { it.pickedForYou },
            clear = {
                _recommendations.value = emptyList()
                _isRecommendationsLoaded.value = true
            },
        ) { request ->
            _isTrendingLoaded.first { it }
            _isRecommendationsLoaded.value = false
            try {
                android.util.Log.d("BoxCastTiming", "VM: Background personalized Home screen load for region=${request.region}")
                val recommendations = fetchHomeRecommendations(request)
                applyHomeRecommendations(recommendations, _recommendations, _isRecommendationsFallback) { picks, isFallback ->
                    try {
                        val json = Json { ignoreUnknownKeys = true }
                        boxcastPrefs.saveRecommendationsCache(json.encodeToString(picks), isFallback)
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (ce: Exception) {
                        android.util.Log.e("HomeViewModel", "Failed to cache recommendations", ce)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("BoxCastTiming", "VM: Recommendations load failed", e)
            } finally {
                _isRecommendationsLoaded.value = true
            }
        }
    }
}

/**
 * Shows [result] in Picked for you ([picks], [isFallback]) and saves it with [save], one entry per
 * episode ID and title. A failed request with no last good picks ([HomeRecommendations.failed]) keeps
 * the picks Home shows (restored from its cache or loaded earlier) and saves nothing. Returns whether
 * the picks were replaced.
 */
internal suspend fun applyHomeRecommendations(
    result: HomeRecommendations,
    picks: MutableStateFlow<List<Episode>>,
    isFallback: MutableStateFlow<Boolean>,
    save: suspend (List<Episode>, Boolean) -> Unit,
): Boolean {
    if (result.failed) return false
    val distinct =
        result.items
            .distinctBy { it.id }
            .distinctBy { it.title.lowercase().trim() }
    picks.value = distinct
    isFallback.value = result.isFallback
    save(distinct, result.isFallback)
    return true
}

private suspend fun HomeViewModel.fetchHomeRecommendations(request: HomeSectionRequest) = coroutineScope {
    val interests = boxcastPrefs.getUserGenres().toList()
    val history = async { playbackRepository.getHistoryForRecommendations(15) }
    val subscribedIds = async { subscriptionRepository.subscribedPodcastIds.first().toList() }
    val subscribedPodcasts = async { subscriptionRepository.subscribedPodcasts.first() }
    podcastRepository.getHomeRecommendations(
        country = request.region,
        history = history.await(),
        interests = interests,
        subscribedPodcastIds = subscribedIds.await(),
        subscribedGenres = subscribedPodcasts.await().mapNotNull { it.recommendationGenre }.distinct(),
        languages = request.languages,
    )
}
