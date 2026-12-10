package cx.aswin.boxlore.campaign

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

/** One page-to-app message that passed the envelope checks. */
internal data class CampaignRequest(val id: String, val type: String, val args: JsonObject)

/** Why a call was refused; [wire] is what the page reads. */
internal enum class CampaignBridgeError(val wire: String) {
    UNSUPPORTED("unsupported"),
    INVALID_ARGS("invalid_args"),
    NOT_ALLOWED("not_allowed"),
    RATE_LIMITED("rate_limited"),
    BUSY("busy"),
    FAILED("failed"),
}

/**
 * The bridge's wire format (version 1). The page posts `{"v":1,"id":"…","type":"…","args":{…}}` to
 * `BoxloreCampaign.postMessage`; the app answers with `{"v":1,"id":"…","ok":true,"result":{…}}` or
 * `{"v":1,"id":"…","ok":false,"error":"<code>"}`, and pushes `{"v":1,"event":"environment","data":{…}}`.
 * Parsing is defensive, like the Turnstile bridge: a size cap, JSON objects only, plain call ids.
 */
internal object CampaignBridgeProtocol {
    /** The JavaScript object the page posts to. */
    const val BRIDGE_NAME = "BoxloreCampaign"

    /** The only origin allowed to load in the web view and post to the bridge. */
    const val ORIGIN = "https://boxlore.in"

    const val VERSION = 1
    const val MAX_MESSAGE_LENGTH = 4_096
    private val CALL_ID = Regex("^[A-Za-z0-9-]{1,36}$")
    private val TYPE = Regex("^[A-Za-z]{1,32}$")
    private val json = Json { ignoreUnknownKeys = true }

    /** The outcome of reading one message. */
    sealed interface Parsed {
        data class Request(val request: CampaignRequest) : Parsed

        /** A readable call id with a broken envelope: answered `unsupported`. */
        data class Unsupported(val id: String) : Parsed

        /** Not even a call id: dropped without an answer. */
        data object Unreadable : Parsed
    }

    fun parse(message: String?): Parsed {
        if (message.isNullOrBlank() || message.length > MAX_MESSAGE_LENGTH) return Parsed.Unreadable
        val body = runCatching { json.parseToJsonElement(message) }.getOrNull() as? JsonObject ?: return Parsed.Unreadable
        val id = body.string("id")?.takeIf(CALL_ID::matches) ?: return Parsed.Unreadable
        val version = (body["v"] as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull
        val type = body.string("type")?.takeIf(TYPE::matches)
        val args = body["args"] ?: JsonObject(emptyMap())
        if (version != VERSION || type == null || args !is JsonObject) return Parsed.Unsupported(id)
        return Parsed.Request(CampaignRequest(id, type, args))
    }

    fun ok(id: String, result: JsonObject = JsonObject(emptyMap())): String =
        buildJsonObject {
            put("v", VERSION)
            put("id", id)
            put("ok", true)
            put("result", result)
        }.toString()

    fun error(id: String, error: CampaignBridgeError): String =
        buildJsonObject {
            put("v", VERSION)
            put("id", id)
            put("ok", false)
            put("error", error.wire)
        }.toString()

    /** An app-to-page event, such as `environment`. */
    fun event(name: String, data: JsonElement): String =
        buildJsonObject {
            put("v", VERSION)
            put("event", name)
            put("data", data)
        }.toString()
}

/** A string field, or null when missing or not a string. */
internal fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
