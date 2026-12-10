package cx.aswin.boxlore.core.catalog.homesection

import cx.aswin.boxlore.core.catalog.resolveContentLanguagesForQuery
import cx.aswin.boxlore.core.model.ContentRegions
import cx.aswin.boxlore.core.network.EnglishOffInterceptor
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * What a stored Home section answer is for. An answer counts only while the phone's [zone], its
 * own current UTC offset ([offsetMinutes], which moves at a DST change), the content [country],
 * [languages] and [englishOff] are unchanged ([sameForAnswer]); a refusal also needs the same
 * [appVersion] ([sameForRefusal]). Only the zone, country and languages are sent; the offset and
 * the app version stay on the phone.
 */
data class HomeSectionKey(
    /** The phone's time zone ID ([ZoneId.getId]). */
    val zone: String,
    val offsetMinutes: Int,
    /** The canonical content region ([ContentRegions.canonicalize]). */
    val country: String,
    /** The `languages` query parameter, comma-joined as the curated routes send it. */
    val languages: String,
    val englishOff: Boolean,
    val appVersion: String,
) {
    /** The same shows would come back: the `If-None-Match` of a stored body is sent only then. */
    fun sameContent(other: HomeSectionKey): Boolean = country == other.country && languages == other.languages && englishOff == other.englishOff

    fun sameForAnswer(other: HomeSectionKey): Boolean = sameContent(other) && zone == other.zone && offsetMinutes == other.offsetMinutes

    fun sameForRefusal(other: HomeSectionKey): Boolean = sameForAnswer(other) && appVersion == other.appVersion

    /**
     * The `tz` this key sends: the zone's IANA ID, or `Etc/GMT∓H` for a fixed whole-hour offset
     * (the POSIX sign is inverted: UTC+5 is `Etc/GMT-5`). Null for any other fixed offset, which
     * the server can't place: the phone then keeps its built-in section.
     */
    val requestZone: String? get() = requestZoneFor(zone, offsetMinutes)

    companion object {
        private val IANA_ID = Regex("^[A-Za-z0-9_+/-]{1,64}$")
        private const val MINUTES_PER_HOUR = 60
        private const val MAX_EAST_HOURS = 14
        private const val MAX_WEST_HOURS = 12

        /** The key for right now: the phone's zone and offset at [now], and the content region and languages. */
        fun current(
            region: String,
            languages: List<String>?,
            appVersion: String,
            zone: ZoneId = ZoneId.systemDefault(),
            now: Instant = Instant.now(),
        ): HomeSectionKey {
            val country = ContentRegions.canonicalize(region)
            val queryLanguages = resolveContentLanguagesForQuery(languages, country)
            return HomeSectionKey(
                zone = zone.id,
                offsetMinutes = zone.rules.getOffset(now).totalSeconds / SECONDS_PER_MINUTE,
                country = country,
                languages = queryLanguages.joinToString(","),
                englishOff = EnglishOffInterceptor.leavesEnglishOut(queryLanguages),
                appVersion = appVersion,
            )
        }

        /** See [requestZone]; [offsetMinutes] is the zone's offset now. */
        fun requestZoneFor(zone: String, offsetMinutes: Int): String? {
            val parsed = runCatching { ZoneId.of(zone) }.getOrNull() ?: return null
            if (parsed !is ZoneOffset && IANA_ID.matches(parsed.id)) return parsed.id
            if (parsed.normalized() !is ZoneOffset) return null
            return etcZoneFor(offsetMinutes)
        }

        /** `Etc/GMT∓H` for a whole-hour [offsetMinutes] inside the Etc range, else null. */
        fun etcZoneFor(offsetMinutes: Int): String? {
            if (offsetMinutes % MINUTES_PER_HOUR != 0) return null
            val hours = offsetMinutes / MINUTES_PER_HOUR
            return when {
                hours == 0 -> "Etc/GMT"
                hours in 1..MAX_EAST_HOURS -> "Etc/GMT-$hours"
                hours in -MAX_WEST_HOURS..-1 -> "Etc/GMT+${-hours}"
                else -> null
            }
        }

        private const val SECONDS_PER_MINUTE = 60
    }
}
