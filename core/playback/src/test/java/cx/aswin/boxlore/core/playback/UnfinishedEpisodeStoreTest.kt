package cx.aswin.boxlore.core.playback

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import cx.aswin.boxlore.core.database.BoxLoreDatabase
import cx.aswin.boxlore.core.database.ListeningHistoryEntity
import cx.aswin.boxlore.core.database.dismissedAtValue
import cx.aswin.boxlore.core.database.episodeListenerStore
import cx.aswin.boxlore.core.database.isDismissed
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Home's tidy-up of unfinished episodes on Room: which episodes count, across an episode's IDs, and
 * what Played, Not for me and Start over write, each with its Undo.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UnfinishedEpisodeStoreTest {
    private lateinit var context: Context
    private lateinit var database: BoxLoreDatabase
    private val testDispatcher = UnconfinedTestDispatcher()
    private val dao get() = database.listeningHistoryDao()
    private val store get() = RoomUnfinishedEpisodeStore(database)

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = EpisodeAliasFixtures.directDatabase(context)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun idleEpisodesAreStartedUnfinishedUnarchivedAWeekOldOldestFirstAndNeverThePlayingOne() = runTest(testDispatcher) {
        dao.upsertAll(
            listOf(
                started("mid", daysAgo = 10),
                started("old", daysAgo = 40),
                started("fresh", daysAgo = 6),
                started("playing", daysAgo = 15),
                EpisodeAliasFixtures.history("done", completed = true, playedAt = NOW - 20 * DAY),
                started("archived", daysAgo = 20).copy(dismissedAt = dismissedAtValue(dismissed = true, at = NOW - DAY)),
                EpisodeAliasFixtures.history("untouched", playedAt = NOW - 20 * DAY),
            ),
        )

        assertEquals(listOf("old", "mid"), store.idleUnfinished(NOW, listOf("playing")).map { it.episodeId })
        assertEquals(listOf("old", "playing", "mid"), store.idleUnfinished(NOW, emptyList()).map { it.episodeId })
    }

    @Test
    fun anEpisodeStoredUnderTwoIdsCountsOnceByItsLatestPlayAndIsSkippedWhileEitherIdPlays() = runTest(testDispatcher) {
        EpisodeAliasFixtures.twoIds(database)
        // Played yesterday under its other ID: not idle, though the owner's own row is old.
        dao.upsertAll(listOf(started("A", daysAgo = 20), started("B", daysAgo = 1, progress = 900_000L)))
        assertTrue(store.idleUnfinished(NOW, emptyList()).isEmpty())

        dao.upsert(started("B", daysAgo = 12, progress = 900_000L))
        val idle = store.idleUnfinished(NOW, emptyList())
        assertEquals(1, idle.size)
        assertEquals(900_000L, idle.single().progressMs)
        assertTrue(store.idleUnfinished(NOW, listOf("B")).isEmpty())
    }

    @Test
    fun markingPlayedIsQuietKeepsProgressAndPlaceAndUndoBringsItBack() = runTest(testDispatcher) {
        dao.upsertAll(listOf(started("half", daysAgo = 10), started("other", daysAgo = 9)))
        val history = historyStore()
        val before = dao.getHistoryItem("half")!!
        assertTrue("half" in history.getHistoryForRecommendations(15).map { it.episodeId })

        val undo = store.apply(UnfinishedTidyUpAction.MARK_PLAYED, store.idleUnfinished(NOW, emptyList()).filter { it.episodeId == "half" }, NOW, emptyList())

        val marked = dao.getHistoryItem("half")!!
        assertTrue(marked.isCompleted && marked.isBulkCompletion && marked.isDirty)
        assertEquals(before.progressMs, marked.progressMs)
        // One millisecond on: it wins in sync but keeps its place in time.
        assertEquals(before.lastPlayedAt + 1, marked.lastPlayedAt)
        assertEquals(null, marked.finishedAt)
        assertFalse("half" in history.resumeSessions.first().map { it.episodeId })
        assertTrue("half" in completedIdsNow())
        assertFalse("half" in history.getHistoryForRecommendations(15).map { it.episodeId })
        assertEquals(listOf("other"), store.idleUnfinished(NOW, emptyList()).map { it.episodeId })

        store.undo(undo, NOW + 1)

        val restored = dao.getHistoryItem("half")!!
        assertFalse(restored.isCompleted || restored.isBulkCompletion)
        assertEquals(before.progressMs, restored.progressMs)
        assertEquals(before.lastPlayedAt + 2, restored.lastPlayedAt)
        assertTrue("half" in history.resumeSessions.first().map { it.episodeId })
        assertFalse("half" in completedIdsNow())
        assertEquals(listOf("half", "other"), store.idleUnfinished(NOW, emptyList()).map { it.episodeId })
    }

    @Test
    fun markingPlayedReachesEveryIdOfAnEpisodeAndUndoClearsItEverywhere() = runTest(testDispatcher) {
        EpisodeAliasFixtures.twoIds(database)
        dao.upsertAll(listOf(started("A", daysAgo = 12), started("B", daysAgo = 20)))
        val listeners = database.episodeListenerStore()

        val undo = store.apply(UnfinishedTidyUpAction.MARK_PLAYED, store.idleUnfinished(NOW, emptyList()), NOW, emptyList())

        assertEquals(1, undo.episodes.size)
        assertTrue(listeners.projectedHistoryOf(listOf("B")).getValue("B").isCompleted)
        assertTrue(dao.getHistoryItem("B")!!.isCompleted)

        store.undo(undo, NOW + 1)

        assertFalse(listeners.projectedHistoryOf(listOf("A", "B")).values.any { it.isCompleted })
        assertEquals(1, store.idleUnfinished(NOW + 2, emptyList()).size)
    }

    @Test
    fun notForMeArchivesStopsSeedingRecommendationsAndUndoBringsItBack() = runTest(testDispatcher) {
        dao.upsertAll(listOf(started("dull", daysAgo = 10), started("kept", daysAgo = 9)))
        val history = historyStore()

        val undo = store.apply(UnfinishedTidyUpAction.NOT_FOR_ME, store.idleUnfinished(NOW, emptyList()).filter { it.episodeId == "dull" }, NOW, emptyList())

        // Read directly: a shared flow would keep a background reader on the database during the writes.
        assertTrue("dull" in database.episodeListenerStore().dismissedIds())
        assertEquals(listOf("kept"), history.getHistoryForRecommendations(15).map { it.episodeId })
        assertEquals(listOf("kept"), store.idleUnfinished(NOW, emptyList()).map { it.episodeId })
        // Progress and completion stay: an archived episode never counts as listened.
        assertEquals(600_000L, dao.getHistoryItem("dull")!!.progressMs)

        store.undo(undo, NOW + 1)

        assertFalse("dull" in database.episodeListenerStore().dismissedIds())
        assertEquals(setOf("dull", "kept"), history.getHistoryForRecommendations(15).map { it.episodeId }.toSet())
    }

    @Test
    fun startOverForgetsThePlaceAndUndoPutsItBack() = runTest(testDispatcher) {
        dao.upsert(started("long", daysAgo = 14, progress = 1_200_000L))
        val history = historyStore()

        val undo = store.apply(UnfinishedTidyUpAction.START_OVER, store.idleUnfinished(NOW, emptyList()), NOW, emptyList())

        val reset = dao.getHistoryItem("long")!!
        assertEquals(0L, reset.progressMs)
        assertFalse(reset.isCompleted)
        assertTrue(history.resumeSessions.first().isEmpty())
        assertTrue(store.idleUnfinished(NOW, emptyList()).isEmpty())

        store.undo(undo, NOW + 1)

        assertEquals(1_200_000L, dao.getHistoryItem("long")!!.progressMs)
        assertEquals(listOf("long"), history.resumeSessions.first().map { it.episodeId })

        // Started over again and then saved at 0 by a play: that newer save stays through Undo.
        val again = store.apply(UnfinishedTidyUpAction.START_OVER, store.idleUnfinished(NOW, emptyList()), NOW + 2, emptyList())
        assertEquals(listOf("long"), again.episodes.map { it.episodeId })
        dao.updateProgress("long", progressMs = 0L, durationMs = 3_600_000L, lastPlayedAt = NOW + 3)
        assertTrue(store.undo(again, NOW + 4).isEmpty())
        assertEquals(0L, dao.getHistoryItem("long")!!.progressMs)
    }

    @Test
    fun anEpisodePlayedSinceIsLeftAsItIsByTheTidyUpAndByUndo() = runTest(testDispatcher) {
        dao.upsertAll(listOf(started("a", daysAgo = 10), started("b", daysAgo = 11)))
        val listed = store.idleUnfinished(NOW, emptyList())
        // "b" was finished on another screen after the list was read.
        dao.upsert(dao.getHistoryItem("b")!!.copy(isCompleted = true, lastPlayedAt = NOW))

        val undo = store.apply(UnfinishedTidyUpAction.MARK_PLAYED, listed, NOW, emptyList())
        assertEquals(listOf("a"), undo.episodes.map { it.episodeId })
        assertFalse(dao.getHistoryItem("b")!!.isBulkCompletion)

        // "a" is played again before Undo: the newer play stays, and nothing is reported put back.
        val playedAgain = dao.getHistoryItem("a")!!.copy(isCompleted = false, isBulkCompletion = false, progressMs = 700_000L, lastPlayedAt = NOW + 5)
        dao.upsert(playedAgain)
        assertTrue(store.undo(undo, NOW + 6).isEmpty())
        assertEquals(playedAgain, dao.getHistoryItem("a"))
    }

    @Test
    fun aTidyUpSkipsAnEpisodePlayedSinceTheListWasReadOrLoadedInThePlayerUnderAnyId() = runTest(testDispatcher) {
        // Regression: Mark all played acted on the card's cached list, so an episode started from
        // Daily Mix since (or pulled from another device) was marked played while it was loaded.
        EpisodeAliasFixtures.twoIds(database)
        dao.upsertAll(listOf(started("A", daysAgo = 12), started("resumed", daysAgo = 10), started("idle", daysAgo = 9)))
        val listed = store.idleUnfinished(NOW, emptyList())
        assertEquals(listOf("A", "resumed", "idle"), listed.map { it.episodeId })
        dao.upsert(started("resumed", daysAgo = 0))

        // "B" is the episode in the player: the same episode as "A".
        for (action in UnfinishedTidyUpAction.entries) {
            val undo = store.apply(action, listed, NOW, excludedEpisodeIds = listOf("B"))
            assertEquals(action.name, listOf("idle"), undo.episodes.map { it.episodeId })
            store.undo(undo, NOW + 1)
        }
        val untouched = listOf("A", "resumed").map { dao.getHistoryItem(it)!! }
        assertTrue(untouched.none { it.isCompleted || it.isDismissed || it.progressMs == 0L })
    }

    @Test
    fun theLastSessionIsTheMostRecentlyPlayedUnfinishedEpisode() = runTest(testDispatcher) {
        dao.upsertAll(listOf(started("older", daysAgo = 40), started("latest", daysAgo = 35), EpisodeAliasFixtures.history("done", completed = true, playedAt = NOW)))
        assertEquals("latest", store.lastSessionEpisodeId())
    }

    private fun historyStore() = EpisodeAliasFixtures.historyStore(context, database, TestScope(testDispatcher))

    /**
     * The completed IDs as a new reader sees them, from a new store each time. One store shares a
     * single read between its readers, and the value of an earlier read can still be held (its stop
     * runs on another thread) when the next reader starts, so it would show the state before a write.
     */
    private suspend fun completedIdsNow(): Set<String> = historyStore().completedEpisodeIds.first()

    private fun started(id: String, daysAgo: Long, progress: Long = 600_000L): ListeningHistoryEntity =
        EpisodeAliasFixtures.history(id, progress = progress, playedAt = NOW - daysAgo * DAY, dirty = false).copy(firstPlayedAt = NOW - daysAgo * DAY)

    private companion object {
        const val DAY = 24L * 60L * 60L * 1_000L
        const val NOW = 400L * DAY
    }
}
