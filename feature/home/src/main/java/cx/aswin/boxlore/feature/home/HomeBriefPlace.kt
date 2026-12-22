package cx.aswin.boxlore.feature.home

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.lifecycle.viewModelScope
import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.core.model.PlaybackEntryPoint
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.core.playback.PlayerState
import cx.aswin.boxlore.core.playback.getSession
import cx.aswin.boxlore.core.playback.pause
import cx.aswin.boxlore.core.playback.playQueue
import cx.aswin.boxlore.core.playback.resume
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch

/** How far the listener is in the Brief [episodeId]. [durationMs] is 0 until the player knows it. */
@Immutable
data class BriefPlace(val episodeId: String, val positionMs: Long, val durationMs: Long)

/**
 * The listener's place in Home's Brief, which moves while it plays. Kept out of Home's state, and
 * read only inside the Brief card, so playback never rebuilds or re-ranks Home. Null outside Home.
 */
internal val LocalBriefPlace = compositionLocalOf<StateFlow<BriefPlace?>?> { null }

/** The Brief's playback ID, the same on Home and on the Brief page. */
internal fun briefingEpisodeId(region: String, date: String): String = "briefing_${region}_$date"

/**
 * The place in each of [briefs]: the saved one first, then the player's while it has that Brief. It
 * stays where the player left it when something else plays.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun briefPlaces(briefs: Flow<String?>, player: Flow<PlayerState>, savedPlace: suspend (String) -> BriefPlace?): Flow<BriefPlace?> =
    briefs.distinctUntilChanged().transformLatest { id ->
        if (id == null) {
            emit(null)
            return@transformLatest
        }
        var place = savedPlace(id)
        emit(place)
        player.collect { state ->
            // While the player loads the Brief it reports 0 before it reaches the saved place.
            val loading = state.isLoading && state.position == 0L && place != null
            if (state.currentEpisode?.id != id || loading) return@collect
            val now = BriefPlace(id, state.position, state.duration.takeIf { it > 0 } ?: place?.durationMs ?: 0L)
            if (now != place) {
                place = now
                emit(now)
            }
        }
    }

internal fun HomeViewModel.observeBriefPlace(): StateFlow<BriefPlace?> = briefPlaces(
    briefs = _briefingState.map { brief -> brief?.let { briefingEpisodeId(it.region, it.date) } },
    player = playerState,
    savedPlace = { id -> playbackRepository.getSession(id)?.let { BriefPlace(id, it.positionMs, it.durationMs) } },
).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

/** Plays the Brief: from [positionMs] when given, otherwise from where the listener left it. */
internal fun HomeViewModel.playBriefing(episode: Episode, show: Podcast, positionMs: Long?) {
    viewModelScope.launch {
        val player = playbackRepository.playerState.value
        if (player.currentEpisode?.id != episode.id) {
            // Glossary entry_point=briefing (via enum → sourceContext). Do not use GENERIC —
            // that normalizes to unknown and breaks Brief playback attribution.
            playbackRepository.playQueue(listOf(episode), show, 0, PlaybackEntryPoint.BRIEFING, initialPositionMs = positionMs)
            return@launch
        }
        if (positionMs != null) playbackRepository.seekTo(positionMs)
        if (!player.isPlaying) playbackRepository.resume()
    }
}

/** Pauses the Brief. Another episode that has started since is left alone. */
internal fun HomeViewModel.pauseBriefing() {
    val current = playbackRepository.playerState.value.currentEpisode?.id
    if (current == _briefingState.value?.let { briefingEpisodeId(it.region, it.date) }) playbackRepository.pause()
}
