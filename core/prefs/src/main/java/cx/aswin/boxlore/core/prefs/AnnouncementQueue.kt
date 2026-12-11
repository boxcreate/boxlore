package cx.aswin.boxlore.core.prefs

import cx.aswin.boxlore.core.prefs.UserPreferencesRepository.Announcement

/**
 * What a message sent with a `message_id` adds: its [messageId], the window it may show in
 * ([startsAtMs] inclusive, [endsAtMs] exclusive; null leaves that side open), and how many app
 * sessions its card may appear in ([maxShows]). [shows] counts the sessions it has appeared in so
 * far and [lastShownSession] names the latest, so the same session never counts twice.
 * [asideSession] is the session a message or poll was set aside in: it stays away for the rest of it.
 * [answeredSession] is the session a poll was answered in: only its thank-you stays up, through a
 * recreated screen in that session, and it never returns.
 */
data class AnnouncementSchedule(
    val messageId: String,
    val startsAtMs: Long? = null,
    val endsAtMs: Long? = null,
    val maxShows: Int = 1,
    val shows: Int = 0,
    val lastShownSession: String? = null,
    val asideSession: String? = null,
    val answeredSession: String? = null,
) {
    /** The listener answered this poll. */
    val answered: Boolean get() = answeredSession != null
}

/**
 * A one-tap poll (FCM type `poll`): [surveyId] and [questionId] name the PostHog API survey and its
 * question, and [choices] are its answers in order. The message's title is the question.
 */
data class AnnouncementPoll(val surveyId: String, val questionId: String, val choices: List<String>) {
    /** Names the question this poll asks, whatever message carries it, so an answered one is never asked again. */
    val questionKey: String get() = "$surveyId/$questionId"
}

/** How the listener left a message ([AnnouncementQueue]). */
sealed interface AnnouncementOutcome {
    /** Dismissed or acted on: it leaves the queue and its id is remembered. */
    data object Finished : AnnouncementOutcome

    /**
     * A poll asking [questionKey] was answered in [session]: its id is remembered at once, and it stays
     * only for its thank-you.
     */
    data class Answered(val session: String, val questionKey: String? = null) : AnnouncementOutcome

    /**
     * Set aside in [session] (Not now, Back or a swipe; a poll closed unanswered): that counted as one of
     * its shows, and it comes back in a later session while it has shows left. The slot has no limit.
     */
    data class SetAside(val session: String) : AnnouncementOutcome
}

/** What this phone has done with a message id's notification ([AnnouncementQueue]). */
enum class AnnouncementPushState {
    /** Nothing yet: its notification may go up. */
    NEW,

    /** Its notification went up once; a resend only replaces it while it still shows. */
    NOTIFIED,

    /** The listener finished its card, or it was shown out: a resend posts nothing. */
    DONE,
}

/**
 * The rules of the in-app message queue. A message without an id ([Announcement.schedule] null) is
 * the single slot older builds use: it waits until the listener dismisses it or acts on it, as it
 * always has, and set aside it comes back in the next session. Messages with an id wait in arrival
 * order and show only while [isEligible].
 */
object AnnouncementQueue {
    /** At most this many messages wait at once, the slot included; the oldest with an id is dropped. */
    const val MAX_SIZE = 10

    /** The most sessions a message may ask to appear in. */
    const val MAX_SHOWS = 3

    /** How many dismissed or shown-out ids are remembered, so a resent copy never shows again. */
    internal const val MAX_DONE_IDS = 50

    /** Answered questions are kept far longer than message ids, so an old question is not asked again. */
    internal const val MAX_ANSWERED_QUESTIONS = 1000

    /** A stable name for the message within the queue: its id, else the slot and its arrival time. */
    fun key(announcement: Announcement): String = announcement.schedule?.messageId?.let { "id:$it" } ?: "slot:${announcement.timestamp}"

    /**
     * Started, not ended, and with a show left (or already counted in [session], so it stays up).
     * An answered poll, or a message set aside in [session], is not. The slot's message has no dates
     * or show limit.
     */
    fun isEligible(announcement: Announcement, nowMs: Long, session: String): Boolean {
        val schedule = announcement.schedule ?: return announcement.slotAsideSession != session
        if (schedule.answered || schedule.asideSession == session) return false
        if (schedule.startsAtMs != null && nowMs < schedule.startsAtMs) return false
        if (schedule.endsAtMs != null && nowMs >= schedule.endsAtMs) return false
        return schedule.shows < schedule.maxShows || schedule.lastShownSession == session
    }

    /**
     * The message whose card is up: [pinnedKey]'s while it is still eligible, so the card on screen
     * stays put while the window changes; otherwise the first eligible message that [goesFirst] (one
     * that matters right now), else the first eligible one in arrival order. A pinned poll answered in
     * [session] stays up for its thank-you; one answered in an earlier session never comes back.
     */
    fun next(
        queue: List<Announcement>,
        pinnedKey: String?,
        nowMs: Long,
        session: String,
        goesFirst: (Announcement) -> Boolean = { false },
    ): Announcement? {
        queue.firstOrNull { it.schedule?.answeredSession == session && key(it) == pinnedKey }?.let { return it }
        val eligible = queue.filter { isEligible(it, nowMs, session) }
        return eligible.firstOrNull { key(it) == pinnedKey } ?: eligible.firstOrNull(goesFirst) ?: eligible.firstOrNull()
    }

    /**
     * Whether a message with an id can be cleaned up: ended, or out of shows in an earlier session.
     * An answered poll goes at the clean-up of a later session ([session] set and not the one it was
     * answered in), not when another arrives, so a recreated screen keeps its thank-you.
     */
    fun isSpent(announcement: Announcement, nowMs: Long, session: String?): Boolean {
        val schedule = announcement.schedule ?: return false
        schedule.answeredSession?.let { answeredIn -> return session != null && session != answeredIn }
        if (schedule.endsAtMs != null && nowMs >= schedule.endsAtMs) return true
        return session != null && schedule.shows >= schedule.maxShows && schedule.lastShownSession != session
    }

    /**
     * [queued] (messages with an id) after [incoming] arrives: an update to a waiting id keeps its
     * place and its shows; a new id goes to the back. Ended messages, ids in [doneIds] and polls whose
     * question is in [answeredQuestions] ([AnnouncementPoll.questionKey]), under any id, are left out,
     * and an update that has already ended takes its waiting copy with it.
     */
    internal fun enqueue(
        queued: List<Announcement>,
        incoming: Announcement,
        doneIds: List<String>,
        nowMs: Long,
        answeredQuestions: List<String> = emptyList(),
    ): List<Announcement> {
        val schedule = incoming.schedule ?: return queued
        if (schedule.messageId in doneIds) return queued
        if (incoming.poll?.questionKey?.let { it in answeredQuestions } == true) return queued
        val waiting = queued.filterNot { isSpent(it, nowMs, session = null) }
        if (schedule.endsAtMs != null && nowMs >= schedule.endsAtMs) return waiting.filterNot { it.schedule?.messageId == schedule.messageId }
        val index = waiting.indexOfFirst { it.schedule?.messageId == schedule.messageId }
        if (index < 0) return waiting + incoming
        val current = waiting[index]
        val updated = incoming.copy(
            timestamp = current.timestamp,
            schedule = schedule.copy(
                shows = current.schedule?.shows ?: 0,
                lastShownSession = current.schedule?.lastShownSession,
                asideSession = current.schedule?.asideSession,
            ),
        )
        return waiting.toMutableList().also { it[index] = updated }
    }

    /**
     * [queued] after the listener left the message [messageId] as [outcome]; [Finished][AnnouncementOutcome.Finished]
     * removes it. An answer also drops every other waiting poll that asks its question, even when the
     * answered one has already left; the answered id is marked only while it still asks that question.
     */
    internal fun close(queued: List<Announcement>, messageId: String, outcome: AnnouncementOutcome): List<Announcement> = when (outcome) {
        AnnouncementOutcome.Finished -> queued.filterNot { it.schedule?.messageId == messageId }
        is AnnouncementOutcome.Answered -> {
            val question = outcome.questionKey ?: queued.firstOrNull { it.schedule?.messageId == messageId }?.poll?.questionKey
            queued.filterNot { question != null && it.poll?.questionKey == question && it.schedule?.messageId != messageId }
                .map { entry ->
                    if (question != null && entry.poll?.questionKey != question) {
                        entry
                    } else {
                        entry.withSchedule(messageId) { schedule -> schedule.copy(answeredSession = outcome.session) }
                    }
                }
        }
        is AnnouncementOutcome.SetAside -> queued.map { it.withSchedule(messageId) { schedule -> schedule.copy(asideSession = outcome.session) } }
    }

    private fun Announcement.withSchedule(messageId: String, change: (AnnouncementSchedule) -> AnnouncementSchedule): Announcement {
        val schedule = schedule?.takeIf { it.messageId == messageId } ?: return this
        return copy(schedule = change(schedule))
    }

    /** A message id's [AnnouncementPushState]: done wins over notified. */
    internal fun pushState(messageId: String, doneIds: List<String>, notifiedIds: List<String>): AnnouncementPushState = when (messageId) {
        in doneIds -> AnnouncementPushState.DONE
        in notifiedIds -> AnnouncementPushState.NOTIFIED
        else -> AnnouncementPushState.NEW
    }

    /** [ids] with [added] at the end, without repeats, keeping the latest [keep] ([MAX_DONE_IDS] by default). */
    internal fun rememberDone(ids: List<String>, added: Collection<String>, keep: Int = MAX_DONE_IDS): List<String> =
        (ids.filterNot { it in added } + added).takeLast(keep)
}
