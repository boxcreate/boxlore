package cx.aswin.boxlore.ui.announcement

import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleStartEffect
import cx.aswin.boxlore.core.prefs.AnnouncementOutcome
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

    /** The listener left [announcement] as [outcome]: dismissed or acted on, or a poll answered or set aside. */
    suspend fun finish(announcement: Announcement, outcome: AnnouncementOutcome = AnnouncementOutcome.Finished)
}

internal fun UserPreferencesRepository.inAppMessageStore(): InAppMessageStore = object : InAppMessageStore {
    override suspend fun recordView(announcement: Announcement, session: String) = recordAnnouncementView(announcement, session)

    override suspend fun finish(announcement: Announcement, outcome: AnnouncementOutcome) = finishAnnouncement(announcement, outcome)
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
 * Ends [announcement] as [outcome]. An ending that can't be saved goes to [putAway], so the message
 * stays off screen for the rest of the session instead of holding up the next one.
 */
internal suspend fun InAppMessageStore.end(
    announcement: Announcement,
    outcome: AnnouncementOutcome = AnnouncementOutcome.Finished,
    putAway: (Announcement) -> Unit,
) {
    val saved = announcementWrite(false) {
        finish(announcement, outcome)
        true
    }
    if (!saved) putAway(announcement)
}

/** Keys of messages whose ending couldn't be saved in [session] ([end]): kept off screen until the next session. */
@Composable
internal fun rememberUnsavedEndings(session: String): MutableState<List<String>> = rememberSaveable(session) { mutableStateOf(emptyList()) }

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
 * that [goesFirst] ahead of older ones. Dates are checked when the queue or session changes and each
 * time boxlore comes back to the foreground. View counts are left out of what is returned, so counting
 * a view doesn't hand the card a changed message. Messages in [unsavedEndings] ([rememberUnsavedEndings])
 * are skipped.
 */
@Composable
internal fun rememberUpAnnouncement(
    queue: List<Announcement>?,
    session: String,
    unsavedEndings: List<String> = emptyList(),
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
    val up = remember(queue, session, foregroundCount, unsavedEndings, held) {
        queue?.filterNot { AnnouncementQueue.key(it) in unsavedEndings }?.let { AnnouncementQueue.next(it, pinned, nowMs(), session, goesFirst) }
            // A hold never takes down the card on screen; it only keeps the next one back.
            ?.takeUnless { held && AnnouncementQueue.key(it) != pinned }
            ?.let { announcement ->
                announcement.copy(schedule = announcement.schedule?.copy(shows = 0, lastShownSession = null, asideSession = null), slotAsideSession = null)
            }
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
 * longer allow ([isSuppressed]) is finished without showing. A poll draws its own sheet
 * ([PollMessageHost]); its answers are its buttons, so it needs no links. An ending that can't be
 * saved goes to [onUnsavedEnding]. [onActionEnded] hears that a button opened something and ended
 * the card, so the next card can wait instead of covering it.
 */
@Suppress("LongParameterList", "kotlin:S107") // The message, its session and store, an unsaved ending, plus the dialog's link checks.
@Composable
internal fun InAppMessageHost(
    announcement: Announcement,
    session: String,
    store: InAppMessageStore,
    isSuppressed: (Announcement) -> Boolean,
    onUnsavedEnding: (Announcement) -> Unit,
    onAction: (announcement: Announcement, route: String) -> Boolean,
    canOpen: (route: String) -> Boolean,
    canOpenKey: Any? = null,
    linksReady: Boolean = true,
    onActionEnded: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val suppressed = remember(announcement) { isSuppressed(announcement) }
    if (suppressed) {
        LaunchedEffect(AnnouncementQueue.key(announcement)) { store.end(announcement, putAway = onUnsavedEnding) }
        return
    }
    announcement.poll?.let { poll ->
        PollMessageHost(announcement, poll, session, store, onUnsavedEnding)
        return
    }
    InAppAnnouncementDialog(
        announcement = announcement,
        onDismiss = { scope.launch { store.end(announcement, putAway = onUnsavedEnding) } },
        // Not now on a message means what it means on a poll: back in a later session while it has shows
        // left. The slot's message has no show limit, so it always comes back.
        onSetAside = { scope.launch { store.end(announcement, AnnouncementOutcome.SetAside(session), onUnsavedEnding) } },
        onAction = { route ->
            if (onAction(announcement, route)) {
                onActionEnded()
                scope.launch { store.end(announcement, putAway = onUnsavedEnding) }
            }
        },
        canOpen = canOpen,
        canOpenKey = canOpenKey,
        linksReady = linksReady,
        recordView = { announcementWrite(true) { store.recordView(announcement, session) } },
        viewSession = session,
    )
}
