package cx.aswin.boxlore.feature.home

import cx.aswin.boxlore.core.catalog.content.ContentDaypart
import cx.aswin.boxlore.feature.home.components.HomeTimeBlock
import java.time.LocalDate
import java.util.Locale
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * What Home's events report as the time of day, in English whatever the app language: the
 * section header's title, `section_id` (the server's, or `built_in_<daypart>`) and
 * `section_source` (server, or why the built-in section shows).
 */
class HomeTimeBlockTest {
    private lateinit var locale: Locale

    @BeforeEach
    fun german() {
        locale = Locale.getDefault()
        Locale.setDefault(Locale.GERMAN)
    }

    @AfterEach
    fun restore() = Locale.setDefault(locale)

    @Test
    fun `every built-in reason reports the built-in section of the phone's time of day`() {
        HomeSectionSource.entries.filter { it != HomeSectionSource.SERVER }.forEach { source ->
            assertEquals(
                HomeTimeBlock("Evening Unwind", "built_in_evening", source.analyticsValue),
                feed(analytics = HomeSectionAnalytics(null, source)).timeBlock,
                source.name,
            )
        }
        assertEquals(
            listOf(
                "built_in_switch_off",
                "built_in_use_built_in",
                "built_in_timeout",
                "built_in_error",
                "built_in_refused",
                "built_in_too_few_rows",
                "built_in_clock_mismatch",
                "built_in_backoff",
            ),
            HomeSectionSource.entries.drop(1).map { it.analyticsValue },
        )
    }

    @Test
    fun `a server section reports its own ID and English title, and the first wait reports neither`() {
        val header = HomeSectionHeaderUi(R.string.home_greeting_evening_title, "Cricket Fanatic", HomeSectionLeading.Mark(ContentDaypart.EVENING))
        assertEquals(
            HomeTimeBlock("Cricket Fanatic", "cricket_fanatic_2027", "server"),
            feed(header, HomeSectionAnalytics("cricket_fanatic_2027", HomeSectionSource.SERVER)).timeBlock,
        )
        assertEquals(HomeTimeBlock("Evening Unwind", null, null), feed(analytics = null).timeBlock)
    }

    private fun feed(header: HomeSectionHeaderUi? = null, analytics: HomeSectionAnalytics?) = PodcastFeedUiState(
        discoveryGreeting = discoveryGreetingFor(ContentDaypart.EVENING, LocalDate.of(2026, 12, 10)),
        selectedCategory = null,
        selectedPodcastId = null,
        briefing = null,
        briefingChapters = emptyList(),
        seemsToLikePodcast = null,
        showImportBanner = false,
        sectionHeader = header,
        sectionAnalytics = analytics,
    )
}
