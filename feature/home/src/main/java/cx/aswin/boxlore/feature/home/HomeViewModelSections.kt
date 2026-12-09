package cx.aswin.boxlore.feature.home

import android.annotation.SuppressLint
import android.app.Application
import androidx.lifecycle.viewModelScope
import cx.aswin.boxlore.core.catalog.HomeRecommendations
import cx.aswin.boxlore.core.catalog.cachedContentCatalog
import cx.aswin.boxlore.core.catalog.content.ContentDaypart
import cx.aswin.boxlore.core.catalog.content.ContentIntent
import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.core.playback.getHistoryForRecommendations
import cx.aswin.boxlore.core.prefs.DiscoverySections
import cx.aswin.boxlore.core.prefs.collectDiscoverySection
import cx.aswin.boxlore.feature.home.logic.HomeEditorialRowsPlan
import cx.aswin.boxlore.feature.home.logic.HomeServerRows
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** What the region-, language- and daypart-keyed Home sections load for. */
internal data class HomeSectionRequest(
    val region: String,
    val languages: List<String>,
    val daypart: ContentDaypart,
    /**
     * The content catalog's Home intents for now while `home_server_rows` is on (null without a
     * usable catalog). Always null while it is off, so Home loads its bundled rows.
     */
    val serverIntents: List<ContentIntent>? = null,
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
 * Curated rows load apart from recommendations, so a slow personal request never leaves the
 * greeting empty. Off clears them without a request. With `home_server_rows` on (read once the
 * section is on; fixed for the process) the rows follow boxlore's content catalog and its windows.
 */
internal fun HomeViewModel.loadEditorialRows() {
    viewModelScope.launch(Dispatchers.Default) {
        homeCacheRestoreGate.awaitRestore()
        val on = sectionOn { it.curatedRows }
        val catalog =
            HomeCatalogSource(
                switchOn = podcastRepository.rolloutSwitches.homeServerRows,
                cached = podcastRepository::cachedContentCatalog,
                refresh = { podcastRepository.getContentCatalog() },
            )
        collectHomeEditorialRows(
            requests = homeEditorialRowRequests(sectionRequests(), on, catalog),
            on = on,
            state = HomeEditorialRowsState(_editorialRows, _isEditorialRowsLoading, _editorialRowSkeletons),
            planFor = { request -> HomeServerRows.plan(request.serverIntents, request.daypart, ::appStringForKey) },
            fetch = { queryIds, request ->
                podcastRepository.getCuratedVibes(
                    vibeIds = queryIds,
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

/** The flows Home's time-of-day rows write: the rows, whether they load, and the server's skeletons. */
internal class HomeEditorialRowsState(
    val rows: MutableStateFlow<List<HomeEditorialRow>>,
    val loading: MutableStateFlow<Boolean>,
    val skeletons: MutableStateFlow<List<HomeEditorialRow>?>,
)

/**
 * Loads Home's time-of-day rows for each request in [requests] while [on]. Each request's plan
 * ([planFor]) names its rows; their collections are read once through [fetch]. Server rows that
 * come out too few are replaced by the bundled rows for the same time of day. Matching rows stay
 * during a background reload, and the result replaces them only when the request finishes.
 */
@Suppress("LongParameterList")
internal suspend fun collectHomeEditorialRows(
    requests: Flow<HomeSectionRequest>,
    on: Flow<Boolean>,
    state: HomeEditorialRowsState,
    planFor: (HomeSectionRequest) -> HomeEditorialRowsPlan,
    fetch: suspend (queryIds: List<String>, request: HomeSectionRequest) -> Map<String, List<Podcast>>,
    onFailure: (HomeSectionRequest, Exception) -> Unit,
    nowMs: () -> Long = System::currentTimeMillis,
) {
    var rowsRegion: String? = null
    collectDiscoverySection(
        keys = requests,
        on = on,
        clear = {
            rowsRegion = null
            state.rows.value = emptyList()
            state.skeletons.value = null
            state.loading.value = false
        },
    ) { request ->
        val plan = planFor(request)
        val activeProviderIds = plan.definitions.map { it.providerId }.toSet()
        state.rows.value =
            if (rowsRegion != request.region) emptyList() else state.rows.value.filter { it.providerId in activeProviderIds }
        rowsRegion = request.region
        state.skeletons.value = plan.skeletons
        state.loading.value = true
        try {
            val podcasts = fetch(plan.queryIds, request)
            state.rows.value = plan.rows(podcasts, nowMs()) ?: bundledRows(plan.bundled(), podcasts, request, fetch, nowMs())
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            onFailure(request, error)
        } finally {
            state.loading.value = false
        }
    }
}

/** The bundled rows, reading only the collections [fetched] doesn't hold yet. */
private suspend fun bundledRows(
    plan: HomeEditorialRowsPlan,
    fetched: Map<String, List<Podcast>>,
    request: HomeSectionRequest,
    fetch: suspend (List<String>, HomeSectionRequest) -> Map<String, List<Podcast>>,
    nowMs: Long,
): List<HomeEditorialRow> {
    val missing = plan.queryIds.filterNot(fetched::containsKey)
    val podcasts = if (missing.isEmpty()) fetched else fetched + fetch(missing, request)
    return plan.rows(podcasts, nowMs).orEmpty()
}

/** The app's own wording for a catalog string key, if it has a string of that name. */
@SuppressLint("DiscouragedApi") // Catalog keys are names chosen by the server, so no R field exists.
private fun HomeViewModel.appStringForKey(key: String): String? {
    val app = getApplication<Application>()
    val id = app.resources.getIdentifier(key, "string", app.packageName)
    return if (id == 0) null else app.getString(id)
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
