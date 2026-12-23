package cx.aswin.boxlore.feature.player.v2.styles

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cx.aswin.boxlore.core.designsystem.components.BoxLoreLoader
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.designsystem.theme.expressiveClickable
import cx.aswin.boxlore.feature.player.R
import cx.aswin.boxlore.feature.player.v2.PlayerSpeedAudio
import cx.aswin.boxlore.feature.player.v2.logic.downloadLabel
import cx.aswin.boxlore.feature.player.v2.logic.formatSpeedLabel
import cx.aswin.boxlore.feature.player.v2.rememberSleepCountdown
import cx.aswin.boxlore.feature.player.v2.speedChipIsActive

/** One button of a [ToolRow]. */
internal data class PlayerTool(
    val icon: ImageVector,
    val label: String,
    val onClick: () -> Unit,
    val active: Boolean = false,
    val loading: Boolean = false,
    val enabled: Boolean = true,
    /** Shown under a smaller icon, such as the sleep timer's time left. */
    val status: String? = null,
    /** Drawn instead of the icon, such as the speed. */
    val text: String? = null,
)

/**
 * Connected buttons that share one outline: round at the row's ends, nearly square between. One that
 * is on fills with the strong colour and goes fully round, and the one under a finger widens.
 */
@Composable
internal fun ToolRow(tools: List<PlayerTool>, colors: ColorScheme, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        tools.forEachIndexed { index, tool -> ToolButton(tool, colors, first = index == 0, last = index == tools.lastIndex) }
    }
}

@Composable
private fun RowScope.ToolButton(tool: PlayerTool, colors: ColorScheme, first: Boolean, last: Boolean) {
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    val weight by animateFloatAsState(if (pressed) 1.18f else 1f, spring(0.6f, 400f), label = "toolWidth")
    val shape = connectedShape(first, last, tool.active)
    val container by animateColorAsState(if (tool.active) colors.primary else colors.surfaceContainerHigh, tween(200), label = "toolContainer")
    val ink = if (tool.active) colors.onPrimary else colors.onSurface
    val content by animateColorAsState(if (tool.enabled || tool.loading) ink else ink.copy(alpha = 0.4f), tween(200), label = "toolContent")
    Column(
        Modifier.weight(weight).fillMaxHeight()
            .expressiveClickable(interactionSource = press, enabled = tool.enabled, shape = shape, onClick = tool.onClick)
            .background(container, shape)
            .semantics(mergeDescendants = true) { role = Role.Button },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        when {
            tool.loading -> LoadingTool(tool.label, content)
            tool.text != null -> FittedLine(tool.text, MaterialTheme.typography.titleMedium.copy(fontWeight = GoogleSansWeight.bold), content, Modifier.padding(horizontal = 4.dp).semantics { contentDescription = tool.label })
            else -> Icon(tool.icon, tool.label, Modifier.size(if (tool.status == null) 26.dp else 20.dp), tint = content)
        }
        if (tool.status != null && !tool.loading) FittedLine(tool.status, MaterialTheme.typography.labelMedium.copy(fontWeight = GoogleSansWeight.bold, fontFeatureSettings = "tnum"), content, Modifier.padding(horizontal = 4.dp))
    }
}

@Composable
private fun LoadingTool(label: String, color: Color) {
    Box(Modifier.semantics { contentDescription = label }) { BoxLoreLoader.CircularWavy(modifier = Modifier.size(24.dp), size = 24.dp, color = color) }
}

/** Text inside a shape of a fixed size grows with the listener's setting only up to [most] times. */
@Composable
internal fun CappedText(most: Float, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val capped = remember(density, most) { if (density.fontScale > most) Density(density.density, most) else density }
    CompositionLocalProvider(LocalDensity provides capped, content = content)
}

/** One line that shrinks before it would ever be cut. */
@Composable
internal fun FittedLine(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    Text(text, modifier, color = color, style = style, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = style.fontSize, stepSize = 0.5.sp))
}

/** A connected group's corners: [active] buttons are fully round. */
@Composable
internal fun connectedShape(first: Boolean, last: Boolean, active: Boolean, outer: Dp = 30.dp, inner: Dp = 10.dp): Shape {
    val start by animateDpAsState(if (first || active) outer else inner, spring(0.7f, 380f), label = "toolStart")
    val end by animateDpAsState(if (last || active) outer else inner, spring(0.7f, 380f), label = "toolEnd")
    return RoundedCornerShape(topStart = start.coerceAtLeast(0.dp), bottomStart = start.coerceAtLeast(0.dp), topEnd = end.coerceAtLeast(0.dp), bottomEnd = end.coerceAtLeast(0.dp))
}

/** Sleep: the time left on a running timer, "End" for the end of the episode. */
@Composable
internal fun sleepTool(model: PlayerStyleModel, onClick: () -> Unit): PlayerTool {
    val countdown = rememberSleepCountdown(model.state.sleepTimerEnd)
    val status = if (model.state.sleepAtEndOfEpisode) stringResource(R.string.player_sleep_end) else countdown.takeIf { it.isNotEmpty() }
    return PlayerTool(Icons.Rounded.Bedtime, stringResource(R.string.minimal_sleep), onClick, active = status != null, status = status)
}

@Composable
internal fun downloadTool(model: PlayerStyleModel, onClick: () -> Unit): PlayerTool {
    val download = model.download
    return PlayerTool(if (download.isDownloaded) Icons.Rounded.DownloadDone else Icons.Rounded.Download, stringResource(downloadLabel(download.isDownloaded, download.isDownloading)), onClick, active = download.isDownloaded, loading = download.isDownloading)
}

@Composable
internal fun likeTool(model: PlayerStyleModel, onClick: () -> Unit): PlayerTool {
    val liked = model.state.isLiked
    return PlayerTool(if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, stringResource(if (liked) R.string.player_liked else R.string.player_like), onClick, active = liked)
}

@Composable
internal fun chaptersTool(model: PlayerStyleModel, onClick: () -> Unit): PlayerTool =
    PlayerTool(Icons.AutoMirrored.Rounded.FormatListBulleted, stringResource(R.string.player_chapters), onClick, loading = model.chaptersLoading, enabled = !model.chaptersLoading)

@Composable
internal fun moreTool(onClick: () -> Unit): PlayerTool = PlayerTool(Icons.Rounded.MoreHoriz, stringResource(R.string.player_more), onClick)

/** The speed now; it is on at any speed but the normal one, and while silence is trimmed. */
@Composable
internal fun speedTool(model: PlayerStyleModel, onClick: () -> Unit): PlayerTool {
    val audio = PlayerSpeedAudio.from(model.state)
    val speed = formatSpeedLabel(model.state.playbackSpeed)
    val label = if (audio.trimSilence && !audio.isCasting) {
        stringResource(R.string.player_speed_trim_on, speed)
    } else {
        stringResource(R.string.minimal_speed, speed)
    }
    return PlayerTool(Icons.Rounded.Speed, label, onClick, active = speedChipIsActive(model.state.playbackSpeed, audio), text = speed)
}
