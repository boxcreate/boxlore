package cx.aswin.boxlore.core.prefs

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey

internal object Keys {
    val REGION = stringPreferencesKey("region")
    val CONTENT_LANGUAGES = stringPreferencesKey("content_languages")

    /** The listener switched English off (D9); applied only when every picked language allows it. Stable name. */
    val CONTENT_ENGLISH_OFF = booleanPreferencesKey("content_english_off")
    val THEME_CONFIG = stringPreferencesKey("theme_config")
    val USE_DYNAMIC_COLOR = androidx.datastore.preferences.core.booleanPreferencesKey("use_dynamic_color")
    val THEME_BRAND = stringPreferencesKey("theme_brand")
    val SURFACE_STYLE = stringPreferencesKey("surface_style")
    val ARTWORK_COLORS = booleanPreferencesKey("artwork_colors_enabled")
    val NAVIGATION_BLUR = stringPreferencesKey(NavigationBlurLevel.PREF_KEY)
    val CUSTOM_THEME_BRAND = stringPreferencesKey("custom_theme_brand")
    val CUSTOM_THEME_SURFACE = stringPreferencesKey("custom_theme_surface")
    val CUSTOM_THEME_DYNAMIC = booleanPreferencesKey("custom_theme_dynamic")
    val FONT_ROUNDNESS = stringPreferencesKey("font_roundness")
    val NAVIGATION_STYLE = stringPreferencesKey("navigation_style")
    val OPEN_APP_TO = stringPreferencesKey("open_app_to")
    val EXPLORE_DEFAULT_TAB = stringPreferencesKey(ExploreDefaultTab.PREF_KEY)
    val SUBSCRIPTIONS_DEFAULT_TAB = stringPreferencesKey(SubscriptionsDefaultTab.PREF_KEY)
    val SUBSCRIPTIONS_TAB_STYLE = stringPreferencesKey(SubscriptionsTabStyle.PREF_KEY)
    val FULL_PLAYER_STYLE = stringPreferencesKey(FullPlayerStyle.PREF_KEY)
    val HERO_CARD_STYLE = stringPreferencesKey(HeroCardStyle.PREF_KEY)
    val HERO_COVER_SHADE = stringPreferencesKey(HeroCoverShade.PREF_KEY)
    val HERO_TIDE_PROGRESS = stringPreferencesKey(HeroTideProgress.PREF_KEY)
    val HAS_DISMISSED_REGION_NUDGE = androidx.datastore.preferences.core.booleanPreferencesKey("has_dismissed_region_nudge")
    val HAS_DISMISSED_EXPLORE_REGION_NUDGE = androidx.datastore.preferences.core.booleanPreferencesKey("has_dismissed_explore_region_nudge")
    val WAS_INITIAL_REGION_MATCH = androidx.datastore.preferences.core.booleanPreferencesKey("was_initial_region_match")
    val SUBSCRIPTION_SORT = stringPreferencesKey("subscription_sort")

    /** The last monthly listening story opened ("2026-10"). */
    val SEEN_LISTENING_STORY = stringPreferencesKey("seen_listening_story")
    val SUBSCRIPTION_FOLDER_SORT = stringPreferencesKey("subscription_folder_sort")
    val SUBSCRIPTION_INTRA_FOLDER_SORT = stringPreferencesKey("subscription_intra_folder_sort")
    val SUBSCRIPTION_MANUAL_ORDER = stringPreferencesKey("subscription_manual_order")
    val SUBSCRIPTION_FOLDER_MANUAL_ORDER = stringPreferencesKey("subscription_folder_manual_order")
    val HOME_PINNED_PODCAST_IDS = stringPreferencesKey("home_pinned_podcast_ids")
    val LIBRARY_SHOW_ORDER = stringPreferencesKey("library_show_order")
    val LEGACY_RSS_REPAIR_VERSION =
        intPreferencesKey("legacy_rss_repair_version")
    val LEGACY_RSS_REPAIR_PENDING_OLD_ID =
        stringPreferencesKey("legacy_rss_repair_pending_old_id")
    val LEGACY_RSS_REPAIR_PENDING_NEW_ID =
        stringPreferencesKey("legacy_rss_repair_pending_new_id")
    val LATEST_EPISODES_SORT_USE_SMART = androidx.datastore.preferences.core.booleanPreferencesKey("latest_episodes_sort_use_smart")
    val SKIP_BEHAVIOR = stringPreferencesKey("skip_behavior")
    val PLAYBACK_SPEED = androidx.datastore.preferences.core.floatPreferencesKey("playback_speed")
    val TRIM_SILENCE_ENABLED = androidx.datastore.preferences.core.booleanPreferencesKey("trim_silence_enabled")
    val SKIP_BEGINNING_MS = androidx.datastore.preferences.core.longPreferencesKey("skip_beginning_ms")
    val SKIP_ENDING_MS = androidx.datastore.preferences.core.longPreferencesKey("skip_ending_ms")
    val SEEK_BACKWARD_MS = androidx.datastore.preferences.core.longPreferencesKey("seek_backward_ms")
    val SEEK_FORWARD_MS = androidx.datastore.preferences.core.longPreferencesKey("seek_forward_ms")
    val REWIND_ON_RESUME_MS = androidx.datastore.preferences.core.longPreferencesKey("rewind_on_resume_ms")
    val MINI_PLAYER_SEEK_BUTTONS_ENABLED = androidx.datastore.preferences.core.booleanPreferencesKey("mini_player_seek_buttons_enabled")
    val HIDE_COMPLETED_IN_FEEDS = androidx.datastore.preferences.core.booleanPreferencesKey("hide_completed_in_feeds")
    val HIDE_COMPLETED_IN_SHOW_DETAILS = androidx.datastore.preferences.core.booleanPreferencesKey("hide_completed_in_show_details")
    val EPISODE_TITLES_ONLY = androidx.datastore.preferences.core.booleanPreferencesKey("episode_titles_only")
    val HIDE_COMPLETED_IN_HOME = androidx.datastore.preferences.core.booleanPreferencesKey("hide_completed_in_home")
    val HIDE_COMPLETED_IN_SUBS = androidx.datastore.preferences.core.booleanPreferencesKey("hide_completed_in_subs")
    val SUBSCRIPTIONS_GRID_VIEW = androidx.datastore.preferences.core.booleanPreferencesKey("subscriptions_grid_view")
    val RESTART_FORGOTTEN_EPISODES =
        androidx.datastore.preferences.core.booleanPreferencesKey("restart_forgotten_episodes")
    val HAS_DISMISSED_HOME_IMPORT_BANNER = androidx.datastore.preferences.core.booleanPreferencesKey("has_dismissed_home_import_banner")
    val BRIEFING_DISMISSED_DATE = stringPreferencesKey("briefing_dismissed_date")
    val BRIEFING_DEFAULT_EDITION = stringPreferencesKey("briefing_default_edition")
    val BRIEFING_DISMISSED_FOREVER = androidx.datastore.preferences.core.booleanPreferencesKey("briefing_dismissed_forever")
    val OVERRIDDEN_REC_PODCAST_ID = stringPreferencesKey("overridden_rec_podcast_id")
    val SMART_DOWNLOADS_ENABLED = androidx.datastore.preferences.core.booleanPreferencesKey("smart_downloads_enabled")
    val SMART_DOWNLOADS_MAX_EPISODES = androidx.datastore.preferences.core.intPreferencesKey("smart_downloads_max_episodes")
    val SMART_DOWNLOADS_STORAGE_BUDGET = androidx.datastore.preferences.core.longPreferencesKey("smart_downloads_storage_budget")
    val SMART_DOWNLOADS_WIFI_ONLY = androidx.datastore.preferences.core.booleanPreferencesKey("smart_downloads_wifi_only")
    val SMART_DOWNLOADS_CHARGING_ONLY = androidx.datastore.preferences.core.booleanPreferencesKey("smart_downloads_charging_only")
    val SMART_DOWNLOADS_CLEANUP_RULE = stringPreferencesKey("smart_downloads_cleanup_rule")
    val SMART_DOWNLOADS_LAST_SYNC_TIME = androidx.datastore.preferences.core.longPreferencesKey("smart_downloads_last_sync_time")
    val AUTO_DOWNLOAD_WIFI_ONLY = androidx.datastore.preferences.core.booleanPreferencesKey("auto_download_wifi_only")
    val AUTO_DOWNLOAD_MAX_EPISODES = androidx.datastore.preferences.core.intPreferencesKey("auto_download_max_episodes")
    val AUTO_DOWNLOAD_DELETE_COMPLETED = androidx.datastore.preferences.core.booleanPreferencesKey("auto_download_delete_completed")
    val HOME_MIX_MODE = stringPreferencesKey("home_mix_mode")
    val SAME_SHOW_QUEUE_ONLY =
        androidx.datastore.preferences.core
            .booleanPreferencesKey("same_show_queue_only")
    val CLOSE_PLAYER_AT_QUEUE_END =
        androidx.datastore.preferences.core
            .booleanPreferencesKey("close_player_at_queue_end")
    val HOME_SHORTCUTS_IN_LIBRARY =
        androidx.datastore.preferences.core
            .booleanPreferencesKey("home_shortcuts_in_library")
    val WIDGET_APPEARANCE = stringPreferencesKey("widget_appearance")
    val WIDGET_SHOWS_ARTWORK = stringPreferencesKey("widget_shows_artwork")
    val AUTO_ORGANIZE_FOLDERS_ENABLED =
        androidx.datastore.preferences.core
            .booleanPreferencesKey("auto_organize_folders_enabled")

    /** Look auto-organize gives new genre folders: a FolderDisplaySize name, or absent to choose by size. */
    val AUTO_ORGANIZE_FOLDER_SIZE = stringPreferencesKey("auto_organize_folder_size")
    val AUTO_ORGANIZE_TILE_COVERS = androidx.datastore.preferences.core.booleanPreferencesKey("auto_organize_tile_covers")
}
