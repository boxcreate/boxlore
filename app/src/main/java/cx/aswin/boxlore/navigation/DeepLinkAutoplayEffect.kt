package cx.aswin.boxlore.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import cx.aswin.boxlore.feature.info.EpisodeInfoUiState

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
