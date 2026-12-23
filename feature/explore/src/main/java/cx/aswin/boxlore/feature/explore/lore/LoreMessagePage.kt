package cx.aswin.boxlore.feature.explore.lore

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.feature.explore.R
import cx.aswin.boxlore.feature.explore.loreControlClickable

/** One of a message page's buttons. */
internal data class LoreMessageAction(val label: String, val onClick: () -> Unit)

/**
 * Lore with nothing to ask: caught up, or a deck that couldn't load. The [message] is set like a
 * question, big first word and all, with a [note] and what to do next under it.
 */
@Composable
internal fun LoreMessagePage(
    message: String,
    look: LoreLook,
    note: String?,
    primary: LoreMessageAction,
    secondary: LoreMessageAction,
    surroundings: LoreSurroundings,
    area: Modifier,
) {
    val palette = rememberLorePalettes()(look)
    val type = rememberLoreType()
    val scale = loreTextScale()
    val density = LocalDensity.current.density
    // Large text can wrap a button onto a second line, and the shape makes room for it.
    var buttons by remember { mutableFloatStateOf(BUTTONS_HEIGHT) }
    LoreHeaderColors(surroundings, { palette.ink }, { palette.soft })
    LoreLayout(surroundings, area.scrollable(rememberScrollableState { 0f }, Orientation.Vertical), { palette.ground }, buttons) { frame ->
        val scene = rememberLoreScene(remember(message, look) { LoreSlide.of(message, message, look) }, palette, frame, scale, type)
        val scroll = rememberLoreScroll(message)
        LoreStage(scene, { null }, { LoreFrameState(0f, 0f, null, 0f, scene.scrolledBy(scroll), frame.pageTop * density) })
        val explained = @Composable { place: Modifier, align: TextAlign ->
            if (note != null) Text(note, color = palette.ink, style = loreText(16, 23, 450), textAlign = align, modifier = place)
        }
        // Set on the page the message has the note right under it; otherwise the note has its own place.
        val follows = scene.fit is LoreFit.OnPage && !frame.sideBySide
        LoreQuestion(scene, frame, scroll, type, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
            if (follows) explained(Modifier.padding(vertical = 8.dp), TextAlign.Start)
        }
        if (!follows) {
            // Large text in a short window can need more than this place has, so it scrolls clear of the buttons.
            val top = maxOf(frame.sourceTop(scale.smallest), frame.top)
            val room = (frame.actionsTop - NOTE_GAP - top).coerceAtLeast(0f)
            explained(Modifier.loreAt(frame.infoStart, top).width(frame.infoWidth.dp).heightIn(max = room.dp).verticalScroll(rememberScrollState()), TextAlign.Center)
        }
        val place = Modifier.loreAt(frame.infoStart, frame.actionsTop).width(frame.infoWidth.dp).onSizeChanged { buttons = it.height / density }
        val gap = Arrangement.spacedBy(12.dp)
        // A split-screen half keeps its height for the message.
        if (!frame.sideBySide && frame.height < SHORT_PAGE && scale.smallest <= ROW_TEXT) {
            Row(place, horizontalArrangement = gap) {
                LoreWideButton(primary, palette.ink, palette.ground, Modifier.weight(1f))
                LoreWideButton(secondary, palette.soft, palette.ink, Modifier.weight(1f))
            }
        } else {
            Column(place, verticalArrangement = gap) {
                LoreWideButton(primary, palette.ink, palette.ground, Modifier.fillMaxWidth())
                LoreWideButton(secondary, palette.soft, palette.ink, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun LoreWideButton(action: LoreMessageAction, container: Color, ink: Color, modifier: Modifier) {
    Box(
        modifier.heightIn(min = 64.dp)
            .loreControlClickable(enabled = true, shape = CircleShape, onClick = action.onClick)
            .background(container)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        LoreButtonLabel(action.label, ink, maxLines = 2)
    }
}

/** Lore while its first questions load: a question mark holds their place over a slowly changing shape. */
@Composable
internal fun LoreLoadingPage(surroundings: LoreSurroundings, area: Modifier) {
    val palette = rememberLorePalettes()(LoreLook.Other)
    val type = rememberLoreType()
    val scale = loreTextScale()
    val quiet = remember(palette) { lerp(palette.ground, palette.shape, QUIET) }
    val label = stringResource(R.string.lore_loading)
    val loop by rememberInfiniteTransition(label = "LoreLoading")
        .animateFloat(0f, LoreLoadingShapes.count.toFloat(), infiniteRepeatable(tween(LoreLoadingShapes.count * SHAPE_MS, easing = LinearEasing)), label = "LoreLoadingShape")
    LoreHeaderColors(surroundings, { palette.ink }, { palette.soft })
    LoreLayout(surroundings, area, { palette.ground }) { frame ->
        val path = remember { Path() }
        val side = maxOf(frame.side(scale.smallest), SMALLEST_LOADING)
        val mark = remember(type, side) { type.wordLayout("?", side * MARK_SHARE, MARK_STRETCH) }
        val announced = Modifier.testTag(LORE_LOADING_TAG).semantics {
            contentDescription = label
            progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
            liveRegion = LiveRegionMode.Polite
        }
        Canvas(Modifier.fillMaxSize().then(announced)) {
            val x = frame.centreX().let { if (layoutDirection == LayoutDirection.Rtl) frame.width - it else it }
            val centre = Offset(x.dp.toPx(), frame.centreY(scale.smallest).dp.toPx())
            LoreLoadingShapes.drawInto(path, loop, LoreSeat(centre, side * LOADING_SCALE / 2f * this.density))
            drawPath(path, quiet)
            val ink = side * MARK_SHARE * this.density * CAP_HEIGHT
            drawText(mark, if (palette.word == palette.ground) palette.shape else palette.word, Offset(centre.x - mark.size.width / 2f, centre.y + ink / 2f - mark.firstBaseline))
        }
        LorePlaceholders(frame, scale.smallest, quiet)
    }
}

/** Where the show and the buttons will land. */
@Composable
private fun LorePlaceholders(frame: LoreFrame, textScale: Float, color: Color) {
    @Composable
    fun block(start: Float, top: Float, width: Float, height: Float, corner: Float) =
        Box(Modifier.loreAt(frame.infoStart + start, top).size(width.dp, height.dp).background(color, RoundedCornerShape(corner.dp)))

    val top = frame.sourceTop(textScale)
    block(0f, top, LoreFrame.COVER, LoreFrame.COVER, 16f)
    block(LoreFrame.COVER + 14f, top + 7f, frame.infoWidth * 0.5f, 18f, 9f)
    block(LoreFrame.COVER + 14f, top + 33f, frame.infoWidth * 0.62f, 16f, 8f)
    val button = frame.actionsHeight * 0.74f
    val buttonTop = frame.actionsTop + (frame.actionsHeight - button) / 2f
    val play = frame.infoWidth - frame.actionsHeight - button - 16f
    block(0f, buttonTop, play, button, button / 2f)
    block(play + 8f, buttonTop, button, button, button * 0.35f)
}

internal fun Modifier.loreAt(start: Float, top: Float): Modifier = offset(start.dp, top.dp)

internal const val LORE_LOADING_TAG = "lore_loading"

private const val BUTTONS_HEIGHT = 140f
private const val NOTE_GAP = 8f

/** Pages shorter than this put the buttons side by side, unless the text is too large for that. */
private const val SHORT_PAGE = 460f
private const val ROW_TEXT = 1.15f
private const val QUIET = 0.15f
private const val SMALLEST_LOADING = 96f
private const val LOADING_SCALE = 0.95f
private const val MARK_SHARE = 0.42f
private const val MARK_STRETCH = 110
private const val CAP_HEIGHT = 0.72f
private const val SHAPE_MS = 900
