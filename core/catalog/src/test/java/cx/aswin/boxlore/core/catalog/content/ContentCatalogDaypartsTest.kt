package cx.aswin.boxlore.core.catalog.content

import cx.aswin.boxlore.core.ranking.RankingObjective
import cx.aswin.boxlore.core.ranking.RankingSurface
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** The catalog's own daypart windows decide its intents; the app's dayparts only stand in for them. */
class ContentCatalogDaypartsTest {
    // The windows boxlore's server sends, overlapping morning and commute included.
    private val serverWindows =
        listOf(
            ContentDaypartWindow("early_morning", 300, 420),
            ContentDaypartWindow("morning", 420, 660),
            ContentDaypartWindow("commute", 420, 600),
            ContentDaypartWindow("afternoon", 660, 1020),
            ContentDaypartWindow("evening", 1020, 1320),
            ContentDaypartWindow("late_night", 1320, 300),
        )
    private val intents =
        listOf(
            intent("quick_update", listOf("early_morning"), ContentDaypart.MORNING),
            intent("commute_ideas", listOf("commute"), ContentDaypart.MORNING),
            intent("tech_now", listOf("morning"), ContentDaypart.MORNING),
            intent("laugh_break", listOf("afternoon"), ContentDaypart.AFTERNOON),
            intent("explore_only", listOf("afternoon"), ContentDaypart.AFTERNOON, setOf(RankingSurface.EXPLORE)),
            intent("deep_story", listOf("late_night"), ContentDaypart.LATE_NIGHT),
        )

    @Test
    fun `the server's windows pick the intents, in catalog order, where the app's dayparts disagree`() {
        val catalog = catalog(serverWindows)

        // 06:30: the app calls it morning; the server's early morning holds only the quick update.
        assertEquals(listOf("quick_update"), ids(catalog, minute = 390, appDaypart = ContentDaypart.MORNING))
        // 08:00: morning and commute overlap, so both of their intents show, in catalog order.
        assertEquals(listOf("commute_ideas", "tech_now"), ids(catalog, minute = 480, appDaypart = ContentDaypart.MORNING))
        // 11:30: still morning to the app, already afternoon to the server.
        assertEquals(listOf("laugh_break"), ids(catalog, minute = 690, appDaypart = ContentDaypart.MORNING))
        // 02:00: the late-night window runs past midnight.
        assertEquals(listOf("deep_story"), ids(catalog, minute = 120, appDaypart = ContentDaypart.LATE_NIGHT))
        // Window edges: the start belongs to the window, the end to the next one.
        assertEquals(setOf("early_morning"), catalog.activeDaypartIds(300))
        assertEquals(setOf("morning", "commute"), catalog.activeDaypartIds(420))
        assertEquals(setOf("late_night"), catalog.activeDaypartIds(299))
    }

    @Test
    fun `without a window holding the minute the app's daypart stands in`() {
        val noWindows = catalog(emptyList())
        assertEquals(listOf("quick_update", "commute_ideas", "tech_now"), ids(noWindows, minute = 690, appDaypart = ContentDaypart.MORNING))

        val gap = catalog(listOf(ContentDaypartWindow("afternoon", 660, 1020)))
        assertEquals(listOf("deep_story"), ids(gap, minute = 120, appDaypart = ContentDaypart.LATE_NIGHT))
    }

    @Test
    fun `the next window change is counted from the minute, across midnight`() {
        val catalog = catalog(serverWindows)

        assertEquals(30, catalog.minutesUntilDaypartChange(390))
        // At 07:00 a window just changed; the next change is commute ending at 10:00.
        assertEquals(180, catalog.minutesUntilDaypartChange(420))
        assertEquals(180, catalog.minutesUntilDaypartChange(120))
        assertEquals(60, catalog.minutesUntilDaypartChange(1260))
        assertNull(catalog(emptyList()).minutesUntilDaypartChange(120))
    }

    @Test
    fun `an all-day window holds every minute and never changes`() {
        val allDay = catalog(listOf(ContentDaypartWindow("all_day", 0, 1440)))

        assertEquals(setOf("all_day"), allDay.activeDaypartIds(0))
        assertEquals(setOf("all_day"), allDay.activeDaypartIds(1439))
        assertNull(allDay.minutesUntilDaypartChange(720))
        // Beside other windows it adds no boundary of its own.
        assertEquals(30, catalog(serverWindows + ContentDaypartWindow("all_day", 0, 1440)).minutesUntilDaypartChange(390))
    }

    private fun ids(catalog: ContentCatalogSnapshot, minute: Int, appDaypart: ContentDaypart): List<String> = catalog.intentsAt(RankingSurface.HOME, minute, appDaypart).map(ContentIntent::id)

    private fun catalog(windows: List<ContentDaypartWindow>) = ContentCatalogSnapshot(
        schemaVersion = ContentCatalogSnapshot.SUPPORTED_SCHEMA_VERSION,
        catalogVersion = "3",
        validUntil = Long.MAX_VALUE,
        intents = intents,
        dayparts = windows,
    )

    private fun intent(
        id: String,
        windows: List<String>,
        appDaypart: ContentDaypart,
        surfaces: Set<RankingSurface> = setOf(RankingSurface.HOME),
    ) = ContentIntent(
        id = id,
        objective = RankingObjective.DISCOVERY,
        eligibleSurfaces = surfaces,
        eligibleDayparts = setOf(appDaypart),
        title = id,
        daypartIds = windows,
        layout = ContentLayout.EPISODE_RAIL,
    )
}
