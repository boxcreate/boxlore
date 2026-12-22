package cx.aswin.boxlore.feature.home.campaign

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.airbnb.lottie.LottieCompositionFactory
import cx.aswin.boxlore.core.catalog.campaign.ActiveCampaign
import cx.aswin.boxlore.core.catalog.campaign.CampaignHint
import cx.aswin.boxlore.core.catalog.campaign.CampaignLogoTint
import cx.aswin.boxlore.core.catalog.campaign.CampaignLoops
import cx.aswin.boxlore.core.designsystem.layout.BoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.core.prefs.HeroCardStyle
import cx.aswin.boxlore.core.testing.BoxloreTestWindows
import cx.aswin.boxlore.core.testing.TestFixtures
import cx.aswin.boxlore.feature.home.HeroType
import cx.aswin.boxlore.feature.home.HomeFeedCallbacks
import cx.aswin.boxlore.feature.home.HomePlaybackUi
import cx.aswin.boxlore.feature.home.HomeScreen
import cx.aswin.boxlore.feature.home.HomeScreenCallbacks
import cx.aswin.boxlore.feature.home.HomeSheetUi
import cx.aswin.boxlore.feature.home.HomeUiState
import cx.aswin.boxlore.feature.home.SmartHeroItem
import cx.aswin.boxlore.feature.home.campaign.CampaignLogoFixtures.LABEL
import cx.aswin.boxlore.feature.home.campaign.CampaignLogoFixtures.TAP_HINT
import cx.aswin.boxlore.feature.home.campaign.CampaignLogoFixtures.campaign
import cx.aswin.boxlore.feature.home.components.LocalHeroCardStyle
import cx.aswin.boxlore.feature.home.components.LocalMarqueeAutoAdvance
import cx.aswin.boxlore.feature.home.components.TopControlBar
import cx.aswin.boxlore.feature.home.components.homeHeroStyle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The campaign logo in Home's top bar: its fallbacks, motion, tooltip, TalkBack name and action,
 * geometry and tap, and that a window change, fold or recreation never replays the animation or
 * shows the hint again.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1400dp-h1400dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeCampaignLogoTest {
    @get:Rule val composeRule = createComposeRule()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val source = FakeHomeCampaigns()
    private val opened = mutableListOf<ActiveCampaign>()
    private val window = mutableStateOf(BoxloreTestWindows.PHONE)
    private val style = mutableStateOf(HeroCardStyle.MARQUEE)
    private val motion = mutableStateOf(true)
    private val covered = mutableStateOf(false)

    private val still = ImageBitmap(160, 20)
    private val animation = LottieCompositionFactory.fromJsonStringSync(CampaignLogoFixtures.lottieJson(), null).value!!

    @After
    fun tearDown() = scope.cancel()

    /** The presenter Home uses, fed by a repository with [campaign] armed and its art (or [art]) decoded in time. */
    private fun presenter(campaign: ActiveCampaign? = campaign(), art: CampaignLogoArt? = null): HomeCampaignLogoPresenter {
        source.present(campaign)
        return HomeCampaignLogoPresenter(
            scope = scope,
            // Home's first snapshot comes after the boundary's decode, as caches take longer to restore.
            firstSnapshot = { yield() },
            decoder = { shown -> art ?: CampaignLogoArt(still, still.takeIf { shown.logo?.tint == CampaignLogoTint.NONE }, animation, null) },
            decodeDispatcher = Dispatchers.Unconfined,
            onFirstShown = {},
        ).also { it.start(source) }
    }

    @Test
    fun `a boundary swaps the wordmark and the logo with a short crossfade, at once with motion off`() {
        composeRule.mainClock.autoAdvance = false
        val presenter = presenter(campaign = null)
        renderHome(presenter)
        assertTrue(exists("home_wordmark"))
        assertFalse(exists(CAMPAIGN_LOGO_TAG))

        source.present(campaign())
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(80L)
        assertTrue("mid-crossfade both are drawn", exists("home_wordmark") && exists(CAMPAIGN_LOGO_TAG))
        composeRule.mainClock.advanceTimeBy(200L)
        assertFalse(exists("home_wordmark"))
        assertTrue(exists(CAMPAIGN_LOGO_TAG))

        motion.value = false
        source.present(null)
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeByFrame()
        assertTrue("withdrawn at the boundary", exists("home_wordmark"))
        assertFalse(exists(CAMPAIGN_LOGO_TAG))
    }

    /** A detail page over Home's pane, the full player or a feature announcement covers Home (the shell says so). */
    @Test
    fun `while something covers Home the logo is not counted as shown, does not play and holds its hint`() {
        covered.value = true
        val presenter = presenter()
        renderHome(presenter)
        composeRule.mainClock.advanceTimeBy(HINT_WAIT_MS + 2_000L)
        composeRule.waitForIdle()
        val logo = presenter.logo.value!!
        assertFalse("no tooltip over the covering page", tooltipShown())
        assertEquals(emptyList<CampaignHint>(), source.hintEvents)
        assertEquals(emptyList<String>(), source.shownMarks)
        assertFalse("the animation waits", logo.played)

        covered.value = false
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(HINT_WAIT_MS + 2_000L)
        composeRule.waitForIdle()
        assertEquals(1, source.shownMarks.size)
        assertEquals(listOf(CampaignHint.SHOWING), source.hintEvents)
        assertTrue("it plays once uncovered", logo.played)
    }

    @Test
    fun `the logo is a button named by the payload with the tap hint as its action`() {
        val presenter = presenter()
        renderHome(presenter)
        assertFalse(exists("home_wordmark"))
        val node = composeRule.onNodeWithTag(CAMPAIGN_LOGO_TAG).fetchSemanticsNode()
        assertEquals(listOf(LABEL), node.config[SemanticsProperties.ContentDescription])
        assertEquals(Role.Button, node.config.getOrNull(SemanticsProperties.Role))
        assertEquals(TAP_HINT, node.config[SemanticsActions.OnClick].label)

        composeRule.onNodeWithTag(CAMPAIGN_LOGO_TAG).performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(campaign()), opened)
        assertEquals(CampaignHintStep.DONE, presenter.logo.value?.hint)
        assertEquals(listOf(CampaignHint.TAPPED), source.hintEvents)
        composeRule.mainClock.advanceTimeBy(HINT_WAIT_MS)
        assertFalse("no hint after a tap", tooltipShown())
    }

    @Test
    fun `the logo keeps the bar's height and stays within 160dp with a 48dp touch target`() {
        val shown = mutableStateOf<HomeCampaignLogo?>(null)
        val shortcuts = mutableStateOf(true)
        val scroll = mutableStateOf(0f)
        composeRule.setContent {
            BoxLoreTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalCampaignMotionAllowed provides false) {
                    TopControlBar(
                        scrollFractionProvider = { scroll.value },
                        showUtilityIcons = shortcuts.value,
                        logo = shown.value?.let { logo -> { color, over -> CampaignLogo(logo, color, over, HomeCampaignCallbacks()) } },
                    )
                }
            }
        }
        fun barHeight(): Float {
            composeRule.waitForIdle()
            return composeRule.onNodeWithTag("home_top_bar").fetchSemanticsNode().boundsInRoot.height
        }
        for (aspect in listOf(2.0, 7.58, 8.0)) {
            val logo = campaign(aspectRatio = aspect).let { HomeCampaignLogo(it, it.logo!!, CampaignLogoArt(still, null, null, null)) }
            for ((withShortcuts, fraction) in listOf(true to 0f, true to 1f, false to 0f, false to 1f)) {
                val label = "aspect $aspect, shortcuts $withShortcuts, scroll $fraction"
                shortcuts.value = withShortcuts
                scroll.value = fraction
                shown.value = null
                val wordmark = barHeight()
                shown.value = logo
                assertEquals(label, wordmark, barHeight(), 0.5f)
                val node = composeRule.onNodeWithTag(CAMPAIGN_LOGO_TAG).fetchSemanticsNode()
                assertTrue("$label: ${node.boundsInRoot.width}dp wide", node.boundsInRoot.width <= 160.5f)
                assertEquals("$label: measured height", 20f, node.boundsInRoot.height, 0.5f)
                assertTrue("$label: touch height ${node.touchBoundsInRoot.height}", node.touchBoundsInRoot.height >= 47.5f)
            }
        }
    }

    @Test
    fun `with motion off the still is drawn and nothing plays`() {
        motion.value = false
        val presenter = presenter()
        renderHome(presenter)
        assertTrue(exists(CAMPAIGN_LOGO_STILL_TAG))
        assertFalse(exists(CAMPAIGN_LOGO_ANIMATION_TAG))
        assertFalse(presenter.logo.value!!.played)
    }

    /**
     * A neon-style mark, unlit on its first frame: the boundary's crossfade goes from the wordmark to
     * that first frame, never to the lit still; it plays and rests on the still. With motion off the
     * still shows from the boundary on, and stays when motion is allowed again.
     */
    @Test
    fun `an animating logo comes in on its first frame and rests on the still, the still never comes first`() {
        composeRule.mainClock.autoAdvance = false
        val neon = LottieCompositionFactory.fromJsonStringSync(CampaignLogoFixtures.lottieJson(litFrom = 3), null).value!!
        val presenter = presenter(campaign = null, art = CampaignLogoArt(solid(Color.Red), solid(Color.Red), neon, null))
        composeRule.setContent {
            CompositionLocalProvider(LocalCampaignMotionAllowed provides motion.value) {
                BoxLoreTheme(darkTheme = false, dynamicColor = false) {
                    Box(Modifier.testTag("slot").background(Color.White).padding(FRAME_PADDING_PX.dp)) {
                        CampaignLogoSlot(presenter.logo.collectAsState().value, Color.Green, overArtwork = false, HomeCampaignCallbacks())
                    }
                }
            }
        }
        composeRule.waitForIdle()

        source.present(campaign(tint = CampaignLogoTint.NONE))
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(48L)
        assertEquals("mid-crossfade", SlotArt.FIRST_FRAME, slotArt())
        composeRule.mainClock.advanceTimeBy(400L)
        assertEquals("playing", SlotArt.LIT, slotArt())
        composeRule.mainClock.advanceTimeBy(1_000L)
        assertEquals("at rest", SlotArt.STILL, slotArt())
        assertTrue(presenter.logo.value!!.played)

        motion.value = false
        source.present(campaign(tint = CampaignLogoTint.NONE, rev = 2))
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeByFrame()
        assertEquals("motion off: the still from the boundary", SlotArt.STILL, slotArt())
        motion.value = true
        composeRule.mainClock.advanceTimeBy(1_000L)
        assertEquals("motion back on: still the still", SlotArt.STILL, slotArt())
        assertFalse(exists(CAMPAIGN_LOGO_ANIMATION_TAG))
    }

    private enum class SlotArt { STILL, LIT, FIRST_FRAME, OTHER }

    /** What the slot draws: the red still, the animation's black lit mark, its blank first frame, or something else. */
    private fun slotArt(): SlotArt {
        val pixels = composeRule.onNodeWithTag("slot").captureToImage().toPixelMap()
        var still = 0
        var lit = 0
        for (x in 0 until pixels.width) {
            for (y in 0 until pixels.height) {
                val c = pixels[x, y]
                val high = maxOf(c.red, c.green, c.blue)
                if (c.red - maxOf(c.green, c.blue) > 0.3f) still++
                if (high < 0.6f && high - minOf(c.red, c.green, c.blue) < 0.1f) lit++
            }
        }
        return when {
            still > 0 -> SlotArt.STILL
            lit > 0 -> SlotArt.LIT
            exists(CAMPAIGN_LOGO_ANIMATION_TAG) -> SlotArt.FIRST_FRAME
            else -> SlotArt.OTHER
        }
    }

    @Test
    fun `the animation plays its loops once, then rests on the still`() {
        composeRule.mainClock.autoAdvance = false
        val presenter = presenter(campaign(loops = 2))
        renderHome(presenter)
        composeRule.mainClock.advanceTimeByFrame()
        assertTrue(exists(CAMPAIGN_LOGO_ANIMATION_TAG))
        composeRule.mainClock.advanceTimeBy(1_000L)
        assertFalse("two loops of a second each", presenter.logo.value!!.played)
        composeRule.mainClock.advanceTimeBy(1_500L)
        assertTrue(presenter.logo.value!!.played)
        assertTrue(exists(CAMPAIGN_LOGO_STILL_TAG))
        assertFalse(exists(CAMPAIGN_LOGO_ANIMATION_TAG))
    }

    /**
     * An animated WebP plays as the Lottie does: from its first frame once on screen, then the still,
     * its frames let go; the next boundary decodes it again and plays it there. With motion off it never starts.
     */
    @Test
    fun `an animated WebP logo plays its loops once from its first frame, rests on the still and plays again at the next boundary`() {
        val drawables = mutableListOf<FakeAnimatedDrawable>()
        source.present(campaign())
        val presenter = HomeCampaignLogoPresenter(
            scope = scope,
            firstSnapshot = { yield() },
            decoder = { _ -> CampaignLogoArt(still, null, null, null, webp = CampaignWebpMotion(FakeAnimatedDrawable().also { drawables += it }, loopMs = 1_000)) },
            decodeDispatcher = Dispatchers.Unconfined,
            onFirstShown = {},
        ).also { it.start(source) }
        covered.value = true
        renderHome(presenter)
        assertTrue("covered: it waits on its first frame", exists(CAMPAIGN_LOGO_ANIMATION_TAG))
        assertEquals(0, drawables.single().starts)

        covered.value = false
        composeRule.waitForIdle()
        assertTrue("on screen: it plays", drawables.single().isRunning)
        drawables.single().finish()
        composeRule.waitForIdle()
        val logo = presenter.logo.value!!
        assertTrue(logo.played)
        assertTrue("it rests on the still", exists(CAMPAIGN_LOGO_STILL_TAG))
        assertFalse(exists(CAMPAIGN_LOGO_ANIMATION_TAG))
        assertNull("its frames are let go", logo.art.webpFor(dark = false))

        source.present(campaign())
        composeRule.waitForIdle()
        assertEquals("the next boundary decodes it again", 2, drawables.size)
        assertTrue("and plays it", drawables.last().isRunning)

        motion.value = false
        source.present(campaign(rev = 2))
        composeRule.waitForIdle()
        assertTrue("motion off: the still", exists(CAMPAIGN_LOGO_STILL_TAG))
        assertEquals("and nothing starts", 0, drawables.last().starts)
    }

    /** An endless logo starts over each time Home is back in front, and only a new boundary's art replaces it. */
    @Test
    fun `an endless logo plays whenever Home is in front and never rests on its still`() {
        val drawable = FakeAnimatedDrawable()
        source.present(campaign(loops = CampaignLoops.FOREVER))
        val presenter = HomeCampaignLogoPresenter(
            scope = scope,
            firstSnapshot = { yield() },
            decoder = { _ -> CampaignLogoArt(still, null, null, null, webp = CampaignWebpMotion(drawable, loopMs = 1_000, endless = true)) },
            decodeDispatcher = Dispatchers.Unconfined,
            onFirstShown = {},
        ).also { it.start(source) }
        renderHome(presenter)
        for (layout in listOf(BoxloreTestWindows.TABLET, BoxloreTestWindows.PHONE)) {
            covered.value = true
            composeRule.waitForIdle()
            assertFalse("covered: it stops", drawable.isRunning)
            window.value = layout
            covered.value = false
            composeRule.waitForIdle()
            assertTrue("${layout.widthDp}dp: it plays", drawable.isRunning && exists(CAMPAIGN_LOGO_ANIMATION_TAG))
        }
        assertFalse(presenter.logo.value!!.played)
    }

    /**
     * Full-colour (`none`) art draws its dark file in the app's dark theme, whatever the system's, and
     * sits on a solid tonal pill only over Marquee's cover; `theme` art never gets the pill.
     */
    @Test
    fun `full-colour art follows the app's dark theme and gets its backing only over the cover`() {
        val light = solid(Color.Red)
        val dark = solid(Color.Blue)
        val full = campaign(tint = CampaignLogoTint.NONE).let { HomeCampaignLogo(it, it.logo!!, CampaignLogoArt(light, dark, null, null)) }
        val themed = campaign().let { HomeCampaignLogo(it, it.logo!!, CampaignLogoArt(light, null, null, null)) }
        composeRule.setContent {
            Column {
                LogoFrame("app_dark", appDark = true, full, overArtwork = false)
                LogoFrame("app_light", appDark = false, full, overArtwork = false)
                LogoFrame("full_over_cover", appDark = false, full, overArtwork = true)
                LogoFrame("theme_over_cover", appDark = false, themed, overArtwork = true)
            }
        }
        composeRule.waitForIdle()
        fun pixels(tag: String) = composeRule.onNodeWithTag(tag).captureToImage().toPixelMap()
        fun centre(tag: String) = pixels(tag).let { it[it.width / 2, it.height / 2] }
        fun besideArt(tag: String) = pixels(tag).let { it[FRAME_PADDING_PX - 2, it.height / 2] }

        assertEquals("app dark, system light: the dark file", Color.Blue, centre("app_dark"))
        assertEquals("app light, system dark: the light file", Color.Red, centre("app_light"))
        assertEquals("no backing off the cover", Color.Magenta, besideArt("app_light"))
        assertNotEquals("a solid pill over the cover", Color.Magenta, besideArt("full_over_cover"))
        assertEquals("theme art takes the bar's colour, no pill", Color.Magenta, besideArt("theme_over_cover"))
    }

    /** [logo] in a magenta frame, under the app theme [appDark] with the system theme the opposite. */
    @Composable
    private fun LogoFrame(tag: String, appDark: Boolean, logo: HomeCampaignLogo, overArtwork: Boolean) {
        val base = LocalConfiguration.current
        val system = Configuration(base).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                if (appDark) Configuration.UI_MODE_NIGHT_NO else Configuration.UI_MODE_NIGHT_YES
        }
        CompositionLocalProvider(LocalConfiguration provides system, LocalCampaignMotionAllowed provides false) {
            BoxLoreTheme(darkTheme = appDark, dynamicColor = false) {
                Box(Modifier.testTag(tag).background(Color.Magenta).padding(FRAME_PADDING_PX.dp)) {
                    CampaignLogo(logo, Color.Green, overArtwork, HomeCampaignCallbacks())
                }
            }
        }
    }

    private fun solid(color: Color) = ImageBitmap(160, 20).also { bitmap ->
        Canvas(bitmap).drawRect(0f, 0f, 160f, 20f, Paint().apply { this.color = color })
    }

    @Test
    fun `the tap hint shows once, under the logo, without moving anything`() {
        val presenter = presenter()
        renderHome(presenter)
        val before = composeRule.onNodeWithTag("home_top_bar").fetchSemanticsNode().boundsInRoot
        composeRule.mainClock.advanceTimeBy(HINT_WAIT_MS)
        composeRule.waitForIdle()
        assertTrue("the tooltip opened", tooltipShown())
        assertEquals(before, composeRule.onNodeWithTag("home_top_bar").fetchSemanticsNode().boundsInRoot)
        assertEquals(listOf(CampaignHint.SHOWING), source.hintEvents)
        assertEquals(CampaignHintStep.DONE, presenter.logo.value!!.hint)
    }

    @Test
    fun `without a tap hint the logo shows no tooltip and stays a named button that opens the campaign`() {
        val noHint = campaign(tapHint = null)
        val presenter = presenter(noHint)
        renderHome(presenter)
        composeRule.mainClock.advanceTimeBy(HINT_WAIT_MS)
        composeRule.waitForIdle()
        assertTrue("no tooltip opened", composeRule.onAllNodes(isPopup()).fetchSemanticsNodes().isEmpty())
        assertEquals("no showing is counted", emptyList<CampaignHint>(), source.hintEvents)

        val node = composeRule.onNodeWithTag(CAMPAIGN_LOGO_TAG).fetchSemanticsNode()
        assertEquals(listOf(LABEL), node.config[SemanticsProperties.ContentDescription])
        assertEquals(Role.Button, node.config.getOrNull(SemanticsProperties.Role))
        composeRule.onNodeWithTag(CAMPAIGN_LOGO_TAG).performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(noHint), opened)
    }

    /**
     * The logo moves between Marquee's bar (phones) and the plain column's (tablets) as the window
     * crosses the 600dp and 480dp gates, a foldable opens and closes, and the window is resized; and
     * the Activity is recreated. The same logo stays, its animation never replays and its hint never
     * shows again.
     */
    @Test
    fun `window changes, folds and recreation never replay the animation or show the hint again`() {
        val presenter = presenter()
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent { HomeContent(presenter) }
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(HINT_WAIT_MS + 3_000L)
        composeRule.waitForIdle()
        val logo = presenter.logo.value!!
        assertTrue("played on the phone", logo.played)
        assertEquals(listOf(CampaignHint.SHOWING), source.hintEvents)

        val steps = listOf(
            BoxloreTestWindows.PIXEL_FOLD,
            BoxloreTestWindows.PHONE,
            BoxloreTestWindows.W600_H900,
            BoxloreTestWindows.W599_H900,
            BoxloreTestWindows.GATE_600x480,
            BoxloreTestWindows.GATE_599x479,
            BoxloreTestWindows.TABLET,
            BoxloreTestWindows.FOLD_BOOK,
            BoxloreTestWindows.FOLD_TABLETOP,
            BoxloreTestWindows.SPLIT_HALF,
            BoxloreWindowLayout(700f, 900f),
            BoxloreTestWindows.COVER_443,
        )
        for (layout in steps) {
            window.value = layout
            composeRule.waitForIdle()
            composeRule.mainClock.advanceTimeBy(HINT_WAIT_MS)
            composeRule.waitForIdle()
            assertStill("${layout.widthDp}x${layout.heightDp}", presenter, logo)
        }
        restoration.emulateSavedInstanceStateRestore()
        composeRule.mainClock.advanceTimeBy(HINT_WAIT_MS)
        composeRule.waitForIdle()
        assertStill("after recreation", presenter, logo)
    }

    @Test
    fun `a resize while the animation plays shows the still from then on`() {
        composeRule.mainClock.autoAdvance = false
        val presenter = presenter(campaign(loops = 3))
        renderHome(presenter)
        composeRule.mainClock.advanceTimeBy(500L)
        assertTrue(exists(CAMPAIGN_LOGO_ANIMATION_TAG))
        window.value = BoxloreTestWindows.PIXEL_FOLD
        composeRule.mainClock.advanceTimeBy(100L)
        assertTrue(presenter.logo.value!!.played)
        assertFalse(exists(CAMPAIGN_LOGO_ANIMATION_TAG))
        window.value = BoxloreTestWindows.PHONE
        composeRule.mainClock.advanceTimeBy(100L)
        assertFalse("no replay after unfolding", exists(CAMPAIGN_LOGO_ANIMATION_TAG))
    }

    private fun assertStill(label: String, presenter: HomeCampaignLogoPresenter, logo: HomeCampaignLogo) {
        assertSame("$label: the same logo", logo, presenter.logo.value)
        assertTrue("$label: the logo is shown", exists(CAMPAIGN_LOGO_TAG))
        assertFalse("$label: the wordmark came back", exists("home_wordmark"))
        assertFalse("$label: the animation replayed", exists(CAMPAIGN_LOGO_ANIMATION_TAG))
        assertTrue("$label: the still", exists(CAMPAIGN_LOGO_STILL_TAG))
        assertEquals("$label: the hint was asked for again", listOf(CampaignHint.SHOWING), source.hintEvents)
    }

    private fun exists(tag: String) = composeRule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun tooltipShown() = composeRule.onAllNodesWithText(TAP_HINT).fetchSemanticsNodes().isNotEmpty()

    private fun renderHome(presenter: HomeCampaignLogoPresenter) {
        composeRule.setContent { HomeContent(presenter) }
        composeRule.waitForIdle()
    }

    @Composable
    private fun HomeContent(presenter: HomeCampaignLogoPresenter) {
        val layout = window.value
        val logo = presenter.logo.collectAsState().value
        CompositionLocalProvider(
            LocalBoxloreWindowLayout provides layout,
            LocalHeroCardStyle provides homeHeroStyle(style.value, layout.usesTabletLayout),
            LocalMarqueeAutoAdvance provides false,
            LocalCampaignMotionAllowed provides motion.value,
            LocalHomeCovered provides covered.value,
        ) {
            BoxLoreTheme(dynamicColor = false) {
                Box(Modifier.size(layout.widthDp.dp, layout.heightDp.dp)) {
                    HomeScreen(
                        uiState = HomeUiState(heroItems = heroItems, discoverPodcasts = emptyList(), isRecommendationsLoading = false, isEditorialRowsLoading = false),
                        playback = HomePlaybackUi(null, null, false),
                        sheets = HomeSheetUi(),
                        callbacks = HomeScreenCallbacks(
                            feed = feedCallbacks(),
                            campaign = HomeCampaignCallbacks(
                                onLogoShown = presenter::onLogoShown,
                                onHintReady = presenter::onHintReady,
                                onLogoClick = { logo -> presenter.onLogoClick(logo)?.let { opened += it } },
                            ),
                        ),
                        campaignLogo = logo,
                    )
                }
            }
        }
    }

    private val heroItems = List(3) { index ->
        val podcast = TestFixtures.podcast(id = "$index", title = "Show $index", imageUrl = "")
            .copy(latestEpisode = TestFixtures.episode(id = "e$index", title = "Episode $index", podcastId = "$index"))
        SmartHeroItem(HeroType.RESUME, podcast, "Continue listening")
    }

    private fun feedCallbacks() = HomeFeedCallbacks(
        onPodcastClick = { _, _, _, _ -> }, onHeroArrowClick = { _, _ -> }, onEpisodeClick = { _: Episode, _: Podcast, _: String? -> },
        onPlayClick = null, onNavigateToLibrary = null, onNavigateToDownloads = null, onNavigateToExplore = null,
        onToggleSubscription = {}, onTogglePlayback = {}, onSelectCategory = {}, onPodcastSelected = {},
        onPlayMix = {}, onMixModeChanged = {}, onPlayEpisode = { _, _, _ -> }, onImportClick = {},
        onAiOnboardingClick = {}, onDismissImportBanner = {}, onBriefingClick = {}, onDismissBriefing = {},
        onDismissBriefingForever = {}, onFeedbackClick = {},
    )

    private companion object {
        /** Longer than the hint's wait after the logo comes on screen. */
        const val HINT_WAIT_MS = 1_500L

        /** The frame around the logo in pixel tests (1 px a dp at mdpi). */
        const val FRAME_PADDING_PX = 8
    }
}
