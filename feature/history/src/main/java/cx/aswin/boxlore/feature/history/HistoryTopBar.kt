package cx.aswin.boxlore.feature.history

import android.app.Activity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ClearAll
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import cx.aswin.boxlore.core.designsystem.components.BoxloreDropdownMenu
import cx.aswin.boxlore.core.designsystem.components.rememberBoxloreMenuState
import cx.aswin.boxlore.core.designsystem.layout.boxloreHorizontalSafePadding
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.designsystem.theme.LocalEffectiveDarkTheme
import cx.aswin.boxlore.core.model.ListeningPeriod
import cx.aswin.boxlore.feature.history.insights.HistoryHeader
import cx.aswin.boxlore.feature.history.insights.PeriodSelector
import cx.aswin.boxlore.feature.history.insights.selectorColors
import cx.aswin.boxlore.feature.history.story.StoryType
import cx.aswin.boxlore.feature.history.story.rememberStoryPalette

/** The bar's height below the status bar. */
internal val HISTORY_BAR_HEIGHT = 64.dp

/** How far the list has to move before the title in its header is under the bar. */
private val TITLE_GONE = 40.dp

/** Where the bar stands over the open tab's list. */
internal enum class BarPlace {
    /** Over the header, whose own title shows. */
    HEADER,

    /** Still over the header, whose title has gone under the bar. */
    HEADER_SCROLLED,

    /** Past the header, or on a page without one behind it. */
    PAGE,
    ;

    companion object {
        /** [offset] and [size] are the first item's while it is on screen, [scrolled] whether the list has passed it. */
        fun of(scrolled: Boolean, offset: Int?, size: Int, barPx: Int, titlePx: Int): BarPlace = when {
            scrolled -> PAGE
            offset == null -> HEADER
            offset + size <= barPx -> PAGE
            -offset >= titlePx -> HEADER_SCROLLED
            else -> HEADER
        }
    }
}

internal fun LazyListState.barPlace(barPx: Int, titlePx: Int): BarPlace {
    val first = layoutInfo.visibleItemsInfo.firstOrNull { it.index == 0 }
    return BarPlace.of(firstVisibleItemIndex > 0, first?.offset, first?.size ?: 0, barPx, titlePx)
}

internal fun LazyStaggeredGridState.barPlace(barPx: Int, titlePx: Int): BarPlace {
    val first = layoutInfo.visibleItemsInfo.firstOrNull { it.index == 0 }
    return BarPlace.of(firstVisibleItemIndex > 0, first?.offset?.y, first?.size?.height ?: 0, barPx, titlePx)
}

internal val titleGone get() = TITLE_GONE

/** What the bar offers: back, and what the open tab adds. */
internal class HistoryBarActions(
    val onBack: () -> Unit,
    /** Opens the latest story at its share card; null when there is none to share. */
    val onShare: (() -> Unit)?,
    /** Clear all; null when there is nothing to clear. */
    val onClearAll: (() -> Unit)?,
    /** The period and how to change it, on bars with room for it. */
    val period: Pair<ListeningPeriod, (ListeningPeriod) -> Unit>?,
)

/**
 * Back, the title and the tab's actions. Over an immersive header it takes the header's colour, so the
 * header's title slides under it unseen; past the header it stands on the page's own surface.
 */
@Composable
internal fun HistoryTopBar(header: HistoryHeader, place: BarPlace, headerColors: Pair<Color, Color>, actions: HistoryBarActions, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val overHeader = header.immersive && place != BarPlace.PAGE
    val background by animateColorAsState(if (overHeader) headerColors.first else colors.surface, label = "bar")
    val content by animateColorAsState(if (overHeader) headerColors.second else colors.onSurface, label = "barContent")
    val title by animateFloatAsState(if (header.immersive && place == BarPlace.HEADER) 0f else 1f, label = "barTitle")
    // Read before the list it lies over.
    val first = Modifier.semantics {
        isTraversalGroup = true
        traversalIndex = -1f
    }
    Box(modifier.fillMaxWidth().height(header.barHeight).background(background).then(first).testTag(HISTORY_TOP_BAR_TAG)) {
        CompositionLocalProvider(LocalContentColor provides content) {
            Row(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(HISTORY_BAR_HEIGHT).boxloreHorizontalSafePadding().padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = actions.onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.history_back)) }
                Text(
                    stringResource(R.string.history_title),
                    style = StoryType.of(if (header.immersive) 20f else 24f, 28f, GoogleSansWeight.semiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    // The header says the title until it is gone.
                    modifier = Modifier.weight(1f).padding(horizontal = 4.dp).alpha(title).then(if (title > 0f) Modifier.semantics { heading() } else Modifier.clearAndSetSemantics { }),
                )
                actions.period?.let { (period, onChange) -> PeriodSelector(period, onChange, rememberStoryPalette().selectorColors(), Modifier.widthIn(max = 440.dp).padding(end = 8.dp)) }
                actions.onShare?.let { IconButton(onClick = it) { Icon(Icons.Rounded.Share, contentDescription = stringResource(R.string.history_share_listening)) } }
                actions.onClearAll?.let { HistoryMenu(it) }
            }
        }
    }
}

/** The top bar's test tag. */
const val HISTORY_TOP_BAR_TAG = "history_top_bar"

@Composable
private fun HistoryMenu(onClearAll: () -> Unit) {
    val menu = rememberBoxloreMenuState("history_more")
    val clearAll = stringResource(R.string.history_clear_all)
    Box {
        IconButton(onClick = menu::open) { Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.history_more_options)) }
        BoxloreDropdownMenu(menu) {
            group { item(clearAll, onClick = onClearAll, leadingIcon = Icons.Rounded.ClearAll, destructive = true) }
        }
    }
}

/** White status bar icons while the bar is [dark] in a light theme. */
@Composable
internal fun HistoryStatusBar(dark: Boolean) {
    val view = LocalView.current
    val window = (view.context as? Activity)?.window ?: return
    val controller = WindowCompat.getInsetsController(window, view)
    val lightTheme by rememberUpdatedState(!LocalEffectiveDarkTheme.current)
    DisposableEffect(view) {
        onDispose { controller.isAppearanceLightStatusBars = lightTheme }
    }
    SideEffect { controller.isAppearanceLightStatusBars = lightTheme && !dark }
}
