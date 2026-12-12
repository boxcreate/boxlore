package cx.aswin.boxlore.campaign

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.Text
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
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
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
import cx.aswin.boxlore.navigation.getRouteIndex
import cx.aswin.boxlore.navigation.isTabToTab
import cx.aswin.boxlore.navigation.navEnterTransition
import cx.aswin.boxlore.navigation.navExitTransition
import cx.aswin.boxlore.navigation.navPopEnterTransition
import cx.aswin.boxlore.navigation.navPopExitTransition
import cx.aswin.boxlore.navigation.resolveBottomNavTab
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
 * The campaign route slides like a detail screen both ways (Home to the page and the page to a
 * show, episode or briefing forward; popping back reverse; never a tab-to-tab slide), and in a
 * real NavHost the page survives opening a show on top, resizes and folds while it is open, and
 * Back: the same page view returns, loaded once, and Back closes it once. A route restored before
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
    fun `campaign sits above the tabs and below the screens it opens, and is never a tab`() {
        val campaign = CampaignRoute.PATTERN
        assertTrue(getRouteIndex(campaign) > getRouteIndex("home"))
        listOf("podcast/{podcastId}", "episode/{episodeId}?entryPoint={entryPoint}", "briefing?region={region}").forEach { detail ->
            assertTrue(detail, getRouteIndex(detail) > getRouteIndex(campaign))
            assertFalse(isTabToTab(campaign, detail))
            assertFalse(isTabToTab(detail, campaign))
        }
        listOf("home", "explore?category={category}", "library", "learn").forEach { tab ->
            assertFalse(tab, isTabToTab(tab, campaign))
            assertFalse(tab, isTabToTab(campaign, tab))
        }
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

    private fun render() {
        compose.setContent {
            BoxLoreTheme(darkTheme = false, dynamicColor = false) {
                val layout = window.value
                CompositionLocalProvider(LocalBoxloreWindowLayout provides layout) {
                    Box(Modifier.requiredSize(layout.widthDp.dp, layout.heightDp.dp)) {
                        nav = rememberNavController()
                        NavHost(
                            navController = nav,
                            startDestination = "home",
                            enterTransition = { navEnterTransition(initialState.destination.route, targetState.destination.route) },
                            exitTransition = { navExitTransition(initialState.destination.route, targetState.destination.route) },
                            popEnterTransition = { navPopEnterTransition(initialState.destination.route, targetState.destination.route) },
                            popExitTransition = { navPopExitTransition(initialState.destination.route, targetState.destination.route) },
                        ) {
                            composable("home") { Text("home") }
                            composable(CampaignRoute.PATTERN, arguments = campaignRouteArguments) { entry ->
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
                            composable(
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

    private companion object {
        const val PODCAST = "podcast/{podcastId}?entryPoint={entryPoint}"
        val TABLETOP = BoxloreFold(BoxloreFoldState.HalfOpened, BoxloreFoldOrientation.Horizontal, BoxloreLayoutBounds(0f, 410f, 673f, 431f), true, true)
    }
}
