package cx.aswin.boxlore.core.analytics

/**
 * Glossary Phase A∪B∪C contract (PR7 A+B hard cut; PR9 Phase C Auto + polish).
 * Source of truth: docs/ANALYTICS_EVENT_GLOSSARY.md + docs/analytics/event_glossary.csv
 */
object AnalyticsGlossary {
    /** Person-property `$set` is allowed alongside glossary event names. */
    const val PERSON_SET_EVENT = "\$set"
    const val VIDEO_SPOTLIGHT_ENTRY_POINT = "home_video_spotlight"

    /** Canonical Phase A ∪ Phase B event names (includes A/B `search_performed`). */
    val PHASE_A_UNION_B: Set<String> =
        setOf(
            // Phase A
            "app_open",
            "app_background",
            "install_attributed",
            "deep_link_opened",
            "onboarding_started",
            "onboarding_flow_selected",
            "onboarding_step_viewed",
            "onboarding_abandoned",
            "onboarding_completed",
            "onboarding_similar_choice",
            "onboarding_ai_turn_submitted",
            "onboarding_ai_response_received",
            "onboarding_ai_search_redirect",
            "onboarding_ai_synthesis_completed",
            "onboarding_ai_synthesis_failed",
            "onboarding_search_performed",
            "onboarding_search_podcast_subscribed",
            "onboarding_import_sheet_opened",
            "onboarding_import_failed",
            "onboarding_manual_step_completed",
            "playback_started",
            "playback_heartbeat",
            "playback_paused",
            "playback_completed",
            "playback_error",
            "playback_buffering",
            "playback_seeked",
            "playback_session_ended",
            "playback_interrupted",
            "screen_viewed",
            "screen_left",
            "session_restore_prompt",
            "podcast_subscription_toggled",
            "notification_permission_requested",
            "notification_permission_decided",
            "notification_tapped",
            "notification_received",
            "identity_reset",
            "app_check_status",
            "api_session_status",
            "first_episode_played",
            // Phase A/B
            "search_performed",
            // Phase B
            "home_surface_tapped",
            "home_surface_impression",
            "search_result_tapped",
            "learn_card_action",
            "learn_screen_viewed",
            "explore_screen_viewed",
            "explore_recommendation_tapped",
            "explore_surface_impression",
            "queue_modified",
            "playlist_modified",
            "episode_liked_toggled",
            "episode_mark_played",
            "episode_archived",
            "download_requested",
            "download_completed",
            "download_failed",
            "smart_download_sync",
            "show_notification_toggled",
            "share_content",
            "backup_restore_result",
            "engagement_prompt_shown",
            "survey shown",
            "survey sent",
            "survey dismissed",
            "store_review_opened",
            "feedback_sent",
            "library_destination_viewed",
            "podcast_detail_viewed",
            "episode_detail_viewed",
            "nav_tab_clicked",
            "settings_interaction",
            "custom_theme_editor_opened",
            "custom_theme_saved",
            "home_hero_style_selected",
            "recommendation_section_toggled",
            "feature_announcement_action",
            "offline_mode_entered",
            "player_chrome_interaction",
            "daily_briefing_action",
            "home_import_banner_action",
            "support_page_viewed",
            "support_tier_toggled",
            "support_donate_clicked",
            "support_page_left",
            "support_entry_viewed",
        )

    /** Phase C (Auto + polish) — shipped PR9. */
    val PHASE_C: Set<String> =
        setOf(
            "android_auto_connected",
            "android_auto_disconnected",
            "watch_linked",
            "watch_sign_in_answered",
            "watch_episode_order",
            "watch_playback_moved",
            "watch_changes_merged",
            "android_auto_browse",
            "adaptive_ranking_status",
            "learn_caught_up",
            "catalog_miss",
            "rss_refresh_failed",
            "progress_sync_anomaly",
            "late_night_safeguard_decision",
            "proxy_fallback_triggered",
            // Feed reliability (own episode IDs, P4)
            "feed_fetch_result",
            "feed_url_corrected",
            // Once per upgraded install, when the one-time upgrade repair finishes (P4 PR 18)
            "own_ids_upgrade_completed",
            // Home's tidy-up of unfinished episodes: listener actions and automatic clean-up runs
            "unfinished_tidy_up",
            // The update prompt or page boxlore's server asked for: shown, and each choice on it
            "app_update_ask_action",
            // Campaign logo and hero promos: shown, page opened or failed, payload rejected
            "campaign_action",
        )

    val PHASE_A_UNION_B_UNION_C: Set<String> = PHASE_A_UNION_B + PHASE_C

    /**
     * boxlore's own episode ID beside the local `episode_id`, so impression, tap and play rows
     * join on one value across devices. Optional: sent only when the episode's recipe ID is known.
     *
     * Phase P4, plan section "Identity at every boundary" (analytics).
     */
    const val RECIPE_ID_PROPERTY = "recipe_id"

    /** Recipe IDs of the episodes on an episode surface, on `home_surface_impression` and `explore_surface_impression` (P4). */
    const val RECIPE_IDS_PROPERTY = "recipe_ids"

    /**
     * Events that carry `episode_id` and therefore declare the optional [RECIPE_ID_PROPERTY].
     * `GlossaryRecipeIdTest` keeps this set, the CSV and the Markdown glossary in step.
     *
     * Phase P4, plan section "Identity at every boundary" (analytics).
     */
    val EPISODE_ID_EVENTS: Set<String> =
        setOf(
            "explore_recommendation_tapped",
            "deep_link_opened",
            "playback_started",
            "playback_heartbeat",
            "playback_paused",
            "playback_completed",
            "playback_error",
            "playback_buffering",
            "playback_seeked",
            "playback_session_ended",
            "playback_interrupted",
            "screen_left",
            "session_restore_prompt",
            "notification_tapped",
            "notification_received",
            "first_episode_played",
            "home_surface_tapped",
            "search_result_tapped",
            "learn_card_action",
            "queue_modified",
            "episode_liked_toggled",
            "episode_mark_played",
            "download_requested",
            "download_completed",
            "download_failed",
            "share_content",
            "episode_detail_viewed",
            "daily_briefing_action",
            "progress_sync_anomaly",
        )

    /** Support development and donation tier tracking events. */
    val SUPPORT_EVENTS: Set<String> =
        setOf(
            "support_page_viewed",
            "support_tier_toggled",
            "support_donate_clicked",
            "support_page_left",
            "support_entry_viewed",
        )

    val ALL_ALLOWED_EVENTS: Set<String> = PHASE_A_UNION_B_UNION_C

    fun isAllowedEvent(eventName: String): Boolean = eventName == PERSON_SET_EVENT || eventName in ALL_ALLOWED_EVENTS

    /**
     * Normalizes legacy / free-form playback entry_point strings to the glossary enum sheet.
     * Unknown values become `unknown` (never omit — required on playback_*).
     */
    fun normalizeEntryPoint(raw: String?): String {
        if (raw.isNullOrBlank()) return "unknown"
        val key = raw.trim().lowercase()
        LEGACY_ENTRY_POINT_ALIASES[key]?.let { return it }
        if (key in CANONICAL_ENTRY_POINTS) return key
        return normalizeEntryPointFamily(key)
    }

    private fun normalizeEntryPointFamily(key: String): String = when {
        key.startsWith("home_adaptive_") -> key
        key.startsWith("android_auto_") ->
            if (key == "android_auto_drive_picks") {
                "android_auto_discover"
            } else if (key in CANONICAL_ENTRY_POINTS) {
                key
            } else {
                "android_auto"
            }
        key.startsWith("home_hero_") ->
            when {
                "resume" in key -> "home_hero_resume"
                "jump_back" in key -> "home_hero_jump_back_in"
                "new_episode" in key -> "home_hero_new_episodes"
                else -> "home_hero_spotlight"
            }
        else -> "unknown"
    }

    private val LEGACY_ENTRY_POINT_ALIASES: Map<String, String> =
        mapOf(
            "home_hero_resume_grid" to "home_hero_resume",
            "home_hero_new_episodes_grid" to "home_hero_new_episodes",
            "home_hero_card" to "home_hero_spotlight",
            "resume_mini_player" to "mini_player",
            "resume_player" to "mini_player",
            "resume_notification" to "notification",
            "episode_info_screen" to "episode_detail",
            "episode_info" to "episode_detail",
            "podcast_info_screen" to "podcast_detail",
            "podcast_info" to "podcast_detail",
            "generic" to "unknown",
            "home_mixtape" to "home_mixtape",
            "learn" to "learn",
            // Lore history used entryPoint=learn_history; keep on learn (no new glossary value).
            "learn_history" to "learn",
            "briefing" to "briefing",
            "session_restore" to "session_restore",
            "smart_queue" to "smart_queue",
            "player_up_next" to "player_up_next",
            "onboarding_suggestion" to "onboarding_suggestion",
        )

    private val CANONICAL_ENTRY_POINTS: Set<String> =
        setOf(
            "home_hero_resume",
            "home_hero_jump_back_in",
            "home_hero_new_episodes",
            "home_hero_spotlight",
            "home_mixtape",
            "home_because_you_like",
            "home_discover_grid",
            VIDEO_SPOTLIGHT_ENTRY_POINT,
            "home_recommendations",
            "briefing",
            "explore_for_you",
            "explore_trending",
            "explore_category",
            "explore_search_shows",
            "explore_search_episodes",
            "learn",
            "podcast_detail",
            "episode_detail",
            "queue",
            // The next episode started by itself, or the listener skipped to it, without a new entry point.
            "queue_auto_advance",
            "queue_skip",
            "library_latest_episodes",
            "playlist",
            "downloads",
            "history",
            "liked",
            "notification",
            "deep_link",
            "share",
            "install_referrer",
            "android_auto",
            "android_auto_continue",
            "android_auto_queue",
            "android_auto_new_episodes",
            "android_auto_mixtape",
            "android_auto_downloads",
            "android_auto_liked",
            "android_auto_history",
            "android_auto_discover",
            "android_auto_show",
            "android_auto_voice",
            "android_auto_play_all",
            "mini_player",
            "session_restore",
            "player_up_next",
            "smart_queue",
            "onboarding_suggestion",
            // A campaign page (CampaignAnalyticsTracks.ENTRY_POINT); never a home_hero_* value.
            "campaign",
            "unknown",
        )
}
