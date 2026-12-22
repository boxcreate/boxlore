package cx.aswin.boxlore.feature.history

import cx.aswin.boxlore.core.analytics.AnalyticsHelper

/** One visit to Listening history: how long it lasted and what was done, sent once as the screen stops. */
class HistoryVisit {
    private var startedAt = 0L
    internal var episodesOpened = 0
    internal var itemsDeleted = 0

    internal fun start() {
        if (startedAt == 0L) startedAt = System.currentTimeMillis()
    }

    internal fun trackExit() {
        if (startedAt == 0L) return
        AnalyticsHelper.trackLibraryHistorySession(
            timeSpentSeconds = (System.currentTimeMillis() - startedAt) / 1000f,
            episodesClickedCount = episodesOpened,
            itemsDeletedCount = itemsDeleted,
        )
        startedAt = 0L
    }
}
