package cx.aswin.boxlore.fcm

import cx.aswin.boxlore.core.analytics.AnalyticsHelper
import java.security.MessageDigest
import java.util.Base64

/**
 * Delivery lists: the FCM data `type` `targeted`, a message for the phones on a list (`include`) or
 * for every phone but those (`exclude`). Builds that predate it drop the type, and the sender never
 * gives it a fallback type. The list names phones by their PostHog distinct id, as salted hashes:
 * `audience_hashes` holds, comma-separated, the unpadded base64url of the first 8 bytes of
 * SHA-256("boxlore-msg-v1|" + message_id + "|" + audience_salt + "|" + distinct id), the id in
 * lowercase. Only the phone works out whether it is on the list. A phone the message is for shows it
 * as an ordinary message of `targeted_type` and reports it like any other message: its viewed,
 * dismissed and tap events carry the list's `message_id`, so analytics can tell which phones showed
 * it. Only such a phone counts it as received ([trackReceived]); the others send nothing. Polls are
 * not sent to lists.
 */
object TargetedMessages {
    const val TYPE = "targeted"

    /** The keys only a list message carries; the ordinary message is the payload without them. */
    private val AUDIENCE_KEYS = setOf("targeted_type", "audience_mode", "audience_salt", "audience_hashes")
    private val SHOWN_AS = setOf("in-app", "push", "both")
    private const val HASH_PREFIX = "boxlore-msg-v1|"
    private const val SALT_BYTES = 16
    private const val HASH_BYTES = 8
    private val SALT = Regex("[A-Za-z0-9_-]{22}")
    private val HASH = Regex("[A-Za-z0-9_-]{11}")

    /** Who a list message is for: [include] shows it only on the listed phones, otherwise on every phone but those. */
    data class Audience(val messageId: String, val shownAs: String, val include: Boolean, val salt: String, val hashes: Set<String>)

    enum class Decision {
        /** This phone shows it as an ordinary message of [Audience.shownAs]. */
        SHOW,

        /** Not for this phone. */
        SKIP,

        /** This phone's id isn't known yet: it waits until it is, or until the message ends. */
        WAIT,
    }

    /**
     * The audience of a `targeted` message, or null when it is not one or any of its keys is missing
     * or malformed (`message_id`, `targeted_type`, `audience_mode`, `audience_salt`, `audience_hashes`):
     * such a message is ignored.
     */
    fun audience(data: Map<String, String>): Audience? {
        if (data["type"] != TYPE) return null
        val messageId = FcmPayloadParser.messageId(data) ?: return null
        val shownAs = data["targeted_type"]?.takeIf { it in SHOWN_AS } ?: return null
        val include = when (data["audience_mode"]) {
            "include" -> true
            "exclude" -> false
            else -> return null
        }
        val salt = data["audience_salt"]?.takeIf { SALT.matches(it) && decodedSize(it) == SALT_BYTES } ?: return null
        val hashes = data["audience_hashes"]?.split(',') ?: return null
        if (hashes.any { !HASH.matches(it) || decodedSize(it) != HASH_BYTES }) return null
        return Audience(messageId, shownAs, include, salt, hashes.toSet())
    }

    /** The list entry of [distinctId] for message [messageId] sent with [salt]. */
    fun hash(messageId: String, salt: String, distinctId: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest("$HASH_PREFIX$messageId|$salt|${distinctId.lowercase()}".toByteArray(Charsets.UTF_8))
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest.copyOf(HASH_BYTES))
    }

    /** Whether this phone, known by [distinctId] (null or blank while unknown), shows [audience]'s message. */
    fun decide(audience: Audience, distinctId: String?): Decision {
        val id = distinctId?.trim()?.takeIf(String::isNotEmpty) ?: return Decision.WAIT
        val listed = hash(audience.messageId, audience.salt, id) in audience.hashes
        return if (listed == audience.include) Decision.SHOW else Decision.SKIP
    }

    /**
     * `notification_received` for a list message this phone has decided to show ([Decision.SHOW]), as
     * [Audience.shownAs] with `targeted`: a phone it skips, or one still waiting, sends nothing.
     */
    fun trackReceived(audience: Audience) =
        AnalyticsHelper.trackNotificationReceived(audience.shownAs, messageId = audience.messageId, targeted = true)

    /** [data] as the ordinary message the listed phones show: of type [Audience.shownAs], without the list. */
    fun ordinary(data: Map<String, String>, audience: Audience): Map<String, String> = data - AUDIENCE_KEYS + ("type" to audience.shownAs)

    private fun decodedSize(value: String): Int = try {
        Base64.getUrlDecoder().decode(value).size
    } catch (_: IllegalArgumentException) {
        -1
    }
}
