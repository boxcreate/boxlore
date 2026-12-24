package cx.aswin.boxlore.core.prefs

/**
 * Which shows lead Library's Subscriptions covers: [SMART] (by what the listener plays, the
 * default) or [LATEST] (newest episodes first). Pinned shows ([HomePinnedShows]) come before
 * either. It is separate from the sort on the Subscriptions page itself.
 */
object LibraryShowOrder {
    const val SMART = "smart"
    const val LATEST = "latest"
    const val DEFAULT = SMART

    fun sanitize(value: String?): String = value?.takeIf { it == SMART || it == LATEST } ?: DEFAULT
}
