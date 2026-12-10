package cx.aswin.boxlore.wear

import android.app.Application
import cx.aswin.boxlore.core.wearlink.WearLinkCodec
import cx.aswin.boxlore.wear.cloud.NoWatchAccount
import cx.aswin.boxlore.wear.cloud.WatchAccount
import cx.aswin.boxlore.wear.data.WatchLibrary
import cx.aswin.boxlore.wear.data.WatchPlayback
import cx.aswin.boxlore.wear.data.WatchSettings
import cx.aswin.boxlore.wear.glance.WatchGlance

/** The watch app's whole object graph. Built once by [WatchApplication]; nothing else creates one. */
class WatchContainer(
    val library: WatchLibrary,
    val playback: WatchPlayback,
    val settings: WatchSettings,
    /** A player order the phone sent, as it arrived. A watch without a phone link ignores it. */
    val onPhoneCommand: (ByteArray) -> Unit = {},
    /** The episode to jump back into, for the tile and the watch-face shortcut; null when nothing is in progress. */
    val glance: () -> WatchGlance? = { null },
    /** Returns once the watch knows what the phone last said, or after a short wait when it cannot. */
    val phoneKnown: suspend () -> Unit = {},
    /** The listener's account on this watch; a build without one stays signed out. */
    val account: WatchAccount = NoWatchAccount,
)

class WatchApplication : Application() {
    lateinit var container: WatchContainer
        private set

    override fun onCreate() {
        super.onCreate()
        WearLinkCodec.onDecodeFailure = { type -> android.util.Log.w("WatchLink", "Unreadable $type from the phone") }
        container = WatchContainerFactory.create(this)
    }
}
