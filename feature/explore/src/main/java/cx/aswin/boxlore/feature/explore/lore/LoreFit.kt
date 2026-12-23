package cx.aswin.boxlore.feature.explore.lore

import java.text.Normalizer
import kotlin.math.max
import kotlin.math.min

/** The rest of a question set at [size]: the width of each line, and whether a word had to be split. */
internal data class LoreLines(val widths: List<Float>, val size: Float, val splitsWord: Boolean, val leading: Float = LORE_LINE_HEIGHT) {
    val lineHeight: Float get() = size * leading
    val height: Float get() = widths.size * lineHeight
}

/** The big word at [size], drawn at [stretch] percent of the font's normal width. */
internal data class LoreWord(val size: Float, val stretch: Int, val width: Float)

/** Measures text in the font it is drawn in. All sizes are in dp. */
internal interface LoreRuler {
    /** How wide [word] is for each dp of its size, at [stretch] percent. */
    fun wordWidth(word: String, stretch: Int): Float

    fun lines(text: String, size: Float, maxWidth: Float, leading: Float = LORE_LINE_HEIGHT): LoreLines
}

/**
 * The room a question has. [side] is the shape's size when it carries the whole question, 0 when the
 * window is too small for that. [pageWidth] by [pageHeight] is the space for a question set on the
 * page instead, which also holds the episode's row when [sourceHeight] isn't 0. Turned over, the
 * shape or the page also has a way back [backHeight] tall, and the row takes [answerSource] on the page.
 */
internal data class LoreRoom(
    val side: Float,
    val pageWidth: Float,
    val pageHeight: Float,
    val sourceHeight: Float,
    val backHeight: Float,
    val answerSource: Float,
)

/** How much larger the phone's text setting makes the question's normal and smallest sizes. */
internal data class LoreTextScale(val question: Float, val smallest: Float)

/** Where a question's text goes. Positions are from the shape's middle, in dp. */
internal sealed interface LoreFit {
    /** The question's text size, which larger phone text never makes smaller. */
    val questionSize: Float

    /** Word and question share the shape. */
    data class Inside(val side: Float, val word: LoreWord, val wordTop: Float, val questionTop: Float, val lines: LoreLines) : LoreFit {
        override val questionSize: Float get() = lines.size
    }

    /**
     * The question sits on the page under a small shape holding the word. With a null [word] there is
     * no shape and [text] is the whole sentence. [scrolls] when the page is still too short for it.
     */
    data class OnPage(val side: Float, val word: LoreWord?, val wordTop: Float, val text: String, val lines: LoreLines, val scrolls: Boolean) : LoreFit {
        override val questionSize: Float get() = lines.size
    }
}

/**
 * Fits any question to any shape without a letter crossing its edge.
 *
 * The question starts large and steps down until every line clears the shape. If that would make it
 * too small it moves onto the page, under the largest shape that leaves room for it; only when none
 * does will the page scroll. Turning the phone's text up never makes the question smaller.
 */
internal class LoreFitter(private val ruler: LoreRuler, private val words: LoreWordFitter) {
    private val known = LoreRecent<LoreFit>()

    /** [roomAt] gives the room at a text scale, since larger text takes more of the page around the shape. */
    fun fit(slide: LoreSlide, scale: LoreTextScale, roomAt: (Float) -> LoreRoom): LoreFit {
        val room = roomAt(scale.smallest)
        return known.getOrPut(LoreFitRequest(slide, scale, room)) {
            var floor = 0f
            for (step in TextSteps) {
                if (step >= scale.smallest - STEP_TOLERANCE) break
                floor = fitAt(slide, LoreTextScale(min(step, scale.question), step), roomAt(step), floor).questionSize
            }
            fitAt(slide, scale, room, floor)
        }
    }

    private fun fitAt(slide: LoreSlide, scale: LoreTextScale, room: LoreRoom, floor: Float): LoreFit {
        val largest = max(BASE_SIZE * scale.question * loreGrowth(room.side), floor)
        val smallest = max(SMALLEST_SIZE * scale.smallest, floor).coerceAtMost(largest)
        return (if (room.side >= SMALLEST_SIDE) inside(slide, room.side, largest, smallest) else null)
            ?: onPage(slide, room, max(BASE_SIZE * scale.question, floor), smallest)
    }

    private fun inside(slide: LoreSlide, side: Float, largest: Float, smallest: Float): LoreFit.Inside? {
        for (size in loreSizes(largest, smallest)) {
            val lines = linesOf(slide.rest, size, side * LINE_SHARE)
            if (lines.widths.size <= MAX_LINES_INSIDE && !lines.splitsWord) {
                insideWith(slide, side, lines, size)?.let { return it }
            }
        }
        return null
    }

    /** The largest first word that fits above [lines], as long as it still leads the question. */
    private fun insideWith(slide: LoreSlide, side: Float, lines: LoreLines, size: Float): LoreFit.Inside? =
        WordHeights.asSequence()
            .mapNotNull { share -> words.largest(slide.word, side * WORD_SHARE, side * share) }
            .takeWhile { word -> word.size >= size * WORD_LEAD }
            .firstNotNullOfOrNull { word -> seat(slide, side, word, lines) }

    /** Word and question as one block, nudged up or down until every part of it clears the edge. */
    private fun seat(slide: LoreSlide, side: Float, word: LoreWord, lines: LoreLines): LoreFit.Inside? {
        val ink = inkOf(slide.word)
        val wordHeight = word.size * (ink.above + ink.below)
        val gap = if (lines.widths.isEmpty()) 0f else max(SMALLEST_GAP, side * GAP_SHARE)
        val height = wordHeight + gap + lines.height
        val space = loreEdgeSpace(side)
        for (nudge in Nudges) {
            val top = -height / 2f + nudge * side / PHONE_SIDE
            val questionTop = top + wordHeight + gap
            val clear = slide.look.holds(side, word.width, top, wordHeight, space) &&
                lines.widths.withIndex().all { (row, width) ->
                    slide.look.holds(side, width, questionTop + row * lines.lineHeight, lines.lineHeight, space)
                }
            if (clear) return LoreFit.Inside(side, word, top, questionTop, lines)
        }
        return null
    }

    private fun onPage(slide: LoreSlide, room: LoreRoom, largest: Float, smallest: Float): LoreFit.OnPage {
        val source = if (room.sourceHeight > 0f) PAGE_SOURCE_ABOVE + room.sourceHeight + PAGE_SOURCE_BELOW else 0f
        // First keep the show in view too, then the question alone.
        return wholeOnPage(slide, room, loreSizes(largest, smallest), reserved = source)
            ?: wholeOnPage(slide, room, loreSizes(largest, smallest), reserved = 0f)?.copy(scrolls = true)
            ?: scrollingOnPage(slide, room, loreSizes(largest, smallest), source)
    }

    /** The question whole under the largest shape that leaves [reserved] free, null when none does. */
    private fun wholeOnPage(slide: LoreSlide, room: LoreRoom, sizes: Sequence<Float>, reserved: Float): LoreFit.OnPage? =
        SmallSides.asSequence().filter { it <= room.pageWidth }.firstNotNullOfOrNull { side ->
            words.inSmallShape(slide, side)?.let { (word, top) ->
                sizes.map { linesOf(slide.rest, it, room.pageWidth) }
                    .firstOrNull { !it.splitsWord && side + PAGE_GAP + it.height + reserved <= room.pageHeight }
                    ?.let { LoreFit.OnPage(side, word, top, slide.rest, it, scrolls = false) }
            }
        }

    /** Nothing fits whole, so the page scrolls. A very short window drops the shape to show more words. */
    private fun scrollingOnPage(slide: LoreSlide, room: LoreRoom, sizes: Sequence<Float>, source: Float): LoreFit.OnPage {
        val side = SmallSides.last()
        val badge = if (room.pageHeight >= SHAPE_WORTH_IT) words.inSmallShape(slide, side) else null
        val text = if (badge == null) slide.sentence else slide.rest
        val shape = if (badge == null) 0f else side + PAGE_GAP
        // Long words may only fit at the smallest size; past that they break rather than run off the page.
        val whole = if (badge != null) null else sizes.map { linesOf(text, it, room.pageWidth) }.firstOrNull { !it.splitsWord && it.height + source <= room.pageHeight }
        val lines = whole ?: linesOf(text, sizes.last(), room.pageWidth)
        val scrolls = shape + lines.height + source > room.pageHeight
        return LoreFit.OnPage(if (badge == null) 0f else side, badge?.first, badge?.second ?: 0f, text, lines, scrolls)
    }

    private fun linesOf(text: String, size: Float, maxWidth: Float): LoreLines =
        if (text.isEmpty()) LoreLines(emptyList(), size, splitsWord = false) else ruler.lines(text, size, maxWidth)

    private companion object {
        val TextSteps = listOf(1f, 1.15f, 1.3f, 1.5f, 1.75f)
        const val STEP_TOLERANCE = 0.01f

        const val BASE_SIZE = 30f
        const val SMALLEST_SIZE = 20f

        const val MAX_LINES_INSIDE = 4
        const val WORD_SHARE = 0.74f
        const val WORD_LEAD = 1.7f
        val WordHeights = listOf(0.42f, 0.38f, 0.34f, 0.30f, 0.26f)
        const val SMALLEST_GAP = 10f
        const val GAP_SHARE = 0.035f
        val Nudges = listOf(0f, -6f, 6f, -12f, 12f, -18f, 18f, -26f, 26f)

        val SmallSides = listOf(236f, 196f, 164f, 138f, 118f, 100f)
        const val SHAPE_WORTH_IT = 200f
    }
}

/** How far a word's letters rise above its baseline and hang below it, for each dp of its size. */
internal data class LoreInk(val above: Float, val below: Float)

internal fun inkOf(word: String): LoreInk {
    val marked = Normalizer.normalize(word, Normalizer.Form.NFD).any { Character.getType(it) == Character.NON_SPACING_MARK.toInt() }
    val latin = word.all { !it.isLetter() || Character.UnicodeScript.of(it.code) == Character.UnicodeScript.LATIN }
    return when {
        // Another script: allow the font's whole line.
        !latin -> LoreInk(above = 0.98f, below = 0.29f)
        else -> LoreInk(above = if (marked) 1.01f else 0.75f, below = if (word.any { it in "gjpqyQçÇ,;" }) 0.21f else 0.02f)
    }
}

/** The space between the small shape and a question set on the page. */
internal const val PAGE_GAP = 14f

/** The space above and below the show's row where it follows a question set on the page. */
internal const val PAGE_SOURCE_ABOVE = 16f
internal const val PAGE_SOURCE_BELOW = 8f

/** The smallest shape that still carries a whole question; below it the question goes on the page. */
internal const val SMALLEST_SIDE = 220f

/** The widest a question's lines get inside its shape. */
internal const val LINE_SHARE = 0.8f

internal const val LORE_LINE_HEIGHT = 1.14f

/** A hint is read, not glanced at, so its lines sit further apart. */
internal const val ANSWER_LINE_HEIGHT = 1.24f

/** The widths the big word can be set in, percent of normal, widest first. */
internal val LoreStretches = listOf(151, 140, 130, 120, 110, 100, 90, 80, 75)

/** One question to fit: everything its place depends on. */
internal data class LoreFitRequest(val slide: LoreSlide, val scale: LoreTextScale, val room: LoreRoom)

/** Keeps the places worked out last. */
internal class LoreRecent<T> : LinkedHashMap<LoreFitRequest, T>(16, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<LoreFitRequest, T>) = size > 48
}

/** Larger shapes take larger text, less than in proportion. */
internal fun loreGrowth(side: Float): Float = 1f + ((side - PHONE_SIDE) / GROWTH_SPAN).coerceIn(0f, 1f) * GROWTH

/** Text sizes to try, from [largest] down to [smallest]. */
internal fun loreSizes(largest: Float, smallest: Float, step: Float = 1f): Sequence<Float> =
    generateSequence(largest) { size -> if (size <= smallest) null else max(size - step, smallest) }

/** Whether a line [width] wide between [top] and [height] under it stays [space] clear of the shape's edge. */
internal fun LoreLook.holds(side: Float, width: Float, top: Float, height: Float, space: Float): Boolean {
    val reach = side / 2f
    val above = space * SPACE_ABOVE
    return outline.holds((width / 2f + space) / reach, (top - above) / reach, (top + height + above) / reach)
}

/** The space kept between text and the edge of a shape [side] across. */
internal fun loreEdgeSpace(side: Float): Float = max(SMALLEST_SPACE, side * SPACE_SHARE)

/** The shape's size on a phone, which nudges up and down are measured on. */
internal const val PHONE_SIDE = 392f

private const val GROWTH_SPAN = 268f
private const val GROWTH = 0.34f
private const val SMALLEST_SPACE = 9f
private const val SPACE_SHARE = 0.034f
private const val SPACE_ABOVE = 0.8f
