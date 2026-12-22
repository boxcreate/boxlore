package cx.aswin.boxlore.feature.briefing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cx.aswin.boxlore.core.designsystem.components.OptimizedImage
import cx.aswin.boxlore.core.designsystem.text.currentLocale
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.designsystem.theme.expressiveClickable
import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.core.model.text.LocaleFormats

/** The episodes worth hearing after a story, in a row that runs to the story's edge. Nothing when there are none. */
@Composable
internal fun RelatedEpisodes(episodes: List<Episode>, contentPadding: PaddingValues, modifier: Modifier = Modifier, onEpisodeClick: (Episode) -> Unit) {
    if (episodes.isEmpty()) return
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        RelatedEpisodesHeader()
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = contentPadding, modifier = Modifier.fillMaxWidth()) {
            items(episodes, key = ::relatedEpisodeKey) { episode -> CompactEpisodeChip(episode, onClick = { onEpisodeClick(episode) }) }
        }
    }
}

private fun relatedEpisodeKey(episode: Episode): String = "${episode.podcastId.orEmpty()}:${episode.id}:${episode.audioUrl}:${episode.title}"

@Composable
private fun RelatedEpisodesHeader() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.Podcasts,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = stringResource(R.string.briefing_screen_listen_further),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = GoogleSansWeight.bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** A related episode tile's test tag. */
internal const val RELATED_EPISODE_TILE_TAG = "briefing_related_episode"

@Composable
private fun CompactEpisodeChip(
    episode: Episode,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    // The page's own colour, so the tile has an edge against its open story.
    Surface(
        shape = TileShape,
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier
            .width(236.dp)
            .testTag(RELATED_EPISODE_TILE_TAG)
            .expressiveClickable(
                shape = TileShape,
                onClick = onClick
            )
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            CompactEpisodeImage(episode)
            CompactEpisodeDetails(
                episode = episode,
            )
        }
    }
}

private val TileShape = RoundedCornerShape(18.dp)

@Composable
private fun CompactEpisodeImage(episode: Episode) {
    OptimizedImage(
        url = compactEpisodeImageUrl(episode),
        fallbackUrls = listOf(episode.podcastImageUrl),
        proxyWidth = 120,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .size(48.dp)
            .clip(MaterialTheme.shapes.small)
    )
}

private fun compactEpisodeImageUrl(episode: Episode): String? = episode.imageUrl?.takeIf { it.isNotEmpty() }
    ?: episode.podcastImageUrl?.takeIf { it.isNotEmpty() }

@Composable
private fun androidx.compose.foundation.layout.RowScope.CompactEpisodeDetails(
    episode: Episode,
) {
    Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        CompactEpisodeTitle(episode.title)
        CompactEpisodePodcastTitle(
            podcastTitle = episode.podcastTitle,
        )
        CompactEpisodeInfo(
            infoText = compactEpisodeInfoText(episode),
        )
    }
}

@Composable
private fun CompactEpisodeTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelMedium.copy(
            fontWeight = GoogleSansWeight.bold,
            fontSize = 13.sp,
            lineHeight = 16.sp
        ),
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun CompactEpisodePodcastTitle(
    podcastTitle: String?,
) {
    if (podcastTitle.isNullOrEmpty()) return
    Text(
        text = podcastTitle,
        style = MaterialTheme.typography.labelSmall.copy(
            fontSize = 12.sp,
            fontWeight = GoogleSansWeight.medium
        ),
        color = MaterialTheme.colorScheme.primary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun CompactEpisodeInfo(
    infoText: String,
) {
    if (infoText.isEmpty()) return
    Text(
        text = infoText,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1
    )
}

@Composable
private fun compactEpisodeInfoText(episode: Episode): String {
    val locale = currentLocale()
    return listOfNotNull(
        episode.duration.takeIf { it > 0 }?.let { LocaleFormats.duration(it / 60 * 60L, locale) },
        episode.publishedDate.takeIf { it > 0 }?.let { LocaleFormats.date(it * 1000L, LocaleFormats.DateStyle.DAY_MONTH, locale) },
    ).joinToString(" • ")
}
