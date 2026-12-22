package cx.aswin.boxlore.feature.home.campaign

import cx.aswin.boxlore.core.catalog.campaign.CampaignPillLayout
import kotlin.math.pow

/** What the pill draws at one slot width. */
enum class PillLook { ART, ART_TEXT, COMPACT, NONE }

/**
 * A box in dp from the pill's start edge. COMPACT mirrors for right-to-left; ART and ART_TEXT keep
 * their boxes from the left edge, since the art's pixels don't mirror.
 */
data class PillBox(val x: Float, val y: Float, val width: Float, val height: Float) {
    val end: Float get() = x + width
}

/**
 * Where the pill's parts go: the art ([art], for [PillLook.ART] and [PillLook.ART_TEXT]), the words
 * ([text]), the round [thumbnail] ([PillLook.COMPACT]), where the solid scrim under ART_TEXT's words
 * ends before it fades ([scrimEnd]), and the × circle ([close]).
 */
data class PillGeometry(
    val look: PillLook,
    val art: PillBox? = null,
    val text: PillBox? = null,
    val thumbnail: PillBox? = null,
    val scrimEnd: Float? = null,
    val close: PillBox? = null,
)

/** The art and words the payload gives the pill, as far as fitting goes. */
data class PillContent(
    val layout: CampaignPillLayout,
    val aspectRatio: Double,
    val safeStart: Double,
    val safeEnd: Double,
    val hasTitle: Boolean,
    val hasThumbnail: Boolean,
)

/** How several pills share the slot: next to each other, one above the other, or one at a time in a row that swipes. */
enum class PillRowLook { SIDE_BY_SIDE, STACKED, SWIPED }

/** The row's [look], with each pill [width] dp wide. */
data class PillRowFit(val look: PillRowLook, val width: Float)

/**
 * The pill's fit maths, a pure function of the slot width so a resize, fold or rotation only measures
 * again. The pill is [HEIGHT] tall with fully round ends; the × is centred [CLOSE_CENTRE]
 * from the end, and content keeps to [CONTENT_START] from the start up to [CLOSE_LANE] from the end.
 */
object CampaignPillFit {
    const val HEIGHT = 72f
    const val CONTENT_START = 16f

    /** Content stops this far from the end: the × lane (52dp) and an 8dp gap. */
    const val CLOSE_LANE = 60f
    const val CLOSE_CENTRE = 36f
    const val CLOSE_SIZE = 32f

    /** Art scaled below this to fit its words shows the compact pill instead (or none). */
    const val MIN_ART_SCALE = 0.8f

    /** The narrowest a pill gets beside another: a small phone's slot. */
    const val SIDE_BY_SIDE_WIDTH = 328f
    const val ROW_SPACING = 8f

    /** How much narrower than the slot a swiping pill is, so the next one shows. */
    const val ROW_PEEK = 36f

    private const val TEXT_START = 24f

    /** Float rounding: a scale of exactly [MIN_ART_SCALE] still draws the art. */
    private const val SCALE_EPSILON = 1e-4f

    /** ART_TEXT's art subject sits in the 72dp before the × lane; the words stop 8dp before it. */
    private const val SUBJECT = 72f
    private const val CLOSE_LANE_EDGE = 52f
    private const val TEXT_GAP = 8f
    private const val TEXT_MAX_WIDTH = 420f
    private const val THUMBNAIL_INSET = 8f
    private const val THUMBNAIL_SIZE = 56f
    private const val THUMBNAIL_GAP = 12f

    fun layout(slotWidth: Float, content: PillContent): PillGeometry {
        val close = PillBox(slotWidth - CLOSE_CENTRE - CLOSE_SIZE / 2, (HEIGHT - CLOSE_SIZE) / 2, CLOSE_SIZE, CLOSE_SIZE)
        return when {
            content.layout == CampaignPillLayout.COMPACT -> compact(slotWidth, close)
            content.layout == CampaignPillLayout.ART_TEXT && content.hasTitle -> artText(slotWidth, content, close)
            else -> art(slotWidth, content, close)
        }
    }

    /** Whether a slot this wide has any look for [content]. */
    fun fits(slotWidth: Float, content: PillContent): Boolean = layout(slotWidth, content).look != PillLook.NONE

    /**
     * How [contents] share a slot: side by side where each keeps [SIDE_BY_SIDE_WIDTH], else stacked on a
     * [tablet] and swiped on a phone. Sharing never costs a pill the look it has alone: where the peek
     * would, each swiping pill takes the whole slot and the next one shows only past the gap.
     */
    fun row(slotWidth: Float, contents: List<PillContent>, tablet: Boolean): PillRowFit {
        fun keepsLooks(width: Float) = contents.all { layout(width, it).look == layout(slotWidth, it).look }
        val beside = (slotWidth - ROW_SPACING * (contents.size - 1)) / contents.size
        return when {
            beside >= SIDE_BY_SIDE_WIDTH && keepsLooks(beside) -> PillRowFit(PillRowLook.SIDE_BY_SIDE, beside)
            tablet -> PillRowFit(PillRowLook.STACKED, slotWidth)
            else -> PillRowFit(PillRowLook.SWIPED, (slotWidth - ROW_PEEK).takeIf(::keepsLooks) ?: slotWidth)
        }
    }

    /**
     * The art fills the pill's height and its words' safe area is centred in the content zone; when
     * the safe area is wider than the zone, the art scales down to fit it, down to [MIN_ART_SCALE].
     * Below that the pill is compact when it has a thumbnail and a title, else none on this window.
     */
    private fun art(slotWidth: Float, content: PillContent, close: PillBox): PillGeometry {
        val fullWidth = (content.aspectRatio * HEIGHT).toFloat()
        val safeShare = (content.safeEnd - content.safeStart).toFloat()
        val zone = slotWidth - CONTENT_START - CLOSE_LANE
        val scale = minOf(1f, zone / (safeShare * fullWidth))
        if (scale < MIN_ART_SCALE - SCALE_EPSILON) {
            return if (content.hasThumbnail && content.hasTitle) compact(slotWidth, close) else PillGeometry(PillLook.NONE)
        }
        val width = fullWidth * scale
        val height = HEIGHT * scale
        val safeCentre = ((content.safeStart + content.safeEnd) / 2).toFloat() * width
        val x = CONTENT_START + zone / 2 - safeCentre
        return PillGeometry(PillLook.ART, art = PillBox(x, (HEIGHT - height) / 2, width, height), close = close)
    }

    /** The art at full height pinned to the end, under the ×; the words from 24dp up to 8dp before its subject. */
    private fun artText(slotWidth: Float, content: PillContent, close: PillBox): PillGeometry {
        val artWidth = (content.aspectRatio * HEIGHT).toFloat()
        val textEnd = minOf(slotWidth - CLOSE_LANE_EDGE - SUBJECT - TEXT_GAP, TEXT_START + TEXT_MAX_WIDTH)
        return PillGeometry(
            PillLook.ART_TEXT,
            art = PillBox(slotWidth - artWidth, 0f, artWidth, HEIGHT),
            text = PillBox(TEXT_START, 0f, (textEnd - TEXT_START).coerceAtLeast(0f), HEIGHT),
            scrimEnd = textEnd + TEXT_GAP,
            close = close,
        )
    }

    /** A 56dp round thumbnail 8dp in from the start, the words 12dp after it up to the × lane. */
    private fun compact(slotWidth: Float, close: PillBox): PillGeometry {
        val textStart = THUMBNAIL_INSET + THUMBNAIL_SIZE + THUMBNAIL_GAP
        return PillGeometry(
            PillLook.COMPACT,
            thumbnail = PillBox(THUMBNAIL_INSET, THUMBNAIL_INSET, THUMBNAIL_SIZE, THUMBNAIL_SIZE),
            text = PillBox(textStart, 0f, (slotWidth - CLOSE_LANE - textStart).coerceAtLeast(0f), HEIGHT),
            close = close,
        )
    }
}

/** WCAG colour contrast for the pill's edge stroke and words; colours are `0xRRGGBB`. */
object PillContrast {
    /** Below this against the page, the pill gets a 1dp outline so its edge shows. */
    const val EDGE_STROKE_BELOW = 1.5

    /** The payload's text colour is used only at this contrast or more against the edge colour. */
    const val TEXT_MIN = 4.5

    private const val WHITE = 0xFFFFFF
    private const val BLACK = 0x000000

    fun ratio(a: Int, b: Int): Double {
        val (light, dark) = listOf(luminance(a), luminance(b)).sortedDescending()
        return (light + LUMINANCE_OFFSET) / (dark + LUMINANCE_OFFSET)
    }

    fun needsEdgeStroke(edge: Int, page: Int): Boolean = ratio(edge, page) < EDGE_STROKE_BELOW

    /**
     * The pill's edge colour: [dark] only when the dark theme draws the dark art ([hasDarkArt]), since
     * each art fades to its own edge colour; the light art keeps [light] in either theme.
     */
    fun edgeColor(light: Int?, dark: Int?, darkTheme: Boolean, hasDarkArt: Boolean): Int? =
        if (darkTheme && hasDarkArt) dark ?: light else light

    /** [requested] when it reads on [edge], else white or black, whichever reads better. */
    fun textColor(edge: Int, requested: Int?): Int =
        requested?.takeIf { ratio(it, edge) >= TEXT_MIN } ?: if (ratio(WHITE, edge) >= ratio(BLACK, edge)) WHITE else BLACK

    private fun luminance(rgb: Int): Double {
        fun channel(shift: Int): Double {
            val c = ((rgb shr shift) and CHANNEL_MASK) / CHANNEL_MAX
            return if (c <= LINEAR_LIMIT) c / LINEAR_DIVISOR else ((c + GAMMA_OFFSET) / GAMMA_DIVISOR).pow(GAMMA)
        }
        return RED_WEIGHT * channel(RED_SHIFT) + GREEN_WEIGHT * channel(GREEN_SHIFT) + BLUE_WEIGHT * channel(0)
    }

    private const val LUMINANCE_OFFSET = 0.05
    private const val CHANNEL_MASK = 0xFF
    private const val CHANNEL_MAX = 255.0
    private const val LINEAR_LIMIT = 0.03928
    private const val LINEAR_DIVISOR = 12.92
    private const val GAMMA_OFFSET = 0.055
    private const val GAMMA_DIVISOR = 1.055
    private const val GAMMA = 2.4
    private const val RED_WEIGHT = 0.2126
    private const val GREEN_WEIGHT = 0.7152
    private const val BLUE_WEIGHT = 0.0722
    private const val RED_SHIFT = 16
    private const val GREEN_SHIFT = 8
}
