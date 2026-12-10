package cx.aswin.boxlore.core.catalog

/**
 * Rollout switches passed in by the app from its PostHog flags so this module and the features
 * never read PostHog themselves (`ARCHITECTURE.md`: catalog does not depend on analytics).
 *
 * Added in P4 (own episode IDs, plan section 11 "P4: App v2 build", Rollback). [PodcastRepository]
 * reads [feedFirst] for the show-page source (P4 PR 16, [PodcastRepository.showPageSource]); the
 * daily address check and the one-time upgrade repair read theirs; Home and Explore read [homeServerRows]. The
 * defaults are what a build gets without the app's wiring (tests, previews): the feed-first show
 * page and Home's server rows off, every job on.
 */
data class RolloutSwitches(
    /**
     * Whether show pages read the show's own feed. False reads the server's list (`/v2/episodes`).
     * The app's value defaults off without a PostHog answer and stays fixed for the process, so a
     * mid-session flag reload never switches a page's episode source.
     *
     * LEGACY(own-ids): staged feed-first rollout. Remove at sunset step S7 (MIGRATION.md §6) once
     * `feed_first` has been at 100% for 30 days.
     */
    val feedFirst: () -> Boolean = { false },
    /**
     * Whether the one-time upgrade repair of saved feed addresses may run. False pauses it without
     * marking it done. The app's value uses the last saved answer while PostHog is starting, and
     * stays on without one.
     */
    val upgradeRepair: () -> Boolean = { true },
    /**
     * Whether followed shows get the daily address check. False pauses it without marking the day
     * done. The app's value uses the last saved answer while PostHog is starting, and stays on
     * without one.
     */
    val addressCheck: () -> Boolean = { true },
    /**
     * Whether Home's time-of-day section (header and rows) comes from boxlore's server
     * ([homeSection]) instead of the section built into the app. Off without the app's wiring; the
     * app's value defaults off without a PostHog answer and stays fixed for the process, so turning
     * it off takes effect at the next app start.
     */
    val homeServerRows: () -> Boolean = { false },
)
