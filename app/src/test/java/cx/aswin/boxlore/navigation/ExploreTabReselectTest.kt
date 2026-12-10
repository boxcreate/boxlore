package cx.aswin.boxlore.navigation

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.navigation.navDeepLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ExploreTabReselectTest {
    @get:Rule val composeRule = createComposeRule()
    private lateinit var navController: NavHostController
    private lateinit var navigation: TabletDetailNavigation

    @Test fun `only the Explore page itself turns a repeat tap into a search request`() {
        assertTrue(shouldRequestExploreSearch("explore", "explore", ExploreTabRoutePattern, revealedPrimary = false))
        assertFalse(shouldRequestExploreSearch("explore", "explore", SHOW_ROUTE, revealedPrimary = false))
        assertFalse(shouldRequestExploreSearch("explore", "explore", ExploreTabRoutePattern, revealedPrimary = true))
        assertFalse(shouldRequestExploreSearch("explore", "home", "home", revealedPrimary = false))
        assertFalse(shouldRequestExploreSearch("home", "home", "home", revealedPrimary = false))
        assertFalse(shouldRequestExploreSearch("library", "explore", ExploreTabRoutePattern, revealedPrimary = false))
    }

    @Test fun `a link to a tab's page switches tabs, so each tab still shows its own page`() {
        render()
        // From Home: the tab tapped after the link shows its own page, however often it is tapped.
        link("explore?category=history")
        assertEquals(listOf("home", ExploreTabRoutePattern), stackRoutes())
        repeat(2) { tapTab("home") }
        assertEquals(listOf("home"), stackRoutes())
        // From Library: Library keeps its page, through Home and back.
        tapTab("library")
        link("explore")
        assertOnExplore(searchRequested = null)
        tapTab("library")
        assertEquals("library", navController.currentDestination?.route)
        tapTab("home")
        tapTab("library")
        assertEquals(listOf("home", "library"), stackRoutes())
        // A link home leaves Library as it was, and a link to the tab already showing stacks nothing on it.
        link("home")
        assertEquals(listOf("home"), stackRoutes())
        link("home")
        tapTab("library")
        link("library")
        assertEquals(listOf("home", "library"), stackRoutes())
        // Other screens still open over the tab showing.
        link("podcast/1")
        assertEquals(listOf("home", "library", SHOW_ROUTE), stackRoutes())
        // A page inside another tab opens on that tab, over the pages it kept, in either link form. The tab
        // tapped afterwards shows its own pages, and the linked tab still holds the page.
        tapTab("home")
        link("boxlore://library/subscriptions?tab=1")
        assertEquals(listOf("home", "library", SHOW_ROUTE, SUBSCRIPTIONS_ROUTE), stackRoutes())
        assertEquals(1, navController.currentBackStackEntry?.arguments?.getInt("tab"))
        tapTab("home")
        assertEquals(listOf("home"), stackRoutes())
        tapTab("library")
        assertEquals(listOf("home", "library", SHOW_ROUTE, SUBSCRIPTIONS_ROUTE), stackRoutes())
        link("learn/history")
        assertEquals(listOf("home", "learn", "learn/history"), stackRoutes())
        tapTab("library")
        assertEquals(listOf("home", "library", SHOW_ROUTE, SUBSCRIPTIONS_ROUTE), stackRoutes())
        tapTab("learn")
        assertEquals(listOf("home", "learn", "learn/history"), stackRoutes())
        // A page of the tab showing opens over the screen showing.
        link("learn")
        link("learn/history")
        assertEquals(listOf("home", "learn", "learn/history"), stackRoutes())
    }

    @Test fun `repeat tap on the Explore page requests search and stays on it`() {
        render()
        tap("explore", activeTab = "home")
        assertOnExplore(searchRequested = null)
        tap("explore", activeTab = "explore")
        assertOnExplore(searchRequested = true)
        assertEquals(listOf("home", ExploreTabRoutePattern), stackRoutes())
    }

    @Test fun `tap from a page opened in Explore only returns to Explore`() {
        render()
        tap("explore", activeTab = "home")
        composeRule.runOnUiThread { navController.navigate("podcast/123") }
        composeRule.waitForIdle()
        tap("explore", activeTab = "explore")
        assertOnExplore(searchRequested = null)
        tap("explore", activeTab = "explore")
        assertOnExplore(searchRequested = true)
    }

    @Test fun `tap that only closes a covering tablet detail does not open search`() {
        render()
        tap("explore", activeTab = "home")
        tap("explore", activeTab = "explore", revealedPrimary = true)
        assertOnExplore(searchRequested = null)
    }

    private fun tap(route: String, activeTab: String, revealedPrimary: Boolean = false) {
        composeRule.runOnUiThread { navController.selectBottomNavTab(route, activeTab, revealedPrimary) }
        composeRule.waitForIdle()
    }

    /** A tap on the bottom bar or rail, with the tab the shell highlights as the active one. */
    private fun tapTab(route: String) = tap(route, resolveBottomNavTab(navController.currentDestination?.route, snapshotNavBackStack(navController)))

    private fun link(route: String) {
        composeRule.runOnUiThread { assertTrue(route, openAppLink(route, LinkOrigin.Trusted, tabletLinkTargets({ navigation }, { false }, {}))) }
        composeRule.waitForIdle()
    }

    private fun assertOnExplore(searchRequested: Boolean?) {
        assertEquals(ExploreTabRoutePattern, navController.currentDestination?.route)
        val requested = navController.currentBackStackEntry?.savedStateHandle?.get<Boolean>(ExploreSearchRequestKey)
        if (searchRequested == null) assertNull(requested) else assertEquals(searchRequested, requested)
    }

    private fun stackRoutes(): List<String?> = snapshotNavBackStack(navController).mapNotNull { it.destination.route }

    private fun render() {
        composeRule.setContent {
            navController = rememberNavController()
            navigation = rememberTabletDetailNavigation(navController)
            NavHost(navController, startDestination = "home") {
                composable("home") {}
                composable(
                    ExploreTabRoutePattern,
                    arguments = listOf("category", "entryPoint", "tab").map { name ->
                        navArgument(name) {
                            nullable = true
                            defaultValue = null
                        }
                    },
                ) {}
                composable(SHOW_ROUTE) {}
                composable("library") {}
                composable(
                    SUBSCRIPTIONS_ROUTE,
                    arguments = listOf(
                        navArgument("tab") {
                            type = NavType.IntType
                            defaultValue = -1
                        },
                    ),
                    deepLinks = listOf(navDeepLink { uriPattern = "boxlore://library/subscriptions?tab={tab}" }),
                ) {}
                composable("learn") {}
                composable("learn/history") {}
            }
        }
        composeRule.waitForIdle()
    }

    private companion object {
        const val SHOW_ROUTE = "podcast/{podcastId}"
        const val SUBSCRIPTIONS_ROUTE = "library/subscriptions?tab={tab}"
    }
}
