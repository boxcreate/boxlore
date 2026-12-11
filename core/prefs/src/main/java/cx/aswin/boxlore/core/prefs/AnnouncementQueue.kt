package cx.aswin.boxlore.core.prefs

import cx.aswin.boxlore.core.prefs.UserPreferencesRepository.Announcement

/**
 * What a message sent with a `message_id` adds: its [messageId], the window it may show in
 * ([startsAtMs] inclusive, [endsAtMs] exclusive; null leaves that side open), and how many app
 * sessions its card may appear in ([maxShows]). [shows] counts the sessions it has appeared in so
 * far and [lastShownSession] names the latest, so the same session never counts twice.
 */
data class AnnouncementSchedule(
    val messageId: String,
    val startsAtMs: Long? = null,
    val endsAtMs: Long? = null,
    val maxShows: Int = 1,
    val shows: Int = 0,
    val lastShownSession: String? = null,
)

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
 * always has. Messages with an id wait in arrival order and show only while [isEligible].
 */
object AnnouncementQueue {
    /** At most this many messages wait at once, the slot included; the oldest with an id is dropped. */
    const val MAX_SIZE = 10

    /** The most sessions a message may ask to appear in. */
    const val MAX_SHOWS = 3

    /** How many dismissed or shown-out ids are remembered, so a resent copy never shows again. */
    internal const val MAX_DONE_IDS = 50

    /** A stable name for the message within the queue: its id, else the slot and its arrival time. */
    fun key(announcement: Announcement): String = announcement.schedule?.messageId?.let { "id:$it" } ?: "slot:${announcement.timestamp}"

    /** Started, not ended, and with a show left (or already counted in [session], so it stays up). */
    fun isEligible(announcement: Announcement, nowMs: Long, session: String): Boolean {
        val schedule = announcement.schedule ?: return true
        if (schedule.startsAtMs != null && nowMs < schedule.startsAtMs) return false
        if (schedule.endsAtMs != null && nowMs >= schedule.endsAtMs) return false
        return schedule.shows < schedule.maxShows || schedule.lastShownSession == session
    }

    /**
     * The message whose card is up: [pinnedKey]'s while it is still eligible, so the card on screen
     * stays put while the window changes; otherwise the first eligible message that [goesFirst] (one
     * that matters right now), else the first eligible one in arrival order.
     */
    fun next(
        queue: List<Announcement>,
        pinnedKey: String?,
        nowMs: Long,
        session: String,
        goesFirst: (Announcement) -> Boolean = { false },
    ): Announcement? {
        val eligible = queue.filter { isEligible(it, nowMs, session) }
        return eligible.firstOrNull { key(it) == pinnedKey } ?: eligible.firstOrNull(goesFirst) ?: eligible.firstOrNull()
    }

    /** Whether a message with an id can be cleaned up: ended, or out of shows in an earlier session. */
    internal fun isSpent(announcement: Announcement, nowMs: Long, session: String?): Boolean {
        val schedule = announcement.schedule ?: return false
        if (schedule.endsAtMs != null && nowMs >= schedule.endsAtMs) return true
        return session != null && schedule.shows >= schedule.maxShows && schedule.lastShownSession != session
    }

    /**
     * [queued] (messages with an id) after [incoming] arrives: an update to a waiting id keeps its
     * place and its shows; a new id goes to the back. Ended messages and ids in [doneIds] are left out,
     * and an update that has already ended takes its waiting copy with it.
     */
    internal fun enqueue(queued: List<Announcement>, incoming: Announcement, doneIds: List<String>, nowMs: Long): List<Announcement> {
        val schedule = incoming.schedule ?: return queued
        if (schedule.messageId in doneIds) return queued
        val waiting = queued.filterNot { isSpent(it, nowMs, session = null) }
        if (schedule.endsAtMs != null && nowMs >= schedule.endsAtMs) return waiting.filterNot { it.schedule?.messageId == schedule.messageId }
        val index = waiting.indexOfFirst { it.schedule?.messageId == schedule.messageId }
        if (index < 0) return waiting + incoming
        val current = waiting[index]
        val updated = incoming.copy(
            timestamp = current.timestamp,
            schedule = schedule.copy(shows = current.schedule?.shows ?: 0, lastShownSession = current.schedule?.lastShownSession),
        )
        return waiting.toMutableList().also { it[index] = updated }
    }

    /** A message id's [AnnouncementPushState]: done wins over notified. */
    internal fun pushState(messageId: String, doneIds: List<String>, notifiedIds: List<String>): AnnouncementPushState = when (messageId) {
        in doneIds -> AnnouncementPushState.DONE
        in notifiedIds -> AnnouncementPushState.NOTIFIED
        else -> AnnouncementPushState.NEW
    }

    /** [ids] with [added] at the end, without repeats, keeping the latest [MAX_DONE_IDS]. */
    internal fun rememberDone(ids: List<String>, added: Collection<String>): List<String> = (ids.filterNot { it in added } + added).takeLast(MAX_DONE_IDS)
}
