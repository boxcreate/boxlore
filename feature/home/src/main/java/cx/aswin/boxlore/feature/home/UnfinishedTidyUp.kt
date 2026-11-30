package cx.aswin.boxlore.feature.home

import androidx.compose.runtime.Immutable
import cx.aswin.boxlore.core.analytics.ErrorReporter
import cx.aswin.boxlore.core.analytics.TidyUpAnalyticsTracks
import cx.aswin.boxlore.core.playback.UnfinishedEpisode
import cx.aswin.boxlore.core.playback.UnfinishedEpisodeRules
import cx.aswin.boxlore.core.playback.UnfinishedEpisodeStore
import cx.aswin.boxlore.core.playback.UnfinishedTidyUpAction
import cx.aswin.boxlore.core.playback.UnfinishedTidyUpUndo
import cx.aswin.boxlore.core.prefs.UnfinishedTidyUpSettings
import cx.aswin.boxlore.feature.home.logic.HomeTidyUpRefreshGate
import cx.aswin.boxlore.feature.home.logic.UnfinishedCardLogic
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What a tidy-up snackbar says. */
internal enum class TidyUpMessage { MARKED_ALL, STARTED_OVER_ALL, MARKED_ONE, ARCHIVED_ONE, STARTED_OVER_ONE, AUTO_MARKED }

/** Where a tidy-up started, for analytics. */
internal enum class TidyUpSource(val wire: String) { CARD("card"), LIST("list"), QUESTION("question"), AUTO("auto") }

/**
 * A snackbar with Undo for one tidy-up; [undo] is what Undo puts back. [brief] snackbars show for a
 * shorter time because the automatic clean-up question follows them.
 */
@Immutable
internal data class TidyUpSnack(val id: Long, val message: TidyUpMessage, val count: Int, val undo: UnfinishedTidyUpUndo, val brief: Boolean = false)

/** The one-time automatic clean-up question, shown once the first Mark all played's snackbar has gone. */
@Immutable
internal data class TidyUpQuestion(val id: Long)

/** Home's tidy-up of unfinished episodes as the card, the list and the question show it. */
@Immutable
internal data class UnfinishedTidyUpUi(
    /** The episodes the card and list count, oldest first. */
    val episodes: List<UnfinishedEpisode> = emptyList(),
    val totalRemainingMs: Long = 0L,
    val showCard: Boolean = false,
    val listOpen: Boolean = false,
    val showSwipeHint: Boolean = false,
    /** A snackbar for Home; one raised while the list is open waits in [listSnack]. */
    val homeSnack: TidyUpSnack? = null,
    val listSnack: TidyUpSnack? = null,
    val question: TidyUpQuestion? = null,
)

/**
 * Owns Home's tidy-up of unfinished episodes: the card, the list, their undo and the automatic
 * clean-up. It lives as long as Home's ViewModel, so the list, its pending Undo and the question
 * survive rotation, folding and resizing.
 *
 * Reads are cheap but not free, so the episodes are read again only on a Home ranking pass
 * ([onRankingPass]), never per playback tick; actions update the list in memory. Store reads and
 * writes run one at a time, in order, and a read never brings back a row whose write is still
 * waiting ([pending]). After a bulk action, or when the list closes after changes,
 * [onListeningChanged] asks Home for one ranking pass so Daily Mix drops the episodes.
 */
@Suppress("TooManyFunctions", "LongParameterList")
internal class UnfinishedTidyUpController(
    private val scope: CoroutineScope,
    private val store: UnfinishedEpisodeStore,
    private val settings: UnfinishedTidyUpSettings,
    private val playingEpisodeId: () -> String?,
    private val onListeningChanged: () -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
    private val track: (action: String, episodeCount: Int, source: String) -> Unit = TidyUpAnalyticsTracks::trackUnfinishedTidyUp,
    private val report: (Throwable) -> Unit = { ErrorReporter.report(it, "Unfinished episodes tidy-up failed") },
) {
    private data class State(
        val idle: List<UnfinishedEpisode> = emptyList(),
        /** When [idle] was last read; a new read re-checks the card's hide time even if nothing else changed. */
        val readAtMs: Long = 0L,
        val listOpen: Boolean = false,
        val listChanged: Boolean = false,
        val homeSnack: TidyUpSnack? = null,
        val listSnack: TidyUpSnack? = null,
        val question: TidyUpQuestion? = null,
        /** The snackbar whose quiet end opens the question; Undo on it leaves the question for next time. */
        val questionAfterSnack: Long? = null,
    )

    private val state = MutableStateFlow(State())
    private val gate = HomeTidyUpRefreshGate()
    private val mutex = Mutex()
    private val ids = AtomicLong(0L)

    /** Episodes taken off the list whose write hasn't run yet; a read in between leaves them out. */
    private val pending: MutableSet<String> = java.util.Collections.synchronizedSet(HashSet())

    val ui: StateFlow<UnfinishedTidyUpUi> =
        combine(state, settings.markOldEpisodesPlayedStream, settings.cardHiddenUntilStream, settings.swipeCountStream) { s, autoOn, hiddenUntil, swipes ->
            val now = clock()
            val counted = UnfinishedEpisodeRules.counted(s.idle, now, autoOn)
            UnfinishedTidyUpUi(
                episodes = counted,
                totalRemainingMs = UnfinishedEpisodeRules.totalRemainingMs(counted),
                showCard = UnfinishedCardLogic.showsCard(counted.size, hiddenUntil, now),
                listOpen = s.listOpen,
                showSwipeHint = UnfinishedCardLogic.showsSwipeHint(swipes),
                homeSnack = s.homeSnack,
                listSnack = s.listSnack,
                question = s.question,
            )
        }.stateIn(scope, SharingStarted.Eagerly, UnfinishedTidyUpUi())

    /** Home ranked ([HomeRankingPlan.discoveryPass]); reads the episodes again once per pass. */
    fun onRankingPass(rankingPass: Long) {
        if (gate.shouldRefresh(rankingPass)) refresh()
    }

    /** Home started: at most once a day, with the setting on, marks episodes idle for over 30 days played. */
    fun onHomeStarted() = serial {
        if (!settings.markOldEpisodesPlayedStream.first()) return@serial
        val now = clock()
        if (!settings.claimAutoCleanupRun(now) { lastRun -> UnfinishedEpisodeRules.isAutoCleanupDue(lastRun, now) }) return@serial
        val playing = playingEpisodes()
        val idle = store.idleUnfinished(now, playing)
        // Never the episode the last session is about to restore into the player, nor one whose
        // clean-up the listener undid and hasn't played since.
        val spared = playing + listOfNotNull(store.lastSessionEpisodeId())
        val kept = settings.autoCleanupKeptStream.first()
        val stillKept = idle.filter { episode -> kept[episode.episodeId]?.let { episode.lastPlayedAt <= it } == true }.mapTo(HashSet()) { it.episodeId }
        settings.forgetKeptFromAutoCleanup(kept.keys - stillKept)
        val targets = UnfinishedEpisodeRules.autoCleanupTargets(idle, now).filter { it.episodeId !in stillKept && it.episodeId !in spared }
        state.update { it.copy(idle = idle.without(targets).withoutPending(), readAtMs = now) }
        if (targets.isEmpty()) return@serial
        val undo = store.apply(UnfinishedTidyUpAction.MARK_PLAYED, targets, now, spared)
        if (undo.episodes.isEmpty()) {
            state.update { it.copy(idle = (it.idle + targets).sortedOldestFirst()) }
            return@serial
        }
        track("auto_cleanup_ran", undo.episodes.size, TidyUpSource.AUTO.wire)
        onListeningChanged()
        state.update { it.copy(homeSnack = snack(TidyUpMessage.AUTO_MARKED, undo)) }
    }

    fun openList() = state.update { it.copy(listOpen = true, listChanged = false) }

    /** Closes the list (Close, Back, a tap outside, or its last row gone); a pending Undo moves to Home. */
    fun closeList() {
        var changed = false
        state.update { s ->
            changed = s.listChanged
            s.copy(listOpen = false, listChanged = false, listSnack = null, homeSnack = s.listSnack ?: s.homeSnack)
        }
        // After the list's writes still running, so the ranking pass sees them.
        if (changed) serial { onListeningChanged() }
    }

    /** Hides the card for two weeks. */
    fun hideCard() {
        val count = ui.value.episodes.size
        scope.launch {
            guarded { settings.hideCardUntil(clock() + UnfinishedCardLogic.HIDE_FOR_MS) }
            track("hide_card", count, TidyUpSource.CARD.wire)
        }
    }

    /** Mark all played, from the card or the list. The first time ever, the automatic clean-up question follows instead of a snackbar. */
    fun markAllPlayed(source: TidyUpSource) = bulk(UnfinishedTidyUpAction.MARK_PLAYED, source)

    /** Start all over, from the list. */
    fun startAllOver() = bulk(UnfinishedTidyUpAction.START_OVER, TidyUpSource.LIST)

    /** One row of the list: by a swipe ([bySwipe]) or its menu (long-press, right-click, TalkBack). */
    fun act(episodeId: String, action: UnfinishedTidyUpAction, bySwipe: Boolean) {
        val episode = state.value.idle.firstOrNull { it.episodeId == episodeId } ?: return
        pending += episode.episodeId
        state.update { it.copy(idle = it.idle.without(listOf(episode)), listChanged = true) }
        if (bySwipe) scope.launch { guarded { settings.countSwipe() } }
        serial {
            val undo = applyOrReread(action, listOf(episode), setOf(episode.episodeId))
            track(singleActionName(action, bySwipe), undo.episodes.size, TidyUpSource.LIST.wire)
            if (undo.episodes.isEmpty()) return@serial
            val raised = snack(singleMessage(action), undo)
            state.update { if (it.listOpen) it.copy(listSnack = raised) else it.copy(homeSnack = raised) }
        }
        if (ui.value.listOpen && ui.value.episodes.none { it.episodeId != episodeId }) closeList()
    }

    /** Undo on snackbar [snackId]: puts the episodes back. */
    fun undo(snackId: Long) {
        val s = state.value
        val target = listOfNotNull(s.homeSnack, s.listSnack).firstOrNull { it.id == snackId } ?: return
        state.update {
            it.copy(
                homeSnack = it.homeSnack.unless(snackId),
                listSnack = it.listSnack.unless(snackId),
                questionAfterSnack = it.questionAfterSnack.takeUnless { after -> after == snackId },
            )
        }
        val auto = target.message == TidyUpMessage.AUTO_MARKED
        // A restore that fails offers its Undo again.
        val offerAgain = {
            val again = snack(target.message, target.undo)
            state.update { if (it.listOpen) it.copy(listSnack = again) else it.copy(homeSnack = again) }
        }
        restore(target.undo, source = if (auto) TidyUpSource.AUTO else TidyUpSource.LIST, onFailed = offerAgain) { restored ->
            // Their place in time stays; the next daily run leaves them alone until they're played again.
            if (auto) settings.keepFromAutoCleanup(restored.associate { it.episodeId to it.lastPlayedAt })
        }
    }

    /** Snackbar [snackId] went away without Undo; after the first Mark all played, the question follows. */
    fun snackDone(snackId: Long) {
        var asksNow = false
        state.update {
            asksNow = it.questionAfterSnack == snackId
            it.copy(
                homeSnack = it.homeSnack.unless(snackId),
                listSnack = it.listSnack.unless(snackId),
                questionAfterSnack = if (asksNow) null else it.questionAfterSnack,
            )
        }
        if (asksNow) {
            serial { if (claimsQuestion()) state.update { it.copy(question = TidyUpQuestion(ids.incrementAndGet())) } }
        }
    }

    /** The question's answer: Turn on ([turnOn]) or Not now (also closing the sheet). It is never asked again either way. */
    fun answerQuestion(turnOn: Boolean) {
        state.update { it.copy(question = null) }
        if (!turnOn) return
        scope.launch {
            guarded { settings.setMarkOldEpisodesPlayed(true) }
            track("auto_cleanup_on", 0, TidyUpSource.QUESTION.wire)
        }
    }

    private fun refresh() = serial {
        val now = clock()
        val idle = store.idleUnfinished(now, playingEpisodes())
        state.update { it.copy(idle = idle.withoutPending(), readAtMs = now) }
    }

    private fun bulk(action: UnfinishedTidyUpAction, source: TidyUpSource) {
        val targets = ui.value.episodes
        if (targets.isEmpty()) return
        val targetIds = targets.mapTo(HashSet()) { it.episodeId }
        pending += targetIds
        state.update { it.copy(idle = it.idle.without(targets), listOpen = false, listChanged = false, listSnack = null) }
        serial {
            // The store checks each one is still idle and not in the player, in the write's transaction.
            val undo = applyOrReread(action, targets, targetIds)
            if (targets.any { target -> undo.episodes.none { it.episodeId == target.episodeId } }) refresh()
            if (undo.episodes.isNotEmpty()) afterBulk(action, source, undo)
        }
    }

    /**
     * What follows a bulk change: its snackbar with Undo. After the first Mark all played the snackbar
     * is brief, and the one-time question opens once it has gone without Undo ([snackDone]).
     */
    private suspend fun afterBulk(action: UnfinishedTidyUpAction, source: TidyUpSource, undo: UnfinishedTidyUpUndo) {
        val markedPlayed = action == UnfinishedTidyUpAction.MARK_PLAYED
        track(if (markedPlayed) "mark_all" else "start_over_all", undo.episodes.size, source.wire)
        onListeningChanged()
        val asksAfter = markedPlayed && questionDue()
        val raised = snack(if (markedPlayed) TidyUpMessage.MARKED_ALL else TidyUpMessage.STARTED_OVER_ALL, undo).copy(brief = asksAfter)
        state.update { it.copy(homeSnack = raised, questionAfterSnack = if (asksAfter) raised.id else it.questionAfterSnack) }
    }

    /** The question would be asked now: the clean-up is off and the question not asked before. A failed read counts as not due. */
    private suspend fun questionDue(): Boolean = reading { !settings.markOldEpisodesPlayedStream.first() && !settings.questionAskedStream.first() }

    /** [questionDue], recorded as asked; false when it was already asked or the clean-up got turned on meanwhile. */
    private suspend fun claimsQuestion(): Boolean = reading { !settings.markOldEpisodesPlayedStream.first() && settings.claimQuestion() }

    /** [read]'s answer, or false (reported) when the preferences can't be read. */
    private suspend fun reading(read: suspend () -> Boolean): Boolean = try {
        read()
    } catch (e: CancellationException) {
        throw e
    } catch (
        @Suppress("TooGenericExceptionCaught") e: Exception,
    ) {
        report(e)
        false
    }

    /** [store]'s apply; a failed write changed nothing, so the list is read again to bring its rows back. */
    private suspend fun applyOrReread(action: UnfinishedTidyUpAction, episodes: List<UnfinishedEpisode>, episodeIds: Set<String>): UnfinishedTidyUpUndo = try {
        store.apply(action, episodes, clock(), playingEpisodes())
    } catch (e: CancellationException) {
        throw e
    } catch (
        @Suppress("TooGenericExceptionCaught") e: Exception,
    ) {
        refresh()
        throw e
    } finally {
        pending -= episodeIds
    }

    private fun restore(
        undo: UnfinishedTidyUpUndo,
        source: TidyUpSource,
        onFailed: () -> Unit = {},
        then: suspend (List<UnfinishedEpisode>) -> Unit = {},
    ) = serial {
        // Only the episodes Undo really put back return to the list; one played since stays as it is.
        val restored = try {
            store.undo(undo, clock())
        } catch (e: CancellationException) {
            throw e
        } catch (
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            onFailed()
            throw e
        }
        state.update { s -> s.copy(idle = (s.idle + restored).sortedOldestFirst(), listChanged = s.listChanged || s.listOpen) }
        track("undo", restored.size, source.wire)
        then(restored)
        if (!state.value.listOpen) onListeningChanged()
    }

    /** The player's episode, which no tidy-up reads or writes. */
    private fun playingEpisodes(): List<String> = listOfNotNull(playingEpisodeId()?.takeIf { it.isNotBlank() })

    private fun List<UnfinishedEpisode>.withoutPending(): List<UnfinishedEpisode> {
        val waiting = synchronized(pending) { pending.toSet() }
        return if (waiting.isEmpty()) this else filterNot { it.episodeId in waiting }
    }

    private fun snack(message: TidyUpMessage, undo: UnfinishedTidyUpUndo) = TidyUpSnack(ids.incrementAndGet(), message, undo.episodes.size, undo)

    private fun serial(block: suspend () -> Unit) {
        scope.launch { mutex.withLock { guarded(block) } }
    }

    private suspend fun guarded(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            report(e)
        }
    }

    private companion object {
        fun List<UnfinishedEpisode>.without(gone: List<UnfinishedEpisode>): List<UnfinishedEpisode> {
            val ids = gone.mapTo(HashSet()) { it.episodeId }
            return filterNot { it.episodeId in ids }
        }

        fun TidyUpSnack?.unless(id: Long): TidyUpSnack? = this?.takeIf { it.id != id }

        fun List<UnfinishedEpisode>.sortedOldestFirst(): List<UnfinishedEpisode> =
            distinctBy { it.episodeId }.sortedWith(compareBy({ it.lastPlayedAt }, { it.episodeId }))

        fun singleMessage(action: UnfinishedTidyUpAction) = when (action) {
            UnfinishedTidyUpAction.MARK_PLAYED -> TidyUpMessage.MARKED_ONE
            UnfinishedTidyUpAction.NOT_FOR_ME -> TidyUpMessage.ARCHIVED_ONE
            UnfinishedTidyUpAction.START_OVER -> TidyUpMessage.STARTED_OVER_ONE
        }

        fun singleActionName(action: UnfinishedTidyUpAction, bySwipe: Boolean) = when (action) {
            UnfinishedTidyUpAction.MARK_PLAYED -> if (bySwipe) "swipe_played" else "menu_played"
            UnfinishedTidyUpAction.NOT_FOR_ME -> if (bySwipe) "swipe_not_for_me" else "menu_not_for_me"
            UnfinishedTidyUpAction.START_OVER -> "menu_start_over"
        }
    }
}
