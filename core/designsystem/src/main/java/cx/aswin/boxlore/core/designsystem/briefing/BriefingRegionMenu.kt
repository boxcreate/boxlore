package cx.aswin.boxlore.core.designsystem.briefing

import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cx.aswin.boxlore.core.designsystem.R
import cx.aswin.boxlore.core.designsystem.components.BoxloreDropdownMenu
import cx.aswin.boxlore.core.designsystem.components.BoxloreMenuRows
import cx.aswin.boxlore.core.designsystem.components.WordSafeAutoSize
import cx.aswin.boxlore.core.designsystem.components.rememberBoxloreMenuState
import cx.aswin.boxlore.core.designsystem.theme.ExpressiveMotion
import cx.aswin.boxlore.core.model.BriefingArtwork

/** Localizable edition labels use the same aliases as player and cover artwork. */
@StringRes
fun briefingRegionLabel(region: String): Int = when (BriefingArtwork.forRegion(region)) {
    BriefingArtwork.USA -> R.string.briefing_region_us
    BriefingArtwork.INDIA -> R.string.briefing_region_india
    BriefingArtwork.UK -> R.string.briefing_region_uk
    BriefingArtwork.GLOBAL -> R.string.briefing_region_global
}

private val BRIEFING_EDITIONS = listOf("global", "in", "us", "gb")

/** The edition the page shows, which opens the edition menu below it. A long name shrinks to the room it gets. */
@Composable
fun BriefingRegionMenu(region: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    // Saved, so an open edition menu stays open when a fold or unfold recreates the screen.
    val menu = rememberBoxloreMenuState("brief_edition")
    val labels = BRIEFING_EDITIONS.associateWith { code -> stringResource(briefingRegionLabel(code)) }
    val scheme = MaterialTheme.colorScheme
    val turn = animateFloatAsState(if (menu.expanded) 1f else 0f, ExpressiveMotion.FormalSpring, label = "briefEditionArrow")
    Box(modifier) {
        Row(
            Modifier.clip(CircleShape)
                .background(scheme.surfaceContainer)
                .clickable(role = Role.Button, onClick = menu::open)
                .heightIn(min = BriefingRoundButtonSize)
                .padding(start = 18.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(briefingRegionLabel(region)),
                Modifier.weight(1f, fill = false),
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = briefingTextStyle(17, 22),
                autoSize = WordSafeAutoSize(10.sp, 17.sp),
            )
            Icon(
                Icons.Rounded.ExpandMore,
                stringResource(R.string.briefing_choose_edition),
                Modifier.padding(start = 4.dp).size(22.dp).graphicsLayer { rotationZ = 180f * turn.value },
                tint = scheme.onSurface,
            )
        }
        // The current edition is a pill with a check ("uk" and "gb" are the same edition).
        BriefingSheetTheme(region) {
            Box(Modifier.matchParentSize()) {
                BoxloreDropdownMenu(menu, offset = MENU_OFFSET, anchorAlignment = Alignment.Start, rows = BoxloreMenuRows.Blocks) {
                    BRIEFING_EDITIONS.forEach { code ->
                        selectableItem(labels.getValue(code), selected = BriefingArtwork.forRegion(code) == BriefingArtwork.forRegion(region), onClick = { onSelect(code) })
                    }
                }
            }
        }
    }
}

/** Lines the menu up with its button: its edge has room for a shadow around it. */
private val MENU_OFFSET = DpOffset((-4).dp, 4.dp)
