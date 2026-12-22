package cx.aswin.boxlore.core.designsystem.briefing

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.res.pluralStringResource
import cx.aswin.boxlore.core.designsystem.R
import cx.aswin.boxlore.core.designsystem.text.currentLocale
import cx.aswin.boxlore.core.model.Chapter
import cx.aswin.boxlore.core.model.text.LocaleFormats
import java.util.Locale

/**
 * Where the Brief's stories sit in its audio. [durationMs] is the audio's length, or 0 until the
 * player knows it; [totalMs] then ends the last story [LAST_STORY_MS] after it starts.
 */
@Immutable
class BriefingTimeline(chapters: List<Chapter>, private val durationMs: Long) {
    private val starts: List<Long> = chapters.map { (it.startTime * 1000).toLong() }

    val storyCount: Int = starts.size

    val totalMs: Long = when {
        starts.isEmpty() -> durationMs.coerceAtLeast(0)
        durationMs > starts.last() -> durationMs
        else -> starts.last() + LAST_STORY_MS
    }

    /** The story at [positionMs]. Anything before the first story, such as a greeting, counts as the first. */
    fun storyAt(positionMs: Long): Int = starts.indexOfLast { positionMs + SEEK_SLACK_MS >= it }.coerceAtLeast(0)

    /** Where [story] starts playing. */
    fun startOf(story: Int): Long = starts[story]

    /** [story]'s share of the whole, the greeting included in the first; the shares add up to 1. */
    fun shareOf(story: Int): Float = if (totalMs <= 0) 0f else (endOf(story) - beginOf(story)).toFloat() / totalMs

    /** How much of [story] is heard at [positionMs], from 0 to 1. */
    fun heardOf(story: Int, positionMs: Long): Float {
        val begin = beginOf(story)
        val length = (endOf(story) - begin).coerceAtLeast(1)
        return ((positionMs - begin).toFloat() / length).coerceIn(0f, 1f)
    }

    /** The start of the story before the one at [positionMs]; the Brief's own start from the first. */
    fun previousFrom(positionMs: Long): Long = storyAt(positionMs).let { if (it == 0) 0L else starts[it - 1] }

    /** The start of the story after the one at [positionMs], or null on the last one. */
    fun nextFrom(positionMs: Long): Long? = starts.getOrNull(storyAt(positionMs) + 1)

    /** Whether [positionMs] is the end of the audio; never before the player knows its length. */
    fun isOverAt(positionMs: Long): Boolean = durationMs > 0 && positionMs >= durationMs - ENDED_WITHIN_MS

    private fun beginOf(story: Int): Long = if (story == 0) 0L else starts[story]

    private fun endOf(story: Int): Long = if (story == starts.lastIndex) totalMs else starts[story + 1]

    internal companion object {
        private const val LAST_STORY_MS = 30_000L

        /** Players stop a moment short of the end. */
        private const val ENDED_WITHIN_MS = 1_500L

        /** A seek can land a moment before its story; it still counts as that story. */
        const val SEEK_SLACK_MS = 250L
    }
}

/** A length in whole minutes, at least 1. */
fun briefingMinutes(totalMs: Long): Int = ((totalMs + 30_000L) / 60_000L).toInt().coerceAtLeast(1)

/** Whole minutes left of [totalMs] at [positionMs], counting a started minute, at least 1. */
fun briefingMinutesLeft(totalMs: Long, positionMs: Long): Int = ((totalMs - positionMs + 59_999L) / 60_000L).toInt().coerceAtLeast(1)

/** The Brief's length ("8 min") or, with [minutesLeft], what is left of it ("6 min left"). */
@Composable
fun briefingLengthText(totalMs: Long, minutesLeft: Int?): String {
    val length = LocaleFormats.duration((minutesLeft ?: briefingMinutes(totalMs)) * 60L, currentLocale())
    return if (minutesLeft == null) length else pluralStringResource(R.plurals.briefing_time_left, minutesLeft, length)
}

/** A place in the Brief as a clock ("1:15"). */
fun briefingClock(positionMs: Long): String {
    val seconds = positionMs / 1000
    return String.format(Locale.US, "%d:%02d", seconds / 60, seconds % 60)
}

/** Where [current] stands among [rows] rolling rows of [count]: the first row shown, one story before the current. */
fun briefingFirstRow(current: Int, count: Int, rows: Int): Int = (current - 1).coerceIn(0, (count - rows).coerceAtLeast(0))
