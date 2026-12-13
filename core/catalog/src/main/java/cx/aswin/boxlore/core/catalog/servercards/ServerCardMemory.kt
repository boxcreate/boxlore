package cx.aswin.boxlore.core.catalog.servercards

import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * What the listener did with cards: the ids they hid ([dismissed], oldest first, every place and
 * every rev) and which card, rev and place already reported a view on [viewedDay].
 */
data class ServerCardMemoryState(
    val dismissed: List<String> = emptyList(),
    /** The device's local date (ISO, `2026-12-13`) the [viewed] keys belong to. */
    val viewedDay: String? = null,
    val viewed: Set<String> = emptySet(),
)

/**
 * [ServerCardMemoryState] in one small JSON file under `noBackupFilesDir` ([FILE_NAME]), written the
 * same crash-safe way as [ServerCardsStore]. It keeps the last [MAX_DISMISSED] hidden ids, far more
 * than a document ever holds.
 */
class ServerCardMemory(private val file: File) {
    @Synchronized
    fun read(): ServerCardMemoryState = runCatching {
        if (!file.isFile) return ServerCardMemoryState()
        decode(json.parseToJsonElement(file.readText()).jsonObject)
    }.getOrNull() ?: ServerCardMemoryState()

    @Synchronized
    fun write(state: ServerCardMemoryState) {
        writeAtomically(file, encode(state).toString())
    }

    companion object {
        /** The stable file name under `noBackupFilesDir`. */
        const val FILE_NAME = "server_cards_memory_v1.json"
        const val MAX_DISMISSED = 200
        private const val VERSION = 1
        private val json = Json { ignoreUnknownKeys = true }

        /** The key a view is remembered under for the day. */
        fun viewKey(id: String, rev: Int, place: String): String = "$id|$rev|$place"

        internal fun encode(state: ServerCardMemoryState): JsonObject = buildJsonObject {
            put("v", VERSION)
            putJsonArray("dismissed") { state.dismissed.takeLast(MAX_DISMISSED).forEach { add(JsonPrimitive(it)) } }
            state.viewedDay?.let { day ->
                putJsonObject("viewed") {
                    put("day", day)
                    putJsonArray("keys") { state.viewed.forEach { add(JsonPrimitive(it)) } }
                }
            }
        }

        internal fun decode(root: JsonObject): ServerCardMemoryState? {
            if (root.int("v") != VERSION) return null
            val viewed = root["viewed"] as? JsonObject
            return ServerCardMemoryState(
                dismissed = (root["dismissed"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.takeIf(JsonPrimitive::isString)?.content },
                viewedDay = viewed?.string("day"),
                viewed = (viewed?.get("keys") as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.takeIf(JsonPrimitive::isString)?.content }.toSet(),
            )
        }
    }
}
