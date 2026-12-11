package cx.aswin.boxlore.feature.home.campaign

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.catalog.campaign.CampaignHeroOutcome
import cx.aswin.boxlore.core.designsystem.theme.ExpressivePressFeedback
import cx.aswin.boxlore.core.designsystem.theme.expressiveClickable
import cx.aswin.boxlore.feature.home.R

/** Test tags of the campaign ×s. */
object CampaignCloseTags {
    const val HERO = "home_campaign_hero_close"
    const val PILL = "home_campaign_pill_close"
}

/**
 * A campaign's ×: a 32dp circle in `surfaceContainerHighest` with an 18dp close icon in `onSurface`,
 * inside a 48dp target. It keeps these role colours on any art, never the campaign's. Its own node for
 * screen readers, labelled with what it does ([label]).
 */
@Composable
internal fun CampaignCloseButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(CloseTarget)
            .semantics {
                role = Role.Button
                contentDescription = label
            }
            .expressiveClickable(shape = CircleShape, feedback = ExpressivePressFeedback.Control, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(CloseCircle).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Close, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(18.dp))
        }
    }
}

/** The ×'s screen-reader label for where it sends the element ([outcome]); `%1$s` is its title. */
@StringRes
internal fun closeLabelRes(outcome: CampaignHeroOutcome): Int = when (outcome) {
    CampaignHeroOutcome.END -> R.string.home_campaign_close_end
    CampaignHeroOutcome.PILL -> R.string.home_campaign_close_down
    CampaignHeroOutcome.FIRST, CampaignHeroOutcome.HIDE -> R.string.home_campaign_close_hide
}

/** The snackbar after a ×: where the element went. */
@StringRes
internal fun closedMessageRes(outcome: CampaignHeroOutcome): Int = when (outcome) {
    CampaignHeroOutcome.END -> R.string.home_campaign_moved_end
    CampaignHeroOutcome.PILL -> R.string.home_campaign_moved_down
    CampaignHeroOutcome.FIRST, CampaignHeroOutcome.HIDE -> R.string.home_campaign_hidden
}

internal val CloseTarget = 48.dp
internal val CloseCircle = 32.dp
