package cx.aswin.boxlore.feature.home.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.model.Podcast

/**
 * Cover tiles are square. Covers sit 10dp apart (gap plus both tiles' padding) and their outer
 * edges line up with the 16dp content inset below.
 */
internal object YourShowsLayout {
    val CoverSize = 60.dp

    /** Room around each cover for the selection outline and its badges. */
    val TilePadding = 4.dp
    val TileWidth = CoverSize + TilePadding * 2
    val TileHeight = TileWidth
    val Padding = 12.dp
    val Gap = 2.dp
}

@Composable
@Suppress("LongParameterList")
internal fun YourShowsSelectors(
    podcasts: List<Podcast>,
    selectedPodcastId: String?,
    lastSeenEpisodes: Map<String, String>,
    pinnedPodcastIds: Set<String>,
    onPodcastSelected: (String?) -> Unit,
    onTogglePin: (String) -> Unit,
    vertical: Boolean = false,
) {
    val tileHeight = YourShowsLayout.TileHeight
    val interleaved = remember(podcasts) {
        if (podcasts.size > 9) podcasts.chunked(2).flatMap { it.reversed() } else podcasts
    }
    BoxWithConstraints(modifier = Modifier.fillMaxWidth().testTag("home_show_selectors")) {
        val tileWidth = ((maxWidth - YourShowsLayout.Padding * 2 - YourShowsLayout.Gap * 4) / 5)
            .coerceAtMost(YourShowsLayout.TileWidth)
        val itemModifier = Modifier.width(tileWidth).height(tileWidth)
        val items: List<Podcast?> = if (podcasts.size > 1) listOf(null) + podcasts else podcasts
        when {
            vertical -> {
                VerticalYourShowsSelectors(items) { podcast ->
                    ShowSelectorItem(podcast, podcasts.size, selectedPodcastId, lastSeenEpisodes, pinnedPodcastIds, onPodcastSelected, onTogglePin, Modifier.size(YourShowsLayout.TileWidth))
                }
            }
            podcasts.size <= 4 -> {
                LazyRow(
                    contentPadding = PaddingValues(YourShowsLayout.Padding),
                    horizontalArrangement = Arrangement.spacedBy(YourShowsLayout.Gap),
                ) {
                    items(items, key = { it?.id ?: "mixtape" }) { podcast ->
                        ShowSelectorItem(
                            podcast,
                            podcasts.size,
                            selectedPodcastId,
                            lastSeenEpisodes,
                            pinnedPodcastIds,
                            onPodcastSelected,
                            onTogglePin,
                            Modifier.width(YourShowsLayout.TileWidth).height(tileHeight)
                                .animateItem(fadeInSpec = null, fadeOutSpec = null),
                        )
                    }
                }
            }
            podcasts.size <= 9 -> {
                Column(
                    modifier = Modifier.padding(YourShowsLayout.Padding),
                    verticalArrangement = Arrangement.spacedBy(YourShowsLayout.Gap),
                ) {
                    items.chunked(5).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(YourShowsLayout.Gap)) {
                            row.forEach { podcast ->
                                ShowSelectorItem(
                                    podcast,
                                    podcasts.size,
                                    selectedPodcastId,
                                    lastSeenEpisodes,
                                    pinnedPodcastIds,
                                    onPodcastSelected,
                                    onTogglePin,
                                    itemModifier,
                                )
                            }
                        }
                    }
                }
            }
            else -> {
                LazyHorizontalGrid(
                    rows = GridCells.Fixed(2),
                    modifier = Modifier.height(tileHeight * 2 + YourShowsLayout.Padding * 2 + YourShowsLayout.Gap),
                    contentPadding = PaddingValues(YourShowsLayout.Padding),
                    horizontalArrangement = Arrangement.spacedBy(YourShowsLayout.Gap),
                    verticalArrangement = Arrangement.spacedBy(YourShowsLayout.Gap),
                ) {
                    item(key = "mixtape") {
                        ShowSelectorItem(
                            null,
                            podcasts.size,
                            selectedPodcastId,
                            lastSeenEpisodes,
                            pinnedPodcastIds,
                            onPodcastSelected,
                            onTogglePin,
                            Modifier.width(YourShowsLayout.TileWidth).height(tileHeight)
                        )
                    }
                    items(interleaved, key = { it.id }) { podcast ->
                        ShowSelectorItem(
                            podcast,
                            podcasts.size,
                            selectedPodcastId,
                            lastSeenEpisodes,
                            pinnedPodcastIds,
                            onPodcastSelected,
                            onTogglePin,
                            Modifier.width(YourShowsLayout.TileWidth).height(tileHeight)
                                .animateItem(fadeInSpec = null, fadeOutSpec = null)
                        )
                    }
                }
            }
        }
    }
}

@Composable
@Suppress("LongParameterList")
private fun ShowSelectorItem(
    podcast: Podcast?,
    count: Int,
    selectedId: String?,
    lastSeen: Map<String, String>,
    pinnedIds: Set<String>,
    onSelected: (String?) -> Unit,
    onTogglePin: (String) -> Unit,
    modifier: Modifier,
) {
    if (podcast == null) {
        MixtapeSelectorCover(
            isSelected = selectedId == null,
            onClick = { onSelected(null) },
            modifier = modifier,
        )
    } else {
        SelectorCover(
            podcast = podcast,
            lastSeenId = lastSeen[podcast.id],
            isSelected = selectedId == podcast.id || count == 1,
            // The only show can't be toggled off; tapping it sends its id again, which checks it for new episodes.
            onClick = { onSelected(if (count > 1 && selectedId == podcast.id) null else podcast.id) },
            modifier = modifier,
            pin = CoverPin(podcast.id in pinnedIds) { onTogglePin(podcast.id) },
        )
    }
}
