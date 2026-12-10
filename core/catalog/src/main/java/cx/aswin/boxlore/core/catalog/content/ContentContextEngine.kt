package cx.aswin.boxlore.core.catalog.content

import cx.aswin.boxlore.core.ranking.RankingObjective
import cx.aswin.boxlore.core.ranking.RankingSurface
import java.time.Clock
import java.time.ZonedDateTime

data class ContentCatalogSnapshot(
    val schemaVersion: Int,
    val catalogVersion: String,
    val validUntil: Long,
    val intents: List<ContentIntent>,
    /** The catalog's own daypart windows; an intent names them in [ContentIntent.daypartIds]. */
    val dayparts: List<ContentDaypartWindow> = emptyList(),
) {
    /**
     * A newer [schemaVersion] only adds to schema 1, so it is read as schema 1. A breaking change
     * moves the catalog to a new route instead (`/v4`), as `/v3` did.
     */
    fun isSupported(now: Long): Boolean = schemaVersion >= SUPPORTED_SCHEMA_VERSION &&
        catalogVersion.isNotBlank() &&
        validUntil > now &&
        intents.isNotEmpty() &&
        intents.map(ContentIntent::id).distinct().size == intents.size

    /** IDs of the daypart windows holding [minuteOfDay]; empty when no window does. */
    fun activeDaypartIds(minuteOfDay: Int): Set<String> = dayparts.filter { it.contains(minuteOfDay) }.mapTo(linkedSetOf(), ContentDaypartWindow::id)

    /**
     * The intents for [surface] at [minuteOfDay], in catalog order. When a catalog window holds the
     * minute, an intent qualifies by naming one of those windows; otherwise (no windows, or none
     * holds it) by the app's [fallbackDaypart].
     */
    fun intentsAt(surface: RankingSurface, minuteOfDay: Int, fallbackDaypart: ContentDaypart,): List<ContentIntent> {
        val active = activeDaypartIds(minuteOfDay)
        return intents.filter { intent ->
            surface in intent.eligibleSurfaces &&
                if (active.isEmpty()) fallbackDaypart in intent.eligibleDayparts else intent.daypartIds.any(active::contains)
        }
    }

    /** Minutes from [minuteOfDay] until a catalog window starts or ends; null without windows. */
    fun minutesUntilDaypartChange(minuteOfDay: Int): Int? = dayparts
        .filterNot(ContentDaypartWindow::isAllDay)
        .flatMap { listOf(it.startMinute, it.endMinute) }
        .map { boundary -> Math.floorMod(boundary - minuteOfDay - 1, MINUTES_PER_DAY) + 1 }
        .minOrNull()

    companion object {
        const val SUPPORTED_SCHEMA_VERSION = 1

        fun anytimeFallback(now: Long): ContentCatalogSnapshot = ContentCatalogSnapshot(
            schemaVersion = SUPPORTED_SCHEMA_VERSION,
            catalogVersion = "embedded-anytime-v1",
            validUntil = Long.MAX_VALUE,
            intents = listOf(
                ContentIntent(
                    id = "anytime",
                    objective = RankingObjective.DISCOVERY,
                    eligibleSurfaces = setOf(
                        RankingSurface.HOME,
                        RankingSurface.EXPLORE,
                        RankingSurface.ANDROID_AUTO,
                    ),
                    title = "Anytime picks",
                    subtitle = "A balanced mix for whenever you’re listening.",
                    layout = ContentLayout.PODCAST_RAIL,
                    refreshPolicy = ContentRefreshPolicy.SESSION,
                    minimumItems = 1,
                    maximumItems = 10,
                ),
            ),
        )
    }
}

/**
 * One of the catalog's daypart windows in local minutes of the day, from [startMinute] up to but not
 * including [endMinute]. A window whose end comes before its start runs past midnight; one from 0 to
 * 1440 lasts all day.
 */
data class ContentDaypartWindow(val id: String, val startMinute: Int, val endMinute: Int,) {
    /** Covers the whole day, so it never starts or ends. */
    val isAllDay: Boolean
        get() = startMinute == 0 && endMinute == MINUTES_PER_DAY

    init {
        require(id.isNotBlank())
        require(startMinute in 0..MINUTES_PER_DAY)
        require(endMinute in 0..MINUTES_PER_DAY)
        require(isAllDay || startMinute % MINUTES_PER_DAY != endMinute % MINUTES_PER_DAY)
    }

    fun contains(minuteOfDay: Int): Boolean {
        if (isAllDay) return true
        val start = startMinute % MINUTES_PER_DAY
        val end = endMinute % MINUTES_PER_DAY
        return if (start < end) minuteOfDay in start until end else minuteOfDay >= start || minuteOfDay < end
    }
}

private const val MINUTES_PER_DAY = 24 * 60

class ContentContextEngine(private val clock: Clock = Clock.systemDefaultZone(),) {
    fun currentDaypart(): ContentDaypart {
        val local = ZonedDateTime.now(clock)
        return (local.hour * 60 + local.minute).toDaypart()
    }

    fun create(input: ContentContextInput): ContentContext {
        val local = ZonedDateTime.now(clock)
        val minuteOfDay = local.hour * 60 + local.minute
        return ContentContext(
            surface = input.surface,
            localMinuteOfDay = minuteOfDay,
            weekday = local.dayOfWeek.value,
            daypart = minuteOfDay.toDaypart(),
            region = input.region.ifBlank { "us" },
            isDriving = input.isDriving,
            isOnline = input.isOnline,
            availableMinutes = input.availableMinutes?.coerceAtLeast(0),
            currentEpisodeId = input.currentEpisodeId,
            currentPodcastId = input.currentPodcastId,
            historyMaturity = input.historyMaturity,
            subscriptionCount = input.subscriptionCount,
            sessionId = input.sessionId,
        )
    }
}

data class ContentContextInput(
    val surface: RankingSurface,
    val region: String,
    val isDriving: Boolean,
    val isOnline: Boolean,
    val availableMinutes: Int?,
    val currentEpisodeId: String?,
    val currentPodcastId: String?,
    val historyMaturity: Int,
    val subscriptionCount: Int,
    val sessionId: String,
)

class ContentIntentResolver {
    fun resolve(
        catalog: ContentCatalogSnapshot?,
        context: ContentContext,
        now: Long = System.currentTimeMillis(),
    ): Pair<String, List<ContentIntent>> {
        val effectiveCatalog = catalog
            ?.takeIf { it.isSupported(now) }
            ?: ContentCatalogSnapshot.anytimeFallback(now)
        return effectiveCatalog.catalogVersion to effectiveCatalog.intents.filter {
            it.isEligible(context)
        }
    }
}

private fun Int.toDaypart(): ContentDaypart = when (this) {
    in 5 * 60 until 12 * 60 -> ContentDaypart.MORNING
    in 12 * 60 until 17 * 60 -> ContentDaypart.AFTERNOON
    in 17 * 60 until 23 * 60 -> ContentDaypart.EVENING
    else -> ContentDaypart.LATE_NIGHT
}
