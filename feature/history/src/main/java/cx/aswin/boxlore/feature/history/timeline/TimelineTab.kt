package cx.aswin.boxlore.feature.history.timeline

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.components.BoxloreSearchField
import cx.aswin.boxlore.core.designsystem.theme.ExpressivePressFeedback
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.designsystem.theme.expressiveClickable
import cx.aswin.boxlore.feature.history.R
import cx.aswin.boxlore.feature.history.insights.HeaderBlock
import cx.aswin.boxlore.feature.history.insights.HeaderTitle
import cx.aswin.boxlore.feature.history.insights.HistoryHeader
import cx.aswin.boxlore.feature.history.story.StoryText
import cx.aswin.boxlore.feature.history.story.StoryType
import cx.aswin.boxlore.feature.history.story.headline
import cx.aswin.boxlore.feature.history.story.rememberStoryPalette
import cx.aswin.boxlore.feature.history.story.sized

/** The Timeline tab's callbacks. */
internal data class TimelineTabCallbacks(
    val onQueryChange: (String) -> Unit,
    val onFilterChange: (TimelineFilter) -> Unit,
    val onGroupingChange: (TimelineGrouping) -> Unit,
    val onOpenCalendar: () -> Unit,
    val onShowAllInProgress: () -> Unit,
    val onOpenShow: (podcastId: String) -> Unit,
    val onToggleRun: (key: String) -> Unit,
    val episode: TimelineEpisodeActions,
)

/** The Timeline tab: search, Jump back in, filter chips and each month by day or by show, under the page's [header]. */
@Composable
internal fun TimelineTab(state: TimelineTabState, entries: List<TimelineEntry>, callbacks: TimelineTabCallbacks, listState: LazyListState, header: HistoryHeader, bottomPadding: Dp) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val rail = if (maxWidth < NARROW) RailSize.Narrow else RailSize.Usual
        LazyColumn(state = listState, contentPadding = PaddingValues(top = if (header.immersive) 0.dp else header.barHeight, bottom = bottomPadding), modifier = Modifier.fillMaxSize().testTag(TIMELINE_LIST_TAG)) {
            items(entries, key = { it.key }, contentType = { it::class }) { entry ->
                TimelineEntryContent(entry, state, callbacks, header, rail)
            }
        }
        TimelineFastScroller(
            listState = listState,
            under = if (header.immersive) with(LocalDensity.current) { header.barHeight.roundToPx() } else 0,
            dateAt = { index -> entries.getOrNull(index)?.date },
            modifier = Modifier.align(Alignment.TopEnd).padding(top = header.barHeight, bottom = bottomPadding),
        )
    }
}

/** Narrower than this, the days at the side are smaller, so the episodes keep their room. */
private val NARROW = 384.dp

/** The Timeline list's test tag. */
const val TIMELINE_LIST_TAG = "timeline_list"

@Composable
private fun TimelineEntryContent(entry: TimelineEntry, state: TimelineTabState, callbacks: TimelineTabCallbacks, header: HistoryHeader, rail: RailSize) {
    val side = Modifier.padding(horizontal = 16.dp)
    when (entry) {
        TimelineEntry.Search -> TimelineSearch(state.query, callbacks.onQueryChange, header)
        TimelineEntry.JumpBackIn ->
            AnimatedVisibility(
                visible = timelineShowsJumpBackIn(state),
                enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
                exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(),
            ) {
                Column { JumpBackInSection(state.content, callbacks) }
            }
        TimelineEntry.Chips -> TimelineChipsRow(state.filter, callbacks)
        is TimelineEntry.Month ->
            TimelineMonthHeader(
                title = TimelineTime.monthTitle(entry.month.month, state.today, currentLocale()).replaceFirstChar { it.titlecase(currentLocale()) },
                meta = monthMeta(entry.month, state.grouping),
                grouping = state.grouping.takeIf { entry.isFirst },
                onGroupingChange = callbacks.onGroupingChange,
                modifier = Modifier.padding(start = 20.dp, end = 16.dp, top = 34.dp, bottom = if (state.grouping == TimelineGrouping.SHOWS) 16.dp else 0.dp),
            )
        is TimelineEntry.Day -> Spacer(Modifier.height(20.dp))
        is TimelineEntry.Episode -> DayRow(entry.place, state.today, rail) { shape -> TimelineEpisodeRow(entry.episode, callbacks.episode, shape) }
        is TimelineEntry.Run -> DayRow(entry.place, state.today, rail) { shape -> TimelineRunBlock(entry.run, entry.open, shape) { callbacks.onToggleRun(entry.run.key) } }
        is TimelineEntry.Show ->
            TimelineShowCard(
                show = entry.show,
                listenedText = entry.show.listenedMs.takeIf { it > 0L }?.let { StoryText.roughly(it) },
                onResume = callbacks.episode.onPlay,
                onOpenShow = { callbacks.onOpenShow(it.podcastId) },
                modifier = side.padding(bottom = 12.dp),
            )
        TimelineEntry.NoResults ->
            Text(
                stringResource(R.string.history_no_results),
                style = StoryType.of(16f, 22f),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = side.padding(top = 32.dp),
            )
    }
}

/** "52 hours · 51 episodes", or by show "12 shows · last played first". */
@Composable
private fun monthMeta(month: TimelineMonth, grouping: TimelineGrouping): String = when (grouping) {
    TimelineGrouping.DAYS -> {
        val episodes = pluralStringResource(R.plurals.history_episode_count, month.episodeCount, month.episodeCount)
        if (month.listenedMs > 0L) stringResource(R.string.history_meta_join, StoryText.roughly(month.listenedMs), episodes) else episodes
    }
    TimelineGrouping.SHOWS ->
        stringResource(
            R.string.history_meta_join,
            pluralStringResource(R.plurals.history_show_count, month.shows.size, month.shows.size),
            stringResource(R.string.history_shows_last_played_first),
        )
}

/** The search box, inside the page's header or on its own row under the bar. It is boxlore's shared one, as on every other screen. */
@Composable
private fun TimelineSearch(query: String, onQueryChange: (String) -> Unit, header: HistoryHeader) {
    val colors = MaterialTheme.colorScheme
    val box: @Composable (Modifier) -> Unit = { modifier ->
        BoxloreSearchField(query = query, onQueryChange = onQueryChange, onSearch = {}, placeholder = stringResource(R.string.history_search_hint), modifier = modifier, maxWidth = null)
    }
    if (header.immersive) {
        HeaderBlock(header, colors.primaryContainer) {
            HeaderTitle(colors.onPrimaryContainer)
            box(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp))
        }
    } else {
        box(Modifier.padding(horizontal = 16.dp).padding(top = 8.dp))
    }
}

@Composable
private fun JumpBackInSection(content: TimelineContent, callbacks: TimelineTabCallbacks) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 24.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.history_jump_back_in), style = StoryType.headline().sized(30f), color = colors.onSurface, modifier = Modifier.weight(1f).semantics { heading() })
        Text(
            stringResource(R.string.history_jump_back_in_all, content.inProgressCount),
            style = StoryType.of(15f, 20f, GoogleSansWeight.semiBold),
            color = colors.primary,
            modifier =
            Modifier
                .clip(RoundedCornerShape(14.dp))
                .expressiveClickable(shape = RoundedCornerShape(14.dp), feedback = ExpressivePressFeedback.Control, onClick = callbacks.onShowAllInProgress)
                .semantics { role = Role.Button }
                .padding(horizontal = 8.dp, vertical = 14.dp),
        )
    }
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(content.jumpBackIn, key = { "jbi_${it.item.episodeId}" }) { episode ->
            JumpBackInCard(episode, callbacks.episode)
        }
    }
}

@Composable
private fun TimelineChipsRow(filter: TimelineFilter, callbacks: TimelineTabCallbacks) {
    val calendarLabel = stringResource(R.string.history_jump_title)
    val palette = rememberStoryPalette()
    LazyRow(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 28.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        item(key = "calendar") {
            TimelineChip(
                selected = false,
                onClick = callbacks.onOpenCalendar,
                modifier = Modifier.width(52.dp).semantics {
                    contentDescription = calendarLabel
                    role = Role.Button
                },
                container = palette.onGreen,
            ) {
                Icon(Icons.Rounded.CalendarMonth, contentDescription = null, tint = palette.greenInk, modifier = Modifier.size(22.dp))
            }
        }
        items(TimelineFilter.entries, key = { it.name }) { option ->
            val label = filterLabel(option)
            TimelineChip(
                selected = option == filter,
                onClick = { callbacks.onFilterChange(option) },
                modifier = Modifier.semantics {
                    role = Role.Tab
                    selected = option == filter
                },
            ) {
                Text(label, style = StoryType.of(15f, 20f, GoogleSansWeight.semiBold), modifier = Modifier.padding(horizontal = 18.dp))
            }
        }
    }
}

@Composable
private fun filterLabel(filter: TimelineFilter): String = when (filter) {
    TimelineFilter.ALL -> stringResource(R.string.history_filter_all)
    TimelineFilter.IN_PROGRESS -> stringResource(R.string.history_filter_in_progress)
    TimelineFilter.FINISHED -> stringResource(R.string.history_filter_finished)
    TimelineFilter.LIKED -> stringResource(R.string.history_filter_liked)
}
