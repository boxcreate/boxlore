package cx.aswin.boxlore.core.playback

import cx.aswin.boxlore.core.database.ListeningHistoryEntity
import cx.aswin.boxlore.core.database.ListeningSessionEntity
import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.core.network.model.HistoryItem
import kotlinx.coroutines.flow.Flow

/** The loaded episode, the player's position in it and its length, in ms. The length is 0 while unknown. */
data class PlaybackProgressNow(val episodeId: String, val positionMs: Long, val durationMs: Long)

/**
 * Where the player is right now, read from the player itself. [PlaybackRepository.playerState]
 * only moves its position while the app is on screen, so anything that reports progress with the
 * screen off asks here. Null when no episode is loaded. Call on the main thread.
 */
fun PlaybackRepository.progressNow(): PlaybackProgressNow? {
    val mediaController = controller?.takeIf { it.isConnected && it.mediaItemCount > 0 } ?: return null
    val mediaId = mediaController.currentMediaItem?.mediaId ?: return null
    return PlaybackProgressNow(
        episodeId = PlaybackMediaIdPolicy.stripMediaIdPrefixes(mediaId),
        positionMs = mediaController.currentPosition.coerceAtLeast(0L),
        durationMs = mediaController.duration.coerceAtLeast(0L),
    )
}

/** History / like / completion / live progress [PlaybackRepository] API (non-port methods). */
val PlaybackRepository.lastPlayedSession: Flow<PlaybackSession?>
    get() = historyStore.lastPlayedSession

val PlaybackRepository.resumeSessions: Flow<List<PlaybackSession>>
    get() = historyStore.resumeSessions

val PlaybackRepository.likedEpisodes: Flow<List<ListeningHistoryEntity>>
    get() = historyStore.likedEpisodes

/** Every completed ID as projected, from the whole history; one read shared by every screen. */
val PlaybackRepository.completedEpisodeIds: Flow<Set<String>>
    get() = historyStore.completedEpisodeIds

/** Every stored ID of each liked episode; an episode stored under several IDs is liked under all of them or none. */
val PlaybackRepository.likedEpisodeIds: Flow<Set<String>>
    get() = historyStore.likedEpisodeIds

/**
 * Every episode in progress, for looking one up by the ID a screen shows: an episode stored under
 * several IDs appears once per stored ID with its projected state. Not capped; played state comes
 * from [completedEpisodeIds].
 */
val PlaybackRepository.inProgressForEpisodeLookup: Flow<List<ListeningHistoryEntity>>
    get() = historyStore.inProgressForEpisodeLookup

/**
 * Every episode in progress once, under the ID recent history lists it by, with its projected
 * state. Not capped; for progress and the listener's place, never ranking.
 */
val PlaybackRepository.inProgressHistory: Flow<List<ListeningHistoryEntity>>
    get() = historyStore.inProgressHistory

/**
 * A token per ID, equal for every stored ID of one episode and different between episodes; an ID
 * that shares its episode with no other ID is its own token. Finds an episode that a list shows
 * under one ID in history kept under another, such as the episodes of a show switched to its feed
 * (own-episode-IDs P4, plan section 8; decision D8).
 */
suspend fun PlaybackRepository.episodeGroupTokens(episodeIds: Collection<String>): Map<String, String> =
    historyStore.listenerStore.groupTokens(episodeIds)

/**
 * For every ID of an episode stored under several IDs, all of its IDs (re-emitted when the aliases
 * change), so a screen can find a history row, kept under the owner's ID, under the ID it lists.
 */
val PlaybackRepository.episodeAliasGroups: Flow<Map<String, Set<String>>>
    get() = historyStore.listenerStore.aliasGroupsFlow()

/**
 * [episodeIds] plus every other stored ID of their episodes, re-evaluated when either changes, so a
 * screen reads a queue entry kept under another ID of the episode it shows (decision D8).
 */
fun PlaybackRepository.withEpisodeAliases(episodeIds: Flow<Set<String>>): Flow<Set<String>> =
    historyStore.listenerStore.withAllAliasesFlow(episodeIds)

suspend fun PlaybackRepository.recordListeningSession(session: ListeningSessionEntity) = historyStore.recordListeningSession(session)

suspend fun PlaybackRepository.toggleLike(episode: Episode, podcastId: String, podcastTitle: String, podcastImageUrl: String?,) = historyStore.toggleLike(episode, podcastId, podcastTitle, podcastImageUrl)

suspend fun PlaybackRepository.toggleCompletion(episode: Episode, podcastId: String, podcastTitle: String, podcastImageUrl: String?,) = historyStore.toggleCompletion(episode, podcastId, podcastTitle, podcastImageUrl)

suspend fun PlaybackRepository.savePlaybackState(input: ListeningHistoryUpsertLogic.ProgressSaveInput) = historyStore.savePlaybackState(input)

suspend fun PlaybackRepository.toggleLike() = historyStore.toggleLike()

suspend fun PlaybackRepository.deleteSession(episodeId: String) = historyStore.deleteSession(episodeId)

suspend fun PlaybackRepository.getSession(episodeId: String): PlaybackSession? = historyStore.getSession(episodeId)

suspend fun PlaybackRepository.getRecentHistoryList(limit: Int): List<ListeningHistoryEntity> = historyStore.getRecentHistoryList(limit)

suspend fun PlaybackRepository.markAllEpisodesUncompleted(episodes: List<Episode>) = historyStore.markAllEpisodesUncompleted(episodes)

suspend fun PlaybackRepository.getHistoryForRecommendations(limit: Int = 15): List<HistoryItem> = historyStore.getHistoryForRecommendations(limit)

/** Started episodes left idle, and the tidy-up writes for them (played, not for me, start over). */
val PlaybackRepository.unfinishedEpisodes: UnfinishedEpisodeStore get() = historyStore.unfinishedEpisodes
