package cx.aswin.boxlore.navigation

import android.content.Intent
import android.os.Bundle
import androidx.core.os.BundleCompat

private const val PENDING_LAUNCH_LINK = "cx.aswin.boxlore.pending_launch_link"
private const val PENDING_LINK_WARM = "cx.aswin.boxlore.pending_link_warm"
private const val PENDING_LINK_FIRST_OPEN = "cx.aswin.boxlore.pending_link_first_open"

/**
 * The link MainActivity's router still has to open after MainActivity.onCreate: the launch Intent's own link
 * on a fresh start ([takeLaunchIntent]), or, for a recreated activity, the link it saved before the router
 * reached it ([putPendingLaunchLink]), so a link waiting behind a startup notice survives process death.
 */
internal fun launchLinkOnCreate(intent: Intent, saved: Bundle?, handle: (Intent) -> Unit): Intent? =
    takeLaunchIntent(intent, restored = saved != null, handle = handle)
        ?: saved?.let { BundleCompat.getParcelable(it, PENDING_LAUNCH_LINK, Intent::class.java) }

/**
 * Keeps [link], one the router hasn't opened yet, for [launchLinkOnCreate] after recreation, and whether
 * it was [warm] (it reached the screen after its creation, through onNewIntent), so a recreation doesn't
 * turn it into the cold start's link. [firstOpen] says the screen was created on the install's first
 * launch; only the cold link keeps it ([launchFirstOpenOnCreate]).
 */
internal fun Bundle.putPendingLaunchLink(link: Intent?, warm: Boolean = false, firstOpen: Boolean = false) {
    if (link == null) return
    putParcelable(PENDING_LAUNCH_LINK, link)
    putBoolean(PENDING_LINK_WARM, warm)
    putBoolean(PENDING_LINK_FIRST_OPEN, firstOpen && !warm)
}

/** Whether the link [putPendingLaunchLink] kept arrived warm. */
internal fun Bundle?.pendingLinkWasWarm(): Boolean = this?.getBoolean(PENDING_LINK_WARM, false) == true

/**
 * Whether the screen's launch link opens the install's first launch: [claim]ed (once per process) on a
 * fresh creation; on a recreation, what [putPendingLaunchLink] kept with the cold link still waiting for
 * the router, never claimed again, so a fresh install's link behind the tablet notice keeps it.
 */
internal fun launchFirstOpenOnCreate(saved: Bundle?, claim: () -> Boolean): Boolean =
    if (saved == null) claim() else saved.getBoolean(PENDING_LINK_FIRST_OPEN, false)
