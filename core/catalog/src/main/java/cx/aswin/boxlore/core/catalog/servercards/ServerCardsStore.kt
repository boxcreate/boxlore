package cx.aswin.boxlore.core.catalog.servercards

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/**
 * The phone's last good cards document and when to ask again. Times are the device clock's epoch ms.
 */
data class ServerCardsRecord(
    /** The last good document's `ETag`, sent as `If-None-Match`. */
    val etag: String? = null,
    /** The last good document as the server sent it; null before the first one. */
    val body: String? = null,
    val receivedAtMs: Long = 0L,
    /** No request before this while the document holds. */
    val expiresAtMs: Long = 0L,
    /** Failures in a row, and no request before [notBeforeMs]. */
    val failures: Int = 0,
    val notBeforeMs: Long = 0L,
)

/**
 * [ServerCardsRecord] in one small JSON file under `noBackupFilesDir` ([FILE_NAME]), so a backup or
 * device transfer never carries another phone's copy. Each write goes to a temporary file that
 * replaces the old one, so a crash mid-write leaves the previous record. An unreadable file counts as
 * no record; a failed write keeps the old one.
 */
class ServerCardsStore(private val file: File) {
    @Synchronized
    fun read(): ServerCardsRecord? = runCatching {
        if (!file.isFile) return null
        decode(json.parseToJsonElement(file.readText()).jsonObject)
    }.getOrNull()

    @Synchronized
    fun write(record: ServerCardsRecord) {
        writeAtomically(file, encode(record).toString())
    }

    companion object {
        /** The stable file name under `noBackupFilesDir`. */
        const val FILE_NAME = "server_cards_v1.json"
        private const val VERSION = 1
        private val json = Json { ignoreUnknownKeys = true }

        internal fun encode(record: ServerCardsRecord): JsonObject = buildJsonObject {
            put("v", VERSION)
            record.etag?.let { put("etag", it) }
            record.body?.let { put("body", it) }
            put("receivedAt", record.receivedAtMs)
            put("expiresAt", record.expiresAtMs)
            put("failures", record.failures)
            put("notBefore", record.notBeforeMs)
        }

        internal fun decode(root: JsonObject): ServerCardsRecord? {
            if (root.int("v") != VERSION) return null
            return ServerCardsRecord(
                etag = root.string("etag"),
                body = root.string("body"),
                receivedAtMs = root.long("receivedAt") ?: 0L,
                expiresAtMs = root.long("expiresAt") ?: 0L,
                failures = root.int("failures") ?: 0,
                notBeforeMs = root.long("notBefore") ?: 0L,
            )
        }
    }
}

/** Writes [text] to a temporary file beside [file] that then replaces it; a failure leaves [file] as it was. */
internal fun writeAtomically(file: File, text: String) {
    runCatching {
        file.parentFile?.mkdirs()
        val temp = File(file.parentFile, "${file.name}.tmp")
        try {
            temp.writeText(text)
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } finally {
            Files.deleteIfExists(temp.toPath())
        }
    }
}
