package cx.aswin.boxlore.feature.library

/**
 * How a column of layers moves as the page scrolls by some pixels. The first layer stays where it is
 * while those after it slide up over each other, the last one with the finger; [gaps] says how far
 * each layer may close in on the one before it. Once all are closed, the page scrolls on as one.
 */
internal data class LibraryFold(val gaps: List<Float>) {
    private val total = gaps.sum()

    /** How much of every gap is closed, from 0 to 1. */
    fun closed(scroll: Int): Float = if (total <= 0f) 1f else (scroll / total).coerceIn(0f, 1f)

    /** How far the layer at [index] has moved up the screen; 0 is the column's first. */
    fun moved(index: Int, scroll: Int): Float = gaps.take(index).sum() * closed(scroll) + (scroll - total).coerceAtLeast(0f)

    /** The layer that shows at [y] down the screen, given where each one [starts] on the page. */
    fun layerAt(y: Int, scroll: Int, starts: List<Int>): Int = starts.indices.lastOrNull { starts[it] - moved(it, scroll) <= y } ?: 0
}
