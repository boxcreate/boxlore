package cx.aswin.boxlore.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.navigation.NavBackStackEntry
import cx.aswin.boxlore.feature.info.EpisodeInfoUiState

private const val LINK_REPEATS = "link_repeats"

/** Notes that a link arrived at this page: the first time it opened the page, after that it was tapped again. */
internal fun NavBackStackEntry.noteLinkArrived() {
    savedStateHandle[LINK_REPEATS] = savedStateHandle.get<Int>(LINK_REPEATS)?.plus(1) ?: 0
}

/** How often this page's link was tapped again while the page showed. */
@Composable
internal fun NavBackStackEntry.linkRepeats(): Int {
    // Null, not 0, until the link has arrived: a cold start's page can show before the link router runs.
    val repeats by remember(this) { savedStateHandle.getStateFlow<Int?>(LINK_REPEATS, null) }.collectAsState()
    return repeats ?: 0
}

/**
 * Calls [run] with the link's episode page once it has loaded, until it reports the link as done.
 * The page's [state] also changes with the player's position, so a link that ran again would keep
 * pulling the episode back to its time. [link] is what tells this link from the next one.
 */
@Composable
internal fun DeepLinkAutoplayEffect(state: EpisodeInfoUiState, vararg link: Any?, run: suspend (EpisodeInfoUiState.Success) -> Boolean) {
    var isDone by rememberSaveable(*link) { mutableStateOf(false) }
    LaunchedEffect(state, *link) {
        val success = state as? EpisodeInfoUiState.Success
        if (success != null && !isDone) isDone = run(success)
    }
}
