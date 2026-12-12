package cx.aswin.boxlore.feature.home

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.ColorDrawable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.junit4.createComposeRule
import com.airbnb.lottie.LottieDrawable
import cx.aswin.boxlore.core.catalog.campaign.ActiveCampaign
import cx.aswin.boxlore.core.catalog.campaign.CampaignFocus
import cx.aswin.boxlore.core.catalog.campaign.CampaignHeroOutcome
import cx.aswin.boxlore.core.catalog.campaign.CampaignHeroPart
import cx.aswin.boxlore.core.catalog.campaign.CampaignHeroPosition
import cx.aswin.boxlore.core.catalog.campaign.CampaignPresence
import cx.aswin.boxlore.core.catalog.campaign.CampaignPresentation
import cx.aswin.boxlore.core.catalog.campaign.CampaignSpecKey
import cx.aswin.boxlore.feature.home.campaign.FakeWebpDecoder
import cx.aswin.boxlore.feature.home.campaign.animatedWebp
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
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
        val thin = decodeHeroPromoArt(png(9000, 60, GREEN), cardSidePx = 100)
        assertTrue("a long, thin file is bounded on its longer side too", thin!!.image.width <= MAX_DECODED_SIDE_PX)

        assertNull("a broken file", decodeHeroPromoArt(temp.newFile("broken.webp").apply { writeText("not an image") }, cardSidePx = 100))
        assertNull("a missing file", decodeHeroPromoArt(File(temp.root, "gone.webp"), cardSidePx = 100))
    }

    @Test fun `an animation of the art's shape is parsed with it, and any other leaves the still`() {
        val wide = png(800, 450, GREEN)
        assertNotNull("16:9 art and a 16:9 canvas", decodeHeroPromoArt(wide, cardSidePx = 100, animationFile = lottie(1600, 900))?.animation)
        assertNull("a square canvas would crop differently", decodeHeroPromoArt(wide, cardSidePx = 100, animationFile = lottie(900, 900))?.animation)
        val broken = decodeHeroPromoArt(wide, cardSidePx = 100, animationFile = temp.newFile("broken.json").apply { writeText("{") })
        assertNotNull("a broken animation keeps the art", broken)
        assertNull("and draws the still", broken?.animation)
        assertTrue(sameShape(1920, 1080, 1919, 1080))
        assertFalse(sameShape(1920, 1080, 1080, 1080))

        // Compose's LottieAnimation has no callback to decode a picture while drawing, so the file's pictures are decoded as it is read.
        val pictured = decodeHeroPromoArt(wide, cardSidePx = 100, animationFile = lottie(160, 90, picture = pngUri(16, 9, GREEN)))?.animation
        assertNotNull("an animation carrying a picture plays", pictured)
        val frame = Bitmap.createBitmap(160, 90, Bitmap.Config.ARGB_8888)
        LottieDrawable().apply {
            setComposition(pictured!!)
            setBounds(0, 0, 160, 90)
        }.draw(Canvas(frame))
        assertEquals("and draws its picture", GREEN, frame.getPixel(10, 10))
        val undecodable = lottie(160, 90, picture = "data:image/png;base64,AAAA")
        assertNull("a picture that doesn't decode leaves the still", decodeHeroPromoArt(wide, cardSidePx = 100, animationFile = undecodable)?.animation)
    }

    @Test fun `wide art decodes with the main art, which keeps its animation, and a wide file that fails leaves the main art`() {
        val main = png(80, 100, GREEN)
        val wide = png(200, 100, GREEN)
        val both = runBlocking { HeroPromoArtCache.load("wide-ok", main, cardSidePx = 100, animation = lottie(80, 100), wide = wide) }
        assertNotNull(both?.wide)
        assertEquals("the wide art keeps its shape", 2f, both!!.wide!!.width.toFloat() / both.wide!!.height, 0.05f)
        assertEquals("its tone is read with it", GREEN, both.widePalette?.average)
        assertNotNull("the main art keeps its animation", both.animation)

        val brokenWide = temp.newFile("broken-wide.webp").apply { writeText("not an image") }
        val fallback = runBlocking { HeroPromoArtCache.load("wide-broken", main, cardSidePx = 100, animation = lottie(80, 100), wide = brokenWide) }
        assertNotNull("a broken wide file never hides the slide", fallback)
        assertNull("the main art draws in every card", fallback?.wide)
        assertNotNull(fallback?.animation)
        val missing = runBlocking { HeroPromoArtCache.load("wide-missing", main, cardSidePx = 100, wide = File(temp.root, "gone.webp")) }
        assertNull(missing?.wide)

        val plain = campaign("good", main)
        val withWide = plain.copy(hero = plain.hero!!.copy(wideArtwork = wide, wideFocus = CampaignFocus(0.7, 0.4), show = setOf(CampaignHeroPart.TITLE)))
        assertNotEquals("new wide art is new art", HeroPromoArtCache.keyOf(plain), HeroPromoArtCache.keyOf(withWide))
        val slide = HeroPromoUi.from(withWide, both)!!
        assertEquals(setOf(CampaignHeroPart.TITLE), slide.show)
        assertEquals(0.7f, slide.wideFocusX, 0.001f)
        assertEquals(0.4f, slide.wideFocusY, 0.001f)
    }

    @Test fun `an animated WebP of the art's shape decodes no larger than the card draws it, and any other or a failed decode leaves the still`() {
        val wide = png(800, 450, GREEN)
        val file = temp.newFile("hero.webp").apply { writeBytes(animatedWebp(1120, 630)) }
        val decoder = FakeWebpDecoder()
        val art = decodeHeroPromoArt(wide, cardSidePx = 100, webp = HeroPromoWebp(file, loops = 2, decoder))
        assertNotNull("it plays over the still", art?.webp)
        assertSame(art?.webp, art?.motion)
        assertEquals("its shorter side at the card's, like the still, with its loops", listOf(listOf(178, 100, 2)), decoder.asked)
        assertEquals("one loop's length, read from its frames", 1_000L, art?.motion?.loopMs)
        val large = FakeWebpDecoder().also { decodeHeroPromoArt(wide, cardSidePx = 2_400, webp = HeroPromoWebp(file, decoder = it)) }
        assertEquals("never enlarged", listOf(1120, 630, 1), large.asked.single())

        val fallbacks = mapOf(
            "a square canvas would crop differently" to HeroPromoWebp(temp.newFile("square.webp").apply { writeBytes(animatedWebp(630, 630)) }, decoder = FakeWebpDecoder()),
            "not an animated WebP" to HeroPromoWebp(wide, decoder = FakeWebpDecoder()),
            "a decode that throws" to HeroPromoWebp(file, decoder = FakeWebpDecoder { error("broken") }),
            "out of memory" to HeroPromoWebp(file, decoder = FakeWebpDecoder { throw OutOfMemoryError() }),
            "a drawable that doesn't play" to HeroPromoWebp(file, decoder = FakeWebpDecoder { ColorDrawable() }),
            "nothing decoded" to HeroPromoWebp(file, decoder = FakeWebpDecoder { null }),
        )
        for ((label, webp) in fallbacks) {
            val still = decodeHeroPromoArt(wide, cardSidePx = 100, webp = webp)
            assertNotNull("$label: the slide keeps its art", still)
            assertNull("$label: and draws its still", still?.motion)
        }
    }

    @Test fun `Home's slide waits for its art, comes back drawn at once, and stays out when the art fails`() {
        val good = campaign("good", png(64, 64, GREEN))
        val broken = campaign("broken", temp.newFile("broken.webp").apply { writeText("not an image") })
        runBlocking { HeroPromoArtCache.load(HeroPromoArtCache.keyOf(broken)!!, broken.hero!!.artwork, 100) }
        val campaign = mutableStateOf<ActiveCampaign?>(broken)
        var slide: HeroPromo? = null
        val drawn = mutableListOf<Boolean>()
        composeRule.setContent {
            slide = rememberHeroPromo(campaign.value, presence = null, actions = HomeCampaignActions())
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
        val plays = slide?.plays

        campaign.value = null
        composeRule.waitForIdle()
        drawn.clear()
        campaign.value = good
        composeRule.waitForIdle()
        assertTrue("back on Home, the slide draws from its first composition ($drawn)", drawn.first())
        assertSame("and keeps whether its animation has played", plays, slide?.plays)

        // Another campaign in between (A, B, A): A still keeps whether it played.
        campaign.value = this.campaign("other", png(64, 64, GREEN))
        composeRule.waitForIdle()
        repeat(100) {
            if (slide?.ui?.key != "other") {
                Thread.sleep(20)
                composeRule.waitForIdle()
            }
        }
        assertEquals("other", slide?.ui?.key)
        campaign.value = good
        composeRule.waitForIdle()
        repeat(100) {
            if (slide?.ui?.key != "good") {
                Thread.sleep(20)
                composeRule.waitForIdle()
            }
        }
        assertSame("a campaign that comes back after another keeps whether it played", plays, slide?.plays)
        val animated = good.copy(hero = good.hero!!.copy(animation = lottie(64, 64), loops = 3))
        assertNotEquals("a new animation is new art", HeroPromoArtCache.keyOf(good), HeroPromoArtCache.keyOf(animated))
        assertNotEquals("so is a new animated WebP", HeroPromoArtCache.keyOf(good), HeroPromoArtCache.keyOf(good.copy(hero = good.hero!!.copy(animatedWebp = File(temp.root, "hero.webp")))))
        assertEquals(3, HeroPromoUi.from(animated, slide?.ui?.art)?.loops)
    }

    @Test fun `the slide sits where the listener's rules put it, with a × only when it changes something`() {
        val campaign = campaign("good", File("art.webp"))
        val art = HeroPromoArt(Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).asImageBitmap(), null)
        fun presence(hero: CampaignHeroOutcome, onClose: CampaignHeroOutcome = hero) = CampaignPresence(campaign.key, hero, pill = false, heroOnClose = onClose)
        val first = HeroPromoUi.from(campaign, art, presence(CampaignHeroOutcome.FIRST, onClose = CampaignHeroOutcome.HIDE))!!
        assertFalse(first.atEnd)
        assertEquals(CampaignHeroOutcome.HIDE, first.closesTo)
        val end = HeroPromoUi.from(campaign, art, presence(CampaignHeroOutcome.END))!!
        assertTrue(end.atEnd)
        assertNull("its × would change nothing", end.closesTo)
        assertNull("left for the pill", HeroPromoUi.from(campaign, art, presence(CampaignHeroOutcome.PILL)))
        assertNull("hidden", HeroPromoUi.from(campaign, art, presence(CampaignHeroOutcome.HIDE)))
        assertNull("another campaign's presence shows nothing", HeroPromoUi.from(campaign, art, presence(CampaignHeroOutcome.FIRST).copy(key = CampaignSpecKey("other", 1, "x"))))
    }

    private fun campaign(digest: String, artwork: File) = ActiveCampaign(
        key = CampaignSpecKey("ipl-2027", 1, digest),
        logo = null,
        hero = ActiveCampaign.Hero(artwork, CampaignFocus.CENTER, null, "Cricket season", "Podcasts for cricket season", null, "See the picks", CampaignHeroPosition.FIRST),
        pageUrl = "https://boxlore.in/c/ipl-2027/",
        presentation = CampaignPresentation.FULLSCREEN,
        pageTitle = "Cricket season",
    )

    /** A Lottie canvas of [width] x [height]; with [picture] (a data URI), one image layer draws it over the whole canvas. */
    private fun lottie(width: Int, height: Int, picture: String? = null): File = temp.newFile().apply {
        val assets = picture?.let { """"assets":[{"id":"image_0","w":$width,"h":$height,"u":"","p":"$it","e":1}],""" }.orEmpty()
        val transform = """{"o":{"a":0,"k":100},"r":{"a":0,"k":0},"p":{"a":0,"k":[0,0,0]},"a":{"a":0,"k":[0,0,0]},"s":{"a":0,"k":[100,100,100]}}"""
        val layers = picture?.let { """[{"ddd":0,"ind":1,"ty":2,"refId":"image_0","ks":$transform,"ip":0,"op":30,"st":0}]""" } ?: "[]"
        writeText("""{"v":"5.7.4","fr":30,"ip":0,"op":30,"w":$width,"h":$height,$assets"layers":$layers}""")
    }

    private fun pngUri(width: Int, height: Int, colour: Int): String {
        val bytes = java.io.ByteArrayOutputStream().also { Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(colour) }.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return "data:image/png;base64," + java.util.Base64.getEncoder().encodeToString(bytes.toByteArray())
    }

    private fun png(width: Int, height: Int, colour: Int): File {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(colour) }
        return temp.newFile().apply { outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    }

    private companion object {
        const val GREEN = 0xFF1E8B3A.toInt()
    }
}
