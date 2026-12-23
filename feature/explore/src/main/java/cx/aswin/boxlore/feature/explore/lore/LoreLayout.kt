package cx.aswin.boxlore.feature.explore.lore

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.theme.LocalEffectiveDarkTheme

/**
 * What Lore's pages and the header above them share. The header is drawn once over every state, so
 * the logo and History never move; the page underneath tells it which colours to wear.
 */
@Stable
internal class LoreSurroundings {
    /** The header's height, with any server cards under it, in dp. */
    var top by mutableFloatStateOf(LORE_HEADER_HEIGHT)

    /** The colours of the header's text and of its round button, read while drawing. */
    var headerInk: () -> Color by mutableStateOf({ LoreLook.Other.palette(dark = false).ink })
    var headerSoft: () -> Color by mutableStateOf({ LoreLook.Other.palette(dark = false).soft })

    /** The page's colours at rest, null until it has some, and as they are now, mid-turn. */
    var settled: LorePalette? by mutableStateOf(null)
    var now: () -> LorePalette by mutableStateOf({ LoreLook.Other.palette(dark = false) })
}

/** Lore's colours for the theme on screen. */
@Composable
internal fun rememberLorePalettes(): (LoreLook) -> LorePalette {
    val dark = LocalEffectiveDarkTheme.current
    val pureBlack = dark && MaterialTheme.colorScheme.background == Color.Black
    return remember(dark, pureBlack) {
        val palettes = LoreLook.entries.associateWith { it.palette(dark, pureBlack) }
        palettes::getValue
    }
}

/**
 * A page of Lore: [ground] behind everything, edge to edge, and [content] laid out in the
 * [LoreFrame] of the space inside [area], the app's bars and the window's edges.
 */
@Composable
internal fun LoreLayout(
    surroundings: LoreSurroundings,
    area: Modifier,
    ground: () -> Color,
    actionsHeight: Float? = null,
    content: @Composable BoxScope.(LoreFrame) -> Unit,
) {
    Box(Modifier.fillMaxSize().drawBehind { drawRect(ground()) }) {
        BoxWithConstraints(area.fillMaxSize()) {
            val height = maxHeight.value
            content(LoreFrame(maxWidth.value, height, surroundings.top, actionsHeight ?: loreActionsHeight(height)))
        }
    }
}

/** The header's place, the same on every page: over the shape, or over the column beside it. */
@Composable
internal fun LoreTop(surroundings: LoreSurroundings, area: Modifier, content: @Composable () -> Unit) {
    val density = LocalDensity.current.density
    BoxWithConstraints(area.fillMaxSize()) {
        val frame = LoreFrame(maxWidth.value, maxHeight.value, LORE_HEADER_HEIGHT)
        Column(
            Modifier.offset(x = frame.infoStart.dp).width(frame.infoWidth.dp)
                .onSizeChanged { surroundings.top = it.height / density },
        ) { content() }
    }
}

/** Tells the header and the app's navigation bar which colours to wear while this page is up. */
@Composable
internal fun LorePageColors(
    surroundings: LoreSurroundings,
    settled: LorePalette,
    ink: () -> Color = { settled.ink },
    soft: () -> Color = { settled.soft },
    now: () -> LorePalette = { settled },
) {
    val latestInk by rememberUpdatedState(ink)
    val latestSoft by rememberUpdatedState(soft)
    val latestNow by rememberUpdatedState(now)
    DisposableEffect(surroundings) {
        surroundings.headerInk = { latestInk() }
        surroundings.headerSoft = { latestSoft() }
        surroundings.now = { latestNow() }
        onDispose { }
    }
    SideEffect { surroundings.settled = settled }
}

/** Lays [slide] out for [frame], again only when something it depends on changes. */
@Composable
internal fun rememberLoreScene(slide: LoreSlide, palette: LorePalette, frame: LoreFrame, scale: LoreTextScale, type: LoreType): LoreScene {
    val density = LocalDensity.current
    val mirrored = LocalLayoutDirection.current == LayoutDirection.Rtl
    return remember(slide, palette, frame, scale, type, density, mirrored) { LoreScene.of(slide, palette, frame, scale, type, density, mirrored) }
}

/** The shape and its words. In its own layer, so nothing else redraws while they move. */
@Composable
internal fun LoreStage(current: LoreScene, target: () -> LoreScene?, state: () -> LoreFrameState, modifier: Modifier = Modifier) {
    val path = remember { Path() }
    Canvas(modifier.fillMaxSize().graphicsLayer { }) { drawLoreStage(current, target(), state(), path) }
}
