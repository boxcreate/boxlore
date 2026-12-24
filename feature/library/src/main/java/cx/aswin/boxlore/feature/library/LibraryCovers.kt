package cx.aswin.boxlore.feature.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.toPath
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import cx.aswin.boxlore.core.designsystem.components.OptimizedImage
import cx.aswin.boxlore.core.designsystem.theme.expressiveClickable
import cx.aswin.boxlore.feature.library.logic.LibraryHubShow

/*
 * The hub's covers. One rule keeps the page calm: whatever is in front is Material's 12-sided
 * cookie, and everything around or behind it is the soft four-sided one.
 */

/** The front cover's shape while it settles: a rounded square at 0, the 12-sided cookie at 1. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private class LeadShape {
    private val morph = Morph(MaterialShapes.Square.normalized(), MaterialShapes.Cookie12Sided.normalized())
    private var progress = -1f
    private var shape: Shape = CircleShape

    fun at(progress: Float): Shape {
        val settled = progress.coerceIn(0f, 1f)
        if (settled != this.progress) {
            this.progress = settled
            shape = MorphShape(morph.toPath(settled))
        }
        return shape
    }
}

private class MorphShape(private val source: Path) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline = Outline.Generic(
        Path().apply {
            addPath(source)
            transform(Matrix().apply { scale(size.width, size.height) })
            translate(Offset(size.width / 2f, size.height / 2f) - getBounds().center)
        },
    )
}

/**
 * Subscriptions' covers as one large fan: the first show in front, the next two tilted behind it.
 * With one or two shows, empty shapes take the other places. Each cover opens its show, and pinned
 * ones carry a pin.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun LibraryHeroFan(shows: List<LibraryHubShow>, size: Dp, reveal: LibraryReveal, colors: LibraryHeroColors, modifier: Modifier = Modifier, onOpen: (String) -> Unit) {
    val lead = remember { LeadShape() }
    val around = MaterialShapes.Cookie4Sided.toShape()
    val away = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1f else -1f
    Box(modifier.width(size * HERO_FAN_WIDTH).height(size).testTag(LIBRARY_HERO_COVERS_TAG), contentAlignment = Alignment.Center) {
        FanSides.forEachIndexed { index, side ->
            val place = Modifier.offset(x = size * HERO_BEHIND_OUT * side, y = size * BEHIND_DOWN)
            val arriving = Modifier.graphicsLayer {
                val arrived = reveal.show(index)
                translationX = -size.toPx() * HERO_BEHIND_OUT * side * away * (1 - arrived)
                rotationZ = BEHIND_TILT * side * away * arrived
                scaleFrom(BEHIND_START_SCALE, arrived)
            }
            val show = shows.getOrNull(index + 1)
            if (show == null) {
                LibraryBlank(size * BEHIND_SCALE, around, colors.blank, place.then(arriving))
            } else {
                LibraryCover(
                    url = show.imageUrl,
                    size = size * BEHIND_SCALE,
                    shape = { around },
                    tap = LibraryCoverTap(show.title) { onOpen(show.id) },
                    modifier = place.then(arriving).testTag(LIBRARY_HERO_COVER_TAG),
                ) { if (show.pinned) PinBadge(colors, Modifier.align(if (side > 0) Alignment.TopEnd else Alignment.TopStart).offset(x = 2.dp * side)) }
            }
        }
        val first = shows.first()
        LibraryCover(
            url = first.imageUrl,
            size = size,
            shape = { lead.at(reveal.lead()) },
            ring = colors.behind,
            tap = LibraryCoverTap(first.title) { onOpen(first.id) },
            modifier = Modifier.testTag(LIBRARY_HERO_COVER_TAG).graphicsLayer { scaleFrom(LEAD_SCALE, reveal.lead()) },
        ) { if (first.pinned) PinBadge(colors, Modifier.align(Alignment.TopEnd).offset(x = (-4).dp, y = 4.dp)) }
    }
}

/** The front cover of [LibraryHeroFan] in this [room]; the covers behind may reach a little into its margins. */
internal fun libraryHeroFanSize(room: DpSize): Dp = minOf(room.height, (room.width + HeroFanReach) / HERO_FAN_WIDTH, HeroFanMax)

/** Where a fan has no cover yet: the same shape, empty. */
@Composable
private fun LibraryBlank(size: Dp, shape: Shape, color: Color, modifier: Modifier) {
    Box(modifier.requiredSize(size).clip(shape).background(color).testTag(LIBRARY_BLANK_TAG))
}

/** What Subscriptions' covers sit on, the colour of an empty shape among them, and the colours of a pin. */
internal data class LibraryHeroColors(val behind: Color, val blank: Color, val badge: Color, val onBadge: Color)

/** Marks a show pinned to Home, which is why it comes first. */
@Composable
private fun PinBadge(colors: LibraryHeroColors, modifier: Modifier) {
    Box(modifier.requiredSize(PinSize).clip(CircleShape).background(colors.badge).testTag(LIBRARY_HERO_PIN_TAG), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.PushPin, contentDescription = null, tint = colors.onBadge, modifier = Modifier.size(18.dp))
    }
}

/** Up to three covers: the newest in front, the others tilted behind it. The front one is always in the middle, and empty shapes in [blank] take the places without a cover, so every section's lines up. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun LibraryCoverFan(covers: List<String>, size: Dp, ring: Color, blank: Color, reveal: LibrarySectionReveal, alone: Boolean) {
    val front = MaterialShapes.Cookie12Sided.toShape()
    val behind = MaterialShapes.Cookie4Sided.toShape()
    val away = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1f else -1f
    LibraryFanRoom(size, alone, Modifier.testTag(LIBRARY_LAYER_STACK_TAG)) {
        if (!alone) {
            FanSides.forEachIndexed { index, side ->
                val place = Modifier.offset(x = size * BEHIND_OUT * side, y = size * BEHIND_DOWN).graphicsLayer {
                    val arrived = reveal.behind()
                    translationX = -size.toPx() * BEHIND_START * side * away * (1 - arrived)
                    rotationZ = BEHIND_TILT * side * away
                    scaleFrom(BEHIND_START_SCALE, arrived)
                }
                val url = covers.getOrNull(index + 1)
                if (url == null) {
                    LibraryBlank(size * BEHIND_SCALE, behind, blank, place)
                } else {
                    LibraryCover(url = url, size = size * BEHIND_SCALE, shape = { behind }, ring = ring, modifier = place)
                }
            }
        }
        LibraryCover(covers.first(), size, { front }, Modifier.graphicsLayer { scaleFrom(FRONT_SCALE, reveal.front()) }, ring)
    }
}

/** An empty section's mark: its icon on the front cover's shape, where that cover would be. */
@Composable
internal fun LibraryFanMark(icon: ImageVector, size: Dp, color: Color, contentColor: Color, reveal: LibrarySectionReveal, alone: Boolean) {
    LibraryFanRoom(size, alone) {
        LibraryMark(icon, size, color, contentColor, Modifier.graphicsLayer { scaleFrom(FRONT_SCALE, reveal.front()) })
    }
}

/** The room a fan takes, the same with one cover, three or a mark. [alone] leaves it one cover wide. */
@Composable
internal fun LibraryFanRoom(size: Dp, alone: Boolean, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit = {}) {
    Box(modifier.width(if (alone) size else size * FAN_WIDTH).height(size), contentAlignment = Alignment.Center, content = content)
}

/** An icon on the front cover's shape. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun LibraryMark(icon: ImageVector, size: Dp, color: Color, contentColor: Color, modifier: Modifier = Modifier) {
    Box(modifier.requiredSize(size).clip(MaterialShapes.Cookie12Sided.toShape()).background(color).testTag(LIBRARY_LAYER_MARK_TAG), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(size * 0.44f))
    }
}

/** What a cover opens, and its name for a screen reader. */
private class LibraryCoverTap(val label: String, val onClick: () -> Unit)

/** A cover cut to [shape], with a [ring] in the colour under it so covers stay apart where they overlap. */
@Composable
private fun LibraryCover(url: String, size: Dp, shape: () -> Shape, modifier: Modifier = Modifier, ring: Color? = null, tap: LibraryCoverTap? = null, overlay: @Composable BoxScope.() -> Unit = {}) {
    Box(modifier.requiredSize(size), contentAlignment = Alignment.Center) {
        if (ring != null) {
            Box(Modifier.requiredSize(size + CoverRing * 2).drawBehind { drawOutline(shape().createOutline(this.size, layoutDirection, this), ring) })
        }
        OptimizedImage(
            url = url,
            proxyWidth = COVER_PIXELS,
            contentDescription = tap?.label,
            modifier = Modifier.requiredSize(size).graphicsLayer {
                this.shape = shape()
                clip = true
            }.then(if (tap == null) Modifier else Modifier.expressiveClickable(onClick = tap.onClick).semantics { role = Role.Button }),
        )
        overlay()
    }
}

private fun androidx.compose.ui.graphics.GraphicsLayerScope.scaleFrom(start: Float, arrived: Float) {
    val scale = start + (1 - start) * arrived
    scaleX = scale
    scaleY = scale
}

/** The sides the second and third covers take, in that order: end, then start. */
private val FanSides = listOf(1, -1)

/** The fan, in front-cover widths: how far out and down the covers behind sit, their size, and the room it all takes. */
private const val BEHIND_OUT = 0.657f
private const val BEHIND_DOWN = 0.043f
private const val BEHIND_SCALE = 0.829f
private const val BEHIND_TILT = 9f
private const val FAN_WIDTH = 2.2f

/** Subscriptions' fan: tighter than the sections', so its covers can be larger. */
private const val HERO_BEHIND_OUT = 0.56f
private const val HERO_FAN_WIDTH = 2.04f
private val HeroFanReach = 16.dp
private val HeroFanMax = 300.dp

/** Where the covers start from as the page opens. */
private const val BEHIND_START = 0.63f
private const val BEHIND_START_SCALE = 0.85f
private const val FRONT_SCALE = 0.8f
private const val LEAD_SCALE = 0.86f

private const val COVER_PIXELS = 400
private val CoverRing = 4.dp
private val PinSize = 30.dp

internal const val LIBRARY_HERO_COVERS_TAG = "library_hero_covers"
internal const val LIBRARY_HERO_COVER_TAG = "library_hero_cover"
internal const val LIBRARY_HERO_PIN_TAG = "library_hero_pin"
internal const val LIBRARY_BLANK_TAG = "library_blank"
internal const val LIBRARY_LAYER_STACK_TAG = "library_layer_stack"
internal const val LIBRARY_LAYER_MARK_TAG = "library_layer_mark"
