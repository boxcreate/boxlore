package cx.aswin.boxlore.session

import cx.aswin.boxlore.core.network.ClientForm
import cx.aswin.boxlore.core.network.ClientIdentity
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Phone or tablet, by the display's short side (`windowManager.maximumWindowMetrics`), never the
 * window: split-screen and freeform windows don't change it. The one rule behind the tablet notice
 * and the form in [ClientIdentity.HEADER].
 */
internal object ClientFormFactor {
    private const val TABLET_MIN_SHORT_SIDE_DP = 600f

    fun isTabletDisplay(displayShortSideDp: Float): Boolean = displayShortSideDp >= TABLET_MIN_SHORT_SIDE_DP

    fun formOf(displayShortSideDp: Float): ClientForm = if (isTabletDisplay(displayShortSideDp)) ClientForm.Tablet else ClientForm.Phone
}

/**
 * The phone app's feature level in [ClientIdentity.HEADER]. Level 1: this build opens plain routes
 * from in-app cards, has the forgiving parsers, and supports feedback topic links.
 *
 * Add 1 in the change that ships something the server must check for before using it; never for
 * fixes, and never lower it.
 */
internal const val PHONE_CAPS = 1

/**
 * This process's [ClientIdentity] on the phone app. [start] publishes the form an earlier screen
 * saved (none on an install that has never opened one), so work that runs before any Activity, such
 * as background sync in a fresh process, still names it. The first [onDisplayMeasured] in the
 * process sets and saves the form; later ones (rotation, resizing, a foldable opening) keep it.
 */
internal class PhoneClientIdentity(
    private val build: Int,
    private val savedForm: () -> String?,
    private val saveForm: (String) -> Unit,
    private val publish: (ClientIdentity) -> Unit,
) {
    private val measured = AtomicBoolean(false)

    fun start() {
        if (measured.get()) return
        publishForm(ClientForm.fromWire(savedForm())?.takeIf { it == ClientForm.Phone || it == ClientForm.Tablet })
    }

    fun onDisplayMeasured(displayShortSideDp: Float) {
        if (!measured.compareAndSet(false, true)) return
        val form = ClientFormFactor.formOf(displayShortSideDp)
        saveForm(form.wire)
        publishForm(form)
    }

    // A build without a version code sends no header rather than failing startup.
    private fun publishForm(form: ClientForm?) {
        if (build > 0) publish(ClientIdentity(form, build, PHONE_CAPS))
    }
}
