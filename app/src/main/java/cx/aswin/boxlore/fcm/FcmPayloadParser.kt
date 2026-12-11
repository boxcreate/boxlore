package cx.aswin.boxlore.fcm

import cx.aswin.boxlore.core.model.EpisodeRecipeId
import cx.aswin.boxlore.core.prefs.AnnouncementQueue
import cx.aswin.boxlore.core.prefs.UserPreferencesRepository
import cx.aswin.boxlore.ui.announcement.announcementStyleKey
import java.time.Instant

/**
 * Parsed FCM payload data configuration.
 */
data class ParsedFcmNotification(
    val title: String,
    val body: String,
    val type: String,
    val route: String?,
    val imageUrl: String?,
    val sound: String,
    val actionLabel: String,
    val showActionInPush: Boolean,
    val showActionInApp: Boolean,
    val category: String,
    val podcastId: String? = null,
    val episodeId: String? = null,
    val feedUrl: String? = null,
    val guid: String? = null,
    val enclosureUrl: String? = null,
    /** boxlore's own ID of the episode a new-episode push announces, when the push carries it (P4 PR 13). */
    val recipeId: Long? = null,
    /** The trimmed GUID, else enclosure URL, of that episode, when the push carries it (P4 PR 13). */
    val catalogKey: String? = null,
    val presentation: String = "compact",
    val tone: String = "primary",
    val imageStyle: String = "banner",
    val releaseAlert: Boolean? = null,
    val includePlay: Boolean = false,
    val testOnly: Boolean = false,
    val releaseVersionCode: Long = 0,
    val releaseUrl: String? = null,
    /** The optional message type (`style`); builds that predate it ignore the key. */
    val style: String? = null,
    /** The optional `message_id` that names this message on every phone; null when absent or malformed. */
    val messageId: String? = null,
    /** `starts_at` and `ends_at` as epoch milliseconds, read only with a [messageId]. */
    val startsAtMs: Long? = null,
    val endsAtMs: Long? = null,
    /** `max_shows`, 1 to 3 sessions (1 when absent or out of range), read only with a [messageId]. */
    val maxShows: Int = 1,
)

/** The listener-language text an announcement push falls back to when it leaves its own out. */
data class PushTextFallbacks(val title: String, val body: String, val actionLabel: String) {
    companion object {
        fun from(context: android.content.Context): PushTextFallbacks = PushTextFallbacks(
            title = context.getString(cx.aswin.boxlore.R.string.app_push_fallback_title),
            body = context.getString(cx.aswin.boxlore.R.string.app_push_fallback_body),
            actionLabel = context.getString(cx.aswin.boxlore.R.string.app_push_fallback_action),
        )
    }
}

/** What an FCM data message asks the app to do ([FcmPayloadParser.route]). */
sealed interface FcmRoute {
    data object NewEpisode : FcmRoute

    data object SupportReply : FcmRoute

    /**
     * A one-tap poll ([PollMessages]): it only joins the in-app queue and never posts a notification,
     * whatever else it carries. [poll] is null when it doesn't read, and then it is dropped.
     */
    data class Poll(val poll: cx.aswin.boxlore.core.prefs.UserPreferencesRepository.Announcement?) : FcmRoute

    /** A delivery-list message ([TargetedMessages]); [audience] is null when its list doesn't read, and then it is dropped. */
    data class Targeted(val audience: TargetedMessages.Audience?) : FcmRoute

    data class Announcement(val notification: ParsedFcmNotification) : FcmRoute

    /** A message type this build does not know and that names no usable fallback. */
    data class Ignore(val type: String) : FcmRoute
}

/**
 * Pure Kotlin parser to extract notification configurations from raw FCM map data.
 * Built to be cleanly testable under JVM unit tests.
 */
object FcmPayloadParser {
    /** FCM data key: how a build that does not know a message's `type` may show it instead. */
    const val FALLBACK_TYPE_KEY = "fallback_type"

    private val announcementTypes = setOf("push", "in-app", "both")

    /**
     * Routes [data] by its `type`. A poll is routed before anything else reads it, so it never
     * becomes an announcement or a notification, and a delivery-list message is read as one only on
     * the phones it is for. Known types and a missing type behave as they always have. An unknown
     * type becomes an ordinary announcement only when it names a [FALLBACK_TYPE_KEY] (`push`,
     * `in-app` or `both`) and carries its own title and body; it is never a release card.
     */
    fun route(data: Map<String, String>, fallbacks: PushTextFallbacks, nowMs: Long = System.currentTimeMillis()): FcmRoute = when (val type = data["type"]) {
        "new_episode" -> FcmRoute.NewEpisode
        "support_reply" -> FcmRoute.SupportReply
        PollMessages.TYPE -> FcmRoute.Poll(PollMessages.parse(data, nowMs))
        TargetedMessages.TYPE -> FcmRoute.Targeted(TargetedMessages.audience(data))
        null, in announcementTypes -> FcmRoute.Announcement(parse(data, fallbacks))
        else -> {
            val fallbackType = data[FALLBACK_TYPE_KEY]?.takeIf { it in announcementTypes }
            if (fallbackType == null || data["title"].isNullOrBlank() || data["body"].isNullOrBlank()) {
                FcmRoute.Ignore(type)
            } else {
                FcmRoute.Announcement(parse(data, fallbacks).copy(type = fallbackType, releaseAlert = false))
            }
        }
    }

    /** Reads [data]; a title, text or button label the push leaves out comes from [fallbacks]. */
    fun parse(data: Map<String, String>, fallbacks: PushTextFallbacks): ParsedFcmNotification {
        val title = data["title"] ?: fallbacks.title
        val body = data["body"] ?: fallbacks.body
        val type = data["type"] ?: "both"
        val route = data["route"]
        val imageUrl = data["image"]
        val sound = data["sound"] ?: "default"
        val actionLabel = data["action_label"] ?: fallbacks.actionLabel
        val showActionInPush = data["show_action_in_push"] != "false"
        val showActionInApp = data["show_action_in_app"] != "false"
        val category = data["category"] ?: "WHAT'S NEW"
        val queue = queueKeys(data)

        return ParsedFcmNotification(
            title = title,
            body = body,
            type = type,
            route = route,
            imageUrl = imageUrl,
            sound = sound,
            actionLabel = actionLabel,
            showActionInPush = showActionInPush,
            showActionInApp = showActionInApp,
            category = category,
            podcastId = podcastId(data),
            episodeId = episodeId(data),
            feedUrl = feedUrl(data),
            guid = guid(data),
            enclosureUrl = enclosureUrl(data),
            recipeId = recipeId(data),
            catalogKey = catalogKey(data),
            presentation = data["presentation"]?.takeIf { it == "fullscreen" } ?: "compact",
            tone = data["tone"]?.takeIf { it in setOf("primary", "secondary", "tertiary", "error") } ?: "primary",
            imageStyle = data["image_style"]?.takeIf { it == "cover" } ?: "banner",
            releaseAlert = data["release_alert"]?.toBooleanStrictOrNull(),
            includePlay = data["include_play"] == "true",
            testOnly = data["test_mode"] == "true",
            releaseVersionCode = data["release_version_code"]?.toLongOrNull()?.coerceAtLeast(0) ?: 0,
            releaseUrl = data["release_url"],
            style = announcementStyleKey(data["style"]),
            messageId = queue.messageId,
            startsAtMs = queue.startsAtMs,
            endsAtMs = queue.endsAtMs,
            maxShows = queue.maxShows,
        )
    }

    internal data class QueueKeys(val messageId: String?, val startsAtMs: Long?, val endsAtMs: Long?, val maxShows: Int)

    /** Dates and a show limit only mean something with a `message_id`; without one the message waits as it always has. */
    internal fun queueKeys(data: Map<String, String>): QueueKeys {
        val messageId = messageId(data) ?: return QueueKeys(null, null, null, 1)
        val maxShows = data["max_shows"]?.trim()?.toIntOrNull()?.takeIf { it in 1..AnnouncementQueue.MAX_SHOWS } ?: 1
        return QueueKeys(messageId, instantMs(data["starts_at"]), instantMs(data["ends_at"]), maxShows)
    }

    private val MESSAGE_ID = Regex("[A-Za-z0-9._:-]{1,64}")

    /** The optional `message_id`: 1 to 64 letters, digits, dots, underscores, colons or hyphens; anything else is ignored. */
    fun messageId(data: Map<String, String>): String? = data["message_id"]?.takeIf(MESSAGE_ID::matches)

    /** An ISO-8601 instant such as `2026-12-20T00:00:00Z` as epoch milliseconds; null when absent or unreadable. */
    private fun instantMs(value: String?): Long? = value?.trim()?.takeIf { it.isNotEmpty() }?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }

    /** Snake or camel case podcast id from FCM data, else the show ID newer pushes send ([showId]). */
    fun podcastId(data: Map<String, String>): String? = data["podcast_id"] ?: data["podcastId"] ?: showId(data)

    /**
     * The Podcast Index show of a new-episode push (`showId`), only as a canonical show ID below
     * 2^52; anything else is ignored.
     *
     * Added in P4 PR 13 of the own-episode-IDs plan (plan section 9, notifications).
     */
    fun showId(data: Map<String, String>): String? = (data["showId"] ?: data["show_id"])?.trim()
        ?.let(EpisodeRecipeId::showIdOrNull)
        ?.takeIf { it < EpisodeRecipeId.MIN }
        ?.toString()

    /**
     * The recipe ID of a new-episode push's episode (`recipeId`), only when it is in the recipe range.
     *
     * Added in P4 PR 13 of the own-episode-IDs plan (plan section 9, notifications).
     */
    fun recipeId(data: Map<String, String>): Long? = (data["recipeId"] ?: data["recipe_id"])?.trim()
        ?.let(EpisodeRecipeId::showIdOrNull)
        ?.takeIf(EpisodeRecipeId::isRecipeId)

    /**
     * The catalog key of a new-episode push's episode (`catalogKey`), trimmed like every catalog key.
     *
     * Added in P4 PR 13 of the own-episode-IDs plan (plan section 9, notifications).
     */
    fun catalogKey(data: Map<String, String>): String? = EpisodeRecipeId.trimKey(data["catalogKey"] ?: data["catalog_key"])

    /** Snake or camel case episode id from FCM data. */
    fun episodeId(data: Map<String, String>): String? = data["episode_id"] ?: data["episodeId"]

    fun feedUrl(data: Map<String, String>): String? = data["feedUrl"]?.trim()?.takeIf { it.isNotEmpty() }

    fun guid(data: Map<String, String>): String? = data["guid"]?.trim()?.takeIf { it.isNotEmpty() }

    fun enclosureUrl(data: Map<String, String>): String? = (data["enclosureUrl"] ?: data["enclosure_url"])?.trim()?.takeIf { it.isNotEmpty() }
}

/**
 * The in-app message an on-device preview of [data] shows (the update test build's ADB receiver).
 * [data] is routed as a delivered message is ([FcmPayloadParser.route]), so the preview takes the path
 * a phone takes and draws what it would draw; whatever the message's `type`, its card is previewed,
 * a poll its poll sheet, and a delivery-list message the ordinary message its phones show, whatever
 * its list. Null when that route shows no card (a new-episode or support push, a poll or list that
 * doesn't read, or a type this build ignores) or the message has no words.
 */
internal fun previewMessage(data: Map<String, String>, fallbacks: PushTextFallbacks): UserPreferencesRepository.Announcement? =
    when (val routed = FcmPayloadParser.route(data, fallbacks)) {
        is FcmRoute.Announcement -> routed.notification.takeIf { it.title.isNotBlank() && it.body.isNotBlank() }?.toAnnouncement()
        is FcmRoute.Poll -> routed.poll
        is FcmRoute.Targeted -> routed.audience?.let { previewMessage(TargetedMessages.ordinary(data, it), fallbacks) }
        // Each route is listed, so a new one has to say what its preview shows.
        FcmRoute.NewEpisode, FcmRoute.SupportReply, is FcmRoute.Ignore -> null
    }
