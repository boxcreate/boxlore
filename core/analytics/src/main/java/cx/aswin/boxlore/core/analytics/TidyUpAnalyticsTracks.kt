package cx.aswin.boxlore.core.analytics

/**
 * Home's tidy-up of unfinished episodes: one `unfinished_tidy_up` per listener action or automatic
 * clean-up run, never per episode or per playback tick.
 *
 * Called directly, not through [AnalyticsHelper]: that file is past the source-size limit.
 */
object TidyUpAnalyticsTracks {
    /**
     * [action] is one of `mark_all`, `start_over_all`, `swipe_played`, `swipe_not_for_me`,
     * `menu_played`, `menu_not_for_me`, `menu_start_over`, `undo`, `hide_card`, `auto_cleanup_on`
     * or `auto_cleanup_ran`; [episodeCount] is how many episodes it changed; [source] is where it
     * happened (`card`, `list`, `question`, `auto`).
     */
    fun trackUnfinishedTidyUp(action: String, episodeCount: Int, source: String) = AnalyticsEmit.event(
        "unfinished_tidy_up",
        mapOf("action" to action, "episode_count" to episodeCount, "source" to source),
    )
}
