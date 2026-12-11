package cx.aswin.boxlore.core.analytics

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** `campaign_action` property shapes, campaign shares, a show opened from the page, and the `campaign` entry point. */
class CampaignAnalyticsTest {
    private val recorder = mutableListOf<Pair<String, Map<String, Any>>>()
    private lateinit var restore: () -> Unit

    @BeforeEach
    fun setUp() {
        restore = AnalyticsHelper.installRecordingSink(recorder)
    }

    @AfterEach
    fun tearDown() {
        restore()
        ScreenViews.resetForTest()
    }

    @Test
    fun `each action carries the campaign, its rev and what the action needs`() {
        CampaignAnalyticsTracks.trackShown("ipl-2027", rev = 2, entry = "hero")
        CampaignAnalyticsTracks.trackPageOpened("ipl-2027", rev = 2, entry = "logo", presentation = "fullscreen", openedIn = "browser")
        CampaignAnalyticsTracks.trackPageFailed("ipl-2027", rev = 2, reason = "offline")
        CampaignAnalyticsTracks.trackRejected("ipl-2027", rev = 2, reason = "asset_hash")
        CampaignAnalyticsTracks.trackShown("ipl-2027", rev = 2, entry = "pill", surface = "pill", placement = "from_hero")
        CampaignAnalyticsTracks.trackPageOpened("ipl-2027", rev = 2, entry = "pill", presentation = "fullscreen", openedIn = "app", surface = "pill", placement = "listed")
        CampaignAnalyticsTracks.trackPageOpened("ipl-2027", rev = 2, entry = "hero", presentation = "fullscreen", openedIn = "app", placement = "end")
        CampaignAnalyticsTracks.trackHidden("ipl-2027", rev = 2, surface = "hero", outcome = "end")
        CampaignAnalyticsTracks.trackUnhidden("ipl-2027", rev = 2, surface = "hero")
        CampaignAnalyticsTracks.trackCapped("ipl-2027", rev = 2)

        val campaign = mapOf("campaign_id" to "ipl-2027", "campaign_rev" to 2)
        assertEquals(
            listOf(
                "campaign_action" to mapOf("action" to "shown", "entry" to "hero") + campaign,
                "campaign_action" to
                    mapOf("action" to "page_opened", "entry" to "logo", "presentation" to "fullscreen", "opened_in" to "browser") + campaign,
                "campaign_action" to mapOf("action" to "page_failed", "reason" to "offline") + campaign,
                "campaign_action" to mapOf("action" to "rejected", "reason" to "asset_hash") + campaign,
                "campaign_action" to mapOf("action" to "shown", "entry" to "pill", "surface" to "pill", "placement" to "from_hero") + campaign,
                "campaign_action" to
                    mapOf("action" to "page_opened", "entry" to "pill", "presentation" to "fullscreen", "opened_in" to "app", "surface" to "pill", "placement" to "listed") +
                    campaign,
                "campaign_action" to
                    mapOf("action" to "page_opened", "entry" to "hero", "presentation" to "fullscreen", "opened_in" to "app", "placement" to "end") + campaign,
                "campaign_action" to mapOf("action" to "hidden", "surface" to "hero", "outcome" to "end") + campaign,
                "campaign_action" to mapOf("action" to "unhidden", "surface" to "hero") + campaign,
                "campaign_action" to mapOf("action" to "capped", "surface" to "hero") + campaign,
            ),
            recorder,
        )
    }

    @Test
    fun `a payload refused before its campaign is known leaves the campaign out`() {
        CampaignAnalyticsTracks.trackRejected(id = null, rev = null, reason = "invalid_payload")

        assertEquals(listOf("campaign_action" to mapOf<String, Any>("action" to "rejected", "reason" to "invalid_payload")), recorder)
    }

    @Test
    fun `the campaign entry point is a glossary value of its own`() {
        assertEquals("campaign", AnalyticsGlossary.normalizeEntryPoint(CampaignAnalyticsTracks.ENTRY_POINT))
    }

    @Test
    fun `a share from the page is share_content on the campaign surface, with its campaign`() {
        CampaignAnalyticsTracks.trackShared("ipl-2027", contentType = "page")
        CampaignAnalyticsTracks.trackShared("ipl-2027", contentType = "podcast", podcastId = "42")

        assertEquals(
            listOf(
                "share_content" to mapOf("content_type" to "page", "surface" to "campaign", "campaign_id" to "ipl-2027"),
                "share_content" to mapOf("content_type" to "podcast", "podcast_id" to "42", "surface" to "campaign", "campaign_id" to "ipl-2027"),
            ),
            recorder,
        )
    }

    @Test
    fun `a show opened from a campaign page names it as the screen before`() {
        ScreenViews.show(ScreenViews.Registration(), "campaign")
        val show = ScreenViews.Registration()
        ScreenViews.show(show, "podcast_detail")
        AnalyticsHelper.trackPodcastInfoScreenViewed("42", entryPoint = "campaign")

        // The show's page already left: the trail no longer says where it came from.
        ScreenViews.leave(show)
        AnalyticsHelper.trackPodcastInfoScreenViewed("43")

        assertEquals(listOf("campaign", null), recorder.map { it.second["previous_screen"] })
        assertEquals("campaign", recorder.first().second["source"])
    }
}
