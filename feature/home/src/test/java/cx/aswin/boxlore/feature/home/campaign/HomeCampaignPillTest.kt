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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import com.airbnb.lottie.LottieCompositionFactory
import cx.aswin.boxlore.core.catalog.campaign.ActiveCampaign
import cx.aswin.boxlore.core.catalog.campaign.CampaignHeroOutcome
import cx.aswin.boxlore.core.catalog.campaign.CampaignPillLayout
import cx.aswin.boxlore.core.catalog.campaign.CampaignPresence
import cx.aswin.boxlore.core.catalog.campaign.CampaignPresentation
import cx.aswin.boxlore.core.catalog.campaign.CampaignSpecKey
import cx.aswin.boxlore.core.catalog.campaign.CampaignSurface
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
    private val covered = mutableStateOf(false)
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
        val state = mutableStateOf(home(shows = podcasts))
        renderHome(state, pill())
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

    @Test fun `a × applies at once with Undo, and the snackbar says where it went`() {
        val campaigns = FakeHomeCampaigns()
        campaigns.presence.value = CampaignPresence(KEY, CampaignHeroOutcome.FIRST, pill = true, heroOnClose = CampaignHeroOutcome.END)
        val snackbar = SnackbarHostState()
        var actions: HomeCampaignActions? = null
        composeRule.setContent {
            BoxLoreTheme(dynamicColor = false) {
                Column {
                    actions = rememberHomeCampaignActions(null, campaigns, { _, _ -> }, {}, snackbar)
                    SnackbarHost(snackbar)
                }
            }
        }
        composeRule.runOnIdle { actions!!.onClose(CampaignSurface.HERO) }
        waitForText("Moved to the end")
        assertEquals(CampaignHeroOutcome.END, campaigns.presence.value?.hero)
        // The pill's × while the hero's snackbar shows: its own snackbar waits behind it.
        composeRule.runOnIdle { actions!!.onClose(CampaignSurface.PILL) }
        // The × runs off the main thread, so idle Compose alone doesn't mean it has applied.
        composeRule.waitUntil(TIMEOUT_MS) { campaigns.presence.value?.pill == false }
        composeRule.onNodeWithText("Undo").performClick()
        composeRule.waitUntil(TIMEOUT_MS) { campaigns.undos.isNotEmpty() }
        assertEquals("the first snackbar's Undo reverses its own ×", listOf(CampaignSurface.HERO), campaigns.undos)

        waitForText("Hidden from Home")
        composeRule.onNodeWithText("Undo").performClick()
        composeRule.waitUntil(TIMEOUT_MS) { campaigns.undos.size == 2 }
        assertEquals(listOf(CampaignSurface.HERO, CampaignSurface.PILL), campaigns.undos)
        assertEquals(listOf(CampaignSurface.HERO, CampaignSurface.PILL), campaigns.closes)
    }

    @Test fun `Home's pill waits for its decoded art, shows only while the presence says so, and keeps its play across returns`() {
        val campaign = campaign()
        val presence = mutableStateOf<CampaignPresence?>(CampaignPresence(KEY, CampaignHeroOutcome.HIDE, pill = false))
        var pill: HomePill? = null
        composeRule.setContent { pill = rememberHomePill(campaign, presence.value, HomeCampaignActions()) }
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
    }

    private fun assertBelow(tag: String) {
        settle()
        val above = composeRule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().first().boundsInRoot
        val pill = composeRule.onNodeWithTag(PillTags.PILL).fetchSemanticsNode().boundsInRoot
        assertTrue("$tag ($above) then the pill ($pill)", pill.top >= above.bottom)
        assertEquals("16dp below ($above, $pill)", 16f, pill.top - above.bottom, 0.5f)
    }

    private fun hasClickLabel(label: String) = androidx.compose.ui.test.SemanticsMatcher("click label $label") { node ->
        node.config.getOrNull(SemanticsActions.OnClick)?.label == label
    }

    private fun waitForText(text: String) {
        composeRule.waitUntil(TIMEOUT_MS) { composeRule.onAllNodes(androidx.compose.ui.test.hasText(text)).fetchSemanticsNodes().isNotEmpty() }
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
            CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner, LocalBoxloreWindowLayout provides layout, LocalHomeCovered provides covered.value) {
                BoxLoreTheme(dynamicColor = false) {
                    Box(Modifier.size(layout.widthDp.dp, layout.heightDp.dp)) { HomePillSlot(pill.value) }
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
                LocalHomePill provides remember { pill },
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

    private fun pill(aspect: Double = 5.0, title: String? = null, plays: HeroPromoPlays = HeroPromoPlays()): HomePill {
        val art = PillImages(PillImage(Bitmap.createBitmap((100 * aspect).toInt(), 100, Bitmap.Config.ARGB_8888).asImageBitmap(), animation), null)
        val thumbnail = PillImages(PillImage(Bitmap.createBitmap(56, 56, Bitmap.Config.ARGB_8888).asImageBitmap(), null), null)
        return HomePill("key-$aspect-$title", model(aspect, title), HomePillArt(art, thumbnail), plays, onOpen = { opened++ }, onShown = { shown++ }, onClose = { closed++ })
    }

    private fun campaign(): ActiveCampaign {
        fun png(width: Int, height: Int) = temp.newFile().apply {
            outputStream().use { Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        val pill = model(5.0, null).copy(art = ActiveCampaign.PillFiles(png(1080, 216), null, null, null), thumbnail = ActiveCampaign.PillFiles(png(168, 168), null, null, null))
        return ActiveCampaign(KEY, logo = null, hero = null, pageUrl = "https://boxlore.in/c/year-one/", presentation = CampaignPresentation.FULLSCREEN, pageTitle = "Year one", pill = pill)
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
