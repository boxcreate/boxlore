package cx.aswin.boxlore.campaign

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import cx.aswin.boxlore.core.catalog.campaign.CampaignEntry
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
 * Back: the same page view returns, loaded once, and Back closes it once.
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
    private val campaignRoute = CampaignRoute.of("ipl-2027", CampaignEntry.LOGO)

    @After
    fun tearDown() = scope.cancel()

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
        compose.runOnIdle { nav.navigate(campaignRoute) }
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
    fun `the page's close and Back each pop the page once`() {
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
            page.post("""{"v":1,"id":"x2","type":"close"}""")
        }
        compose.waitForIdle()
        assertEquals(PODCAST, nav.currentDestination?.route)
        assertEquals("home", nav.previousBackStackEntry?.destination?.route)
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
                            composable(CampaignRoute.PATTERN) { entry ->
                                val model = viewModel { CampaignPageViewModel(CampaignPageSession(testCampaign(), pages, scope, RecordingCampaignEvents())) }
                                val close = { if (nav.currentBackStackEntry?.id == entry.id) nav.popBackStack() }
                                val host = CampaignRouteHost(testCampaign(), navigate = { nav.navigate(it) }, close = { close() }, switchTab = {}, startActivity = {})
                                CampaignPageHost(model.session!!, host, miniPlayerVisible = false, isOnline = { true }, onClose = { close() })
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
