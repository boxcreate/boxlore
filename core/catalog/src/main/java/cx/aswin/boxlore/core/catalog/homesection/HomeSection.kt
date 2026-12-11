package cx.aswin.boxlore.core.catalog.homesection

import cx.aswin.boxlore.core.model.Podcast

/**
 * Home's time-of-day section as boxlore's server chose it ([HomeSectionAnswer.Section]): one
 * header and its rows, which always come from the same answer.
 */
data class HomeSection(
    val sectionId: String,
    val header: HomeSectionHeader,
    /** How many rows Home draws; rows past it ([HomeSectionRow.reserve]) step in for one that can't be. */
    val maxRows: Int,
    val rows: List<HomeSectionRow>,
) {
    /**
     * The rows Home draws, shared with Explore's For you chips: in order and reserve rows included,
     * the first [maxRows] whose layout Home knows ([DRAWABLE_LAYOUTS]) and that still have at least
     * their `minItems` shows once hidden shows are gone (a compact list counts at most
     * [COMPACT_LIST_MAX]). Home draws its built-in section when fewer than two remain.
     */
    fun drawableRows(): List<HomeSectionRow> = rows
        .filter { row -> row.layout in DRAWABLE_LAYOUTS && row.drawnShows().let { it > 0 && it >= row.minItems } }
        .take(maxRows.coerceAtLeast(0))

    private fun HomeSectionRow.drawnShows(): Int = if (layout == COMPACT_LIST) minOf(podcasts.size, COMPACT_LIST_MAX) else podcasts.size

    companion object {
        const val COMPACT_LIST = "compact_list"
        val DRAWABLE_LAYOUTS = setOf("episode_rail", "podcast_rail", COMPACT_LIST)

        /** A compact list stays short: at most this many shows. */
        const val COMPACT_LIST_MAX = 4

        /** Fewer drawable rows than this and Home draws its built-in section instead. */
        const val MINIMUM_ROWS = 2
    }
}

/**
 * The header: a title (the app's string for [titleKey], else [titleFallback]) and one of the four
 * animated marks ([mark]) or a still [icon]. A known mark wins over an icon.
 */
data class HomeSectionHeader(
    val titleKey: String?,
    /** The English title; analytics records it whatever the app language. */
    val titleFallback: String,
    val mark: String?,
    val icon: HomeSectionIcon?,
)

/** A built-in icon by [name], or [outlinePath] (SVG path data on a 24x24 box) when the server sent one. */
data class HomeSectionIcon(val name: String, val outlinePath: String? = null)

data class HomeSectionRow(
    val id: String,
    /** The collection the row's shows come from. Analytics reports it as the row's collection. */
    val vibe: String,
    val titleKey: String?,
    /** The English title; analytics records it whatever the app language. */
    val titleFallback: String,
    val icon: HomeSectionIcon?,
    /** `episode_rail`, `podcast_rail` or `compact_list`; Home leaves out a row with any other. */
    val layout: String,
    val minItems: Int,
    val reserve: Boolean,
    /** The row's shows, with the listener's hidden shows already left out. */
    val podcasts: List<Podcast>,
)

/**
 * What the phone has for Home's section right now. Every answer except [Unavailable] is stored and
 * holds until its time is up or the [HomeSectionKey] changes.
 */
sealed interface HomeSectionAnswer {
    /** A section to draw until [expiresAtMs]; the schedule moves on at [endsAtMs] (device clock). */
    data class Section(val section: HomeSection, val expiresAtMs: Long, val endsAtMs: Long) : HomeSectionAnswer

    /** The server said to draw the app's own section until [expiresAtMs]; [reason] is for logs. */
    data class UseBuiltIn(val reason: String, val expiresAtMs: Long) : HomeSectionAnswer

    /**
     * The server refused the request (a 4xx other than 429), the phone's clock disagrees with the
     * server's ([CLOCK_MISMATCH]) or its zone can't be sent ([UNSUPPORTED_ZONE]): built-in until
     * [untilMs], the key changes or the app is updated.
     */
    data class Refused(val reason: String, val untilMs: Long) : HomeSectionAnswer

    /** No answer: the request failed ([ERROR]) or waits out a failure ([BACKOFF]) until [retryAtMs]. */
    data class Unavailable(val reason: String, val retryAtMs: Long) : HomeSectionAnswer

    companion object {
        const val CLOCK_MISMATCH = "clock_mismatch"
        const val UNSUPPORTED_ZONE = "unsupported_zone"
        const val ERROR = "error"
        const val BACKOFF = "backoff"
    }
}
