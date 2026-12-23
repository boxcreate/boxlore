package cx.aswin.boxlore.feature.explore.lore

import kotlin.math.max

/** Where the hint goes once a question is turned over. Positions are from the shape's middle, in dp. */
internal sealed interface LoreAnswerFit {
    val lines: LoreLines

    /** On the shape's other side, above the button on its lower edge. [width] is what its lines were broken at. */
    data class Inside(val side: Float, val top: Float, val width: Float, override val lines: LoreLines) : LoreAnswerFit

    /** On the page under the button, with the episode's row when [showsSource]. [scrolls] only when it is far too long. */
    data class OnPage(override val lines: LoreLines, val showsSource: Boolean, val scrolls: Boolean) : LoreAnswerFit
}

/** Fits a question's hint where the question was, once it is turned over. */
internal class LoreAnswerFitter(private val ruler: LoreRuler, private val questions: LoreFitter) {
    private val known = LoreRecent<LoreAnswerFit>()

    /**
     * Where the hint goes when [slide] is turned over, null without one. It takes the place its
     * question has: the shape's other side, or the page. A hint that can't be read inside the shape
     * goes on the page too, and gives up the episode's row before it scrolls.
     */
    fun fit(slide: LoreSlide, scale: LoreTextScale, roomAt: (Float) -> LoreRoom): LoreAnswerFit? {
        val text = slide.answer ?: return null
        val room = roomAt(scale.smallest)
        return known.getOrPut(LoreFitRequest(slide, scale, room)) {
            val smallest = ANSWER_SMALLEST * scale.smallest
            val largest = max(ANSWER_SIZE * scale.question, smallest)
            val question = questions.fit(slide, scale, roomAt)
            val inside = (question as? LoreFit.Inside)?.let {
                inside(text, slide.look, it.side, room, loreSizes(largest * loreGrowth(it.side), smallest, ANSWER_STEP))
            }
            inside ?: onPage(text, room, loreSizes(largest, ANSWER_SMALLEST_ON_PAGE * scale.smallest, ANSWER_STEP))
        }
    }

    private fun inside(text: String, look: LoreLook, side: Float, room: LoreRoom, sizes: Sequence<Float>): LoreAnswerFit.Inside? {
        val space = loreEdgeSpace(side)
        val lowest = side / 2f - room.backHeight - ANSWER_ABOVE_BUTTON
        for (size in sizes) {
            for (share in AnswerWidths) {
                val lines = ruler.lines(text, size, side * share, ANSWER_LINE_HEIGHT)
                if (lines.splitsWord) continue
                val top = AnswerNudges.map { -lines.height / 2f + it * side / PHONE_SIDE }.firstOrNull { top ->
                    top + lines.height <= lowest &&
                        lines.widths.withIndex().all { (row, width) ->
                        look.holds(side, width, top + row * lines.lineHeight, lines.lineHeight, space)
                    }
                }
                if (top != null) return LoreAnswerFit.Inside(side, top, side * share, lines)
            }
        }
        return null
    }

    private fun onPage(text: String, room: LoreRoom, sizes: Sequence<Float>): LoreAnswerFit.OnPage {
        val all = sizes.map { ruler.lines(text, it, room.pageWidth, ANSWER_LINE_HEIGHT) }.toList()
        val free = room.pageHeight - room.backHeight - PAGE_GAP
        val source = PAGE_SOURCE_ABOVE + room.answerSource + PAGE_SOURCE_BELOW
        fun largestIn(height: Float) = all.firstOrNull { !it.splitsWord && it.height <= height }
        return largestIn(free - source)?.let { LoreAnswerFit.OnPage(it, showsSource = true, scrolls = false) }
            ?: largestIn(free)?.let { LoreAnswerFit.OnPage(it, showsSource = false, scrolls = false) }
            // Only a word wider than the page, or a hint far longer than Lore writes, gets here.
            ?: all.last().let { LoreAnswerFit.OnPage(it, showsSource = it.height > free, scrolls = it.height > free) }
    }

    private companion object {
        const val ANSWER_SIZE = 32f
        const val ANSWER_SMALLEST = 18f
        const val ANSWER_SMALLEST_ON_PAGE = 16f
        const val ANSWER_STEP = 2f
        const val ANSWER_ABOVE_BUTTON = 8f
        val AnswerWidths = listOf(0.82f, 0.74f, 0.66f)

        /** Mostly upwards: the button takes the shape's lower edge. */
        val AnswerNudges = listOf(-14f, -22f, -30f, -6f, -40f, -50f, 2f, -60f)
    }
}
