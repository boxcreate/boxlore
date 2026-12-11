package cx.aswin.boxlore.feature.home.logic

import androidx.compose.ui.graphics.vector.ImageVector
import cx.aswin.boxlore.core.catalog.content.ContentDaypart
import cx.aswin.boxlore.core.catalog.content.SectionRowStrings
import cx.aswin.boxlore.core.catalog.homesection.HomeSection
import cx.aswin.boxlore.core.catalog.homesection.HomeSectionHeader
import cx.aswin.boxlore.core.catalog.homesection.HomeSectionIcon
import cx.aswin.boxlore.core.catalog.homesection.HomeSectionRow
import cx.aswin.boxlore.feature.home.HomeEditorialIcon
import cx.aswin.boxlore.feature.home.HomeEditorialRow
import cx.aswin.boxlore.feature.home.HomeEditorialRowLayout
import cx.aswin.boxlore.feature.home.HomeHeaderStrings
import cx.aswin.boxlore.feature.home.HomeSectionHeaderUi
import cx.aswin.boxlore.feature.home.HomeSectionLeading

/** A server section as Home draws it: the header and its rows, always from the same answer. */
internal data class HomeSectionUi(
    val sectionId: String,
    val header: HomeSectionHeaderUi,
    val rows: List<HomeEditorialRow>,
)

/**
 * Turns a section answer from boxlore's server into what Home draws ([HomeSectionUi]), or null when
 * Home must draw its built-in section instead.
 *
 * - **Rows** ([HomeSection.drawableRows]). A row whose layout Home can't draw is left out, and a
 *   compact list shows at most [HomeSection.COMPACT_LIST_MAX] shows. Home takes the first
 *   `maxRows` rows, in order and reserve rows included, that still have at least their `minItems`
 *   shows once hidden shows are gone, so a reserve row steps in for one that came up short. Fewer
 *   than [HomeSection.MINIMUM_ROWS] means the built-in section, header and rows together, never a
 *   server header over built-in rows.
 * - **Titles.** The app's translated string for the key when it has one, else the English
 *   fallback. Both are kept: the screen resolves the string, analytics records the English.
 * - **Icons.** A built-in icon by name (an unknown name draws [HomeEditorialIcon.EXPLORE]), or the
 *   server's outline when it parses ([outlineOf]); one that doesn't keeps the name's icon.
 * - **Header.** A known mark animates (an icon sent with it is ignored); otherwise an icon draws
 *   still; otherwise an unknown mark takes the closest mark ([closestMark]), and anything else the
 *   phone's own time of day. So a future mark sent with an icon shows that icon on this build.
 */
internal object HomeSectionLogic {
    fun ui(section: HomeSection, outlineOf: (String?) -> ImageVector?): HomeSectionUi? {
        val rows = section.drawableRows().mapNotNull { row -> row.toUi(outlineOf) }
        if (rows.size < HomeSection.MINIMUM_ROWS) return null
        return HomeSectionUi(section.sectionId, header(section.header, outlineOf), rows)
    }

    fun header(header: HomeSectionHeader, outlineOf: (String?) -> ImageVector?): HomeSectionHeaderUi = HomeSectionHeaderUi(
        titleRes = HomeHeaderStrings.forKey(header.titleKey),
        titleFallback = header.titleFallback,
        leading = leading(header.mark, header.icon, outlineOf),
    )

    fun leading(mark: String?, icon: HomeSectionIcon?, outlineOf: (String?) -> ImageVector?): HomeSectionLeading = knownMark(mark)?.let(HomeSectionLeading::Mark)
        ?: icon?.let { HomeSectionLeading.Still(iconFor(it.name), outlineOf(it.outlinePath)) }
        ?: closestMark(mark)?.let(HomeSectionLeading::Mark)
        ?: HomeSectionLeading.LocalDaypart

    /** One of the four marks Home animates, by its wire name. */
    fun knownMark(mark: String?): ContentDaypart? = when (mark) {
        "morning" -> ContentDaypart.MORNING
        "afternoon" -> ContentDaypart.AFTERNOON
        "evening" -> ContentDaypart.EVENING
        "late_night" -> ContentDaypart.LATE_NIGHT
        else -> null
    }

    /** The mark closest to one this build doesn't know, or null when nothing is close. */
    fun closestMark(mark: String?): ContentDaypart? = when (mark?.trim()?.lowercase()) {
        "dawn", "sunrise", "early_morning", "commute" -> ContentDaypart.MORNING
        "midday", "noon", "lunch" -> ContentDaypart.AFTERNOON
        "dusk", "sunset", "twilight" -> ContentDaypart.EVENING
        "night", "midnight", "overnight" -> ContentDaypart.LATE_NIGHT
        else -> knownMark(mark?.trim()?.lowercase())
    }

    /** A built-in icon by its wire name; an unknown name draws [HomeEditorialIcon.EXPLORE]. */
    fun iconFor(name: String?): HomeEditorialIcon = HomeEditorialIcon.entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: HomeEditorialIcon.EXPLORE

    /** Home's component for a wire layout; null for one Home can't draw. */
    fun layoutFor(layout: String): HomeEditorialRowLayout? = when (layout) {
        "episode_rail" -> HomeEditorialRowLayout.EPISODE_RAIL
        "podcast_rail" -> HomeEditorialRowLayout.PODCAST_RAIL
        "compact_list" -> HomeEditorialRowLayout.COMPACT_LIST
        else -> null
    }

    private fun HomeSectionRow.toUi(outlineOf: (String?) -> ImageVector?): HomeEditorialRow? {
        val layout = layoutFor(layout) ?: return null
        val shows = if (layout == HomeEditorialRowLayout.COMPACT_LIST) podcasts.take(HomeSection.COMPACT_LIST_MAX) else podcasts
        return HomeEditorialRow(
            providerId = id,
            title = titleFallback,
            subtitle = "",
            icon = iconFor(icon?.name),
            podcasts = shows,
            layout = layout,
            titleRes = SectionRowStrings.forKey(titleKey),
            outline = outlineOf(icon?.outlinePath),
            vibeId = vibe,
        )
    }
}
