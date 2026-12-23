package cx.aswin.boxlore.feature.history.timeline

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButtonColors
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cx.aswin.boxlore.core.designsystem.components.BoxloreDropdownMenu
import cx.aswin.boxlore.core.designsystem.components.OptimizedImage
import cx.aswin.boxlore.core.designsystem.components.rememberBoxloreMenuState
import cx.aswin.boxlore.core.designsystem.theme.ExpressivePressFeedback
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.designsystem.theme.expressiveClickable
import cx.aswin.boxlore.feature.history.R
import cx.aswin.boxlore.feature.history.insights.BigNumber
import cx.aswin.boxlore.feature.history.insights.ColorShape
import cx.aswin.boxlore.feature.history.insights.JoinGap
import cx.aswin.boxlore.feature.history.insights.PlayButton
import cx.aswin.boxlore.feature.history.insights.Scallops
import cx.aswin.boxlore.feature.history.insights.WavyProgress
import cx.aswin.boxlore.feature.history.insights.joinedShape
import cx.aswin.boxlore.feature.history.story.StoryText
import cx.aswin.boxlore.feature.history.story.StoryType
import cx.aswin.boxlore.feature.history.story.headline
import cx.aswin.boxlore.feature.history.story.rememberStoryPalette
import cx.aswin.boxlore.feature.history.story.sized
import java.time.LocalDate
import java.time.format.TextStyle

/** The Timeline's type. */
internal object TimelineType {
    val title @Composable get() = StoryType.of(16f, 20f, GoogleSansWeight.semiBold)
    val meta @Composable get() = StoryType.of(14f, 18f)
    val status @Composable get() = StoryType.of(14f, 18f, GoogleSansWeight.medium)
    val header @Composable get() = StoryType.of(17f, 22f, GoogleSansWeight.semiBold)
    val month @Composable get() = StoryType.headline().sized(28f)
    val label @Composable get() = StoryType.of(14f, 20f, GoogleSansWeight.semiBold)
}

/**
 * The primary play disc on a cover: [size] across, a [iconSize] play icon in onPrimary. Its touch
 * area is 48dp, centred on the disc ([modifier] places the disc itself), so a tap just beside a
 * small disc still resumes; the disc and its colour shrink together when pressed.
 */
@Composable
internal fun TimelinePlayDisc(contentDescription: String, size: Int, iconSize: Int, onClick: () -> Unit, modifier: Modifier = Modifier,) {
    val reach = maxOf(size, PLAY_DISC_TOUCH)
    // [modifier] places a [size] box; the touch box is that box grown to [reach] around the same centre
    // (laid out at [reach] and moved back by half the difference), so the disc stays exactly where it was.
    val shift = ((reach - size) / 2).dp
    Box(
        modifier
            .offset(x = shift, y = shift)
            .size(reach.dp)
            .expressiveClickable(shape = CircleShape, feedback = ExpressivePressFeedback.Control, onClick = onClick)
            .semantics {
                this.contentDescription = contentDescription
                role = Role.Button
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(size.dp).background(MaterialTheme.colorScheme.primary, CircleShape).testTag(PLAY_DISC_TAG), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(iconSize.dp))
        }
    }
}

/** The play disc's touch size and its visible disc's test tag. */
private const val PLAY_DISC_TOUCH = 48
const val PLAY_DISC_TAG = "history_play_disc"

/** "Finished", or how far the listener got and what is left; and whether it is liked. */
@Composable
internal fun TimelineEpisodeStatus(episode: TimelineEpisode, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (episode.isFinished) {
            Icon(Icons.Rounded.Check, contentDescription = null, tint = colors.primary, modifier = Modifier.size(18.dp))
            Text(stringResource(R.string.history_row_finished), style = TimelineType.status, color = colors.primary)
        } else {
            // The words come first: the wave takes what they leave.
            WavyProgress(episode.progress, colors.primary, colors.outlineVariant, Modifier.weight(1f, fill = false).widthIn(max = 54.dp))
            if (episode.item.durationMs > 0L) Text(timeLeftText(episode.remainingMs), style = TimelineType.meta, color = colors.onSurfaceVariant)
        }
        if (episode.item.isLiked) Icon(Icons.Rounded.Favorite, contentDescription = stringResource(R.string.history_row_liked), tint = colors.primary, modifier = Modifier.requiredSize(16.dp))
    }
}

/** Callbacks of an episode row. */
internal data class TimelineEpisodeActions(
    val onOpen: (TimelineEpisode) -> Unit,
    val onPlay: (TimelineEpisode) -> Unit,
    val onGoToShow: (TimelineEpisode) -> Unit,
    val onRemove: (TimelineEpisode) -> Unit,
)

/** How large the days at the list's side are. */
internal enum class RailSize(val width: Dp, val shape: Dp, val number: Float) {
    Usual(66.dp, 60.dp, 26f),
    Narrow(54.dp, 50.dp, 22f),
}

/**
 * A row of a day: the first one makes room for the day itself at its side and is never shorter than
 * it; the others take the whole width.
 */
@Composable
internal fun DayRow(place: RowPlace, today: LocalDate, rail: RailSize, content: @Composable (RoundedCornerShape) -> Unit) {
    val joined = joinedShape(place.first, place.last, large = OUTER_CORNER)
    // Nothing is above this corner but the day: it is an outer one.
    val shape = if (place.underDay) joined.copy(topStart = CornerSize(OUTER_CORNER.dp)) else joined
    Layout(
        content = {
            Box { place.day?.let { DayRail(it, place.look, today, rail) } }
            Box(Modifier.testTag(DAY_ROW_TAG), propagateMinConstraints = true) { content(shape) }
        },
        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = JoinGap),
    ) { (day, row), constraints ->
        val side = if (place.day == null) 0 else rail.width.roundToPx() + RAIL_GAP.roundToPx()
        val dayAt = day.measure(Constraints(maxWidth = rail.width.roundToPx()))
        val width = maxOf(0, constraints.maxWidth - side)
        val rowAt = row.measure(Constraints(minWidth = width, maxWidth = width, minHeight = dayAt.height))
        layout(constraints.maxWidth, rowAt.height) {
            dayAt.placeRelative(0, 0)
            rowAt.placeRelative(side, 0)
        }
    }
}

private const val OUTER_CORNER = 28f
private val RAIL_GAP = 10.dp

/** A day at the list's side: its number in a shape, its weekday and its listening. */
@Composable
private fun DayRail(day: TimelineDay, look: DayLook, today: LocalDate, rail: RailSize) {
    val palette = rememberStoryPalette()
    val locale = currentLocale()
    val (color, text) = when (look) {
        DayLook.LATEST -> palette.vivid to Color.White
        DayLook.BIGGEST -> palette.onGreen to palette.greenInk
        DayLook.PLAIN -> palette.nightTo to palette.deep
    }
    val title = dayTitle(day.date, today)
    val listened = day.listenedMs.takeIf { it > 0L }?.let { durationText(it) }
    Column(
        Modifier.width(rail.width).testTag(DAY_RAIL_TAG).clearAndSetSemantics {
            contentDescription = listOfNotNull(title, listened).joinToString()
            heading()
        },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ColorShape(color, if (look == DayLook.BIGGEST) Scallops.small else CircleShape, Modifier.size(rail.shape)) {
            BigNumber(day.date.dayOfMonth.toString(), rail.number, 14f, text)
        }
        Text(day.date.dayOfWeek.getDisplayName(TextStyle.SHORT_STANDALONE, locale), style = StoryType.of(14f, 18f, GoogleSansWeight.semiBold), color = MaterialTheme.colorScheme.onSurface, maxLines = 1, modifier = Modifier.padding(top = 6.dp))
        if (listened != null) DayListened(day.listenedMs)
    }
}

/** From ten hours a day's minutes no longer fit under its date. */
private const val WHOLE_HOURS_FROM_MS = 10 * 3_600_000L

/** A day's listening on the one short line under its date. */
@Composable
internal fun DayListened(ms: Long) {
    Text(
        when {
            TimelineTime.hoursMinutes(ms) == null -> stringResource(R.string.history_duration_under_minute_short)
            ms >= WHOLE_HOURS_FROM_MS -> StoryText.hoursShort(ms)
            else -> durationText(ms)
        },
        style = StoryType.of(13f, 17f),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        softWrap = false,
        // The column doesn't grow with large text, so the line may get as small as it does with usual text.
        autoSize = TextAutoSize.StepBased(minFontSize = with(LocalDensity.current) { 9.dp.toSp() }, maxFontSize = 13.sp),
    )
}

/** A day at the Timeline's side, and a row of a day: their test tags. */
const val DAY_RAIL_TAG = "timeline_day"
const val DAY_ROW_TAG = "timeline_day_row"

/** An episode of a day: its cover (with a play disc while unfinished), title, show and how it stands, and a menu (go to show, remove). */
@Composable
internal fun TimelineEpisodeRow(episode: TimelineEpisode, actions: TimelineEpisodeActions, shape: RoundedCornerShape) {
    val item = episode.item
    val colors = MaterialTheme.colorScheme
    Row(
        modifier =
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surfaceContainer)
            .expressiveClickable(shape = shape) { actions.onOpen(episode) }
            .padding(start = 10.dp, top = 10.dp, bottom = 10.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(modifier = Modifier.size(64.dp)) {
            OptimizedImage(
                url = item.episodeImageUrl,
                fallbackUrls = listOf(item.podcastImageUrl),
                proxyWidth = 256,
                contentDescription = null,
                modifier = Modifier.size(64.dp).clip(RoundedCornerShape(16.dp)),
            )
            if (episode.isUnfinished) {
                TimelinePlayDisc(
                    contentDescription = stringResource(R.string.history_resume, item.episodeTitle),
                    size = 28,
                    iconSize = 16,
                    onClick = { actions.onPlay(episode) },
                    modifier = Modifier.align(Alignment.BottomEnd).padding(end = 4.dp, bottom = 4.dp),
                )
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(item.episodeTitle, style = TimelineType.title, color = colors.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(item.podcastName, style = TimelineType.meta, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            TimelineEpisodeStatus(episode)
        }
        TimelineRowMenu(episode, actions)
    }
}

/** Many episodes of one show in a row, as one block: how many, from when to when, and a way to see them all. */
@Composable
internal fun TimelineRunBlock(run: TimelineRun, open: Boolean, shape: RoundedCornerShape, onToggle: () -> Unit) {
    val palette = rememberStoryPalette()
    val latest = run.episodes.first().item
    val count = run.episodes.size
    Column(Modifier.fillMaxWidth().clip(shape).background(palette.dusk).padding(16.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.semantics(mergeDescendants = true) { }) {
            OptimizedImage(url = latest.podcastImageUrl ?: latest.episodeImageUrl, proxyWidth = 256, contentDescription = null, modifier = Modifier.size(80.dp).clip(RoundedCornerShape(19.dp)))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(pluralStringResource(R.plurals.history_run_title, count, count), style = StoryType.headline().sized(22f), color = palette.onContainer)
                Text(latest.podcastName, style = StoryType.of(15f, 19f, GoogleSansWeight.medium), color = palette.onGreen, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 14.dp).clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            // Oldest first, each as long as its episode.
            run.episodes.reversed().forEachIndexed { index, episode ->
                Box(Modifier.weight(episode.item.durationMs.coerceIn(SHORTEST_PART, LONGEST_PART).toFloat()).height(14.dp).clip(CircleShape).background(if (index % 2 == 0) palette.onGreen else palette.primary))
            }
        }
        FlowRow(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
            val from = run.startedAt
            val ended = clockTime(run.endedAt)
            Text(if (from != null) stringResource(R.string.history_run_times, clockTime(from), ended) else stringResource(R.string.history_run_until, ended), style = StoryType.of(14f, 18f), color = palette.nightTo, modifier = Modifier.padding(vertical = 4.dp))
            val pill = RoundedCornerShape(24.dp)
            Row(
                Modifier.heightIn(min = 48.dp).clip(pill).background(palette.bands.last()).expressiveClickable(shape = pill, feedback = ExpressivePressFeedback.Control, onClick = onToggle).semantics { role = Role.Button }.padding(start = 16.dp, end = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(if (open) R.string.history_run_fold else R.string.history_run_open), style = StoryType.of(14f, 18f, GoogleSansWeight.semiBold), color = palette.onContainer)
                Icon(if (open) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown, contentDescription = null, tint = palette.onContainer, modifier = Modifier.size(22.dp))
            }
        }
    }
}

private const val SHORTEST_PART = 5 * 60_000L
private const val LONGEST_PART = 180 * 60_000L

@Composable
private fun TimelineRowMenu(episode: TimelineEpisode, actions: TimelineEpisodeActions) {
    // Keyed by the episode, so a reused row never opens another row's menu; saved through a fold.
    val menu = rememberBoxloreMenuState(episode.item.episodeId)
    val goToShow = stringResource(R.string.history_go_to_show)
    val remove = stringResource(R.string.history_remove_from_history)
    Box {
        IconButton(onClick = menu::open, modifier = Modifier.width(40.dp).height(48.dp)) {
            Icon(
                Icons.Rounded.MoreVert,
                contentDescription = stringResource(R.string.history_more_options_for, episode.item.episodeTitle),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
        BoxloreDropdownMenu(menu) {
            group { item(goToShow, onClick = { actions.onGoToShow(episode) }, leadingIcon = Icons.Rounded.Podcasts) }
            group { item(remove, onClick = { actions.onRemove(episode) }, leadingIcon = Icons.Rounded.DeleteOutline, destructive = true) }
        }
    }
}

private val JUMP_COVER = 172.dp
private val JUMP_CORNER = 36.dp

/** A Jump back in card: the whole cover, how far the listener got with a play button beside it, and the title. */
@Composable
internal fun JumpBackInCard(episode: TimelineEpisode, actions: TimelineEpisodeActions, modifier: Modifier = Modifier) {
    val item = episode.item
    val colors = MaterialTheme.colorScheme
    Column(
        // The press layer clips to its shape: at the top, the card's corners are the cover's.
        modifier = modifier.width(JUMP_COVER).expressiveClickable(shape = RoundedCornerShape(topStart = JUMP_CORNER, topEnd = JUMP_CORNER)) { actions.onOpen(episode) },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OptimizedImage(
            url = item.episodeImageUrl,
            fallbackUrls = listOf(item.podcastImageUrl),
            proxyWidth = 512,
            contentDescription = null,
            modifier = Modifier.size(JUMP_COVER).clip(RoundedCornerShape(JUMP_CORNER)),
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                WavyProgress(episode.progress, colors.primary, colors.outlineVariant)
                if (item.durationMs > 0L) Text(timeLeftText(episode.remainingMs), style = TimelineType.meta, color = colors.onSurfaceVariant, maxLines = 2)
            }
            PlayButton(stringResource(R.string.history_resume, item.episodeTitle)) { actions.onPlay(episode) }
        }
        Text(item.episodeTitle, style = TimelineType.title, color = colors.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** History's selectors: surfaceContainerHigh segments, the chosen one primary, as on the boards. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun historySelectorColors(): ToggleButtonColors {
    val colors = MaterialTheme.colorScheme
    return ToggleButtonDefaults.colors(
        containerColor = colors.surfaceContainerHigh,
        contentColor = colors.onSurface,
        checkedContainerColor = colors.primary,
        checkedContentColor = colors.onPrimary,
    )
}

/** A 48dp chip on [container]; once [selected], a primary pill. */
@Composable
internal fun TimelineChip(selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, container: Color = MaterialTheme.colorScheme.surfaceContainerHighest, content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val corner by animateDpAsState(if (selected) 24.dp else 14.dp, label = "chipCorner")
    val color by animateColorAsState(if (selected) colors.primary else container, label = "chipColour")
    val shape = RoundedCornerShape(corner)
    Box(
        // The press layer wraps the colour, so the whole chip shrinks as one piece.
        modifier = modifier.height(48.dp).expressiveClickable(shape = shape, feedback = ExpressivePressFeedback.Control, onClick = onClick).background(color, shape),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides if (selected) colors.onPrimary else colors.onSurface) { content() }
    }
}
