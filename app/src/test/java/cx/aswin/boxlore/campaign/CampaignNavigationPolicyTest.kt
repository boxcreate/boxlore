package cx.aswin.boxlore.campaign

import org.junit.Assert.assertEquals
import org.junit.Test

/** Where links on a campaign page go, for every scheme and host. */
class CampaignNavigationPolicyTest {
    private fun decide(url: String, mainFrame: Boolean = true, page: String = "https://boxlore.in/c/ipl-2027/") =
        CampaignNavigationPolicy.decide(url, "ipl-2027", page, mainFrame)

    @Test
    fun `the campaign's own pages load in the web view`() {
        assertEquals(CampaignNavigation.Allow, decide("https://boxlore.in/c/ipl-2027/"))
        assertEquals(CampaignNavigation.Allow, decide("https://boxlore.in/c/ipl-2027/schedule.html"))
        assertEquals(CampaignNavigation.Allow, decide("https://boxlore.in/c/ipl-2027/#picks"))
        assertEquals(CampaignNavigation.Allow, decide("https://boxlore.in/c/ipl-2027"))
        assertEquals(CampaignNavigation.Allow, decide("about:blank"))
        assertEquals(CampaignNavigation.Allow, decide("about:blank", mainFrame = false))
    }

    @Test
    fun `a plain page keeps its own # links and the host's redirects to it, other links follow the same rules`() {
        val page = "https://boxlore.in/yearinreview/"
        assertEquals(CampaignNavigation.Allow, decide(page, page = page))
        assertEquals(CampaignNavigation.Allow, decide("https://boxlore.in/yearinreview/#slide-3", page = page))
        // boxlore.in redirects /yearinreview to /yearinreview/, and /x/index.html or /x.html to /x.
        assertEquals(CampaignNavigation.Allow, decide("https://boxlore.in/yearinreview/", page = "https://boxlore.in/yearinreview"))
        assertEquals(CampaignNavigation.Allow, decide("https://boxlore.in/yearinreview", page = "https://boxlore.in/yearinreview/index.html"))
        assertEquals(CampaignNavigation.Allow, decide("https://boxlore.in/inner/page", page = "https://boxlore.in/inner/page.html"))
        listOf(
            "https://boxlore.in/",
            "https://boxlore.in/yearinreview/?ref=app",
            "https://boxlore.in/yearinreview/more/",
            "https://boxlore.in/yearinreviews/",
            "https://assets.boxlore.in/yearinreview/",
            // Even the campaign's own /c/ pages: a plain page never turns into a bridged one in place.
            "https://boxlore.in/c/ipl-2027/",
        ).forEach { url -> assertEquals(url, CampaignNavigation.Gated(CampaignEffect.OpenExternal(url)), decide(url, page = page)) }
        assertEquals(CampaignNavigation.Block, decide("https://user@boxlore.in/yearinreview/", page = page))
        assertEquals(CampaignNavigation.Block, decide("https://boxlore.in/yearinreview/#x", mainFrame = false, page = page))
    }

    @Test
    fun `boxlore share links to a show or an episode open in boxlore after a tap`() {
        assertEquals(CampaignNavigation.Gated(CampaignEffect.Navigate("podcast/42?entryPoint=campaign")), decide("https://boxlore.in/share?type=podcast&id=42"))
        assertEquals(
            CampaignNavigation.Gated(CampaignEffect.Navigate("episode/7?entryPoint=campaign&autoplay=false&podcastId=42")),
            decide("https://boxlore.in/share?type=episode&id=7&show=42"),
        )
        assertEquals(CampaignNavigation.Gated(CampaignEffect.Navigate("podcast/42?entryPoint=campaign")), decide("https://aswin.cx/boxlore/share?type=podcast&id=42"))
        // The ids and times boxlore's own share links carry, kept; anything else dropped.
        assertEquals(
            CampaignNavigation.Gated(CampaignEffect.Navigate("episode/4503599627370500?entryPoint=campaign&autoplay=false&podcastId=42&t=90")),
            decide("https://boxlore.in/share?type=episode&id=4503599627370500&show=42&t=90"),
        )
        assertEquals(
            CampaignNavigation.Gated(CampaignEffect.Navigate("episode/7?entryPoint=campaign&autoplay=false&start=60&end=95")),
            decide("https://boxlore.in/share?type=episode&id=7&start=60&end=95&t=abc"),
        )
    }

    @Test
    fun `other share links are cancelled`() {
        assertEquals(CampaignNavigation.Block, decide("https://boxlore.in/share?type=app"))
        assertEquals(CampaignNavigation.Block, decide("https://boxlore.in/share?type=podcast&id=abc"))
        assertEquals(CampaignNavigation.Block, decide("https://boxlore.in/share?type=podcast&id=boxlore://debug"))
    }

    @Test
    fun `other https addresses, boxlore's included, open outside after a tap`() {
        listOf(
            "https://boxlore.in/",
            "https://boxlore.in/c/another-campaign/",
            "https://boxlore.in/privacy",
            "https://www.espncricinfo.com/",
        ).forEach { url -> assertEquals(url, CampaignNavigation.Gated(CampaignEffect.OpenExternal(url)), decide(url)) }
    }

    @Test
    fun `every other scheme, user info and sub-frame navigation is refused`() {
        listOf(
            "http://boxlore.in/c/ipl-2027/",
            "intent://scan/#Intent;scheme=zxing;end",
            "javascript:alert(1)",
            "file:///sdcard/x.html",
            "content://cx.aswin.boxlore/x",
            "data:text/html,hi",
            "market://details?id=cx.aswin.boxlore",
            "tel:123",
            "mailto:a@b.c",
            "about:srcdoc",
            "https://user@boxlore.in/c/ipl-2027/",
            "boxlore://podcast/1",
            "not a url",
        ).forEach { url -> assertEquals(url, CampaignNavigation.Block, decide(url)) }
        assertEquals(CampaignNavigation.Block, decide("https://boxlore.in/c/ipl-2027/", mainFrame = false))
    }
}
