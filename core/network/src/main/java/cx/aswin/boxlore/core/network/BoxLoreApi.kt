package cx.aswin.boxlore.core.network

import cx.aswin.boxlore.core.network.model.ContentCatalogResponse
import cx.aswin.boxlore.core.network.model.EpisodeMatchResponse
import cx.aswin.boxlore.core.network.model.EpisodesPaginatedResponse
import cx.aswin.boxlore.core.network.model.FeedbackRequest
import cx.aswin.boxlore.core.network.model.FeedbackResponse
import cx.aswin.boxlore.core.network.model.OnboardingCurriculumRequest
import cx.aswin.boxlore.core.network.model.OnboardingCurriculumRowDto
import cx.aswin.boxlore.core.network.model.OnboardingGenreSynthRequest
import cx.aswin.boxlore.core.network.model.OnboardingNextTurnRequest
import cx.aswin.boxlore.core.network.model.OnboardingNextTurnResponse
import cx.aswin.boxlore.core.network.model.OnboardingQuery
import cx.aswin.boxlore.core.network.model.OnboardingSimilarShowsRequest
import cx.aswin.boxlore.core.network.model.PodcastResponse
import cx.aswin.boxlore.core.network.model.SearchResponse
import cx.aswin.boxlore.core.network.model.SingleEpisodeResponse
import cx.aswin.boxlore.core.network.model.SyncDeleteAccountResponse
import cx.aswin.boxlore.core.network.model.SyncPullRequest
import cx.aswin.boxlore.core.network.model.SyncPullResponse
import cx.aswin.boxlore.core.network.model.SyncPushRequest
import cx.aswin.boxlore.core.network.model.SyncPushResponse
import cx.aswin.boxlore.core.network.model.SyncRequest
import cx.aswin.boxlore.core.network.model.SyncResponse
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Query

/**
 * BoxCast API - Cloudflare Worker proxy for Podcast Index
 */
interface BoxLoreApi {
    /** Meili show typeahead (additive). */
    @GET("search/typeahead")
    fun searchTypeahead(
        @Header("X-App-Key") publicKey: String,
        @Query("q") query: String,
        @Query("limit") limit: Int? = 20
    ): retrofit2.Call<SearchResponse>

    @GET("episodes")
    fun getEpisodesPaginated(
        @Header("X-App-Key") publicKey: String,
        @Query("id") feedId: String,
        @Query("limit") limit: Int = 20,
        @Query("offset") offset: Int = 0,
        @Query("sort") sort: String = "newest"
    ): retrofit2.Call<EpisodesPaginatedResponse>

    /**
     * Up to 1,000 newest episodes as match fields only (see [EpisodeMatchResponse]). Only the
     * feed-only extras of the show page compare with it since P4 PR 9; catalogs of followed shows
     * never read it.
     *
     * LEGACY(own-ids): the extras of the Podcast Index show page. Remove at sunset step S7
     * (MIGRATION.md §6) once show pages read feeds for every listener.
     */
    @GET("episodes/match")
    fun getEpisodeMatchList(
        @Header("X-App-Key") publicKey: String,
        @Query("id") feedId: String,
        @Query("max") max: Int = 1000,
    ): retrofit2.Call<EpisodeMatchResponse>

    @GET("episode")
    fun getEpisode(@Header("X-App-Key") publicKey: String, @Query("id") id: String): retrofit2.Call<SingleEpisodeResponse>

    @GET("podcast")
    fun getPodcast(
        @Header("X-App-Key") publicKey: String,
        @Query("id") feedId: String? = null,
        @Query("url") feedUrl: String? = null,
        @Query("guid") feedGuid: String? = null,
        @Query("itunesId") itunesId: String? = null
    ): retrofit2.Call<PodcastResponse>

    @StrictJson
    @POST("sync")
    fun syncSubscriptions(@Header("X-App-Key") publicKey: String, @Body request: SyncRequest): retrofit2.Call<SyncResponse>

    @POST("feedback")
    fun submitFeedback(@Header("X-App-Key") publicKey: String, @Body request: FeedbackRequest): retrofit2.Call<FeedbackResponse>

    @GET("content/catalog/v3")
    fun getContentCatalog(
        @Header("X-App-Key") publicKey: String,
        @Header("If-None-Match") etag: String? = null,
    ): retrofit2.Call<ContentCatalogResponse>

    @GET("podcast/meta")
    fun getPodcastMeta(
        @Header("X-App-Key") publicKey: String,
        @Query("id") feedId: String? = null,
        @Query("url") feedUrl: String? = null,
        @Query("guid") feedGuid: String? = null,
        @Query("itunesId") itunesId: String? = null
    ): retrofit2.Call<cx.aswin.boxlore.core.network.model.PodcastMetaResponse>

    // --- AI ONBOARDING ---

    @POST("onboarding/next-turn")
    fun getOnboardingNextTurn(
        @Header("X-App-Key") publicKey: String,
        @Body request: OnboardingNextTurnRequest
    ): retrofit2.Call<OnboardingNextTurnResponse>

    /** Show deck cards, requested in the background after the second answer. */
    @POST("onboarding/probe-deck")
    fun getOnboardingProbeDeck(
        @Header("X-App-Key") publicKey: String,
        @Body request: OnboardingNextTurnRequest
    ): retrofit2.Call<cx.aswin.boxlore.core.network.model.OnboardingProbeDeckResponse>

    @POST("onboarding/synthesize")
    fun onboardingSynthesize(
        @Header("X-App-Key") publicKey: String,
        @Body request: OnboardingNextTurnRequest
    ): retrofit2.Call<List<OnboardingQuery>>

    @POST("onboarding/curriculum")
    fun getOnboardingCurriculum(
        @Header("X-App-Key") publicKey: String,
        @Body request: OnboardingCurriculumRequest
    ): retrofit2.Call<List<OnboardingCurriculumRowDto>>

    @POST("onboarding/genre-synth")
    fun onboardingGenreSynth(
        @Header("X-App-Key") publicKey: String,
        @Body request: OnboardingGenreSynthRequest
    ): retrofit2.Call<List<OnboardingCurriculumRowDto>>

    @POST("onboarding/similar-shows")
    fun getSimilarShows(
        @Header("X-App-Key") publicKey: String,
        @Body request: OnboardingSimilarShowsRequest
    ): retrofit2.Call<List<OnboardingCurriculumRowDto>>

    // --- USER CLOUD SYNC ---

    @StrictJson
    @POST("user/sync/push")
    fun syncPush(
        @Header("X-App-Key") publicKey: String,
        @Header("Authorization") authorization: String? = null,
        @Body request: SyncPushRequest,
    ): retrofit2.Call<SyncPushResponse>

    @StrictJson
    @POST("user/sync/pull")
    fun syncPull(
        @Header("X-App-Key") publicKey: String,
        @Header("Authorization") authorization: String? = null,
        @Body request: SyncPullRequest,
    ): retrofit2.Call<SyncPullResponse>

    @StrictJson
    @DELETE("user/sync/account")
    fun deleteSyncAccount(
        @Header("X-App-Key") publicKey: String,
        @Header("Authorization") authorization: String? = null,
    ): retrofit2.Call<SyncDeleteAccountResponse>
}
