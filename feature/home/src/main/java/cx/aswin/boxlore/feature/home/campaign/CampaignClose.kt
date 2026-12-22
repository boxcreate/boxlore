package cx.aswin.boxlore.feature.home.campaign

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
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
 * The campaign slide's ×: a 32dp circle in `surfaceContainerHighest` with an 18dp close icon in `onSurface`,
 * inside a 48dp target. It keeps these role colours on any art, never the campaign's. Its own node for
 * screen readers, labelled with what it does ([label]).
 */
@Composable
internal fun CampaignCloseButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    CloseTarget(label, onClick, modifier) {
        Box(Modifier.size(CloseCircle).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Close, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(18.dp))
        }
    }
}

/**
 * A campaign pill's ×: a thin 16dp mark straight on the pill, quieter than its words, inside the same
 * 48dp target. [tint] is the colour that reads on the pill's edge ([PillContrast.textColor]).
 */
@Composable
internal fun CampaignPillCloseButton(label: String, tint: Color, onClick: () -> Unit, modifier: Modifier = Modifier) {
    CloseTarget(label, onClick, modifier) {
        Canvas(Modifier.size(CloseMark)) {
            val near = size.minDimension * MARK_INSET
            val far = size.minDimension - near
            val colour = tint.copy(alpha = MARK_ALPHA)
            val mark = Path().apply {
                moveTo(near, near)
                lineTo(far, far)
                moveTo(far, near)
                lineTo(near, far)
            }
            drawPath(mark, colour, style = Stroke(size.minDimension * MARK_STROKE, cap = StrokeCap.Round))
        }
    }
}

@Composable
private fun CloseTarget(label: String, onClick: () -> Unit, modifier: Modifier, mark: @Composable BoxScope.() -> Unit) {
    Box(
        modifier
            .size(CloseTarget)
            .semantics {
                role = Role.Button
                contentDescription = label
            }
            .expressiveClickable(shape = CircleShape, feedback = ExpressivePressFeedback.Control, onClick = onClick),
        contentAlignment = Alignment.Center,
        content = mark,
    )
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
private val CloseMark = 16.dp
private const val MARK_INSET = 5f / 24f
private const val MARK_STROKE = 2f / 24f
private const val MARK_ALPHA = 0.74f
