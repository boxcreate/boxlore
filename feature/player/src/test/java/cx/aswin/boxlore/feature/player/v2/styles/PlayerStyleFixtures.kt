package cx.aswin.boxlore.feature.player.v2.styles

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.core.playback.PlayerState
import cx.aswin.boxlore.feature.player.v2.FullPlayerDownloadState
import cx.aswin.boxlore.feature.player.v2.PlayerProgressFlows
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

internal val StyleEpisode = Episode("ep", "Freedom from the known", "Notes about the episode.", "https://example.invalid/audio", podcastTitle = "Krishnamurti", podcastId = "show")
internal val StylePodcast = Podcast("show", "Krishnamurti", "", "")

/** A playing-ready model for the styles, their sheets and their pieces. */
@Composable
internal fun styleModel(
    state: PlayerState,
    colors: ColorScheme = MaterialTheme.colorScheme,
    position: Flow<Long> = flowOf(state.position),
): PlayerStyleModel = PlayerStyleModel(
    state = state,
    episode = state.currentEpisode ?: StyleEpisode,
    podcast = state.currentPodcast ?: StylePodcast,
    download = FullPlayerDownloadState(isDownloaded = false, isDownloading = false),
    flows = remember { PlayerProgressFlows(position, flowOf(0L)) },
    colors = colors,
    isDark = false,
    showTotalDuration = remember { mutableStateOf(false) },
)
