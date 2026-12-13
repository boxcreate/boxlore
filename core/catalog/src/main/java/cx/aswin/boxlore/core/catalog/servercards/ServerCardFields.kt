package cx.aswin.boxlore.core.catalog.servercards

import cx.aswin.boxlore.core.catalog.campaign.CampaignText
import cx.aswin.boxlore.core.model.ServerCardImage
import java.net.URI
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.floatOrNull

/**
 * A card's words by language, drawn as plain text: the same rules and fallback as a campaign's
 * ([CampaignText]): the listener's language tag, then its bare language, then `en`.
 */
internal object ServerCardText {
    /**
     * The language map in [element], or null when it has no English, or any of its words are blank
     * or longer than [max] characters once control and bidi characters are gone. Entries under a key
     * that isn't a language tag are ignored.
     */
    fun read(element: JsonElement?, max: Int): CampaignText? {
        val map = element as? JsonObject ?: return null
        val words = mutableMapOf<String, String>()
        for ((key, value) in map) {
            val tag = key.trim().lowercase()
            if (!CampaignText.isLanguageTag(tag)) continue
            val text = (value as? JsonPrimitive)?.takeIf(JsonPrimitive::isString)?.content?.let(CampaignText::sanitize) ?: return null
            if (text.isEmpty() || CampaignText.length(text) > max) return null
            words[tag] = text
        }
        return words.takeIf { CampaignText.ENGLISH in it }?.let(::CampaignText)
    }
}

/** A card's picture: `https` on one of [ServerCardsParser.IMAGE_HOSTS], with a width-to-height ratio from 1 to 3. */
internal object ServerCardImageRules {
    private const val URL_MAX = 512

    fun read(element: JsonElement): ServerCardImage? {
        val image = element as? JsonObject ?: return null
        val url = image.string("url")?.takeIf(::isImageUrl) ?: return null
        val ratio = (image["aspectRatio"] as? JsonPrimitive)?.takeUnless(JsonPrimitive::isString)?.floatOrNull ?: return null
        if (ratio.isNaN() || ratio < ServerCardsParser.MIN_ASPECT || ratio > ServerCardsParser.MAX_ASPECT) return null
        return ServerCardImage(url, ratio)
    }

    /** `https`, an allowed host, no user info, port, query or fragment, and no whitespace or backslash. */
    fun isImageUrl(url: String): Boolean {
        if (url.length > URL_MAX || url.any { it.isWhitespace() || it == '\\' }) return false
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        val plain = uri.rawUserInfo == null && uri.port == -1 && uri.rawQuery == null && uri.rawFragment == null
        return uri.scheme == "https" && uri.host?.lowercase() in ServerCardsParser.IMAGE_HOSTS && plain && !uri.rawPath.isNullOrEmpty()
    }
}
