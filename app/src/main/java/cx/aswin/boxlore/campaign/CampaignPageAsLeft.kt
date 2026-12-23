package cx.aswin.boxlore.campaign

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.layout.BoxloreLayoutBounds
import cx.aswin.boxlore.core.designsystem.layout.BoxloreWindowLayout
import kotlinx.coroutines.withTimeoutOrNull

/** What the page was drawn for; a picture of it is out of date once any of this changes. */
internal data class CampaignPageLook(
    val window: BoxloreWindowLayout,
    val dark: Boolean,
    val pure: Boolean,
    val fontScale: Float,
    val languageTag: String,
)

internal fun CampaignEnvironment.look() = CampaignPageLook(window, dark, pure, fontScale, languageTag)

/** How the page is shown: its [look], in the shell's [pane] (window dp; null outside the shell). */
internal data class CampaignPageShowing(val look: CampaignPageLook, val pane: BoxloreLayoutBounds?)

/** The page's [picture] when it opened a screen on top of itself, and how it was [showing] then. */
internal class CampaignPageLeft(val picture: Bitmap, val showing: CampaignPageShowing)

/**
 * Over a page that comes back from under another screen: the picture of how it was left, until the page
 * has drawn itself again. On a wide window the other screen has panes beside it, so a page swiped back to
 * starts in a narrower one than its own; the picture keeps its size and its place in the window, and
 * stays until the page has its pane back. A page that never says it is ready is uncovered after
 * [AS_LEFT_TIMEOUT_MS]. Touches go to the page.
 */
@Composable
internal fun CampaignPageAsLeft(session: CampaignPageSession, showing: CampaignPageShowing, atRest: Boolean) {
    var left by remember(session) { mutableStateOf(session.left) }
    val shown = left?.takeIf { it.showing.look == showing.look } ?: return
    val settled = atRest || shown.showing.pane == showing.pane
    LaunchedEffect(session, settled) {
        if (!settled) return@LaunchedEffect
        withTimeoutOrNull(AS_LEFT_TIMEOUT_MS) {
            session.awaitReadyToDraw()
            // The page is in the frame after the one it was ready for.
            repeat(2) { withFrameNanos { } }
        }
        left = null
    }
    val image = remember(shown) { shown.picture.asImageBitmap() }
    val before = shown.showing.pane
    val now = showing.pane
    Image(
        image,
        contentDescription = null,
        modifier = Modifier
            .layout { measurable, constraints ->
                val whole = measurable.measure(Constraints.fixed(image.width, image.height))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    val x = (before?.left ?: 0f) - (now?.left ?: 0f)
                    val y = (before?.top ?: 0f) - (now?.top ?: 0f)
                    whole.place(x.dp.roundToPx(), y.dp.roundToPx())
                }
            }.testTag(CAMPAIGN_AS_LEFT_TAG),
    )
}

internal const val AS_LEFT_TIMEOUT_MS = 1_000L

internal const val CAMPAIGN_AS_LEFT_TAG = "campaign_page_as_left"
