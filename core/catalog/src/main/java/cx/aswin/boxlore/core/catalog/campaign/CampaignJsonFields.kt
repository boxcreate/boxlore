package cx.aswin.boxlore.core.catalog.campaign

import java.math.BigDecimal
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Strict field reads for [CampaignSpecParser]. A wrong type or a missing required field throws
 * [IllegalArgumentException], which rejects the whole spec. A JSON `null` counts as missing.
 */
internal fun JsonObject.present(key: String): JsonElement? = this[key]?.takeUnless { it is JsonNull }

internal fun JsonObject.string(key: String): String = requireNotNull(optString(key)) { "$key is required" }

internal fun JsonObject.optString(key: String): String? {
    val value = present(key) ?: return null
    require(value is JsonPrimitive && value.isString) { "$key must be a string" }
    return value.content
}

internal fun JsonObject.int(key: String): Int = requireNotNull(optInt(key)) { "$key is required" }

/** A whole number in `Int` range; `36.0` (how PostHog's maps carry numbers) counts as `36`. */
internal fun JsonObject.optInt(key: String): Int? {
    val number = optNumber(key) ?: return null
    val whole = runCatching { number.stripTrailingZeros().intValueExact() }.getOrNull()
    return requireNotNull(whole) { "$key must be a whole number" }
}

internal fun JsonObject.double(key: String): Double = requireNotNull(optNumber(key)) { "$key is required" }.toDouble()

internal fun JsonObject.optDouble(key: String): Double? = optNumber(key)?.toDouble()

private fun JsonObject.optNumber(key: String): BigDecimal? {
    val value = present(key) ?: return null
    require(value is JsonPrimitive && !value.isString) { "$key must be a number" }
    return requireNotNull(value.content.toBigDecimalOrNull()) { "$key must be a number" }
}

internal fun JsonObject.obj(key: String): JsonObject = requireNotNull(optObj(key)) { "$key is required" }

internal fun JsonObject.optObj(key: String): JsonObject? {
    val value = present(key) ?: return null
    require(value is JsonObject) { "$key must be an object" }
    return value
}

internal fun JsonObject.array(key: String): JsonArray {
    val value = requireNotNull(present(key)) { "$key is required" }
    require(value is JsonArray) { "$key must be an array" }
    return value
}
