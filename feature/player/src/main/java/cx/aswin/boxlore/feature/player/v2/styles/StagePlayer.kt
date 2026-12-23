package cx.aswin.boxlore.feature.player.v2.styles

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cx.aswin.boxlore.feature.player.v2.logic.PlayerStyleSection
import cx.aswin.boxlore.feature.player.v2.logic.PlayerStyleSpace
import cx.aswin.boxlore.feature.player.v2.logic.StageMetrics
import cx.aswin.boxlore.feature.player.v2.logic.stageMetrics
import cx.aswin.boxlore.feature.player.v2.logic.stageShapeStep

/** Stage: the cover stands on two shapes that turn while the episode plays, and change with each chapter. */
@Composable
internal fun StagePlayer(model: PlayerStyleModel, actions: PlayerStyleActions, scrub: PlayerScrub, space: PlayerStyleSpace, section: PlayerStyleSection) {
    val metrics = remember(space, section) { stageMetrics(space, section) }
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(metrics.gap.dp), Alignment.CenterHorizontally) {
        if (section != PlayerStyleSection.Transport) {
            if (metrics.compact) {
                Row(Modifier.fillMaxWidth().height(metrics.title.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    StageCover(model, scrub, metrics)
                    EpisodeHeading(model, actions, Modifier.weight(1f).fillMaxHeight(), HeadingLook(centered = false, maxSize = 21.sp))
                }
            } else {
                StageCover(model, scrub, metrics)
                EpisodeHeading(model, actions, Modifier.fillMaxWidth().height(metrics.title.dp).padding(horizontal = 8.dp), HeadingLook(maxSize = 24.sp))
            }
        }
        if (section != PlayerStyleSection.Heading) {
            WaveProgressWithTimes(model, scrub, actions, Modifier.height(metrics.progress.dp).padding(horizontal = 8.dp))
            StageButtons(model, actions, metrics)
            val tools = listOf(speedTool(model, actions.onSpeed), sleepTool(model, actions.onSleep), downloadTool(model, actions.onDownload), likeTool(model, actions.onLike), moreTool(actions.onMore))
            ToolRow(tools, model.colors, Modifier.height(metrics.tools.dp))
            if (metrics.upNext > 0f) UpNextPill(model, actions, Modifier.height(metrics.upNext.dp))
        }
    }
}

@Composable
private fun StageCover(model: PlayerStyleModel, scrub: PlayerScrub, metrics: StageMetrics) {
    val colors = model.colors
    val playing = model.state.isPlaying
    val step by remember(scrub, model.state.currentChapters, model.state.duration) {
        derivedStateOf { stageShapeStep(model.state.currentChapters, scrub.shownMs, model.state.duration) }
    }
    val cycle = PlayerShapes.StageCycle
    val front = rememberMeltingShape(if (playing) cycle[step % cycle.size] else PlayerShapes.Block)
    val back = rememberMeltingShape(if (playing) cycle[(step + 3) % cycle.size] else PlayerShapes.Block)
    val frontTurn = rememberTurn(model.isMoving, STAGE_TURN_MS, settles = true)
    val backTurn = rememberTurn(model.isMoving, STAGE_TURN_MS * 3 / 2, settles = true)
    val spread by animateFloatAsState(if (playing) 1f else 0f, spring(0.62f, 130f), label = "stageSpread")
    Box(Modifier.size(metrics.stage.dp), contentAlignment = Alignment.Center) {
        // The back shape turns the other way, a little ahead, so its colour shows between the front one's edges.
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                rotationZ = BACK_TILT * (0.4f + 0.6f * spread) - backTurn.floatValue
                scaleX = 0.82f + 0.18f * spread
                scaleY = scaleX
            }.background(colors.tertiaryContainer, back),
        )
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                rotationZ = frontTurn.floatValue
                scaleX = 0.82f + (FRONT_SCALE - 0.82f) * spread
                scaleY = scaleX
            }.background(colors.primaryContainer, front),
        )
        PlayerCover(model, scrub, Modifier.size((metrics.stage * COVER_SHARE).dp), coverShape((metrics.stage * COVER_SHARE).dp))
    }
}

private const val STAGE_TURN_MS = 48_000

// Small and round enough that the cover's corners stay on every shape of the cycle as it turns.
internal const val COVER_SHARE = 0.57f
internal const val FRONT_SCALE = 0.95f
private const val BACK_TILT = 20f

@Composable
private fun StageButtons(model: PlayerStyleModel, actions: PlayerStyleActions, metrics: StageMetrics) {
    val colors = model.colors
    MediaDirection {
        Row(Modifier.fillMaxWidth().height(metrics.transport.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SeekButton(model, forward = false, connectedShape(first = true, last = false, active = false, outer = 46.dp, inner = 18.dp), actions.onBack, Modifier.weight(1f).fillMaxHeight(), look = model.colors.plainButton(38.dp))
            PillPlayButton(model, actions.onPlayPause, Modifier.weight(1.45f).fillMaxHeight())
            SeekButton(model, forward = true, connectedShape(first = false, last = true, active = false, outer = 46.dp, inner = 18.dp), actions.onForward, Modifier.weight(1f).fillMaxHeight(), look = model.colors.plainButton(38.dp))
        }
    }
}
