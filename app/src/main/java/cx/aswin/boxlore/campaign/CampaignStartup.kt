package cx.aswin.boxlore.campaign

import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import cx.aswin.boxlore.core.catalog.campaign.CampaignFlagRead
import cx.aswin.boxlore.core.catalog.campaign.CampaignSpot
import cx.aswin.boxlore.core.catalog.campaign.CampaignSpots
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Feeds [CampaignSpots] from the app: the exposure-free flag read each time PostHog loads flags,
 * presentation boundaries (`MainActivity.onCreate` and the process lifecycle), and the download and
 * arm work, which waits for the startup gate ([awaitStartupReady]) and this install's download delay,
 * and runs again when a flag read may have brought something new.
 * Flag reads and boundaries are applied one at a time, in the order they happened.
 */
internal class CampaignStartup(
    /** The campaigns, built on first use off the main thread (they open `noBackupFilesDir`). */
    spots: () -> CampaignSpots,
    private val scope: CoroutineScope,
    private val versionCode: Int,
    private val awaitStartupReady: suspend () -> Unit,
    /** Runs flag reads and boundaries one at a time, in order. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val inOrder: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(1),
) : DefaultLifecycleObserver {
    private val campaigns by lazy(spots)
    private val wake = Channel<Unit>(Channel.CONFLATED)

    /** Watches the process lifecycle and starts the pending-work loop; call once, on the main thread. */
    fun start(processLifecycle: Lifecycle) {
        processLifecycle.addObserver(this)
        scope.launch {
            awaitStartupReady()
            while (true) {
                val waitMs = campaigns.runPendingWork()
                // A new flag read wakes the loop early; work in progress is never cancelled.
                if (waitMs == null) wake.receive() else withTimeoutOrNull(waitMs) { wake.receive() }
            }
        }
    }

    /** PostHog loaded flags: [flag] and [payload] are its values for [spot]'s flag, read without an exposure. */
    fun onFlagsLoaded(spot: CampaignSpot, flag: Any?, payload: Any?) {
        val read = CampaignFlagRead.interpret(flag, payload, versionCode)
        scope.launch(inOrder) {
            campaigns.onFlagsLoaded(spot, read)
            wake.trySend(Unit)
        }
    }

    /** `MainActivity.onCreate`; [restoredState] is whether it had saved state. */
    fun onActivityCreated(restoredState: Boolean) {
        scope.launch(inOrder) { campaigns.onActivityCreated(restoredState) }
    }

    override fun onStart(owner: LifecycleOwner) {
        scope.launch(inOrder) { campaigns.onAppStarted() }
    }

    override fun onStop(owner: LifecycleOwner) {
        scope.launch(inOrder) { campaigns.onAppStopped() }
    }
}
