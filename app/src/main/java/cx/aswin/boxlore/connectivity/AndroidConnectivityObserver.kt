package cx.aswin.boxlore.connectivity

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import cx.aswin.boxlore.core.domain.ports.ConnectivityStatusPort
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Single process-scoped observer of the default network's INTERNET capability.
 * Shared by NavHost offline UX, the update page, sync and API sessions.
 */
class AndroidConnectivityObserver(context: Context,) : ConnectivityStatusPort {
    private val appContext = context.applicationContext
    private val connectivityManager =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private val onlineState = MutableStateFlow(readIsOnline())
    val isOnlineFlow: StateFlow<Boolean> = onlineState.asStateFlow()

    @Volatile
    private var started = false

    // The default network the callback last named.
    @Volatile
    private var defaultNetwork: Network? = null

    private val callback =
        object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                defaultNetwork = network
                onlineState.value = true
            }

            // A default-network callback hears onLost only once no network is left (a network that
            // takes over arrives as onAvailable). Android can still name the lost network as active
            // while this runs, so it is never read back here; a loss of an earlier network changes nothing.
            override fun onLost(network: Network) {
                if (defaultNetwork != null && network != defaultNetwork) return
                defaultNetwork = null
                onlineState.value = false
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities,) {
                onlineState.value =
                    networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            }
        }

    override fun isOnline(): Boolean = onlineState.value

    fun start() {
        if (started) return
        started = true
        defaultNetwork = null
        onlineState.value = readIsOnline()
        try {
            connectivityManager?.registerDefaultNetworkCallback(callback)
        } catch (_: Exception) {
            // Emulators / restricted contexts — keep last known value.
        }
    }

    fun stop() {
        if (!started) return
        started = false
        try {
            connectivityManager?.unregisterNetworkCallback(callback)
        } catch (_: Exception) {
            // ignore
        }
    }

    private fun readIsOnline(): Boolean = try {
        val caps = connectivityManager?.getNetworkCapabilities(connectivityManager.activeNetwork)
        caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    } catch (_: Exception) {
        true
    }
}
