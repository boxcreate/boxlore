package cx.aswin.boxlore.connectivity

import android.app.Application
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetwork
import org.robolectric.shadows.ShadowNetworkCapabilities

/** The one online state the app shares (offline screens, the update page, sync and API sessions). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class AndroidConnectivityObserverTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val manager = context.getSystemService(ConnectivityManager::class.java)

    /**
     * Airplane mode: the default network goes and none takes over, while Android still names the lost
     * network as active, with internet, as it tells the app. The app is offline until a network returns,
     * and a late loss of the earlier network then changes nothing.
     */
    @Test
    fun `losing the default network is offline even while Android still names it, until a network returns`() {
        val wifi = manager.activeNetwork!!
        withInternet(wifi)
        val observer = AndroidConnectivityObserver(context).also { it.start() }
        val callback = shadowOf(manager).networkCallbacks.single()
        callback.onAvailable(wifi)
        assertTrue(observer.isOnlineFlow.value)

        callback.onLost(wifi)
        assertFalse("offline once the default network is lost", observer.isOnlineFlow.value)
        assertFalse(observer.isOnline())

        callback.onAvailable(ShadowNetwork.newInstance(CELL))
        assertTrue("online again with the next network", observer.isOnlineFlow.value)
        callback.onLost(wifi)
        assertTrue("the earlier network's loss leaves the new one online", observer.isOnline())
        observer.stop()
    }

    private fun withInternet(network: Network) {
        val caps = ShadowNetworkCapabilities.newInstance()
        shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        shadowOf(manager).setNetworkCapabilities(network, caps)
    }

    private companion object {
        const val CELL = 7
    }
}
