package cx.aswin.boxlore.campaign

import android.app.ActivityManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.PowerManager

/** The network and power state a campaign page open or preload looks at. */
internal data class CampaignDeviceState(
    /** A network that reaches the internet (validated), so the page can load live. */
    val online: Boolean,
    val unmetered: Boolean,
    val lowRamDevice: Boolean,
    val dataSaver: Boolean,
    val batterySaver: Boolean,
) {
    companion object {
        /** Reads it now; a phone that won't say counts as offline and metered. */
        fun read(context: Context): CampaignDeviceState {
            val connectivity = context.getSystemService(ConnectivityManager::class.java)
            val caps = runCatching { connectivity?.getNetworkCapabilities(connectivity.activeNetwork) }.getOrNull()
            val power = context.getSystemService(PowerManager::class.java)
            val activity = context.getSystemService(ActivityManager::class.java)
            return CampaignDeviceState(
                online = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true,
                unmetered = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == true,
                lowRamDevice = activity?.isLowRamDevice == true,
                dataSaver = connectivity?.restrictBackgroundStatus == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED,
                batterySaver = power?.isPowerSaveMode == true,
            )
        }
    }
}
