package cx.aswin.boxlore.core.catalog.campaign

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * What one read of the `campaign` flag means. PostHog answers `null` when flags aren't loaded, a load
 * failed after a reset, or the flag is disabled or deleted, so `null` is [Unknown], never off.
 */
sealed interface CampaignFlagRead {
    /** Nothing learned: the stored state is kept exactly. */
    data object Unknown : CampaignFlagRead

    /** The flag answered `false`: the campaign is withdrawn. */
    data object Off : CampaignFlagRead

    /**
     * Every alternate needs a newer build (unknown schema or unmet `minVersionCode`), or the chosen one
     * lists only entries this build doesn't know: off, silently.
     */
    data object NotForThisBuild : CampaignFlagRead

    /** The payload is missing, unreadable, too big or breaks a rule: off, reported once per [digest]. */
    data class Invalid(val digest: String, val reason: CampaignRejectReason) : CampaignFlagRead

    /**
     * A spec this build can use. [json] is the chosen spec in canonical form and [digest] its SHA-256,
     * which decides whether content changed.
     */
    data class Valid(val spec: CampaignSpec, val digest: String, val json: String) : CampaignFlagRead

    companion object {
        const val FLAG = "campaign"

        /** The largest payload accepted, in UTF-8 bytes of its canonical form or of the string as sent. */
        const val MAX_PAYLOAD_BYTES = 8 * 1024

        /** The most specs an `alternates` envelope may hold. */
        const val MAX_ALTERNATES = 3

        /**
         * Reads [flag] (PostHog's value without an exposure) and [payload] (a `Map` or a JSON
         * `String`) for a build with [versionCode]. A payload is one spec or `{"alternates": [...]}`,
         * newest shape first: the first alternate with a known schema and a met `minVersionCode` is
         * chosen and validated strictly, and a broken choice never falls back to an older alternate.
         */
        fun interpret(flag: Any?, payload: Any?, versionCode: Int): CampaignFlagRead {
            if (flag == null) return Unknown
            if (flag == false) return Off
            val element = CampaignJson.toElement(payload) ?: return Invalid(rawDigest(payload), CampaignRejectReason.INVALID_PAYLOAD)
            val canonical = runCatching { CampaignJson.canonical(element) }.getOrNull()
                ?: return Invalid(rawDigest(payload), CampaignRejectReason.INVALID_PAYLOAD)
            val digest = CampaignJson.sha256Hex(canonical)
            val tooBig = canonical.toByteArray().size > MAX_PAYLOAD_BYTES ||
                (payload is String && payload.toByteArray().size > MAX_PAYLOAD_BYTES)
            if (tooBig) return Invalid(digest, CampaignRejectReason.TOO_BIG)
            val candidates = candidates(element) ?: return Invalid(digest, CampaignRejectReason.INVALID_PAYLOAD)
            val chosen = candidates.firstOrNull { usableBy(it, versionCode) } ?: return NotForThisBuild
            val spec = CampaignSpecParser.parse(chosen).getOrNull() ?: return Invalid(digest, CampaignRejectReason.INVALID_PAYLOAD)
            // Only entries a newer build knows: nothing for this one to show.
            if (spec.entries.isEmpty()) return NotForThisBuild
            val json = CampaignJson.canonical(chosen)
            return Valid(spec, CampaignJson.sha256Hex(json), json)
        }

        /** The specs in [element]: itself, or an `alternates` array of 1 to [MAX_ALTERNATES] objects. */
        private fun candidates(element: JsonElement): List<JsonObject>? {
            if (element !is JsonObject) return null
            val alternates = element["alternates"] ?: return listOf(element)
            if (alternates !is JsonArray || alternates.size !in 1..MAX_ALTERNATES) return null
            return alternates.map { it as? JsonObject ?: return null }
        }

        /**
         * Whether this build should pick [candidate]: schema 1, and `minVersionCode` absent, met or
         * malformed (a malformed one is chosen so strict validation rejects it).
         */
        private fun usableBy(candidate: JsonObject, versionCode: Int): Boolean {
            val schema = (candidate["schema"] as? JsonPrimitive)?.takeUnless { it.isString }?.content?.toBigDecimalOrNull()
            if (schema == null || schema.compareTo(CampaignSpecParser.SCHEMA.toBigDecimal()) != 0) return false
            val minVersion = candidate["minVersionCode"] as? JsonPrimitive ?: return true
            val needed = minVersion.takeUnless { it.isString }?.content?.toBigDecimalOrNull() ?: return true
            // Only a positive whole number in Int range may skip a candidate; anything else goes to strict validation.
            val whole = runCatching { needed.intValueExact() }.getOrNull()?.takeIf { it >= 1 } ?: return true
            return whole <= versionCode
        }

        private fun rawDigest(payload: Any?): String = CampaignJson.sha256Hex(payload?.toString() ?: "")
    }
}

/** Why a payload or its files were refused; [wire] is the analytics `reason`. */
enum class CampaignRejectReason(val wire: String) {
    INVALID_PAYLOAD("invalid_payload"),
    TOO_BIG("too_big"),
    ASSET_HASH("asset_hash"),
    ASSET_SIZE("asset_size"),
    ASSET_TYPE("asset_type"),
    ART_LIMITS("art_limits"),
}
