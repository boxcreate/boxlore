package cx.aswin.boxlore.core.catalog.servercards

import cx.aswin.boxlore.core.model.ServerCardColor
import cx.aswin.boxlore.core.model.ServerCardPlace
import java.time.Instant
import java.time.OffsetDateTime
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

/**
 * Reads the server cards document forgivingly, one card at a time: a card that breaks a rule is
 * skipped and the rest still show. The rules are the document contract's:
 *
 * - The document is an object with `schema` 1; another schema has no cards this build can read.
 *   At most [MAX_CARDS] are read, in order; a repeated id keeps its first card.
 * - Each card needs an [ID] id, `rev` of at least 1, a place this build knows, an English title, and
 *   `startsAt` before `endsAt` (ISO-8601 with an offset) at most [MAX_SPAN_DAYS] days apart.
 * - Unknown `style` draws as standard; an unknown `color` draws as surface; `dismissible` is true
 *   when left out. A button whose label or link is unusable is dropped; any other bad field skips
 *   the card.
 */
object ServerCardsParser {
    const val SCHEMA = 1
    const val MAX_CARDS = 20
    const val MAX_BUTTONS = 2
    const val MAX_SPAN_DAYS = 120L
    const val TITLE_MAX = 60
    const val BODY_MAX = 160
    const val LABEL_MAX = 24
    const val MIN_ASPECT = 1.0f
    const val MAX_ASPECT = 3.0f
    private const val LINK_MAX = 512
    private const val DAY_MS = 24 * 60 * 60 * 1000L

    /** Card ids: lowercase letters, digits and dashes, 3 to 40 long. */
    val ID = Regex("^[a-z0-9][a-z0-9-]{2,39}$")
    private val COUNTRY = Regex("^[a-z]{2}$")
    private val LANGUAGE = Regex("^[a-z]{2,3}$")

    /** Hosts a card's picture may come from; shipped in the app, so a document can never widen it. */
    val IMAGE_HOSTS: Set<String> = setOf("boxlore.in", "assets.boxlore.in")

    private val json = Json { ignoreUnknownKeys = true }

    /** The document in [body], or null when it isn't a cards document at all (a failure, not an empty list). */
    fun parse(body: String): ServerCardsDocument? {
        val root = runCatching { json.parseToJsonElement(body) }.getOrNull() as? JsonObject ?: return null
        val schema = (root["schema"] as? JsonPrimitive)?.intOrNull ?: return null
        val validUntil = root.string("validUntil")?.let(::instantMs)
        val degraded = (root["degraded"] as? JsonPrimitive)?.booleanOrNull == true
        if (schema != SCHEMA) return ServerCardsDocument(emptyList(), validUntil, degraded)
        val entries = (root["cards"] as? JsonArray).orEmpty().take(MAX_CARDS)
        val cards = entries.mapNotNull { (it as? JsonObject)?.let(::card) }.distinctBy { it.id }
        return ServerCardsDocument(cards, validUntil, degraded)
    }

    /** One card, or null when it breaks a rule. */
    internal fun card(card: JsonObject): ServerCardSpec? {
        val id = card.string("id")?.takeIf(ID::matches) ?: return null
        val rev = card.int("rev")?.takeIf { it >= 1 } ?: return null
        val place = ServerCardPlace.fromWire(card.string("place")) ?: return null
        val title = ServerCardText.read(card["title"], TITLE_MAX) ?: return null
        val body = card.optional("body") { ServerCardText.read(it, BODY_MAX) } ?: return null
        val image = card.optional("image", ServerCardImageRules::read) ?: return null
        val buttons = buttons(card["buttons"]) ?: return null
        val window = window(card) ?: return null
        val builds = builds(card) ?: return null
        val dismissible = card.optional("dismissible") { (it as? JsonPrimitive)?.takeUnless(JsonPrimitive::isString)?.booleanOrNull } ?: return null
        val countries = card.optional("countries") { codes(it, COUNTRY) } ?: return null
        val languages = card.optional("languages") { codes(it, LANGUAGE) } ?: return null
        return ServerCardSpec(
            id = id,
            rev = rev,
            place = place,
            color = ServerCardColor.fromWire(card.string("color")),
            title = title,
            body = body.value,
            image = image.value,
            buttons = buttons,
            startsAtMs = window.first,
            endsAtMs = window.last,
            minBuild = builds.first,
            maxBuild = builds.second,
            dismissible = dismissible.value ?: true,
            countries = countries.value?.takeIf { it.isNotEmpty() },
            languages = languages.value?.takeIf { it.isNotEmpty() },
        )
    }

    /** Up to [MAX_BUTTONS]; a button with an unusable label or link is left out. Null when the field isn't a list. */
    private fun buttons(element: JsonElement?): List<ServerCardSpecButton>? {
        if (element == null || element is JsonNull) return emptyList()
        val list = element as? JsonArray ?: return null
        if (list.size > MAX_BUTTONS) return null
        return list.mapNotNull { entry ->
            val button = entry as? JsonObject ?: return@mapNotNull null
            val label = ServerCardText.read(button["label"], LABEL_MAX) ?: return@mapNotNull null
            val link = button.string("link")?.trim()?.takeIf { it.isNotEmpty() && it.length <= LINK_MAX && it.none(Char::isWhitespace) } ?: return@mapNotNull null
            ServerCardSpecButton(label, link)
        }
    }

    /** `startsAt` to `endsAt` as epoch ms, ordered and at most [MAX_SPAN_DAYS] apart. */
    private fun window(card: JsonObject): LongRange? {
        val starts = card.string("startsAt")?.let(::offsetMs) ?: return null
        val ends = card.string("endsAt")?.let(::offsetMs) ?: return null
        // Checked: far-apart instants would wrap a plain subtraction into a short window.
        val span = runCatching { Math.subtractExact(ends, starts) }.getOrNull() ?: return null
        return (starts..ends).takeIf { span in 1..MAX_SPAN_DAYS * DAY_MS }
    }

    /** `minBuild` and `maxBuild`, each optional; null when either isn't a whole number or they cross. */
    private fun builds(card: JsonObject): Pair<Int?, Int?>? {
        val min = card.optional("minBuild") { (it as? JsonPrimitive)?.takeUnless(JsonPrimitive::isString)?.intOrNull } ?: return null
        val max = card.optional("maxBuild") { (it as? JsonPrimitive)?.takeUnless(JsonPrimitive::isString)?.intOrNull } ?: return null
        if (min.value != null && max.value != null && min.value > max.value) return null
        return min.value to max.value
    }

    /** A list of codes, lowercased; null when it isn't a list or any code doesn't match [shape]. */
    private fun codes(element: JsonElement, shape: Regex): Set<String>? {
        val list = element as? JsonArray ?: return null
        val codes = list.map { (it as? JsonPrimitive)?.takeIf(JsonPrimitive::isString)?.content?.trim()?.lowercase() }
        return codes.takeIf { all -> all.all { it != null && shape.matches(it) } }?.filterNotNull()?.toSet()
    }

    /** An ISO-8601 time with an offset, such as `2026-12-01T00:00:00+05:30`. */
    private fun offsetMs(value: String): Long? = runCatching { OffsetDateTime.parse(value).toInstant().toEpochMilli() }.getOrNull()

    /** An instant, with an offset or `Z`. */
    internal fun instantMs(value: String): Long? = offsetMs(value) ?: runCatching { Instant.parse(value).toEpochMilli() }.getOrNull()
}

/** A field that may be left out: [value] is null when it is (or is JSON null). */
internal class Optional<T>(val value: T?)

/** Reads optional field [name] with [read]; null when it is there but [read] refuses it. */
internal fun <T> JsonObject.optional(name: String, read: (JsonElement) -> T?): Optional<T>? {
    val element = this[name]
    if (element == null || element is JsonNull) return Optional(null)
    return read(element)?.let { Optional(it) }
}

internal fun JsonObject.string(name: String): String? = (this[name] as? JsonPrimitive)?.takeIf(JsonPrimitive::isString)?.content

internal fun JsonObject.int(name: String): Int? = (this[name] as? JsonPrimitive)?.takeUnless(JsonPrimitive::isString)?.intOrNull

internal fun JsonObject.long(name: String): Long? = (this[name] as? JsonPrimitive)?.takeUnless(JsonPrimitive::isString)?.longOrNull
