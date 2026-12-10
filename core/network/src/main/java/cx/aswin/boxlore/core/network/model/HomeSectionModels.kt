package cx.aswin.boxlore.core.network.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * `GET /v2/home/section`: Home's time-of-day section for right now, chosen by boxlore's server
 * from its own schedule for the phone's time zone. One answer carries the header, the rows in
 * order (each with its shows already picked) and when to ask again.
 *
 * [status] is `ok` (a section to draw) or `use_built_in` (draw the app's own section until
 * [validUntil]; [reason] is for logs). Every field has a default, so an answer with fields this
 * build doesn't know, or without ones it does, still decodes.
 */
@Serializable
data class HomeSectionResponse(
    @SerialName("schemaVersion") val schemaVersion: Int = 0,
    @SerialName("status") val status: String = "",
    @SerialName("reason") val reason: String? = null,
    @SerialName("sectionId") val sectionId: String? = null,
    @SerialName("scheduleVersion") val scheduleVersion: String? = null,
    /** When to ask again (ISO 8601 instant); always at or before [sectionEndsAt]. */
    @SerialName("validUntil") val validUntil: String? = null,
    /** When the schedule next picks a different section for this time zone (ISO 8601 instant). */
    @SerialName("sectionEndsAt") val sectionEndsAt: String? = null,
    /** The UTC offset the server used for the time zone it was sent, for the phone's clock check. */
    @SerialName("utcOffsetMinutes") val utcOffsetMinutes: Int? = null,
    @SerialName("header") val header: HomeSectionHeaderDto? = null,
    /** How many rows Home draws; rows past it are a reserve. */
    @SerialName("maxRows") val maxRows: Int = DEFAULT_MAX_ROWS,
    @SerialName("rows") val rows: List<HomeSectionRowDto> = emptyList(),
    /** Vector outlines by ID, each sent once: SVG path data on a 24x24 box that icons refer to. */
    @SerialName("outlines") val outlines: Map<String, String> = emptyMap(),
) {
    companion object {
        const val STATUS_OK = "ok"
        const val STATUS_USE_BUILT_IN = "use_built_in"
        const val DEFAULT_MAX_ROWS = 3
    }
}

/** The section's header: a title, and either one of the four animated marks or a still icon. */
@Serializable
data class HomeSectionHeaderDto(
    @SerialName("titleKey") val titleKey: String? = null,
    @SerialName("titleFallback") val titleFallback: String = "",
    @SerialName("mark") val mark: String? = null,
    @SerialName("icon") val icon: HomeSectionIconDto? = null,
)

/** A built-in icon [name], and optionally the ID of an outline in [HomeSectionResponse.outlines] drawn instead. */
@Serializable
data class HomeSectionIconDto(
    @SerialName("name") val name: String = "",
    @SerialName("outline") val outline: String? = null,
)

/** One row: what it is called, how it draws and its shows (the vibe route's feed shape). */
@Serializable
data class HomeSectionRowDto(
    @SerialName("id") val id: String = "",
    @SerialName("vibe") val vibe: String = "",
    @SerialName("titleKey") val titleKey: String? = null,
    @SerialName("titleFallback") val titleFallback: String = "",
    @SerialName("icon") val icon: HomeSectionIconDto? = null,
    @SerialName("layout") val layout: String = "",
    @SerialName("minItems") val minItems: Int = 1,
    /** A row past [HomeSectionResponse.maxRows], drawn only when an earlier row can't be. */
    @SerialName("reserve") val reserve: Boolean = false,
    @SerialName("feeds") val feeds: List<TrendingFeed> = emptyList(),
)
