package cx.aswin.boxlore.feature.explore.lore

import kotlin.math.max
import kotlin.math.min

/**
 * Where everything on the Lore page goes, in dp from the page's top start corner. [width] by
 * [height] is the page between the status bar and the app's own bars, and [top] is the height the
 * header (and any server cards under it) takes.
 *
 * Tall windows stack the shape, the show and the buttons. Wide ones put the shape on one side and
 * everything else beside it, whichever leaves the larger shape.
 */
internal data class LoreFrame(val width: Float, val height: Float, val top: Float, val actionsHeight: Float = loreActionsHeight(height)) {
    val sideBySide: Boolean = loreSitsSideBySide(width, height)

    /** The margin the header, the show and the buttons keep from the page's sides. */
    val margin: Float = if (width < NARROW) 16f else 24f

    val infoWidth: Float = if (sideBySide) infoWidthFor(width) else min(width - 2 * margin, MAX_COLUMN)
    val infoStart: Float = if (sideBySide) width - margin - infoWidth else (width - infoWidth) / 2f

    /** The width of the part of the page the shape is centred in. */
    private val shapeWidth: Float = if (sideBySide) infoStart else width
    val actionsTop: Float = height - actionsHeight

    /** Whether a tapped question turns over in place. Side by side its hint already shows; short windows have no room. */
    val opens: Boolean = !sideBySide && height - top - actionsHeight >= OPENS_FROM

    /** Windows this short have no room above and below the shape, so the arrows go beside it. */
    val arrowsBeside: Boolean = sideBySide && height - 2 * ARROW_ROOM < ARROWS_BESIDE_UNDER

    /** The episode's row: up to two lines of its name, then its length and show in [metaLines]. */
    fun sourceHeight(textScale: Float, metaLines: Int = loreMetaLines(textScale)): Float =
        max(COVER, (TITLE_LINE * TITLE_LINES + META_LINE * metaLines) * textScale)

    fun sourceTop(textScale: Float): Float = actionsTop - sourceGap - sourceHeight(textScale)

    private val sourceGap: Float = if (height - top >= ROOMY) 36f else 16f

    /** The shape's size when it carries the question; under [SMALLEST_SIDE] it can't. */
    fun side(textScale: Float): Float {
        val room = when {
            arrowsBeside -> min(shapeWidth - 2 * EDGE - ARROWS_BESIDE_WIDTH, height - 2 * EDGE_SHORT)
            sideBySide -> min(shapeWidth - 2 * EDGE, height - 2 * ARROW_ROOM)
            else -> min(width - 2 * EDGE, sourceTop(textScale) - top - 2 * ARROW_ROOM)
        }
        // Whole steps, so a bar sliding in or out beside the page doesn't refit the text on every frame.
        return (min(room, MAX_SIDE) / SIDE_STEP).toInt() * SIDE_STEP
    }

    fun centreX(): Float = if (arrowsBeside) (shapeWidth - ARROWS_BESIDE_WIDTH) / 2f else shapeWidth / 2f

    fun centreY(textScale: Float): Float = if (sideBySide) height / 2f else (top + sourceTop(textScale)) / 2f

    val pageTop: Float = if (sideBySide) PAGE_EDGE else top + PAGE_EDGE
    val pageBottom: Float = if (sideBySide) height - PAGE_EDGE else actionsTop - PAGE_EDGE
    val pageWidth: Float = if (sideBySide) shapeWidth - 2 * margin else infoWidth

    /** Where a question set on the page starts. */
    val pageStart: Float = if (sideBySide) margin else infoStart

    fun room(textScale: Float): LoreRoom = LoreRoom(
        side = side(textScale),
        pageWidth = pageWidth,
        pageHeight = max(0f, pageBottom - pageTop),
        // Side by side, the show has its own place next to the question.
        sourceHeight = if (sideBySide) 0f else sourceHeight(textScale),
        backHeight = backHeight(textScale),
        answerSource = answerSource(textScale),
    )

    /** The button that turns a question back over. */
    fun backHeight(textScale: Float): Float = max(TOUCH, BACK_LABEL * textScale + BACK_PADDING)

    /** The episode's row under a hint set on the page: large text needs the cover's room. */
    private fun answerSource(textScale: Float): Float =
        max(if (loreShowsCover(textScale)) COVER else 0f, (TITLE_LINE * TITLE_LINES + META_LINE) * textScale)

    companion object {
        const val COVER = 56f
        const val TITLE_LINES = 2
        const val ARROW_WIDTH = 40f
        const val ARROW_HEIGHT = 26f

        /** The arrow and the space on each side of it. */
        const val ARROW_ROOM = 38f
        const val ARROWS_BESIDE_WIDTH = 56f
        private const val ARROWS_BESIDE_UNDER = 260f
        private const val OPENS_FROM = 300f
        private const val TITLE_LINE = 24f
        private const val TOUCH = 48f
        private const val BACK_LABEL = 20f
        private const val BACK_PADDING = 24f
        private const val META_LINE = 21f
        private const val NARROW = 400f
        private const val ROOMY = 640f
        private const val EDGE = 10f
        private const val EDGE_SHORT = 4f
        private const val PAGE_EDGE = 8f
        private const val MAX_SIDE = 660f
        private const val SIDE_STEP = 4f
        private const val MAX_COLUMN = 560f
    }
}

/** The header's height: a 48dp button with 6dp above it. */
internal const val LORE_HEADER_HEIGHT = 54f

/** Above this text scale the show's line gets a second one. */
internal fun loreMetaLines(textScale: Float): Int = if (textScale > 1.15f) 2 else 1

/** Whether a hint set on the page still has the episode's cover under it. */
internal fun loreShowsCover(textScale: Float): Boolean = textScale <= 1.3f

/** The row of buttons: as tall as the next question's shape, smaller in a very short window. */
internal fun loreActionsHeight(height: Float): Float = if (height < 380f) 68f else 92f

private fun infoWidthFor(width: Float): Float = (width * 0.32f).coerceIn(264f, 352f)

/** Whether the shape is larger beside the rest of the page than above it. Text size never changes this. */
internal fun loreSitsSideBySide(width: Float, height: Float): Boolean {
    if (width < 560f) return false
    val beside = min(width - infoWidthFor(width) - 24f - 20f, height - 8f)
    val stacked = min(width - 20f, height - LORE_HEADER_HEIGHT - 16f - LoreFrame.COVER - loreActionsHeight(height) - 2 * LoreFrame.ARROW_ROOM)
    return beside > stacked
}
