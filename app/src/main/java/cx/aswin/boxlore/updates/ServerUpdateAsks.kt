package cx.aswin.boxlore.updates

import android.content.Context
import androidx.core.content.edit
import cx.aswin.boxlore.BuildConfig
import cx.aswin.boxlore.core.analytics.AppUpdateAskAnalyticsTracks
import cx.aswin.boxlore.core.network.AppUpdateAsk
import cx.aswin.boxlore.core.prefs.UserPreferencesRepository.Announcement
import cx.aswin.boxlore.fcm.isReleaseAnnouncement
import cx.aswin.boxlore.fcm.shouldSuppressAnnouncement
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** What the app shows for boxlore's server asking for a newer version ([ServerUpdateAsks]). */
sealed interface UpdateAskScreen {
    data object None : UpdateAskScreen

    /** A calm prompt the listener can put off; [until] is the day to update by, when the server named one. */
    data class Prompt(val until: LocalDate?) : UpdateAskScreen

    /** The page that stays until boxlore is updated, or until the listener continues without updating. */
    data object Required : UpdateAskScreen
}

/**
 * When the update prompt last showed, so it shows at most once a day for each version, and the
 * session in which a message about a newer release was up ([heldSession]), so the prompt waits for
 * the next one. Both outlive the process, as a restored screen keeps its session.
 */
internal interface UpdateAskStore {
    var promptedDay: Long
    var promptedVersion: Long
    var heldSession: String?
}

internal class MemoryUpdateAskStore : UpdateAskStore {
    override var promptedDay = -1L
    override var promptedVersion = -1L
    override var heldSession: String? = null
}

/**
 * The server's update ask turned into what the app shows (application-scoped, so it survives
 * Activity recreation and window changes). It fails open:
 * - the page shows only once the server said `required` in this process ([ask] starts at none in
 *   every launch and never comes from a cache), only while online, and closes for the rest of the
 *   process when the listener continues without updating. While it is up, messages and polls wait
 *   ([messagesWait]);
 * - the prompt shows at most once a day for each version: [promptShown] records it when it is on
 *   screen, and it stays until the listener answers it. Sessions are the ones messages count
 *   ([inSession]); after a message about a newer release ([releaseMessageUp]) the prompt waits for
 *   the next one, so the two never ask back to back.
 *
 * Each showing and each choice is sent once as `app_update_ask_action` ([track]); a choice on the page
 * carries what the updater had found then ([askOffer]).
 */
class ServerUpdateAsks internal constructor(
    ask: StateFlow<AppUpdateAsk>,
    online: StateFlow<Boolean>,
    private val store: UpdateAskStore,
    private val versionCode: Long,
    private val today: () -> LocalDate,
    scope: CoroutineScope,
    private val track: (kind: String, action: String, offer: String?) -> Unit = AppUpdateAskAnalyticsTracks::trackAppUpdateAskAction,
) {
    private val promptOpen = MutableStateFlow(false)
    private val continued = MutableStateFlow(false)

    // The session as messages count it; until the screen names it, the prompt waits.
    @Volatile private var session: String? = null
    private var pageSent = false

    // Bumped when the prompt's record, the session or the hold changes, or the app comes to the foreground, so a new day is seen.
    private val recheck = MutableStateFlow(0)

    val screen: StateFlow<UpdateAskScreen> = combine(ask, online, promptOpen, continued, recheck) { ask, online, open, continued, _ ->
        updateAskScreen(ask, online = online, continued = continued, promptOpen = open, promptDue = promptDue(), promptHeld = promptHeld(), today = today())
    }.stateIn(scope, SharingStarted.Eagerly, UpdateAskScreen.None)

    /** True while the update page is up (or the updater above it): messages and polls wait, so the page always wins. */
    val messagesWait: StateFlow<Boolean> = screen.map { it == UpdateAskScreen.Required }.stateIn(scope, SharingStarted.Eagerly, false)

    private fun promptDue(): Boolean = store.promptedVersion != versionCode || store.promptedDay != today().toEpochDay()

    private fun promptHeld(): Boolean = session.let { it == null || it == store.heldSession }

    /** The prompt is on screen: it counts as today's and stays until it is answered. Sent once per showing. */
    fun promptShown() {
        store.promptedDay = today().toEpochDay()
        store.promptedVersion = versionCode
        if (!promptOpen.value) track(KIND_SOFT, "shown", null)
        promptOpen.value = true
        recheck.value++
    }

    /** The prompt's update button: the prompt closes and the updater takes over. */
    fun promptUpdate() = closePrompt("update")

    /** Not now, Back or a tap outside the prompt: put off until it is due again. */
    fun promptNotNow() = closePrompt("not_now")

    private fun closePrompt(action: String) {
        if (promptOpen.value) track(KIND_SOFT, action, null)
        promptOpen.value = false
        recheck.value++
    }

    /** The page is on screen. Sent once per process, however often the updater covers it or the window changes. */
    fun pageShown() {
        if (pageSent) return
        pageSent = true
        track(KIND_REQUIRED, "shown", null)
    }

    /** The page's update button, with the [check] it showed; the updater opens above it. */
    fun pageUpdate(check: UpdateCheckState) = track(KIND_REQUIRED, "update", check.askOffer())

    /** The page's Check for updates, when the last [check] found nothing to install. */
    fun pageCheck(check: UpdateCheckState) = track(KIND_REQUIRED, "check", check.askOffer())

    /** Closes the page for the rest of this process, with the [check] it showed; followed shows and downloads keep playing. */
    fun continueWithoutUpdating(check: UpdateCheckState) {
        if (!continued.value) track(KIND_REQUIRED, "continue", check.askOffer())
        continued.value = true
    }

    /**
     * The screen's session, as messages count it: kept through window changes, a recreated screen and
     * a restored process; a new one is where a prompt held after a release message may show again.
     */
    fun inSession(session: String) {
        if (this.session == session) return
        this.session = session
        recheck.value++
    }

    /**
     * A message about a newer release is up in [session]: it already asks for the update, so the
     * prompt waits for the next session instead of following it (and closes if it was open behind it).
     */
    fun releaseMessageUp(session: String) {
        if (store.heldSession == session) return
        store.heldSession = session
        promptOpen.value = false
        recheck.value++
    }

    /** The app came to the foreground: a prompt put off yesterday may show again today. */
    fun foreground() {
        recheck.value++
    }

    private companion object {
        const val KIND_SOFT = "soft"
        const val KIND_REQUIRED = "required"
    }
}

/** The pure rule behind [ServerUpdateAsks.screen]. */
@Suppress("LongParameterList") // One input per rule.
internal fun updateAskScreen(
    ask: AppUpdateAsk,
    online: Boolean,
    continued: Boolean,
    promptOpen: Boolean,
    promptDue: Boolean,
    promptHeld: Boolean,
    today: LocalDate,
): UpdateAskScreen = when {
    ask is AppUpdateAsk.Required -> if (online && !continued) UpdateAskScreen.Required else UpdateAskScreen.None
    // The day to update by is named through that day; a day gone is no deadline to name.
    ask is AppUpdateAsk.Soft && !promptHeld && (promptOpen || promptDue) -> UpdateAskScreen.Prompt(ask.until?.takeUnless { it.isBefore(today) })
    else -> UpdateAskScreen.None
}

/**
 * The updater finished a check and found nothing this device can install: the server asked too early
 * for this store ([UpdateCheckStatus.CURRENT]), or the update can't be installed here
 * ([UpdateCheckStatus.INCOMPATIBLE]: it needs a newer Android, or Google Play won't install it right
 * now). The page then says so instead of offering an update.
 */
internal fun UpdateCheckState.noUpdateToInstall(): Boolean = offer == null && (status == UpdateCheckStatus.CURRENT || status == UpdateCheckStatus.INCOMPATIBLE)

/**
 * What the updater had found, as `app_update_ask_action` names it: `available` (an update to install),
 * `current` and `incompatible` ([noUpdateToInstall]), `failed`, or `checking` while no answer is in.
 */
internal fun UpdateCheckState.askOffer(): String = when {
    offer != null || status == UpdateCheckStatus.AVAILABLE -> "available"
    status == UpdateCheckStatus.CURRENT -> "current"
    status == UpdateCheckStatus.INCOMPATIBLE -> "incompatible"
    status == UpdateCheckStatus.FAILED -> "failed"
    else -> "checking"
}

/**
 * A message about a release that this install shows ([shouldSuppressAnnouncement] lets it through):
 * an update ask of its own, so the prompt doesn't follow it ([ServerUpdateAsks.releaseMessageUp]).
 */
internal fun showsReleaseMessage(context: Context, announcement: Announcement): Boolean = isReleaseAnnouncement(announcement) && !context.shouldSuppressAnnouncement(announcement)

internal fun createServerUpdateAsks(context: Context, ask: StateFlow<AppUpdateAsk>, online: StateFlow<Boolean>, scope: CoroutineScope): ServerUpdateAsks =
    ServerUpdateAsks(ask, online, AndroidUpdateAskStore(context), BuildConfig.VERSION_CODE.toLong(), LocalDate::now, scope)

/** Kept beside the updater's own session, which backups already leave out. */
private class AndroidUpdateAskStore(context: Context) : UpdateAskStore {
    private val prefs = context.getSharedPreferences(if (BuildConfig.BOXLORE_ISOLATED_TESTS) "boxlore_test_update_session" else "boxlore_update_session", Context.MODE_PRIVATE)
    override var promptedDay: Long
        get() = prefs.getLong("server_ask_day", -1L)
        set(value) {
            prefs.edit { putLong("server_ask_day", value) }
        }
    override var promptedVersion: Long
        get() = prefs.getLong("server_ask_version", -1L)
        set(value) {
            prefs.edit { putLong("server_ask_version", value) }
        }
    override var heldSession: String?
        get() = prefs.getString("server_ask_held_session", null)
        set(value) {
            prefs.edit { putString("server_ask_held_session", value) }
        }
}
