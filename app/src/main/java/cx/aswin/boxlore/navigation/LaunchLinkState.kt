package cx.aswin.boxlore.navigation

import android.content.Intent
import android.os.Bundle
import androidx.core.os.BundleCompat

private const val PENDING_LAUNCH_LINK = "cx.aswin.boxlore.pending_launch_link"

/**
 * The link MainActivity's router still has to open after MainActivity.onCreate: the launch Intent's own link
 * on a fresh start ([takeLaunchIntent]), or, for a recreated activity, the link it saved before the router
 * reached it ([putPendingLaunchLink]), so a link waiting behind a startup notice survives process death.
 */
internal fun launchLinkOnCreate(intent: Intent, saved: Bundle?, handle: (Intent) -> Unit): Intent? =
    takeLaunchIntent(intent, restored = saved != null, handle = handle)
        ?: saved?.let { BundleCompat.getParcelable(it, PENDING_LAUNCH_LINK, Intent::class.java) }

/** Keeps [link], one the router hasn't opened yet, for [launchLinkOnCreate] after recreation. */
internal fun Bundle.putPendingLaunchLink(link: Intent?) {
    if (link != null) putParcelable(PENDING_LAUNCH_LINK, link)
}
