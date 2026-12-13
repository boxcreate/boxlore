package cx.aswin.boxlore.core.model

/**
 * The set places on boxlore's screens where a server card may show, by their wire names. A card
 * whose place this build doesn't know is skipped, so new places can be added without breaking
 * older builds.
 */
enum class ServerCardPlace(val wire: String) {
    /** Top of Home, above the hero. */
    HOME_TOP("home_top"),

    /** Home, right after the Your shows block. */
    HOME_AFTER_SHOWS("home_after_shows"),

    /** Top of Explore's content. */
    EXPLORE("explore"),

    /** Top of Lore. */
    LORE("lore"),

    /** The Brief, above its stories. */
    BRIEF("brief"),

    /** The full player, between Up next and the notes; on tablets, at the top of the Notes tab. */
    PLAYER("player"),

    /** Top of Library. */
    LIBRARY("library"),

    /** A show page, above its episodes. */
    SHOW("show"),

    /** Top of Settings. */
    SETTINGS("settings"),
    ;

    companion object {
        /** The place named [wire], or null when this build doesn't know it. */
        fun fromWire(wire: String?): ServerCardPlace? = entries.firstOrNull { it.wire == wire }
    }
}

/**
 * The colour role a card draws its container in. The server picks a role, never a colour; an
 * unknown role draws as [SURFACE].
 */
enum class ServerCardColor(val wire: String) {
    PRIMARY("primary"),
    SECONDARY("secondary"),
    TERTIARY("tertiary"),
    SURFACE("surface"),
    ;

    companion object {
        fun fromWire(wire: String?): ServerCardColor = entries.firstOrNull { it.wire == wire } ?: SURFACE
    }
}

/** A picture drawn whole at its [aspectRatio] (width over height), never cropped. */
data class ServerCardImage(val url: String, val aspectRatio: Float)

/** A card button: its words in the listener's language and the link the app's router opens. */
data class ServerCardButton(val label: String, val link: String)

/**
 * One server card as a screen draws it: words already in the listener's language, and only the
 * buttons whose links the app can open. [buttons] holds at most two; the first is the main action.
 */
data class ServerCard(
    val id: String,
    val rev: Int,
    val place: ServerCardPlace,
    val color: ServerCardColor,
    val title: String,
    val body: String?,
    val image: ServerCardImage?,
    val buttons: List<ServerCardButton>,
    /** Whether the listener may hide it; when false no × is drawn. */
    val dismissible: Boolean,
)
