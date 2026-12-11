package cx.aswin.boxlore.core.analytics

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** `campaign_action` property shapes and the `campaign` entry point. */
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
    }

    @Test
    fun `each action carries the campaign, its rev and what the action needs`() {
        CampaignAnalyticsTracks.trackShown("ipl-2027", rev = 2, entry = "hero")
        CampaignAnalyticsTracks.trackPageOpened("ipl-2027", rev = 2, entry = "logo", presentation = "fullscreen", openedIn = "browser")
        CampaignAnalyticsTracks.trackPageFailed("ipl-2027", rev = 2, reason = "offline")
        CampaignAnalyticsTracks.trackRejected("ipl-2027", rev = 2, reason = "asset_hash")

        val campaign = mapOf("campaign_id" to "ipl-2027", "campaign_rev" to 2)
        assertEquals(
            listOf(
                "campaign_action" to mapOf("action" to "shown", "entry" to "hero") + campaign,
                "campaign_action" to
                    mapOf("action" to "page_opened", "entry" to "logo", "presentation" to "fullscreen", "opened_in" to "browser") + campaign,
                "campaign_action" to mapOf("action" to "page_failed", "reason" to "offline") + campaign,
                "campaign_action" to mapOf("action" to "rejected", "reason" to "asset_hash") + campaign,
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
}
