package cx.aswin.boxlore.core.catalog.sync

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import cx.aswin.boxlore.core.catalog.sync.SyncIdentityFixtures.DaoQueueSyncPort
import cx.aswin.boxlore.core.catalog.sync.SyncIdentityFixtures.FakePlayback
import cx.aswin.boxlore.core.catalog.sync.SyncIdentityFixtures.history
import cx.aswin.boxlore.core.database.BoxLoreDatabase
import cx.aswin.boxlore.core.database.countsAsListening
import cx.aswin.boxlore.core.database.episodeListenerStore
import cx.aswin.boxlore.core.network.model.ListeningHistorySyncDto
import cx.aswin.boxlore.core.prefs.BoxcastPrefs
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
 * An episode marked played without listening (from the player, or in bulk such as Mark all played)
 * stays a mark through cloud sync: the push says how it was completed, and a pulled mark never
 * counts as listening on this device. A server that doesn't store the kind changes nothing here.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class QuietCompletionCloudSyncTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private lateinit var database: BoxLoreDatabase
    private lateinit var prefs: BoxcastPrefs
    private lateinit var server: FakeSyncServer
    private lateinit var coordinator: UserSyncCoordinator
    private lateinit var resolver: HistorySyncResolver
    private val dao get() = database.listeningHistoryDao()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences(BoxcastPrefs.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        prefs = BoxcastPrefs(context)
        database = SyncIdentityFixtures.directDatabase(context)
        server = FakeSyncServer()
        val playback = FakePlayback()
        val identity = SyncEpisodeIdentity(database)
        val queuePort = DaoQueueSyncPort(database)
        resolver = HistorySyncResolver(listeningHistoryDao = dao, activePlaybackSyncPort = playback, episodeIds = { database.episodeListenerStore().memberIds(it) })
        coordinator = UserSyncCoordinator(
            boxLoreApi = SyncIdentityFixtures.api(server),
            publicKey = "key",
            authUserIdProvider = { "user" },
            tokenProvider = { "token" },
            podcastDao = database.podcastDao(),
            listeningHistoryDao = dao,
            queueSyncPort = queuePort,
            subscriptionSyncResolver = SubscriptionSyncResolver(podcastDao = database.podcastDao()),
            historySyncResolver = resolver,
            queueSyncResolver = QueueSyncResolver(queuePort, database, playback, podcastRepository = null, episodeIdentity = identity),
            boxcastPrefs = prefs,
            activePlaybackSyncPort = playback,
            ioDispatcher = dispatcher,
            episodeIdentityDao = database.episodeIdentityDao(),
            episodeIdentity = identity,
        )
        prefs.setLastSyncedUserId("user")
        prefs.setLastSyncTimestamp(500L)
        prefs.setSyncMetadataVersion(UserSyncCoordinator.IDENTITY_SYNC_METADATA_VERSION)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun aMarkIsPushedWithHowItWasCompletedAndAListenSaysItIsOne() = runTest(dispatcher) {
        dao.upsert(history("bulk", progress = 20_000L, playedAt = 2_000L).copy(isCompleted = true, isBulkCompletion = true))
        dao.upsert(history("manual", playedAt = 2_000L).copy(isCompleted = true, isManualCompletion = true))
        dao.upsert(history("heard", playedAt = 2_000L).copy(isCompleted = true))

        assertTrue(coordinator.syncNow() is SyncResult.Success)

        val pushed = server.pushes.single().history.associateBy { it.episodeId }
        assertEquals(false to true, pushed.getValue("bulk").let { it.isManualCompletion to it.isBulkCompletion })
        assertEquals(true to false, pushed.getValue("manual").let { it.isManualCompletion to it.isBulkCompletion })
        // A listen to the end sends both as false, so the cloud's earlier mark doesn't stay on it.
        assertEquals(false to false, pushed.getValue("heard").let { it.isManualCompletion to it.isBulkCompletion })
        assertEquals(true, server.history.getValue("bulk").isBulkCompletion)
    }

    @Test
    fun aPulledMarkNeverCountsAsListening() = runTest(dispatcher) {
        // New to this device, and a newer mark over an episode this device had started.
        dao.upsert(history("started", progress = 20_000L, playedAt = 1_000L, dirty = false))
        resolver.resolveHistoryItem(remote("new", playedAt = 2_000L, completed = true, bulk = true), syncedAt = 5_000L)
        resolver.resolveHistoryItem(remote("started", playedAt = 2_000L, completed = true, manual = true), syncedAt = 5_000L)

        val new = dao.getHistoryItem("new")!!
        val started = dao.getHistoryItem("started")!!
        assertTrue(new.isCompleted && new.isBulkCompletion)
        assertTrue(started.isCompleted && started.isManualCompletion)
        assertFalse(new.countsAsListening)
        assertFalse(started.countsAsListening)

        // A newer listen to the end on another device makes it an ordinary completion.
        resolver.resolveHistoryItem(remote("new", playedAt = 3_000L, completed = true, bulk = false), syncedAt = 6_000L)
        assertTrue(dao.getHistoryItem("new")!!.countsAsListening)
    }

    @Test
    fun aServerWithoutTheKindKeepsThisDevicesMarkUntilTheEpisodeIsReopened() = runTest(dispatcher) {
        dao.upsert(history("ep", playedAt = 1_000L, dirty = false).copy(isCompleted = true, isBulkCompletion = true))

        // Newer completed copy from a server that doesn't store the kind: this device's mark stays.
        resolver.resolveHistoryItem(remote("ep", playedAt = 2_000L, completed = true), syncedAt = 5_000L)
        assertTrue(dao.getHistoryItem("ep")!!.isBulkCompletion)

        // Reopened on another device: no longer completed, so no longer a mark.
        resolver.resolveHistoryItem(remote("ep", playedAt = 3_000L, completed = false, progress = 9_000L), syncedAt = 6_000L)
        val row = dao.getHistoryItem("ep")!!
        assertFalse(row.isCompleted || row.isBulkCompletion || row.isManualCompletion)
        assertTrue(row.countsAsListening)
    }

    private fun remote(
        id: String,
        playedAt: Long,
        completed: Boolean,
        progress: Long = 0L,
        manual: Boolean? = null,
        bulk: Boolean? = null,
    ) = ListeningHistorySyncDto(
        episodeId = id,
        podcastId = SyncIdentityFixtures.SHOW,
        episodeTitle = "Cloud $id",
        progressMs = progress,
        durationMs = 60_000L,
        isCompleted = completed,
        lastPlayedAt = playedAt,
        updatedAt = playedAt + 1L,
        isManualCompletion = manual ?: bulk?.let { false },
        isBulkCompletion = bulk ?: manual?.let { false },
    )
}
