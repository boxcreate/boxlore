package cx.aswin.boxlore.feature.home.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DownloadDone
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cx.aswin.boxlore.core.designsystem.components.OptimizedImage
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.designsystem.theme.expressiveClickable
import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.core.model.EpisodeStatus
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.feature.home.R

@Composable
@Suppress("LongParameterList")
internal fun MixtapeEpisodeCard(
    episode: Episode,
    podcast: Podcast,
    onClick: () -> Unit,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = joinedShape(),
    overrideStatus: EpisodeStatus? = null,
    overrideProgress: Float? = null,
    currentPlayingEpisodeId: String? = null,
    isPlaying: Boolean = false,
    isDownloaded: Boolean = false,
) {
    val status = overrideStatus ?: if (podcast.latestEpisode?.id == episode.id) podcast.episodeStatus else EpisodeStatus.UNPLAYED
    val progress = overrideProgress ?: if (podcast.latestEpisode?.id == episode.id) (podcast.resumeProgress ?: 0f) else 0f
    val playing = currentPlayingEpisodeId == episode.id && isPlaying
    val color = if (playing) MaterialTheme.colorScheme.primaryContainer else homeMixRestingCardColor()
    Surface(
        shape = shape,
        color = color,
        modifier = modifier.width(HomeMixLayout.CardWidth).height(homeMixCardHeight())
            .expressiveClickable(shape = shape, onClick = onClick)
            .testTag("home_mix_episode_${episode.id}"),
    ) {
        BoxWithConstraints {
            // Narrow cards and large text need the room for the title more than the cover does.
            val largeText = homeMixTextScale() > 1.15f
            val artworkSize = when {
                maxWidth < 280.dp -> if (largeText) 60.dp else 76.dp
                largeText -> 84.dp
                else -> 100.dp
            }
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HomeMixArtwork(episode, podcast, status, isDownloaded, artworkSize) { modifier -> JoinedPlayDisc(playing, onPlay, modifier, ring = color) }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        episode.title,
                        modifier = Modifier.testTag("home_mix_title_${episode.id}"),
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, lineHeight = 22.sp, letterSpacing = 0.sp, fontWeight = GoogleSansWeight.semiBold),
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        podcast.title,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    HomeMixEpisodeTime(episode, status, progress)
                }
            }
        }
    }
}

/** The cover, its Played or Downloaded badge, and [play] standing on its corner, clear of the art's lettering. */
@Composable
@Suppress("LongParameterList")
internal fun HomeMixArtwork(
    episode: Episode,
    podcast: Podcast,
    status: EpisodeStatus,
    downloaded: Boolean,
    size: Dp,
    play: @Composable (Modifier) -> Unit,
) {
    Box(Modifier.size(size).testTag("home_mix_artwork_${episode.id}")) {
        OptimizedImage(
            url = episode.imageUrl,
            fallbackUrls = listOf(episode.podcastImageUrl, podcast.imageUrl, podcast.fallbackImageUrl),
            proxyWidth = 512,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(topStart = 22.dp, topEnd = 12.dp, bottomEnd = 22.dp, bottomStart = 12.dp)),
        )
        if (status == EpisodeStatus.COMPLETED || downloaded) {
            Box(
                Modifier.align(Alignment.TopEnd).padding(4.dp).size(20.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (status == EpisodeStatus.COMPLETED) Icons.Rounded.Check else Icons.Outlined.DownloadDone,
                    stringResource(if (status == EpisodeStatus.COMPLETED) R.string.home_mix_played else R.string.home_mix_downloaded),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(13.dp),
                )
            }
        }
        play(Modifier.align(Alignment.BottomEnd).offset(x = 11.dp, y = 9.dp).testTag("home_mix_play_${episode.id}"))
    }
}

@Composable
internal fun HomeMixEpisodeTime(episode: Episode, status: EpisodeStatus, progress: Float) {
    val inProgress = status == EpisodeStatus.IN_PROGRESS && progress > 0f
    if (episode.duration <= 0 && !inProgress) return
    val minutes = remainingMixMinutes(episode.duration, if (inProgress) progress else 0f)
    val duration = heroDurationText(minutes)
    val text = if (inProgress) stringResource(R.string.home_hero_remaining, duration) else duration
    val progressLabel = stringResource(R.string.home_hero_listening_progress)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
    val timeWidth = (maxWidth - 36.dp).coerceAtLeast(0.dp)
    Row(
        modifier = Modifier.fillMaxWidth().testTag("home_mix_time_${episode.id}"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (inProgress) {
            LinearProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                modifier = Modifier.weight(1f).height(5.dp)
                    .testTag("home_mix_progress_${episode.id}")
                    .semantics { contentDescription = progressLabel },
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                drawStopIndicator = {},
                gapSize = 2.dp,
            )
        }
        if (episode.duration > 0) {
            Text(
            text,
            modifier = (if (inProgress) Modifier.widthIn(max = timeWidth) else Modifier).testTag("home_mix_time_label_${episode.id}"),
            style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 0.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 12.sp),
        )
        }
    }
}
}
