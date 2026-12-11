package cx.aswin.boxlore.core.analytics

/** The install's first launch, as one screen may claim it for its launch link's `is_first_open`. */
object FirstLaunch {
    /**
     * True once per process, for the screen created on the install's first launch, after
     * [AnalyticsHelper.trackFirstLaunchIfNecessary] has recorded it; false for every later screen.
     */
    fun claim(): Boolean = AnalyticsLocalState.claimFirstLaunch()
}
