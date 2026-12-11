package cx.aswin.boxlore.core.analytics

@Suppress("LongParameterList")
internal object DiscoveryAnalyticsTracks {
    fun trackFeatureAnnouncementViewed(featureId: String) {
        AnalyticsEmit.event(
            "feature_announcement_action",
            mapOf("action" to "viewed", "feature_id" to featureId),
        )
    }

    fun trackFeatureAnnouncementDismissed(featureId: String) {
        AnalyticsEmit.event(
            "feature_announcement_action",
            mapOf("action" to "dismissed", "feature_id" to featureId),
        )
    }

    fun trackInAppAnnouncementViewed(category: String, hasImage: Boolean, hasAction: Boolean, announcement: AnnouncementRef? = null,) {
        AnalyticsEmit.event(
            "feature_announcement_action",
            announcementProps("viewed", category, hasImage, announcement) + ("has_action" to hasAction),
        )
    }

    fun trackInAppAnnouncementDismissed(category: String, hasImage: Boolean, hasAction: Boolean, announcement: AnnouncementRef? = null, closedBy: String? = null,) {
        AnalyticsEmit.event(
            "feature_announcement_action",
            announcementProps("dismissed", category, hasImage, announcement) + ("has_action" to hasAction) + listOfNotNull(closedBy?.let { "closed_by" to it }),
        )
    }

    /** A button on an in-app announcement was tapped; [actionLabel] is its kind (`update`, `github`, `custom`). */
    fun trackInAppAnnouncementAction(category: String, hasImage: Boolean, actionLabel: String, announcement: AnnouncementRef? = null,) {
        AnalyticsEmit.event(
            "feature_announcement_action",
            announcementProps("acted", category, hasImage, announcement) + mapOf("feature_id" to actionLabel, "action_label" to actionLabel),
        )
    }

    private fun announcementProps(action: String, category: String, hasImage: Boolean, announcement: AnnouncementRef?,): Map<String, Any> =
        buildMap {
            put("action", action)
            put("category", category)
            put("has_image", hasImage)
            announcement?.let {
                put("announcement_id", it.id)
                put("announcement_title", it.title.take(ANNOUNCEMENT_TITLE_MAX))
                put("presentation", it.presentation)
                it.messageId?.let { messageId -> put("message_id", messageId) }
            }
        }

    private const val ANNOUNCEMENT_TITLE_MAX = 80

    fun trackNotificationPermissionRequested(surface: String? = null) {
        AnalyticsEmit.event("notification_permission_requested", surface?.let { mapOf("surface" to it) }.orEmpty())
    }

    fun trackNotificationPermissionDecided(isGranted: Boolean, surface: String? = null,) {
        AnalyticsEmit.event(
            "notification_permission_decided",
            mapOf("granted" to isGranted) + surface?.let { mapOf("surface" to it) }.orEmpty(),
        )
        AnalyticsEmit.personSet(mapOf("notifications_enabled" to isGranted))
    }

    fun trackHomeHeroCarouselSwiped(maxCardIndexViewed: Int, totalCardsAvailable: Int,) {
        AnalyticsEmit.event(
            "home_surface_tapped",
            mapOf(
                "surface_component" to "hero_carousel_swipe",
                "position_index" to maxCardIndexViewed,
                "items_count" to totalCardsAvailable,
            ),
        )
    }

    fun trackCuratedBlockImpression(blockTitle: String, vibeIds: List<String>, section: Map<String, Any> = emptyMap(),) {
        AnalyticsEmit.event(
            "home_surface_impression",
            mapOf(
                "surface_component" to "curated_block",
                "items_count" to vibeIds.size,
                "block_title" to blockTitle,
                "vibe_ids" to vibeIds,
            ) + section,
        )
    }

    /**
     * Home's time-of-day section on its events: `section_id` (the server's section, or
     * `built_in_<daypart>`) and `section_source` (`server` or why the built-in section shows).
     */
    fun homeSectionProps(sectionId: String?, sectionSource: String?): Map<String, Any> = buildMap {
        sectionId?.let { put("section_id", it) }
        sectionSource?.let { put("section_source", it) }
    }

    fun trackVideoSpotlightImpression(itemsCount: Int, podcastIds: List<String>,) {
        AnalyticsEmit.event(
            "home_surface_impression",
            mapOf(
                "surface_component" to "video_spotlight",
                "items_count" to itemsCount,
                "podcast_ids" to podcastIds,
            ),
        )
    }

    fun trackVideoSpotlightPodcastTapped(podcastId: String, podcastName: String, positionIndex: Int, clickTarget: String,) {
        AnalyticsEmit.event(
            "home_surface_tapped",
            mapOf(
                "surface_component" to "video_spotlight",
                "content_id" to podcastId,
                "podcast_id" to podcastId,
                "podcast_name" to podcastName,
                "position_index" to positionIndex,
                "click_target" to clickTarget,
            ),
        )
    }

    fun trackVideoSpotlightPlayInitiated(podcastId: String, podcastName: String, episodeId: String, episodeTitle: String?,) {
        val props =
            mutableMapOf<String, Any>(
                "surface_component" to "video_spotlight_play",
                "content_id" to episodeId,
                "podcast_id" to podcastId,
                "podcast_name" to podcastName,
                "episode_id" to episodeId,
            )
        episodeTitle?.let { props["episode_title"] = it }
        AnalyticsEmit.event("home_surface_tapped", props)
    }

    fun trackHomeRecommendationsImpression(
        recommendationsCount: Int,
        episodeIds: List<String>,
        timeBlockTitle: String?,
        section: Map<String, Any> = emptyMap(),
    ) {
        val props =
            mutableMapOf<String, Any>(
                "surface_component" to "recommendations",
                "items_count" to recommendationsCount,
                "episode_ids" to episodeIds,
            )
        timeBlockTitle?.let { props["rail_intent"] = it }
        props += section
        AnalyticsEmit.event("home_surface_impression", props)
    }

    fun trackHomeRecommendationCardTapped(
        episodeId: String,
        episodeTitle: String?,
        podcastId: String,
        podcastName: String?,
        positionIndex: Int,
        timeBlockTitle: String?,
        section: Map<String, Any> = emptyMap(),
    ) {
        val props =
            mutableMapOf<String, Any>(
                "surface_component" to "recommendations",
                "content_id" to episodeId,
                "episode_id" to episodeId,
                "podcast_id" to podcastId,
                "position_index" to positionIndex,
            )
        episodeTitle?.let { props["episode_title"] = it }
        podcastName?.let { props["podcast_name"] = it }
        timeBlockTitle?.let { props["rail_intent"] = it }
        props += section
        AnalyticsEmit.event("home_surface_tapped", props)
    }

    /** The For You rail was shown; taps are `explore_recommendation_tapped`, which this once shared. */
    fun trackExploreRecommendationsImpression(recommendationsCount: Int, episodeIds: List<String>,) {
        AnalyticsEmit.event(
            "explore_surface_impression",
            mapOf(
                "surface_component" to "for_you",
                "items_count" to recommendationsCount,
                "episode_ids" to episodeIds,
            ),
        )
    }

    fun trackExploreRecommendationCardTapped(
        episodeId: String,
        episodeTitle: String?,
        podcastId: String,
        podcastName: String?,
        positionIndex: Int,
    ) {
        val props =
            mutableMapOf<String, Any>(
                "podcast_id" to podcastId,
                "episode_id" to episodeId,
                "position_index" to positionIndex,
                "rail" to "for_you",
                "interaction" to "tap",
            )
        episodeTitle?.let { props["episode_title"] = it }
        podcastName?.let { props["podcast_name"] = it }
        AnalyticsEmit.event("explore_recommendation_tapped", props)
    }

    fun trackPodcastInfoScreenViewed(
        podcastId: String,
        podcastName: String? = null,
        entryPoint: String? = null,
        genreFilter: String? = null,
        scrollDepth: Int? = null,
        searchQuery: String? = null,
    ) {
        val props = mutableMapOf<String, Any>("podcast_id" to podcastId)
        podcastName?.let { props["podcast_name"] = it }
        entryPoint?.let { props["source"] = it }
        genreFilter?.let { props["genre_filter"] = it }
        scrollDepth?.let { props["scroll_depth"] = it }
        searchQuery?.let { props["search_query"] = it }
        // The screen the show was opened from (a campaign page, Home…), while the show's page is the current screen.
        ScreenViews.trail.takeIf { it.current in PODCAST_DETAIL_SCREENS }?.previous?.let { props["previous_screen"] = it }
        AnalyticsEmit.event("podcast_detail_viewed", props)
    }

    fun trackPodcastSubscriptionToggled(podcastId: String, podcastName: String?, isSubscribed: Boolean, entryPoint: String,) {
        val props =
            mutableMapOf<String, Any>(
                "podcast_id" to podcastId,
                "is_subscribed" to isSubscribed,
                "source" to entryPoint,
                "surface" to entryPoint,
            )
        podcastName?.let { props["podcast_name"] = it }
        AnalyticsEmit.event("podcast_subscription_toggled", props)
    }

    fun trackPodcastInfoScreenSession(
        podcastId: String,
        podcastName: String,
        timeSpentSeconds: Float,
        wasSubscribed: Boolean,
        didSubscribe: Boolean,
        didUnsubscribe: Boolean,
        didSearch: Boolean,
        didSortEpisodes: Boolean,
        episodesPlayedCount: Int,
        episodesClickedCount: Int,
    ) {
        ScreenAnalyticsTracks.trackScreenLeft(
            "podcast_detail",
            mapOf(
                "podcast_id" to podcastId,
                "podcast_name" to podcastName,
                "is_subscribed" to wasSubscribed,
                "time_spent_seconds" to timeSpentSeconds,
                "did_subscribe" to didSubscribe,
                "did_unsubscribe" to didUnsubscribe,
                "did_search" to didSearch,
                "did_sort_episodes" to didSortEpisodes,
                "episodes_played_count" to episodesPlayedCount,
                "episodes_clicked_count" to episodesClickedCount,
            ),
        )
    }

    fun trackCuratedCardTapped(
        podcastId: String,
        podcastName: String?,
        vibeId: String,
        positionIndex: Int,
        section: Map<String, Any> = emptyMap(),
    ) {
        val props =
            mutableMapOf<String, Any>(
                "surface_component" to "curated_card",
                "content_id" to podcastId,
                "podcast_id" to podcastId,
                "rail_intent" to vibeId,
                "position_index" to positionIndex,
            )
        if (podcastName != null) props["podcast_name"] = podcastName
        props += section
        AnalyticsEmit.event("home_surface_tapped", props)
    }

    fun trackEpisodeInfoScreenViewed(properties: Map<String, Any>) {
        val props = properties.toMutableMap()
        // Prefer glossary keys when callers still send legacy names.
        if (!props.containsKey("episode_id") && props.containsKey("id")) {
            props["episode_id"] = props["id"] as Any
        }
        AnalyticsEmit.event("episode_detail_viewed", props)
    }

    fun trackEpisodeInfoScreenSession(properties: Map<String, Any>) {
        ScreenAnalyticsTracks.trackScreenLeft("episode_detail", properties)
    }

    fun trackProxyFallbackTriggered(imageHost: String, proxyWidth: Int, sampleMultiplier: Int = 10,) {
        PhaseCAnalyticsTracks.trackProxyFallbackTriggered(imageHost, proxyWidth, sampleMultiplier)
    }

    /** The screen names a show's page registers (`TrackScreenView` in `:feature:info`). */
    private val PODCAST_DETAIL_SCREENS = setOf("podcast_detail", "podcast_showcase")
}
