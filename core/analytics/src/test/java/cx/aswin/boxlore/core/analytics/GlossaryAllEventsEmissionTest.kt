package cx.aswin.boxlore.core.analytics

import cx.aswin.boxlore.core.model.FeedFetchOutcome
import cx.aswin.boxlore.core.model.FeedFetchReport
import cx.aswin.boxlore.core.model.FeedFetchSource
import cx.aswin.boxlore.core.model.FeedUrlCorrection
import cx.aswin.boxlore.core.model.FeedUrlCorrectionReason
import cx.aswin.boxlore.core.model.FeedUrlCorrectionStep
import cx.aswin.boxlore.core.model.RankingAggregateTelemetry
import cx.aswin.boxlore.core.model.UpgradeRepairReport
import java.io.File
import java.util.stream.Stream
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

/**
 * Full glossary coverage: every `emission:` inventory row fires via a façade,
 * and SDK-backed / person-only rows never dual-emit volume events.
 *
 * Inventory: docs/analytics/glossary_emission_coverage.csv
 */
class GlossaryAllEventsEmissionTest {
    private val recorder = mutableListOf<Pair<String, Map<String, Any>>>()
    private lateinit var restore: () -> Unit

    @BeforeEach
    fun setUp() {
        restore = AnalyticsEmit.installRecordingSink(recorder)
    }

    @AfterEach
    fun tearDown() {
        restore()
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("emissionEventNames")
    fun `emission inventory event is captured`(eventName: String) {
        val emitter = EMITTERS[eventName]
        requireNotNull(emitter) { "No emitter registered for $eventName — extend EMITTERS" }
        emitter()
        assertTrue(
            recorder.any { it.first == eventName },
            "Expected capture of $eventName; got ${recorder.map { it.first }}",
        )
    }

    @Test
    fun `inventory emission events all have emitters`() {
        val missing = emissionEventNames().toList() - EMITTERS.keys
        assertTrue(missing.isEmpty(), "Missing emitters for: $missing")
    }

    companion object {
        private val projectRoot: File =
            System
                .getProperty("boxlore.projectRoot")
                ?.let(::File)
                ?.takeIf { it.isDirectory }
                ?: File(".").canonicalFile.let { dir ->
                    generateSequence(dir) { it.parentFile }
                        .firstOrNull { File(it, "docs/analytics/glossary_emission_coverage.csv").isFile }
                        ?: dir
                }

        @JvmStatic
        fun emissionEventNames(): Stream<String> {
            val file = File(projectRoot, "docs/analytics/glossary_emission_coverage.csv")
            return file
                .readLines()
                .drop(1)
                .map { it.split(',') }
                .filter { it.size >= 2 && it[1].trim().startsWith("emission:") }
                .map { it[0].trim() }
                .stream()
        }

        private val EMITTERS: Map<String, () -> Unit> =
            mapOf(
                "deep_link_opened" to {
                    AnalyticsHelper.trackDeepLinkOpened("boxlore", isFirstOpen = true, coldStart = true)
                },
                "onboarding_started" to { AnalyticsHelper.trackOnboardingStarted() },
                "onboarding_flow_selected" to { AnalyticsHelper.trackOnboardingFlowSelected("ai") },
                "onboarding_similar_choice" to { AnalyticsHelper.trackOnboardingSimilarChoice("import", "home", 12) },
                "onboarding_step_viewed" to {
                    AnalyticsHelper.trackOnboardingStepViewed("genres", "manual_genre", stepIndex = 1)
                },
                "onboarding_abandoned" to {
                    AnalyticsHelper.trackOnboardingAbandoned("genres", "manual_genre")
                },
                "onboarding_completed" to {
                    AnalyticsHelper.trackOnboardingSkipped("welcome", 1f)
                },
                "onboarding_ai_turn_submitted" to {
                    AnalyticsHelper.trackOnboardingAiTurnSubmitted(1, setOf("news"), "hi", 1f)
                },
                "onboarding_ai_response_received" to {
                    AnalyticsHelper.trackOnboardingAiResponseReceived(1, 2, listOf("a"), 1f, "intent")
                },
                "onboarding_ai_search_redirect" to {
                    AnalyticsHelper.trackOnboardingAiSearchRedirect(1, "query")
                },
                "onboarding_ai_synthesis_completed" to {
                    AnalyticsHelper.trackOnboardingAiSynthesisCompleted(2, 3, 1f)
                },
                "onboarding_ai_synthesis_failed" to {
                    AnalyticsHelper.trackOnboardingAiSynthesisFailed("boom")
                },
                "onboarding_search_performed" to {
                    AnalyticsHelper.trackSearchPerformed("q", 1)
                },
                "onboarding_search_podcast_subscribed" to {
                    AnalyticsHelper.trackSearchPodcastSubscribed("Pod", "p1", 1)
                },
                "onboarding_import_sheet_opened" to { AnalyticsHelper.trackImportSheetOpened() },
                "onboarding_import_failed" to {
                    AnalyticsHelper.trackOnboardingImportFailed("opml", "err")
                },
                "onboarding_manual_step_completed" to {
                    AnalyticsHelper.trackOnboardingManualStepCompleted("genres", 2, listOf("news"), 1f)
                },
                "playback_started" to {
                    AnalyticsHelper.trackPlaybackStarted(
                        "p1",
                        "Pod",
                        "News",
                        "e1",
                        "Ep",
                        0f,
                        100f,
                        isRepeating = false,
                        isSubscribed = true,
                        entryPoint = "home_hero_resume",
                    )
                },
                "playback_heartbeat" to {
                    AnalyticsHelper.trackPlaybackHeartbeat("p1", "Pod", "e1", "Ep", 25f, 100f, 25, "milestone")
                },
                "playback_paused" to {
                    AnalyticsHelper.trackPlaybackPaused(
                        "p1",
                        "Pod",
                        "News",
                        "e1",
                        "Ep",
                        50f,
                        10f,
                        100f,
                        isCompleted = false,
                    )
                },
                "playback_completed" to {
                    AnalyticsHelper.trackPlaybackCompleted("p1", "Pod", "News", "e1", "Ep", 100f)
                },
                "playback_error" to {
                    AnalyticsHelper.trackPlaybackError("code", "msg", "p1", "e1")
                },
                "playback_buffering" to {
                    AnalyticsHelper.trackPlaybackBuffering("e1", "p1", "home_hero_resume", 100L)
                },
                "playback_seeked" to {
                    AnalyticsHelper.trackPlaybackSeeked("p1", "Pod", "e1", "Ep", 10f, 20f, 100f, "scrubber")
                },
                "playback_session_ended" to {
                    AnalyticsHelper.trackPlaybackSessionEnded(ListenAnalyticsFixtures.summary())
                },
                "playback_interrupted" to {
                    AnalyticsHelper.trackPlaybackInterrupted(ListenAnalyticsFixtures.interrupted())
                },
                "screen_viewed" to {
                    AnalyticsHelper.trackScreenViewed("history_insights", previousScreen = "library_hub")
                },
                "screen_left" to {
                    AnalyticsHelper.trackLibraryHubSession(5f, null)
                },
                "session_restore_prompt" to {
                    AnalyticsHelper.trackSessionRestorePrompt("shown", "e1", "p1", 12f)
                },
                "podcast_subscription_toggled" to {
                    AnalyticsHelper.trackPodcastSubscriptionToggled("p1", "Pod", true, "home")
                },
                "notification_permission_requested" to {
                    AnalyticsHelper.trackNotificationPermissionRequested()
                },
                "notification_permission_decided" to {
                    AnalyticsHelper.trackNotificationPermissionDecided(true)
                },
                "notification_tapped" to {
                    AnalyticsHelper.trackNotificationTapped("episode", "p1", "e1", "player")
                },
                "notification_received" to {
                    AnalyticsHelper.trackNotificationReceived("episode", "p1", "e1")
                },
                "identity_reset" to {
                    // Avoid PostHog.reset() in JVM tests — emit via allowlisted egress.
                    AnalyticsEmit.event("identity_reset", mapOf("reason" to "user_reset"))
                },
                "app_check_status" to {
                    AnalyticsHelper.trackAppCheckStatus(tokenObtained = true, provider = "debug")
                },
                "api_session_status" to {
                    AnalyticsHelper.trackApiSessionStatus(
                        ApiSessionStatus(kind = "exchange", success = true, trigger = "launch", attestation = "appcheck", limited = false),
                    )
                },
                "first_episode_played" to { AnalyticsHelper.trackFirstEpisodePlayed() },
                "home_surface_tapped" to {
                    AnalyticsHelper.trackHomeRecommendationCardTapped("e1", "T", "p1", "Pod", 0, "Morning")
                },
                "home_surface_impression" to {
                    AnalyticsHelper.trackHomeRecommendationsImpression(1, listOf("e1"), "Morning")
                },
                "search_performed" to {
                    AnalyticsHelper.trackExploreSearchPerformed("q", 2, searchMode = "episode_semantic")
                },
                "search_result_tapped" to {
                    AnalyticsHelper.trackSearchResultTapped(
                        "explore",
                        "episode",
                        "p1",
                        "e1",
                        0,
                        "q",
                        "episode_semantic",
                    )
                },
                "learn_card_action" to {
                    AnalyticsHelper.trackLearnCardPlayClicked("e1", "Ep", "p1", "Pod")
                },
                "learn_screen_viewed" to { AnalyticsHelper.trackLearnScreenViewed() },
                "explore_screen_viewed" to { AnalyticsHelper.trackExploreScreenViewed("for_you") },
                "explore_recommendation_tapped" to {
                    AnalyticsHelper.trackExploreRecommendationCardTapped("e1", "T", "p1", "Pod", 0)
                },
                "explore_surface_impression" to {
                    AnalyticsHelper.trackExploreRecommendationsImpression(2, listOf("e1", "e2"))
                },
                "queue_modified" to {
                    AnalyticsHelper.trackQueueModified("add", "e1", "p1", queueSize = 2, source = "player")
                },
                "playlist_modified" to {
                    AnalyticsHelper.trackPlaylistModified("add_show", "show_page", playlistSize = 3)
                },
                "episode_liked_toggled" to {
                    AnalyticsHelper.trackEpisodeLikedToggled("e1", "p1", isLiked = true, surface = "history")
                },
                "episode_mark_played" to {
                    AnalyticsHelper.trackEpisodeMarkPlayed("e1", "p1", isPlayed = true, surface = "history")
                },
                "episode_archived" to {
                    AnalyticsHelper.trackEpisodeArchived(isArchived = true, surface = "show_page", itemsCount = 3)
                },
                "download_requested" to {
                    AnalyticsHelper.trackDownloadRequested("e1", "p1", "episode_detail")
                },
                "download_completed" to {
                    AnalyticsHelper.trackDownloadCompleted("e1", "p1", "manual", 1.5f)
                },
                "download_failed" to {
                    AnalyticsHelper.trackDownloadFailed("network", "e1", "p1", "manual")
                },
                "smart_download_sync" to {
                    AnalyticsHelper.trackSmartDownloadSync(1, 1, 0, 0, "periodic")
                },
                "show_notification_toggled" to {
                    AnalyticsHelper.trackShowNotificationToggled("p1", enabled = true)
                },
                "share_content" to {
                    AnalyticsHelper.trackShareContent("episode", "p1", "e1", "system", "player")
                },
                "backup_restore_result" to {
                    AnalyticsHelper.trackBackupRestoreResult("export", success = true, itemCount = 3, format = "opml")
                },
                "survey shown" to {
                    AnalyticsHelper.trackSurveyShown("s1")
                },
                "survey sent" to {
                    AnalyticsHelper.trackSurveySent("s1", "sub1", listOf(SurveyQuestionRef("q1", "Score?")), mapOf("q1" to 9), completed = false)
                },
                "survey dismissed" to {
                    AnalyticsHelper.trackSurveyDismissed("s1")
                },
                "engagement_prompt_shown" to {
                    AnalyticsHelper.trackEngagementPromptShown("milestone_review", "episode_milestone", 5)
                },
                "store_review_opened" to {
                    AnalyticsHelper.trackStoreReviewOpened(method = "store_page", source = "post_review")
                },
                "feedback_sent" to {
                    AnalyticsHelper.trackFeedbackSent(category = "bug", withEmail = false, withDiagnostics = true)
                },
                "library_destination_viewed" to {
                    AnalyticsHelper.trackLibraryHubViewed("nav")
                },
                "podcast_detail_viewed" to {
                    AnalyticsHelper.trackPodcastInfoScreenViewed("p1")
                },
                "episode_detail_viewed" to {
                    AnalyticsHelper.trackEpisodeInfoScreenViewed(mapOf("episode_id" to "e1"))
                },
                "nav_tab_clicked" to {
                    AnalyticsHelper.trackNavTabClicked("explore", previousTab = "home")
                },
                "settings_interaction" to {
                    AnalyticsHelper.trackSettingsInteraction("toggle_dark", "on")
                },
                "custom_theme_editor_opened" to { AnalyticsHelper.trackCustomThemeEditorOpened() },
                "custom_theme_saved" to { AnalyticsHelper.trackCustomThemeSaved("standard") },
                "home_hero_style_selected" to {
                    AnalyticsHelper.trackHomeHeroStyleSelected("classic", "artwork", "tide", "artwork")
                },
                "recommendation_section_toggled" to {
                    AnalyticsHelper.trackRecommendationSectionToggled(
                        cx.aswin.boxlore.core.prefs.DiscoverySection.PICKED_FOR_YOU,
                        enabled = false,
                        source = "settings",
                        sectionsOff = 1,
                    )
                },
                "feature_announcement_action" to {
                    AnalyticsHelper.trackFeatureAnnouncementViewed("f1")
                },
                "offline_mode_entered" to { AnalyticsHelper.trackOfflineModeEntered() },
                "player_chrome_interaction" to {
                    AnalyticsHelper.trackMiniPlayerInteraction("expand", "p1", "e1")
                },
                "daily_briefing_action" to {
                    AnalyticsHelper.trackDailyBriefingBannerTapped("us", "2026-07-20")
                },
                "home_import_banner_action" to {
                    AnalyticsHelper.trackHomeImportBannerImpression()
                },
                "android_auto_connected" to { AnalyticsHelper.trackAndroidAutoConnected("s1") },
                "watch_linked" to { WatchAnalyticsTracks.trackWatchLinked() },
                "watch_sign_in_answered" to { WatchAnalyticsTracks.trackWatchSignInAnswered("ok") },
                "watch_episode_order" to { WatchAnalyticsTracks.trackWatchEpisodeOrder(download = true, sent = true) },
                "watch_playback_moved" to { WatchAnalyticsTracks.trackWatchPlaybackMoved(toWatch = true) },
                "watch_changes_merged" to {
                    WatchAnalyticsTracks.trackWatchChangesMerged(WatchListeningSummary.Day(epochDay = 20_413, merges = 3, episodes = 2, follows = 1))
                },
                "android_auto_disconnected" to {
                    AnalyticsHelper.trackAndroidAutoDisconnected("s1", durationSeconds = 10)
                },
                "android_auto_browse" to {
                    AnalyticsHelper.trackAndroidAutoBrowse("queue", "open")
                },
                "adaptive_ranking_status" to {
                    AnalyticsHelper.trackAdaptiveRankingStatus(
                        listOf(
                            RankingAggregateTelemetry(
                                objective = "continue",
                                rankerVersion = 1,
                                learningStage = "cold",
                                outcomeCountBucket = "0",
                                explorationEligible = true,
                            ),
                        ),
                    )
                },
                "learn_caught_up" to { AnalyticsHelper.trackLearnCaughtUp(0) },
                "catalog_miss" to { AnalyticsHelper.trackCatalogMiss("podcast", "p1") },
                "rss_refresh_failed" to {
                    AnalyticsHelper.trackRssRefreshFailed("p1", "network")
                },
                "progress_sync_anomaly" to {
                    AnalyticsHelper.trackProgressSyncAnomaly("rewind", "e1")
                },
                "late_night_safeguard_decision" to {
                    AnalyticsHelper.trackLateNightSafeguardDecision("allow", 30)
                },
                "proxy_fallback_triggered" to {
                    AnalyticsHelper.trackProxyFallbackTriggered("cdn.example.com", 320)
                },
                "feed_fetch_result" to {
                    AnalyticsHelper.trackFeedFetchResult(
                        FeedFetchReport.ShowPage("920666", FeedFetchSource.FEED, FeedFetchOutcome.OK),
                    )
                },
                "feed_url_corrected" to {
                    AnalyticsHelper.trackFeedUrlCorrected(
                        FeedUrlCorrection("920666", FeedUrlCorrectionReason.DEAD, FeedUrlCorrectionStep.DAILY_CHECK),
                    )
                },
                "own_ids_upgrade_completed" to {
                    AnalyticsHelper.trackOwnIdsUpgradeCompleted(UpgradeRepairReport(12, 1, 3, 11, 2, 7_200_000L))
                },
                "unfinished_tidy_up" to { TidyUpAnalyticsTracks.trackUnfinishedTidyUp("mark_all", episodeCount = 6, source = "card") },
                "app_update_ask_action" to { AppUpdateAskAnalyticsTracks.trackAppUpdateAskAction("required", "continue") },
                "campaign_action" to { CampaignAnalyticsTracks.trackShown("ipl-2027", rev = 1, entry = "logo") },
                "support_page_viewed" to {
                    AnalyticsHelper.trackSupportPageViewed()
                },
                "support_tier_toggled" to {
                    AnalyticsHelper.trackSupportTierToggled("Witch Cell", "Witch Cell", "$5.00")
                },
                "support_donate_clicked" to {
                    AnalyticsHelper.trackSupportDonateClicked("Witch Cell", "Witch Cell", "$5.00")
                },
                "support_entry_viewed" to {
                    AnalyticsHelper.trackSupportEntryViewed("settings_top_bar")
                },
                "support_page_left" to {
                    AnalyticsHelper.trackSupportPageLeft(SupportWorldContext("orbit", "experiment"), 4_200L, 2, true)
                },
            )
    }
}

/**
 * Regression: growth/session helpers must never dual-emit SDK volume events.
 */
class LifecycleSdkMappingTest {
    private val recorder = mutableListOf<Pair<String, Map<String, Any>>>()
    private lateinit var restore: () -> Unit

    @BeforeEach
    fun setUp() {
        restore = AnalyticsEmit.installRecordingSink(recorder)
    }

    @AfterEach
    fun tearDown() {
        restore()
    }

    @Test
    fun `growth helpers never emit app_open or app_background`() {
        AnalyticsHelper.trackDeepLinkOpened("boxlore", isFirstOpen = true)
        AnalyticsHelper.trackOnboardingAbandoned("welcome", "ai")
        AnalyticsHelper.trackSessionRestorePrompt("dismiss")
        AnalyticsHelper.trackInstallChannelAttributed("play_store")

        val names = recorder.map { it.first }.toSet()
        assertFalse("app_open" in names)
        assertFalse("app_background" in names)
        assertFalse("install_attributed" in names)
    }

    @Test
    fun `BoxLoreApplication keeps SDK lifecycle on and deep link capture off`() {
        val source =
            File(
                projectRoot(),
                "app/src/main/java/cx/aswin/boxlore/BoxLoreApplication.kt",
            ).readText()
        assertTrue(
            source.contains("captureApplicationLifecycleEvents = true"),
            "SDK Application Opened/Backgrounded must stay enabled",
        )
        assertTrue(
            source.contains("captureDeepLinks = false"),
            "Deep links stay custom (deep_link_opened) — SDK deep-link capture off",
        )
    }

    private fun projectRoot(): File = System
        .getProperty("boxlore.projectRoot")
        ?.let(::File)
        ?.takeIf { it.isDirectory }
        ?: File(".").canonicalFile.let { dir ->
            generateSequence(dir) { it.parentFile }
                .firstOrNull { File(it, "settings.gradle.kts").isFile }
                ?: dir
        }
}

/** Install channel is person `$set_once` only — never install_attributed volume. */
class InstallChannelAttributionTest {
    private val recorder = mutableListOf<Pair<String, Map<String, Any>>>()
    private lateinit var restore: () -> Unit

    @BeforeEach
    fun setUp() {
        restore = AnalyticsEmit.installRecordingSink(recorder)
    }

    @AfterEach
    fun tearDown() {
        restore()
    }

    @Test
    fun `install channel sets person props without install_attributed event`() {
        AnalyticsHelper.trackInstallChannelAttributed(
            installChannel = "share_referrer",
            referrerRaw = "utm_source=share",
            utmSource = "share",
            shareToken = "abc",
        )
        assertFalse(recorder.any { it.first == "install_attributed" })
        assertTrue(recorder.any { it.first == AnalyticsGlossary.PERSON_SET_EVENT })
        val props = recorder.first { it.first == AnalyticsGlossary.PERSON_SET_EVENT }.second

        @Suppress("UNCHECKED_CAST")
        val once = props["\$set_once"] as Map<String, Any>
        assertTrue(once["install_channel"] == "share_referrer")
    }
}
