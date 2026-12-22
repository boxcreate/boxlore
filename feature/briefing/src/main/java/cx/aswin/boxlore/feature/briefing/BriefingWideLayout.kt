package cx.aswin.boxlore.feature.briefing

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.layout.BoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.layout.BoxloreWindowWidth
import cx.aswin.boxlore.core.designsystem.layout.foldSafeRegions

/**
 * How the Brief lays out its stories. Phones, the Fold 8 cover and portrait tablets keep one column
 * ([Column]). Wide windows, and phones on their side, put the edition at the start with the stories
 * scrolling beside it ([TwoPane]), where that leaves the stories a readable width.
 */
internal enum class BriefingLayoutMode {
    Column,
    TwoPane,
    ;

    companion object {
        fun of(widthDp: Float, heightDp: Float, shortPane: Boolean): BriefingLayoutMode {
            val window = BoxloreWindowLayout(widthDp, heightDp)
            val landscape = widthDp > heightDp
            val twoPane = when {
                shortPane || !window.usesTabletLayout -> landscape && widthDp >= BRIEFING_SIDEWAYS_MIN_DP
                // Expanded width (840dp and up) in any orientation, or a landscape window whose stories stay readable.
                else -> window.widthClass >= BoxloreWindowWidth.Expanded || (landscape && briefingStoryListRoom(widthDp) >= BRIEFING_STORY_LIST_MIN_DP)
            }
            return if (twoPane) TwoPane else Column
        }
    }
}

/** From this width a phone on its side has room for the edition and the stories side by side. */
private const val BRIEFING_SIDEWAYS_MIN_DP = 640f

/** The two-pane frame stops at this width; its start pane is 360-456dp, its stories 360-680dp. */
internal const val BRIEFING_TWO_PANE_MAX_WIDTH_DP = 1_200f
internal const val BRIEFING_START_PANE_MIN_DP = 360f
internal const val BRIEFING_START_PANE_MAX_DP = 456f
internal const val BRIEFING_STORY_LIST_MIN_DP = 360f
internal const val BRIEFING_STORY_LIST_MAX_DP = 680f

/** A phone on its side gives the edition a little less. */
private const val SIDEWAYS_START_PANE_MIN_DP = 304f
private const val SIDEWAYS_START_PANE_MAX_DP = 424f

/** The gap between the panes, and the space after the stories. */
private const val PANE_GAP_DP = 24f
internal const val BRIEFING_LIST_END_DP = 16f

/** The start pane's width in a two-pane frame [frameWidthDp] wide. */
internal fun briefingStartPaneWidth(frameWidthDp: Float, sideways: Boolean = false): Float =
    if (sideways) {
        (frameWidthDp * 0.46f).coerceIn(SIDEWAYS_START_PANE_MIN_DP, SIDEWAYS_START_PANE_MAX_DP)
    } else {
        (frameWidthDp * 0.46f).coerceIn(BRIEFING_START_PANE_MIN_DP, BRIEFING_START_PANE_MAX_DP)
    }

/** How wide the stories would be in two panes on a window [widthDp] wide. */
internal fun briefingStoryListRoom(widthDp: Float): Float {
    val frame = minOf(widthDp, BRIEFING_TWO_PANE_MAX_WIDTH_DP)
    return frame - briefingStartPaneWidth(frame) - PANE_GAP_DP - BRIEFING_LIST_END_DP
}

/** Where two panes split: the start pane's width and the gap before the stories. */
internal data class BriefingTwoPaneSplit(val start: Dp, val gap: Dp)

/**
 * The two panes' split. On a foldable held like a book, with the frame spanning the hinge, the start
 * pane ends at the hinge and the stories start after it, so no text crosses the fold; otherwise the
 * start pane takes a little under half of the frame, up to its cap. [frameLeftDp] is the frame's left
 * edge in the window.
 */
internal fun briefingTwoPaneSplit(window: BoxloreWindowLayout, frameLeftDp: Float, frameWidthDp: Float, rtl: Boolean, sideways: Boolean = false): BriefingTwoPaneSplit {
    val fallback = BriefingTwoPaneSplit(briefingStartPaneWidth(frameWidthDp, sideways).dp, PANE_GAP_DP.dp)
    if (!window.usesHingeSplit) return fallback
    val regions = window.foldSafeRegions().sortedBy { it.left }
    if (regions.size != 2) return fallback
    val frameRight = frameLeftDp + frameWidthDp
    val (first, second) = regions
    if (first.right <= frameLeftDp || second.left >= frameRight) return fallback
    val left = first.right - frameLeftDp
    val right = frameRight - second.left
    val start = if (rtl) right else left
    val list = (if (rtl) left else right) - BRIEFING_LIST_END_DP
    if (start < BRIEFING_START_PANE_MIN_DP - 40f || list < BRIEFING_STORY_LIST_MIN_DP - 40f) return fallback
    return BriefingTwoPaneSplit(start.dp, (second.left - first.right).dp)
}

/** Test tags of the two panes. */
internal const val BRIEFING_START_PANE_TAG = "briefing_start_pane"
internal const val BRIEFING_STORY_LIST_TAG = "briefing_story_list"
