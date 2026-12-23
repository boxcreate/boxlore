package cx.aswin.boxlore.feature.player.v2.logic

import cx.aswin.boxlore.core.model.Chapter
import cx.aswin.boxlore.core.prefs.FullPlayerStyle

/** The full player's expressive looks; Standard has its own layout and is not one of them. */
internal enum class PlayerLook { SHAPES, STACK, HEADLINE, STAGE, WHEEL }

/** The look for a saved [style], or null for Standard and bunpod, which have their own bodies. Video keeps Standard's viewing, audio-only and full-screen controls. */
internal fun expressivePlayerLook(style: String, isVideo: Boolean): PlayerLook? = if (isVideo) {
    null
} else {
    when (FullPlayerStyle.sanitize(style)) {
        FullPlayerStyle.SHAPES -> PlayerLook.SHAPES
        FullPlayerStyle.STACK -> PlayerLook.STACK
        FullPlayerStyle.HEADLINE -> PlayerLook.HEADLINE
        FullPlayerStyle.STAGE -> PlayerLook.STAGE
        FullPlayerStyle.WHEEL -> PlayerLook.WHEEL
        else -> null
    }
}

/** Whole minutes left, partial minutes rounded up; zero at the end or with an unknown length. */
internal fun remainingMinutes(durationMs: Long, positionMs: Long): Long {
    val duration = durationMs.coerceAtLeast(0L)
    val remaining = duration - positionMs.coerceIn(0L, duration)
    return (remaining + 59_999L) / 60_000L
}

/** Ties a dash or bar between words to the word before it, so a wrapped title never starts a line with one. */
internal fun keepDashesWithWords(title: String): String = LOOSE_DASH.replace(title, "\u00A0$1 ")

private val LOOSE_DASH = Regex(" ([-–—|]) ")

/** Chapter starts inside the episode as shares of its length, for marks on a progress bar. The first chapter needs none. */
internal fun chapterFractions(chapters: List<Chapter>, durationMs: Long): List<Float> {
    if (durationMs <= 0L) return emptyList()
    return chapters.map { (it.startTime * 1000).toLong() }.filter { it in 1 until durationMs }.map { it.toFloat() / durationMs }
}

/** Which of Stage's shapes to show: a new one with each chapter, or six across an episode without chapters. */
internal fun stageShapeStep(chapters: List<Chapter>, positionMs: Long, durationMs: Long): Int = when {
    chapters.size > 1 -> chapters.indexOfLast { (it.startTime * 1000).toLong() <= positionMs }.coerceAtLeast(0)
    durationMs <= 0L -> 0
    else -> (playbackFraction(positionMs, durationMs) * SHAPES_PER_EPISODE).toInt().coerceAtMost(SHAPES_PER_EPISODE - 1)
}

private const val SHAPES_PER_EPISODE = 6

/** A title as a headline and, where it has one, the line that explains it. */
internal data class HeadlineWords(val lead: String, val rest: String? = null)

/**
 * "The 2027 Reset: 7 Questions to Ask" reads as a headline and a line below it. A title is parted only
 * after a few real words, so "Ep. 12: Rain" stays whole, and never when the headline would be long itself.
 */
internal fun headlineWords(title: String): HeadlineWords {
    val whole = title.trim()
    // The title may hold its dashes with spaces that do not break ([keepDashesWithWords]).
    TITLE_BREAK.findAll(whole.replace('\u00A0', ' ')).forEach { mark ->
        val lead = whole.substring(0, mark.range.first).trimEnd() + mark.value.filter { it in "?!？！" }
        val rest = whole.substring(mark.range.last + 1).trim()
        if (lead.length > LONGEST_LEAD || rest.count(Char::isLetter) < FEWEST_REST) return HeadlineWords(whole)
        if (realLetters(lead) >= FEWEST_LEAD) return HeadlineWords(lead, rest)
    }
    return HeadlineWords(whole)
}

/** The letters of [text] that aren't part of its numbering, like "Season 2, Ep. 12" or "S2E12". */
private fun realLetters(text: String): Int = WORD.findAll(text).map { it.value }
    .filterNot { it.lowercase() in NUMBERING || EPISODE_NUMBER.matches(it) }
    .sumOf { it.length }

private val TITLE_BREAK = Regex(": |：| [-–|—] |[?!] |[？！]+")
private val WORD = Regex("""[\p{L}\p{N}]+""")
private val NUMBERING = setOf("episode", "ep", "season", "part", "chapter", "no")
private val EPISODE_NUMBER = Regex("""(?i)(s\d+)?(e\d+)?|\d+""")
private const val LONGEST_LEAD = 46
private const val FEWEST_LEAD = 4
private const val FEWEST_REST = 6

/**
 * Notices one deliberate swipe, up or down ([upward]), that nothing else used. A swipe that scrolled
 * the page, a fling, and a drag the other way never count, and one swipe counts once.
 */
internal class PlayerSwipe(private val threshold: Float, private val upward: Boolean = true) {
    private var distance = 0f
    private var spent = false

    /** A swipe this way is under way. */
    val isActive: Boolean get() = distance > 0f

    fun drag(consumedY: Float, availableY: Float): Boolean {
        if (consumedY != 0f) spent = true
        val along = if (upward) -availableY else availableY
        if (!along.isFinite() || along <= 0f) {
            distance = 0f
            return false
        }
        distance += along
        if (spent || distance < threshold.coerceAtLeast(1f)) return false
        spent = true
        return true
    }

    /** A short swipe this way that ends faster than [least] was meant too. */
    fun flick(velocityY: Float, least: Float): Boolean = !spent && isActive && (if (upward) -velocityY else velocityY) >= least

    fun reset() {
        distance = 0f
        spent = false
    }
}
