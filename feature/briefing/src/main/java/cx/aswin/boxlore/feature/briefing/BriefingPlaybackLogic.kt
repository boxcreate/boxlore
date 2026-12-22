package cx.aswin.boxlore.feature.briefing

internal sealed interface BriefingPlaybackAction {
    data class StartBriefing(
        val initialPositionMs: Long?,
    ) : BriefingPlaybackAction

    data object Resume : BriefingPlaybackAction

    data class SeekToStory(
        val positionMs: Long,
        val resumeAfterSeek: Boolean,
    ) : BriefingPlaybackAction
}

/** The listener asked to play, from [requestedPositionMs] when given. */
internal fun resolveBriefingPlaybackAction(
    isCurrentBriefing: Boolean,
    isPlaying: Boolean,
    requestedPositionMs: Long?,
): BriefingPlaybackAction = when {
    !isCurrentBriefing -> BriefingPlaybackAction.StartBriefing(requestedPositionMs)
    requestedPositionMs != null ->
        BriefingPlaybackAction.SeekToStory(
            positionMs = requestedPositionMs,
            resumeAfterSeek = !isPlaying,
        )

    else -> BriefingPlaybackAction.Resume
}

/**
 * The listener moved the seek bar to [positionMs]. While the player has something else, the Brief
 * starts there; the other episode is never the one that moves.
 */
internal fun resolveBriefingSeekAction(isCurrentBriefing: Boolean, positionMs: Long): BriefingPlaybackAction =
    if (isCurrentBriefing) BriefingPlaybackAction.SeekToStory(positionMs, resumeAfterSeek = false) else BriefingPlaybackAction.StartBriefing(positionMs)
