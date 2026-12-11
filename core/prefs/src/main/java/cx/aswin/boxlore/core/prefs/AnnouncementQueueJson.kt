package cx.aswin.boxlore.core.prefs

import cx.aswin.boxlore.core.prefs.UserPreferencesRepository.Announcement
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Stores the messages with an id as one JSON array, field by field (no reflection, so release
 * optimization cannot rename anything). Reading never throws: an unreadable list reads as empty
 * and an unreadable entry is skipped.
 */
internal object AnnouncementQueueJson {
    fun encode(queue: List<Announcement>): String = JSONArray().apply { queue.forEach { put(encode(it)) } }.toString()

    fun decode(raw: String?): List<Announcement> {
        if (raw.isNullOrBlank()) return emptyList()
        val array = try {
            JSONArray(raw)
        } catch (_: JSONException) {
            return emptyList()
        }
        return (0 until array.length()).mapNotNull { index -> array.optJSONObject(index)?.let(::decode) }
    }

    fun encodeIds(ids: List<String>): String = JSONArray(ids).toString()

    fun decodeIds(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { array.optString(it).takeIf(String::isNotEmpty) }
        } catch (_: JSONException) {
            emptyList()
        }
    }

    private fun encode(announcement: Announcement): JSONObject = JSONObject().apply {
        put("title", announcement.title)
        put("body", announcement.body)
        put("route", announcement.route)
        put("image_url", announcement.imageUrl)
        put("action_label", announcement.actionLabel)
        put("show_action_in_app", announcement.showActionInApp)
        put("timestamp", announcement.timestamp)
        put("category", announcement.category)
        put("presentation", announcement.presentation)
        put("tone", announcement.tone)
        put("image_style", announcement.imageStyle)
        put("release", announcement.releaseAlert)
        put("include_play", announcement.includePlay)
        put("test_only", announcement.testOnly)
        put("release_code", announcement.releaseVersionCode)
        put("release_url", announcement.releaseUrl)
        put("style", announcement.style)
        announcement.schedule?.let { schedule ->
            put("message_id", schedule.messageId)
            put("starts_at", schedule.startsAtMs)
            put("ends_at", schedule.endsAtMs)
            put("max_shows", schedule.maxShows)
            put("shows", schedule.shows)
            put("shown_session", schedule.lastShownSession)
            put("aside_session", schedule.asideSession)
            put("answered_session", schedule.answeredSession)
        }
        announcement.poll?.let { poll ->
            put("survey_id", poll.surveyId)
            put("question_id", poll.questionId)
            put("choices", JSONArray(poll.choices))
        }
    }

    private fun decode(json: JSONObject): Announcement? {
        val title = json.text("title")
        val body = json.text("body")
        val messageId = json.text("message_id")
        val poll = poll(json)
        // A poll's line under the question is optional; every other message needs its words.
        val wordsMissing = body.isNullOrBlank() && poll == null
        if (title.isNullOrBlank() || messageId.isNullOrBlank() || wordsMissing) return null
        return Announcement(
            title = title,
            body = body.orEmpty(),
            route = json.text("route"),
            imageUrl = json.text("image_url"),
            actionLabel = json.text("action_label"),
            showActionInApp = json.optBoolean("show_action_in_app", true),
            timestamp = json.optLong("timestamp", 0L),
            category = json.text("category") ?: "WHAT'S NEW",
            presentation = json.text("presentation") ?: "compact",
            tone = json.text("tone") ?: "primary",
            imageStyle = json.text("image_style") ?: "banner",
            releaseAlert = if (json.has("release") && !json.isNull("release")) json.optBoolean("release") else null,
            includePlay = json.optBoolean("include_play", false),
            testOnly = json.optBoolean("test_only", false),
            releaseVersionCode = json.optLong("release_code", 0L),
            releaseUrl = json.text("release_url"),
            style = json.text("style"),
            schedule = AnnouncementSchedule(
                messageId = messageId,
                startsAtMs = json.number("starts_at"),
                endsAtMs = json.number("ends_at"),
                maxShows = json.optInt("max_shows", 1).coerceIn(1, AnnouncementQueue.MAX_SHOWS),
                shows = json.optInt("shows", 0).coerceAtLeast(0),
                lastShownSession = json.text("shown_session"),
                asideSession = json.text("aside_session"),
                answeredSession = json.text("answered_session"),
            ),
            poll = poll,
        )
    }

    /** The stored poll, or null for any other message or one missing its ids or answers. */
    private fun poll(json: JSONObject): AnnouncementPoll? {
        val surveyId = json.text("survey_id")?.takeIf(String::isNotBlank) ?: return null
        val questionId = json.text("question_id")?.takeIf(String::isNotBlank) ?: return null
        val array = json.optJSONArray("choices") ?: return null
        val choices = (0 until array.length()).mapNotNull { array.optString(it).takeIf(String::isNotBlank) }
        return AnnouncementPoll(surveyId, questionId, choices).takeIf { choices.size >= 2 }
    }

    private fun JSONObject.text(key: String): String? = if (has(key) && !isNull(key)) optString(key) else null

    private fun JSONObject.number(key: String): Long? = if (has(key) && !isNull(key)) optLong(key) else null
}
