package cx.aswin.boxlore.feature.explore

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.components.BoxloreTooltip

/**
 * The Lore logo with the History button across from it. Lore draws it once above every state
 * (loading, questions, caught up, failed), so it never moves when the state changes and history is
 * always a tap away. Its colours follow the page behind it and are read while drawing.
 */
@Composable
internal fun LoreHeader(ink: () -> Color, soft: () -> Color, onNavigateToHistory: () -> Unit, modifier: Modifier = Modifier) {
    val history = stringResource(R.string.lore_history)
    val logo = painterResource(id = cx.aswin.boxlore.core.designsystem.R.drawable.logo_lore)
    Row(
        modifier.testTag(LORE_DECK_HEADER_TAG).fillMaxWidth().padding(top = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LoreTinted(logo, stringResource(R.string.lore_name), ink, Modifier.height(26.dp).aspectRatio(logo.intrinsicSize.width / logo.intrinsicSize.height))
        BoxloreTooltip(label = history) {
            Box(
                Modifier.size(48.dp)
                    .loreControlClickable(enabled = true, shape = CircleShape, onClick = onNavigateToHistory)
                    .drawBehind { drawRect(soft()) },
                contentAlignment = Alignment.Center,
            ) {
                LoreTinted(rememberVectorPainter(Icons.Rounded.History), history, ink, Modifier.size(24.dp))
            }
        }
    }
}

/** An image in one colour that can change on every frame without recomposing. */
@Composable
private fun LoreTinted(painter: Painter, description: String, color: () -> Color, modifier: Modifier) {
    Box(
        modifier
            .semantics {
                contentDescription = description
                role = Role.Image
            }
            .drawBehind { with(painter) { draw(size, colorFilter = ColorFilter.tint(color())) } },
    )
}

/**
 * Lore's round icon buttons (History, Back, Clear history): a 48dp tonal circle whose whole shape
 * reacts to a press, named in a tooltip on hover or long-press with its screen-reader label.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun LoreRoundIconButton(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    // The tooltip box wraps the button, so placement goes on this outer box.
    Box(modifier) {
        BoxloreTooltip(label = label) {
            FilledTonalIconButton(
                onClick = onClick,
                modifier = Modifier.size(48.dp),
                shapes = IconButtonDefaults.shapes(),
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
            ) {
                Icon(imageVector = icon, contentDescription = label)
            }
        }
    }
}

internal const val LORE_DECK_HEADER_TAG = "lore_deck_header"
