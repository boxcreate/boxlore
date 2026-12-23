package cx.aswin.boxlore.feature.explore.lore

import kotlin.math.max

/** Fits a word on its own: large at the start of a question, in a small shape, in a button or on a line. */
internal class LoreWordFitter(private val ruler: LoreRuler) {
    /** The largest [word] that fits, wide letters first: they are squeezed before they are made smaller. */
    fun largest(word: String, maxWidth: Float, maxSize: Float, stretches: List<Int> = LoreStretches): LoreWord? {
        var size = maxSize
        while (size >= SMALLEST_WORD) {
            val stretch = stretches.firstOrNull { ruler.wordWidth(word, it) * size <= maxWidth }
            if (stretch != null) return LoreWord(size, stretch, ruler.wordWidth(word, stretch) * size)
            size -= WORD_STEP
        }
        return null
    }

    /** The word alone in a small shape above a question set on the page; null when no size of it fits. */
    fun inSmallShape(slide: LoreSlide, side: Float): Pair<LoreWord, Float>? =
        within(slide, side, max(side * BADGE_WORD_LEAST, BADGE_SMALLEST_WORD), LoreStretches)

    private fun within(slide: LoreSlide, side: Float, smallest: Float, stretches: List<Int>): Pair<LoreWord, Float>? {
        val ink = inkOf(slide.word)
        val space = max(BADGE_SPACE, side * BADGE_SPACE_SHARE)
        for (size in loreSizes(side * BADGE_WORD_HEIGHT, smallest)) {
            val height = size * (ink.above + ink.below)
            for (stretch in stretches) {
                val width = ruler.wordWidth(slide.word, stretch) * size
                val top = BadgeNudges.map { -height / 2f + it * side / BADGE_NUDGE_SIDE }
                    .firstOrNull { slide.look.holds(side, width, it, height, space) }
                if (top != null) return LoreWord(size, stretch, width) to top
            }
        }
        return null
    }

    /**
     * The first word of [slide] in a small shape [side] across, and where its top goes: at its normal
     * width while that is large enough, then squeezed. Null when it doesn't fit at [smallest] or larger.
     */
    fun inBadge(slide: LoreSlide, side: Float, smallest: Float): Pair<LoreWord, Float>? {
        if (smallest > side * BADGE_WORD_HEIGHT) return null
        return within(slide, side, max(MARK_ROOMY, smallest), listOf(NORMAL_STRETCH)) ?: within(slide, side, smallest, SqueezedStretches)
    }

    /** [word] on a line of its own, no wider than [maxWidth]: squeezed first, then made smaller. */
    fun onLine(word: String, maxWidth: Float, largest: Float): LoreWord =
        largest(word, maxWidth, largest, SqueezedStretches)
            ?: LoreWord(SMALLEST_WORD, LoreStretches.last(), ruler.wordWidth(word, LoreStretches.last()) * SMALLEST_WORD)

    /** The next question's first word in its button, [side] across; null when no readable size fits. */
    fun inButton(slide: LoreSlide, side: Float, largest: Float): LoreWord? {
        for (size in loreSizes(largest, BUTTON_SMALLEST)) {
            for (stretch in ButtonStretches) {
                val word = LoreWord(size, stretch, ruler.wordWidth(slide.word, stretch) * size)
                if (slide.look.holds(side, word.width, -side * BUTTON_WORD_TOP, size, BUTTON_SPACE)) return word
            }
        }
        return null
    }

    private companion object {
        /** Smaller than this a first word no longer leads its question. */
        const val SMALLEST_WORD = 34f
        const val NORMAL_STRETCH = 100
        val SqueezedStretches = LoreStretches.filter { it <= NORMAL_STRETCH }
        const val MARK_ROOMY = 20f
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
        const val WORD_STEP = 2f
    }
}
