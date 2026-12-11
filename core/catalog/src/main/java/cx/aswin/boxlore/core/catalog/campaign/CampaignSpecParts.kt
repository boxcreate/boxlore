package cx.aswin.boxlore.core.catalog.campaign

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The text, file and colour parts every section of a spec shares; any broken rule throws. */
internal object CampaignSpecParts {
    private val SHA256 = Regex("^[0-9a-f]{64}$")
    private val COLOR = Regex("^#[0-9A-Fa-f]{6}$")
    private val LINE_BREAKS = setOf('\n', '\r', '\u000B', '\u000C', '\u0085', '\u2028', '\u2029')

    /** A file of campaign [id]: an allowed address, its hash and a size from 1 to [maxBytes]. */
    fun asset(source: JsonObject, id: String, kind: CampaignAssetKind, maxBytes: Int): CampaignAsset {
        val url = source.string("url")
        require(CampaignUrlRules.isAssetUrl(url, id)) { "asset url not allowed" }
        val sha256 = source.string("sha256")
        require(SHA256.matches(sha256)) { "sha256 must be 64 lowercase hex digits" }
        val bytes = source.int("bytes")
        require(bytes in 1..maxBytes) { "asset over its size limit" }
        return CampaignAsset(url = url, sha256 = sha256, bytes = bytes, kind = kind)
    }

    fun text(source: JsonObject, key: String, maxLength: Int): CampaignText =
        requireNotNull(optText(source, key, maxLength)) { "$key is required" }

    /**
     * A language map: every key a language tag (compared lowercased, each once), `en` present, every
     * value non-empty and at most [maxLength] characters once control and bidi characters are gone.
     * A [singleLine] text with a line break in any language is refused.
     */
    fun optText(source: JsonObject, key: String, maxLength: Int, singleLine: Boolean = false): CampaignText? {
        val map = source.optObj(key) ?: return null
        val values = LinkedHashMap<String, String>()
        map.forEach { (rawTag, value) ->
            val tag = rawTag.lowercase(java.util.Locale.ROOT)
            require(CampaignText.isLanguageTag(tag) && tag !in values) { "$key has a bad language tag" }
            require(value is JsonPrimitive && value.isString) { "$key values must be strings" }
            require(!singleLine || value.content.none { it in LINE_BREAKS }) { "$key must be one line" }
            val text = CampaignText.sanitize(value.content)
            require(text.isNotEmpty() && CampaignText.length(text) <= maxLength) { "$key text empty or too long" }
            values[tag] = text
        }
        require(CampaignText.ENGLISH in values) { "$key needs en" }
        return CampaignText(values)
    }

    /** `#RRGGBB` as `0xRRGGBB`, or null when absent. */
    fun seed(source: JsonObject): Int? = color(source, "seed")

    /** The opaque colour `#RRGGBB` at [key] as `0xRRGGBB`, or null when absent. */
    fun color(source: JsonObject, key: String): Int? {
        val raw = source.optString(key) ?: return null
        require(COLOR.matches(raw)) { "$key must be #RRGGBB" }
        return raw.substring(1).toInt(radix = 16)
    }

    /** A point from 0 to 1 each way; the centre when absent. */
    fun focus(source: JsonObject?): CampaignFocus {
        if (source == null) return CampaignFocus.CENTER
        val x = source.optDouble("x") ?: CampaignFocus.CENTER.x
        val y = source.optDouble("y") ?: CampaignFocus.CENTER.y
        require(x in 0.0..1.0 && y in 0.0..1.0) { "focus out of range" }
        return CampaignFocus(x, y)
    }
}
