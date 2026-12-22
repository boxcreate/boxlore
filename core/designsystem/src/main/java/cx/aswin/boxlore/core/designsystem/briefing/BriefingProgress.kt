package cx.aswin.boxlore.core.designsystem.briefing

import androidx.compose.runtime.Stable

/** How far the listener is in the Brief. [placeMs] moves while it plays, so read it where it is drawn. */
@Stable
class BriefingProgress(
    val timeline: BriefingTimeline,
    /** Started and not finished: one story is current. */
    val started: Boolean,
    /** Heard to the end. */
    val finished: Boolean,
    private val place: () -> Long,
) {
    val placeMs: Long get() = place()

    val currentStory: Int get() = timeline.storyAt(placeMs)

    /** Whole minutes left, or null while the Brief isn't under way. */
    val minutesLeft: Int? get() = if (started) briefingMinutesLeft(timeline.totalMs, placeMs) else null

    /** How much of [story] is heard, from 0 to 1. */
    fun heardOf(story: Int): Float = when {
        finished -> 1f
        !started -> 0f
        else -> timeline.heardOf(story, placeMs)
    }

    /** Where [story] stands while the listener is on [current]. */
    fun statusOf(story: Int, current: Int): BriefingStoryStatus = when {
        finished -> BriefingStoryStatus.Heard
        !started || story > current -> BriefingStoryStatus.Waiting
        story == current -> BriefingStoryStatus.Current
        else -> BriefingStoryStatus.Heard
    }

    /** How far the line is filled, in stories: 1.5 is halfway through the second. */
    fun reach(): Float = when {
        finished -> timeline.storyCount.toFloat()
        !started -> 0f
        else -> currentStory.let { it + heardOf(it) }
    }
}
