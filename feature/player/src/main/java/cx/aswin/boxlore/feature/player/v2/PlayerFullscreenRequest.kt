package cx.aswin.boxlore.feature.player.v2

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf

/** The tablet shell owns full-window overlays even when playback starts in a narrow pane. */
enum class PlayerFullscreenOverlay { Video, Transcript }

val LocalPlayerFullscreenRequest = staticCompositionLocalOf<((PlayerFullscreenOverlay, Boolean) -> Unit)?> { null }

/** The tablet shell shows full-screen video over the whole window when it takes [request]s. */
internal fun FullPlayerActions.withFullscreen(request: ((PlayerFullscreenOverlay, Boolean) -> Unit)?): FullPlayerActions =
    if (request == null) this else copy(onFullscreenVideoChange = { request(PlayerFullscreenOverlay.Video, it) })

/** Back closes the transcript first, full screen before inline; an episode without one closes it too. */
@Composable
internal fun TranscriptBackEffects(ui: FullPlayerUiState, transcriptEmpty: Boolean, request: ((PlayerFullscreenOverlay, Boolean) -> Unit)?) {
    BackHandler(enabled = ui.showFullscreenTranscript) {
        ui.showFullscreenTranscript = false
        request?.invoke(PlayerFullscreenOverlay.Transcript, false)
    }
    BackHandler(enabled = ui.showInlineTranscript && !ui.showFullscreenTranscript) {
        ui.showInlineTranscript = false
    }
    LaunchedEffect(transcriptEmpty) {
        if (transcriptEmpty) ui.showInlineTranscript = false
    }
}
