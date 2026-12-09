package cx.aswin.boxlore.ui.announcement

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import cx.aswin.boxlore.core.prefs.AnnouncementQueue
import cx.aswin.boxlore.core.prefs.UserPreferencesRepository
import cx.aswin.boxlore.core.prefs.UserPreferencesRepository.Announcement
import cx.aswin.boxlore.fcm.shouldDismissAnnouncementForAction
import java.util.UUID
import kotlinx.coroutines.launch

/** Where the card's views and endings are kept: [UserPreferencesRepository] in the app. */
internal interface InAppMessageStore {
    /** Counts a view in [session]; false when that session already counted it. */
    suspend fun recordView(announcement: Announcement, session: String): Boolean

    /** The listener dismissed [announcement] or acted on it. */
    suspend fun finish(announcement: Announcement)
}

internal fun UserPreferencesRepository.inAppMessageStore(): InAppMessageStore = object : InAppMessageStore {
    override suspend fun recordView(announcement: Announcement, session: String) = recordAnnouncementView(announcement, session)

    override suspend fun finish(announcement: Announcement) = finishAnnouncement(announcement)
}

/**
 * One session of boxlore's screen, the unit a message's show limit counts: kept through window
 * changes and a recreated screen (saved state), new on a fresh launch.
 */
@Composable
internal fun rememberAnnouncementSession(): String = rememberSaveable { UUID.randomUUID().toString() }

/**
 * The waiting message whose card is up ([AnnouncementQueue.next]), or null while [queue] loads or
 * nothing is eligible. The one on screen stays up while it is eligible, so a window change, a fold
 * or a recreated screen never swaps it for another message that became eligible meanwhile; the
 * choice is saved with the screen. View counts are left out of what is returned, so counting a view
 * doesn't hand the card a changed message.
 */
@Composable
internal fun rememberUpAnnouncement(queue: List<Announcement>?, session: String, nowMs: () -> Long = System::currentTimeMillis): Announcement? {
    var pinned by rememberSaveable { mutableStateOf<String?>(null) }
    val up = remember(queue, session) {
        queue?.let { AnnouncementQueue.next(it, pinned, nowMs(), session) }?.let { announcement ->
            announcement.copy(schedule = announcement.schedule?.copy(shows = 0, lastShownSession = null))
        }
    }
    val upKey = up?.let(AnnouncementQueue::key)
    LaunchedEffect(upKey, queue == null) {
        if (queue != null) pinned = upKey
    }
    return up
}

/**
 * Shows [announcement]'s card for [session]: its first view in the session is counted, and
 * dismissing it, or a button that ends it ([shouldDismissAnnouncementForAction]), finishes it. A
 * message the release rules no longer allow ([isSuppressed]) is finished without showing.
 */
@Composable
internal fun InAppMessageHost(
    announcement: Announcement,
    session: String,
    store: InAppMessageStore,
    isSuppressed: (Announcement) -> Boolean,
    onOpen: (announcement: Announcement, route: String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val suppressed = remember(announcement) { isSuppressed(announcement) }
    if (suppressed) {
        LaunchedEffect(AnnouncementQueue.key(announcement)) { store.finish(announcement) }
        return
    }
    InAppAnnouncementDialog(
        announcement = announcement,
        onDismiss = { scope.launch { store.finish(announcement) } },
        onAction = { route ->
            if (shouldDismissAnnouncementForAction(announcement, route)) scope.launch { store.finish(announcement) }
            onOpen(announcement, route)
        },
        recordView = { store.recordView(announcement, session) },
    )
}
