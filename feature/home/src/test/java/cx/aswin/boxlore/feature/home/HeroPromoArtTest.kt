package cx.aswin.boxlore.feature.home

import android.graphics.Bitmap
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import cx.aswin.boxlore.core.catalog.campaign.ActiveCampaign
import cx.aswin.boxlore.core.catalog.campaign.CampaignFocus
import cx.aswin.boxlore.core.catalog.campaign.CampaignHeroPosition
import cx.aswin.boxlore.core.catalog.campaign.CampaignPresentation
import cx.aswin.boxlore.core.catalog.campaign.CampaignSpecKey
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The campaign slide's art: decoded at card size with its colours before the slide shows, and a slide left out when it cannot be. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HeroPromoArtTest {
    @get:Rule val composeRule = createComposeRule()

    @get:Rule val temp = TemporaryFolder()

    @Test fun `the art decodes at card size with its colours, and a broken or missing file gives none`() {
        val art = decodeHeroPromoArt(png(800, 400, GREEN), cardSidePx = 100)
        assertNotNull(art)
        assertEquals("the shorter side is the card's", 100, art!!.image.height)
        assertEquals("the art keeps its shape", 200, art.image.width)
        assertEquals("its tone is read with it", GREEN, art.palette?.average)

        val small = decodeHeroPromoArt(png(40, 60, GREEN), cardSidePx = 100)
        assertEquals("small art is never enlarged", 40, small?.image?.width)

        assertNull("a broken file", decodeHeroPromoArt(temp.newFile("broken.webp").apply { writeText("not an image") }, cardSidePx = 100))
        assertNull("a missing file", decodeHeroPromoArt(File(temp.root, "gone.webp"), cardSidePx = 100))
    }

    @Test fun `Home's slide waits for its art, comes back drawn at once, and stays out when the art fails`() {
        val good = campaign("good", png(64, 64, GREEN))
        val broken = campaign("broken", temp.newFile("broken.webp").apply { writeText("not an image") })
        runBlocking { HeroPromoArtCache.load(HeroPromoArtCache.keyOf(broken)!!, broken.hero!!.artwork, 100) }
        val campaign = mutableStateOf<ActiveCampaign?>(broken)
        var slide: HeroPromo? = null
        val drawn = mutableListOf<Boolean>()
        composeRule.setContent {
            slide = rememberHeroPromo(campaign.value, onOpen = {}, onShown = {})
            drawn += slide != null
        }
        composeRule.waitForIdle()
        assertNull("art that fails to decode leaves the slide out", slide)

        campaign.value = good
        composeRule.waitForIdle()
        // The art decodes off the main thread; Home's slide waits for it.
        repeat(100) {
            if (slide == null) {
                Thread.sleep(20)
                composeRule.waitForIdle()
            }
        }
        assertEquals("good", slide?.ui?.key)
        assertNotNull("the slide carries its decoded art", slide?.ui?.art)

        campaign.value = null
        composeRule.waitForIdle()
        drawn.clear()
        campaign.value = good
        composeRule.waitForIdle()
        assertTrue("back on Home, the slide draws from its first composition ($drawn)", drawn.first())
    }

    private fun campaign(digest: String, artwork: File) = ActiveCampaign(
        key = CampaignSpecKey("ipl-2027", 1, digest),
        logo = null,
        hero = ActiveCampaign.Hero(artwork, CampaignFocus.CENTER, null, "Cricket season", "Podcasts for cricket season", null, "See the picks", CampaignHeroPosition.FIRST),
        pageUrl = "https://boxlore.in/c/ipl-2027/",
        presentation = CampaignPresentation.FULLSCREEN,
        pageTitle = "Cricket season",
    )

    private fun png(width: Int, height: Int, colour: Int): File {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(colour) }
        return temp.newFile().apply { outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    }

    private companion object {
        const val GREEN = 0xFF1E8B3A.toInt()
    }
}
