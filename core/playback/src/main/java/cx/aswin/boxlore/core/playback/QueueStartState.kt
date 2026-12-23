package cx.aswin.boxlore.core.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.core.model.Podcast

/** What a listener-started queue publishes and signals before the player reports back. */
internal object QueueStartState {
    /**
     * [state] showing [current] as playing at [startPosMs] in [queue], ahead of the MediaController
     * callback. A mixed list started under a placeholder (All Downloads) starts under its first episode's show.
     */
    @Suppress("LongParameterList")
    fun optimistic(
        state: PlayerState,
        current: Episode,
        podcast: Podcast,
        startPosMs: Long,
        queue: List<Episode>,
        isLiked: Boolean,
        controllerSpeed: Float,
    ): PlayerState = PlaybackControlSync.withSyncedPlaybackSpeed(
        state.copy(
            currentEpisode = current,
            currentPodcast = QueueShowPolicy.startShow(current, podcast),
            isPlaying = true,
            position = startPosMs,
            duration = current.duration.toLong() * 1000,
            queue = queue,
            isLiked = isLiked,
        ),
        controllerSpeed = controllerSpeed,
    )

    /**
     * Records the start request, and a pending start from zero. Sets no seek source: the player
     * starts at the position without a seek, so the listener's next seek would take the label.
     */
    fun markStartSignals(startEpisodeId: String?, startPosMs: Long, initialPositionMs: Long?) {
        if (startEpisodeId != null) {
            if (startPosMs <= 0L) PlaybackLifecycleSignals.markPendingZeroStart(startEpisodeId)
            PlaybackActivationRequest.set(
                startEpisodeId,
                startPosMs,
                applyIntroTrim = initialPositionMs == null && startPosMs == 0L,
                // With no position asked for, a start past zero is saved progress (checkSavedProgress).
                resumesSavedProgress = initialPositionMs == null && startPosMs > 0L,
            )
        }
    }

    /**
     * Loads [items] into [player] at [index] and [positionMs], runs [beforeStart], then plays, or
     * leaves them paused when [startPaused]: paused before the new items, so a playing queue doesn't
     * play them on prepare.
     */
    @Suppress("LongParameterList")
    fun load(player: Player, items: List<MediaItem>, index: Int, positionMs: Long, startPaused: Boolean, beforeStart: () -> Unit) {
        if (startPaused) player.pause()
        player.setMediaItems(items, index, positionMs)
        player.prepare()
        beforeStart()
        if (!startPaused) player.play()
    }
}
