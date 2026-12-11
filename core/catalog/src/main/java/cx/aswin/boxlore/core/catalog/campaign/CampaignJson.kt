package cx.aswin.boxlore.core.catalog.campaign

import java.math.BigDecimal
import java.security.MessageDigest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * JSON helpers for campaign payloads. PostHog hands a flag payload over as a `Map` (numbers as
 * doubles) or as a JSON `String`; both become the same [JsonElement] tree, and [canonical] writes it
 * the same way either way (keys sorted, no whitespace, whole numbers without a decimal point), so the
 * digest of one spec never depends on how it arrived.
 */
internal object CampaignJson {
    /** Deeper nesting than any campaign spec needs is refused. */
    private const val MAX_DEPTH = 16

    /** Numbers with more digits than this either side of the point are refused, never expanded. */
    private const val MAX_NUMBER_DIGITS = 20

    private val json = Json { isLenient = false }

    /** [payload] as a JSON tree, or null when it is neither a JSON string nor a JSON-shaped value. */
    fun toElement(payload: Any?): JsonElement? =
        runCatching {
            when (payload) {
                null -> null
                is String -> json.parseToJsonElement(payload)
                else -> fromValue(payload, depth = 0)
            }
        }.getOrNull()

    /** The canonical form of [element]; throws [IllegalArgumentException] for a value no spec can hold. */
    fun canonical(element: JsonElement): String = StringBuilder().also { write(element, it, depth = 0) }.toString()

    /** Lowercase hex SHA-256 of [text] as UTF-8. */
    fun sha256Hex(text: String): String = sha256Hex(text.toByteArray(Charsets.UTF_8))

    fun sha256Hex(bytes: ByteArray): String = hex(MessageDigest.getInstance("SHA-256").digest(bytes))

    fun hex(digest: ByteArray): String = digest.joinToString("") { "%02x".format(it.toInt() and 0xff) }

    private fun fromValue(value: Any?, depth: Int): JsonElement {
        require(depth <= MAX_DEPTH) { "too deep" }
        return when (value) {
            null -> JsonNull
            is JsonElement -> value
            is String -> JsonPrimitive(value)
            is Boolean -> JsonPrimitive(value)
            is Number -> JsonPrimitive(BigDecimal(canonicalNumber(value.toString())))
            is Map<*, *> ->
                JsonObject(
                    value.entries.associate { (key, item) ->
                        require(key is String) { "non-string key" }
                        key to fromValue(item, depth + 1)
                    },
                )
            is Iterable<*> -> JsonArray(value.map { fromValue(it, depth + 1) })
            is Array<*> -> JsonArray(value.map { fromValue(it, depth + 1) })
            else -> throw IllegalArgumentException("unsupported value")
        }
    }

    private fun write(element: JsonElement, out: StringBuilder, depth: Int) {
        require(depth <= MAX_DEPTH) { "too deep" }
        when (element) {
            is JsonNull -> out.append("null")
            is JsonPrimitive ->
                when {
                    element.isString -> out.append(JsonPrimitive(element.content).toString())
                    element.content == "true" || element.content == "false" -> out.append(element.content)
                    else -> out.append(canonicalNumber(element.content))
                }
            is JsonArray -> {
                out.append('[')
                element.forEachIndexed { index, item ->
                    if (index > 0) out.append(',')
                    write(item, out, depth + 1)
                }
                out.append(']')
            }
            is JsonObject -> {
                out.append('{')
                element.keys.sorted().forEachIndexed { index, key ->
                    if (index > 0) out.append(',')
                    out.append(JsonPrimitive(key).toString()).append(':')
                    write(element.getValue(key), out, depth + 1)
                }
                out.append('}')
            }
        }
    }

    /** `1`, `1.0` and `1e0` all become `1`; `7.580` becomes `7.58`. */
    private fun canonicalNumber(raw: String): String {
        val value = BigDecimal(raw).stripTrailingZeros()
        val integerDigits = value.precision() - value.scale()
        require(integerDigits <= MAX_NUMBER_DIGITS && value.scale() <= MAX_NUMBER_DIGITS) { "number out of range" }
        return if (value.signum() == 0) "0" else value.toPlainString()
    }
}
