package cx.aswin.boxlore.feature.home

import cx.aswin.boxlore.core.playback.UnfinishedEpisode
import cx.aswin.boxlore.core.playback.UnfinishedEpisodeStore
import cx.aswin.boxlore.core.playback.UnfinishedTidyUpAction
import cx.aswin.boxlore.core.playback.UnfinishedTidyUpUndo
import cx.aswin.boxlore.core.prefs.UnfinishedTidyUpSettings
import cx.aswin.boxlore.feature.home.logic.UnfinishedCardLogic
import cx.aswin.boxlore.feature.home.logic.UnfinishedSwipeLogic
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Home's tidy-up of unfinished episodes at the state-holder level: when the episodes are read, when
 * the card shows, what each action writes and undoes, the one-time question and the daily
 * automatic clean-up.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class UnfinishedTidyUpControllerTest {
    private var now = 100L * DAY
    private val store = FakeStore()
    private val settings = FakeSettings()
    private var playing: String? = null
    private var rankRequests = 0
    private val events = mutableListOf<Triple<String, Int, String>>()

    /** Failures the test causes on purpose; any other one fails the test. */
    private val reported = mutableListOf<Throwable>()
    private var expectFailures = false

    private fun TestScope.controller(scope: CoroutineScope = backgroundScope) = UnfinishedTidyUpController(
        scope = scope,
        store = store,
        settings = settings,
        playingEpisodeId = { playing },
        onListeningChanged = { rankRequests++ },
        clock = { now },
        track = { action, count, source -> events += Triple(action, count, source) },
        report = { if (expectFailures) reported += it else throw AssertionError("tidy-up failed", it) },
    )

    @Test
    fun `episodes are read once per ranking pass, never per playback tick`() = runTest(UnconfinedTestDispatcher()) {
        store.idle = idle("a" to 10, "b" to 12, "c" to 20)
        val tidyUp = controller()
        // Home's pipeline runs on every progress save with the same ranking pass.
        repeat(3_600) { tidyUp.onRankingPass(1L) }
        assertEquals(1, store.reads)
        tidyUp.onRankingPass(2L)
        assertEquals(2, store.reads)
    }

    @Test
    fun `the card shows from three idle episodes and hides for two weeks`() = runTest(UnconfinedTestDispatcher()) {
        store.idle = idle("a" to 10, "b" to 12)
        val tidyUp = controller()
        tidyUp.onRankingPass(1L)
        assertFalse(tidyUp.ui.value.showCard)

        store.idle = idle("a" to 10, "b" to 12, "c" to 20)
        tidyUp.onRankingPass(2L)
        assertTrue(tidyUp.ui.value.showCard)
        assertEquals(listOf("c", "b", "a"), tidyUp.ui.value.episodes.map { it.episodeId })

        tidyUp.hideCard()
        advanceUntilIdle()
        assertEquals(now + UnfinishedCardLogic.HIDE_FOR_MS, settings.hiddenUntil.value)
        assertFalse(tidyUp.ui.value.showCard)

        now += UnfinishedCardLogic.HIDE_FOR_MS
        tidyUp.onRankingPass(3L)
        assertTrue(tidyUp.ui.value.showCard)
    }

    @Test
    fun `with the automatic clean-up on, only episodes idle up to 30 days count`() = runTest(UnconfinedTestDispatcher()) {
        store.idle = idle("a" to 10, "b" to 30, "old" to 31)
        val tidyUp = controller()
        tidyUp.onRankingPass(1L)
        assertEquals(3, tidyUp.ui.value.episodes.size)

        settings.markOld.value = true
        assertEquals(listOf("b", "a"), tidyUp.ui.value.episodes.map { it.episodeId })
    }

    @Test
    fun `the first Mark all played asks the question once, and later ones show a snackbar whose Undo puts the episodes back`() = runTest(UnconfinedTestDispatcher()) {
        store.idle = idle("a" to 10, "b" to 12, "c" to 20)
        val tidyUp = controller()
        tidyUp.onRankingPass(1L)

        tidyUp.markAllPlayed(TidyUpSource.CARD)
        advanceUntilIdle()
        assertEquals(listOf(UnfinishedTidyUpAction.MARK_PLAYED to listOf("c", "b", "a")), store.applied)
        assertTrue(tidyUp.ui.value.episodes.isEmpty())
        assertEquals(3, tidyUp.ui.value.question?.count)
        assertNull(tidyUp.ui.value.homeSnack)
        assertEquals(1, rankRequests, "one ranking pass so Daily Mix drops them")

        tidyUp.answerQuestion(turnOn = false)
        advanceUntilIdle()
        assertNull(tidyUp.ui.value.question)
        assertFalse(settings.markOld.value)
        // The first Mark all played keeps its Undo once the question is answered.
        assertEquals(TidyUpMessage.MARKED_ALL to 3, tidyUp.ui.value.homeSnack?.let { it.message to it.count })

        store.idle = idle("d" to 9, "e" to 11, "f" to 13)
        tidyUp.onRankingPass(2L)
        tidyUp.markAllPlayed(TidyUpSource.CARD)
        advanceUntilIdle()
        assertNull(tidyUp.ui.value.question, "never asked again")
        val snack = tidyUp.ui.value.homeSnack!!
        assertEquals(TidyUpMessage.MARKED_ALL, snack.message)
        assertEquals(3, snack.count)

        tidyUp.undo(snack.id)
        advanceUntilIdle()
        assertEquals(listOf(snack.undo), store.undone)
        assertEquals(listOf("f", "e", "d"), tidyUp.ui.value.episodes.map { it.episodeId })
        assertNull(tidyUp.ui.value.homeSnack)
        assertEquals(3, rankRequests)
        assertEquals(listOf("mark_all", "mark_all", "undo"), events.map { it.first })
    }

    @Test
    fun `Turn on in the question switches the clean-up on, and its Undo keeps the question open`() = runTest(UnconfinedTestDispatcher()) {
        store.idle = idle("a" to 10, "b" to 12, "c" to 20)
        val tidyUp = controller()
        tidyUp.onRankingPass(1L)
        tidyUp.markAllPlayed(TidyUpSource.LIST)
        advanceUntilIdle()

        tidyUp.undoFromQuestion()
        advanceUntilIdle()
        assertEquals(1, store.undone.size)
        assertEquals(3, tidyUp.ui.value.episodes.size)
        assertNull(tidyUp.ui.value.question!!.undo, "the result row goes; the question stays")

        tidyUp.answerQuestion(turnOn = true)
        advanceUntilIdle()
        assertTrue(settings.markOld.value)
        assertNull(tidyUp.ui.value.question)
        assertNull(tidyUp.ui.value.homeSnack, "already undone in the sheet: no second Undo")
        assertTrue(Triple("auto_cleanup_on", 0, "question") in events)
    }

    @Test
    fun `a swiped row leaves at once, its Undo waits in the list and moves to Home when the list closes`() = runTest(UnconfinedTestDispatcher()) {
        store.idle = idle("a" to 10, "b" to 12, "c" to 20)
        val tidyUp = controller()
        tidyUp.onRankingPass(1L)
        tidyUp.openList()

        tidyUp.act("b", UnfinishedTidyUpAction.NOT_FOR_ME, bySwipe = true)
        advanceUntilIdle()
        assertEquals(listOf("c", "a"), tidyUp.ui.value.episodes.map { it.episodeId })
        val snack = tidyUp.ui.value.listSnack!!
        assertEquals(TidyUpMessage.ARCHIVED_ONE, snack.message)
        assertNull(tidyUp.ui.value.homeSnack)
        assertEquals(1, settings.swipes.value)
        assertEquals(0, rankRequests, "no ranking while the list is open")

        tidyUp.act("c", UnfinishedTidyUpAction.START_OVER, bySwipe = false)
        advanceUntilIdle()
        assertEquals(1, settings.swipes.value, "menu actions don't count as swipes")

        tidyUp.closeList()
        advanceUntilIdle()
        assertFalse(tidyUp.ui.value.listOpen)
        assertEquals(TidyUpMessage.STARTED_OVER_ONE, tidyUp.ui.value.homeSnack?.message)
        assertNull(tidyUp.ui.value.listSnack)
        assertEquals(1, rankRequests, "one ranking pass once the list closes")
        assertEquals(listOf("swipe_not_for_me", "menu_start_over"), events.map { it.first })
    }

    @Test
    fun `the list closes by itself when its last row goes, and Start all over closes it with a snackbar`() = runTest(UnconfinedTestDispatcher()) {
        store.idle = idle("a" to 10)
        val tidyUp = controller()
        tidyUp.onRankingPass(1L)
        tidyUp.openList()
        tidyUp.act("a", UnfinishedTidyUpAction.MARK_PLAYED, bySwipe = true)
        advanceUntilIdle()
        assertFalse(tidyUp.ui.value.listOpen)
        assertEquals(TidyUpMessage.MARKED_ONE, tidyUp.ui.value.homeSnack?.message)

        store.idle = idle("b" to 10, "c" to 11)
        tidyUp.onRankingPass(2L)
        tidyUp.openList()
        tidyUp.startAllOver()
        advanceUntilIdle()
        assertFalse(tidyUp.ui.value.listOpen)
        assertEquals(UnfinishedTidyUpAction.START_OVER to listOf("c", "b"), store.applied.last())
        assertEquals(TidyUpMessage.STARTED_OVER_ALL, tidyUp.ui.value.homeSnack?.message)
        assertNull(tidyUp.ui.value.question, "only Mark all played asks")
    }

    @Test
    fun `the automatic clean-up runs only when on, at most once a day, and never on the playing episode`() = runTest(UnconfinedTestDispatcher()) {
        store.idle = idle("old" to 40, "playing" to 45, "recent" to 10)
        playing = "playing"
        val tidyUp = controller()

        tidyUp.onHomeStarted()
        advanceUntilIdle()
        assertTrue(store.applied.isEmpty(), "off by default")

        settings.markOld.value = true
        tidyUp.onHomeStarted()
        advanceUntilIdle()
        assertEquals(listOf(UnfinishedTidyUpAction.MARK_PLAYED to listOf("old")), store.applied)
        assertEquals(1, rankRequests, "one ranking pass so Daily Mix drops them")
        val snack = tidyUp.ui.value.homeSnack!!
        assertEquals(TidyUpMessage.AUTO_MARKED, snack.message)
        assertEquals(1, snack.count)
        assertEquals(listOf("recent"), tidyUp.ui.value.episodes.map { it.episodeId })

        // Later the same day: no second run, even with a new old episode.
        store.idle = store.idle + idle("older" to 50)
        now += 23 * HOUR
        tidyUp.onHomeStarted()
        advanceUntilIdle()
        assertEquals(1, store.applied.size)

        now += 2 * HOUR
        tidyUp.onHomeStarted()
        advanceUntilIdle()
        assertEquals(UnfinishedTidyUpAction.MARK_PLAYED to listOf("older"), store.applied.last())
        assertEquals(listOf("auto_cleanup_ran", "auto_cleanup_ran"), events.map { it.first })
    }

    @Test
    fun `a failed write brings its row back, a failed Undo is offered again, and a failed question read keeps the snackbar`() = runTest(UnconfinedTestDispatcher()) {
        store.idle = idle("a" to 10, "b" to 12, "c" to 20)
        expectFailures = true
        val tidyUp = controller()
        tidyUp.onRankingPass(1L)
        tidyUp.openList()

        store.failWrites = 1
        tidyUp.act("a", UnfinishedTidyUpAction.NOT_FOR_ME, bySwipe = true)
        advanceUntilIdle()
        assertEquals(listOf("c", "b", "a"), tidyUp.ui.value.episodes.map { it.episodeId })
        assertNull(tidyUp.ui.value.listSnack)

        tidyUp.act("a", UnfinishedTidyUpAction.NOT_FOR_ME, bySwipe = true)
        advanceUntilIdle()
        val snack = tidyUp.ui.value.listSnack!!
        store.failUndos = 1
        tidyUp.undo(snack.id)
        advanceUntilIdle()
        val again = tidyUp.ui.value.listSnack!!
        assertTrue(again.id != snack.id && again.undo == snack.undo, "the same Undo, on a new snackbar")
        tidyUp.undo(again.id)
        advanceUntilIdle()
        assertNull(tidyUp.ui.value.listSnack)
        assertEquals(listOf("c", "b", "a"), tidyUp.ui.value.episodes.map { it.episodeId })

        settings.failClaim = true
        tidyUp.markAllPlayed(TidyUpSource.LIST)
        advanceUntilIdle()
        assertNull(tidyUp.ui.value.question)
        assertEquals(TidyUpMessage.MARKED_ALL to 3, tidyUp.ui.value.homeSnack?.let { it.message to it.count })
        assertEquals(3, reported.size)
    }

    @Test
    fun `a question Undo that fails after the question closed moves to a snackbar`() = runTest(UnconfinedTestDispatcher()) {
        store.idle = idle("a" to 10, "b" to 12, "c" to 20)
        expectFailures = true
        val tidyUp = controller()
        tidyUp.onRankingPass(1L)
        tidyUp.markAllPlayed(TidyUpSource.CARD)
        advanceUntilIdle()
        val undo = tidyUp.ui.value.question!!.undo

        store.undoGate = CompletableDeferred()
        store.failUndos = 1
        tidyUp.undoFromQuestion()
        tidyUp.answerQuestion(turnOn = false)
        store.undoGate!!.complete(Unit)
        advanceUntilIdle()

        assertNull(tidyUp.ui.value.question)
        assertEquals(undo, tidyUp.ui.value.homeSnack?.undo)
        assertEquals(1, reported.size)
    }

    @Test
    fun `every write names the player's episode, so the store can skip it`() = runTest(UnconfinedTestDispatcher()) {
        store.idle = idle("a" to 10, "b" to 12, "c" to 20)
        val tidyUp = controller()
        tidyUp.onRankingPass(1L)
        // The listener starts "b" from Daily Mix; no ranking pass follows.
        playing = "b"
        tidyUp.markAllPlayed(TidyUpSource.CARD)
        advanceUntilIdle()
        assertEquals(listOf("b"), store.excludedOnApply.single().toList())
        assertEquals(UnfinishedTidyUpAction.MARK_PLAYED to listOf("c", "a"), store.applied.single())
        assertEquals(2, tidyUp.ui.value.question?.count)
    }

    @Test
    fun `the clean-up spares the episode the last session restores and episodes whose clean-up was undone`() = runTest(UnconfinedTestDispatcher()) {
        store.idle = idle("restored" to 35, "old" to 40, "older" to 45)
        store.lastSession = "restored"
        settings.markOld.value = true
        val tidyUp = controller()

        tidyUp.onHomeStarted()
        advanceUntilIdle()
        assertEquals(listOf(UnfinishedTidyUpAction.MARK_PLAYED to listOf("older", "old")), store.applied)
        assertTrue("restored" in store.excludedOnApply.single())

        // Undo keeps their place in time and the next daily runs leave them alone.
        tidyUp.undo(tidyUp.ui.value.homeSnack!!.id)
        advanceUntilIdle()
        assertEquals(setOf("older", "old"), settings.kept.value.keys)
        now += DAY
        tidyUp.onHomeStarted()
        advanceUntilIdle()
        assertEquals(1, store.applied.size, "nothing new to mark")

        // "old" is played again (and left idle once more): it is no longer kept.
        store.idle = store.idle.map { if (it.episodeId == "old") it.copy(lastPlayedAt = now - 31 * DAY) else it }
        now += DAY
        tidyUp.onHomeStarted()
        advanceUntilIdle()
        assertEquals(UnfinishedTidyUpAction.MARK_PLAYED to listOf("old"), store.applied.last())
        assertEquals(setOf("older"), settings.kept.value.keys)
    }

    @Test
    fun `a read queued before a row action never brings the row back, and Undo returns only what it put back`() = runTest(UnconfinedTestDispatcher()) {
        store.idle = idle("a" to 10, "b" to 12, "c" to 20)
        val tidyUp = controller()
        tidyUp.onRankingPass(1L)
        tidyUp.openList()

        // A ranking pass reads while the listener swipes "b": the read sees the row before its write.
        store.readGate = CompletableDeferred()
        tidyUp.onRankingPass(2L)
        tidyUp.act("b", UnfinishedTidyUpAction.MARK_PLAYED, bySwipe = true)
        store.readGate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("c", "a"), tidyUp.ui.value.episodes.map { it.episodeId })
        assertEquals(UnfinishedTidyUpAction.MARK_PLAYED to listOf("b"), store.applied.single())

        // Mark all played, then "c" is played before Undo: only "a" returns.
        store.readGate = null
        tidyUp.markAllPlayed(TidyUpSource.LIST)
        advanceUntilIdle()
        tidyUp.answerQuestion(turnOn = false)
        store.playedSince += "c"
        tidyUp.undo(tidyUp.ui.value.homeSnack!!.id)
        advanceUntilIdle()
        assertEquals(listOf("a"), tidyUp.ui.value.episodes.map { it.episodeId })
        assertEquals(Triple("undo", 1, "list"), events.last())
    }

    @Test
    fun `card, hint and swipe rules`() {
        assertFalse(UnfinishedCardLogic.showsCard(episodeCount = 2, hiddenUntilMs = 0L, nowMs = 10L))
        assertTrue(UnfinishedCardLogic.showsCard(episodeCount = 3, hiddenUntilMs = 0L, nowMs = 10L))
        assertFalse(UnfinishedCardLogic.showsCard(episodeCount = 3, hiddenUntilMs = 11L, nowMs = 10L))
        assertTrue(UnfinishedCardLogic.showsCard(episodeCount = 3, hiddenUntilMs = 10L, nowMs = 10L))
        assertTrue(UnfinishedCardLogic.showsSwipeHint(2))
        assertFalse(UnfinishedCardLogic.showsSwipeHint(3))
        // Let go before 40% of the row and it springs back; past it, right is played and left archives.
        assertNull(UnfinishedSwipeLogic.actionFor(offsetPx = 39f, widthPx = 100f))
        assertEquals(UnfinishedTidyUpAction.MARK_PLAYED, UnfinishedSwipeLogic.actionFor(offsetPx = 40f, widthPx = 100f))
        assertEquals(UnfinishedTidyUpAction.NOT_FOR_ME, UnfinishedSwipeLogic.actionFor(offsetPx = -60f, widthPx = 100f))
        assertNull(UnfinishedSwipeLogic.actionFor(offsetPx = 50f, widthPx = 0f))
    }

    private fun idle(vararg ages: Pair<String, Int>): List<UnfinishedEpisode> = ages.map { (id, days) ->
        UnfinishedEpisode(id, "show", "Episode $id", "Show", null, null, progressMs = 60_000L, durationMs = 600_000L, lastPlayedAt = now - days * DAY)
    }.sortedBy { it.lastPlayedAt }

    private class FakeStore : UnfinishedEpisodeStore {
        var idle: List<UnfinishedEpisode> = emptyList()
        var reads = 0
        var lastSession: String? = null
        val applied = mutableListOf<Pair<UnfinishedTidyUpAction, List<String>>>()
        val excludedOnApply = mutableListOf<Collection<String>>()
        val undone = mutableListOf<UnfinishedTidyUpUndo>()

        /** Episodes played since their tidy-up, which Undo leaves alone. */
        val playedSince = mutableSetOf<String>()

        /** When set, a read waits for it, as a slow database read would. */
        var readGate: CompletableDeferred<Unit>? = null

        /** How many of the next writes and undos fail before changing anything. */
        var failWrites = 0
        var failUndos = 0

        /** When set, an undo waits for it before it runs (or fails). */
        var undoGate: CompletableDeferred<Unit>? = null

        override suspend fun idleUnfinished(nowMs: Long, excludedEpisodeIds: Collection<String>): List<UnfinishedEpisode> {
            reads++
            val read = idle.filter { it.episodeId !in excludedEpisodeIds }.sortedBy { it.lastPlayedAt }
            readGate?.await()
            return read
        }

        override suspend fun lastSessionEpisodeId(): String? = lastSession

        override suspend fun apply(
            action: UnfinishedTidyUpAction,
            episodes: List<UnfinishedEpisode>,
            nowMs: Long,
            excludedEpisodeIds: Collection<String>,
        ): UnfinishedTidyUpUndo {
            if (failWrites > 0) {
                failWrites--
                throw java.io.IOException("write failed")
            }
            excludedOnApply += excludedEpisodeIds
            val changed = episodes.filter { it.episodeId !in excludedEpisodeIds }
            applied += action to changed.map { it.episodeId }
            idle = idle.filterNot { episode -> changed.any { it.episodeId == episode.episodeId } }
            return UnfinishedTidyUpUndo(action, changed)
        }

        override suspend fun undo(undo: UnfinishedTidyUpUndo, nowMs: Long): List<UnfinishedEpisode> {
            undoGate?.await()
            if (failUndos > 0) {
                failUndos--
                throw java.io.IOException("undo failed")
            }
            undone += undo
            val back = undo.episodes.filter { it.episodeId !in playedSince }.map { it.copy(lastPlayedAt = it.lastPlayedAt + 2) }
            idle = idle + back
            return back
        }
    }

    private class FakeSettings : UnfinishedTidyUpSettings {
        val markOld = MutableStateFlow(false)
        val hiddenUntil = MutableStateFlow(0L)
        val swipes = MutableStateFlow(0)
        private var asked = false
        private var lastRun = 0L
        val kept = MutableStateFlow<Map<String, Long>>(emptyMap())

        override val markOldEpisodesPlayedStream = markOld
        override suspend fun setMarkOldEpisodesPlayed(enabled: Boolean) {
            markOld.value = enabled
        }

        override val cardHiddenUntilStream = hiddenUntil
        override suspend fun hideCardUntil(untilMs: Long) {
            hiddenUntil.value = untilMs
        }

        override val swipeCountStream = swipes
        override suspend fun countSwipe() {
            swipes.value++
        }

        var failClaim = false

        override suspend fun claimQuestion(): Boolean {
            if (failClaim) throw java.io.IOException("preferences unreadable")
            return !asked.also { asked = true }
        }

        override suspend fun claimAutoCleanupRun(nowMs: Long, isDue: (lastRunMs: Long) -> Boolean): Boolean {
            if (!isDue(lastRun)) return false
            lastRun = nowMs
            return true
        }

        override val autoCleanupKeptStream = kept
        override suspend fun keepFromAutoCleanup(episodes: Map<String, Long>) {
            kept.value = kept.value + episodes
        }

        override suspend fun forgetKeptFromAutoCleanup(episodeIds: Set<String>) {
            kept.value = kept.value - episodeIds
        }
    }

    private companion object {
        const val HOUR = 60L * 60L * 1_000L
        const val DAY = 24L * HOUR
    }
}
