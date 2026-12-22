package cx.aswin.boxlore.feature.history

import cx.aswin.boxlore.core.analytics.AnalyticsHelper

/** One visit to Listening history: how long it lasted and what was done, sent once as the screen stops. */
class HistoryVisit internal constructor(
    private val now: () -> Long = System::currentTimeMillis,
    private val send: (seconds: Float, episodesOpened: Int, itemsDeleted: Int) -> Unit = AnalyticsHelper::trackLibraryHistorySession,
) {
    private var startedAt: Long? = null
    internal var episodesOpened = 0
    internal var itemsDeleted = 0

    internal fun start() {
        if (startedAt == null) startedAt = now()
    }

    internal fun trackExit() {
        val from = startedAt ?: return
        send((now() - from) / 1000f, episodesOpened, itemsDeleted)
        startedAt = null
        episodesOpened = 0
        itemsDeleted = 0
    }
}
