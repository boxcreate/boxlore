package cx.aswin.boxlore.ui.announcement

import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleStartEffect
import cx.aswin.boxlore.core.prefs.AnnouncementQueue
import cx.aswin.boxlore.core.prefs.UserPreferencesRepository
import cx.aswin.boxlore.core.prefs.UserPreferencesRepository.Announcement
import java.io.IOException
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

/** How long boxlore must stay in the background for coming back to start a new session. */
internal const val ANNOUNCEMENT_SESSION_GAP_MS = 30L * 60 * 1000

/**
 * One session of boxlore's screen, the unit a message's show limit counts: kept through window
 * changes and a recreated screen (saved state); new on a fresh launch and when boxlore comes back
 * after [ANNOUNCEMENT_SESSION_GAP_MS] or more in the background.
 */
@Composable
internal fun rememberAnnouncementSession(nowMs: () -> Long = System::currentTimeMillis): String {
    var session by rememberSaveable { mutableStateOf(UUID.randomUUID().toString()) }
    var stoppedAtMs by rememberSaveable { mutableStateOf<Long?>(null) }
    val now by rememberUpdatedState(nowMs)
    LifecycleStartEffect(Unit) {
        val stoppedAt = stoppedAtMs
        if (stoppedAt != null && now() - stoppedAt >= ANNOUNCEMENT_SESSION_GAP_MS) session = UUID.randomUUID().toString()
        stoppedAtMs = null
        onStopOrDispose { stoppedAtMs = now() }
    }
    return session
}

/**
 * Runs a write to the stored messages. A storage failure is logged and gives [fallback] instead of
 * crashing the screen: a view still counts as new, so `viewed` is sent once for the card on screen.
 */
internal suspend fun <T> announcementWrite(fallback: T, write: suspend () -> T): T = try {
    write()
} catch (e: IOException) {
    Log.w("Announcement", "Couldn't save the in-app message state", e)
    fallback
}

/**
 * Whether a screen's own prompts (Home's survey and review prompt) should wait for a message or poll
 * sheet: while [queue] is still loading, since a recreated screen's card comes back only once it has,
 * and while the card [up] is on screen.
 */
internal fun messageSheetMayBeUp(queue: List<Announcement>?, up: Announcement?): Boolean = queue == null || up != null

/**
 * The waiting message whose card is up ([AnnouncementQueue.next]), or null while [queue] loads, while
 * the next card is [held] back for something else on screen (the card already up stays), or when
 * nothing is eligible. The one on screen stays up while it is eligible, so a window change, a fold or
 * a recreated screen never swaps it for another message that became eligible meanwhile; the choice is
 * saved with the screen. When it is finished, the next eligible one comes up straight away, a message
 * that [goesFirst] ahead of older ones. Dates are checked when the queue or session changes and each time boxlore comes back
 * to the foreground. View counts are left out of what is returned, so counting a view doesn't hand
 * the card a changed message.
 */
@Composable
internal fun rememberUpAnnouncement(
    queue: List<Announcement>?,
    session: String,
    held: Boolean = false,
    goesFirst: (Announcement) -> Boolean = { false },
    nowMs: () -> Long = System::currentTimeMillis,
): Announcement? {
    var pinned by rememberSaveable { mutableStateOf<String?>(null) }
    var foregroundCount by remember { mutableIntStateOf(0) }
    LifecycleStartEffect(Unit) {
        foregroundCount++
        onStopOrDispose {}
    }
    val up = remember(queue, session, foregroundCount, held) {
        queue?.let { AnnouncementQueue.next(it, pinned, nowMs(), session, goesFirst) }
            // A hold never takes down the card on screen; it only keeps the next one back.
            ?.takeUnless { held && AnnouncementQueue.key(it) != pinned }
            ?.let { announcement -> announcement.copy(schedule = announcement.schedule?.copy(shows = 0, lastShownSession = null)) }
    }
    val upKey = up?.let(AnnouncementQueue::key)
    LaunchedEffect(upKey, queue == null) {
        if (queue != null) pinned = upKey
    }
    return up
}

/**
 * Shows [announcement]'s card for [session]: its first view in the session is counted once the card
 * is up with its buttons ([linksReady]), and dismissing it, or a button [onAction] says ends it,
 * finishes it. [onAction] opens a button's link and returns true when the card should then close
 * ([openAnnouncementAction]), so a button that opened nothing leaves the card up. [canOpen] and
 * [canOpenKey] pick the buttons as in [InAppAnnouncementDialog]. A message the release rules no
 * longer allow ([isSuppressed]) is finished without showing. [onActionEnded] hears that a button
 * opened something and ended the card, so the next card can wait instead of covering it.
 */
@Suppress("LongParameterList", "kotlin:S107") // The message, its session and store, plus the dialog's link checks.
@Composable
internal fun InAppMessageHost(
    announcement: Announcement,
    session: String,
    store: InAppMessageStore,
    isSuppressed: (Announcement) -> Boolean,
    onAction: (announcement: Announcement, route: String) -> Boolean,
    canOpen: (route: String) -> Boolean,
    canOpenKey: Any? = null,
    linksReady: Boolean = true,
    onActionEnded: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val suppressed = remember(announcement) { isSuppressed(announcement) }
    if (suppressed) {
        LaunchedEffect(AnnouncementQueue.key(announcement)) { announcementWrite(Unit) { store.finish(announcement) } }
        return
    }
    InAppAnnouncementDialog(
        announcement = announcement,
        onDismiss = { scope.launch { announcementWrite(Unit) { store.finish(announcement) } } },
        onAction = { route ->
            if (onAction(announcement, route)) {
                onActionEnded()
                scope.launch { announcementWrite(Unit) { store.finish(announcement) } }
            }
        },
        canOpen = canOpen,
        canOpenKey = canOpenKey,
        linksReady = linksReady,
        recordView = { announcementWrite(true) { store.recordView(announcement, session) } },
        viewSession = session,
    )
}
