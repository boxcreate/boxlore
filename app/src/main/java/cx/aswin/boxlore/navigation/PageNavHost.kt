package cx.aswin.boxlore.navigation

import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.navigation.NamedNavArgument
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavDeepLink
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import cx.aswin.boxlore.core.designsystem.component.PageMove
import cx.aswin.boxlore.core.designsystem.component.PageSwipe
import cx.aswin.boxlore.core.designsystem.component.SlidingPage

/**
 * How the page at [from] gives way to the one at [to]. Tabs move side by side in the order of the bar. Anything
 * else opens from the right and goes back the way it came, whichever two pages they are. [fromStays] means
 * the page left is still beneath the new one, which a tab tap never does except from Home, the first tab.
 */
internal fun pageMove(from: PagePlace, to: PagePlace, goingBack: Boolean, fromStays: Boolean): PageMove {
    val order = BottomTabs.indexOf(to.tab).compareTo(BottomTabs.indexOf(from.tab))
    return when {
        goingBack -> if (from.isTab && to.isTab && to.tab == HOME_TAB) PageMove.PREVIOUS else PageMove.BACK
        fromStays && !(from.isTab && to.isTab && from.tab == HOME_TAB) -> PageMove.OPEN
        order > 0 -> PageMove.NEXT
        order < 0 -> PageMove.PREVIOUS
        else -> PageMove.OPEN
    }
}

/** A page's [tab], and whether it is that tab's own first page. */
internal data class PagePlace(val tab: String, val isTab: Boolean)

/** The bottom bar's tabs, left to right. */
internal val BottomTabs = listOf(HOME_TAB, "explore", "library", "learn")

private const val HOME_TAB = "home"

/** Which way the pages on screen are moving, by back stack entry. */
private class PageMoves(val navController: NavController) {
    private class Moving(val move: PageMove, val swipedFrom: String?)

    private val moving = mutableMapOf<String, Moving>()
    private val places = mutableMapOf<String, PagePlace>()

    /** Called for every change of page, just before its pages draw it. */
    fun start(from: NavBackStackEntry, to: NavBackStackEntry, goingBack: Boolean) {
        val stack = snapshotNavBackStack(navController)
        // A swipe previews Back while its page is still the current one; a button or tab removes the page first.
        val swiped = goingBack && stack.lastOrNull()?.id == from.id
        val move = pageMove(placeOf(from), placeOf(to), goingBack, fromStays = stack.any { it.id == from.id })
        val now = Moving(move, from.id.takeIf { swiped })
        moving[from.id] = now
        moving[to.id] = now
    }

    fun moveOf(entry: NavBackStackEntry): PageMove = moving[entry.id]?.move ?: PageMove.IN_PLACE

    fun swipeOf(entry: NavBackStackEntry, currentId: String?): PageSwipe {
        val from = moving[entry.id]?.swipedFrom ?: return PageSwipe.NONE
        return if (currentId == null || currentId == from) PageSwipe.HELD else PageSwipe.LET_GO
    }

    /** Kept while the page shows, as its tab can't be told from the back stack once it has left that. */
    fun placeOf(entry: NavBackStackEntry): PagePlace = places.getOrPut(entry.id) {
        val stack = snapshotNavBackStack(navController)
        val route = entry.destination.route
        val beneath = stack.take(stack.indexOfFirst { it.id == entry.id } + 1).ifEmpty { stack }
        PagePlace(resolveBottomNavTab(route, beneath), isTab = route != null && ownerBottomNavTab(route)?.let(::bottomNavTabRoutePattern) == route)
    }

    fun forget(entry: NavBackStackEntry) {
        moving.remove(entry.id)
        places.remove(entry.id)
    }
}

private val LocalPageMoves = staticCompositionLocalOf<PageMoves?> { null }

/** boxlore's NavHost: every page change is a [pageMove], and a back swipe moves the pages with the finger. Declare its destinations with [page]. */
@Composable
internal fun PageNavHost(navController: NavHostController, startDestination: String, modifier: Modifier = Modifier, builder: NavGraphBuilder.() -> Unit) {
    val moves = remember(navController) { PageMoves(navController) }
    // The pages draw their own slide; NavHost only keeps the one leaving until it ends.
    val enter: AnimatedContentTransitionScope<NavBackStackEntry>.(Boolean) -> EnterTransition = { goingBack ->
        moves.start(initialState, targetState, goingBack)
        EnterTransition.None
    }
    CompositionLocalProvider(LocalPageMoves provides moves) {
        NavHost(
            navController = navController,
            startDestination = startDestination,
            modifier = modifier,
            enterTransition = { enter(false) },
            exitTransition = { ExitTransition.KeepUntilTransitionsFinished },
            popEnterTransition = { enter(true) },
            popExitTransition = { ExitTransition.KeepUntilTransitionsFinished },
            builder = builder,
        )
    }
}

/** A [PageNavHost] destination: `composable`, sliding as every page does unless [opensInPlace] says it is there at once. */
internal fun NavGraphBuilder.page(
    route: String,
    arguments: List<NamedNavArgument> = emptyList(),
    deepLinks: List<NavDeepLink> = emptyList(),
    opensInPlace: (NavBackStackEntry) -> Boolean = { false },
    content: @Composable AnimatedContentScope.(NavBackStackEntry) -> Unit,
) {
    composable(route = route, arguments = arguments, deepLinks = deepLinks) { entry ->
        val moves = LocalPageMoves.current
        if (moves == null) {
            content(entry)
            return@composable
        }
        val current = moves.navController.currentBackStackEntryAsState().value
        DisposableEffect(entry.id) {
            moves.placeOf(entry)
            onDispose { moves.forget(entry) }
        }
        val move = moves.moveOf(entry).takeUnless { it == PageMove.OPEN && transition.targetState == EnterExitState.Visible && opensInPlace(entry) }
        SlidingPage(move ?: PageMove.IN_PLACE, moves.swipeOf(entry, current?.id)) { content(entry) }
    }
}
