package cx.aswin.boxlore.feature.explore.lore

import java.text.Normalizer
import kotlin.math.max
import kotlin.math.min

/** The rest of a question set at [size]: the width of each line, and whether a word had to be split. */
internal data class LoreLines(val widths: List<Float>, val size: Float, val splitsWord: Boolean) {
    val lineHeight: Float get() = size * LORE_LINE_HEIGHT
    val height: Float get() = widths.size * lineHeight
}

/** The big word at [size], drawn at [stretch] percent of the font's normal width. */
internal data class LoreWord(val size: Float, val stretch: Int, val width: Float)

/** Measures text in the font it is drawn in. All sizes are in dp. */
internal interface LoreRuler {
    /** How wide [word] is for each dp of its size, at [stretch] percent. */
    fun wordWidth(word: String, stretch: Int): Float

    fun lines(text: String, size: Float, maxWidth: Float): LoreLines
}

/**
 * The room a question has. [side] is the shape's size when it carries the whole question, 0 when the
 * window is too small for that. [pageWidth] by [pageHeight] is the space for a question set on the
 * page instead, which also holds the show's row when [sourceHeight] isn't 0.
 */
internal data class LoreRoom(val side: Float, val pageWidth: Float, val pageHeight: Float, val sourceHeight: Float)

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
internal class LoreFitter(private val ruler: LoreRuler) {
    private data class Request(val slide: LoreSlide, val scale: LoreTextScale, val room: LoreRoom)

    private val known = object : LinkedHashMap<Request, LoreFit>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Request, LoreFit>) = size > CACHED
    }

    /** [roomAt] gives the room at a text scale, since larger text takes more of the page around the shape. */
    fun fit(slide: LoreSlide, scale: LoreTextScale, roomAt: (Float) -> LoreRoom): LoreFit {
        val room = roomAt(scale.smallest)
        return known.getOrPut(Request(slide, scale, room)) {
            var floor = 0f
            for (step in TextSteps) {
                if (step >= scale.smallest - STEP_TOLERANCE) break
                floor = fitAt(slide, LoreTextScale(min(step, scale.question), step), roomAt(step), floor).questionSize
            }
            fitAt(slide, scale, room, floor)
        }
    }

    /** The next question's first word in its button, [side] across; null when no readable size fits. */
    fun inButton(slide: LoreSlide, side: Float, largest: Float): LoreWord? {
        for (size in sizes(largest, BUTTON_SMALLEST)) {
            for (stretch in ButtonStretches) {
                val word = LoreWord(size, stretch, ruler.wordWidth(slide.word, stretch) * size)
                if (holds(slide.look, side, word.width, -side * BUTTON_WORD_TOP, size, BUTTON_SPACE)) return word
            }
        }
        return null
    }

    private fun fitAt(slide: LoreSlide, scale: LoreTextScale, room: LoreRoom, floor: Float): LoreFit {
        // Larger shapes take larger text, less than in proportion.
        val growth = 1f + ((room.side - PHONE_SIDE) / GROWTH_SPAN).coerceIn(0f, 1f) * GROWTH
        val largest = max(BASE_SIZE * scale.question * growth, floor)
        val smallest = max(SMALLEST_SIZE * scale.smallest, floor).coerceAtMost(largest)
        return (if (room.side >= SMALLEST_SIDE) inside(slide, room.side, largest, smallest) else null)
            ?: onPage(slide, room, max(BASE_SIZE * scale.question, floor), smallest)
    }

    private fun inside(slide: LoreSlide, side: Float, largest: Float, smallest: Float): LoreFit.Inside? {
        for (size in sizes(largest, smallest)) {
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
            .mapNotNull { share -> wordOf(slide.word, side * WORD_SHARE, side * share, SMALLEST_WORD) }
            .takeWhile { word -> word.size >= size * WORD_LEAD }
            .firstNotNullOfOrNull { word -> seat(slide, side, word, lines) }

    /** Word and question as one block, nudged up or down until every part of it clears the edge. */
    private fun seat(slide: LoreSlide, side: Float, word: LoreWord, lines: LoreLines): LoreFit.Inside? {
        val ink = inkOf(slide.word)
        val wordHeight = word.size * (ink.above + ink.below)
        val gap = if (lines.widths.isEmpty()) 0f else max(SMALLEST_GAP, side * GAP_SHARE)
        val height = wordHeight + gap + lines.height
        val space = max(SMALLEST_SPACE, side * SPACE_SHARE)
        for (nudge in Nudges) {
            val top = -height / 2f + nudge * side / NUDGE_SIDE
            val questionTop = top + wordHeight + gap
            val clear = holds(slide.look, side, word.width, top, wordHeight, space) &&
                lines.widths.withIndex().all { (row, width) ->
                    holds(slide.look, side, width, questionTop + row * lines.lineHeight, lines.lineHeight, space)
                }
            if (clear) return LoreFit.Inside(side, word, top, questionTop, lines)
        }
        return null
    }

    private fun onPage(slide: LoreSlide, room: LoreRoom, largest: Float, smallest: Float): LoreFit.OnPage {
        val source = if (room.sourceHeight > 0f) PAGE_SOURCE_ABOVE + room.sourceHeight + PAGE_SOURCE_BELOW else 0f
        // First keep the show in view too, then the question alone.
        return wholeOnPage(slide, room, sizes(largest, smallest), reserved = source)
            ?: wholeOnPage(slide, room, sizes(largest, smallest), reserved = 0f)?.copy(scrolls = true)
            ?: scrollingOnPage(slide, room, sizes(largest, smallest), source)
    }

    /** The question whole under the largest shape that leaves [reserved] free, null when none does. */
    private fun wholeOnPage(slide: LoreSlide, room: LoreRoom, sizes: Sequence<Float>, reserved: Float): LoreFit.OnPage? =
        SmallSides.asSequence().filter { it <= room.pageWidth }.firstNotNullOfOrNull { side ->
            badgeOf(slide, side)?.let { (word, top) ->
                sizes.map { linesOf(slide.rest, it, room.pageWidth) }
                    .firstOrNull { !it.splitsWord && side + PAGE_GAP + it.height + reserved <= room.pageHeight }
                    ?.let { LoreFit.OnPage(side, word, top, slide.rest, it, scrolls = false) }
            }
        }

    /** Nothing fits whole, so the page scrolls. A very short window drops the shape to show more words. */
    private fun scrollingOnPage(slide: LoreSlide, room: LoreRoom, sizes: Sequence<Float>, source: Float): LoreFit.OnPage {
        val side = SmallSides.last()
        val badge = if (room.pageHeight >= SHAPE_WORTH_IT) badgeOf(slide, side) else null
        val text = if (badge == null) slide.sentence else slide.rest
        val shape = if (badge == null) 0f else side + PAGE_GAP
        // Long words may only fit at the smallest size; past that they break rather than run off the page.
        val whole = if (badge != null) null else sizes.map { linesOf(text, it, room.pageWidth) }.firstOrNull { !it.splitsWord && it.height + source <= room.pageHeight }
        val lines = whole ?: linesOf(text, sizes.last(), room.pageWidth)
        val scrolls = shape + lines.height + source > room.pageHeight
        return LoreFit.OnPage(if (badge == null) 0f else side, badge?.first, badge?.second ?: 0f, text, lines, scrolls)
    }

    /** The word alone in a small shape, and where its top goes; null when no size of it fits. */
    private fun badgeOf(slide: LoreSlide, side: Float): Pair<LoreWord, Float>? {
        val ink = inkOf(slide.word)
        val space = max(BADGE_SPACE, side * BADGE_SPACE_SHARE)
        for (size in sizes(side * BADGE_WORD_HEIGHT, max(side * BADGE_WORD_LEAST, BADGE_SMALLEST_WORD))) {
            val height = size * (ink.above + ink.below)
            for (stretch in LoreStretches) {
                val width = ruler.wordWidth(slide.word, stretch) * size
                val top = BadgeNudges.map { -height / 2f + it * side / BADGE_NUDGE_SIDE }
                    .firstOrNull { holds(slide.look, side, width, it, height, space) }
                if (top != null) return LoreWord(size, stretch, width) to top
            }
        }
        return null
    }

    private fun holds(look: LoreLook, side: Float, width: Float, top: Float, height: Float, space: Float): Boolean {
        val reach = side / 2f
        val above = space * SPACE_ABOVE
        return look.outline.holds((width / 2f + space) / reach, (top - above) / reach, (top + height + above) / reach)
    }

    /** The largest [word] that fits, wide letters first: they are squeezed before they are made smaller. */
    private fun wordOf(word: String, maxWidth: Float, maxSize: Float, minSize: Float): LoreWord? {
        var size = maxSize
        while (size >= minSize) {
            val stretch = LoreStretches.firstOrNull { ruler.wordWidth(word, it) * size <= maxWidth }
            if (stretch != null) return LoreWord(size, stretch, ruler.wordWidth(word, stretch) * size)
            size -= WORD_STEP
        }
        return null
    }

    private fun linesOf(text: String, size: Float, maxWidth: Float): LoreLines =
        if (text.isEmpty()) LoreLines(emptyList(), size, splitsWord = false) else ruler.lines(text, size, maxWidth)

    private fun sizes(largest: Float, smallest: Float): Sequence<Float> =
        generateSequence(largest) { size -> if (size <= smallest) null else max(size - SIZE_STEP, smallest) }

    private companion object {
        const val CACHED = 48
        val TextSteps = listOf(1f, 1.15f, 1.3f, 1.5f, 1.75f)
        const val STEP_TOLERANCE = 0.01f

        const val BASE_SIZE = 30f
        const val SMALLEST_SIZE = 20f
        const val SIZE_STEP = 1f
        const val PHONE_SIDE = 392f
        const val GROWTH_SPAN = 268f
        const val GROWTH = 0.34f

        const val MAX_LINES_INSIDE = 4
        const val WORD_SHARE = 0.74f
        const val WORD_LEAD = 1.7f
        const val WORD_STEP = 2f
        const val SMALLEST_WORD = 34f
        val WordHeights = listOf(0.42f, 0.38f, 0.34f, 0.30f, 0.26f)
        const val SMALLEST_GAP = 10f
        const val GAP_SHARE = 0.035f
        const val SMALLEST_SPACE = 9f
        const val SPACE_SHARE = 0.034f
        const val SPACE_ABOVE = 0.8f
        val Nudges = listOf(0f, -6f, 6f, -12f, 12f, -18f, 18f, -26f, 26f)
        const val NUDGE_SIDE = 392f

        val SmallSides = listOf(236f, 196f, 164f, 138f, 118f, 100f)
        const val SHAPE_WORTH_IT = 200f
        const val BADGE_WORD_HEIGHT = 0.46f
        const val BADGE_WORD_LEAST = 0.07f
        const val BADGE_SMALLEST_WORD = 11f
        const val BADGE_SPACE = 9f
        const val BADGE_SPACE_SHARE = 0.05f
        val BadgeNudges = listOf(0f, -8f, 8f, -16f, 16f)
        const val BADGE_NUDGE_SIDE = 236f

        const val BUTTON_SMALLEST = 10f
        const val BUTTON_WORD_TOP = 0.26f
        const val BUTTON_SPACE = 3f
        val ButtonStretches = listOf(100, 90, 80, 75)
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

/** The widths the big word can be set in, percent of normal, widest first. */
internal val LoreStretches = listOf(151, 140, 130, 120, 110, 100, 90, 80, 75)
