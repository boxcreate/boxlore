package cx.aswin.boxlore.fcm

import cx.aswin.boxlore.core.prefs.AnnouncementPoll
import cx.aswin.boxlore.core.prefs.UserPreferencesRepository.Announcement
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive

/**
 * One-tap polls: the FCM data `type` `poll`. Builds that predate it drop the type, and the sender
 * never gives a poll a fallback type, so no older build shows one any other way. A poll is in-app
 * only: it joins the message queue and never posts a system notification.
 */
internal object PollMessages {
    const val TYPE = "poll"

    /** Answers a poll may offer. */
    val CHOICE_COUNT = 2..5

    // The sender keeps to about 70, 60 and 120 characters; the phone takes a little more, so a
    // sender that counts characters differently never loses a poll, and the sheet still wraps.
    // Characters are counted as the senders count them (code points), so an emoji counts once.
    const val MAX_QUESTION_CHARS = 100
    const val MAX_CHOICE_CHARS = 80
    const val MAX_BODY_CHARS = 160

    private val ID = Regex("[A-Za-z0-9._:-]{1,64}")

    /**
     * The poll in [data] as an in-app message that arrived at [nowMs], or null when it is not a poll
     * or a required key is missing or out of bounds: `message_id`, `survey_id`, `question_id`, the
     * question (`title`) and 2 to 5 different answers (`choices`, a JSON array of strings). The
     * optional `body` is one line under the question; `starts_at`, `ends_at` and `max_shows` work as
     * for any queued message, and `test_mode` limits it to test builds. `style` is ignored: polls
     * always draw the poll look.
     */
    fun parse(data: Map<String, String>, nowMs: Long = System.currentTimeMillis()): Announcement? {
        if (data["type"] != TYPE) return null
        val queue = FcmPayloadParser.queueKeys(data)
        val messageId = queue.messageId ?: return null
        val surveyId = data["survey_id"]?.trim()?.takeIf(ID::matches) ?: return null
        val questionId = data["question_id"]?.trim()?.takeIf(ID::matches) ?: return null
        val question = data["title"]?.trim()?.takeIf { it.isNotEmpty() && it.charCount() <= MAX_QUESTION_CHARS } ?: return null
        val body = data["body"]?.trim().orEmpty()
        if (body.charCount() > MAX_BODY_CHARS) return null
        val choices = choices(data["choices"]) ?: return null
        return Announcement(
            title = question,
            body = body,
            route = null,
            imageUrl = null,
            actionLabel = null,
            showActionInApp = false,
            timestamp = nowMs,
            category = "",
            tone = "secondary",
            releaseAlert = false,
            testOnly = data["test_mode"] == "true",
            schedule = messageSchedule(messageId, queue.startsAtMs, queue.endsAtMs, queue.maxShows, nowMs),
            poll = AnnouncementPoll(surveyId, questionId, choices),
        )
    }

    /** The answers, trimmed, when [raw] is a JSON array of 2 to 5 different non-blank strings within bounds. */
    internal fun choices(raw: String?): List<String>? {
        val array = try {
            Json.parseToJsonElement(raw ?: return null) as? JsonArray
        } catch (_: SerializationException) {
            null
        } ?: return null
        if (array.size !in CHOICE_COUNT) return null
        val choices = array.map { element ->
            (element as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()?.takeIf { it.isNotEmpty() && it.charCount() <= MAX_CHOICE_CHARS } ?: return null
        }
        return choices.takeIf { it.distinct().size == it.size }
    }

    private fun String.charCount(): Int = codePointCount(0, length)
}
