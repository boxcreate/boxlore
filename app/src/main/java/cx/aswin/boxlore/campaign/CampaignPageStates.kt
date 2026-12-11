package cx.aswin.boxlore.campaign

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.R
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.layout.boxlorePaneStatusBarsPadding
import cx.aswin.boxlore.core.designsystem.theme.ShimmerScope
import cx.aswin.boxlore.core.designsystem.theme.SkeletonBlock

/**
 * The page's stand-in while it loads: a header and two rows of cards in the app theme, shaped like
 * the campaign template, with Close. TalkBack hears the page title (once the campaign is known) and
 * that it is loading.
 */
@Composable
internal fun CampaignPagePlaceholder(title: String?, onClose: () -> Unit) {
    val loading = stringResource(R.string.campaign_page_loading)
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).blockTouches().testTag(CAMPAIGN_PLACEHOLDER_TAG)) {
        ShimmerScope(active = true) {
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .widthIn(max = CONTENT_MAX_WIDTH)
                    .fillMaxWidth()
                    .boxlorePaneStatusBarsPadding()
                    .padding(start = 16.dp, top = 64.dp, end = 16.dp)
                    .semantics(mergeDescendants = true) {
                        title?.let { contentDescription = it }
                        stateDescription = loading
                        heading()
                    },
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                SkeletonBlock(Modifier.fillMaxWidth().height(160.dp), shape = RoundedCornerShape(28.dp))
                SkeletonBlock(Modifier.fillMaxWidth(0.7f).height(28.dp), shape = RoundedCornerShape(8.dp))
                repeat(2) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        repeat(2) { SkeletonBlock(Modifier.weight(1f).height(140.dp), shape = RoundedCornerShape(24.dp)) }
                    }
                }
            }
        }
        CampaignCloseButton(onClose)
    }
}

/**
 * The native state shown instead of the page: offline or error (Try again and Close), ended or
 * unavailable (Close). In tabletop posture it sits in the lower half, by the listener's hands; it
 * scrolls when a short window can't fit it.
 */
@Composable
internal fun CampaignPageState(status: CampaignPageStatus, onRetry: () -> Unit, onClose: () -> Unit, bottomPadding: Float) {
    val (title, body) =
        when (status) {
            CampaignPageStatus.OFFLINE -> R.string.campaign_page_offline_title to R.string.campaign_page_offline_body
            CampaignPageStatus.ENDED -> R.string.campaign_page_ended_title to null
            CampaignPageStatus.UNAVAILABLE -> R.string.campaign_page_unavailable_title to null
            else -> R.string.campaign_page_error_title to R.string.campaign_page_error_body
        }
    val canRetry = status == CampaignPageStatus.OFFLINE || status == CampaignPageStatus.ERROR
    val tabletop = LocalBoxloreWindowLayout.current.tabletopFold != null
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).blockTouches().testTag(CAMPAIGN_STATE_TAG)) {
        Column(
            modifier = Modifier
                .align(if (tabletop) Alignment.BottomCenter else Alignment.Center)
                .widthIn(max = CONTENT_MAX_WIDTH)
                .verticalScroll(rememberScrollState())
                .boxlorePaneStatusBarsPadding()
                .padding(start = 24.dp, top = 56.dp, end = 24.dp, bottom = 24.dp + bottomPadding.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(title),
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
            body?.let {
                Text(
                    text = stringResource(it),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                if (canRetry) {
                    TextButton(onClick = onClose) { Text(stringResource(R.string.campaign_page_close)) }
                    FilledTonalButton(onClick = onRetry) { Text(stringResource(R.string.campaign_page_try_again)) }
                } else {
                    FilledTonalButton(onClick = onClose) { Text(stringResource(R.string.campaign_page_close)) }
                }
            }
        }
        CampaignCloseButton(onClose)
    }
}

@Composable
private fun CampaignCloseButton(onClose: () -> Unit) {
    IconButton(onClick = onClose, modifier = Modifier.boxlorePaneStatusBarsPadding().padding(4.dp).testTag(CAMPAIGN_CLOSE_TAG)) {
        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.campaign_page_close))
    }
}

/**
 * The page loading underneath never gets a touch through a native state drawn over it: this layer is
 * the touch target, and what its own buttons leave is consumed after them.
 */
private fun Modifier.blockTouches(): Modifier =
    pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) awaitPointerEvent(PointerEventPass.Final).changes.forEach { it.consume() }
        }
    }

private val CONTENT_MAX_WIDTH = 560.dp

internal const val CAMPAIGN_PLACEHOLDER_TAG = "campaign_placeholder"
internal const val CAMPAIGN_STATE_TAG = "campaign_state"
internal const val CAMPAIGN_CLOSE_TAG = "campaign_close"
