package cx.aswin.boxlore.campaign

import android.app.Application
import android.graphics.drawable.ColorDrawable
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedDispatcher
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import cx.aswin.boxlore.R
import cx.aswin.boxlore.core.analytics.AnalyticsHelper
import cx.aswin.boxlore.core.analytics.ScreenViews
import cx.aswin.boxlore.core.catalog.campaign.ActiveCampaign
import cx.aswin.boxlore.core.catalog.campaign.CampaignEntry
import cx.aswin.boxlore.core.catalog.campaign.CampaignHeroOutcome
import cx.aswin.boxlore.core.catalog.campaign.CampaignOpensIn
import cx.aswin.boxlore.core.catalog.campaign.CampaignPresence
import cx.aswin.boxlore.core.designsystem.layout.BoxloreFold
import cx.aswin.boxlore.core.designsystem.layout.BoxloreFoldOrientation
import cx.aswin.boxlore.core.designsystem.layout.BoxloreFoldState
import cx.aswin.boxlore.core.designsystem.layout.BoxloreLayoutBounds
import cx.aswin.boxlore.core.designsystem.layout.BoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import cx.aswin.boxlore.navigation.PageNavHost
import cx.aswin.boxlore.navigation.isFullWindowRoute
import cx.aswin.boxlore.navigation.page
import cx.aswin.boxlore.navigation.rememberTabletDetailNavigation
import cx.aswin.boxlore.navigation.resolveBottomNavTab
import cx.aswin.boxlore.ui.TabletAppShell
import cx.aswin.boxlore.ui.TabletShellContent
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * In the app's NavHost, the campaign page survives opening a show on top, resizes and folds while it is open, and
 * Back: the same page view returns, loaded once, and Back closes it once. Swiped back to, it never flashes: its own
 * colour and the picture of how it was left stand in until it draws. A route restored before
 * the first presentation boundary waits behind the placeholder, through resizes, for that boundary.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1300dp-h1300dp-mdpi", application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CampaignTransitionTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val pages = FakeCampaignPages()
    private val window = mutableStateOf(BoxloreWindowLayout(360f, 740f))
    private val dark = mutableStateOf(false)
    private lateinit var nav: NavHostController
    private val campaignRoute = CampaignRoute.of("ipl-2027", CampaignOpen(CampaignEntry.LOGO.wire))
    private val events = mutableListOf<Pair<String, Map<String, Any>>>()
    private val restoreAnalytics = AnalyticsHelper.installRecordingSink(events)
    private var now = 1_000_000L

    /** What the route's ViewModel hears once the first presentation boundary has run. */
    private var presented: suspend () -> ActiveCampaign? = { testCampaign() }

    @After
    fun tearDown() {
        restoreAnalytics()
        ScreenViews.resetForTest()
        scope.cancel()
    }

    @Test
    fun `the page keeps the tab it was opened from`() {
        assertEquals("home", resolveBottomNavTab(CampaignRoute.PATTERN, emptyList()))
    }

    @Test
    fun `a show opened from the page and Back return to the same page across resizes and folds`() {
        render()
        val campaign = testCampaign()
        compose.runOnIdle {
            openCampaign(
                campaign,
                CampaignEntry.PILL,
                presence = { CampaignPresence(campaign.key, CampaignHeroOutcome.PILL, pill = true) },
                hasWebView = { true },
                openBrowser = { false },
                navigate = { open -> nav.navigate(CampaignRoute.of(campaign.key.id, open)) },
                markOpened = {},
            )
        }
        compose.waitForIdle()
        val page = pages.created.single()
        compose.runOnIdle {
            page.handshake()
            page.listener.onActivation()
            page.post("""{"v":1,"id":"o1","type":"openScreen","args":{"screen":"podcast","id":"42"}}""")
        }
        compose.waitForIdle()
        compose.onNodeWithText("show 42").assertExists()

        listOf(
            BoxloreWindowLayout(599f, 900f),
            BoxloreWindowLayout(600f, 900f),
            BoxloreWindowLayout(840f, 600f),
            BoxloreWindowLayout(673f, 841f, listOf(TABLETOP)),
            BoxloreWindowLayout(360f, 740f),
        ).forEach { layout ->
            window.value = layout
            compose.waitForIdle()
        }
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()

        compose.onNodeWithTag(CAMPAIGN_PAGE_TAG).assertExists()
        val opened = events.filter { (name, props) -> name == "campaign_action" && props["action"] == "page_opened" }.map { it.second }
        assertEquals(
            "one page_opened, with where the tapped pill was",
            listOf(mapOf("entry" to "pill", "surface" to "pill", "placement" to PLACEMENT_FROM_HERO, "opened_in" to "app")),
            opened.map { it.filterKeys { key -> key in setOf("entry", "surface", "placement", "opened_in") } },
        )
        assertSame(page, pages.created.single())
        assertTrue(page.view.isAttachedToWindow)
        assertEquals(1, page.loads.size)
        assertFalse(page.destroyed)

        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.onNodeWithText("home").assertExists()
        assertTrue(page.destroyed)
        assertEquals("home", nav.currentDestination?.route)
    }

    @Test
    fun `swiping back from a show brings the page in its own colour, as it was left, until it draws again`() {
        val page = openPlainPage()
        openShowFromPlainPage(page)
        assertFalse(page.view.isAttachedToWindow)

        swipeTo(0.3f)
        assertTrue(page.view.isAttachedToWindow)
        assertEquals("never boxlore's surface", PAGE_COLOR, (page.view.background as ColorDrawable).color)
        compose.onNodeWithTag(CAMPAIGN_AS_LEFT_TAG).assertExists()
        compose.runOnIdle { page.draws() }
        compose.waitForIdle()
        compose.onNodeWithTag(CAMPAIGN_AS_LEFT_TAG).assertDoesNotExist()

        // A swipe let go too early covers the page again; the next one starts the same way.
        dispatcher { dispatchOnBackCancelled() }
        compose.waitForIdle()
        assertFalse(page.view.isAttachedToWindow)
        swipeTo(0.3f)
        compose.onNodeWithTag(CAMPAIGN_AS_LEFT_TAG).assertExists()

        // Even a page that never says it is ready is uncovered.
        dispatcher { onBackPressed() }
        compose.mainClock.advanceTimeBy(AS_LEFT_TIMEOUT_MS + 100)
        compose.waitForIdle()
        compose.onNodeWithTag(CAMPAIGN_AS_LEFT_TAG).assertDoesNotExist()
        compose.onNodeWithTag(CAMPAIGN_PAGE_TAG).assertExists()
        assertEquals(1, page.loads.size)
    }

    @Test
    fun `beside a show's rail the picture keeps its size and place until the page has the whole window again`() {
        listOf(BoxloreWindowLayout(1280f, 800f), BoxloreWindowLayout(673f, 841f)).forEachIndexed { index, layout ->
            window.value = layout
            val page = if (index == 0) openPlainPage() else pages.created.single()
            compose.waitForIdle()
            now += CampaignRateLimits.ACTION_SPACING_MS
            openShowFromPlainPage(page)

            swipeTo(0.3f)
            val rail = layout.widthDp - page.view.width
            assertTrue("the rail is there while the show is the current screen, at $layout", rail > 0f)
            val left = compose.onNodeWithTag(CAMPAIGN_AS_LEFT_TAG).fetchSemanticsNode()
            assertEquals(layout.widthDp.toInt(), left.size.width)
            assertEquals(-rail, left.positionInRoot.x - compose.onNodeWithTag(CAMPAIGN_PAGE_TAG).fetchSemanticsNode().positionInRoot.x, 1f)
            // Drawn for the narrower pane, the page would jump as it gets its own back.
            compose.runOnIdle { page.draws() }
            compose.waitForIdle()
            compose.onNodeWithTag(CAMPAIGN_AS_LEFT_TAG).assertExists()

            dispatcher { onBackPressed() }
            compose.waitForIdle()
            assertEquals(layout.widthDp.toInt(), page.view.width)
            compose.runOnIdle { page.draws() }
            compose.waitForIdle()
            compose.onNodeWithTag(CAMPAIGN_AS_LEFT_TAG).assertDoesNotExist()
        }
        assertEquals(1, pages.created.single().loads.size)
    }

    @Test
    fun `a page whose look changed under the show comes back without its old picture`() {
        val page = openPlainPage()
        openShowFromPlainPage(page)
        dark.value = true
        compose.waitForIdle()

        swipeTo(0.3f)
        compose.onNodeWithTag(CAMPAIGN_AS_LEFT_TAG).assertDoesNotExist()
        assertEquals(PAGE_COLOR, (page.view.background as ColorDrawable).color)
    }

    @Test
    fun `a page whose window changed size under the show comes back without its old picture, in either direction`() {
        val page = openPlainPage()
        listOf(BoxloreWindowLayout(840f, 600f), BoxloreWindowLayout(673f, 841f, listOf(TABLETOP)), BoxloreWindowLayout(360f, 740f)).forEach { layout ->
            now += CampaignRateLimits.ACTION_SPACING_MS
            openShowFromPlainPage(page)
            window.value = layout
            compose.waitForIdle()
            swipeTo(0.3f)
            compose.onNodeWithTag(CAMPAIGN_AS_LEFT_TAG).assertDoesNotExist()
            assertEquals(PAGE_COLOR, (page.view.background as ColorDrawable).color)
            dispatcher { onBackPressed() }
            compose.waitForIdle()
            assertTrue(page.view.isAttachedToWindow)
        }
        assertEquals(1, page.loads.size)
    }

    @Test
    fun `a page that slides under a finger is not told of a new environment on the way`() {
        render()
        compose.runOnIdle { nav.navigate(campaignRoute) }
        compose.waitForIdle()
        val page = pages.created.single()
        compose.runOnIdle { page.handshake() }
        compose.waitForIdle()
        val before = page.sent.size

        swipeTo(0.2f)
        listOf(0.5f, 0.8f, 0.4f).forEach { progress ->
            dispatcher { dispatchOnBackProgressed(backEvent(progress)) }
            compose.waitForIdle()
        }
        assertEquals(before, page.sent.size)
        dispatcher { dispatchOnBackCancelled() }
        compose.waitForIdle()
        assertEquals(before, page.sent.size)

        // Nor on the way back from a show, which it returns from as it was left.
        compose.runOnIdle {
            page.picture = createBitmap(page.view.width, page.view.height)
            page.listener.onActivation()
            page.post("""{"v":1,"id":"o1","type":"openScreen","args":{"screen":"podcast","id":"42"}}""")
        }
        compose.waitForIdle()
        val left = page.sent.size
        swipeTo(0.3f)
        compose.onNodeWithTag(CAMPAIGN_AS_LEFT_TAG).assertExists()
        dispatcher { onBackPressed() }
        compose.waitForIdle()
        assertEquals(left, page.sent.size)

        // At rest again, a resize still reaches the page.
        window.value = BoxloreWindowLayout(840f, 600f)
        compose.waitForIdle()
        assertTrue(page.sent.size > left)
    }

    @Test
    fun `a page that asks to close twice in one frame pops only itself`() {
        render()
        compose.runOnIdle {
            nav.navigate("podcast/1")
            nav.navigate(campaignRoute)
        }
        compose.waitForIdle()
        val page = pages.created.single()
        compose.runOnIdle {
            page.handshake()
            page.post("""{"v":1,"id":"x1","type":"close"}""")
            // Past the action spacing, so the second close reaches the route and only its pop-once guard stops it.
            now += CampaignRateLimits.ACTION_SPACING_MS
            page.post("""{"v":1,"id":"x2","type":"close"}""")
        }
        compose.waitForIdle()
        assertTrue(page.sent.none { "rate_limited" in it })
        assertEquals(PODCAST, nav.currentDestination?.route)
        assertEquals("home", nav.previousBackStackEntry?.destination?.route)
    }

    @Test
    fun `a restored route waits for the first boundary through resizes, then opens the page still running`() {
        val boundary = CompletableDeferred<ActiveCampaign?>()
        presented = { boundary.await() }
        render()
        compose.runOnIdle { nav.navigate(campaignRoute) }
        compose.waitForIdle()

        listOf(
            BoxloreWindowLayout(600f, 900f),
            BoxloreWindowLayout(840f, 600f),
            BoxloreWindowLayout(673f, 841f, listOf(TABLETOP)),
            BoxloreWindowLayout(360f, 740f),
        ).forEach { layout ->
            window.value = layout
            compose.waitForIdle()
            compose.onNodeWithTag(CAMPAIGN_PLACEHOLDER_TAG).assertExists()
            compose.onNodeWithTag(CAMPAIGN_STATE_TAG).assertDoesNotExist()
            assertTrue(pages.created.isEmpty())
        }

        compose.runOnIdle { boundary.complete(testCampaign()) }
        compose.waitForIdle()
        val page = pages.created.single()
        compose.runOnIdle { page.handshake() }
        compose.waitForIdle()

        compose.onNodeWithTag(CAMPAIGN_PAGE_TAG).assertExists()
        compose.onNodeWithTag(CAMPAIGN_PLACEHOLDER_TAG).assertDoesNotExist()
        assertEquals(1, page.loads.size)
    }

    @Test
    fun `a restored route whose campaign is gone at the first boundary shows the ended state, and Close leaves`() {
        presented = { testCampaign(id = "another-campaign") }
        render()
        compose.runOnIdle { nav.navigate(campaignRoute) }
        compose.waitForIdle()

        compose.onNodeWithText(compose.activity.getString(R.string.campaign_page_ended_title)).assertExists()
        assertTrue(pages.created.isEmpty())
        compose.onNodeWithTag(CAMPAIGN_CLOSE_TAG).performClick()
        compose.waitForIdle()
        assertEquals("home", nav.currentDestination?.route)
    }

    @Test
    fun `a restored route whose campaign now opens in the browser stays ended through resizes and folds, loads nothing, and Close leaves`() {
        presented = { testCampaign(pageUrl = "https://example.com/season", opensIn = CampaignOpensIn.BROWSER) }
        render()
        compose.runOnIdle { nav.navigate(campaignRoute) }
        compose.waitForIdle()

        val ended = compose.activity.getString(R.string.campaign_page_ended_title)
        listOf(
            BoxloreWindowLayout(599f, 900f),
            BoxloreWindowLayout(600f, 900f),
            BoxloreWindowLayout(840f, 600f),
            BoxloreWindowLayout(673f, 841f, listOf(TABLETOP)),
            BoxloreWindowLayout(360f, 740f),
        ).forEach { layout ->
            window.value = layout
            compose.waitForIdle()
            compose.onNodeWithText(ended).assertExists()
        }
        assertTrue(pages.created.isEmpty())
        compose.onNodeWithTag(CAMPAIGN_CLOSE_TAG).performClick()
        compose.waitForIdle()
        assertEquals("home", nav.currentDestination?.route)
    }

    /** Opens a page with no bridge, loaded and shown in its own colour. */
    private fun openPlainPage(): FakeCampaignPage {
        presented = { testCampaign(pageUrl = PLAIN_PAGE) }
        render()
        compose.runOnIdle { nav.navigate(campaignRoute) }
        compose.waitForIdle()
        val page = pages.created.single()
        compose.runOnIdle {
            page.declaredUrl = PLAIN_PAGE
            page.pageColor = PAGE_COLOR
            page.listener.onMainFrameFinished()
        }
        compose.waitForIdle()
        return page
    }

    /** Taps a show's share link on the page, which opens the show on top. */
    private fun openShowFromPlainPage(page: FakeCampaignPage) {
        compose.runOnIdle {
            page.picture = createBitmap(page.view.width, page.view.height)
            page.listener.onActivation()
            assertTrue(page.listener.shouldCancelNavigation("https://boxlore.in/share?type=podcast&id=42", isMainFrame = true))
        }
        compose.waitForIdle()
        compose.onNodeWithText("show 42").assertExists()
    }

    private fun swipeTo(progress: Float) {
        dispatcher { dispatchOnBackStarted(backEvent(0f)) }
        compose.waitForIdle()
        dispatcher { dispatchOnBackProgressed(backEvent(progress)) }
        compose.waitForIdle()
    }

    private fun backEvent(progress: Float) = BackEventCompat(0f, 400f, progress, BackEventCompat.EDGE_LEFT)

    private fun dispatcher(action: OnBackPressedDispatcher.() -> Unit) = compose.runOnUiThread { compose.activity.onBackPressedDispatcher.action() }

    private fun render() {
        compose.setContent {
            BoxLoreTheme(darkTheme = dark.value, dynamicColor = false) {
                val layout = window.value
                CompositionLocalProvider(LocalBoxloreWindowLayout provides layout) {
                    Box(Modifier.requiredSize(layout.widthDp.dp, layout.heightDp.dp)) {
                        nav = rememberNavController()
                        InShell {
                            PageNavHost(
                                navController = nav,
                                startDestination = "home",
                            ) {
                                page("home") { Text("home") }
                                page(CampaignRoute.PATTERN, arguments = campaignRouteArguments) { entry ->
                                    val model = viewModel {
                                        CampaignPageViewModel(entry.arguments?.getString("campaignId").orEmpty(), presented) { campaign ->
                                            CampaignPageSession(campaign, pages, scope, RecordingCampaignEvents()) { now }
                                        }
                                    }
                                    val close = { nav.closeCampaignPage(entry) }
                                    val state by model.state.collectAsState()
                                    CampaignRouteBody(state, onClose = { close() }) { session ->
                                        TrackCampaignPageOpened(session.campaign, CampaignOpen.from(entry.arguments))
                                        val host = CampaignRouteHost(session.campaign, navigate = { nav.navigate(it) }, close = { close() }, switchTab = {}, startActivity = {})
                                        CampaignPageHost(session, host, isOnline = { true }, onClose = { close() })
                                    }
                                }
                                page(
                                    PODCAST,
                                    arguments = listOf(
                                        navArgument("entryPoint") {
                                            type = NavType.StringType
                                            nullable = true
                                            defaultValue = null
                                        },
                                    ),
                                ) { entry -> Text("show ${entry.arguments?.getString("podcastId")}") }
                            }
                        }
                    }
                }
            }
        }
    }

    /** The app's own panes: a wide window has the rail beside a show, and none beside the campaign page. */
    @Composable
    private fun InShell(pages: @Composable () -> Unit) {
        val top by nav.currentBackStackEntryAsState()
        val fullWindow = isFullWindowRoute(top?.destination?.route)
        TabletAppShell(
            navigation = rememberTabletDetailNavigation(nav),
            navigationVisible = !fullWindow,
            playerAllowed = !fullWindow,
            hasEpisode = false,
            activeTab = "home",
            onNavigateTab = { _, _ -> },
            content = TabletShellContent(primary = pages, details = {}, player = {}),
        )
    }

    private companion object {
        const val PLAIN_PAGE = "https://boxlore.in/showcase/"
        const val PAGE_COLOR = 0xFF573DF5.toInt()
        const val PODCAST = "podcast/{podcastId}?entryPoint={entryPoint}"
        val TABLETOP = BoxloreFold(BoxloreFoldState.HalfOpened, BoxloreFoldOrientation.Horizontal, BoxloreLayoutBounds(0f, 410f, 673f, 431f), true, true)
    }
}
