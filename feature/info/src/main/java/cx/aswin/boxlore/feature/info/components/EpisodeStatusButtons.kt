package cx.aswin.boxlore.feature.info.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalToggleButton
import androidx.compose.material3.FilledTonalToggleButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButtonColors
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.components.BoxloreTooltip
import cx.aswin.boxlore.core.designsystem.components.BoxloreTooltipPosition
import cx.aswin.boxlore.feature.info.R

/** What the episode page's Played and Archive buttons show, and whether the first-time tip points at Played. */
internal data class EpisodeCompletionState(val isCompleted: Boolean, val showTip: Boolean = false, val isArchived: Boolean = false)

/** The leading half of the episode page's connected pair: on once the episode is played. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun EpisodePlayedToggle(isPlayed: Boolean, onToggle: () -> Unit) {
    val action = stringResource(if (isPlayed) R.string.episode_info_mark_unplayed else R.string.episode_info_mark_played)
    FilledTonalToggleButton(
        checked = isPlayed,
        onCheckedChange = { onToggle() },
        shapes = ButtonGroupDefaults.connectedLeadingButtonShapes(shape = RoundedCornerShape(OuterCorner, InnerCorner, InnerCorner, OuterCorner)),
        colors = statusToggleColors(),
        contentPadding = PaddingValues(horizontal = 12.dp),
        modifier = Modifier.heightIn(min = StatusButtonHeight).semantics { onClick(label = action, action = null) },
    ) {
        Icon(if (isPlayed) Icons.Rounded.CheckCircle else Icons.Rounded.CheckCircleOutline, null, Modifier.size(StatusIconSize))
        Spacer(Modifier.width(6.dp))
        Text(stringResource(R.string.episode_info_played), style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
    }
}

/** The trailing half: on while the episode is archived. The icon names itself on long-press. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun EpisodeArchiveToggle(isArchived: Boolean, onToggle: (archive: Boolean) -> Unit) {
    val action = stringResource(if (isArchived) R.string.episode_info_unarchive else R.string.episode_info_archive)
    BoxloreTooltip(action, BoxloreTooltipPosition.Above) {
        FilledTonalToggleButton(
            checked = isArchived,
            onCheckedChange = onToggle,
            shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(shape = RoundedCornerShape(InnerCorner, OuterCorner, OuterCorner, InnerCorner)),
            colors = statusToggleColors(),
            contentPadding = PaddingValues(0.dp),
            modifier = Modifier.width(44.dp).heightIn(min = StatusButtonHeight).semantics { onClick(label = action, action = null) },
        ) {
            Icon(
                if (isArchived) Icons.Rounded.Archive else Icons.Outlined.Archive,
                contentDescription = stringResource(R.string.episode_archived),
                modifier = Modifier.size(StatusIconSize),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun statusToggleColors(): ToggleButtonColors = FilledTonalToggleButtonDefaults.colors(
    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
    checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
)

/** The gap between the connected Played and Archive buttons. */
internal val StatusButtonGap = 3.dp

/** As drawn; a minimum, so Material can still grow the touch area to 48dp around it. */
private val StatusButtonHeight = 40.dp
private val StatusIconSize = 18.dp
private val OuterCorner = 20.dp
private val InnerCorner = 7.dp
