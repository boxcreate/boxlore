package cx.aswin.boxlore.updates

import android.content.Context
import androidx.core.content.edit
import cx.aswin.boxlore.BuildConfig
import cx.aswin.boxlore.core.network.AppUpdateAsk
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/** What the app shows for boxlore's server asking for a newer version ([ServerUpdateAsks]). */
sealed interface UpdateAskScreen {
    data object None : UpdateAskScreen

    /** A calm prompt the listener can put off; [until] is the day the server named, when it named one. */
    data class Prompt(val until: LocalDate?) : UpdateAskScreen

    /** The page that stays until boxlore is updated, or until the listener keeps listening to downloads. */
    data object Required : UpdateAskScreen
}

/** When the update prompt last showed, so it shows at most once a day for each version. */
internal interface UpdateAskStore {
    var promptedDay: Long
    var promptedVersion: Long
}

internal class MemoryUpdateAskStore : UpdateAskStore {
    override var promptedDay = -1L
    override var promptedVersion = -1L
}

/**
 * The server's update ask turned into what the app shows (application-scoped, so it survives
 * Activity recreation and window changes). It fails open:
 * - the page shows only once the server said `required` in this process ([ask] starts at none in
 *   every launch and never comes from a cache), only while online, and closes for the rest of the
 *   process when the listener keeps listening to downloads;
 * - the prompt shows at most once a day for each version: [promptShown] records it when it is on
 *   screen, and it stays until [closePrompt].
 */
class ServerUpdateAsks internal constructor(
    ask: StateFlow<AppUpdateAsk>,
    online: StateFlow<Boolean>,
    private val store: UpdateAskStore,
    private val versionCode: Long,
    private val today: () -> LocalDate,
    scope: CoroutineScope,
) {
    private val promptOpen = MutableStateFlow(false)
    private val keptListening = MutableStateFlow(false)

    // Bumped when the prompt's record changes or the app comes to the foreground, so a new day is seen.
    private val recheck = MutableStateFlow(0)

    val screen: StateFlow<UpdateAskScreen> = combine(ask, online, promptOpen, keptListening, recheck) { ask, online, open, kept, _ ->
        updateAskScreen(ask, online = online, keptListening = kept, promptOpen = open, promptDue = promptDue(), today = today())
    }.stateIn(scope, SharingStarted.Eagerly, UpdateAskScreen.None)

    private fun promptDue(): Boolean = store.promptedVersion != versionCode || store.promptedDay != today().toEpochDay()

    /** The prompt is on screen: it counts as today's and stays until [closePrompt]. */
    fun promptShown() {
        store.promptedDay = today().toEpochDay()
        store.promptedVersion = versionCode
        promptOpen.value = true
        recheck.value++
    }

    /** Not now, or the update was started from the prompt. */
    fun closePrompt() {
        promptOpen.value = false
        recheck.value++
    }

    /** Closes the page for the rest of this process; downloads keep playing. */
    fun keepListening() {
        keptListening.value = true
    }

    /** The app came to the foreground: a prompt put off yesterday may show again today. */
    fun foreground() {
        recheck.value++
    }
}

/** The pure rule behind [ServerUpdateAsks.screen]. */
@Suppress("LongParameterList") // One input per rule.
internal fun updateAskScreen(ask: AppUpdateAsk, online: Boolean, keptListening: Boolean, promptOpen: Boolean, promptDue: Boolean, today: LocalDate): UpdateAskScreen = when {
    ask is AppUpdateAsk.Required -> if (online && !keptListening) UpdateAskScreen.Required else UpdateAskScreen.None
    // A day that has come or gone is no deadline to name.
    ask is AppUpdateAsk.Soft && (promptOpen || promptDue) -> UpdateAskScreen.Prompt(ask.until?.takeIf { it.isAfter(today) })
    else -> UpdateAskScreen.None
}

/**
 * The updater finished a check and found nothing this device can install: the server asked too early
 * for this store, or the update needs a newer Android. The page then says so instead of offering an update.
 */
internal fun UpdateCheckState.noUpdateToInstall(): Boolean = offer == null && (status == UpdateCheckStatus.CURRENT || status == UpdateCheckStatus.INCOMPATIBLE)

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
}
