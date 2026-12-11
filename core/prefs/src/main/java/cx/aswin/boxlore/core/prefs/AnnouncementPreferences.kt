package cx.aswin.boxlore.core.prefs

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import cx.aswin.boxlore.core.prefs.UserPreferencesRepository.Announcement
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** Internal storage helper for in-app messages ([AnnouncementQueue]); the repository remains the public entry point. */
internal class AnnouncementPreferences(
    private val dataStore: DataStore<Preferences>,
) {
    // --- ANNOUNCEMENT PREFERENCES ---
    private object AnnouncementKeys {
        val TITLE = stringPreferencesKey("announcement_title")
        val BODY = stringPreferencesKey("announcement_body")
        val ROUTE = stringPreferencesKey("announcement_route")
        val IMAGE_URL = stringPreferencesKey("announcement_image_url")
        val ACTION_LABEL = stringPreferencesKey("announcement_action_label")
        val SHOW_ACTION_IN_APP = booleanPreferencesKey("announcement_show_action_in_app")
        val TIMESTAMP = longPreferencesKey("announcement_timestamp")
        val CATEGORY = stringPreferencesKey("announcement_category")
        val PRESENTATION = stringPreferencesKey("announcement_presentation")
        val TONE = stringPreferencesKey("announcement_tone")
        val IMAGE_STYLE = stringPreferencesKey("announcement_image_style")
        val RELEASE = booleanPreferencesKey("announcement_release")
        val INCLUDE_PLAY = booleanPreferencesKey("announcement_include_play")
        val TEST_ONLY = booleanPreferencesKey("announcement_test_only")
        val RELEASE_CODE = longPreferencesKey("announcement_release_code")
        val RELEASE_URL = stringPreferencesKey("announcement_release_url")
        val STYLE = stringPreferencesKey("announcement_style")

        /** The session the slot's message last counted a view in. */
        val SLOT_SHOWN_SESSION = stringPreferencesKey("announcement_shown_session")

        /** The session the slot's message was set aside in; it comes back in the next one. */
        val SLOT_ASIDE_SESSION = stringPreferencesKey("announcement_aside_session")

        /** Messages with an id, oldest first ([AnnouncementQueueJson]). */
        val QUEUE = stringPreferencesKey("announcement_queue")

        /** Ids dismissed, acted on or shown out, so a resent copy stays away. */
        val DONE_IDS = stringPreferencesKey("announcement_done_ids")

        /** Questions this phone answered in a poll ([AnnouncementPoll.questionKey]), so a poll sent again under a new id never asks again. */
        val ANSWERED_QUESTIONS = stringPreferencesKey("announcement_answered_questions")

        /** Ids whose notification went up, so a resend never posts a second one. */
        val NOTIFIED_IDS = stringPreferencesKey("announcement_notified_ids")
    }

    private val preferences: Flow<Preferences> = dataStore.data.catch { if (it is IOException) emit(emptyPreferences()) else throw it }

    /** The slot's message, the one sent without an id (the only one older builds read). */
    val activeAnnouncementStream: Flow<Announcement?> = preferences.map(::readSlot).distinctUntilChanged()

    /** Every waiting message in arrival order: the slot's, if any, among those with an id. */
    val queueStream: Flow<List<Announcement>> =
        preferences.map { pref -> (listOfNotNull(readSlot(pref)) + readQueued(pref)).sortedBy { it.timestamp } }.distinctUntilChanged()

    /**
     * Stores a message that arrived at [nowMs]. Without an id it replaces the slot, as it always has;
     * with one it joins the queue or updates the waiting copy with that id ([AnnouncementQueue.enqueue]).
     * Past [AnnouncementQueue.MAX_SIZE] the oldest message with an id is dropped.
     */
    suspend fun setAnnouncement(announcement: Announcement, nowMs: Long = System.currentTimeMillis()) {
        dataStore.edit { pref ->
            if (announcement.schedule == null) {
                writeSlot(pref, announcement)
                pref.remove(AnnouncementKeys.SLOT_SHOWN_SESSION)
                pref.remove(AnnouncementKeys.SLOT_ASIDE_SESSION)
            } else {
                val answered = AnnouncementQueueJson.decodeIds(pref[AnnouncementKeys.ANSWERED_QUESTIONS])
                val queued = readQueued(pref)
                val after = AnnouncementQueue.enqueue(queued, announcement, readDone(pref), nowMs, answered)
                writeQueued(pref, after)
                // Messages that ended and left with this arrival stay away if resent, as pruning keeps them.
                val left = queued.mapNotNull { it.schedule?.messageId } - after.mapNotNull { it.schedule?.messageId }.toSet()
                if (left.isNotEmpty()) rememberDone(pref, left)
            }
            dropOldestPastLimit(pref)
        }
    }

    /** Counts a view of [announcement] in [session]; false when that session already counted it or it is gone. */
    suspend fun recordView(announcement: Announcement, session: String): Boolean {
        var counted = false
        dataStore.edit { pref ->
            counted = false
            val schedule = announcement.schedule
            if (schedule == null) {
                if (readSlot(pref)?.timestamp != announcement.timestamp || pref[AnnouncementKeys.SLOT_SHOWN_SESSION] == session) return@edit
                pref[AnnouncementKeys.SLOT_SHOWN_SESSION] = session
            } else {
                val queued = readQueued(pref)
                val index = queued.indexOfFirst { it.schedule?.messageId == schedule.messageId }
                val current = queued.getOrNull(index)?.schedule ?: return@edit
                if (current.lastShownSession == session) return@edit
                val viewed = queued[index].copy(schedule = current.copy(shows = current.shows + 1, lastShownSession = session))
                writeQueued(pref, queued.toMutableList().also { it[index] = viewed })
            }
            counted = true
        }
        return counted
    }

    /**
     * The listener left [announcement] as [outcome]. Dismissed or acted on, it leaves the queue; an
     * answered poll stays for its thank-you; either way its id is remembered, so a resent copy stays
     * away. An answered poll's question is remembered too, so the same question sent under another id
     * never asks again. A message or poll set aside stays for a later session, the slot's message too.
     */
    suspend fun finish(announcement: Announcement, outcome: AnnouncementOutcome = AnnouncementOutcome.Finished) {
        dataStore.edit { pref ->
            val messageId = announcement.schedule?.messageId
            if (messageId == null) {
                if (readSlot(pref)?.timestamp != announcement.timestamp) return@edit
                if (outcome is AnnouncementOutcome.SetAside) pref[AnnouncementKeys.SLOT_ASIDE_SESSION] = outcome.session else clearSlot(pref)
            } else {
                writeQueued(pref, AnnouncementQueue.close(readQueued(pref), messageId, outcome))
                if (outcome !is AnnouncementOutcome.SetAside) rememberDone(pref, listOf(messageId))
                if (outcome is AnnouncementOutcome.Answered) pref.addAnsweredQuestion(AnnouncementKeys.ANSWERED_QUESTIONS, outcome.questionKey ?: announcement.poll?.questionKey)
            }
        }
    }

    /** What this phone has done with [messageId]'s notification ([AnnouncementQueue.pushState]). */
    suspend fun pushState(messageId: String): AnnouncementPushState {
        val pref = preferences.first()
        return AnnouncementQueue.pushState(messageId, readDone(pref), AnnouncementQueueJson.decodeIds(pref[AnnouncementKeys.NOTIFIED_IDS]))
    }

    /** [messageId]'s notification went up. */
    suspend fun rememberNotified(messageId: String) {
        dataStore.edit { pref ->
            val notified = AnnouncementQueueJson.decodeIds(pref[AnnouncementKeys.NOTIFIED_IDS])
            pref[AnnouncementKeys.NOTIFIED_IDS] = AnnouncementQueueJson.encodeIds(AnnouncementQueue.rememberDone(notified, listOf(messageId)))
        }
    }

    /** Cleans up messages that have ended or ran out of shows before [session]. */
    suspend fun prune(nowMs: Long, session: String) {
        dataStore.edit { pref ->
            val (spent, waiting) = readQueued(pref).partition { AnnouncementQueue.isSpent(it, nowMs, session) }
            if (spent.isEmpty()) return@edit
            writeQueued(pref, waiting)
            rememberDone(pref, spent.mapNotNull { it.schedule?.messageId })
        }
    }

    private fun readSlot(pref: Preferences): Announcement? {
        val title = pref[AnnouncementKeys.TITLE]
        val body = pref[AnnouncementKeys.BODY]
        if (title.isNullOrBlank() || body.isNullOrBlank()) return null
        return Announcement(
            title = title,
            body = body,
            route = pref[AnnouncementKeys.ROUTE],
            imageUrl = pref[AnnouncementKeys.IMAGE_URL],
            actionLabel = pref[AnnouncementKeys.ACTION_LABEL],
            showActionInApp = pref[AnnouncementKeys.SHOW_ACTION_IN_APP] ?: true,
            timestamp = pref[AnnouncementKeys.TIMESTAMP] ?: 0L,
            category = pref[AnnouncementKeys.CATEGORY] ?: "WHAT'S NEW",
            presentation = pref[AnnouncementKeys.PRESENTATION] ?: "compact",
            tone = pref[AnnouncementKeys.TONE] ?: "primary",
            imageStyle = pref[AnnouncementKeys.IMAGE_STYLE] ?: "banner",
            releaseAlert = pref[AnnouncementKeys.RELEASE],
            includePlay = pref[AnnouncementKeys.INCLUDE_PLAY] ?: false,
            testOnly = pref[AnnouncementKeys.TEST_ONLY] ?: false,
            releaseVersionCode = pref[AnnouncementKeys.RELEASE_CODE] ?: 0,
            releaseUrl = pref[AnnouncementKeys.RELEASE_URL],
            style = pref[AnnouncementKeys.STYLE],
            slotAsideSession = pref[AnnouncementKeys.SLOT_ASIDE_SESSION],
        )
    }

    private fun readQueued(pref: Preferences): List<Announcement> = AnnouncementQueueJson.decode(pref[AnnouncementKeys.QUEUE])

    private fun writeQueued(pref: MutablePreferences, queued: List<Announcement>) {
        if (queued.isEmpty()) pref.remove(AnnouncementKeys.QUEUE) else pref[AnnouncementKeys.QUEUE] = AnnouncementQueueJson.encode(queued)
    }

    private fun readDone(pref: Preferences): List<String> = AnnouncementQueueJson.decodeIds(pref[AnnouncementKeys.DONE_IDS])

    private fun rememberDone(pref: MutablePreferences, ids: List<String>) {
        pref[AnnouncementKeys.DONE_IDS] = AnnouncementQueueJson.encodeIds(AnnouncementQueue.rememberDone(readDone(pref), ids))
    }

    /**
     * Keeps at most [AnnouncementQueue.MAX_SIZE] waiting by dropping the oldest messages with an id.
     * The slot's message is never dropped: only a message without an id replaces it, as it always has.
     */
    private fun dropOldestPastLimit(pref: MutablePreferences) {
        val queued = readQueued(pref)
        val room = AnnouncementQueue.MAX_SIZE - (if (readSlot(pref) != null) 1 else 0)
        if (queued.size > room) writeQueued(pref, queued.takeLast(room))
    }

    private fun writeSlot(pref: MutablePreferences, announcement: Announcement) {
        pref[AnnouncementKeys.TITLE] = announcement.title
        pref[AnnouncementKeys.BODY] = announcement.body
        announcement.route?.let { pref[AnnouncementKeys.ROUTE] = it } ?: pref.remove(AnnouncementKeys.ROUTE)
        announcement.imageUrl?.let { pref[AnnouncementKeys.IMAGE_URL] = it } ?: pref.remove(AnnouncementKeys.IMAGE_URL)
        announcement.actionLabel?.let { pref[AnnouncementKeys.ACTION_LABEL] = it } ?: pref.remove(AnnouncementKeys.ACTION_LABEL)
        pref[AnnouncementKeys.SHOW_ACTION_IN_APP] = announcement.showActionInApp
        pref[AnnouncementKeys.CATEGORY] = announcement.category
        pref[AnnouncementKeys.TIMESTAMP] = announcement.timestamp
        pref[AnnouncementKeys.PRESENTATION] = announcement.presentation
        pref[AnnouncementKeys.TONE] = announcement.tone
        pref[AnnouncementKeys.IMAGE_STYLE] = announcement.imageStyle
        announcement.releaseAlert?.let { pref[AnnouncementKeys.RELEASE] = it } ?: pref.remove(AnnouncementKeys.RELEASE)
        pref[AnnouncementKeys.INCLUDE_PLAY] = announcement.includePlay
        pref[AnnouncementKeys.TEST_ONLY] = announcement.testOnly
        pref[AnnouncementKeys.RELEASE_CODE] = announcement.releaseVersionCode
        announcement.releaseUrl?.let { pref[AnnouncementKeys.RELEASE_URL] = it } ?: pref.remove(AnnouncementKeys.RELEASE_URL)
        announcement.style?.let { pref[AnnouncementKeys.STYLE] = it } ?: pref.remove(AnnouncementKeys.STYLE)
    }

    private fun clearSlot(pref: MutablePreferences) {
        listOf(
            AnnouncementKeys.TITLE, AnnouncementKeys.BODY, AnnouncementKeys.ROUTE, AnnouncementKeys.IMAGE_URL,
            AnnouncementKeys.ACTION_LABEL, AnnouncementKeys.SHOW_ACTION_IN_APP, AnnouncementKeys.CATEGORY,
            AnnouncementKeys.TIMESTAMP, AnnouncementKeys.PRESENTATION, AnnouncementKeys.TONE, AnnouncementKeys.IMAGE_STYLE,
            AnnouncementKeys.RELEASE, AnnouncementKeys.INCLUDE_PLAY, AnnouncementKeys.TEST_ONLY, AnnouncementKeys.RELEASE_CODE,
            AnnouncementKeys.RELEASE_URL, AnnouncementKeys.STYLE, AnnouncementKeys.SLOT_SHOWN_SESSION,
            AnnouncementKeys.SLOT_ASIDE_SESSION,
        ).forEach { pref.remove(it) }
    }
}

/** Adds an answered poll's [question] to the list under [key], so it never asks again under another id. */
private fun MutablePreferences.addAnsweredQuestion(key: Preferences.Key<String>, question: String?) {
    if (question == null) return
    val answered = AnnouncementQueueJson.decodeIds(this[key])
    this[key] = AnnouncementQueueJson.encodeIds(AnnouncementQueue.rememberDone(answered, listOf(question), keep = AnnouncementQueue.MAX_ANSWERED_QUESTIONS))
}
