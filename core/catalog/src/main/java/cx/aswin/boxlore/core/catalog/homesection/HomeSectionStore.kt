package cx.aswin.boxlore.core.catalog.homesection

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * The phone's last Home section answer for [key], kept across process death. Times are the
 * device clock's epoch ms.
 */
data class HomeSectionRecord(
    val key: HomeSectionKey,
    /** The answer's `ETag`, sent as `If-None-Match` for the same content. */
    val etag: String? = null,
    /** The answer's body (JSON), as parsed and encoded again; null before the first answer. */
    val body: String? = null,
    val receivedAtMs: Long = 0L,
    val expiresAtMs: Long = 0L,
    val endsAtMs: Long = 0L,
    val refusal: Refusal? = null,
    val backoff: Backoff? = null,
) {
    /** Built-in until [untilMs]: a 4xx answer, a clock mismatch or a zone the server can't place. */
    data class Refusal(val status: String, val untilMs: Long)

    /** [failures] in a row; no request before [notBeforeMs]. */
    data class Backoff(val failures: Int, val notBeforeMs: Long)
}

/**
 * [HomeSectionRecord] in one small JSON file under `noBackupFilesDir` ([FILE_NAME]), so a backup
 * or device transfer never carries another phone's answer. Each write goes to a temporary file that
 * replaces the old one, so a crash mid-write leaves the previous record. An unreadable file counts
 * as no record; a failed write keeps the old one.
 */
class HomeSectionStore(private val file: File) {
    @Synchronized
    fun read(): HomeSectionRecord? = runCatching {
        if (!file.isFile) return null
        decode(json.parseToJsonElement(file.readText()).jsonObject)
    }.getOrNull()

    @Synchronized
    fun write(record: HomeSectionRecord) {
        runCatching {
            file.parentFile?.mkdirs()
            val temp = File(file.parentFile, "${file.name}.tmp")
            try {
                temp.writeText(encode(record).toString())
                Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } finally {
                Files.deleteIfExists(temp.toPath())
            }
        }
    }

    companion object {
        /** The stable file name under `noBackupFilesDir`. */
        const val FILE_NAME = "home_section_v1.json"
        private const val VERSION = 1
        private val json = Json { ignoreUnknownKeys = true }

        internal fun encode(record: HomeSectionRecord): JsonObject = buildJsonObject {
            put("v", VERSION)
            put(
                "key",
                buildJsonObject {
                    put("zone", record.key.zone)
                    put("offsetMinutes", record.key.offsetMinutes)
                    put("country", record.key.country)
                    put("languages", record.key.languages)
                    put("englishOff", record.key.englishOff)
                    put("appVersion", record.key.appVersion)
                },
            )
            record.etag?.let { put("etag", it) }
            record.body?.let { put("body", it) }
            put("receivedAt", record.receivedAtMs)
            put("expiresAt", record.expiresAtMs)
            put("endsAt", record.endsAtMs)
            record.refusal?.let { refusal ->
                put(
                    "refusal",
                    buildJsonObject {
                        put("status", refusal.status)
                        put("until", refusal.untilMs)
                    },
                )
            }
            record.backoff?.let { backoff ->
                put(
                    "backoff",
                    buildJsonObject {
                        put("failures", backoff.failures)
                        put("notBefore", backoff.notBeforeMs)
                    },
                )
            }
        }

        internal fun decode(root: JsonObject): HomeSectionRecord? {
            if (root.int("v") != VERSION) return null
            val key = root["key"]?.jsonObject?.let(::decodeKey) ?: return null
            return HomeSectionRecord(
                key = key,
                etag = root.string("etag"),
                body = root.string("body"),
                receivedAtMs = root.long("receivedAt") ?: 0L,
                expiresAtMs = root.long("expiresAt") ?: 0L,
                endsAtMs = root.long("endsAt") ?: 0L,
                refusal = root["refusal"]?.jsonObject?.let { HomeSectionRecord.Refusal(it.string("status") ?: return null, it.long("until") ?: 0L) },
                backoff = root["backoff"]?.jsonObject?.let { HomeSectionRecord.Backoff(it.int("failures") ?: 0, it.long("notBefore") ?: 0L) },
            )
        }

        private fun decodeKey(key: JsonObject): HomeSectionKey? = HomeSectionKey(
            zone = key.string("zone") ?: return null,
            offsetMinutes = key.int("offsetMinutes") ?: return null,
            country = key.string("country") ?: return null,
            languages = key.string("languages") ?: return null,
            englishOff = (key["englishOff"] as? JsonPrimitive)?.booleanOrNull ?: return null,
            appVersion = key.string("appVersion") ?: return null,
        )

        private fun JsonObject.string(name: String): String? = (this[name] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

        private fun JsonObject.int(name: String): Int? = (this[name] as? JsonPrimitive)?.intOrNull

        private fun JsonObject.long(name: String): Long? = this[name]?.jsonPrimitive?.longOrNull
    }
}
