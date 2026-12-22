package cx.aswin.boxlore.feature.home.campaign

import android.content.Context
import android.graphics.Bitmap
import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.takeOrElse
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import com.airbnb.lottie.LottieCompositionFactory
import cx.aswin.boxlore.core.catalog.campaign.ActiveCampaign
import cx.aswin.boxlore.core.catalog.campaign.CampaignHeroOutcome
import cx.aswin.boxlore.core.catalog.campaign.CampaignLineup
import cx.aswin.boxlore.core.catalog.campaign.CampaignPillLayout
import cx.aswin.boxlore.core.catalog.campaign.CampaignPresence
import cx.aswin.boxlore.core.catalog.campaign.CampaignPresentation
import cx.aswin.boxlore.core.catalog.campaign.CampaignSpecKey
import cx.aswin.boxlore.core.catalog.campaign.CampaignSurface
import cx.aswin.boxlore.core.catalog.campaign.ShownCampaign
import cx.aswin.boxlore.core.designsystem.layout.BoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import cx.aswin.boxlore.core.model.Briefing
import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.core.prefs.HeroCardStyle
import cx.aswin.boxlore.core.testing.BoxloreTestWindows
import cx.aswin.boxlore.core.testing.TestFixtures
import cx.aswin.boxlore.feature.home.HomeCampaignActions
import cx.aswin.boxlore.feature.home.HomeFeedCallbacks
import cx.aswin.boxlore.feature.home.HomePlaybackUi
import cx.aswin.boxlore.feature.home.HomeScreen
import cx.aswin.boxlore.feature.home.HomeScreenCallbacks
import cx.aswin.boxlore.feature.home.HomeSectionsUiState
import cx.aswin.boxlore.feature.home.HomeSheetUi
import cx.aswin.boxlore.feature.home.HomeUiState
import cx.aswin.boxlore.feature.home.LocalHomeSectionsUiState
import cx.aswin.boxlore.feature.home.components.HeroPromoPlays
import cx.aswin.boxlore.feature.home.components.LocalHeroCardStyle
import cx.aswin.boxlore.feature.home.rememberHomeCampaignActions
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

/**
 * The Home pill: where it sits on Home with and without shows and on two-column tablets, what its
 * parts do, its one animation across window changes, reduced motion, small windows, and the × with Undo.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1400dp-h1400dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeCampaignPillTest {
    @get:Rule val composeRule = createComposeRule()

    @get:Rule val temp = TemporaryFolder()

    private val window = mutableStateOf(BoxloreTestWindows.PHONE)
    private val sections = HomeSectionsUiState.initial()
    private var opened = 0
    private var shown = 0
    private var closed = 0
    private val shownKeys = mutableListOf<String>()
    private val slotWidth = mutableStateOf(Dp.Unspecified)
    private val covered = mutableStateOf(false)
    private val row = mutableStateOf(emptyList<HomePill>())
    private val fontScale = mutableStateOf(1f)
    private val direction = mutableStateOf(LayoutDirection.Ltr)
    private val lifecycleOwner = object : LifecycleOwner {
        val registry = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
        override val lifecycle: Lifecycle get() = registry
    }
    private val animation = LottieCompositionFactory.fromJsonStringSync("""{"v":"5.7.4","fr":30,"ip":0,"op":30,"w":500,"h":100,"layers":[]}""", null).value!!
    private val podcasts = List(4) { index ->
        TestFixtures.podcast(id = "${index + 1}", title = "Show ${index + 1}", imageUrl = "")
            .copy(latestEpisode = TestFixtures.episode(id = "daily-$index", title = "Daily $index", podcastId = "${index + 1}"))
    }

    @Test fun `the pill sits below Your shows, below the import banner without shows, and under the Your shows card on two-column tablets`() {
        val plays = HeroPromoPlays()
        val state = mutableStateOf(home(shows = podcasts))
        renderHome(state, pill(plays = plays))
        assertBelow("home_your_shows_surface")

        state.value = home(shows = emptyList(), importBanner = true)
        settle()
        assertBelow("home_setup_banner")

        state.value = home(shows = emptyList())
        settle()
        assertTrue("with neither, it still shows where Your shows would be", exists(PillTags.PILL))

        window.value = BoxloreTestWindows.TABLET
        state.value = home(shows = podcasts, briefing = Briefing("2026-11-20", "us", "The world this morning", "", "", ""))
        settle()
        composeRule.onNodeWithTag("home_feed_grid").performScrollToKey("your_shows")
        assertTrue(
            "under the Your shows card, beside the Brief",
            composeRule.onAllNodesWithTag(PillTags.PILL).fetchSemanticsNodes().isNotEmpty() &&
                composeRule.onNode(hasTestTag(PillTags.PILL) and hasAnyAncestor(hasTestTag("tablet_home_library_section"))).fetchSemanticsNode().size.width > 0,
        )
        assertBelow("home_your_shows_surface")

        // The same feed back and forth across the tablet's width and height gates: the pill moves
        // between the phone's Your shows item and the tablet's card, keeps its one play and still
        // opens and closes its own campaign.
        val windows = listOf(
            BoxloreTestWindows.W599_H900,
            BoxloreTestWindows.W600_H900,
            BoxloreTestWindows.W900_H479,
            BoxloreTestWindows.W900_H480,
            BoxloreTestWindows.PIXEL_FOLD,
            BoxloreTestWindows.PHONE,
        )
        for (layout in windows) {
            window.value = layout
            settle()
            composeRule.onNodeWithTag("home_feed_grid").performScrollToKey("your_shows")
            assertBelow("home_your_shows_surface")
            val onTablet = composeRule.onAllNodes(hasTestTag(PillTags.PILL) and hasAnyAncestor(hasTestTag("tablet_home_library_section"))).fetchSemanticsNodes().isNotEmpty()
            assertEquals("${layout.widthDp}x${layout.heightDp}dp: in the tablet card only on tablets", layout.usesTabletLayout, onTablet)
            assertTrue("${layout.widthDp}x${layout.heightDp}dp: played once, never again", plays.played && !exists(PillTags.ANIMATION))
            val before = opened to closed
            composeRule.onNodeWithTag(CampaignCloseTags.PILL, useUnmergedTree = true).performSemanticsAction(SemanticsActions.OnClick)
            composeRule.onNode(hasClickLabel("Open") and hasAnyAncestor(hasTestTag(PillTags.PILL))).performSemanticsAction(SemanticsActions.OnClick)
            assertEquals("${layout.widthDp}x${layout.heightDp}dp: its own open and ×", (before.first + 1) to (before.second + 1), opened to closed)
        }
    }

    @Test fun `the pill opens its page and its own × hides it, each a node for screen readers`() {
        val pill = mutableStateOf<HomePill?>(pill())
        covered.value = true
        renderPill(pill)
        assertEquals("on screen, but the player covers Home", 0, shown)
        covered.value = false
        composeRule.waitForIdle()
        val node = composeRule.onNodeWithTag(PillTags.PILL).fetchSemanticsNode()
        assertTrue("shown once on screen with Home resumed", shown == 1)
        assertEquals("72dp tall", 72, node.size.height)
        val close = composeRule.onNodeWithTag(CampaignCloseTags.PILL, useUnmergedTree = true)
        assertEquals(listOf("Hide $LABEL"), close.fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription))
        close.performSemanticsAction(SemanticsActions.OnClick)
        assertEquals("the × never opens the page", 1 to 0, closed to opened)
        composeRule.onNode(hasClickLabel("Open")).performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(1, opened)

        pill.value = null
        settle()
        assertFalse("gone after its ×", exists(PillTags.PILL))
    }

    @Test fun `the animation plays once, a window change mid-play rests it on its still, and no window brings it back`() {
        val plays = HeroPromoPlays()
        renderPill(mutableStateOf(pill(plays = plays)), resumed = false)
        composeRule.mainClock.autoAdvance = false
        frames(5)
        assertTrue("waiting on its first frame until Home resumes", exists(PillTags.ANIMATION))
        assertFalse(plays.played)
        covered.value = true
        lifecycleOwner.registry.currentState = Lifecycle.State.RESUMED
        frames(90)
        assertTrue("resumed under the expanded player: still waiting", exists(PillTags.ANIMATION))
        assertFalse(plays.played)
        covered.value = false
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        frames(5)
        window.value = BoxloreTestWindows.TABLET
        frames(3)
        assertTrue("a resize mid-play ends it", plays.played)
        for (layout in listOf(BoxloreTestWindows.TABLET, BoxloreTestWindows.PIXEL_FOLD, BoxloreTestWindows.FOLD_BOOK, BoxloreTestWindows.SPLIT_HALF, BoxloreTestWindows.PHONE)) {
            window.value = layout
            frames(40)
            assertTrue("${layout.widthDp}dp: the pill stays", exists(PillTags.PILL))
            assertTrue("${layout.widthDp}dp: its still", exists(PillTags.ART))
            assertFalse("${layout.widthDp}dp: never played again", exists(PillTags.ANIMATION))
        }
    }

    @Test fun `an animated WebP pill plays on the same cues, and a window change mid-play rests it on its still with its frames let go`() {
        val plays = HeroPromoPlays()
        val drawable = FakeAnimatedDrawable(500, 100)
        val webp = CampaignWebpMotion(drawable, loopMs = 1_000)
        renderPill(mutableStateOf(pill(plays = plays, webp = webp)), resumed = false)
        composeRule.mainClock.autoAdvance = false
        frames(5)
        assertTrue("waiting on its first frame until Home resumes", exists(PillTags.ANIMATION))
        assertEquals(0, drawable.starts)
        lifecycleOwner.registry.currentState = Lifecycle.State.RESUMED
        Snapshot.sendApplyNotifications()
        frames(3)
        assertTrue("on screen with Home resumed: it plays", drawable.isRunning)
        window.value = BoxloreTestWindows.TABLET
        Snapshot.sendApplyNotifications()
        frames(3)
        assertTrue("a resize mid-play ends it", plays.played)
        assertFalse(drawable.isRunning)
        for (layout in listOf(BoxloreTestWindows.PIXEL_FOLD, BoxloreTestWindows.PHONE)) {
            window.value = layout
            Snapshot.sendApplyNotifications()
            frames(10)
            assertTrue("${layout.widthDp}dp: its still", exists(PillTags.ART))
            assertFalse("${layout.widthDp}dp: never played again", exists(PillTags.ANIMATION))
        }
        assertEquals(1, drawable.starts)
        assertFalse("its frames are let go", webp.available)
    }

    @Test fun `an endless pill keeps playing after a window change, a cover and a pause, and never rests while it is on screen`() {
        val plays = HeroPromoPlays(endless = true)
        val drawable = FakeAnimatedDrawable(500, 100)
        val webp = CampaignWebpMotion(drawable, loopMs = 1_000, endless = true)
        renderPill(mutableStateOf(pill(plays = plays, webp = webp)))
        composeRule.mainClock.autoAdvance = false
        fun apply(change: () -> Unit) {
            change()
            repeat(2) {
                Snapshot.sendApplyNotifications()
                frames(5)
            }
        }
        apply {}
        for (layout in listOf(BoxloreTestWindows.PHONE, BoxloreTestWindows.PIXEL_FOLD, BoxloreTestWindows.TABLET, BoxloreTestWindows.PHONE)) {
            apply { window.value = layout }
            assertTrue("${layout.widthDp}dp: it plays", drawable.isRunning && exists(PillTags.ANIMATION))
        }
        apply { covered.value = true }
        assertFalse("under the expanded player it stops", drawable.isRunning)
        apply { covered.value = false }
        assertTrue("and plays again", drawable.isRunning)
        assertFalse(plays.played)
        assertTrue("its frames are kept", webp.available)
    }

    @Test fun `several pills share one swiping row on phones, sit side by side or stacked on tablets, and keep their place through a fold`() {
        fun named(name: String) = pill().let { HomePill(name, it.pill, it.art, HeroPromoPlays(), onOpen = { opened++ }, onShown = { shownKeys += name }, onClose = { closed++ }) }
        row.value = listOf(named("first"), named("second"))
        renderPill(mutableStateOf(null))
        fun tops() = composeRule.onAllNodesWithTag(PillTags.PILL).fetchSemanticsNodes().map { it.positionInRoot.y }
        settle()
        assertEquals("one row, the next one peeking", 2, tops().size)
        assertEquals("no taller than one pill", 1, tops().distinct().size)
        assertEquals("a peek is not a showing", listOf("first"), shownKeys)
        composeRule.onNodeWithTag(PillTags.ROW).performTouchInput { swipeLeft() }
        settle()
        assertEquals(listOf("first", "second"), shownKeys)

        window.value = BoxloreTestWindows.TABLET
        settle()
        assertFalse("a tablet has room for both", exists(PillTags.ROW))
        assertEquals(1, tops().distinct().size)
        slotWidth.value = 420.dp
        settle()
        assertFalse(exists(PillTags.ROW))
        assertEquals("a tablet's narrow column stacks them", 2, tops().distinct().size)
        slotWidth.value = Dp.Unspecified
        window.value = BoxloreTestWindows.PHONE
        settle()
        val resting = composeRule.onAllNodesWithTag(PillTags.PILL).fetchSemanticsNodes().maxBy { it.boundsInRoot.width }
        assertTrue("folded again, the row is still on the second pill", resting.positionInRoot.x > 0f && composeRule.onAllNodesWithTag(PillTags.PILL).fetchSemanticsNodes().any { it.positionInRoot.x < 0f })

        // A 360dp phone: beside a full peek this art would be too small to draw, so each takes the whole slot.
        slotWidth.value = 328.dp
        settle()
        assertTrue(exists(PillTags.ROW))
        assertTrue("sharing the row never hides a pill", tops().isNotEmpty() && exists(PillTags.ART))
        slotWidth.value = Dp.Unspecified

        row.value = row.value.drop(1)
        settle()
        assertFalse("one left fills the slot", exists(PillTags.ROW))
        assertEquals(1, tops().size)
    }

    @Test fun `with animations off the pill only ever shows its still`() {
        Settings.Global.putFloat(ApplicationProvider.getApplicationContext<Context>().contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        try {
            val plays = HeroPromoPlays()
            renderPill(mutableStateOf(pill(plays = plays)))
            composeRule.mainClock.autoAdvance = false
            frames(40)
            assertTrue(exists(PillTags.ART))
            assertFalse(exists(PillTags.ANIMATION))
            assertFalse(plays.played)
        } finally {
            Settings.Global.putFloat(ApplicationProvider.getApplicationContext<Context>().contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }
    }

    @Test fun `a window too narrow for the art shows the compact pill with a title, or no pill`() {
        window.value = BoxloreTestWindows.PHONE_SMALL
        val pill = mutableStateOf<HomePill?>(pill(aspect = 8.0, title = "boxlore's year one"))
        renderPill(pill)
        assertTrue("compact", exists(PillTags.THUMBNAIL) && exists(PillTags.TITLE))
        assertEquals(72, composeRule.onNodeWithTag(PillTags.PILL).fetchSemanticsNode().size.height)
        fontScale.value = 2f
        settle()
        val tall = composeRule.onNodeWithTag(PillTags.PILL).fetchSemanticsNode().size.height
        val title = composeRule.onNodeWithTag(PillTags.TITLE, useUnmergedTree = true).fetchSemanticsNode().size.height
        assertTrue("large text: the compact pill grows to fit its two title lines ($tall, title $title)", tall > 72 && tall >= title)
        fontScale.value = 1f
        window.value = BoxloreTestWindows.TABLET
        settle()
        assertTrue("wide enough for the art", exists(PillTags.ART) && !exists(PillTags.THUMBNAIL))
        window.value = BoxloreTestWindows.PHONE_SMALL
        pill.value = pill(aspect = 8.0, title = null)
        settle()
        assertFalse("no title for the compact pill: none on this window", exists(PillTags.PILL))
        window.value = BoxloreTestWindows.PHONE
        settle()
        assertFalse("8:1 art needs more than a phone", exists(PillTags.PILL))
        window.value = BoxloreTestWindows.TABLET
        settle()
        assertTrue("and shows again where it fits", exists(PillTags.PILL))
    }

    @Test fun `in right-to-left the art pill keeps its art and × where the art's words leave room for it`() {
        val pill = mutableStateOf<HomePill?>(pill(plays = HeroPromoPlays().apply { finish() }))
        renderPill(pill)
        fun bounds(tag: String) = composeRule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val art = bounds(PillTags.ART)
        val close = bounds(CampaignCloseTags.PILL)
        direction.value = LayoutDirection.Rtl
        settle()
        assertEquals("the art's pixels don't mirror, so its box doesn't either", art, bounds(PillTags.ART))
        assertEquals("the × stays on the art's right", close, bounds(CampaignCloseTags.PILL))
        val words = art.left + art.width * 0.9f
        assertTrue("the art's words end before the × ($words, $close)", words <= close.left)
    }

    @Test fun `a × applies at once with Undo, and the snackbar says where it went`() {
        val campaigns = FakeHomeCampaigns()
        val snackbar = SnackbarHostState()
        val campaign = campaign()
        campaigns.lineup.value = CampaignLineup(7, strips = listOf(ShownCampaign(campaign, CampaignPresence(KEY, CampaignHeroOutcome.FIRST, pill = true), 7)))
        var actions: HomeCampaignActions? = null
        composeRule.setContent {
            BoxLoreTheme(dynamicColor = false) {
                Column {
                    actions = rememberHomeCampaignActions(campaigns, { _, _ -> }, { _, _ -> }, snackbar)(ShownCampaign(campaign, CampaignPresence(KEY, CampaignHeroOutcome.FIRST, pill = true), 7))
                    SnackbarHost(snackbar)
                }
            }
        }
        composeRule.runOnIdle { actions!!.onClose(CampaignSurface.HERO) }
        waitForText("Moved to the end")
        // The pill's × while the hero's snackbar shows: its own snackbar waits behind it.
        composeRule.runOnIdle { actions!!.onClose(CampaignSurface.PILL) }
        // The × runs off the main thread, so idle Compose alone doesn't mean it has applied.
        composeRule.waitUntil(TIMEOUT_MS) { campaigns.lineup.value.strips.isEmpty() }
        composeRule.onNodeWithText("Undo").performClick()
        composeRule.waitUntil(TIMEOUT_MS) { campaigns.undos.isNotEmpty() }
        assertEquals("the first snackbar's Undo reverses its own ×", listOf(CampaignSurface.HERO), campaigns.undos)

        waitForText("Hidden from Home")
        composeRule.onNodeWithText("Undo").performClick()
        composeRule.waitUntil(TIMEOUT_MS) { campaigns.undos.size == 2 }
        assertEquals(listOf(CampaignSurface.HERO, CampaignSurface.PILL), campaigns.undos)
        composeRule.runOnIdle { actions!!.onHeroSeen() }
        composeRule.waitUntil(TIMEOUT_MS) { campaigns.carried.size == 3 }
        assertEquals(
            "each × and count names the campaign and boundary Home showed",
            listOf("close|hero|year-one|7", "close|pill|year-one|7", "seen|year-one|7"),
            campaigns.carried,
        )
    }

    @Test fun `Home's pill waits for its decoded art, shows only while the presence says so, and keeps its play across returns`() {
        val campaign = campaign()
        val current = mutableStateOf(campaign)
        val presence = mutableStateOf<CampaignPresence?>(CampaignPresence(KEY, CampaignHeroOutcome.HIDE, pill = false))
        var pill: HomePill? = null
        composeRule.setContent { pill = rememberHomePill(current.value, presence.value, HomeCampaignActions()) }
        settle()
        assertNull("the presence hides it", pill)
        presence.value = presence.value!!.copy(pill = true)
        repeat(100) {
            if (pill == null) {
                Thread.sleep(20)
                composeRule.waitForIdle()
            }
        }
        assertNotNull("decoded off the main thread", pill)
        assertEquals(216, pill!!.art.art!!.light.still.height)
        val plays = pill!!.plays
        presence.value = presence.value!!.copy(pill = false)
        settle()
        assertNull(pill)
        presence.value = presence.value!!.copy(pill = true)
        settle()
        assertSame("back at once, with its play", plays, pill?.plays)

        // Another campaign's pill replaces the decoded art; the first one coming back keeps its play.
        val other = campaign(CampaignSpecKey("year-two", 1, "other"))
        current.value = other
        presence.value = CampaignPresence(other.key, CampaignHeroOutcome.HIDE, pill = true)
        awaitDecoded { pill?.key?.startsWith("other") == true }
        current.value = campaign
        presence.value = CampaignPresence(KEY, CampaignHeroOutcome.HIDE, pill = true)
        awaitDecoded { pill?.key?.startsWith("digest") == true }
        assertSame("A, B, A: still its one play", plays, pill?.plays)
    }

    /** The pill 16dp below [tag], measured unclipped, so a short window that cuts the pill off still counts. */
    private fun assertBelow(tag: String) {
        settle()
        val aboveNode = composeRule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().first()
        val above = aboveNode.positionInRoot.y + aboveNode.size.height
        val pill = composeRule.onNodeWithTag(PillTags.PILL).fetchSemanticsNode().positionInRoot.y
        assertTrue("$tag (bottom $above) then the pill (top $pill)", pill >= above)
        assertEquals("16dp below ($above, $pill)", 16f, pill - above, 0.5f)
    }

    private fun hasClickLabel(label: String) = androidx.compose.ui.test.SemanticsMatcher("click label $label") { node ->
        node.config.getOrNull(SemanticsActions.OnClick)?.label == label
    }

    private fun waitForText(text: String) {
        composeRule.waitUntil(TIMEOUT_MS) { composeRule.onAllNodes(androidx.compose.ui.test.hasText(text)).fetchSemanticsNodes().isNotEmpty() }
    }

    /** Waits for an off-main-thread decode to land, idling the main looper as it goes. */
    private fun awaitDecoded(done: () -> Boolean) {
        repeat(100) {
            if (!done()) {
                Thread.sleep(20)
                composeRule.waitForIdle()
            }
        }
        assertTrue("decoded", done())
    }

    private fun exists(tag: String) = composeRule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun settle() {
        composeRule.mainClock.advanceTimeBy(2_000)
        composeRule.waitForIdle()
    }

    private fun frames(count: Int) {
        repeat(count) { composeRule.mainClock.advanceTimeByFrame() }
        composeRule.waitForIdle()
    }

    private fun renderPill(pill: androidx.compose.runtime.State<HomePill?>, resumed: Boolean = true) {
        if (!resumed) lifecycleOwner.registry.currentState = Lifecycle.State.STARTED
        composeRule.setContent {
            val layout: BoxloreWindowLayout = window.value
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalLifecycleOwner provides lifecycleOwner,
                LocalBoxloreWindowLayout provides layout,
                LocalHomeCovered provides covered.value,
                LocalDensity provides Density(density.density, fontScale.value),
                LocalLayoutDirection provides direction.value,
            ) {
                BoxLoreTheme(dynamicColor = false) {
                    Box(Modifier.size(slotWidth.value.takeOrElse { layout.widthDp.dp }, layout.heightDp.dp)) { HomePillSlot(row.value.ifEmpty { listOfNotNull(pill.value) }) }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun renderHome(state: androidx.compose.runtime.State<HomeUiState>, pill: HomePill) {
        composeRule.setContent {
            val layout: BoxloreWindowLayout = window.value
            CompositionLocalProvider(
                LocalLifecycleOwner provides lifecycleOwner,
                LocalBoxloreWindowLayout provides layout,
                LocalHomeSectionsUiState provides sections,
                LocalHeroCardStyle provides HeroCardStyle.COVER,
                LocalHomePills provides remember { listOf(pill) },
            ) {
                BoxLoreTheme(dynamicColor = false) {
                    Box(Modifier.size(layout.widthDp.dp, layout.heightDp.dp)) {
                        HomeScreen(uiState = state.value, playback = HomePlaybackUi(null, null, false), sheets = HomeSheetUi(), callbacks = HomeScreenCallbacks(feed = feedCallbacks()))
                    }
                }
            }
        }
        settle()
    }

    private fun model(aspect: Double, title: String?) = ActiveCampaign.Pill(
        layout = CampaignPillLayout.ART,
        label = LABEL,
        actionLabel = null,
        title = title,
        subtitle = "A two-minute story",
        edgeColor = 0x120B18,
        edgeColorDark = null,
        textColor = null,
        art = ActiveCampaign.PillFiles(File("art.webp"), File("art.json"), null, null),
        aspectRatio = aspect,
        safeStart = 0.1,
        safeEnd = 0.9,
        thumbnail = ActiveCampaign.PillFiles(File("thumb.webp"), null, null, null),
        loops = 1,
    )

    private fun pill(aspect: Double = 5.0, title: String? = null, plays: HeroPromoPlays = HeroPromoPlays(), webp: CampaignWebpMotion? = null): HomePill {
        val art = PillImages(PillImage(Bitmap.createBitmap((100 * aspect).toInt(), 100, Bitmap.Config.ARGB_8888).asImageBitmap(), animation.takeIf { webp == null }, webp), null)
        val thumbnail = PillImages(PillImage(Bitmap.createBitmap(56, 56, Bitmap.Config.ARGB_8888).asImageBitmap(), null), null)
        return HomePill("key-$aspect-$title", model(aspect, title), HomePillArt(art, thumbnail), plays, onOpen = { opened++ }, onShown = { shown++ }, onClose = { closed++ })
    }

    private fun campaign(key: CampaignSpecKey = KEY): ActiveCampaign {
        fun png(width: Int, height: Int) = temp.newFile().apply {
            outputStream().use { Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        val pill = model(5.0, null).copy(art = ActiveCampaign.PillFiles(png(1080, 216), null, null, null), thumbnail = ActiveCampaign.PillFiles(png(168, 168), null, null, null))
        return ActiveCampaign(key, logo = null, hero = null, pageUrl = "https://boxlore.in/c/year-one/", presentation = CampaignPresentation.FULLSCREEN, pageTitle = "Year one", pill = pill)
    }

    private fun home(shows: List<Podcast>, importBanner: Boolean = false, briefing: Briefing? = null) = HomeUiState(
        heroItems = emptyList(),
        discoverPodcasts = emptyList(),
        subscribedPodcasts = shows,
        latestEpisodes = shows,
        showImportBanner = importBanner,
        briefing = briefing,
        isRecommendationsLoading = false,
        isEditorialRowsLoading = false,
    )

    private fun feedCallbacks() = HomeFeedCallbacks(
        onPodcastClick = { _, _, _, _ -> }, onHeroArrowClick = { _, _ -> }, onEpisodeClick = { _: Episode, _: Podcast, _: String? -> },
        onPlayClick = null, onNavigateToLibrary = null, onNavigateToDownloads = null, onNavigateToExplore = null,
        onToggleSubscription = {}, onTogglePlayback = {}, onSelectCategory = {}, onPodcastSelected = {},
        onPlayMix = {}, onMixModeChanged = {}, onPlayEpisode = { _, _, _ -> }, onImportClick = {},
        onAiOnboardingClick = {}, onDismissImportBanner = {}, onBriefingClick = {}, onDismissBriefing = {},
        onDismissBriefingForever = {}, onFeedbackClick = {},
    )

    private companion object {
        const val LABEL = "boxlore's year one, as a story"
        const val TIMEOUT_MS = 5_000L
        val KEY = CampaignSpecKey("year-one", 1, "digest")
    }
}
