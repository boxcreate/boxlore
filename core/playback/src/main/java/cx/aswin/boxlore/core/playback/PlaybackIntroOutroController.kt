package cx.aswin.boxlore.core.playback

import androidx.media3.common.C
import androidx.media3.common.DeviceInfo
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import cx.aswin.boxlore.core.analytics.AnalyticsHelper
import cx.aswin.boxlore.core.database.BoxLoreDatabase
import cx.aswin.boxlore.core.database.ListeningHistoryEntity
import cx.aswin.boxlore.core.database.episodeListenerStore
import cx.aswin.boxlore.core.playback.PlaybackLifecycleSignals
import cx.aswin.boxlore.core.playback.SleepTimerHolder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val OUTRO_REARM_HYSTERESIS_MS = 1_000L
private const val EFFECTIVE_END_WATCHDOG_MS = 1_250L
private const val TRUE_END_SEEK_MARGIN_MS = 250L

/** Seek source of a rewind on resume ([ResumeRewindPolicy]): a lifecycle seek, never the listener's own. */
internal const val RESUME_REWIND_SEEK_SOURCE = "resume_rewind"

@Suppress("LongParameterList")
internal class PlaybackIntroOutroController(
    private val scope: CoroutineScope,
    private val database: BoxLoreDatabase,
    private val globalSkipBeginningMs: () -> Long,
    private val globalSkipEndingMs: () -> Long,
    private val staleRestartEnabled: () -> Boolean,
    private val lifecycleEpisodeId: (MediaItem?) -> String?,
    private val findPodcastIdForEpisode: suspend (String) -> String?,
    private val onActiveDurationResolved: (episodeId: String, durationMs: Long) -> Unit,
    private val onNaturalCompletion: (episodeId: String, durationMs: Long) -> Job?,
    private val onClearEndOfEpisodeSleep: () -> Unit,
    private val onContextQueueExhausted: (Player) -> Boolean = { false },
    /** An episode ended naturally with nothing after it, so playback stopped: the queue ran out. */
    private val onQueueRanOut: (episodeId: String) -> Unit = {},
    /**
     * The playing show's own settings, resolved with its trim for the current activation only (a
     * stale result never arrives); null for a briefing or an episode whose show isn't known.
     */
    private val onShowPlaybackResolved: (ShowPlaybackOverrides?) -> Unit = {},
    /** Rewind on resume's longest step back (0 is off), applied when an episode resumes its saved progress. */
    private val maxRewindOnResumeMs: () -> Long = { 0L },
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    data class SeekDiscontinuityResult(val isLifecycleSeek: Boolean,)

    private var playbackActivationGeneration = 0L
    private var activeLifecycleEpisodeId: String? = null
    private var activeLifecycleMediaItem: MediaItem? = null
    private var activeLifecycleDurationMs = 0L
    private var activationExplicitPositionMs: Long? = null
    private var activationRestartWithIntroTrim = false
    private var activationResumesSavedProgress = false
    private var effectiveSkipBeginningMs = 0L
    private var effectiveSkipEndingMs = 0L
    private var introTargetResolved = false
    private var pendingIntroTargetMs: Long? = null
    private var pendingIntroSeekSource: String? = null
    private var introApplied = false
    private var introCancelledByUser = false
    private var automaticSeekSource: String? = null
    private var outroArmed = false
    private var lastOutroPositionMs = 0L
    private var lastOutroBoundaryMs: Long? = null
    private var effectiveEndLatch = false
    private var claimedCompletionGeneration = -1L
    private var completionTelemetryGeneration = -1L
    private var outroMonitorJob: Job? = null
    private var effectiveEndWatchdogJob: Job? = null
    private var completionPersistenceJob: Job? = null
    private var activationConfigurationJob: Job? = null

    val activeEpisodeId: String?
        get() = activeLifecycleEpisodeId

    val activeDurationMs: Long
        get() = activeLifecycleDurationMs

    val isEffectiveEndLatched: Boolean
        get() = effectiveEndLatch

    /** The playing episode's Skip beginning point, once its show's trim is resolved. */
    val activeSkipBeginningMs: Long
        get() = effectiveSkipBeginningMs

    fun isActiveMediaItem(mediaItem: MediaItem): Boolean = lifecycleEpisodeId(mediaItem) == activeLifecycleEpisodeId &&
        mediaItem === activeLifecycleMediaItem

    fun reset(mediaItem: MediaItem?, initialPositionMs: Long, explicitPositionMs: Long? = null,) {
        activationConfigurationJob?.cancel()
        activationConfigurationJob = null
        playbackActivationGeneration++
        activeLifecycleEpisodeId = lifecycleEpisodeId(mediaItem)
        activeLifecycleMediaItem = mediaItem
        activeLifecycleDurationMs = 0L
        activationExplicitPositionMs = explicitPositionMs
        activationRestartWithIntroTrim = false
        activationResumesSavedProgress = false
        effectiveSkipBeginningMs = 0L
        effectiveSkipEndingMs = 0L
        introTargetResolved = false
        pendingIntroTargetMs = null
        pendingIntroSeekSource = null
        introApplied = false
        introCancelledByUser = false
        automaticSeekSource = null
        outroArmed = false
        lastOutroPositionMs = initialPositionMs.coerceAtLeast(0L)
        lastOutroBoundaryMs = null
        effectiveEndLatch = false
        stopOutroMonitor()
        effectiveEndWatchdogJob?.cancel()
        effectiveEndWatchdogJob = null
    }

    fun onMediaActivated(player: Player, mediaItem: MediaItem?, preservePosition: Boolean = false,) {
        val requestedPosition = PlaybackActivationRequest.consume(lifecycleEpisodeId(mediaItem))
        if (isActiveMediaItemOrNull(mediaItem) && requestedPosition == null) return
        val keepPosition = preservePosition || joinsCastPlayback(player)
        val explicitPosition = requestedPosition?.positionMs ?: player.currentPosition.takeIf { keepPosition }
        reset(mediaItem, player.currentPosition, explicitPosition)
        activationRestartWithIntroTrim = requestedPosition?.let { it.positionMs == 0L && it.applyIntroTrim } == true
        activationResumesSavedProgress = requestedPosition?.resumesSavedProgress == true
        refreshActiveSkipConfiguration(player, preferenceChanged = false)
    }

    /**
     * The first episode this service sees is one a Cast receiver is already part way through, as
     * when boxlore reopens while casting: the receiver's position is the listener's, so it is kept
     * instead of resuming saved progress, which lags it.
     */
    private fun joinsCastPlayback(player: Player): Boolean = activeLifecycleEpisodeId == null &&
        player.deviceInfo.playbackType == DeviceInfo.PLAYBACK_TYPE_REMOTE &&
        player.currentPosition > 0L

    private fun isActiveMediaItemOrNull(mediaItem: MediaItem?): Boolean = mediaItem != null && isActiveMediaItem(mediaItem)

    fun onSkipPreferencesChanged(player: Player) {
        refreshActiveSkipConfiguration(player, preferenceChanged = true)
    }

    fun onReadyOrPlaying(player: Player) {
        maybeApplyPendingIntro(player)
        refreshOutroBoundary(player, preferenceChanged = false)
    }

    fun onSeekDiscontinuity(newPositionMs: Long, durationMs: Long, source: String,): SeekDiscontinuityResult {
        val isLifecycleSeek =
            source == automaticSeekSource ||
                source == "resume" ||
                source == "transition" ||
                source == "skip_beginning_auto" ||
                source == "skip_ending_auto" ||
                source == RESUME_REWIND_SEEK_SOURCE
        automaticSeekSource = null
        if (
            isLifecycleSeek &&
            !introTargetResolved &&
            newPositionMs >= 0L
        ) {
            activationExplicitPositionMs = newPositionMs
            if (newPositionMs > 0L) activationRestartWithIntroTrim = false
        }
        if (!isLifecycleSeek) {
            introCancelledByUser = true
            pendingIntroTargetMs = null
            pendingIntroSeekSource = null
            updateOutroArmingAfterManualSeek(newPositionMs, durationMs)
        }
        return SeekDiscontinuityResult(isLifecycleSeek = isLifecycleSeek)
    }

    fun markAutomaticSeekSource(source: String) {
        automaticSeekSource = source
    }

    fun maybeApplyPendingIntro(player: Player) {
        if (!canApplyPendingIntro(player)) return
        val durationMs = player.duration
        if (durationMs <= 0L || durationMs == C.TIME_UNSET) return
        val targetMs = pendingIntroTargetMs
        val source = pendingIntroSeekSource
        introApplied = true
        pendingIntroTargetMs = null
        pendingIntroSeekSource = null
        // A rewind on resume may land on zero: the player is still at the saved position.
        val mayStartAtZero = source == RESUME_REWIND_SEEK_SOURCE
        if (targetMs == null || (targetMs <= 0L && !mayStartAtZero)) return
        if (
            source == "skip_beginning_auto" &&
            !PlaybackSkipPolicy.hasSafePlayableWindow(
                durationMs = durationMs,
                skipBeginningMs = effectiveSkipBeginningMs,
                skipEndingMs = effectiveSkipEndingMs,
            )
        ) {
            return
        }
        val clampedTargetMs = targetMs.coerceAtMost((durationMs - 1L).coerceAtLeast(0L))
        if ((clampedTargetMs <= 0L && !mayStartAtZero) || player.currentPosition == clampedTargetMs) return
        performAutomaticSeek(player, clampedTargetMs, source ?: "resume")
    }

    /**
     * Steps back to [targetMs] as playback resumes in the session ([ResumeRewindPolicy]). Like the
     * other lifecycle seeks it is not counted as the listener's seek, but the outro re-arms as after one.
     */
    fun rewindOnResume(player: Player, targetMs: Long) {
        performAutomaticSeek(player, targetMs, RESUME_REWIND_SEEK_SOURCE)
        updateOutroArmingAfterManualSeek(targetMs, player.duration)
    }

    private fun canApplyPendingIntro(player: Player): Boolean {
        if (introApplied || introCancelledByUser || !introTargetResolved) return false
        return player.playbackState == Player.STATE_READY
    }

    fun startOutroMonitor(player: Player) {
        if (!PlaybackPowerPolicy.shouldMonitorOutro(player.isPlaying, effectiveSkipEndingMs)) {
            stopOutroMonitor()
            return
        }
        if (outroMonitorJob?.isActive == true) return
        val monitorJob =
            scope.launch(start = CoroutineStart.LAZY) {
                while (PlaybackPowerPolicy.shouldMonitorOutro(player.isPlaying, effectiveSkipEndingMs)) {
                    checkOutroCrossing(player)
                    delay(PlaybackPowerPolicy.OUTRO_POLL_INTERVAL_MS)
                }
            }
        outroMonitorJob = monitorJob
        monitorJob.invokeOnCompletion {
            if (outroMonitorJob === monitorJob) {
                outroMonitorJob = null
            }
        }
        monitorJob.start()
    }

    fun stopOutroMonitor() {
        outroMonitorJob?.cancel()
        outroMonitorJob = null
    }

    fun onNaturalStateEnded(player: Player) {
        val episodeId = activeLifecycleEpisodeId ?: return
        claimNaturalCompletion(episodeId, player.duration)
        if (SleepTimerHolder.sleepAtEndOfEpisode) {
            onClearEndOfEpisodeSleep()
            player.pause()
        } else if (!player.hasNextMediaItem()) {
            if (onContextQueueExhausted(player)) return
            player.stop()
            reset(null, 0L)
            onQueueRanOut(episodeId)
        }
    }

    fun claimNaturalCompletion(episodeId: String, durationMs: Long,) {
        if (claimedCompletionGeneration == playbackActivationGeneration) return
        claimedCompletionGeneration = playbackActivationGeneration
        effectiveEndLatch = true
        stopOutroMonitor()
        completionPersistenceJob = onNaturalCompletion(episodeId, durationMs)
    }

    fun observeManualCompletion(episodeId: String) {
        if (episodeId != activeLifecycleEpisodeId) return
        claimedCompletionGeneration = playbackActivationGeneration
        completionTelemetryGeneration = playbackActivationGeneration
        effectiveEndLatch = true
        introCancelledByUser = true
        pendingIntroTargetMs = null
        pendingIntroSeekSource = null
        stopOutroMonitor()
        effectiveEndWatchdogJob?.cancel()
        effectiveEndWatchdogJob = null
    }

    fun effectiveEndingTrimForCompletion(durationMs: Long): Long = PlaybackSkipPolicy.effectiveEndingTrimForCompletion(
        durationMs = durationMs,
        skipBeginningMs = effectiveSkipBeginningMs,
        skipEndingMs = effectiveSkipEndingMs,
    )

    suspend fun awaitPendingCompletionPersistence() {
        completionPersistenceJob?.join()
    }

    suspend fun awaitActivationConfiguration(episodeId: String): Boolean {
        val generation = playbackActivationGeneration
        activationConfigurationJob?.join()
        return generation == playbackActivationGeneration && episodeId == activeLifecycleEpisodeId
    }

    fun markCompletionTelemetryDispatched(): Boolean {
        if (completionTelemetryGeneration == playbackActivationGeneration) return false
        completionTelemetryGeneration = playbackActivationGeneration
        return true
    }

    fun trueEndSeekTarget(durationMs: Long): Long = (durationMs - TRUE_END_SEEK_MARGIN_MS).coerceAtLeast(0L)

    private fun refreshActiveSkipConfiguration(player: Player, preferenceChanged: Boolean,) {
        val episodeId = activeLifecycleEpisodeId ?: return
        val generation = playbackActivationGeneration
        val configurationJob = scope.launch(start = CoroutineStart.LAZY) {
            val (history, effectiveTrim, showPlayback) = resolveActiveSkipConfiguration(episodeId)

            if (
                generation != playbackActivationGeneration ||
                episodeId != activeLifecycleEpisodeId
            ) {
                return@launch
            }

            effectiveSkipBeginningMs = effectiveTrim.skipBeginningMs
            effectiveSkipEndingMs = effectiveTrim.skipEndingMs
            onShowPlaybackResolved(showPlayback)

            if (!introTargetResolved) {
                resolveActiveIntroTarget(history)
            }

            refreshOutroBoundary(player, preferenceChanged)
            startOutroMonitor(player)
            maybeApplyPendingIntro(player)
        }
        if (!introTargetResolved) activationConfigurationJob = configurationJob
        configurationJob.start()
    }

    private data class ActiveConfiguration(
        val history: ListeningHistoryEntity?,
        val trim: PlaybackSkipPolicy.EffectiveTrim,
        val showPlayback: ShowPlaybackOverrides?,
    )

    /**
     * The saved state, trim and show settings for the playing [episodeId]. The saved position, completion and
     * listen time are the episode's projected state, so an episode stored under several IDs resumes
     * from the same place whichever of its IDs is playing; an episode stored under one ID reads its
     * row as before (own-episode-IDs P4, plan section 8). Briefings use the app settings.
     */
    private suspend fun resolveActiveSkipConfiguration(episodeId: String): ActiveConfiguration {
        val history =
            runCatching {
                database.episodeListenerStore().projectedHistory(episodeId)
            }.getOrNull()
        val isBriefing = episodeId.startsWith("briefing_")
        val podcastId =
            history?.podcastId?.takeIf { it.isNotBlank() }
                ?: if (isBriefing) {
                    null
                } else {
                    runCatching { findPodcastIdForEpisode(episodeId) }.getOrNull()
                }
        val podcast =
            podcastId?.let { id ->
                runCatching { database.podcastDao().getPodcast(id) }.getOrNull()
            }
        val effectiveTrim =
            if (isBriefing) {
                PlaybackSkipPolicy.EffectiveTrim(
                    skipBeginningMs = PlaybackSkipPolicy.DEFAULT_SKIP_BEGINNING_MS,
                    skipEndingMs = PlaybackSkipPolicy.DEFAULT_SKIP_ENDING_MS,
                )
            } else {
                PlaybackSkipPolicy.resolveEffectiveTrim(
                    globalSkipBeginningMs = globalSkipBeginningMs(),
                    globalSkipEndingMs = globalSkipEndingMs(),
                    podcastSkipBeginningOverrideMs = podcast?.skipBeginningOverrideMs,
                    podcastSkipEndingOverrideMs = podcast?.skipEndingOverrideMs,
                )
            }
        return ActiveConfiguration(
            history = history,
            trim = effectiveTrim,
            showPlayback = if (isBriefing) null else podcastId?.let { id -> podcast.showPlaybackOverrides(id) },
        )
    }

    private fun resolveActiveIntroTarget(history: ListeningHistoryEntity?) {
        val entryPointKey =
            PlaybackMediaIdPolicy.parseEntryPointString(activeLifecycleMediaItem?.mediaMetadata?.extras)
        val initialPosition =
            PlaybackSkipPolicy.resolveInitialPosition(
                explicitPositionMs = activationExplicitPositionMs.takeUnless { activationRestartWithIntroTrim },
                savedProgressMs = if (activationRestartWithIntroTrim) 0L else history?.progressMs ?: 0L,
                isCompleted = history?.isCompleted == true,
                skipBeginningMs = effectiveSkipBeginningMs,
                resumeIntent = PlaybackSkipPolicy.resumeIntentFromEntryPoint(entryPointKey),
                lastPlayedAtMs = history?.lastPlayedAt,
                staleRestartEnabled = staleRestartEnabled(),
            )
        pendingIntroTargetMs =
            when (initialPosition.reason) {
                PlaybackSkipPolicy.InitialPositionReason.RESUME,
                PlaybackSkipPolicy.InitialPositionReason.SKIP_BEGINNING,
                -> initialPosition.positionMs
                PlaybackSkipPolicy.InitialPositionReason.EXPLICIT,
                PlaybackSkipPolicy.InitialPositionReason.START,
                -> null
            }
        pendingIntroSeekSource =
            when (initialPosition.reason) {
                PlaybackSkipPolicy.InitialPositionReason.RESUME -> "resume"
                PlaybackSkipPolicy.InitialPositionReason.SKIP_BEGINNING -> "skip_beginning_auto"
                PlaybackSkipPolicy.InitialPositionReason.EXPLICIT,
                PlaybackSkipPolicy.InitialPositionReason.START,
                -> null
            }
        introApplied =
            initialPosition.reason == PlaybackSkipPolicy.InitialPositionReason.EXPLICIT
        introTargetResolved = true
        applyColdResumeRewind(initialPosition, history?.lastPlayedAt)
    }

    /**
     * Rewind on resume for an episode starting from its saved progress, resolved by the service
     * (RESUME) or by the app's request ([PlaybackActivationRequest.Position.resumesSavedProgress]).
     * The time since the episode was last played is the pause. A position the listener picked
     * (chapter, timestamp, deep link) or a restart from the beginning never rewinds.
     */
    private fun applyColdResumeRewind(initialPosition: PlaybackSkipPolicy.InitialPosition, lastPlayedAtMs: Long?) {
        val resumedAtMs =
            when (initialPosition.reason) {
                PlaybackSkipPolicy.InitialPositionReason.RESUME -> initialPosition.positionMs
                PlaybackSkipPolicy.InitialPositionReason.EXPLICIT -> initialPosition.positionMs.takeIf { activationResumesSavedProgress }
                PlaybackSkipPolicy.InitialPositionReason.SKIP_BEGINNING,
                PlaybackSkipPolicy.InitialPositionReason.START,
                -> null
            } ?: return
        val rewindMs = ResumeRewindPolicy.rewindMs(maxRewindOnResumeMs(), ResumeRewindPolicy.pausedSinceMs(lastPlayedAtMs, nowMs()))
        val targetMs = ResumeRewindPolicy.targetPositionMs(resumedAtMs, rewindMs, effectiveSkipBeginningMs) ?: return
        pendingIntroTargetMs = targetMs
        pendingIntroSeekSource = RESUME_REWIND_SEEK_SOURCE
        introApplied = false
    }

    private fun performAutomaticSeek(player: Player, targetMs: Long, source: String,) {
        automaticSeekSource = source
        AnalyticsHelper.setSeekSource(source)
        player.seekTo(targetMs)
    }

    private fun refreshOutroBoundary(player: Player, preferenceChanged: Boolean,) {
        val durationMs = player.duration
        activeLifecycleDurationMs = durationMs.takeIf {
            it > 0L && it != C.TIME_UNSET
        } ?: 0L
        val episodeId = activeLifecycleEpisodeId
        if (episodeId != null && activeLifecycleDurationMs > 0L) {
            onActiveDurationResolved(episodeId, activeLifecycleDurationMs)
        }
        val oldBoundaryMs = lastOutroBoundaryMs
        val newBoundaryMs = calculateOutroBoundary(activeLifecycleDurationMs)
        val positionMs = player.currentPosition.coerceAtLeast(0L)
        lastOutroBoundaryMs = newBoundaryMs

        if (newBoundaryMs == null) {
            outroArmed = false
            lastOutroPositionMs = positionMs
            return
        }

        val boundaryMoved = oldBoundaryMs != null && oldBoundaryMs != newBoundaryMs
        if ((preferenceChanged || boundaryMoved) && positionMs >= newBoundaryMs) {
            // A preference/duration update must not manufacture a crossing behind the playhead.
            outroArmed = false
        } else if (oldBoundaryMs == null) {
            outroArmed = positionMs < newBoundaryMs
        }
        lastOutroPositionMs = positionMs
    }

    private fun calculateOutroBoundary(durationMs: Long): Long? {
        if (
            !PlaybackSkipPolicy.hasSafePlayableWindow(
                durationMs = durationMs,
                skipBeginningMs = effectiveSkipBeginningMs,
                skipEndingMs = effectiveSkipEndingMs,
            )
        ) {
            return null
        }
        return PlaybackSkipPolicy.outroBoundaryMs(durationMs, effectiveSkipEndingMs)
    }

    private fun updateOutroArmingAfterManualSeek(positionMs: Long, durationMs: Long,) {
        activeLifecycleDurationMs = durationMs.takeIf {
            it > 0L && it != C.TIME_UNSET
        } ?: 0L
        val boundaryMs = calculateOutroBoundary(activeLifecycleDurationMs)
        lastOutroBoundaryMs = boundaryMs
        outroArmed = boundaryMs != null &&
            positionMs < boundaryMs - OUTRO_REARM_HYSTERESIS_MS
        lastOutroPositionMs = positionMs
    }

    private fun checkOutroCrossing(player: Player) {
        if (effectiveEndLatch) return
        val durationMs = player.duration
        if (durationMs != activeLifecycleDurationMs) {
            refreshOutroBoundary(player, preferenceChanged = false)
            return
        }
        val boundaryMs = calculateOutroBoundary(durationMs)
        val positionMs = player.currentPosition.coerceAtLeast(0L)
        if (PlaybackSkipPolicy.isNaturalOutroCrossing(
                previousPositionMs = lastOutroPositionMs,
                currentPositionMs = positionMs,
                durationMs = durationMs,
                skipBeginningMs = effectiveSkipBeginningMs,
                skipEndingMs = effectiveSkipEndingMs,
                armed = outroArmed && boundaryMs != null,
                isPlaying = player.isPlaying,
            )
        ) {
            finishAtEffectiveEnd(player)
            return
        }
        lastOutroPositionMs = positionMs
    }

    private fun finishAtEffectiveEnd(player: Player) {
        if (effectiveEndLatch) return
        effectiveEndLatch = true
        stopOutroMonitor()
        val episodeId = activeLifecycleEpisodeId ?: return
        claimNaturalCompletion(episodeId, player.duration)

        if (SleepTimerHolder.sleepAtEndOfEpisode) {
            onClearEndOfEpisodeSleep()
            player.pause()
            return
        }

        player.playWhenReady = true
        performAutomaticSeek(player, trueEndSeekTarget(player.duration), "skip_ending_auto")
        val generation = playbackActivationGeneration
        effectiveEndWatchdogJob?.cancel()
        effectiveEndWatchdogJob =
            scope.launch {
                delay(EFFECTIVE_END_WATCHDOG_MS)
                if (
                    generation != playbackActivationGeneration ||
                    episodeId != lifecycleEpisodeId(player.currentMediaItem)
                ) {
                    return@launch
                }
                completionPersistenceJob?.join()
                if (player.hasNextMediaItem()) {
                    PlaybackLifecycleSignals.serviceOwnedNaturalAdvanceEpisodeId = episodeId
                    player.seekToNextMediaItem()
                    scope.launch {
                        delay(2_000L)
                        if (PlaybackLifecycleSignals.serviceOwnedNaturalAdvanceEpisodeId == episodeId) {
                            PlaybackLifecycleSignals.serviceOwnedNaturalAdvanceEpisodeId = null
                        }
                    }
                } else {
                    if (onContextQueueExhausted(player)) return@launch
                    player.stop()
                    reset(null, 0L)
                }
            }
    }
}
