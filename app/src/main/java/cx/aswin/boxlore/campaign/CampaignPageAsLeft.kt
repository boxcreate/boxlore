package cx.aswin.boxlore.campaign

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Over a page that comes back from under another screen: the picture of how it was left, until the page
 * has drawn itself again. A page that never says so is uncovered after [AS_LEFT_TIMEOUT_MS]. A
 * window that changed size meanwhile gets no picture, as it no longer fits. Touches go to the page.
 */
@Composable
internal fun CampaignPageAsLeft(session: CampaignPageSession) {
    var picture by remember(session) { mutableStateOf(session.leftAs) }
    val shown = picture ?: return
    LaunchedEffect(session) {
        withTimeoutOrNull(AS_LEFT_TIMEOUT_MS) {
            session.awaitReadyToDraw()
            // The page is in the frame after the one it was ready for.
            repeat(2) { withFrameNanos { } }
        }
        picture = null
    }
    FittingPicture(shown)
}

@Composable
private fun FittingPicture(picture: Bitmap) {
    val image = remember(picture) { picture.asImageBitmap() }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (constraints.maxWidth == image.width && constraints.maxHeight == image.height) {
            Image(image, contentDescription = null, modifier = Modifier.fillMaxSize().testTag(CAMPAIGN_AS_LEFT_TAG))
        }
    }
}

internal const val AS_LEFT_TIMEOUT_MS = 1_000L

internal const val CAMPAIGN_AS_LEFT_TAG = "campaign_page_as_left"
