package cx.aswin.boxlore.servercards

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cx.aswin.boxlore.core.analytics.ServerCardAnalyticsTracks
import cx.aswin.boxlore.core.catalog.servercards.ServerCardsRepository
import cx.aswin.boxlore.core.designsystem.servercards.ServerCardHost
import cx.aswin.boxlore.core.model.ServerCard
import cx.aswin.boxlore.core.model.ServerCardPlace
import cx.aswin.boxlore.navigation.AppLinkTargets
import cx.aswin.boxlore.navigation.LinkOrigin
import cx.aswin.boxlore.navigation.openAppLink

/**
 * The [ServerCardHost] the app's root provides to every screen, phone and tablet alike: the cards
 * [repository] picks for each place, button links opened through the app's one link router
 * ([links], trusted like boxlore's own messages), hiding and Undo, and `feature_announcement_action`
 * reports. A new activity picks the cards again, as the app language may have changed.
 */
@Composable
internal fun rememberServerCardHost(repository: ServerCardsRepository, links: AppLinkTargets): ServerCardHost {
    val cards = remember(repository) { repository.cards }.collectAsStateWithLifecycle(initialValue = emptyMap())
    val currentLinks by rememberUpdatedState(links)
    val scope = rememberCoroutineScope()
    LaunchedEffect(repository) { repository.reselect() }
    return remember(repository, cards, scope) {
        ServerCardHost(
            cards = cards,
            onOpen = { card, place, button -> openCardButton(card, place, button, currentLinks) },
            onDismiss = { card, place ->
                repository.dismiss(card.id)
                ServerCardAnalyticsTracks.trackDismissed(card.id, card.rev, place.wire)
            },
            onRestore = { card, _ -> repository.restore(card.id) },
            onViewed = { card, place -> if (repository.claimView(card, place)) ServerCardAnalyticsTracks.trackViewed(card.id, card.rev, place.wire) },
            undoScope = scope,
        )
    }
}

/**
 * Opens button [button] of [card] through the link router ([open], which reports through its second
 * argument once the link has opened or not). The tap counts as acted on only when it opened, which for
 * a player link is after the last session is found.
 */
internal fun openCardButton(
    card: ServerCard,
    place: ServerCardPlace,
    button: Int,
    links: AppLinkTargets,
    open: (link: String, settled: (Boolean) -> Unit) -> Boolean = { link, settled -> openAppLink(link, LinkOrigin.Trusted, links, settled) },
): Boolean {
    val link = card.buttons.getOrNull(button)?.link ?: return false
    return open(link) { opened -> if (opened) ServerCardAnalyticsTracks.trackActed(card.id, card.rev, place.wire, button) }
}
