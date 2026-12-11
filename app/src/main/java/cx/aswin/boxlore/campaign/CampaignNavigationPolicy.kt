package cx.aswin.boxlore.campaign

import cx.aswin.boxlore.navigation.WebAppLinks
import java.net.URI
import java.net.URLDecoder

/** What happens to one navigation the page starts. */
internal sealed interface CampaignNavigation {
    /** The web view loads it (the campaign's own pages, `about:blank`). */
    data object Allow : CampaignNavigation

    /** Cancelled, nothing else happens. */
    data object Block : CampaignNavigation

    /** Cancelled and carried out natively, only after a real activation (a boxlore share link, another https site). */
    data class Gated(val effect: CampaignEffect) : CampaignNavigation
}

/**
 * Where links on a campaign page go. `https://boxlore.in/c/<id>/…` and the page itself (any of its
 * `#` links) load in the web view; a boxlore share link opens the show or episode in boxlore; any
 * other https link opens outside; every other scheme (http, intent, javascript, file, content, data,
 * market, tel, mailto, about) is refused. Frames other than the main one never navigate anywhere but
 * `about:blank`.
 */
internal object CampaignNavigationPolicy {
    private const val ABOUT_BLANK = "about:blank"

    /** [pageUrl] is the campaign's page, which may be any boxlore.in page. */
    fun decide(url: String, campaignId: String, pageUrl: String, isMainFrame: Boolean): CampaignNavigation {
        if (url == ABOUT_BLANK) return CampaignNavigation.Allow
        if (!isMainFrame) return CampaignNavigation.Block
        val uri = runCatching { URI(url) }.getOrNull() ?: return CampaignNavigation.Block
        if (uri.scheme != "https" || uri.host.isNullOrBlank() || uri.rawUserInfo != null) return CampaignNavigation.Block
        // A bridged page may move within its own /c/<id>/ pages; a plain page stays on its one page.
        val bridged = isUnderCampaignPath(pageUrl, campaignId)
        if ((bridged && isUnderCampaignPath(url, campaignId)) || isSamePage(url, pageUrl)) return CampaignNavigation.Allow
        shareLinkEffect(uri)?.let { return CampaignNavigation.Gated(it) }
        if (isShareAddress(uri)) return CampaignNavigation.Block
        return CampaignNavigation.Gated(CampaignEffect.OpenExternal(url))
    }

    /** A boxlore share link to a show or an episode, as the screen it opens; null for anything else. */
    private fun shareLinkEffect(uri: URI): CampaignEffect? {
        if (!isShareAddress(uri)) return null
        val query = queryOf(uri)
        val id = query["id"] ?: return null
        val route =
            when (query["type"]) {
                "podcast" -> CampaignActions.podcastRoute(id)
                "episode" -> CampaignActions.episodeRoute(id, query["show"], autoplay = false, times = query.filterKeys { it in CampaignActions.SHARE_TIMES })
                else -> null
            }
        return route?.let(CampaignEffect::Navigate)
    }

    private fun isShareAddress(uri: URI): Boolean = "https://${uri.host}${uri.rawPath.orEmpty()}" in WebAppLinks.shareBases && uri.port == -1

    private fun queryOf(uri: URI): Map<String, String> =
        uri.rawQuery.orEmpty().split('&').mapNotNull { pair ->
            val key = pair.substringBefore('=', missingDelimiterValue = "")
            if (key.isEmpty()) return@mapNotNull null
            val value = runCatching { URLDecoder.decode(pair.substringAfter('='), Charsets.UTF_8.name()) }.getOrNull() ?: return@mapNotNull null
            key to value
        }.toMap()
}
