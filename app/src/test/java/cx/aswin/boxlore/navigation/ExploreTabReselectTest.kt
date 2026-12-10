package cx.aswin.boxlore.navigation

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.SavedStateHandle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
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

    @Test fun `only the Explore page itself turns a repeat tap into a search request`() {
        assertTrue(shouldRequestExploreSearch("explore", "explore", ExploreTabRoutePattern, revealedPrimary = false))
        assertFalse(shouldRequestExploreSearch("explore", "explore", SHOW_ROUTE, revealedPrimary = false))
        assertFalse(shouldRequestExploreSearch("explore", "explore", ExploreTabRoutePattern, revealedPrimary = true))
        assertFalse(shouldRequestExploreSearch("explore", "home", "home", revealedPrimary = false))
        assertFalse(shouldRequestExploreSearch("home", "home", "home", revealedPrimary = false))
        assertFalse(shouldRequestExploreSearch("library", "explore", ExploreTabRoutePattern, revealedPrimary = false))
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

    @Test fun `a link's search opens Explore with the decoded query and stays the reselect target`() {
        assertEquals(ExploreTabRoutePattern, bottomNavTabRoutePattern("explore"))
        render()
        composeRule.runOnUiThread { navController.navigate("explore?query=history%20of%20rome") }
        composeRule.waitForIdle()
        assertEquals(ExploreTabRoutePattern, navController.currentDestination?.route)
        assertEquals("history of rome", navController.currentBackStackEntry?.arguments?.getString("query"))
    }

    @Test fun `a link's search is typed in once per Explore page, never again after recreation`() {
        val handle = SavedStateHandle()
        val typed = mutableListOf<String>()
        applyExploreLinkQuery(handle, "  history  ", typed::add)
        assertEquals(listOf("history"), typed)
        assertEquals(true, handle.get<Boolean>(ExploreSearchRequestKey))
        // Rotation, a resize or process death keeps the page's saved state, mark included.
        handle[ExploreSearchRequestKey] = false
        val restored = SavedStateHandle(handle.keys().associateWith { handle.get<Any>(it) })
        applyExploreLinkQuery(restored, "  history  ", typed::add)
        assertEquals(listOf("history"), typed)
        assertEquals(false, restored.get<Boolean>(ExploreSearchRequestKey))

        listOf(null, "", "   ", "\n\t").forEach { blank ->
            val fresh = SavedStateHandle()
            applyExploreLinkQuery(fresh, blank, typed::add)
            assertNull(fresh.get<Boolean>(ExploreSearchRequestKey))
        }
        assertEquals(listOf("history"), typed)
        assertEquals("a b", exploreLinkQueryToApply("a\u0000\nb", alreadyApplied = false))
        // Bidi overrides, zero-width marks and lone surrogate halves never reach the search field.
        assertEquals("history", exploreLinkQueryToApply("\u202Ehis\u200Bto\uD800ry\uFEFF", alreadyApplied = false))
        assertEquals(EXPLORE_LINK_QUERY_MAX_LENGTH, exploreLinkQueryToApply("x".repeat(500), alreadyApplied = false)?.length)
        // The cut never splits an emoji in two.
        assertEquals("x".repeat(99), exploreLinkQueryToApply("x".repeat(99) + "\uD83C\uDF99" + "x", alreadyApplied = false))
        assertEquals("x".repeat(98) + "🎙", exploreLinkQueryToApply("x".repeat(98) + "🎙" + "x", alreadyApplied = false))
        assertNull(exploreLinkQueryToApply("history", alreadyApplied = true))
    }

    private fun tap(route: String, activeTab: String, revealedPrimary: Boolean = false) {
        composeRule.runOnUiThread { navController.selectBottomNavTab(route, activeTab, revealedPrimary) }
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
            NavHost(navController, startDestination = "home") {
                composable("home") {}
                composable(
                    ExploreTabRoutePattern,
                    arguments = listOf("category", "entryPoint", "tab", "query").map { name ->
                        navArgument(name) {
                            nullable = true
                            defaultValue = null
                        }
                    },
                ) {}
                composable(SHOW_ROUTE) {}
            }
        }
        composeRule.waitForIdle()
    }

    private companion object {
        const val SHOW_ROUTE = "podcast/{podcastId}"
    }
}
