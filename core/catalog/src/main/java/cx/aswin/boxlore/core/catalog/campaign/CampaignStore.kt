package cx.aswin.boxlore.core.catalog.campaign

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * [CampaignState] in one small JSON file ([FILE_NAME] under `noBackupFilesDir/campaign`), so a backup
 * or device transfer never brings another phone's campaign. Each write replaces the file through a
 * temporary one, so a crash mid-write keeps the previous state. An unreadable file is an empty state,
 * and a stored spec that no longer passes [CampaignSpecParser] is dropped.
 */
class CampaignStore(private val file: File) {
    @Synchronized
    fun read(): CampaignState =
        runCatching {
            if (!file.isFile) return CampaignState()
            decode(json.parseToJsonElement(file.readText()).jsonObject)
        }.getOrDefault(CampaignState())

    /** Writes [state]; false when it could not be saved, so the caller keeps its last saved state. */
    @Synchronized
    fun write(state: CampaignState): Boolean =
        runCatching {
            file.parentFile?.mkdirs()
            val temp = File(file.parentFile, "${file.name}.tmp")
            try {
                temp.writeText(encode(state).toString())
                Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } finally {
                runCatching { Files.deleteIfExists(temp.toPath()) }
            }
        }.isSuccess

    companion object {
        /** The stable folder under `noBackupFilesDir`. */
        const val DIRECTORY = "campaign"

        /** The stable state file inside [DIRECTORY]. */
        const val FILE_NAME = "state.json"

        private const val VERSION = 1
        private val json = Json { ignoreUnknownKeys = true }

        internal fun encode(state: CampaignState): JsonObject =
            buildJsonObject {
                put("v", VERSION)
                put("records", buildJsonArray { state.records.forEach { add(encodeRecord(it)) } })
                state.downloadDelayMs?.let { put("downloadDelayMs", it) }
                put("reported", buildJsonArray { state.reportedRejections.forEach { add(JsonPrimitive(it)) } })
                state.lastRejection?.let { rejection ->
                    put(
                        "lastRejection",
                        buildJsonObject {
                            put("digest", rejection.digest)
                            put("reason", rejection.reason.wire)
                            put("atMs", rejection.atMs)
                        },
                    )
                }
                put("shown", buildJsonArray { state.shown.sorted().forEach { add(JsonPrimitive(it)) } })
                put("hints", buildJsonObject { state.hintsShown.forEach { (digest, count) -> put(digest, count) } })
                put("listeners", buildJsonObject { state.listeners.forEach { (id, listener) -> put(id, encodeListener(listener)) } })
            }

        private fun encodeListener(listener: CampaignListener): JsonObject =
            buildJsonObject {
                put("sessions", listener.sessions)
                put("opened", listener.opened)
                put("hero", listener.hero.wire)
                put("pillHidden", listener.pillHidden)
                put("capReported", listener.capReported)
            }

        /** A stored listener; each field this build can't read is its default, never a crash. */
        private fun decodeListener(source: JsonObject): CampaignListener =
            CampaignListener(
                sessions = source.long("sessions")?.toInt()?.coerceAtLeast(0) ?: 0,
                opened = source.flag("opened"),
                hero = CampaignHeroOutcome.fromWire(source.string("hero")) ?: CampaignHeroOutcome.FIRST,
                pillHidden = source.flag("pillHidden"),
                capReported = source.flag("capReported"),
            )

        /** [key] as a boolean; false when missing or not a boolean (an object or array included). */
        private fun JsonObject.flag(key: String): Boolean = (this[key] as? JsonPrimitive)?.booleanOrNull ?: false

        private fun encodeRecord(record: CampaignRecord): JsonObject =
            buildJsonObject {
                put("id", record.key.id)
                put("rev", record.key.rev)
                put("digest", record.key.digest)
                put("spec", record.json)
                put("status", record.status.wire)
                put("learnedAtMs", record.learnedAtMs)
                put("missingUntilMs", record.missingUntilMs)
                put("attemptDay", record.attemptDay)
                put("attempts", record.attempts)
                record.art?.let { put("art", it.wire) }
                record.heroArt?.let { put("heroArt", it.wire) }
                record.pillArt?.let { put("pillArt", it.wire) }
                record.probe?.let { probe ->
                    put("probePassed", probe.passed)
                    probe.webViewVersion?.let { put("probeWebView", it) }
                }
                put("changedWithoutRev", record.changedWithoutRev)
            }

        internal fun decode(source: JsonObject): CampaignState {
            if (source.long("v") != VERSION.toLong()) return CampaignState()
            val records = (source["records"] as? JsonArray).orEmpty().mapNotNull { item -> (item as? JsonObject)?.let(::decodeRecord) }
            val lastRejection =
                (source["lastRejection"] as? JsonObject)?.let { rejection ->
                    val reason = CampaignRejectReason.entries.firstOrNull { it.wire == rejection.string("reason") }
                    val digest = rejection.string("digest")
                    if (reason != null && digest != null) CampaignRejection(digest, reason, rejection.long("atMs") ?: 0L) else null
                }
            return CampaignState(
                records = records,
                downloadDelayMs = source.long("downloadDelayMs"),
                reportedRejections = source.strings("reported"),
                lastRejection = lastRejection,
                shown = source.strings("shown").toSet(),
                hintsShown =
                (source["hints"] as? JsonObject).orEmpty().mapNotNull { (digest, count) ->
                    (count as? JsonPrimitive)?.intOrNull?.let { digest to it }
                }.toMap(),
                listeners =
                (source["listeners"] as? JsonObject).orEmpty().mapNotNull { (id, listener) ->
                    (listener as? JsonObject)?.let { id to decodeListener(it) }
                }.toMap(),
            )
        }

        private fun decodeRecord(source: JsonObject): CampaignRecord? {
            val specJson = source.string("spec") ?: return null
            val element = CampaignJson.toElement(specJson) as? JsonObject ?: return null
            val spec = CampaignSpecParser.parse(element).getOrNull() ?: return null
            val digest = source.string("digest") ?: return null
            val status = CampaignStatus.fromWire(source.string("status")) ?: return null
            if (spec.id != source.string("id") || CampaignJson.sha256Hex(specJson) != digest) return null
            val probePassed = (source["probePassed"] as? JsonPrimitive)?.booleanOrNull
            return CampaignRecord(
                key = CampaignSpecKey(spec.id, spec.rev, digest),
                json = specJson,
                spec = spec,
                status = status,
                learnedAtMs = source.long("learnedAtMs") ?: 0L,
                missingUntilMs = source.long("missingUntilMs") ?: 0L,
                attemptDay = source.long("attemptDay") ?: -1L,
                attempts = source.long("attempts")?.toInt() ?: 0,
                art = CampaignArtCheck.fromWire(source.string("art")),
                heroArt = CampaignArtCheck.fromWire(source.string("heroArt")),
                pillArt = CampaignArtCheck.fromWire(source.string("pillArt")),
                probe = probePassed?.let { CampaignProbe(it, source.long("probeWebView")) },
                changedWithoutRev = source.flag("changedWithoutRev"),
            )
        }

        private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

        private fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull

        private fun JsonObject.strings(key: String): List<String> =
            (this[key] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
    }
}
