package cx.aswin.boxlore.feature.home.logic

import cx.aswin.boxlore.core.playback.UnfinishedTidyUpAction
import kotlin.math.abs

/** When Home's unfinished-episodes card shows and the list's swipe hint goes away. Pure. */
internal object UnfinishedCardLogic {
    /** The card needs at least this many idle unfinished episodes. */
    const val MIN_EPISODES = 3

    /** The card's × hides it for this long. */
    const val HIDE_FOR_MS = 14L * 24L * 60L * 60L * 1_000L

    /** The swipe hint shows until the listener has swiped this many rows. */
    const val SWIPES_BEFORE_HINT_GOES = 3

    fun showsCard(episodeCount: Int, hiddenUntilMs: Long, nowMs: Long): Boolean = episodeCount >= MIN_EPISODES && nowMs >= hiddenUntilMs

    fun showsSwipeHint(swipeCount: Int): Boolean = swipeCount < SWIPES_BEFORE_HINT_GOES
}

/** What a sideways drag on a row of the unfinished list does once let go. Pure. */
internal object UnfinishedSwipeLogic {
    /** A drag shorter than this share of the row's width springs back. */
    const val THRESHOLD = 0.4f

    /** Right ([offsetPx] above 0) marks the episode played, left archives it; null below the threshold. */
    fun actionFor(offsetPx: Float, widthPx: Float): UnfinishedTidyUpAction? = when {
        widthPx <= 0f || abs(offsetPx) < widthPx * THRESHOLD -> null
        offsetPx > 0f -> UnfinishedTidyUpAction.MARK_PLAYED
        else -> UnfinishedTidyUpAction.NOT_FOR_ME
    }
}

/**
 * Lets the unfinished episodes be read again once per Home ranking pass ([HomeRankingPlan.discoveryPass]),
 * never per playback tick or synced history row: Home's pipeline runs on every progress save, but
 * the ranking pass only moves when Home ranks ([HomeYourShowsRanker]).
 */
internal class HomeTidyUpRefreshGate {
    private var lastPass: Long? = null

    @Synchronized
    fun shouldRefresh(rankingPass: Long): Boolean {
        if (lastPass == rankingPass) return false
        lastPass = rankingPass
        return true
    }
}
