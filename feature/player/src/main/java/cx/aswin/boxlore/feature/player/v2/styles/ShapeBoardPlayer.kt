package cx.aswin.boxlore.feature.player.v2.styles

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import cx.aswin.boxlore.core.designsystem.text.currentLocale
import cx.aswin.boxlore.core.designsystem.theme.ExpressivePressFeedback
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.designsystem.theme.expressiveClickable
import cx.aswin.boxlore.core.model.text.LocaleFormats
import cx.aswin.boxlore.feature.player.R
import cx.aswin.boxlore.feature.player.v2.PlayerSpeedAudio
import cx.aswin.boxlore.feature.player.v2.logic.PlayerStyleSection
import cx.aswin.boxlore.feature.player.v2.logic.PlayerStyleSpace
import cx.aswin.boxlore.feature.player.v2.logic.ShapeBoardMetrics
import cx.aswin.boxlore.feature.player.v2.logic.formatSpeedLabel
import cx.aswin.boxlore.feature.player.v2.logic.remainingMinutes
import cx.aswin.boxlore.feature.player.v2.logic.shapeBoardMetrics
import cx.aswin.boxlore.feature.player.v2.speedChipIsActive
import java.text.NumberFormat

/** Shape board: every control has its own shape, and the ones listeners use most are the biggest. */
@Composable
internal fun ShapeBoardPlayer(model: PlayerStyleModel, actions: PlayerStyleActions, scrub: PlayerScrub, space: PlayerStyleSpace, section: PlayerStyleSection) {
    val metrics = remember(space, section) { shapeBoardMetrics(space, section) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(metrics.gap.dp)) {
        if (section != PlayerStyleSection.Transport) {
            CoverRow(model, actions, scrub, metrics)
            EpisodeHeading(
                model,
                actions,
                Modifier.fillMaxWidth().height(metrics.title.dp).background(model.colors.surfaceContainerLow, RoundedCornerShape(30.dp)).padding(horizontal = 22.dp, vertical = 6.dp),
                HeadingLook(centered = false, maxSize = 22.sp),
            )
        }
        if (section != PlayerStyleSection.Heading) {
            BlockProgress(model, scrub, actions.onSeek, Modifier.height(metrics.progress.dp))
            BigButtons(model, actions, metrics)
        }
        if (metrics.upNext > 0f) UpNextPill(model, actions, Modifier.height(metrics.upNext.dp))
        if (section != PlayerStyleSection.Heading) {
            val tools = buildList {
                add(sleepTool(model, actions.onSleep))
                add(downloadTool(model, actions.onDownload))
                add(likeTool(model, actions.onLike))
                if (model.hasChapters || model.chaptersLoading) add(chaptersTool(model, actions.onChapters))
                add(moreTool(actions.onMore))
            }
            ToolRow(tools, model.colors, Modifier.height(metrics.tools.dp))
        }
    }
}

@Composable
private fun CoverRow(model: PlayerStyleModel, actions: PlayerStyleActions, scrub: PlayerScrub, metrics: ShapeBoardMetrics) {
    Row(Modifier.fillMaxWidth().height(metrics.coverRow.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PlayerCover(model, scrub, Modifier.size(metrics.coverRow.dp), coverShape(metrics.coverRow.dp))
        if (metrics.sideStacked) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.weight(0.6f).fillMaxWidth(), contentAlignment = Alignment.Center) { TimeLeftShape(model, scrub) }
                SpeedPill(model, actions.onSpeed, Modifier.weight(0.4f).fillMaxWidth())
            }
        } else {
            Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) { TimeLeftShape(model, scrub) }
            SpeedPill(model, actions.onSpeed, Modifier.weight(1f).fillMaxHeight())
        }
    }
}

/** How long is left, in a scalloped shape that turns while the episode plays. It says; it does not do. */
@Composable
private fun TimeLeftShape(model: PlayerStyleModel, scrub: PlayerScrub) {
    val colors = model.colors
    val minutes by remember(scrub, model.state.duration) { derivedStateOf { remainingMinutes(model.state.duration, scrub.shownMs) } }
    val known = model.state.duration > 0L
    val locale = currentLocale()
    val time = if (known) LocaleFormats.duration(minutes * 60L, locale, LocaleFormats.DurationWidth.NARROW) else stringResource(R.string.minimal_unknown_duration)
    val description = stringResource(R.string.player_mini_time_left, time)
    val turn = rememberTurn(model.isMoving, LEFT_TURN_MS)
    val shape = rememberMorphShape(PlayerShapes.Circle, PlayerShapes.Cookie9, active = true)
    BoxWithConstraints(Modifier.square().clearAndSetSemantics { contentDescription = description }, contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxSize().graphicsLayer { rotationZ = turn.floatValue }.background(colors.tertiaryContainer, shape))
        // The words are sized by the shape, which is big already, so they fit it at every text size.
        val side = maxWidth
        CappedText(1f) {
            Column(Modifier.fillMaxWidth(0.74f), horizontalAlignment = Alignment.CenterHorizontally) {
                // Under an hour the number stands alone and big, with its unit on the line below.
                val short = known && minutes < MINUTES_IN_HOUR
                val number = if (short) remember(minutes, locale) { NumberFormat.getIntegerInstance(locale).format(minutes) } else time
                val size = (side.value * if (short) 0.34f else 0.24f).sp
                FittedLine(number, MaterialTheme.typography.displaySmall.copy(fontSize = size, lineHeight = 1.05.em, fontWeight = GoogleSansWeight.bold, fontFeatureSettings = "tnum"), colors.onTertiaryContainer)
                val label = (side.value * 0.125f).coerceAtLeast(11f).sp
                FittedLine(stringResource(if (short) R.string.player_minutes_left else R.string.player_time_left), MaterialTheme.typography.labelLarge.copy(fontSize = label, lineHeight = 1.2.em), colors.onTertiaryContainer)
            }
        }
    }
}

private const val LEFT_TURN_MS = 40_000
private const val MINUTES_IN_HOUR = 60

@Composable
private fun SpeedPill(model: PlayerStyleModel, onClick: () -> Unit, modifier: Modifier) {
    val colors = model.colors
    val audio = PlayerSpeedAudio.from(model.state)
    val speed = formatSpeedLabel(model.state.playbackSpeed)
    val active = speedChipIsActive(model.state.playbackSpeed, audio)
    val description = if (audio.trimSilence && !audio.isCasting) stringResource(R.string.player_speed_trim_on, speed) else stringResource(R.string.minimal_speed, speed)
    Box(
        modifier.expressiveClickable(shape = CircleShape, feedback = ExpressivePressFeedback.Control, onClick = onClick)
            .background(if (active) colors.primary else colors.surfaceContainerHigh, CircleShape)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = description
            }.padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) { FittedLine(speed, MaterialTheme.typography.headlineMedium.copy(fontWeight = GoogleSansWeight.semiBold), if (active) colors.onPrimary else colors.onSurface) }
}

@Composable
private fun BigButtons(model: PlayerStyleModel, actions: PlayerStyleActions, metrics: ShapeBoardMetrics) {
    val colors = model.colors
    Row(Modifier.fillMaxWidth().height(metrics.cluster.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        PlayShapeButton(model, PlayLook(PlayerShapes.Cookie12, PlayerShapes.Circle, colors.primary, colors.onPrimary, iconShare = 0.36f), actions.onPlayPause, Modifier.size(metrics.play.dp))
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SeekButton(model, forward = true, CircleShape, actions.onForward, Modifier.weight(0.6f).fillMaxWidth(), ButtonLook(colors.primaryContainer, colors.onPrimaryContainer, 48.dp))
            SeekButton(model, forward = false, CircleShape, actions.onBack, Modifier.weight(0.4f).fillMaxWidth(), ButtonLook(colors.primaryContainer, colors.onPrimaryContainer, 36.dp))
        }
    }
}
