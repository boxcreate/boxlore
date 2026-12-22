package cx.aswin.boxlore.core.playback

import android.content.Context
import androidx.room.withTransaction
import cx.aswin.boxlore.core.catalog.ports.ListeningHistoryBackupPort
import cx.aswin.boxlore.core.database.BoxLoreDatabase
import cx.aswin.boxlore.core.database.EpisodeListenerStore
import cx.aswin.boxlore.core.database.ListeningHistoryDao
import cx.aswin.boxlore.core.database.ListeningHistoryEntity
import cx.aswin.boxlore.core.database.ListeningInsightsMaintenance
import cx.aswin.boxlore.core.database.PlayedShowDao
import cx.aswin.boxlore.core.database.archiveOnly
import cx.aswin.boxlore.core.database.countsAsListening
import cx.aswin.boxlore.core.database.episodeListenerStore
import cx.aswin.boxlore.core.database.isDismissed
import cx.aswin.boxlore.core.domain.ports.ListeningHistoryPort
import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.core.model.ListeningCompletionLogic
import cx.aswin.boxlore.core.model.ListeningDayEpisode
import cx.aswin.boxlore.core.model.ListeningHistoryItem
import cx.aswin.boxlore.core.model.ListeningHistoryRemoval
import cx.aswin.boxlore.core.model.ListeningInsightSummary
import cx.aswin.boxlore.core.model.ListeningPeriod
import cx.aswin.boxlore.core.model.ListeningPlay
import cx.aswin.boxlore.core.model.ListeningPlayedShow
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.launch

/**
 * Listening history / like / completion store for [PlaybackRepository].
 * Implements [ListeningHistoryPort] and [ListeningHistoryBackupPort] so the repository
 * can expose those seams via Kotlin class delegation.
 *
 * Non-port helpers live in [PlaybackHistoryStoreApi] extensions.
 */
// Implements the whole ListeningHistoryPort and ListeningHistoryBackupPort, so the repository can delegate both.
@Suppress("TooManyFunctions")
internal class PlaybackHistoryStore(internal val player: PlaybackHistoryPlayerDeps, internal val data: PlaybackHistoryDataDeps,) :
    ListeningHistoryPort,
    ListeningHistoryBackupPort {
    /** Exposed so [PlaybackRepository] can share scope / player state created with the store. */
    internal val playerDeps: PlaybackHistoryPlayerDeps get() = player

    internal var likeStateObserverJob: Job? = null

    /**
     * Listener state across an episode's stored IDs: projected reads, owner writes, absolute like
     * and completion writes (own-episode-IDs P4, plan section 8). Every episode stored under one ID
     * reads and writes exactly as before.
     */
    internal val listenerStore: EpisodeListenerStore by lazy {
        data.listenerStore ?: BoxLoreDatabase.getDatabase(player.context).episodeListenerStore()
    }

    /** Idle unfinished episodes and Home's tidy-up writes, on the app database. */
    internal val unfinishedEpisodes: UnfinishedEpisodeStore by lazy {
        RoomUnfinishedEpisodeStore(BoxLoreDatabase.getDatabase(player.context))
    }

    /** Mirrors the current episode's projected like and completion into the player state. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun monitorLikeState() {
        val dao = data.listeningHistoryDao
        player.scope.launch {
            player.playerState
                .map { it.currentEpisode?.id }
                .distinctUntilChanged()
                .collect { episodeId ->
                    likeStateObserverJob?.cancel()
                    if (episodeId != null) {
                        likeStateObserverJob =
                            launch {
                                dao
                                    .getHistoryItemFlow(episodeId)
                                    .mapLatest { row -> listenerStore.projectedHistory(episodeId, row) }
                                    .collect { history -> applyLikeAndCompletion(history) }
                            }
                    }
                }
        }
    }

    private fun applyLikeAndCompletion(history: ListeningHistoryEntity?) {
        val stateFlow = player.playerStateFlow
        if (history == null) {
            stateFlow.value = stateFlow.value.copy(isLiked = false, isCompleted = false)
        } else if (stateFlow.value.isLiked != history.isLiked || stateFlow.value.isCompleted != history.isCompleted) {
            stateFlow.value =
                stateFlow.value.copy(
                    isLiked = history.isLiked,
                    isCompleted = history.isCompleted,
                )
        }
    }

    /**
     * Recent history ([ListeningHistoryDao.getRecentHistory]), every episode once with its projected
     * state ([EpisodeListenerStore.projectedRows]). Playback saves progress every few seconds and
     * each save re-reads it, so while any screen watches, one read is shared by all of them.
     */
    override fun getRecentHistory(): Flow<List<ListeningHistoryEntity>> = sharedRecentHistory

    private val sharedRecentHistory: Flow<List<ListeningHistoryEntity>> by lazy {
        listenerStore
            .projectedRows(data.listeningHistoryDao.getRecentHistory())
            .flowOn(Dispatchers.Default)
            .shareIn(player.scope, SharingStarted.WhileSubscribed(stopTimeoutMillis = 0L, replayExpirationMillis = 0L), replay = 1)
    }

    /**
     * Every started, unfinished row ([ListeningHistoryDao.getInProgressHistory]) as stored, one read
     * shared by every screen that shows progress, made again on each write while any of them watches.
     */
    internal val inProgressRows: Flow<List<ListeningHistoryEntity>> by lazy {
        data.listeningHistoryDao
            .getInProgressHistory()
            .flowOn(Dispatchers.Default)
            .shareIn(player.scope, SharingStarted.WhileSubscribed(stopTimeoutMillis = 0L, replayExpirationMillis = 0L), replay = 1)
    }

    /**
     * Every completed ID as projected: an episode stored under several IDs is completed for all or
     * none of them. While any screen watches, one read is shared by all of them and made again only
     * when completions change, not on each progress save. Once none watches, the value is dropped,
     * so the next reader never starts from an old one.
     */
    internal val completedEpisodeIds: Flow<Set<String>> by lazy {
        listenerStore
            .projectedCompletedIds(data.listeningHistoryDao.getCompletedEpisodeIdsFlow())
            .distinctUntilChanged()
            .flowOn(Dispatchers.Default)
            .shareIn(player.scope, SharingStarted.WhileSubscribed(stopTimeoutMillis = 0L, replayExpirationMillis = 0L), replay = 1)
    }

    /**
     * Every archived ID as projected ([EpisodeListenerStore.dismissedIdsFlow]): an episode stored
     * under several IDs is archived for all or none of them. Shared like [completedEpisodeIds] and
     * read again only when an archive decision changes.
     */
    internal val dismissedEpisodeIds: Flow<Set<String>> by lazy {
        listenerStore
            .dismissedIdsFlow()
            .flowOn(Dispatchers.Default)
            .shareIn(player.scope, SharingStarted.WhileSubscribed(stopTimeoutMillis = 0L, replayExpirationMillis = 0L), replay = 1)
    }

    /** Every stored row, one per episode ID, for library export. */
    override suspend fun exportStoredHistory(): List<ListeningHistoryEntity> = data.listeningHistoryDao.getAllStoredHistory()

    /** Recent listening ([countsAsListening]): rows only marked played or unplayed are left out. */
    override fun observeHistoryTimeline(): Flow<List<ListeningHistoryItem>> = getRecentHistory().map { entities ->
        entities
            .filter { it.countsAsListening }
            .map { it.toListeningHistoryItem() }
    }

    /**
     * The whole history, read again at most once a second ([throttleLatest]): playback saves progress
     * every few seconds, and each save would otherwise re-read and re-project every row. A Podcast Index
     * show switched to its RSS feed counts as the RSS show, as in [observeListeningByDay] and
     * [observePlayedShows], so the history screen joins rows, time and genres under one show. Only
     * real listening is listed ([countsAsListening]): an episode marked played, or marked played
     * and then unplayed without being heard, is not.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeFullHistoryTimeline(): Flow<List<ListeningHistoryItem>> = combine(
        listenerStore.projectedCompleteRows(
            data.listeningHistoryDao.historyChangeSignal().throttleLatest(HISTORY_SETTLE_MS).mapLatest { data.listeningHistoryDao.getAllStoredHistory() },
        ),
        listenerStore.showReplacementsFlow(),
    ) { entities, replacedBy ->
        entities
            .filter { it.countsAsListening }
            .sortedWith(compareByDescending<ListeningHistoryEntity> { it.lastPlayedAt }.thenBy { it.episodeId })
            .map { row -> (replacedBy[row.podcastId]?.let { row.copy(podcastId = it) } ?: row).toListeningHistoryItem() }
    }

    /**
     * Sessions and daily summaries of every phone, summed per local day and episode. A Podcast
     * Index show switched to its RSS feed counts as the RSS show, as in [observeInsights], and an
     * episode stored under several trusted IDs counts once, under one of them
     * ([EpisodeListenerStore.countedIdsFlow]).
     */
    override fun observeListeningByDay(): Flow<List<ListeningDayEpisode>> = combine(
        // Summed by the database: a day per episode, not every one of up to 400 days of sessions.
        data.listeningSessionDao.observeSessionDays(),
        data.listeningRollupDao.observeAllRollups(),
        listenerStore.showReplacementsFlow(),
        listenerStore.countedIdsFlow(),
    ) { sessions, rollups, replacedBy, countedAs ->
        val days = HashMap<Pair<Long, String>, ListeningDayEpisode>()
        fun add(row: ListeningDayEpisode) {
            val part = countedAs[row.episodeId]?.let { row.copy(episodeId = it) } ?: row
            val key = part.localDay to part.episodeId
            val held = days[key]
            days[key] = held?.let { ListeningDayLogic.sum(it, part) } ?: part
        }
        for (row in sessions) add(ListeningDayLogic.ofSessionDay(row, replacedBy[row.podcastId] ?: row.podcastId))
        for (row in rollups) add(ListeningDayLogic.ofRollup(row, replacedBy[row.podcastId] ?: row.podcastId))
        days.values.sortedWith(compareByDescending<ListeningDayEpisode> { it.localDay }.thenBy { it.episodeId })
    }.throttleLatest(HISTORY_SETTLE_MS)

    override suspend fun playsOnDay(localDay: Long): List<ListeningPlay> {
        val replacedBy = listenerStore.showReplacementsFlow().first()
        val countedAs = listenerStore.countedIdsFlow().first()
        return data.listeningSessionDao.getSessionsOnDay(localDay).map { session ->
            ListeningPlay(
                episodeId = countedAs[session.episodeId] ?: session.episodeId,
                podcastId = replacedBy[session.podcastId] ?: session.podcastId,
                startedAt = session.startedAt,
                endedAt = session.endedAt,
                consumedMs = session.consumedMs,
                completed = session.completed,
                startedByItself = ListeningSessionRecordLogic.startedByItself(session.source),
            )
        }
    }

    override suspend fun listeningByHour(fromDay: Long, toDay: Long): List<Long> =
        ListeningSessionRecordLogic.byHour(data.listeningSessionDao.getPlayTimes(fromDay, toDay), ZoneId.systemDefault())

    private val playedShowDao: PlayedShowDao by lazy { data.playedShowDao ?: BoxLoreDatabase.getDatabase(player.context).playedShowDao() }

    /** Every show played; a switched Podcast Index show joins its RSS show (its name, art and genre win, the earliest and latest plays of both). */
    override fun observePlayedShows(): Flow<List<ListeningPlayedShow>> = combine(playedShowDao.observeAllPlayedShows(), listenerStore.showReplacementsFlow()) { rows, replacedBy ->
        rows.groupBy { replacedBy[it.podcastId] ?: it.podcastId }.map { (showId, group) ->
            val main = group.firstOrNull { it.podcastId == showId } ?: group.maxBy { it.lastPlayedAt }
            ListeningPlayedShow(
                podcastId = showId,
                podcastName = main.podcastName,
                imageUrl = main.imageUrl ?: group.firstNotNullOfOrNull { it.imageUrl },
                genre = main.genre ?: group.firstNotNullOfOrNull { it.genre },
                // 0: first played before boxlore recorded it, which is earliest of all.
                firstPlayedAt = group.minOf { it.firstPlayedAt },
                lastPlayedAt = group.maxOf { it.lastPlayedAt },
            )
        }
    }

    /**
     * Listening insights for [period]. Listening of a Podcast Index show the listener switched to
     * its RSS feed counts as the RSS show's ([EpisodeListenerStore.showReplacementsFlow]): the
     * switch keeps every row under its stored show (own-episode-IDs P4, plan section 8; decision D8).
     */
    override fun observeInsights(period: ListeningPeriod): Flow<ListeningInsightSummary> = combine(
        data.listeningSessionDao.observeAllSessions(),
        data.listeningRollupDao.observeAllRollups(),
        // All of history, not the screens' recent rows, so counts stay right for long histories.
        listenerStore.projectedCompleteRows(data.listeningHistoryDao.observeAllStoredHistory()),
        listenerStore.showReplacementsFlow(),
    ) { storedSessions, storedRollups, storedHistory, replacedBy ->
        val sessions = storedSessions.map { row -> replacedBy[row.podcastId]?.let { row.copy(podcastId = it) } ?: row }
        val rollups = storedRollups.map { row -> replacedBy[row.podcastId]?.let { row.copy(podcastId = it) } ?: row }
        val history = storedHistory.map { row -> replacedBy[row.podcastId]?.let { row.copy(podcastId = it) } ?: row }
        val timeline =
            history.filter { it.countsAsListening }
        val completedCount =
            timeline.count {
                ListeningCompletionLogic.isCompleted(it.isCompleted, it.progressMs, it.durationMs)
            }
        val inProgressCount =
            timeline.count {
                ListeningCompletionLogic.isInProgress(it.isCompleted, it.progressMs, it.durationMs)
            }
        val likedCount = timeline.count { it.isLiked }
        val podcastMeta =
            timeline
                .groupBy { it.podcastId }
                .mapValues { (_, rows) ->
                    val first = rows.first()
                    ListeningInsightsLogic.PodcastMeta(
                        name = first.podcastName,
                        imageUrl = first.podcastImageUrl ?: first.episodeImageUrl,
                    )
                }
        val historyRows =
            timeline.map {
                ListeningInsightsLogic.HistoryActivityRow(
                    podcastId = it.podcastId,
                    podcastName = it.podcastName,
                    podcastImageUrl = it.podcastImageUrl ?: it.episodeImageUrl,
                    progressMs = it.progressMs,
                    durationMs = it.durationMs,
                    isCompletedFlag = it.isCompleted,
                    lastPlayedAt = it.lastPlayedAt,
                )
            }
        val trackingSince =
            listOfNotNull(
                sessions.minOfOrNull { it.endedAt },
                rollups.minOfOrNull { it.lastListenedAt },
            ).minOrNull()
        ListeningInsightsLogic.summarize(
            ListeningInsightsLogic.SummarizeInput(
                period = period,
                sessions = sessions,
                rollups = rollups,
                historyRows = historyRows,
                historyCompleted = completedCount,
                historyInProgress = inProgressCount,
                historyLiked = likedCount,
                podcastMetaById = podcastMeta,
                today = LocalDate.now(),
                trackingSinceEpochMs = trackingSince,
            ),
        )
    }

    override suspend fun upsertHistoryEntity(entity: ListeningHistoryEntity) {
        data.listeningHistoryDao.upsert(entity)
    }

    override suspend fun maintainListeningAnalytics() {
        val zone = ZoneId.systemDefault()
        val nowMs = System.currentTimeMillis()
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        data.listeningInsightsMaintenance.rollUpEligibleSessions(
            cutoffEndedAtExclusive =
            ListeningSessionRecordLogic.retentionCutoffEndedAtExclusive(nowMs, zone),
            todayLocalDay = today.toEpochDay(),
        )
    }

    /**
     * Removes [episodeId]'s episode from history: its row and the rows of the episode's other
     * trusted IDs, with their listening sessions and daily totals, so the episode doesn't stay in
     * history through another ID, and the episode's shared like and completion settings, so they
     * can't come back with a later row. An archived episode keeps only its archive, so it stays
     * archived. The returned removal restores all of it unchanged.
     */
    override suspend fun removeHistoryItem(episodeId: String): ListeningHistoryRemoval? {
        val existing = data.listeningHistoryDao.getHistoryItem(episodeId) ?: return null
        val database = BoxLoreDatabase.getDatabase(player.context)
        return database.withTransaction {
            val otherIds = listenerStore.memberIds(episodeId).filter { it != episodeId }
            val others = if (otherIds.isEmpty()) emptyList() else data.listeningHistoryDao.getHistoryItems(otherIds)
            val removedIds = listOf(episodeId) + others.map { it.episodeId }
            val sessions = removedIds.flatMap { data.listeningSessionDao.getSessionsForEpisode(it) }
            val rollups = removedIds.flatMap { data.listeningRollupDao.getRollupsForEpisode(it) }
            val archived = listenerStore.projectedHistory(episodeId, existing)?.isDismissed == true
            val groupState = listenerStore.removeGroupState(episodeId)
            val removal =
                ListeningHistoryRemoval(
                    item = existing.toListeningHistoryItem(),
                    sessions = sessions.map { it.toListeningSessionSnapshot() },
                    rollups = rollups.map { it.toListeningRollupSnapshot() },
                    rows = if (others.isEmpty()) emptyList() else (listOf(existing) + others).map { it.toRowSnapshot() },
                    groupState = groupState?.toSnapshot(),
                )
            for (id in removedIds) {
                data.listeningHistoryDao.delete(id)
                data.listeningInsightsMaintenance.deleteEpisodeAnalytics(id)
            }
            // An archived episode leaves history but stays archived: its rows keep only the archive.
            if (archived) {
                data.listeningHistoryDao.upsertAll((listOf(existing) + others).map { it.archiveOnly() })
                groupState?.let { listenerStore.restoreGroupState(it.archiveOnly()) }
            }
            removal
        }
    }

    /**
     * Puts back what [removeHistoryItem] took away. An episode stored under several IDs gets every
     * row back exactly as it was, with its shared settings; an episode stored under one ID gets its
     * row back as before.
     */
    override suspend fun restoreHistoryRemoval(removal: ListeningHistoryRemoval) {
        val item = removal.item
        val database = BoxLoreDatabase.getDatabase(player.context)
        database.withTransaction {
            if (removal.rows.isEmpty()) {
                data.listeningHistoryDao.upsert(item.toListeningHistoryEntity())
            } else {
                data.listeningHistoryDao.upsertAll(removal.rows.map { it.toListeningHistoryEntity() })
            }
            removal.groupState?.let { listenerStore.restoreGroupState(it.toEntity()) }
            if (removal.sessions.isNotEmpty()) {
                data.listeningSessionDao.upsertSessions(removal.sessions.map { it.toListeningSessionEntity() })
            }
            if (removal.rollups.isNotEmpty()) {
                data.listeningRollupDao.upsertRollups(removal.rollups.map { it.toListeningRollupEntity() })
            }
        }
    }

    /**
     * Deletes all history, its analytics and every episode's shared like and completion settings.
     * Archive decisions stay ([EpisodeListenerStore.archiveOnlyState]): clearing history never
     * brings archived episodes back into the lists.
     */
    override suspend fun clearHistory() {
        val database = BoxLoreDatabase.getDatabase(player.context)
        database.withTransaction {
            val (archiveRows, archiveStates) = listenerStore.archiveOnlyState()
            data.listeningHistoryDao.deleteAll()
            data.listeningInsightsMaintenance.clearAllAnalytics()
            listenerStore.clearGroupStates()
            if (archiveRows.isNotEmpty()) data.listeningHistoryDao.upsertAll(archiveRows)
            archiveStates.forEach { listenerStore.restoreGroupState(it) }
        }
        data.rankingFeedbackRepository.reset()
    }

    /**
     * Marks [episodes] played in one transaction. Each episode's row is its owner's (an episode
     * stored under one ID writes that ID, as before), and the completion reaches the episode's other
     * trusted IDs and its group settings ([EpisodeListenerStore.recordCompletions]). Owners and
     * settings are worked out in batches, so a large show costs a few queries per 500 episodes. An
     * episode already completed, under any of its IDs, keeps its rows and settings as they are,
     * with how and when it was finished.
     */
    override suspend fun markAllEpisodesCompleted(
        episodes: List<Episode>,
        podcastId: String,
        podcastTitle: String,
        podcastImageUrl: String?,
    ) {
        val currentTime = System.currentTimeMillis()
        val database = BoxLoreDatabase.getDatabase(player.context)
        database.withTransaction {
            // Episodes already completed keep their rows untouched (finished by listening stays so),
            // judged across all their IDs: a finish under another ID must not become a marked one.
            val projected = listenerStore.projectedHistoryOf(episodes.map { it.id })
            val toMark = episodes.filterNot { projected[it.id]?.isCompleted == true }
            if (toMark.isEmpty()) return@withTransaction
            val historyIdById = listenerStore.historyIds(toMark.map { it.id })
            val historyIds = toMark.map { historyIdById[it.id] ?: it.id }
            val entitiesToUpsert =
                toMark.mapIndexedNotNull { index, episode ->
                    val historyId = historyIds[index]
                    ListeningHistoryUpsertLogic.buildBulkCompleteEntity(
                        episode = episode,
                        podcastId = podcastId,
                        podcastTitle = podcastTitle,
                        podcastImageUrl = podcastImageUrl,
                        existing = data.listeningHistoryDao.getHistoryItem(historyId),
                        nowMs = currentTime,
                    )?.copy(episodeId = historyId)
                }
            data.listeningHistoryDao.upsertAll(entitiesToUpsert)
            listenerStore.recordCompletions(historyIds, completed = true, nowMs = currentTime)
        }
    }

    private companion object {
        /** Whole-history reads for Listening history follow changes at most this often. */
        const val HISTORY_SETTLE_MS = 1_000L
    }
}

internal fun defaultPlaybackHistoryStore(
    context: Context,
    listeningHistoryDao: ListeningHistoryDao,
    listeningSessionDao: cx.aswin.boxlore.core.database.ListeningSessionDao,
    listeningRollupDao: cx.aswin.boxlore.core.database.ListeningRollupDao,
    listeningInsightsMaintenance: ListeningInsightsMaintenance,
    podcastRepository: cx.aswin.boxlore.core.catalog.PodcastRepository,
    rankingFeedbackRepository: cx.aswin.boxlore.core.ranking.RankingFeedbackRepository,
): PlaybackHistoryStore {
    val playerStateFlow = kotlinx.coroutines.flow.MutableStateFlow(PlayerState())
    val scope =
        kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.Dispatchers.Main + kotlinx.coroutines.SupervisorJob(),
        )
    return PlaybackHistoryStore(
        player =
        PlaybackHistoryPlayerDeps(
            context = context,
            scope = scope,
            playerState = playerStateFlow,
            playerStateFlow = playerStateFlow,
        ),
        data =
        PlaybackHistoryDataDeps(
            listeningHistoryDao = listeningHistoryDao,
            listeningSessionDao = listeningSessionDao,
            listeningRollupDao = listeningRollupDao,
            listeningInsightsMaintenance = listeningInsightsMaintenance,
            podcastRepository = podcastRepository,
            rankingFeedbackRepository = rankingFeedbackRepository,
        ),
    )
}
