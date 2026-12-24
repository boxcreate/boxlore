package cx.aswin.boxlore.feature.library

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp

/** The space the hub has, in its own pane. [hinge] is where a fold splits the pane, from its start edge. */
internal data class LibraryLayersSpace(
    val width: Dp,
    val height: Dp,
    val topInset: Dp = 0.dp,
    /** What the bar and system navigation cover at the bottom while no player shows. */
    val bottomCover: Dp = 0.dp,
    val hinge: Dp? = null,
    /** Feedback and settings take a row above Subscriptions' covers. */
    val shortcuts: Boolean = false,
)

/**
 * Where the hub's layers go: one under the other, or ([sideBySide]) Subscriptions beside the other
 * four. The heights are minimums: large text makes a layer taller and the page scrolls.
 */
internal data class LibraryLayersPlan(
    val sideBySide: Boolean,
    val heroWidth: Dp,
    val heroMinHeight: Dp,
    /** The room Subscriptions' covers have, whatever the number of shows ([libraryHeroFanSize]). */
    val artRoom: DpSize,
    val layerMinHeight: Dp,
    /** The last layer above the bar. It is shorter where the full height would put its name under the bar. */
    val lastLayerMinHeight: Dp,
    /** The front cover of a layer's fan. */
    val fanCover: Dp,
    /** Large names, for tablets. */
    val large: Boolean,
    /** Subscriptions' name sits at the layer's end; in a short window it follows the covers, clear of the bar. */
    val spread: Boolean,
)

internal fun libraryLayersPlan(space: LibraryLayersSpace, layers: Int): LibraryLayersPlan {
    // A tall pane, such as an upright tablet or an unfolded phone, keeps the phone's order at a larger size.
    val sideBySide = space.width >= SideBySideFrom && (space.usableHinge != null || space.height < space.width * TALL_PANE)
    return if (sideBySide) sideBySidePlan(space, layers) else stackedPlan(space, layers)
}

/**
 * The layers first take the height they are comfortable at, and Subscriptions the rest, up to what
 * its covers need. Where that leaves them too little, the layers give up a little height for them.
 */
private fun stackedPlan(space: LibraryLayersSpace, layers: Int): LibraryLayersPlan {
    val large = space.width >= LargeTallFrom && space.height >= ShortHeight
    val comfortable = if (large) LargeLayerHeight else LayerHeight
    val lastMin = if (large) LargeLayerHeight else LastLayerHeight
    val tight = if (large) LargeLayerHeight else TightLayerHeight
    val free = space.height - space.bottomCover
    val around = space.topInset + space.header + HeroTop + if (large) LargeHeroText else HeroText
    val artWidth = space.width - if (large) LargeEdge * 2 else HeroEdge * 2
    val artMax = libraryHeroFanSize(DpSize(artWidth, space.height)) * FAN_ROOM
    val rest = free - around - lastMin
    val art = maxOf(rest - comfortable * (layers - 1), minOf(rest - tight * (layers - 1), artMax))
        .coerceIn(if (space.height < ShortHeight) 0.dp else minOf(ArtMin, artMax), artMax)
    val hero = around + art
    val left = free - hero
    val layer = maxOf(left / layers, minOf(comfortable, (left - lastMin) / (layers - 1))).coerceIn(tight, if (large) LargeLayerMaxHeight else LayerMaxHeight)
    return LibraryLayersPlan(
        sideBySide = false,
        heroWidth = space.width,
        heroMinHeight = hero,
        artRoom = DpSize(artWidth, art),
        layerMinHeight = layer,
        lastLayerMinHeight = (left - layer * (layers - 1)).coerceIn(lastMin, layer),
        fanCover = minOf(space.width * WIDE_FAN_SHARE, layer * FAN_SHARE).coerceIn(FanMin, LargeFanMax),
        large = large,
        spread = space.height >= ShortHeight,
    )
}

private fun sideBySidePlan(space: LibraryLayersSpace, layers: Int): LibraryLayersPlan {
    val large = space.width >= LargeFrom && space.height >= ShortHeight
    val free = space.height - space.bottomCover - space.topInset
    val heroWidth = space.usableHinge ?: (space.width * if (space.width >= LargeFrom) 0.5f else 0.47f)
    val layerWidth = space.width - heroWidth
    val layer = (free / layers).coerceAtLeast(ShortLayerHeight)
    // The button goes under the name in a narrow pane, which takes a second row.
    val text = (if (large) LargeHeroText else HeroText) + if (heroWidth < ButtonBesideFrom) HeroButtonRow else 0.dp
    return LibraryLayersPlan(
        sideBySide = true,
        heroWidth = heroWidth,
        heroMinHeight = space.height,
        artRoom = DpSize(heroWidth - if (large) LargeEdge * 2 else HeroEdge * 2, (free - space.header - HeroTop - text).coerceAtLeast(0.dp)),
        layerMinHeight = layer,
        lastLayerMinHeight = layer,
        fanCover = minOf(layerWidth * WIDE_FAN_SHARE, layer * FAN_SHARE).coerceIn(FanMin, LargeFanMax),
        large = large,
        spread = space.height >= ShortHeight,
    )
}

/** A hinge with room for a layer on both sides. */
private val LibraryLayersSpace.usableHinge: Dp? get() = hinge?.takeIf { it >= HingePaneMin && width - it >= HingePaneMin }

private val LibraryLayersSpace.header: Dp get() = if (shortcuts) ShortcutsRow else 0.dp

/**
 * Subscriptions' colour: the theme's [primary], moved away from its [text] until small text reads on
 * it. Some presets keep a bright primary that only suits short, bold labels.
 */
internal fun libraryHeroColor(primary: Color, text: Color): Color {
    val away = if (text.luminance() > primary.luminance()) Color.Black else Color.White
    return (0..HERO_COLOR_STEPS).map { lerp(primary, away, it * HERO_COLOR_STEP) }.firstOrNull { contrastRatio(it, text) >= READABLE_CONTRAST } ?: primary
}

private fun contrastRatio(a: Color, b: Color): Float {
    val high = maxOf(a.luminance(), b.luminance())
    val low = minOf(a.luminance(), b.luminance())
    return (high + 0.05f) / (low + 0.05f)
}

private const val HERO_COLOR_STEP = 0.05f
private const val HERO_COLOR_STEPS = 14
private const val READABLE_CONTRAST = 4.5f

/** Panes this wide or wider put Subscriptions beside the other layers: unfolded phones, tablets, sideways phones. */
private val SideBySideFrom = 520.dp
private val LargeFrom = 800.dp
private val LargeTallFrom = 600.dp

/** Panes this many times taller than wide stack their layers whatever their width. */
private const val TALL_PANE = 1.3f
private val ShortHeight = 480.dp
private val HingePaneMin = 240.dp

private val LayerHeight = 96.dp
private val TightLayerHeight = 88.dp
private val LastLayerHeight = 72.dp
private val LayerMaxHeight = 150.dp
private val ShortLayerHeight = 92.dp
private val LargeLayerHeight = 122.dp
private val LargeLayerMaxHeight = 190.dp

/** A layer's front cover is at most these parts of the layer's height and width. */
private const val FAN_SHARE = 0.68f
private const val WIDE_FAN_SHARE = 0.15f
private val FanMin = 54.dp
private val LargeFanMax = 116.dp

/** The room Subscriptions' covers get, in front-cover heights. */
private const val FAN_ROOM = 1.2f
private val ArtMin = 130.dp

/** Subscriptions' margins, the row its shortcuts take, and what its name and button need under the covers. */
internal val HeroEdge = 20.dp
internal val LargeEdge = 40.dp
internal val HeroTop = 8.dp
private val HeroText = 78.dp
private val LargeHeroText = 106.dp
private val HeroButtonRow = 62.dp
private val ShortcutsRow = 56.dp
internal val ButtonBesideFrom = 330.dp
