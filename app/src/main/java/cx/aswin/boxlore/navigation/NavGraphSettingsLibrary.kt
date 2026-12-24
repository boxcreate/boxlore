package cx.aswin.boxlore.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import cx.aswin.boxlore.core.prefs.LibraryShowOrder
import cx.aswin.boxlore.feature.settings.pages.PinnableShow
import cx.aswin.boxlore.feature.settings.pages.TopShowsControl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Library settings' order for the shows at the top of Library, with the pins Home shares, read live. */
@Composable
internal fun rememberTopShowsControl(w: NavGraphWiring): TopShowsControl {
    val order by w.userPrefs.libraryShowOrderStream.collectAsState(initial = LibraryShowOrder.DEFAULT)
    val pinnedIds by w.userPrefs.homePinnedPodcastIdsStream.collectAsState(initial = emptyList())
    val followed = remember(w.container) {
        w.container.subscriptionRepository.subscribedPodcasts
            .map { shows -> shows.map { PinnableShow(it.id, it.title, it.imageUrl) } }
            .distinctUntilChanged()
            .flowOn(Dispatchers.Default)
    }
    val shows by followed.collectAsState(initial = null)
    return TopShowsControl(
        order = order,
        onSetOrder = { w.scope.launch { w.userPrefs.setLibraryShowOrder(it) } },
        pinnedIds = pinnedIds,
        shows = shows,
        onTogglePin = { w.scope.launch { w.userPrefs.toggleHomePinnedPodcastId(it) } },
    )
}
