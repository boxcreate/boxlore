package cx.aswin.boxlore.servercards

import android.content.Context
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import cx.aswin.boxlore.BuildConfig
import cx.aswin.boxlore.core.catalog.servercards.ServerCardEnvironment
import cx.aswin.boxlore.core.catalog.servercards.ServerCardsRepository
import cx.aswin.boxlore.core.network.BoxLoreApiV2
import cx.aswin.boxlore.core.prefs.UserPreferencesRepository
import cx.aswin.boxlore.navigation.isOpenableLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * The app's [ServerCardsRepository]: `GET /v2/cards` through [api], its copy and memory under
 * `noBackupFilesDir`, and the phone's own build, content region, app language ([languageTag]) and
 * link router, so a button whose link the router refuses is dropped.
 */
internal fun serverCardsRepository(
    context: Context,
    api: () -> BoxLoreApiV2,
    preferences: UserPreferencesRepository,
    languageTag: () -> String?,
    scope: CoroutineScope,
): ServerCardsRepository = ServerCardsRepository(
    noBackupDir = context.noBackupFilesDir,
    call = { etag -> api().getCards(etag).execute() },
    environment = ServerCardEnvironment(
        versionCode = BuildConfig.VERSION_CODE,
        region = preferences.regionStream,
        languageTag = languageTag,
        canOpen = ::isOpenableLink,
    ),
    scope = scope,
)

/**
 * When the app asks for cards: at process start, once the startup gate opens, and on coming back
 * after at least [AWAY_MS] in the background. Each refresh still asks the server only when the stored
 * copy has expired ([ServerCardsRepository.refresh]).
 */
internal class ServerCardsStartup(
    repository: () -> ServerCardsRepository,
    private val scope: CoroutineScope,
    private val awaitStartupReady: suspend () -> Unit,
    private val clock: () -> Long = android.os.SystemClock::elapsedRealtime,
) : DefaultLifecycleObserver {
    private val cards by lazy(repository)

    @Volatile
    private var stoppedAt: Long? = null

    /** Watches the process lifecycle and refreshes once the app's first screen is ready; call once, on the main thread. */
    fun start(processLifecycle: Lifecycle) {
        processLifecycle.addObserver(this)
        scope.launch {
            // The stored copy first, so a cold start draws last time's cards before any request.
            safely { cards.refresh(network = false) }
            awaitStartupReady()
            safely { cards.refresh() }
        }
    }

    override fun onStart(owner: LifecycleOwner) {
        val stopped = stoppedAt ?: return
        stoppedAt = null
        if (returnRefreshes(stopped, clock())) scope.launch { safely { cards.refresh() } }
    }

    /** Cards are never worth a crash: anything [block] throws, other than cancellation, is logged. */
    private suspend fun safely(block: suspend () -> Unit) {
        try {
            block()
        } catch (error: kotlinx.coroutines.CancellationException) {
            throw error
        } catch (@Suppress("TooGenericExceptionCaught") error: Exception) {
            android.util.Log.w("ServerCards", "Couldn't refresh server cards", error)
        }
    }

    override fun onStop(owner: LifecycleOwner) {
        stoppedAt = clock()
    }

    companion object {
        /** Coming back after this long away asks again. */
        const val AWAY_MS = 30 * 60 * 1000L

        /** Whether coming back at [nowMs] after stopping at [stoppedAtMs] (the same monotonic clock) refreshes. */
        fun returnRefreshes(stoppedAtMs: Long, nowMs: Long): Boolean = nowMs - stoppedAtMs >= AWAY_MS
    }
}
