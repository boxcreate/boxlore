package cx.aswin.boxlore.feature.home

import android.content.Context
import android.graphics.Bitmap
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import com.airbnb.lottie.LottieCompositionFactory
import cx.aswin.boxlore.core.catalog.campaign.CampaignHeroOutcome
import cx.aswin.boxlore.core.catalog.campaign.CampaignHeroPosition
import cx.aswin.boxlore.core.designsystem.layout.BoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.core.prefs.HeroCardStyle
import cx.aswin.boxlore.core.testing.BoxloreTestWindows
import cx.aswin.boxlore.core.testing.TestFixtures
import cx.aswin.boxlore.feature.home.campaign.CampaignCloseTags
import cx.aswin.boxlore.feature.home.campaign.CloseCircle
import cx.aswin.boxlore.feature.home.campaign.CloseTarget
import cx.aswin.boxlore.feature.home.campaign.LocalHomeCovered
import cx.aswin.boxlore.feature.home.components.HeroCarousel
import cx.aswin.boxlore.feature.home.components.HeroPages
import cx.aswin.boxlore.feature.home.components.LocalHeroCardStyle
import cx.aswin.boxlore.feature.home.components.LocalHeroScrollOffset
import cx.aswin.boxlore.feature.home.components.LocalHeroTopInset
import cx.aswin.boxlore.feature.home.components.LocalMarqueeAutoAdvance
import cx.aswin.boxlore.feature.home.components.MarqueeBarFrostReach
import cx.aswin.boxlore.feature.home.components.PromoTags
import cx.aswin.boxlore.feature.home.components.homeHeroStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The campaign slide in Home's hero: its page for each position, hero item positions that never
 * count it, the listener's card kept as the slide comes and goes and across phone, tablet, fold and
 * split windows, and a hero that shows with the slide alone.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1400dp-h1400dp-mdpi")
class HeroPromoCarouselTest {
    @get:Rule val composeRule = createComposeRule()

    private val items = listOf(item(HeroType.RESUME, 0)) + (1..4).map { item(HeroType.SPOTLIGHT, it) }
    private val window = mutableStateOf(BoxloreTestWindows.PHONE)
    private val covered = mutableStateOf(false)
    private val heroScroll = mutableStateOf(0)
    private val promoPending = mutableStateOf(false)

    /** The activity Home is drawn in; its AccessibilityManager is the one the slide listens to. */
    private var hostContext: Context? = null
    private val style = mutableStateOf(HeroCardStyle.COVER)
    private val promo = mutableStateOf<HeroPromo?>(promo(CampaignHeroPosition.FIRST))
    private val sections = HomeSectionsUiState.initial()
    private val played = mutableListOf<Int>()
    private val details = mutableListOf<Int>()
    private var opened = 0
    private var shown = 0
    private var seen = 0
    private var closed = 0
    private val topInset = mutableStateOf(0.dp)
    private val marqueeAutoAdvance = mutableStateOf(false)
    private val lifecycleOwner = object : LifecycleOwner {
        val registry = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
        override val lifecycle: Lifecycle get() = registry
    }
    private val lifecycle get() = lifecycleOwner.registry

    @Test fun `first puts the slide before the Resume card in the compact peek and the tablet row`() {
        render()
        assertEquals("compact peek", listOf(PROMO, "Show 0"), shownInOrder().take(2))
        window.value = BoxloreTestWindows.TABLET
        composeRule.waitForIdle()
        assertEquals("tablet row", listOf(PROMO, "Show 0", "Show 1"), shownInOrder().take(3))
    }

    @Test fun `after_resume puts the slide right after the Resume card in the tablet row and the compact peek`() {
        promo.value = promo(CampaignHeroPosition.AFTER_RESUME)
        window.value = BoxloreTestWindows.TABLET
        render()
        assertEquals("tablet row", listOf("Show 0", PROMO, "Show 1"), shownInOrder().take(3))
        window.value = BoxloreTestWindows.PHONE
        composeRule.waitForIdle()
        assertEquals("compact peek", listOf("Show 0", PROMO), shownInOrder().take(2))
    }

    @Test fun `Marquee shows the slide on its page and Cover's slide on tablets`() {
        style.value = HeroCardStyle.MARQUEE
        promo.value = promo(CampaignHeroPosition.AFTER_RESUME)
        render()
        assertTrue("Marquee starts on the Resume card", exists("home_hero_marquee"))
        composeRule.onNodeWithTag("home_hero_marquee_hero").performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        assertEquals(1, sections.heroIndex.intValue)
        assertTrue("the slide is the second page", exists(PromoTags.card(HeroCardStyle.MARQUEE)))
        window.value = BoxloreTestWindows.TABLET
        composeRule.waitForIdle()
        assertTrue("tablets show Cover's slide in Marquee's place", exists(PromoTags.card(HeroCardStyle.COVER)))
        assertEquals("the slide stays the listener's card", 1, sections.heroIndex.intValue)
    }

    @Test fun `play, details and swipes report hero item positions, never counting the slide`() {
        window.value = BoxloreTestWindows.TABLET
        sections.heroIndex.intValue = 1
        render()
        tapOn("home_hero_play", card = "home_hero_cover", show = "Show 0")
        tapOn("home_hero_details", card = "home_hero_cover", show = "Show 0")
        assertEquals("the first show plays at carousel position 0", listOf(0), played)
        assertEquals("its details open at position 0", listOf(0), details)

        style.value = HeroCardStyle.MARQUEE
        window.value = BoxloreTestWindows.PHONE
        composeRule.waitForIdle()
        assertEquals("Marquee opens on the same show", 1, sections.heroIndex.intValue)
        composeRule.onNodeWithTag("home_hero_marquee_hero").performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        assertEquals("Marquee's second show", 2, sections.heroIndex.intValue)
        tapOn("home_hero_play", card = "home_hero_marquee", show = "Show 1")
        assertEquals("Marquee plays it at position 1", listOf(0, 1), played)
    }

    @Test fun `the listener keeps their card as the slide comes and goes at a boundary in the tablet row`() {
        window.value = BoxloreTestWindows.TABLET
        assertCardKeptAsTheSlideComesAndGoes()
    }

    @Test fun `the listener keeps their Marquee card as the slide comes and goes at a boundary on a phone`() {
        style.value = HeroCardStyle.MARQUEE
        assertCardKeptAsTheSlideComesAndGoes()
    }

    @Test fun `a slide whose art is still decoding after the app restarts keeps the listener's place, in the carousel and in Marquee`() {
        sections.heroIndex.intValue = 0
        render()
        assertEquals("the listener's card is the slide", PROMO, shownInOrder().first())
        decodeAgain()
        assertEquals("decoded: the listener is back on the slide", PROMO, shownInOrder().first())
        assertEquals(0, sections.heroIndex.intValue)

        sections.heroIndex.intValue = items.size
        style.value = HeroCardStyle.MARQUEE
        composeRule.waitForIdle()
        assertEquals("Marquee on the last show", "Show 4", shownInOrder().first())
        decodeAgain()
        assertEquals("decoded: still on the last show", "Show 4", shownInOrder().first())
        assertEquals(items.size, sections.heroIndex.intValue)

        // A card picked in the carousel while it decodes stays the listener's card; Marquee shows it alone.
        sections.heroIndex.intValue = 0
        style.value = HeroCardStyle.COVER
        composeRule.waitForIdle()
        var picked: String? = null
        decodeAgain {
            composeRule.onNodeWithTag("home_hero_row").performTouchInput { swipeLeft() }
            composeRule.waitForIdle()
            style.value = HeroCardStyle.MARQUEE
            composeRule.waitForIdle()
            picked = shownInOrder().first()
        }
        assertNotEquals("the swipe moved on", "Show 0", picked)
        assertEquals("decoded: still on the card picked", picked, shownInOrder().first())
    }

    @Test fun `the slide reports shown once it is on screen with Home resumed, in the carousel and in Marquee`() {
        lifecycle.currentState = Lifecycle.State.STARTED
        covered.value = true
        render()
        assertEquals("the slide is on screen in the compact peek", PROMO, shownInOrder().first())
        assertEquals("Home only started", 0, shown)
        lifecycle.currentState = Lifecycle.State.RESUMED
        composeRule.waitForIdle()
        assertEquals("resumed, but the player covers Home", 0, shown)
        covered.value = false
        composeRule.waitForIdle()
        assertEquals("compact peek, resumed", 1, shown)
        composeRule.mainClock.advanceTimeBy(2_000)
        composeRule.waitForIdle()
        assertEquals("once while it stays", 1, shown)
        for ((surface, layout, heroStyle) in listOf(Triple("Marquee", BoxloreTestWindows.PHONE, HeroCardStyle.MARQUEE), Triple("tablet row", BoxloreTestWindows.TABLET, HeroCardStyle.COVER))) {
            val before = shown
            lifecycle.currentState = Lifecycle.State.STARTED
            style.value = heroStyle
            window.value = layout
            // Marquee stays composed, pinned in Home's grid, when Home is scrolled past it.
            if (heroStyle == HeroCardStyle.MARQUEE) heroScroll.value = 10_000
            composeRule.waitForIdle()
            assertEquals("$surface: the slide is the listener's card", PROMO, shownInOrder().first())
            assertEquals("$surface: Home only started", before, shown)
            lifecycle.currentState = Lifecycle.State.RESUMED
            composeRule.waitForIdle()
            if (heroStyle == HeroCardStyle.MARQUEE) {
                assertEquals("$surface: scrolled away, not seen yet", before, shown)
                heroScroll.value = 0
                composeRule.waitForIdle()
            }
            assertEquals("$surface: resumed", before + 1, shown)
        }
    }

    @Test fun `an animated slide plays once on screen with Home resumed, rests on its still and never replays`() {
        val slide = animatedPromo()
        promo.value = slide
        lifecycle.currentState = Lifecycle.State.STARTED
        render()
        // TalkBack turned on while the slide is up gives the still; turned off, the animation is back.
        val accessibility = shadowOf(hostContext!!.getSystemService(AccessibilityManager::class.java))
        accessibility.setTouchExplorationEnabled(true)
        composeRule.waitForIdle()
        assertFalse("TalkBack exploring: the still", exists(PromoTags.ANIMATION))
        accessibility.setTouchExplorationEnabled(false)
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
        assertTrue(exists(PromoTags.ARTWORK))
        // Holding the first frame, not the still, keeps the play from jumping off the still when it starts.
        assertTrue("Home only started: the animation waits on its first frame", exists(PromoTags.ANIMATION))
        for (layout in listOf(BoxloreTestWindows.TABLET, BoxloreTestWindows.PHONE)) {
            window.value = layout
            composeRule.waitForIdle()
            frames(10)
            assertTrue("${layout.widthDp}dp: still waiting on its first frame", exists(PromoTags.ANIMATION))
            assertFalse("${layout.widthDp}dp: nothing played yet", slide.plays.played)
        }

        covered.value = true
        lifecycle.currentState = Lifecycle.State.RESUMED
        frames(120)
        assertFalse("resumed under an expanded player, it waits", slide.plays.played)
        covered.value = false
        frames(3)
        assertTrue("on screen and resumed: it plays", exists(PromoTags.ANIMATION))
        lifecycle.currentState = Lifecycle.State.STARTED
        frames(40)
        assertTrue("another screen over Home pauses it in place", exists(PromoTags.ANIMATION))
        assertFalse(slide.plays.played)
        covered.value = true
        lifecycle.currentState = Lifecycle.State.RESUMED
        frames(90)
        assertTrue("resumed under the expanded player: still paused", exists(PromoTags.ANIMATION))
        assertFalse(slide.plays.played)

        covered.value = false
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        frames(90)
        assertTrue("its loops are over", slide.plays.played)
        assertFalse("it rests on the still", exists(PromoTags.ANIMATION))

        composeRule.mainClock.autoAdvance = true
        composeRule.onNodeWithTag("home_hero_row").performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home_hero_row").performTouchInput { swipeRight() }
        composeRule.waitForIdle()
        assertEquals("back on the slide", 0, sections.heroIndex.intValue)
        assertFalse("coming back never replays it", exists(PromoTags.ANIMATION))
    }

    @Test fun `a swipe that snaps back to a playing slide pauses it, and it plays on`() {
        val slide = animatedPromo()
        promo.value = slide
        lifecycle.currentState = Lifecycle.State.STARTED
        render()
        composeRule.mainClock.autoAdvance = false
        lifecycle.currentState = Lifecycle.State.RESUMED
        frames(3)
        assertTrue("it plays", exists(PromoTags.ANIMATION))

        val row = composeRule.onNodeWithTag("home_hero_row")
        // About a quarter of the card: it shrinks well below a main card's size, then snaps back.
        row.performTouchInput { down(center) }
        repeat(8) {
            row.performTouchInput { moveBy(Offset(-10.dp.toPx(), 0f)) }
            frames(1)
        }
        frames(2)
        assertTrue("mid-swipe it pauses in place", exists(PromoTags.ANIMATION))
        row.performTouchInput {
            advanceEventTime(200)
            up()
        }
        frames(60)
        assertEquals("the row snapped back to the slide", 0, sections.heroIndex.intValue)
        assertFalse("the swipe did not end the play", slide.plays.played)
        assertTrue(exists(PromoTags.ANIMATION))
        frames(90)
        assertTrue("it plays on to its end", slide.plays.played)
    }

    @Test fun `Marquee waits on an animated slide for its play from the last touch, not a card's time more once it ends`() {
        val slide = animatedPromo(loops = 8)
        promo.value = slide
        style.value = HeroCardStyle.MARQUEE
        lifecycle.currentState = Lifecycle.State.STARTED
        render()
        composeRule.mainClock.autoAdvance = false
        marqueeAutoAdvance.value = true
        lifecycle.currentState = Lifecycle.State.RESUMED
        frames(3)
        assertTrue("it plays", exists(PromoTags.ANIMATION))
        // Paused mid-play (Home only started, then covered by the expanded player), the page waits with it.
        lifecycle.currentState = Lifecycle.State.STARTED
        jump(20_000)
        assertEquals("Home only started: the page waits for the play", 0, sections.heroIndex.intValue)
        lifecycle.currentState = Lifecycle.State.RESUMED
        covered.value = true
        jump(20_000)
        assertEquals("covered: the page waits for the play", 0, sections.heroIndex.intValue)
        assertFalse(slide.plays.played)
        covered.value = false
        frames(3)
        // Time jumps in big steps; the frames that matter (the touch, the play's end, the page turn) are drawn.
        jump(2_000)
        val hero = composeRule.onNodeWithTag("home_hero_marquee_hero")
        hero.performTouchInput { down(center) }
        frames(1)
        hero.performTouchInput { up() }
        frames(1)
        jump(5_000)
        assertEquals("the 8 s play goes on past a card's 6 s", 0, sections.heroIndex.intValue)
        assertFalse(slide.plays.played)
        jump(1_500)
        assertTrue("the play is over", slide.plays.played)
        jump(1_500)
        frames(30)
        assertEquals("the next card a play's length after the touch", 1, sections.heroIndex.intValue)
    }

    @Test fun `a slide that starts playing and changes window rests on its still there, and one off screen waits`() {
        val slide = animatedPromo()
        promo.value = slide
        style.value = HeroCardStyle.MARQUEE
        sections.heroIndex.intValue = 1
        lifecycle.currentState = Lifecycle.State.STARTED
        render()
        composeRule.mainClock.autoAdvance = false
        lifecycle.currentState = Lifecycle.State.RESUMED
        frames(10)
        assertFalse("Marquee is on another card: nothing plays", slide.plays.played)

        sections.heroIndex.intValue = 0
        style.value = HeroCardStyle.COVER
        // The new carousel lays out and settles on the slide over a few frames, and the play starts.
        composeRule.waitForIdle()
        frames(20)
        assertTrue("on the slide it plays", exists(PromoTags.ANIMATION))
        assertFalse(slide.plays.played)
        for (layout in listOf(BoxloreTestWindows.TABLET, BoxloreTestWindows.PHONE)) {
            window.value = layout
            frames(10)
            assertTrue("${layout.widthDp}dp: the play is over", slide.plays.played)
            assertFalse("${layout.widthDp}dp: the still, not a replay", exists(PromoTags.ANIMATION))
            assertTrue("${layout.widthDp}dp: the slide stays", exists(PromoTags.ARTWORK))
        }
    }

    @Test fun `with animations off the slide only ever shows its still`() {
        Settings.Global.putFloat(ApplicationProvider.getApplicationContext<Context>().contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        try {
            val slide = animatedPromo()
            promo.value = slide
            render()
            composeRule.mainClock.autoAdvance = false
            frames(10)
            assertTrue(exists(PromoTags.ARTWORK))
            assertFalse(exists(PromoTags.ANIMATION))
            assertFalse("nothing played", slide.plays.played)
        } finally {
            Settings.Global.putFloat(ApplicationProvider.getApplicationContext<Context>().contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }
    }

    @Test fun `the slide reports nothing while the carousel or Marquee keeps it off screen`() {
        sections.heroIndex.intValue = 3
        render()
        assertFalse("the compact peek is on Show 2, far from the slide", PROMO in shownInOrder())
        composeRule.mainClock.advanceTimeBy(2_000)
        composeRule.waitForIdle()
        assertEquals("compact peek: off screen", 0, shown)

        style.value = HeroCardStyle.MARQUEE
        composeRule.waitForIdle()
        assertEquals("Marquee: off screen", 0, shown)
        repeat(3) {
            composeRule.onNodeWithTag("home_hero_marquee_hero").performTouchInput { swipeRight() }
            composeRule.waitForIdle()
        }
        assertEquals("back on the slide", 0, sections.heroIndex.intValue)
        assertEquals("Marquee: on screen", 1, shown)
    }

    @Test fun `the slide and the listener's card survive phone, tablet, fold and split windows and back`() {
        style.value = HeroCardStyle.MARQUEE
        render()
        composeRule.onNodeWithTag("home_hero_marquee_hero").performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home_hero_marquee_hero").performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        assertEquals("two swipes from the slide", 2, sections.heroIndex.intValue)
        val steps = listOf(
            BoxloreTestWindows.TABLET, BoxloreTestWindows.PHONE, BoxloreTestWindows.PIXEL_FOLD, BoxloreTestWindows.FOLD_BOOK,
            BoxloreTestWindows.GATE_600x480, BoxloreTestWindows.GATE_599x479, BoxloreTestWindows.W600_H900, BoxloreTestWindows.W599_H900,
            // The height gate alone, at one width, both ways.
            BoxloreTestWindows.W900_H480, BoxloreTestWindows.W900_H479, BoxloreTestWindows.W900_H480,
            BoxloreTestWindows.SPLIT_HALF, BoxloreTestWindows.PHONE,
        )
        for (layout in steps) {
            window.value = layout
            composeRule.waitForIdle()
            val label = "${layout.widthDp}x${layout.heightDp}"
            assertEquals("$label: the listener's card", 2, sections.heroIndex.intValue)
            val shown = shownInOrder()
            if (layout.usesTabletLayout) {
                assertTrue("$label: Show 1 isn't on show ($shown)", "Show 1" in shown)
            } else {
                assertEquals("$label: Marquee's card", "Show 1", shown.first())
            }
        }
        // Back to the slide, and it still opens the page.
        sections.heroIndex.intValue = 0
        style.value = HeroCardStyle.COVER
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(PromoTags.card(HeroCardStyle.COVER)).performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(1, opened)
    }

    @Test fun `Home shows the hero with the slide alone, its skeleton while loading, and none without it`() {
        val state = mutableStateOf(homeState(isLoading = true))
        composeRule.setContent {
            CompositionLocalProvider(
                LocalBoxloreWindowLayout provides window.value,
                LocalHomeSectionsUiState provides sections,
                LocalHeroCardStyle provides HeroCardStyle.COVER,
                LocalHeroPromo provides promo.value,
            ) {
                BoxLoreTheme(dynamicColor = false) {
                    Box(Modifier.size(412.dp, 915.dp)) {
                        HomeScreen(uiState = state.value, playback = HomePlaybackUi(null, null, false), sheets = HomeSheetUi(), callbacks = HomeScreenCallbacks(feed = feedCallbacks()))
                    }
                }
            }
        }
        composeRule.waitForIdle()
        assertTrue("the slide's skeleton while Home loads", exists(PromoTags.skeleton(HeroCardStyle.COVER)))
        state.value = homeState(isLoading = false)
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(2_000)
        composeRule.waitForIdle()
        assertTrue("a hero of the slide alone", exists(PromoTags.card(HeroCardStyle.COVER)))
        promo.value = null
        composeRule.waitForIdle()
        assertFalse("no campaign, no hero items: no hero", exists("home_hero_row"))
    }

    @Test fun `every hero style draws the slide's × in its top corner, below Marquee's bar, and only when it changes something`() {
        promo.value = promo(CampaignHeroPosition.FIRST, closesTo = CampaignHeroOutcome.HIDE)
        topInset.value = 96.dp
        render()
        for (heroStyle in listOf(HeroCardStyle.BLOCK, HeroCardStyle.COVER, HeroCardStyle.DUOTONE, HeroCardStyle.TIDE, HeroCardStyle.HALO, HeroCardStyle.MARQUEE)) {
            style.value = heroStyle
            composeRule.waitForIdle()
            val close = composeRule.onNodeWithTag(CampaignCloseTags.HERO, useUnmergedTree = true)
            val bounds = close.fetchSemanticsNode().boundsInRoot
            assertTrue("$heroStyle: in the top end corner ($bounds)", bounds.right > 300f && bounds.top < 200f)
            if (heroStyle == HeroCardStyle.MARQUEE) {
                val circleTop = bounds.top + (CloseTarget.value - CloseCircle.value) / 2
                assertTrue("Marquee: below the floating bar and its frost ($circleTop)", circleTop >= 96f + MarqueeBarFrostReach.value)
            }
            assertEquals("$heroStyle: labelled with what it does", listOf("Hide $PROMO"), close.fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription))
            close.performSemanticsAction(SemanticsActions.OnClick)
        }
        assertEquals("each × sends it, and never opens the page", 6, closed)
        assertEquals(0, opened)
        promo.value = promo(CampaignHeroPosition.FIRST, closesTo = null)
        composeRule.waitForIdle()
        assertFalse("a × that would change nothing is not drawn", exists(CampaignCloseTags.HERO))
    }

    @Test fun `the slide counts a session only as the settled main card with Home resumed`() {
        promo.value = promo(CampaignHeroPosition.AFTER_RESUME)
        lifecycle.currentState = Lifecycle.State.STARTED
        render()
        lifecycle.currentState = Lifecycle.State.RESUMED
        composeRule.waitForIdle()
        assertEquals("peeking behind the Resume card", 0, seen)
        style.value = HeroCardStyle.MARQUEE
        composeRule.waitForIdle()
        assertEquals("Marquee on the Resume card", 0, seen)
        composeRule.onNodeWithTag("home_hero_marquee_hero").performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        // Reports may repeat within a session; the app counts one per session.
        assertTrue("settled on the slide", seen >= 1)
        var before = seen
        lifecycle.currentState = Lifecycle.State.STARTED
        composeRule.waitForIdle()
        assertEquals("another screen over Home", before, seen)
        // The player was expanded before Home resumed.
        covered.value = true
        composeRule.waitForIdle()
        lifecycle.currentState = Lifecycle.State.RESUMED
        composeRule.waitForIdle()
        assertEquals("resumed with the player over Home", before, seen)
        covered.value = false
        composeRule.waitForIdle()
        assertTrue("back with Home in front", seen > before)
        before = seen
        style.value = HeroCardStyle.COVER
        composeRule.waitForIdle()
        assertTrue("the carousel's main card", seen > before)
    }

    @Test fun `a slide sent to the end is the last page, and the listener on it sees the card after it`() {
        window.value = BoxloreTestWindows.TABLET
        render()
        assertEquals(PROMO, shownInOrder().first())
        promo.value = promo(CampaignHeroPosition.FIRST, atEnd = true)
        composeRule.waitForIdle()
        assertEquals("the next card takes its place", listOf("Show 0", "Show 1", "Show 2"), shownInOrder().take(3))
        assertEquals(0, sections.heroIndex.intValue)
        assertEquals(items.size, HeroPages.of(items, promo.value!!.ui).promoAt)
        promo.value = promo(CampaignHeroPosition.FIRST)
        composeRule.waitForIdle()
        assertEquals("Undo: back on the slide", PROMO, shownInOrder().first())
        assertEquals(0, sections.heroIndex.intValue)
    }

    @Test fun `Marquee's slide hidden from the last page comes back with the listener on it after Undo, unless they moved`() {
        // The × hides the slide at the end and the pager falls back to the last show by itself.
        style.value = HeroCardStyle.MARQUEE
        promo.value = promo(CampaignHeroPosition.FIRST, atEnd = true)
        sections.heroIndex.intValue = items.size
        render()
        assertEquals("Marquee on the slide", PROMO, shownInOrder().first())
        promo.value = null
        composeRule.waitForIdle()
        assertEquals("hidden: the last show", "Show 4", shownInOrder().first())
        promo.value = promo(CampaignHeroPosition.FIRST, atEnd = true)
        composeRule.waitForIdle()
        assertEquals("Undo: back on the slide", PROMO, shownInOrder().first())

        promo.value = null
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home_hero_marquee_hero").performTouchInput { swipeRight() }
        composeRule.waitForIdle()
        assertEquals("Show 3", shownInOrder().first())
        promo.value = promo(CampaignHeroPosition.FIRST, atEnd = true)
        composeRule.waitForIdle()
        assertEquals("Undo after a move: where they went", "Show 3", shownInOrder().first())
    }

    /**
     * The slide comes, goes, returns and moves behind Resume at boundaries while the listener is on
     * Show 1: their card stays the same.
     */
    private fun assertCardKeptAsTheSlideComesAndGoes() {
        sections.heroIndex.intValue = 2
        render()
        assertEquals("the slide first, then Show 0, then the listener's Show 1", "Show 1", shownInOrder().first())
        promo.value = null
        composeRule.waitForIdle()
        assertEquals("withdrawn: one page back", 1, sections.heroIndex.intValue)
        assertEquals("withdrawn: the same show", "Show 1", shownInOrder().first())
        promo.value = promo(CampaignHeroPosition.FIRST)
        composeRule.waitForIdle()
        assertEquals("a new campaign: one page on", 2, sections.heroIndex.intValue)
        assertEquals("a new campaign: the same show", "Show 1", shownInOrder().first())
        promo.value = promo(CampaignHeroPosition.AFTER_RESUME)
        composeRule.waitForIdle()
        assertEquals("the slide moved behind Resume: the same page", 2, sections.heroIndex.intValue)
        assertEquals("the slide moved behind Resume: the same show", "Show 1", shownInOrder().first())
    }

    /** The slide's art decodes again, as after the process is recreated, with [meanwhile] done while the slide is coming, not gone. */
    private fun decodeAgain(meanwhile: () -> Unit = {}) {
        val slide = promo.value
        promoPending.value = true
        promo.value = null
        composeRule.waitForIdle()
        meanwhile()
        composeRule.waitForIdle()
        promo.value = slide
        promoPending.value = false
        composeRule.waitForIdle()
    }

    private fun render() {
        composeRule.setContent {
            hostContext = LocalContext.current
            val layout: BoxloreWindowLayout = window.value
            CompositionLocalProvider(
                LocalLifecycleOwner provides lifecycleOwner,
                LocalBoxloreWindowLayout provides layout,
                LocalHomeSectionsUiState provides sections,
                LocalHeroCardStyle provides homeHeroStyle(style.value, layout.usesTabletLayout),
                LocalMarqueeAutoAdvance provides marqueeAutoAdvance.value,
                LocalHeroTopInset provides topInset.value,
                LocalHomeCovered provides covered.value,
                LocalHeroScrollOffset provides { heroScroll.value },
                LocalHeroPromoPending provides promoPending.value,
            ) {
                BoxLoreTheme(dynamicColor = false) {
                    Box(Modifier.size(layout.widthDp.dp, layout.heightDp.dp)) {
                        HeroCarousel(
                            heroItems = StableHeroList(items),
                            onPlayClick = { _, bundle -> played += bundle!!.getInt("ep_carousel_position") },
                            onDetailsClick = {},
                            onArrowClick = { _, position -> details += position },
                            onToggleSubscription = {},
                            onTogglePlayback = {},
                            promo = promo.value,
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    /**
     * The cards on screen, start to end: the slide or the show each one is for, read from the card's
     * merged words or, while it peeks, its name. Cards the carousel keeps unplaced have no size.
     */
    private fun shownInOrder(): List<String> {
        val tags = HeroCardStyle.entries.map(PromoTags::card) + listOf("home_hero_cover", "home_hero_marquee")
        return tags.flatMap { tag -> composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes() }
            .filter { it.size.width > 0 && it.boundsInRoot.left >= -1f && it.boundsInRoot.left < window.value.widthDp }
            .sortedBy { it.boundsInRoot.left }
            .map { node ->
                val words = node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() +
                    node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
                words.firstOrNull { it == PROMO || SHOW.matches(it) } ?: "?"
            }
    }

    /** Taps [tag] inside the [card] that shows [show]. */
    private fun tapOn(tag: String, card: String, show: String) {
        composeRule.onNode(hasTestTag(tag) and hasAnyAncestor(hasTestTag(card) and hasAnyDescendant(hasText(show))), useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
    }

    private fun exists(tag: String) = composeRule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    /** Moves the clock [millis] on in one step, then draws two frames. */
    private fun jump(millis: Long) {
        composeRule.mainClock.advanceTimeBy(millis, ignoreFrameDuration = true)
        frames(2)
    }

    private fun frames(count: Int) {
        repeat(count) { composeRule.mainClock.advanceTimeByFrame() }
        composeRule.waitForIdle()
    }

    /** A slide whose art plays a 1 s animation [loops] times. */
    private fun animatedPromo(loops: Int = 1): HeroPromo {
        val animation = LottieCompositionFactory.fromJsonStringSync("""{"v":"5.7.4","fr":30,"ip":0,"op":30,"w":160,"h":90,"layers":[]}""", null).value!!
        val still = promo(CampaignHeroPosition.FIRST).ui
        return HeroPromo(still.copy(key = "animated", art = HeroPromoArt(still.art.image, null, animation), loops = loops), onOpen = { opened++ }, onShown = { shown++ })
    }

    private fun promo(position: CampaignHeroPosition, closesTo: CampaignHeroOutcome? = null, atEnd: Boolean = false) = HeroPromo(
        HeroPromoUi(
            "digest-${position.wire}", HeroPromoArt(Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).asImageBitmap(), null), 0.5f, 0.5f, 0x1E6B3A,
            "Cricket season", PROMO, "Hear the shows fans love.", "See the picks", position, atEnd = atEnd, closesTo = closesTo,
        ),
        onOpen = { opened++ },
        onShown = { shown++ },
        onSeen = { seen++ },
        onClose = { closed++ },
    )

    private fun item(type: HeroType, index: Int) = SmartHeroItem(
        type,
        TestFixtures.podcast(id = "$index", title = "Show $index", imageUrl = "")
            .copy(latestEpisode = TestFixtures.episode(id = "e$index", title = "Show $index", podcastId = "$index")),
        "Label",
        description = "Show $index",
    )

    private fun homeState(isLoading: Boolean) = HomeUiState(
        heroItems = emptyList(),
        discoverPodcasts = emptyList(),
        isLoading = isLoading,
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
        const val PROMO = "Podcasts for cricket season"
        val SHOW = Regex("Show \\d")
    }
}
