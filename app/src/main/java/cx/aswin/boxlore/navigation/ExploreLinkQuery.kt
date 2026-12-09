package cx.aswin.boxlore.navigation

import androidx.lifecycle.SavedStateHandle

/** Set on an Explore page once a link's search has been typed in, so it is never typed in again. */
internal const val ExploreLinkQueryAppliedKey = "explore_link_query_applied"

/** The longest search a link may type into Explore. */
internal const val EXPLORE_LINK_QUERY_MAX_LENGTH = 100

private val controlCharacters = Regex("""\p{Cntrl}+""")

/**
 * The search an `explore?query=` link types into Explore, or null when there is nothing to type: no
 * query, only spaces, or [alreadyApplied]. Control characters become spaces and the text is cut to
 * [EXPLORE_LINK_QUERY_MAX_LENGTH] characters.
 */
internal fun exploreLinkQueryToApply(query: String?, alreadyApplied: Boolean): String? {
    if (alreadyApplied) return null
    return query?.replace(controlCharacters, " ")?.trim()?.take(EXPLORE_LINK_QUERY_MAX_LENGTH)?.trim()?.ifEmpty { null }
}

/**
 * Types a link's [query] into the Explore page that [handle] belongs to and opens its search, once per
 * page. The mark lives in the page's saved state, so rotation, a window resize or the app being
 * reclaimed in the background never types it again; [search] receives the cleaned text.
 */
internal fun applyExploreLinkQuery(handle: SavedStateHandle, query: String?, search: (String) -> Unit) {
    val text = exploreLinkQueryToApply(query, handle.get<Boolean>(ExploreLinkQueryAppliedKey) == true) ?: return
    handle[ExploreLinkQueryAppliedKey] = true
    search(text)
    handle[ExploreSearchRequestKey] = true
}
