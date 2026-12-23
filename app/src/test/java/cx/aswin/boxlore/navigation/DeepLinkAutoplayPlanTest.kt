package cx.aswin.boxlore.navigation

import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.feature.info.EpisodeInfoUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Old autoplay share links (`autoplay=true`, `t=`) keep starting and seeking their episode when the
 * page shows it under the phone's own ID, a page loaded for another link never plays, and a play
 * from a campaign page carries the `campaign` entry point.
 */
class DeepLinkAutoplayPlanTest {
    private val page = EpisodeInfoUiState.Success(
        episode = Episode("-9", "Episode", "", "https://cdn.example/9.mp3", podcastId = "920666"),
        podcastId = "920666",
        podcastTitle = "Show",
        requestedEpisodeId = "5001",
    )

    @Test
    fun `a link ID that resolves to the phone's own ID still autoplays and seeks`() {
        val plan = deepLinkAutoplayPlan("5001", autoplay = "true", t = 90, start = null, success = page, currentEpisodeId = null)

        assertEquals(DeepLinkAutoplayPlan(startEpisode = true, seekToMs = 90_000L, playAfterSeek = true), plan)
    }

    @Test
    fun `the player already on the page's episode only seeks`() {
        val plan = deepLinkAutoplayPlan("5001", autoplay = "true", t = null, start = 10, success = page, currentEpisodeId = "-9")

        assertEquals(DeepLinkAutoplayPlan(startEpisode = false, seekToMs = 10_000L, playAfterSeek = true), plan)
    }

    @Test
    fun `a link without autoplay moves its own episode without playing it, and never another one`() {
        val loaded = deepLinkAutoplayPlan("5001", autoplay = "false", t = 30, start = 10, success = page, currentEpisodeId = "-9")
        assertEquals(DeepLinkAutoplayPlan(startEpisode = false, seekToMs = 30_000L, playAfterSeek = false), loaded)

        listOf("7", null).forEach { other ->
            val plan = deepLinkAutoplayPlan("5001", autoplay = "false", t = 30, start = 10, success = page, currentEpisodeId = other)
            assertEquals("player holds $other", DeepLinkAutoplayPlan(startEpisode = false, seekToMs = null, playAfterSeek = false), plan)
        }
    }

    @Test
    fun `a play from a campaign page is logged with the campaign entry point, other links with none`() {
        val campaign = deepLinkAutoplayPlan("5001", autoplay = "true", t = null, start = null, success = page, currentEpisodeId = null, entryPoint = "campaign")
        assertEquals(DeepLinkAutoplayPlan(startEpisode = true, seekToMs = null, playAfterSeek = true, playEntryPoint = "campaign"), campaign)

        listOf(null, "share", "episode_info").forEach { entryPoint ->
            val plan = deepLinkAutoplayPlan("5001", autoplay = "true", t = null, start = null, success = page, currentEpisodeId = null, entryPoint = entryPoint)
            assertEquals(entryPoint, DeepLinkAutoplayPlan(startEpisode = true, seekToMs = null, playAfterSeek = true), plan)
        }
    }

    @Test
    fun `a page loaded for another link never plays`() {
        assertNull(deepLinkAutoplayPlan("6001", autoplay = "true", t = 90, start = null, success = page, currentEpisodeId = null))
    }
}
