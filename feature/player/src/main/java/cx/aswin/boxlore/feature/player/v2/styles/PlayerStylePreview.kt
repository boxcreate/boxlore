package cx.aswin.boxlore.feature.player.v2.styles

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.catalog.TranscriptSegment
import cx.aswin.boxlore.core.designsystem.R as DesignR
import cx.aswin.boxlore.core.designsystem.components.LocalWatchPlayOffer
import cx.aswin.boxlore.core.designsystem.layout.BoxloreLayoutBounds
import cx.aswin.boxlore.core.designsystem.layout.BoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxlorePaneBounds
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.theme.LocalEffectiveDarkTheme
import cx.aswin.boxlore.core.model.AutoTranscriptState
import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.core.playback.PlaybackArtworkResolver
import cx.aswin.boxlore.core.playback.PlayerState
import cx.aswin.boxlore.feature.player.R
import cx.aswin.boxlore.feature.player.SeekControlDurations
import cx.aswin.boxlore.feature.player.v2.CastPickerState
import cx.aswin.boxlore.feature.player.v2.FullPlayerActions
import cx.aswin.boxlore.feature.player.v2.FullPlayerDisplay
import cx.aswin.boxlore.feature.player.v2.FullPlayerDownloadState
import cx.aswin.boxlore.feature.player.v2.HeroDimensions
import cx.aswin.boxlore.feature.player.v2.LocalCastPicker
import cx.aswin.boxlore.feature.player.v2.MinimalPlayerActions
import cx.aswin.boxlore.feature.player.v2.MinimalPlayerContent
import cx.aswin.boxlore.feature.player.v2.PlayerHero
import cx.aswin.boxlore.feature.player.v2.PlayerHeroArtwork
import cx.aswin.boxlore.feature.player.v2.PlayerHeroPlayback
import cx.aswin.boxlore.feature.player.v2.PlayerMetadata
import cx.aswin.boxlore.feature.player.v2.PlayerProgressFlows
import cx.aswin.boxlore.feature.player.v2.PlayerSeekbar
import cx.aswin.boxlore.feature.player.v2.PlayerTopBar
import cx.aswin.boxlore.feature.player.v2.PlayerTopBarActions
import cx.aswin.boxlore.feature.player.v2.PrimaryControlActions
import cx.aswin.boxlore.feature.player.v2.PrimaryControls
import cx.aswin.boxlore.feature.player.v2.QuickControlMode
import cx.aswin.boxlore.feature.player.v2.SecondaryAvailabilityState
import cx.aswin.boxlore.feature.player.v2.SecondaryClickActions
import cx.aswin.boxlore.feature.player.v2.SecondaryLibraryState
import cx.aswin.boxlore.feature.player.v2.SecondaryPlaybackState
import cx.aswin.boxlore.feature.player.v2.SecondaryRail
import cx.aswin.boxlore.feature.player.v2.SecondarySelectionActions
import cx.aswin.boxlore.feature.player.v2.UpNextCard
import cx.aswin.boxlore.feature.player.v2.logic.PlayerLook
import cx.aswin.boxlore.feature.player.v2.logic.expressivePlayerLook
import cx.aswin.boxlore.feature.player.v2.logic.useMinimalPlayer
import cx.aswin.boxlore.feature.player.v2.playerCanvas
import cx.aswin.boxlore.feature.player.v2.rememberPlayerColorScheme
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf

/** The phone the previews draw: a common size, at the default text size, so every style shows as designed. */
private const val PREVIEW_WIDTH = 412f
private const val PREVIEW_HEIGHT = 880f
private const val PREVIEW_MARGIN = 100f
private val PreviewWindow = BoxloreWindowLayout(PREVIEW_WIDTH, PREVIEW_HEIGHT + PREVIEW_MARGIN * 2)
private val PreviewPane = BoxloreLayoutBounds(0f, PREVIEW_MARGIN, PREVIEW_WIDTH, PREVIEW_MARGIN + PREVIEW_HEIGHT)

/** Room for a status bar above every previewed player. */
private val STATUS_BAR = 34.dp

/** Width over height, for callers that lay the previews out. */
const val PLAYER_STYLE_PREVIEW_ASPECT = PREVIEW_WIDTH / PREVIEW_HEIGHT

/**
 * The real player in [style], scaled to fit this modifier's bounds as a phone screen. It shows what
 * is [playing] now, or a sample episode, and never plays or opens anything. With [special] it shows
 * what sets the style apart: the open queue, the transcript, a turned wheel, or paused shapes. Only
 * a preview that [moves] waves and turns. The player is a picture: callers block taps.
 */
@Composable
fun PlayerStylePreview(style: String, playing: PlayerState?, special: Boolean, moves: Boolean, modifier: Modifier = Modifier) {
    val packageName = LocalContext.current.packageName
    val shown = remember(playing) { playing?.previewed() }
    val subject = remember(shown, packageName) { previewSubject(shown, packageName) }
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val scale = minOf(maxWidth.value / PREVIEW_WIDTH, maxHeight.value / PREVIEW_HEIGHT)
        // Laid out at the phone's own size in smaller dp, so text and shapes stay sharp.
        val density = Density(LocalDensity.current.density * scale, fontScale = 1f)
        CompositionLocalProvider(
            LocalDensity provides density,
            LocalPlayerStyleMotion provides moves,
            LocalWatchPlayOffer provides null,
            LocalCastPicker provides remember { CastPickerState(mutableStateOf(false)) {} },
            // A phone inside a taller one: the player lays out for a phone and leaves the real screen's bars out.
            LocalBoxloreWindowLayout provides PreviewWindow,
            LocalBoxlorePaneBounds provides PreviewPane,
        ) {
            Box(Modifier.requiredSize(PREVIEW_WIDTH.dp, PREVIEW_HEIGHT.dp).clip(RoundedCornerShape(44.dp)).consumeWindowInsets(WindowInsets.safeDrawing)) {
                val base = rememberPlayerColorScheme(PlaybackArtworkResolver.resolveEpisodeImageUrl(subject.episode, subject.podcast))
                val look = expressivePlayerLook(style, isVideo = false)
                when {
                    look != null -> ExpressivePreview(look, subject, base, special, moves)
                    useMinimalPlayer(style, isVideo = false) -> BunpodPreview(subject, base, special, moves)
                    else -> StandardPreview(subject, base, special, moves)
                }
            }
        }
    }
}

/** Only what a preview shows, so nothing else that changes while playing redraws it. */
private fun PlayerState.previewed() = PlayerState(
    currentEpisode = currentEpisode,
    currentPodcast = currentPodcast,
    queue = queue,
    currentChapters = currentChapters,
    seekBackwardMs = seekBackwardMs,
    seekForwardMs = seekForwardMs,
)

/** The episode a preview shows. */
internal data class PreviewSubject(val state: PlayerState, val episode: Episode, val podcast: Podcast) {
    val durationMs: Long = state.duration
    val positionMs: Long = (durationMs * PREVIEW_PROGRESS).toLong()
}

private const val PREVIEW_PROGRESS = 0.38f

/** What is playing now, or samples; samples also fill a short queue, so Up next never looks empty. Video uses samples: it only plays in Standard. */
internal fun previewSubject(playing: PlayerState?, packageName: String): PreviewSubject {
    val samples = previewSamples(packageName)
    val episode = playing?.currentEpisode?.takeIf { it.enclosureType?.startsWith("video/") != true && it.duration > 0 }
    val podcast = playing?.currentPodcast
    val real = if (episode != null && podcast != null) (listOf(episode) + playing.queue.drop(1)).distinctBy { it.id } else emptyList()
    val queue = (real + samples).take(PREVIEW_QUEUE)
    val shown = queue.first()
    val state = PlayerState(
        currentEpisode = shown,
        currentPodcast = podcast,
        isPlaying = true,
        duration = shown.duration * 1_000L,
        queue = queue,
        currentChapters = if (real.isEmpty()) emptyList() else playing?.currentChapters.orEmpty(),
        seekBackwardMs = playing?.seekBackwardMs ?: PlayerState().seekBackwardMs,
        seekForwardMs = playing?.seekForwardMs ?: PlayerState().seekForwardMs,
    )
    val show = podcast.takeIf { real.isNotEmpty() } ?: Podcast(shown.podcastId.orEmpty(), shown.podcastTitle.orEmpty(), shown.podcastTitle.orEmpty(), shown.podcastImageUrl.orEmpty())
    return PreviewSubject(state.copy(currentPodcast = show), shown, show)
}

private const val PREVIEW_QUEUE = 6

private data class PreviewSample(val cover: Int, val show: String, val episode: String, val minutes: Int)

// Covers bundled in the design system; the episode names are samples.
private val PreviewSamples = listOf(
    PreviewSample(DesignR.drawable.pod_cover_77, "Hidden Brain", "Why we remember the strangest things", 48),
    PreviewSample(DesignR.drawable.pod_cover_13, "Radiolab", "The sound of an empty room", 52),
    PreviewSample(DesignR.drawable.pod_cover_92, "Ologies", "A whole hour about owls", 70),
    PreviewSample(DesignR.drawable.pod_cover_81, "Short Wave", "What clouds are made of", 14),
    PreviewSample(DesignR.drawable.pod_cover_30, "StarTalk Radio", "Questions about the Moon", 49),
    PreviewSample(DesignR.drawable.pod_cover_21, "Stanford Psychology Podcast", "How habits begin", 38),
)

private fun previewSamples(packageName: String): List<Episode> = PreviewSamples.mapIndexed { index, sample ->
    val art = "android.resource://$packageName/${sample.cover}"
    Episode(
        id = "preview-player-$index",
        title = sample.episode,
        description = "",
        audioUrl = "",
        imageUrl = art,
        podcastImageUrl = art,
        podcastTitle = sample.show,
        podcastId = "preview-player-show-$index",
        duration = sample.minutes * 60,
    )
}

@Composable
private fun ExpressivePreview(look: PlayerLook, subject: PreviewSubject, base: ColorScheme, special: Boolean, moves: Boolean) {
    val dark = LocalEffectiveDarkTheme.current
    val paused = special && (look == PlayerLook.SHAPES || look == PlayerLook.STAGE)
    val lines = previewTranscript(subject.positionMs)
    val state = subject.state.copy(isPlaying = !paused, position = subject.positionMs, currentTranscript = if (look == PlayerLook.HEADLINE) lines else emptyList())
    val model = PlayerStyleModel(
        state = state,
        episode = subject.episode,
        podcast = subject.podcast,
        download = FullPlayerDownloadState(isDownloaded = false, isDownloading = false),
        flows = rememberPreviewFlows(subject),
        colors = rememberExpressivePlayerColors(base, subject.episode, subject.podcast, dark),
        isDark = dark,
        showTotalDuration = remember { mutableStateOf(false) },
        isExpanded = moves,
        showsTranscript = special && look == PlayerLook.HEADLINE,
    )
    val held = if (special && look == PlayerLook.WHEEL) subject.positionMs + (subject.durationMs * WHEEL_PREVIEW_SHARE).toLong() else null
    val style = PlayerStyleBindings(look, model, PlayerStyleActions(), PlayerStyleTop(), StackQueueModel(open = special && look == PlayerLook.STACK), held)
    PlayerStyleFrame(style, PlayerStyleInsets(STATUS_BAR, 20.dp))
}

private const val WHEEL_PREVIEW_SHARE = 0.22f

@Composable
private fun rememberPreviewFlows(subject: PreviewSubject) = remember(subject.positionMs) { PlayerProgressFlows(flowOf(subject.positionMs), flowOf(subject.positionMs)) }

/** A few sample lines, with the second one being spoken. */
@Composable
private fun previewTranscript(positionMs: Long): List<TranscriptSegment> {
    val lines = listOf(R.string.player_preview_line_1, R.string.player_preview_line_2, R.string.player_preview_line_3, R.string.player_preview_line_4).map { stringResource(it) }
    return remember(lines, positionMs) {
        lines.mapIndexed { index, line ->
            val start = positionMs + (index - 1) * PREVIEW_LINE_MS - PREVIEW_LINE_MS / 2
            TranscriptSegment(startMs = start, endMs = start + PREVIEW_LINE_MS - 1, text = line)
        }
    }
}

private const val PREVIEW_LINE_MS = 6_000L

@Composable
private fun BunpodPreview(subject: PreviewSubject, colors: ColorScheme, special: Boolean, moves: Boolean) {
    MinimalPlayerContent(
        state = subject.state.copy(isPlaying = !special),
        display = FullPlayerDisplay(colors, isFullscreenVideo = false, sheetNestedScrollConnection = remember { object : NestedScrollConnection {} }, isExpanded = moves),
        flows = rememberPreviewFlows(subject),
        actions = MinimalPlayerActions({}, {}, {}, {}, {}, {}, {}, {}, {}),
        modifier = Modifier.background(colors.surface).padding(top = STATUS_BAR),
    )
}

/** Standard drawn from its own parts, in the order the full player lays them out. */
@Composable
private fun StandardPreview(subject: PreviewSubject, colors: ColorScheme, special: Boolean, moves: Boolean) {
    val next = subject.state.queue.getOrNull(1)
    MaterialTheme(colorScheme = colors) {
        Column(Modifier.fillMaxSize().playerCanvas(colors).padding(top = STATUS_BAR)) {
            PlayerTopBar(colors, showSwipeMinimizeTip = false, isExpanded = false, isCasting = false, canCast = true, actions = PlayerTopBarActions({}, {}, {}))
            Column(Modifier.padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.height(16.dp))
                PlayerHero(
                    PlayerHeroArtwork(
                        episodeId = subject.episode.id,
                        artworkUrl = subject.episode.imageUrl?.takeIf { it.isNotBlank() } ?: subject.podcast.imageUrl,
                        nextArtworkUrl = next?.imageUrl,
                        nextEpisodeTitle = next?.title,
                        chapterArtFlow = remember { emptyFlow() },
                        fallbackArtworkUrls = listOf(subject.episode.podcastImageUrl, subject.podcast.imageUrl),
                    ),
                    PlayerHeroPlayback(isPlaying = true, isVideo = false, isFullscreenVideo = false, controller = null, isExpanded = moves),
                    HeroDimensions(248.dp, 248.dp),
                    colors,
                    onSkipNextEpisode = {},
                )
                Spacer(Modifier.height(18.dp))
                PlayerMetadata(subject.episode, subject.podcast, colors, FullPlayerActions({}, {}, {}, {}))
                Spacer(Modifier.height(16.dp))
                PlayerSeekbar(rememberPreviewFlows(subject), subject.durationMs, isPlaying = moves, colors, onSeek = {}, chapters = subject.state.currentChapters)
                Spacer(Modifier.height(18.dp))
                PrimaryControls(
                    isPlaying = true,
                    isLoading = false,
                    colorScheme = colors,
                    actions = PrimaryControlActions({}, {}, {}),
                    seekDurations = SeekControlDurations((subject.state.seekBackwardMs / 1_000L).toInt(), (subject.state.seekForwardMs / 1_000L).toInt()),
                )
                Spacer(Modifier.height(18.dp))
                StandardPreviewRail(colors, special)
                Spacer(Modifier.height(20.dp))
                UpNextCard(subject.state.queue.drop(1), colors, onOpenQueue = {}, onPlayNext = {})
            }
        }
    }
}

@Composable
private fun StandardPreviewRail(colors: ColorScheme, special: Boolean) {
    SecondaryRail(
        playback = SecondaryPlaybackState(playbackSpeed = 1f, sleepTimerEnd = null, sleepAtEndOfEpisode = false),
        availability = SecondaryAvailabilityState(hasChapters = true, hasTranscript = true, isTranscriptVisible = false, isChaptersLoading = false, AutoTranscriptState.NONE, AutoTranscriptState.NONE),
        library = SecondaryLibraryState(isLiked = false, isDownloaded = false, isDownloading = false, isPlayed = false),
        colorScheme = colors,
        selectionActions = SecondarySelectionActions({}, {}),
        clickActions = SecondaryClickActions({}, {}, {}, {}, {}, {}),
        controlModeState = remember(special) { mutableStateOf(if (special) QuickControlMode.SPEED else QuickControlMode.ACTIONS) },
    )
}
