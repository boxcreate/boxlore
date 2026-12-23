package cx.aswin.boxlore.feature.explore

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ClearAll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cx.aswin.boxlore.core.designsystem.analytics.TrackScreenView
import cx.aswin.boxlore.core.designsystem.components.BoxLoreLoader
import cx.aswin.boxlore.core.designsystem.components.BoxloreAlertDialog
import cx.aswin.boxlore.core.designsystem.components.BoxloreDialogConfirmButton
import cx.aswin.boxlore.core.designsystem.components.BoxloreDialogDismissButton
import cx.aswin.boxlore.core.designsystem.components.BoxloreDialogIcon
import cx.aswin.boxlore.core.designsystem.components.BoxloreDialogIconTone
import cx.aswin.boxlore.core.designsystem.layout.boxloreHorizontalSafeContentPadding
import cx.aswin.boxlore.core.designsystem.layout.boxloreHorizontalSafePadding
import cx.aswin.boxlore.core.designsystem.layout.boxloreReadingColumn
import cx.aswin.boxlore.core.designsystem.text.currentLocale
import cx.aswin.boxlore.core.designsystem.theme.PageNavigationColors
import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.feature.explore.lore.navigationColors
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LearnHistoryScreen(
    viewModel: LearnHistoryViewModel,
    bottomContentPadding: androidx.compose.ui.unit.Dp,
    onBack: () -> Unit,
    onEpisodeClick: (Episode) -> Unit
) {
    TrackScreenView("learn_history")
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var showClearDialog by remember { mutableStateOf(false) }
    // The filter and scroll belong to the screen, so they survive resizing and recreation.
    var filter by rememberSaveable { mutableStateOf(LearnHistoryFilter.All) }
    val listState = rememberLazyListState()
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current

    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_START) {
                viewModel.refresh()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    if (showClearDialog) {
        TrackScreenView("learn_history_clear_confirmation")
        BoxloreAlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text(stringResource(R.string.lore_history_clear_title)) },
            text = { Text(stringResource(R.string.lore_history_clear_body)) },
            icon = { BoxloreDialogIcon(Icons.Rounded.ClearAll, tone = BoxloreDialogIconTone.Destructive) },
            confirmButton = {
                BoxloreDialogConfirmButton(
                    text = stringResource(R.string.lore_history_clear_confirm),
                    destructive = true,
                    onClick = {
                        viewModel.clearAll()
                        showClearDialog = false
                    },
                )
            },
            dismissButton = {
                BoxloreDialogDismissButton(text = stringResource(R.string.lore_history_cancel), onClick = { showClearDialog = false })
            }
        )
    }

    val palette = learnHistoryPalette()
    val appColors = MaterialTheme.colorScheme
    val barColors = remember(palette, appColors) { palette.navigationColors(appColors) }
    PageNavigationColors { barColors }
    val hasEntries = (uiState as? LearnHistoryUiState.Success)?.entries?.isNotEmpty() == true
    Scaffold(
        topBar = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .boxloreHorizontalSafePadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                LoreRoundIconButton(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    label = stringResource(R.string.explore_back),
                    container = palette.soft,
                    ink = palette.ink,
                    onClick = onBack,
                    modifier = Modifier.align(Alignment.CenterStart),
                )
                if (hasEntries) {
                    LoreRoundIconButton(
                        icon = Icons.Rounded.ClearAll,
                        label = stringResource(R.string.lore_history_clear),
                        container = palette.soft,
                        ink = palette.ink,
                        onClick = { showClearDialog = true },
                        modifier = Modifier.align(Alignment.CenterEnd),
                    )
                }
            }
        },
        containerColor = palette.ground,
        contentColor = palette.ink,
    ) { innerPadding ->
        when (val state = uiState) {
            is LearnHistoryUiState.Loading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(bottom = bottomContentPadding),
                    contentAlignment = Alignment.Center
                ) {
                    BoxLoreLoader.Expressive(size = 64.dp)
                }
            }
            is LearnHistoryUiState.Success -> {
                if (state.entries.isEmpty()) {
                    LearnHistoryEmptyState(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .padding(bottom = bottomContentPadding)
                            .boxloreHorizontalSafePadding()
                    )
                } else {
                    LearnHistoryList(
                        entries = state.entries,
                        filter = filter,
                        onFilter = { filter = it },
                        listState = listState,
                        contentPadding = boxloreHorizontalSafeContentPadding(
                            PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = bottomContentPadding + 16.dp),
                        ),
                        onEpisodeClick = { entry -> onEpisodeClick(entry.toLearnCuriosityCard().toEpisode()) },
                        onRestore = { entry -> viewModel.restoreEntry(entry.episodeId) },
                        modifier = Modifier.fillMaxSize().padding(innerPadding),
                    )
                }
            }
        }
    }
}

/** The clock Lore history reads the day from; tests move it past midnight. */
internal val LocalLearnHistoryClock = staticCompositionLocalOf<() -> Long> { System::currentTimeMillis }

/** Today in [zone] by [now], moving on at each midnight while the screen stays open. */
@Composable
internal fun rememberToday(zone: ZoneId, now: () -> Long): LocalDate {
    fun read() = Instant.ofEpochMilli(now()).atZone(zone).toLocalDate()
    var today by remember(zone) { mutableStateOf(read()) }
    LaunchedEffect(zone) {
        while (true) {
            val midnight = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            delay((midnight - now()).coerceIn(MIN_DAY_CHECK_MS, MAX_DAY_CHECK_MS))
            today = read()
        }
    }
    return today
}

private const val MIN_DAY_CHECK_MS = 1_000L
private const val MAX_DAY_CHECK_MS = 60 * 60 * 1_000L

/** The title, the filters and the cards grouped by when they were seen, in one readable column. */
@Composable
@Suppress("LongParameterList") // The list's content, its screen-owned state and its two actions.
private fun LearnHistoryList(
    entries: List<LearnHistoryEntry>,
    filter: LearnHistoryFilter,
    onFilter: (LearnHistoryFilter) -> Unit,
    listState: LazyListState,
    contentPadding: PaddingValues,
    onEpisodeClick: (LearnHistoryEntry) -> Unit,
    onRestore: (LearnHistoryEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    val locale = currentLocale()
    val now = LocalLearnHistoryClock.current
    val zone = ZoneId.systemDefault()
    // Regrouped when the day turns, so a page left open past midnight moves Today's cards to Yesterday.
    val today = rememberToday(zone, now)
    val groups = remember(entries, filter, locale, zone, today) {
        groupLearnHistory(entries.filter(filter::keeps), now(), zone, locale)
    }
    LazyColumn(
        state = listState,
        modifier = modifier,
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "history_title") {
            LearnHistoryTitle(Modifier.boxloreReadingColumn(LearnHistoryMaxWidthDp))
        }
        item(key = "history_filters") {
            LearnHistoryFilterRow(selected = filter, onSelect = onFilter, modifier = Modifier.boxloreReadingColumn(LearnHistoryMaxWidthDp))
        }
        if (groups.isEmpty() && filter != LearnHistoryFilter.All) {
            item(key = "history_filter_empty") {
                LearnHistoryFilterEmpty(filter, onShowAll = { onFilter(LearnHistoryFilter.All) }, modifier = Modifier.boxloreReadingColumn(LearnHistoryMaxWidthDp))
            }
        }
        groups.forEach { group ->
            item(key = "history_group_${group.period.key()}") {
                LearnHistoryGroupHeader(group.period, Modifier.boxloreReadingColumn(LearnHistoryMaxWidthDp))
            }
            items(group.entries, key = { it.episodeId }) { entry ->
                LearnHistoryRow(
                    entry = entry,
                    onClick = { onEpisodeClick(entry) },
                    onRestore = { onRestore(entry) },
                    modifier = Modifier.boxloreReadingColumn(LearnHistoryMaxWidthDp).testTag(LEARN_HISTORY_ROW_TAG),
                )
            }
        }
    }
}

private fun LearnHistoryPeriod.key(): String = when (this) {
    is LearnHistoryPeriod.Month -> "$year-$month"
    else -> toString()
}

/** Lore history's list and title stay this wide at most on every window. */
private const val LearnHistoryMaxWidthDp = 720f

internal const val LEARN_HISTORY_ROW_TAG = "learn_history_row"
