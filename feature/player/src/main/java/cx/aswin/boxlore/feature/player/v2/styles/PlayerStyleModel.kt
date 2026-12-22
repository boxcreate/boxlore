package cx.aswin.boxlore.feature.player.v2.styles

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.MutableState
import cx.aswin.boxlore.core.catalog.ChapterRepository
import cx.aswin.boxlore.core.model.AutoTranscriptState
import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.core.playback.PlayerState
import cx.aswin.boxlore.feature.player.v2.FullPlayerDownloadState
import cx.aswin.boxlore.feature.player.v2.PlayerProgressFlows
import cx.aswin.boxlore.feature.player.v2.logic.keepDashesWithWords

/** Everything an expressive player draws. It holds no repository, so Settings can preview the real players. */
internal data class PlayerStyleModel(
    val state: PlayerState,
    val episode: Episode,
    val podcast: Podcast,
    val download: FullPlayerDownloadState,
    val flows: PlayerProgressFlows,
    /** The look's colours: the page, cards, buttons and accents. */
    val colors: ColorScheme,
    val isDark: Boolean,
    /** Shows the total length instead of the time left; the same choice as Standard's. */
    val showTotalDuration: MutableState<Boolean>,
    /** The player is open and in view, so it may move. */
    val isExpanded: Boolean = true,
    /** Up next, chapters and the transcript have their own panel beside the player (tablets). */
    val hasSupportPanel: Boolean = false,
    /** Headline shows the words being spoken in place of the title. */
    val showsTranscript: Boolean = false,
    /** The transcript follows the audio until the listener scrolls it. */
    val followsTranscript: Boolean = true,
) {
    /** The queue after the playing episode. */
    val upNext: List<Episode> = state.queue.drop(1)
    val hasChapters: Boolean = !episode.chaptersUrl.isNullOrEmpty() || state.currentChapters.isNotEmpty() || ChapterRepository.hasChaptersInDescription(episode.description)
    val chaptersLoading: Boolean = state.isChaptersLoading || state.autoChaptersState == AutoTranscriptState.GENERATING
    val hasTranscript: Boolean = state.currentTranscript.isNotEmpty() || !episode.transcriptUrl.isNullOrEmpty()
    val transcriptLoading: Boolean = state.autoTranscriptState == AutoTranscriptState.GENERATING
    val isMoving: Boolean = state.isPlaying && !state.isLoading && isExpanded
    val title: String = keepDashesWithWords(episode.title.replace("+", " "))
    val show: String = podcast.title.replace("+", " ")

    /** The episode's cover first, then the show's. */
    val artwork: String? = episode.imageUrl?.takeIf { it.isNotBlank() } ?: podcast.imageUrl
    val artworkFallbacks: List<String?> = listOf(episode.podcastImageUrl, podcast.imageUrl, podcast.fallbackImageUrl)
}

/** Every tap an expressive player can make. */
internal data class PlayerStyleActions(
    val onPlayPause: () -> Unit = {},
    val onBack: () -> Unit = {},
    val onForward: () -> Unit = {},
    val onSeek: (Long) -> Unit = {},
    val onNext: () -> Unit = {},
    val onQueue: () -> Unit = {},
    val onChapters: () -> Unit = {},
    val onTranscript: () -> Unit = {},
    val onFullscreenTranscript: () -> Unit = {},
    val onTranscriptSeek: (Long) -> Unit = {},
    val onFollowTranscript: (Boolean) -> Unit = {},
    val onSpeed: () -> Unit = {},
    val onSleep: () -> Unit = {},
    val onMore: () -> Unit = {},
    val onLike: () -> Unit = {},
    val onDownload: () -> Unit = {},
    val onEpisode: () -> Unit = {},
    val onShow: () -> Unit = {},
)
