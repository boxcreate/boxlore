package cx.aswin.boxlore.campaign

import android.app.Activity
import android.app.Application
import android.os.Looper
import android.provider.Settings
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import cx.aswin.boxlore.core.designsystem.layout.BoxloreFold
import cx.aswin.boxlore.core.designsystem.layout.BoxloreFoldOrientation
import cx.aswin.boxlore.core.designsystem.layout.BoxloreFoldState
import cx.aswin.boxlore.core.designsystem.layout.BoxloreLayoutBounds
import cx.aswin.boxlore.core.designsystem.layout.BoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.float
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The campaign page host keeps one page through every window change while it is open: across the
 * 600dp width and 480dp height gates, the 840dp split width, portrait and landscape, and tabletop
 * and flat, in both directions. The page is created once, never before its entry is resumed, and a
 * preloaded page attaches without another creation. Each change pushes a new environment; Try
 * again loads once, on a new page after a renderer crash; an offline open loads only the cache and
 * shows the offline state at once. A plain page has no bar, a grabber and its own colour on the
 * system bars, and closes once on a swipe down at its top or TalkBack's Close.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1300dp-h1300dp-mdpi", application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CampaignPageHostAdaptiveTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val pages = FakeCampaignPages()
    private val events = RecordingCampaignEvents()
    private val window = mutableStateOf(BoxloreWindowLayout(360f, 740f))
    private val lifecycle = object : LifecycleOwner {
        val registry = LifecycleRegistry.createUnsafe(this)
        override val lifecycle: Lifecycle get() = registry
    }
    private var closes = 0
    private val shown = mutableStateOf(true)

    private val fold = BoxloreFold(BoxloreFoldState.HalfOpened, BoxloreFoldOrientation.Horizontal, BoxloreLayoutBounds(0f, 410f, 673f, 431f), true, true)

    /** Phone → either side of each gate → split → short → portrait tablet → tabletop → flat → phone. */
    private val transitions = listOf(
        BoxloreWindowLayout(599f, 900f),
        BoxloreWindowLayout(600f, 900f),
        BoxloreWindowLayout(839f, 600f),
        BoxloreWindowLayout(840f, 600f),
        BoxloreWindowLayout(1280f, 800f),
        BoxloreWindowLayout(1280f, 479f),
        BoxloreWindowLayout(1280f, 480f),
        BoxloreWindowLayout(800f, 1280f),
        BoxloreWindowLayout(673f, 841f, listOf(fold)),
        BoxloreWindowLayout(673f, 841f),
        BoxloreWindowLayout(360f, 740f),
    )

    @After
    fun tearDown() = scope.cancel()

    private fun session() = CampaignPageSession(testCampaign(), pages, scope, events)

    private fun render(session: CampaignPageSession, online: Boolean = true) {
        compose.setContent {
            BoxLoreTheme(darkTheme = false, dynamicColor = false) {
                val layout = window.value
                CompositionLocalProvider(LocalBoxloreWindowLayout provides layout, LocalLifecycleOwner provides lifecycle) {
                    Box(Modifier.requiredSize(layout.widthDp.dp, layout.heightDp.dp)) {
                        if (shown.value) CampaignPageHost(session, RecordingCampaignHost(), isOnline = { online }, onClose = { closes++ })
                    }
                }
            }
        }
    }

    private fun resume() = compose.runOnIdle { lifecycle.registry.currentState = Lifecycle.State.RESUMED }

    private fun environments(page: FakeCampaignPage) =
        page.sent.map { Json.parseToJsonElement(it).jsonObject }.filter { it["event"]?.jsonPrimitive?.content == "environment" }.map { it["data"]!!.jsonObject }

    @Test
    fun `no page before the entry is resumed, then one page kept through every window change both ways`() {
        val session = session()
        lifecycle.registry.currentState = Lifecycle.State.STARTED
        render(session)
        compose.onNodeWithTag(CAMPAIGN_PLACEHOLDER_TAG).assertExists()
        assertTrue(pages.created.isEmpty())

        resume()
        compose.waitForIdle()
        val page = pages.created.single()
        compose.runOnIdle { page.handshake() }
        compose.waitForIdle()
        compose.onNodeWithTag(CAMPAIGN_PLACEHOLDER_TAG).assertDoesNotExist()
        // A bridged page offers its own way out and reads the insets: the app frames it with nothing.
        compose.onNodeWithTag(CAMPAIGN_CLOSE_TAG).assertDoesNotExist()
        compose.onNodeWithTag(CAMPAIGN_GRABBER_TAG).assertDoesNotExist()
        compose.onNodeWithTag(CAMPAIGN_FRAME_TAG).assertDoesNotExist()

        (transitions + transitions.reversed()).forEach { layout ->
            window.value = layout
            compose.waitForIdle()
            assertSame(page, pages.created.single())
            assertTrue(page.view.isAttachedToWindow)
        }
        assertEquals(1, page.loads.size)
        assertTrue(page.imagesAllowed)
        assertEquals(CampaignPageStatus.READY, session.state.value)
    }

    @Test
    fun `each window change pushes the page a new environment with its window, posture and fold`() {
        val session = session()
        resume()
        render(session)
        compose.waitForIdle()
        val page = pages.created.single()
        compose.runOnIdle { page.handshake() }
        compose.waitForIdle()
        val before = environments(page).size

        window.value = BoxloreWindowLayout(673f, 841f, listOf(fold))
        compose.waitForIdle()
        val tabletop = environments(page).last()
        assertEquals("tabletop", tabletop["posture"]?.jsonPrimitive?.content)
        assertNotEquals("null", tabletop["fold"].toString())

        window.value = BoxloreWindowLayout(1280f, 800f)
        compose.waitForIdle()
        val split = environments(page).last()["window"]!!.jsonObject
        assertEquals("true", split["split"]?.jsonPrimitive?.content)
        assertTrue(environments(page).size >= before + 2)
        assertEquals(1, page.loads.size)

        // The page has the whole window: no app chrome is added below it, only the system's own bar.
        assertEquals(0f, environments(page).last()["insets"]!!.jsonObject["bottom"]!!.jsonPrimitive.float, 0f)

        // Animations turned off while away are read again on return, without a new page or load.
        val context = ApplicationProvider.getApplicationContext<Application>()
        compose.runOnIdle { lifecycle.registry.currentState = Lifecycle.State.STARTED }
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        compose.runOnIdle { lifecycle.registry.currentState = Lifecycle.State.RESUMED }
        compose.waitForIdle()
        assertEquals("true", environments(page).last()["motion"]!!.jsonObject["reduced"]!!.jsonPrimitive.content)
        assertSame(page, pages.created.single())
        assertEquals(1, page.loads.size)
    }

    @Test
    fun `a preloaded page attaches at once, with no second creation, and shows its images`() {
        val session = session()
        val context = ApplicationProvider.getApplicationContext<Application>()
        session.attach(context, visible = false)
        session.start(online = true)
        val page = pages.created.single()
        assertFalse(page.imagesAllowed)
        page.handshake()

        lifecycle.registry.currentState = Lifecycle.State.STARTED
        render(session)
        compose.waitForIdle()

        assertTrue(page.view.isAttachedToWindow)
        assertSame(page, pages.created.single())
        assertEquals(1, page.loads.size)
        assertTrue(page.imagesAllowed)
        assertSame(compose.activity, page.rebinds.last())
    }

    @Test
    fun `an offline open loads only the cache, a miss shows the offline state at once, and Try again loads once more`() {
        val session = session()
        resume()
        render(session, online = false)
        compose.waitForIdle()
        val page = pages.created.single()
        assertEquals(listOf(true), page.loads.map { it.second })

        compose.runOnIdle { page.listener.onMainFrameFailed(CampaignFailure.OFFLINE) }
        compose.onNodeWithText("You’re offline").assertExists()
        compose.onNodeWithText("Try again").performClick()
        compose.waitForIdle()

        assertEquals(2, page.loads.size)
        assertEquals(listOf(CampaignFailure.OFFLINE), events.failures)
        compose.onNodeWithTag(CAMPAIGN_PLACEHOLDER_TAG).assertExists()
    }

    @Test
    fun `after the renderer crashes, Try again attaches one new page, loaded once, kept through a resize`() {
        val session = session()
        resume()
        render(session)
        compose.waitForIdle()
        val crashed = pages.created.single()
        compose.runOnIdle { crashed.listener.onMainFrameFailed(CampaignFailure.RENDERER_GONE) }
        compose.onNodeWithText("Try again").performClick()
        compose.waitForIdle()

        val rebuilt = pages.created.last()
        assertEquals(2, pages.created.size)
        assertTrue(crashed.destroyed)
        assertFalse(crashed.view.isAttachedToWindow)
        assertTrue(rebuilt.view.isAttachedToWindow)
        compose.runOnIdle { rebuilt.handshake() }
        window.value = BoxloreWindowLayout(840f, 600f)
        compose.waitForIdle()

        assertSame(rebuilt, pages.created.last())
        assertEquals(2, pages.created.size)
        assertTrue(rebuilt.view.isAttachedToWindow)
        assertEquals(1, rebuilt.loads.size)
        assertEquals(CampaignPageStatus.READY, session.state.value)
    }

    @Test
    fun `the error state's Close closes once and keeps the page until the route goes`() {
        val session = session()
        resume()
        render(session)
        compose.waitForIdle()
        compose.runOnIdle { pages.created.single().listener.onMainFrameFailed(CampaignFailure.HTTP_ERROR) }
        compose.onNodeWithText("Couldn’t open this page").assertExists()

        compose.onNodeWithText("Close").performClick()
        compose.waitForIdle()

        assertEquals(1, closes)
        assertFalse(pages.created.single().destroyed)
    }

    @Test
    fun `a recreated Activity gets the same page, moved to the new Activity`() {
        val session = session()
        resume()
        render(session)
        compose.waitForIdle()
        val page = pages.created.single()
        compose.runOnIdle { page.handshake() }
        val first = compose.activity

        compose.activityRule.scenario.recreate()
        render(session)
        compose.waitForIdle()

        assertSame(page, pages.created.single())
        assertTrue(page.view.isAttachedToWindow)
        assertNotEquals(first, page.rebinds.last())
        assertEquals(1, page.loads.size)
        assertEquals(CampaignPageStatus.READY, session.state.value)
    }

    @Test
    fun `the loading page underneath gets no touches through the placeholder, whose Close still works`() {
        val session = session()
        resume()
        render(session)
        compose.waitForIdle()
        val page = pages.created.single()
        var touches = 0
        compose.runOnIdle {
            page.view.setOnTouchListener { _, _ ->
                touches++
                true
            }
        }

        compose.onNodeWithTag(CAMPAIGN_PLACEHOLDER_TAG).performTouchInput { click(center) }
        compose.onNodeWithTag(CAMPAIGN_CLOSE_TAG).performClick()
        compose.waitForIdle()

        assertEquals(0, touches)
        assertEquals(1, closes)
    }

    private fun showPlainPage(color: Int? = INK): Pair<CampaignPageSession, FakeCampaignPage> {
        val plain = CampaignPageSession(testCampaign(pageUrl = PLAIN_PAGE), pages, scope, events)
        resume()
        render(plain)
        compose.waitForIdle()
        val page = pages.created.single()
        compose.runOnIdle {
            page.url = PLAIN_PAGE
            page.declaredUrl = PLAIN_PAGE
            page.pageColor = color
            page.listener.onMainFrameFinished()
        }
        compose.waitForIdle()
        assertEquals(CampaignPageStatus.READY, plain.state.value)
        return plain to page
    }

    private fun passPageColorInterval() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(CampaignPageSession.PAGE_COLOR_INTERVAL_MS + 1))
        compose.waitForIdle()
    }

    @Test
    fun `a screen opened from a plain page keeps its own icons, and coming back gives the page its icons again`() {
        val plain = CampaignPageSession(testCampaign(pageUrl = PLAIN_PAGE), pages, scope, events)
        lateinit var nav: NavHostController
        compose.runOnUiThread { systemBars().isAppearanceLightNavigationBars = true }
        compose.setContent {
            BoxLoreTheme(darkTheme = false, dynamicColor = false) {
                nav = rememberNavController()
                NavHost(nav, startDestination = "home") {
                    composable("home") {}
                    composable("campaign") { entry ->
                        CampaignPageHost(plain, RecordingCampaignHost(), isOnline = { true }, onClose = {}, isCovered = { nav.isCampaignPageCovered(entry) })
                    }
                    composable("show") { DarkHeaderBars() }
                }
            }
        }
        compose.runOnIdle { nav.navigate("campaign") }
        compose.waitForIdle()
        val page = pages.created.single()
        compose.runOnIdle {
            page.url = PLAIN_PAGE
            page.declaredUrl = PLAIN_PAGE
            page.pageColor = INK
            page.listener.onMainFrameFinished()
        }
        compose.waitForIdle()
        assertEquals(CampaignPageStatus.READY, plain.state.value)

        // Neither leaving for the show nor the show leaving puts back the light theme's dark icons.
        compose.runOnIdle { nav.navigate("show") }
        compose.waitForIdle()
        assertFalse(systemBars().isAppearanceLightStatusBars)
        compose.runOnIdle { nav.popBackStack() }
        compose.waitForIdle()
        assertFalse(systemBars().isAppearanceLightStatusBars)
        assertFalse(systemBars().isAppearanceLightNavigationBars)
        // Closing the page after that round trip gives back the navigation icons from before it opened.
        compose.runOnIdle { nav.popBackStack() }
        compose.waitForIdle()
        assertTrue(systemBars().isAppearanceLightNavigationBars)
    }

    private fun systemBars() = WindowCompat.getInsetsController(compose.activity.window, compose.activity.window.decorView)

    /** Each touch action the page's own view received, in order. */
    private fun recordTouches(page: FakeCampaignPage): MutableList<Int> {
        val actions = mutableListOf<Int>()
        compose.runOnIdle {
            page.view.setOnTouchListener { _, event ->
                actions += event.actionMasked
                true
            }
        }
        return actions
    }

    @Test
    fun `a plain page has no bar or close icon but a grabber, and its colour sets the system bar icons until it leaves`() {
        val navigationBefore = systemBars().isAppearanceLightNavigationBars
        val (session, _) = showPlainPage(color = INK)
        compose.onNodeWithTag(CAMPAIGN_PLACEHOLDER_TAG).assertDoesNotExist()
        (transitions + transitions.reversed()).forEach { layout ->
            window.value = layout
            compose.waitForIdle()
            compose.onNodeWithTag(CAMPAIGN_CLOSE_TAG).assertDoesNotExist()
            compose.onNodeWithTag(CAMPAIGN_GRABBER_TAG).assertExists()
            assertTrue(pages.created.single().view.isAttachedToWindow)
        }
        // A dark page gets light icons, over a light theme.
        assertFalse(systemBars().isAppearanceLightStatusBars)
        assertFalse(systemBars().isAppearanceLightNavigationBars)

        // The page changes its own colour as it plays (a light scene, then a dark one); the frame follows.
        val page = pages.created.single()
        page.pageColor = PAPER
        passPageColorInterval()
        assertEquals(PAPER, session.pageColor.value)
        assertTrue(systemBars().isAppearanceLightStatusBars)
        assertTrue(systemBars().isAppearanceLightNavigationBars)
        page.pageColor = INK
        passPageColorInterval()
        assertFalse(systemBars().isAppearanceLightStatusBars)

        shown.value = false
        compose.waitForIdle()
        assertTrue(systemBars().isAppearanceLightStatusBars)
        assertEquals(navigationBefore, systemBars().isAppearanceLightNavigationBars)
        assertEquals(1, pages.created.single().loads.size)
        assertEquals(0, closes)
    }

    @Test
    fun `a swipe down closes a plain page once and the page never sees it as a tap, a short one springs back`() {
        val (_, page) = showPlainPage(color = INK)
        val touches = recordTouches(page)

        // Held a fifth of the way down: the backdrop fills the status bar, so it gets the backdrop's
        // (the light theme's dark) icons; the dark page still covers the navigation bar, which keeps its light ones.
        compose.onNodeWithTag(CAMPAIGN_FRAME_TAG).performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(0f, height * 0.02f), delayMillis = 100) }
        }
        compose.waitForIdle()
        assertTrue(systemBars().isAppearanceLightStatusBars)
        assertFalse(systemBars().isAppearanceLightNavigationBars)
        // The window shrinks under the held page (split screen, a fold): the page no longer covers the
        // navigation bar, so it gets the backdrop's icons; growing back gives the page's again.
        window.value = BoxloreWindowLayout(360f, 100f)
        compose.waitForIdle()
        assertTrue(systemBars().isAppearanceLightNavigationBars)
        window.value = BoxloreWindowLayout(360f, 740f)
        compose.waitForIdle()
        assertFalse(systemBars().isAppearanceLightNavigationBars)
        compose.onNodeWithTag(CAMPAIGN_FRAME_TAG).performTouchInput { up() }
        compose.waitForIdle()
        assertEquals(0, closes)
        assertEquals(MotionEvent.ACTION_CANCEL, touches.last())
        assertFalse(MotionEvent.ACTION_UP in touches)
        // Sprung back: the page's own icons again.
        assertFalse(systemBars().isAppearanceLightStatusBars)

        // Released slowly past a quarter, it closes as soon as it is off the bottom, not after a long settle.
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag(CAMPAIGN_FRAME_TAG).performTouchInput { swipe(center, center + Offset(0f, height * 0.4f), durationMillis = 1_000) }
        compose.mainClock.advanceTimeBy(CLOSE_WITHIN_MS)
        assertEquals(1, closes)
        compose.mainClock.advanceTimeBy(2_000)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals(1, closes)
        compose.onNodeWithTag(CAMPAIGN_FRAME_TAG).performTouchInput { swipeDown() }
        compose.waitForIdle()
        assertEquals(1, closes)
        assertFalse(page.destroyed)
    }

    @Test
    fun `sideways swipes, taps and a page that still scrolls up keep their touches, and nothing closes`() {
        val (_, page) = showPlainPage()
        val touches = recordTouches(page)

        compose.onNodeWithTag(CAMPAIGN_FRAME_TAG).performTouchInput { swipeLeft() }
        compose.onNodeWithTag(CAMPAIGN_FRAME_TAG).performTouchInput { click(center) }
        compose.runOnIdle { page.scrollsUp = true }
        compose.onNodeWithTag(CAMPAIGN_FRAME_TAG).performTouchInput { swipe(center, center + Offset(0f, height * 0.4f), durationMillis = 100) }
        compose.waitForIdle()

        assertEquals(0, closes)
        assertFalse(MotionEvent.ACTION_CANCEL in touches)
        assertEquals(3, touches.count { it == MotionEvent.ACTION_UP })
    }

    @Test
    fun `TalkBack's Close, on the frame or the grabber, closes a plain page in a native state once`() {
        val plain = CampaignPageSession(testCampaign(pageUrl = PLAIN_PAGE), pages, scope, events)
        resume()
        render(plain)
        compose.waitForIdle()
        compose.runOnIdle { pages.created.single().listener.onMainFrameFailed(CampaignFailure.HTTP_ERROR) }
        compose.onNodeWithText("Try again").assertExists()
        compose.onNodeWithTag(CAMPAIGN_GRABBER_TAG).assertExists()
        compose.onNodeWithTag(CAMPAIGN_CLOSE_TAG).assertDoesNotExist()

        val close = compose.onNodeWithTag(CAMPAIGN_FRAME_TAG).fetchSemanticsNode().config[SemanticsActions.CustomActions].single()
        assertEquals("Close", close.label)
        compose.runOnIdle { close.action() }
        compose.onNodeWithTag(CAMPAIGN_GRABBER_TAG).performSemanticsAction(SemanticsActions.OnClick)
        compose.runOnIdle { close.action() }

        assertEquals(1, closes)
    }

    @Test
    fun `a swipe closes past a quarter or on a downward fling, only when mostly down and the page can't scroll up`() {
        val slop = 8f
        assertEquals(CampaignSwipeIntent.UNDECIDED, campaignSwipeIntent(3f, 6f, slop, canScrollUp = false))
        assertEquals(CampaignSwipeIntent.CLOSE, campaignSwipeIntent(4f, 9f, slop, canScrollUp = false))
        assertEquals(CampaignSwipeIntent.PAGE, campaignSwipeIntent(4f, 9f, slop, canScrollUp = true))
        assertEquals(CampaignSwipeIntent.PAGE, campaignSwipeIntent(5f, 9f, slop, canScrollUp = false))
        assertEquals(CampaignSwipeIntent.PAGE, campaignSwipeIntent(20f, 2f, slop, canScrollUp = false))
        assertEquals(CampaignSwipeIntent.PAGE, campaignSwipeIntent(0f, -20f, slop, canScrollUp = false))

        val fling = 1_000f
        assertTrue(campaignSwipeCloses(offset = 200f, height = 800f, velocityY = 0f, flingVelocity = fling))
        assertFalse(campaignSwipeCloses(offset = 199f, height = 800f, velocityY = 0f, flingVelocity = fling))
        assertTrue(campaignSwipeCloses(offset = 20f, height = 800f, velocityY = fling, flingVelocity = fling))
        assertFalse(campaignSwipeCloses(offset = 600f, height = 800f, velocityY = -fling, flingVelocity = fling))
        assertFalse(campaignSwipeCloses(offset = 0f, height = 0f, velocityY = 0f, flingVelocity = fling))

        // A drag that starts while the frame springs back picks it up where it is, never from the top.
        val swipe = CampaignSwipe(scope) {}
        swipe.height = 800f
        swipe.drag(60f)
        swipe.release(velocityY = 0f, flingVelocity = fling)
        swipe.drag(swipe.grab() + 5f)
        assertEquals(65f, swipe.offset, 0.01f)

        // What the moving page uncovers: nothing at rest or once it has left, otherwise boxlore's light
        // background, still light under the scrim, never a grey that needs light icons.
        val background = Color(0xFFF8F8FB)
        assertNull(campaignBackdrop(background, Color.Black, offset = 0f, height = 800f))
        assertNull(campaignBackdrop(background, Color.Black, offset = 800f, height = 800f))
        assertTrue(pageWantsDarkIcons(campaignBackdrop(background, Color.Black, offset = 1f, height = 800f)!!))
        // Each bar follows the backdrop once it is uncovered, and the page again at rest.
        val status = 48f
        val navigation = 32f
        assertEquals(CampaignBarIcons(false, false), campaignBarIcons(47f, 800f, status, navigation, pageDark = false, backdropDark = true))
        assertEquals(CampaignBarIcons(true, false), campaignBarIcons(48f, 800f, status, navigation, pageDark = false, backdropDark = true))
        assertEquals(CampaignBarIcons(true, true), campaignBarIcons(768f, 800f, status, navigation, pageDark = false, backdropDark = true))
        assertEquals(CampaignBarIcons(false, false), campaignBarIcons(0f, 800f, 0f, 0f, pageDark = false, backdropDark = true))

        val surface = Color(0xFFFFFBFE)
        assertEquals(Color(INK), plainFrameColor(CampaignPageStatus.READY, INK, surface))
        assertEquals(surface, plainFrameColor(CampaignPageStatus.READY, null, surface))
        assertEquals(surface, plainFrameColor(CampaignPageStatus.LOADING, INK, surface))
        assertEquals(surface, plainFrameColor(CampaignPageStatus.ERROR, INK, surface))
        assertTrue(pageWantsDarkIcons(Color(0xFFEEEAE1)))
        assertFalse(pageWantsDarkIcons(Color(INK)))
        assertNotEquals(grabberColorOn(Color(INK)), grabberColorOn(Color(0xFFEEEAE1)))
    }

    private companion object {
        const val PLAIN_PAGE = "https://boxlore.in/yearinreview/"
        const val INK = 0xFF101418.toInt()
        const val PAPER = 0xFFEEEAE1.toInt()

        /** A released swipe closes within this; a spring easing into the bottom edge took about 1.5 s. */
        const val CLOSE_WITHIN_MS = 400L
    }
}

/** Like a show's dark header: light status bar icons while shown, the light theme's dark ones again as it leaves. */
@Composable
private fun DarkHeaderBars() {
    val view = LocalView.current
    val controller = remember(view) { WindowCompat.getInsetsController((view.context as Activity).window, view) }
    DisposableEffect(controller) { onDispose { controller.isAppearanceLightStatusBars = true } }
    SideEffect { controller.isAppearanceLightStatusBars = false }
}
