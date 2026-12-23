package cx.aswin.boxlore.feature.player.v2.styles

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.analytics.TrackScreenView
import cx.aswin.boxlore.core.designsystem.components.BoxLoreLoader
import cx.aswin.boxlore.core.designsystem.components.BoxloreModalBottomSheet
import cx.aswin.boxlore.core.designsystem.layout.tabletSheetScroll
import cx.aswin.boxlore.core.designsystem.text.currentLocale
import cx.aswin.boxlore.core.designsystem.theme.ExpressivePressFeedback
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.designsystem.theme.expressiveClickable
import cx.aswin.boxlore.core.model.SleepTimerConstants
import cx.aswin.boxlore.core.model.text.LocaleFormats
import cx.aswin.boxlore.core.playback.PlayerState
import cx.aswin.boxlore.core.playback.ShowPlaybackPolicy
import cx.aswin.boxlore.feature.player.R
import cx.aswin.boxlore.feature.player.v2.PlayerSpeedAudio
import cx.aswin.boxlore.feature.player.v2.SecondarySelectionActions
import cx.aswin.boxlore.feature.player.v2.SpeedSheetAudioSection
import cx.aswin.boxlore.feature.player.v2.logic.formatSpeedLabel
import cx.aswin.boxlore.feature.player.v2.rememberSleepCountdown
import kotlin.math.abs

/** What the tools sheet shows: [All] of it from More, or only what the listener asked for. */
internal enum class PlayerToolsPage(val screen: String) { All("player_tools"), Speed("player_speed"), Sleep("player_sleep_timer") }

/** The sheet's own taps; each closes the sheet or leaves it open as its caller decides. */
internal data class PlayerToolsActions(
    val selection: SecondarySelectionActions,
    val onLike: () -> Unit = {},
    val onDownload: () -> Unit = {},
    val onComplete: () -> Unit = {},
    val onChapters: () -> Unit = {},
    val onTranscript: () -> Unit = {},
    val onNotes: () -> Unit = {},
    val onQueue: () -> Unit = {},
    val onDismiss: () -> Unit = {},
)

/** The expressive players' tools: speed with trim silence, the sleep timer, and every action the page itself has no room for. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlayerToolsSheet(page: PlayerToolsPage, model: PlayerStyleModel, actions: PlayerToolsActions) {
    TrackScreenView(page.screen)
    PlayerSheetFrame(model.colors, actions.onDismiss) { PlayerToolsContent(page, model, actions) }
}

/** A sheet in the player's colours, with room under it for the system bar. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlayerSheetFrame(colors: ColorScheme, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors) {
        BoxloreModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = colors.surfaceContainerLow,
            contentColor = colors.onSurface,
            shape = RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp),
            dragHandle = { BottomSheetDefaults.DragHandle(color = colors.onSurfaceVariant) },
        ) { content() }
    }
}

@Composable
internal fun PlayerToolsContent(page: PlayerToolsPage, model: PlayerStyleModel, actions: PlayerToolsActions) {
    Column(Modifier.fillMaxWidth().tabletSheetScroll().padding(start = 20.dp, end = 20.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        if (page != PlayerToolsPage.Sleep) SpeedTools(model.state, model.colors, actions.selection)
        if (page != PlayerToolsPage.Speed) {
            SleepTools(model.state, model.colors) { minutes ->
                actions.selection.onSleepTimerSelected(minutes)
                // Opened for the timer alone, the sheet is done once a length is picked.
                if (page == PlayerToolsPage.Sleep) actions.onDismiss()
            }
        }
        if (page == PlayerToolsPage.All) EpisodeTools(model, actions)
    }
}

@Composable
private fun ToolsHeading(title: String, colors: ColorScheme, detail: String? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        FittedLine(title, MaterialTheme.typography.titleMedium.copy(fontWeight = GoogleSansWeight.bold), colors.onSurface, Modifier.weight(1f).semantics { heading() })
        if (detail != null) Text(detail, color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"), maxLines = 1)
    }
}

@Composable
private fun SpeedTools(state: PlayerState, colors: ColorScheme, selection: SecondarySelectionActions) {
    val speeds = ShowPlaybackPolicy.SPEED_OPTIONS
    val current = speeds.indices.minByOrNull { abs(speeds[it] - state.playbackSpeed) } ?: 0
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Box(Modifier.padding(bottom = 7.dp)) { ToolsHeading(stringResource(R.string.player_playback_speed), colors) }
        ChoiceRow {
            StepButton(Icons.Rounded.Remove, stringResource(R.string.player_slower), current > 0, colors, first = true) { selection.onSpeedSelected(speeds[current - 1]) }
            SpeedNow(formatSpeedLabel(state.playbackSpeed), colors)
            StepButton(Icons.Rounded.Add, stringResource(R.string.player_faster), current < speeds.lastIndex, colors, last = true) { selection.onSpeedSelected(speeds[current + 1]) }
        }
        ChoiceRow(Modifier.selectableGroup()) {
            SPEED_PRESETS.forEachIndexed { index, speed ->
                ChoiceButton(formatSpeedLabel(speed), abs(state.playbackSpeed - speed) < 0.001f, colors, first = index == 0, last = index == SPEED_PRESETS.lastIndex) { selection.onSpeedSelected(speed) }
            }
        }
        SpeedSheetAudioSection(PlayerSpeedAudio.from(state), colors, selection.onUseAppSpeed, selection.onTrimSilenceChange)
    }
}

private val SPEED_PRESETS = listOf(0.8f, 1f, 1.5f, 2f)

@Composable
private fun SleepTools(state: PlayerState, colors: ColorScheme, onPick: (Int) -> Unit) {
    val locale = currentLocale()
    val countdown = rememberSleepCountdown(state.sleepTimerEnd)
    val running = state.sleepAtEndOfEpisode || (state.sleepTimerEnd ?: 0L) > System.currentTimeMillis()
    val options = listOf(0 to stringResource(R.string.player_off)) +
        listOf(15, 30, 45, 60, 120).map { it to LocaleFormats.duration(it * 60L, locale, LocaleFormats.DurationWidth.NARROW) } +
        (SleepTimerConstants.END_OF_EPISODE_MINUTES to stringResource(R.string.player_sleep_end_of_episode))
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Box(Modifier.padding(bottom = 7.dp)) { ToolsHeading(stringResource(R.string.minimal_sleep), colors, countdown.takeIf { it.isNotEmpty() }) }
        options.chunked(if (LocalDensity.current.fontScale >= LARGE_TEXT) 3 else 4).forEach { row ->
            ChoiceRow(Modifier.selectableGroup()) {
                row.forEachIndexed { index, (minutes, label) ->
                    // Off only with no timer; otherwise the length the listener picked stays marked while it runs.
                    val picked = when (minutes) {
                        0 -> !running
                        SleepTimerConstants.END_OF_EPISODE_MINUTES -> state.sleepAtEndOfEpisode
                        else -> running && !state.sleepAtEndOfEpisode && state.sleepTimerPresetMinutes == minutes
                    }
                    val wide = minutes == SleepTimerConstants.END_OF_EPISODE_MINUTES
                    ChoiceButton(label, picked, colors, first = index == 0, last = index == row.lastIndex, share = if (wide) 2.03f else 1f) { onPick(minutes) }
                }
            }
        }
    }
}

/** Like, Download, Complete, then the queue, chapters, transcript and notes when the page does not already have them. */
@Composable
private fun EpisodeTools(model: PlayerStyleModel, actions: PlayerToolsActions) {
    val played = model.state.isCompleted
    val tools = buildList {
        add(likeTool(model, actions.onLike))
        add(downloadTool(model, actions.onDownload))
        add(PlayerTool(if (played) Icons.Rounded.CheckCircle else Icons.Outlined.CheckCircle, stringResource(if (played) R.string.player_played else R.string.player_complete), actions.onComplete, active = played))
        if (!model.hasSupportPanel) {
            add(PlayerTool(Icons.AutoMirrored.Rounded.QueueMusic, stringResource(R.string.player_queue), actions.onQueue))
            if (model.hasChapters || model.chaptersLoading) add(chaptersTool(model, actions.onChapters))
            if (model.hasTranscript || model.transcriptLoading) {
                add(PlayerTool(Icons.Rounded.Subtitles, stringResource(R.string.player_transcript), actions.onTranscript, loading = model.transcriptLoading, enabled = model.state.currentTranscript.isNotEmpty()))
            }
            add(PlayerTool(Icons.AutoMirrored.Rounded.Notes, stringResource(R.string.player_show_notes), actions.onNotes))
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        balancedRows(tools, most = if (LocalDensity.current.fontScale >= LARGE_TEXT) 2 else 4).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                row.forEachIndexed { index, tool -> LabelledTool(tool, model.colors, first = index == 0, last = index == row.lastIndex) }
            }
        }
    }
}

/** From here a button's words need more width than a full row gives them. */
internal const val LARGE_TEXT = 1.5f

/** As few rows of at most [most] as it takes, filled evenly: of four, 7 becomes 4 and 3, 5 becomes 3 and 2. */
internal fun <T> balancedRows(items: List<T>, most: Int): List<List<T>> {
    if (items.isEmpty()) return emptyList()
    val rows = (items.size + most - 1) / most
    var next = 0
    return List(rows) { row ->
        val size = items.size / rows + if (row < items.size % rows) 1 else 0
        items.subList(next, next + size).also { next += size }
    }
}

@Composable
private fun RowScope.LabelledTool(tool: PlayerTool, colors: ColorScheme, first: Boolean, last: Boolean) {
    val shape = connectedShape(first, last, tool.active, outer = 28.dp)
    val container by animateColorAsState(if (tool.active) colors.primary else colors.surfaceContainerHigh, tween(200), label = "labelledContainer")
    val ink = if (tool.active) colors.onPrimary else colors.onSurface
    val content = if (tool.enabled || tool.loading) ink else ink.copy(alpha = 0.4f)
    Column(
        Modifier.weight(1f).height(72.dp)
            .expressiveClickable(enabled = tool.enabled, shape = shape, feedback = ExpressivePressFeedback.Control, onClick = tool.onClick)
            .background(container, shape)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                if (tool.active) selected = true
            }.padding(horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        if (tool.loading) BoxLoreLoader.CircularWavy(modifier = Modifier.size(24.dp), size = 24.dp, color = content) else Icon(tool.icon, null, Modifier.size(24.dp), tint = content)
        FittedLine(tool.label, MaterialTheme.typography.labelLarge.copy(fontWeight = GoogleSansWeight.medium), content)
    }
}

@Composable
private fun ChoiceRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) =
    Row(modifier.fillMaxWidth().heightIn(min = 52.dp).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(3.dp), content = content)

/** One of several choices: the picked one takes the strong colour and goes fully round. */
@Composable
private fun RowScope.ChoiceButton(label: String, picked: Boolean, colors: ColorScheme, first: Boolean, last: Boolean, share: Float = 1f, onClick: () -> Unit) {
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    val width by animateFloatAsState(if (pressed) share * 1.14f else share, spring(0.6f, 400f), label = "choiceWidth")
    val shape = connectedShape(first, last, picked, outer = 26.dp)
    val container by animateColorAsState(if (picked) colors.primary else colors.surfaceContainerHigh, tween(200), label = "choiceContainer")
    Box(
        Modifier.weight(width).fillMaxHeight().heightIn(min = 52.dp)
            .expressiveClickable(interactionSource = press, shape = shape, onClick = onClick)
            .background(container, shape)
            .semantics(mergeDescendants = true) {
                role = Role.RadioButton
                selected = picked
            }.padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) { FittedLine(label, MaterialTheme.typography.titleSmall.copy(fontWeight = GoogleSansWeight.semiBold), if (picked) colors.onPrimary else colors.onSurface) }
}

@Composable
private fun RowScope.StepButton(icon: ImageVector, label: String, enabled: Boolean, colors: ColorScheme, first: Boolean = false, last: Boolean = false, onClick: () -> Unit) {
    val shape = connectedShape(first, last, active = false, outer = 26.dp)
    Box(
        Modifier.weight(1f).fillMaxHeight().heightIn(min = 52.dp)
            .expressiveClickable(enabled = enabled, shape = shape, feedback = ExpressivePressFeedback.Control, onClick = onClick)
            .background(colors.surfaceContainerHigh, shape)
            .graphicsLayer { alpha = if (enabled) 1f else 0.4f },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, Modifier.size(24.dp), tint = colors.onSurface) }
}

/** The speed now, between Slower and Faster: a value that screen readers announce as it changes, not a button. */
@Composable
private fun RowScope.SpeedNow(label: String, colors: ColorScheme) {
    val description = stringResource(R.string.player_playback_speed)
    Box(
        Modifier.weight(1.4f).fillMaxHeight().heightIn(min = 52.dp).background(colors.tertiaryContainer, RoundedCornerShape(10.dp)).semantics(mergeDescendants = true) {
            contentDescription = description
            stateDescription = label
            liveRegion = LiveRegionMode.Polite
        },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, Modifier.clearAndSetSemantics {}, color = colors.onTertiaryContainer, style = MaterialTheme.typography.headlineSmall, fontWeight = GoogleSansWeight.bold, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
