package cx.aswin.boxlore.core.playback

import cx.aswin.boxlore.core.prefs.PlaybackSkipBounds
import kotlin.math.roundToLong

/**
 * Rewind on resume: when playback resumes, it steps back a little so the listener hears the end of
 * the last sentence again. Short pauses barely move; long breaks go back the most. For the
 * listener's maximum M: under [MIN_PAUSE_MS] nothing, up to [SHORT_PAUSE_MS] a third of M, up to
 * [LONG_PAUSE_MS] two thirds, longer than that all of M, in whole seconds.
 */
internal object ResumeRewindPolicy {
    const val DEFAULT_MAX_MS = PlaybackSkipBounds.DEFAULT_REWIND_ON_RESUME_MS
    const val MIN_PAUSE_MS = 10_000L
    const val SHORT_PAUSE_MS = 5L * 60L * 1_000L
    const val LONG_PAUSE_MS = 60L * 60L * 1_000L
    private const val THIRDS = 3L
    private const val SECOND_MS = 1_000L

    /** How far back a resume after [pausedForMs] goes, for the setting [maxRewindMs] (0 is off). */
    fun rewindMs(maxRewindMs: Long, pausedForMs: Long): Long {
        val maxMs = PlaybackSkipBounds.sanitizeRewindOnResume(maxRewindMs)
        if (maxMs <= 0L || pausedForMs < MIN_PAUSE_MS) return 0L
        val thirds =
            when {
                pausedForMs <= SHORT_PAUSE_MS -> 1L
                pausedForMs <= LONG_PAUSE_MS -> 2L
                else -> THIRDS
            }
        return (maxMs * thirds / THIRDS.toDouble() / SECOND_MS).roundToLong() * SECOND_MS
    }

    /**
     * The pause before a cold resume: the time since the episode was last played. An unknown listen
     * time counts as a long break; a listen time in the future (another device's clock) as none.
     */
    fun pausedSinceMs(lastPlayedAtMs: Long?, nowMs: Long): Long {
        if (lastPlayedAtMs == null || lastPlayedAtMs <= 0L) return Long.MAX_VALUE
        return (nowMs - lastPlayedAtMs).coerceAtLeast(0L)
    }

    /**
     * Where to resume from [positionMs] after stepping back [rewindMs], or null to stay put. It never
     * lands before 0, nor before the show's Skip beginning point ([skipBeginningMs]) once the
     * position is at or past it; a position already at that floor stays put.
     */
    fun targetPositionMs(positionMs: Long, rewindMs: Long, skipBeginningMs: Long): Long? {
        if (rewindMs <= 0L) return null
        val floorMs = skipBeginningMs.takeIf { it > 0L && positionMs >= it } ?: 0L
        if (positionMs <= floorMs) return null
        return (positionMs - rewindMs).coerceAtLeast(floorMs)
    }
}

/**
 * The pause bookkeeping behind an in-session rewind on resume, fed with player events. A pause
 * starts when the listener stops wanting playback (a pause for any reason, or a call or other app
 * holding the audio); buffering is not a pause. A resume on the item it paused on reports how long
 * the pause was; moving the playhead or changing the item while paused cancels it.
 */
internal class ResumeRewindTracker {
    private var wantsPlayback = false
    private var pausedItemId: String? = null
    private var pausedAtMs = 0L

    /**
     * Whether playback is wanted on [itemId] changed at [nowMs]. Returns the length of the pause a
     * resume ends, or null when nothing is to be rewound.
     */
    fun onPlaybackWanted(wanted: Boolean, itemId: String?, nowMs: Long): Long? {
        if (wanted == wantsPlayback) return null
        wantsPlayback = wanted
        if (!wanted) {
            pausedItemId = itemId
            pausedAtMs = nowMs
            return null
        }
        val pausedOn = pausedItemId
        pausedItemId = null
        return if (pausedOn != null && pausedOn == itemId) (nowMs - pausedAtMs).coerceAtLeast(0L) else null
    }

    /** The playhead moved (a seek from any controller); during a pause, that resume stays put. */
    fun onPlayheadMoved() {
        if (!wantsPlayback) pausedItemId = null
    }

    /** Another item became current; the pause no longer belongs to what will resume. */
    fun onItemChanged() {
        pausedItemId = null
    }
}
