package cx.aswin.boxlore.core.playback

import android.util.Log
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import cx.aswin.boxlore.core.model.PlaybackEntryPoint
import java.io.IOException
import kotlinx.coroutines.launch

/** Transport / seek / speed [PlaybackRepository] API. */
fun PlaybackRepository.isTransportReady(): Boolean =
    runCatchingOnMain(defaultValue = false) {
        controller?.isConnected == true
    }

fun PlaybackRepository.resume(entryPointContext: android.os.Bundle? = null) {
    PlaybackUiVisibility.noteScreenPlayRequest()
    runOnMainThread {
        transportHelper.resume(entryPointContext)
    }
}

fun PlaybackRepository.skipToEpisode(
    index: Int,
    entryPoint: PlaybackEntryPoint = PlaybackEntryPoint.GENERIC,
    sourceContext: android.os.Bundle? = null,
    initialPositionMs: Long? = null,
) {
    PlaybackUiVisibility.noteScreenPlayRequest()
    runOnMainThread {
        transportHelper.skipToEpisode(index, entryPoint, sourceContext, initialPositionMs)
    }
}

fun PlaybackRepository.skipToNextEpisode() {
    runOnMainThread {
        transportHelper.skipToNextEpisode()
    }
}

fun PlaybackRepository.skipToPreviousEpisode() {
    runOnMainThread {
        transportHelper.skipToPreviousEpisode()
    }
}

fun PlaybackRepository.isShuffleEnabled(): Boolean =
    runCatchingOnMain(defaultValue = false) {
        controller?.takeIf { it.isConnected }?.shuffleModeEnabled == true
    }

fun PlaybackRepository.currentRepeatMode(): Int =
    runCatchingOnMain(defaultValue = Player.REPEAT_MODE_OFF) {
        controller?.takeIf { it.isConnected }?.repeatMode ?: Player.REPEAT_MODE_OFF
    }

fun PlaybackRepository.toggleShuffle(): Boolean {
    if (!PlaybackThreadPolicy.isMainThread()) {
        Log.w("PlaybackRepo", "toggleShuffle queried/invoked from non-main thread; ignoring")
        return false
    }
    val mediaController = controller?.takeIf { it.isConnected } ?: return false
    val enabled = !mediaController.shuffleModeEnabled
    mediaController.shuffleModeEnabled = enabled
    return enabled
}

fun PlaybackRepository.cycleRepeatMode(): Int {
    if (!PlaybackThreadPolicy.isMainThread()) {
        Log.w("PlaybackRepo", "cycleRepeatMode queried/invoked from non-main thread; ignoring")
        return Player.REPEAT_MODE_OFF
    }
    val mediaController = controller?.takeIf { it.isConnected } ?: return Player.REPEAT_MODE_OFF
    val nextMode = PlaybackRepeatModePolicy.next(mediaController.repeatMode)
    mediaController.repeatMode = nextMode
    return nextMode
}

fun PlaybackRepository.togglePlayPause(entryPointContext: android.os.Bundle? = null) {
    PlaybackUiVisibility.noteScreenPlayRequest()
    runOnMainThread {
        val mediaController = controller?.takeIf { it.isConnected } ?: return@runOnMainThread
        if (mediaController.isPlaying) {
            mediaController.pause()
        } else {
            resume(entryPointContext)
        }
    }
}

internal object PlaybackRepeatModePolicy {
    fun next(mode: Int): Int = when (mode) {
        Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
        Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
        else -> Player.REPEAT_MODE_OFF
    }
}

fun PlaybackRepository.pause() {
    runOnMainThread {
        controller?.takeIf { it.isConnected }?.pause()
    }
}

fun PlaybackRepository.skipForward() {
    runOnMainThread {
        val mediaController = controller?.takeIf { it.isConnected } ?: return@runOnMainThread
        cx.aswin.boxlore.core.analytics.AnalyticsHelper
            .setSeekSource("seek_forward")
        val incrementMs = PlaybackSkipPolicy.sanitizeSeekForward(playerState.value.seekForwardMs)
        val targetMs = mediaController.currentPosition.coerceAtLeast(0L) + incrementMs
        val boundedTargetMs =
            mediaController.duration
                .takeIf { it > 0L }
                ?.let(targetMs::coerceAtMost)
                ?: targetMs
        seekTo(boundedTargetMs)
    }
}

fun PlaybackRepository.skipBackward() {
    runOnMainThread {
        val mediaController = controller?.takeIf { it.isConnected } ?: return@runOnMainThread
        cx.aswin.boxlore.core.analytics.AnalyticsHelper
            .setSeekSource("seek_backward")
        val incrementMs = PlaybackSkipPolicy.sanitizeSeekBackward(playerState.value.seekBackwardMs)
        seekTo((mediaController.currentPosition - incrementMs).coerceAtLeast(0L))
    }
}

/**
 * Sets the speed from the player, a widget or the watch. While the playing show has its own speed
 * the change is saved for that show; otherwise it changes the app speed.
 */
fun PlaybackRepository.setPlaybackSpeed(speed: Float) {
    runOnMainThread {
        val sanitized = PlaybackControlSync.sanitizePlaybackSpeed(speed)
        controller?.takeIf { it.isConnected }?.playbackParameters = PlaybackParameters(sanitized)
        val before = playerStateFlow.value.audio
        val settings = playerAudioSettings()
        playerStateFlow.value = playerStateFlow.value.copy(playbackSpeed = sanitized, audio = settings.audioAfterSpeed(before, sanitized))
        repositoryScope.launch {
            try {
                settings.saveSpeed(before, sanitized)
            } catch (exception: IOException) {
                Log.w("PlaybackRepo", "Unable to persist playback speed", exception)
            }
        }
    }
}
