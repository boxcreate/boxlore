package cx.aswin.boxlore.core.designsystem.briefing

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * What the Brief's buttons and stories show. They answer the moment the listener taps, without
 * waiting for the player, and hold through loading, so Listen goes straight to Pause and never shows
 * Resume between, and a tapped story is current at once.
 */
@Stable
class BriefingPlayIntent internal constructor(playing: Boolean) {
    private var asked by mutableStateOf<Boolean?>(null)
    private var settled by mutableStateOf(playing)

    /** Counts what the listener asked for, so each request gets its own full wait for the player's answer. */
    internal var playRequests by mutableIntStateOf(0)
        private set
    internal var placeRequests by mutableIntStateOf(0)
        private set

    /** The place the listener asked for, until the player gets there. */
    internal var askedPlaceMs by mutableStateOf<Long?>(null)
        private set

    /** Whether the Brief has played while this was on screen. */
    var hasPlayed by mutableStateOf(playing)
        private set

    /** Whether the button offers Pause. */
    val showsPlaying: Boolean get() = asked ?: settled

    /** The listener asked for a place the player hasn't reached yet. */
    val isMoving: Boolean get() = askedPlaceMs != null

    /** The listener asked to play, from [placeMs] when given. */
    fun play(placeMs: Long? = null) {
        asked = true
        playRequests++
        if (placeMs != null) seek(placeMs)
    }

    /** The listener asked to pause. */
    fun pause() {
        asked = false
        playRequests++
    }

    /** The listener moved to [placeMs] without asking to play. */
    fun seek(placeMs: Long) {
        askedPlaceMs = placeMs
        placeRequests++
    }

    /** The place to show while the player is at [playerMs]. */
    fun placeMs(playerMs: Long): Long = askedPlaceMs ?: playerMs

    internal suspend fun follow(isPlaying: Boolean, isBuffering: Boolean) {
        // Loading mid-play reports "not playing": the button keeps what it showed.
        if (isBuffering && !isPlaying) return
        settled = isPlaying
        if (isPlaying) hasPlayed = true
        // Until the player answers, show what was asked. If it never does (no connection), show what it really does.
        if (asked != null && asked != isPlaying) delay(ANSWER_WAIT_MS)
        asked = null
    }

    internal suspend fun followPlace(playerMs: () -> Long) {
        val place = askedPlaceMs ?: return
        withTimeoutOrNull(ANSWER_WAIT_MS) { snapshotFlow(playerMs).first { it in place - BriefingTimeline.SEEK_SLACK_MS..place + ARRIVED_AFTER_MS } }
        askedPlaceMs = null
    }

    private companion object {
        const val ANSWER_WAIT_MS = 5_000L
        const val ARRIVED_AFTER_MS = 5_000L
    }
}

/** What the buttons and stories of the Brief [edition] show, following the player at [playerMs]. */
@Composable
fun rememberBriefingPlayIntent(edition: Any?, isPlaying: Boolean, isBuffering: Boolean, playerMs: () -> Long): BriefingPlayIntent {
    val intent = remember(edition) { BriefingPlayIntent(isPlaying) }
    val place by rememberUpdatedState(playerMs)
    LaunchedEffect(intent, isPlaying, isBuffering, intent.playRequests) { intent.follow(isPlaying, isBuffering) }
    LaunchedEffect(intent, intent.placeRequests) { intent.followPlace { place() } }
    return intent
}
