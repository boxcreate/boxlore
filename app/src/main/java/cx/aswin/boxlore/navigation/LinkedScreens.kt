package cx.aswin.boxlore.navigation

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** The route Echo, boxlore's onboarding conversation, runs on. */
internal const val ECHO_ROUTE = "onboarding"

/** How long a player link waits on a cold start for the last session to come back. */
internal const val PLAYER_LINK_RESTORE_WAIT_MILLIS = 3_000L

/** A screen a link opens through app state instead of a route: the full player or Echo. */
internal class LinkedScreen(
    /** Whether [open] would open the screen now; a card shows its button only then. */
    val canOpen: () -> Boolean,
    /** Opens the screen; false when it can't open now. */
    val open: () -> Boolean,
    /**
     * Opens the screen as [open] does and tells `settled` once whether it opened. A screen that waits
     * before it opens ([playerLinkTarget] on a cold start) tells it later than [open] returns.
     */
    val openThen: (settled: (Boolean) -> Unit) -> Boolean = { settled -> open().also(settled) },
) {
    companion object {
        /** A screen this host can't open from a link. */
        val Unavailable = LinkedScreen(canOpen = { false }, open = { false })
    }
}

/** What a player link reads from the app root, each time it is used. */
internal class PlayerLinkState(
    /** Whether an episode is loaded in the player now. */
    val hasEpisode: () -> Boolean,
    /** Whether a player is on screen to act on a request now; false while a page such as Account hides it. */
    val playerShown: () -> Boolean,
    /** Completes once the launch's attempt to bring back the last session has finished, found or not. */
    val sessionRestored: Deferred<Unit>,
    /** Asks the phone or tablet player to open once. */
    val requestOpen: () -> Unit,
) {
    /** Whether a request made now would open the player at once. */
    fun canOpenNow(): Boolean = hasEpisode() && playerShown()
}

/**
 * The full player from a link. With an episode loaded and a player on screen it opens now; while a page
 * hides the player, it doesn't open. On a cold start the last session is still coming back, so the link
 * waits for that, at most [timeoutMillis], and opens only if an episode then loaded and a player shows.
 * It never leaves a request behind for a later episode or page change to set off.
 */
internal fun playerLinkTarget(
    state: () -> PlayerLinkState,
    scope: CoroutineScope,
    timeoutMillis: Long = PLAYER_LINK_RESTORE_WAIT_MILLIS,
) = LinkedScreen(
    canOpen = { state().canOpenNow() },
    open = { openPlayerFromLink(state, scope, timeoutMillis) {} },
    openThen = { settled -> openPlayerFromLink(state, scope, timeoutMillis, settled) },
)

/** [playerLinkTarget]'s open: true while it waits for the last session, and [settled] hears the outcome. */
private fun openPlayerFromLink(
    state: () -> PlayerLinkState,
    scope: CoroutineScope,
    timeoutMillis: Long,
    settled: (Boolean) -> Unit,
): Boolean {
    val player = state()
    if (player.hasEpisode() || player.sessionRestored.isCompleted) {
        val opens = player.canOpenNow()
        if (opens) player.requestOpen()
        settled(opens)
        return opens
    }
    scope.launch {
        var opened = false
        try {
            withTimeoutOrNull(timeoutMillis) { player.sessionRestored.await() }
            state().takeIf { it.canOpenNow() }?.let {
                it.requestOpen()
                opened = true
            }
        } finally {
            settled(opened)
        }
    }
    return true
}

/**
 * Echo from a link: only once onboarding is done, and never while Echo is showing, since starting it
 * again would wipe the conversation in progress. [start] resets Echo for a fresh conversation and
 * [navigate] opens its route, as Home's Echo banner does.
 */
internal fun echoLinkTarget(
    onboardingCompleted: () -> Boolean,
    currentRoute: () -> String?,
    start: () -> Unit,
    navigate: (String) -> Unit,
): LinkedScreen {
    val canOpen = { canStartEchoFromLink(onboardingCompleted(), currentRoute()) }
    return LinkedScreen(
        canOpen = canOpen,
        open = {
            canOpen().also { allowed ->
                if (allowed) {
                    start()
                    navigate(ECHO_ROUTE)
                }
            }
        },
    )
}

/** Whether a link may start Echo: after onboarding, and not while Echo is the screen showing. */
internal fun canStartEchoFromLink(onboardingCompleted: Boolean, currentRoute: String?): Boolean =
    onboardingCompleted && currentRoute != ECHO_ROUTE
