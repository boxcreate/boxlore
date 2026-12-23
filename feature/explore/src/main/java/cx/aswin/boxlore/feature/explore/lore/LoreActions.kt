package cx.aswin.boxlore.feature.explore.lore

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorPainter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import cx.aswin.boxlore.core.designsystem.components.BoxLoreLoader
import cx.aswin.boxlore.feature.explore.R
import cx.aswin.boxlore.feature.explore.loreControlClickable

/** What the player is doing with one Lore episode. */
@Immutable
internal data class LoreEpisodeState(val isCurrent: Boolean = false, val isPlaying: Boolean = false, val isLoading: Boolean = false, val isQueued: Boolean = false)

/**
 * The buttons under a question: play it, queue it, or go to the next one. They stay in place while
 * the page turns, and take on the next question's colours, labels and shape on the way.
 */
@Composable
internal fun LoreActions(turning: LoreButtonTurn, type: LoreType, height: Float, actions: LoreCardActions, modifier: Modifier = Modifier) {
    val button = if (height < TALL_ROW) COMPACT_BUTTON else BUTTON
    Row(
        modifier.graphicsLayer { alpha = turning.shown() }.height(height.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LorePlayButton(turning, button.dp, actions.onPlay)
        LoreQueueButton(turning, button.dp, actions.onQueue)
        LoreNextButton(turning, type, height, actions.onNext)
    }
}

@Composable
private fun RowScope.LorePlayButton(turning: LoreButtonTurn, height: Dp, onClick: () -> Unit) {
    val episode = turning.current.state
    val description = stringResource(
        when {
            episode.isLoading -> R.string.lore_loading_episode
            episode.isPlaying -> R.string.lore_pause_episode
            episode.isCurrent -> R.string.lore_resume_episode
            else -> R.string.lore_play_episode
        },
    )
    Box(
        Modifier.weight(1f).height(height)
            .semantics(mergeDescendants = true) { contentDescription = description }
            .loreControlClickable(enabled = !episode.isLoading, shape = CircleShape, onClick = onClick)
            .drawBehind { drawRect(turning.colour(LorePalette::ink)) },
    ) {
        LoreFaces(turning, { LorePlayFace.of(it.state) }) { face, modifier ->
            Row(
                modifier.fillMaxSize().padding(horizontal = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (face == LorePlayFace.Loading) {
                    val ground = turning.current.scene.palette.ground
                    BoxLoreLoader.CircularWavy(size = 28.dp, color = ground, trackColor = ground.copy(alpha = 0.25f))
                } else {
                    LoreIcon(face.icon, 28.dp) { turning.colour(LorePalette::ground) }
                    LoreButtonLabel(stringResource(face.label), { turning.colour(LorePalette::ground) }, Modifier.weight(1f, fill = false).clearAndSetSemantics {})
                }
            }
        }
    }
}

private enum class LorePlayFace(val label: Int, val icon: ImageVector) {
    Play(R.string.lore_button_play, Icons.Rounded.PlayArrow),
    Resume(R.string.lore_button_resume, Icons.Rounded.PlayArrow),
    Pause(R.string.lore_button_pause, Icons.Rounded.Pause),
    Loading(R.string.lore_button_play, Icons.Rounded.PlayArrow),
    ;

    companion object {
        fun of(episode: LoreEpisodeState): LorePlayFace = when {
            episode.isLoading -> Loading
            episode.isPlaying -> Pause
            episode.isCurrent -> Resume
            else -> Play
        }
    }
}

/**
 * Adds to the queue, then rounds off and shows a tick for as long as the episode is in it. The
 * episode playing now has nothing to add, so its button waits, dimmed.
 */
@Composable
private fun LoreQueueButton(turning: LoreButtonTurn, size: Dp, onClick: () -> Unit) {
    val episode = turning.current.state
    val rounding by animateFloatAsState(if (episode.isQueued) 0.5f else 0.35f, label = "LoreQueued")
    val description = stringResource(if (episode.isQueued) R.string.lore_history_queued else R.string.lore_action_add_to_queue)
    Box(
        Modifier.size(size)
            .semantics { contentDescription = description }
            .loreControlClickable(enabled = !episode.isQueued && !episode.isCurrent, shape = RoundedCornerShape(size * rounding), onClick = onClick)
            .drawBehind { drawRect(turning.colour(LorePalette::soft)) },
    ) {
        LoreFaces(turning, { it.state.isQueued }) { queued, modifier ->
            Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                LoreIcon(if (queued) Icons.Rounded.Check else Icons.AutoMirrored.Rounded.PlaylistAdd, 26.dp) {
                    val dimmed = lerp(turning.current.queueInk(), (turning.target() ?: turning.current).queueInk(), turning.amount())
                    turning.colour(LorePalette::ink).copy(alpha = dimmed)
                }
            }
        }
    }
}

private fun LoreCardLook.queueInk(): Float = if (state.isCurrent) NOTHING_TO_ADD else 1f

/**
 * What a button says for the question on screen. When a neighbour's button says something else, that
 * rolls in with the turn, the way the words in the shape do; otherwise it just stays.
 */
@Composable
private fun <T> LoreFaces(turning: LoreButtonTurn, faceOf: (LoreCardLook) -> T, content: @Composable (T, Modifier) -> Unit) {
    val current = faceOf(turning.current)
    val before = turning.before?.let(faceOf)?.takeIf { it != current }
    val after = turning.after?.let(faceOf)?.takeIf { it != current }
    content(
        current,
        Modifier.graphicsLayer {
            val turn = turning.turn()
            if ((if (turn < 0f) before else after) != null) translationY = -turn * size.height
        },
    )
    listOf(before to LoreWay.Back, after to LoreWay.Next).forEach { (face, way) ->
        if (face == null) return@forEach
        val rolling = Modifier.shownWhile { turning.turn() * way.sign > 0f }.graphicsLayer { translationY = (way.sign - turning.turn()) * size.height }
        content(face, rolling.clearAndSetSemantics { })
    }
}

/** An icon whose colour is read while drawing, so a turn doesn't rebuild it. */
@Composable
private fun LoreIcon(icon: ImageVector, size: Dp, tint: () -> Color) {
    val painter = rememberVectorPainter(icon)
    Canvas(Modifier.size(size)) { drawIcon(painter, tint()) }
}

private fun DrawScope.drawIcon(painter: VectorPainter, tint: Color, at: Offset = Offset.Zero, side: Float = size.minDimension) =
    translate(at.x, at.y) { with(painter) { draw(Size(side, side), colorFilter = ColorFilter.tint(tint)) } }

/** The next question's button as one page shows it: its look, and its first word when it fits. */
private class LoreNextFace(val look: LoreLook, val colors: LoreButtonColors, val word: TextLayoutResult?) {
    companion object {
        fun of(page: LoreCardLook, type: LoreType, size: Float): LoreNextFace {
            val look = page.next?.look ?: LoreLook.Other
            val word = page.next?.let { next -> type.words.inButton(next, size, largest = size * NEXT_WORD_SHARE)?.let { type.labelLayout(next.word, it) } }
            return LoreNextFace(look, look.button(from = page.scene.look), word)
        }
    }
}

/** The next question's own shape and colours holding its first word, or only an arrow when none is waiting. */
@Composable
private fun LoreNextButton(turning: LoreButtonTurn, type: LoreType, size: Float, onClick: () -> Unit) {
    val current = remember(turning, type, size) { LoreNextFace.of(turning.current, type, size) }
    val before = remember(turning, type, size) { turning.before?.let { LoreNextFace.of(it, type, size) } }
    val after = remember(turning, type, size) { turning.after?.let { LoreNextFace.of(it, type, size) } }
    val arrow = rememberVectorPainter(Icons.Rounded.ArrowUpward)
    val path = remember { Path() }
    val description = stringResource(R.string.lore_next_question)
    Box(
        Modifier.size(size.dp)
            .testTag(LORE_NEXT_TAG)
            .semantics(mergeDescendants = true) { contentDescription = description }
            .loreControlClickable(enabled = true, shape = remember(current.look) { LoreOutlineShape(current.look) }, clips = false, onClick = onClick),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val turn = turning.turn()
            drawNext(current, if (turn < 0f) before else after, turn, turning.amount(), path, arrow)
        }
    }
}

/** The small shape melting from one question's into the other's, its word and arrow sliding through as in the large one. */
private fun DrawScope.drawNext(from: LoreNextFace, to: LoreNextFace?, turn: Float, amount: Float, path: Path, arrow: VectorPainter) {
    val target = to ?: from
    val ink = lerp(from.colors.ink, target.colors.ink, amount)
    LoreMorphs.draw(from.look, target.look, amount, LoreSeat(center, size.minDimension / 2f), path)
    drawPath(path, lerp(from.colors.container, target.colors.container, amount))

    fun face(face: LoreNextFace, shift: Float) {
        val side = size.height * NEXT_ARROW_SHARE
        val word = face.word?.size?.height ?: 0
        val top = (size.height - word - side) / 2f + shift
        face.word?.let { drawText(it, ink, topLeft = Offset((size.width - it.size.width) / 2f, top)) }
        drawIcon(arrow, ink, Offset((size.width - side) / 2f, top + word), side)
    }
    clipPath(path) {
        // An arrow on its own has nothing new to say.
        val moves = to != null && turn != 0f && (from.word != null || to.word != null)
        face(from, if (moves) -turn * size.height else 0f)
        if (moves) face(target, ((if (turn < 0f) -1f else 1f) - turn) * size.height)
    }
}

internal const val LORE_NEXT_TAG = "lore_next"

private const val NOTHING_TO_ADD = 0.38f
private const val TALL_ROW = 80f
private const val BUTTON = 68f
private const val COMPACT_BUTTON = 56f
private const val NEXT_WORD_SHARE = 0.23f
private const val NEXT_ARROW_SHARE = 0.2f
