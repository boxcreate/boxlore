package cx.aswin.boxlore.core.designsystem.briefing

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cx.aswin.boxlore.core.designsystem.R
import cx.aswin.boxlore.core.designsystem.components.BoxloreDropdownMenu
import cx.aswin.boxlore.core.designsystem.components.WordSafeAutoSize
import cx.aswin.boxlore.core.designsystem.components.rememberBoxloreMenuState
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

/**
 * The edition the page shows, which opens the edition menu. In a [BriefingHead] its name keeps to
 * [textRoom], clear of the date it runs under; on its own the button wraps its name.
 */
@Composable
fun BriefingRegionMenu(region: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier, textRoom: Dp? = null) {
    // Saved, so an open edition menu stays open when a fold or unfold recreates the screen.
    val menu = rememberBoxloreMenuState("brief_edition")
    val labels = BRIEFING_EDITIONS.associateWith { code -> stringResource(R.string.briefing_region_edition, stringResource(briefingRegionLabel(code))) }
    val scheme = MaterialTheme.colorScheme
    // Names like "Großbritannien" need the room more than the button needs its margins.
    val tight = textRoom != null && textRoom < TIGHT_ROOM
    Box(modifier) {
        Row(
            (if (textRoom == null) Modifier else Modifier.matchParentSize())
                .clip(CircleShape)
                .background(scheme.surfaceContainer)
                .clickable(role = Role.Button, onClick = menu::open)
                .heightIn(min = 44.dp)
                .padding(start = if (tight) 14.dp else NAME_START, end = if (tight) 0.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val name = if (textRoom == null) Modifier else Modifier.widthIn(max = textRoom - if (tight) 36.dp else NAME_START + ARROW_ROOM)
            Text(
                stringResource(briefingRegionLabel(region)),
                name,
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = briefingTextStyle(17, 22),
                autoSize = WordSafeAutoSize(10.sp, 17.sp),
            )
            Icon(Icons.Rounded.ExpandMore, stringResource(R.string.briefing_choose_edition), Modifier.padding(start = if (tight) 2.dp else 4.dp).size(if (tight) 18.dp else 22.dp), tint = scheme.onSurface)
        }
        // The current edition is a filled row with a check ("uk" and "gb" are the same edition).
        BriefingAppTheme {
            BoxloreDropdownMenu(menu, anchorAlignment = Alignment.Start) {
                BRIEFING_EDITIONS.forEach { code ->
                    selectableItem(labels.getValue(code), selected = BriefingArtwork.forRegion(code) == BriefingArtwork.forRegion(region), onClick = { onSelect(code) })
                }
            }
        }
    }
}

private val TIGHT_ROOM = 140.dp
private val NAME_START = 18.dp

/** The arrow after the name, with its gap and a little air before the date. */
private val ARROW_ROOM = 30.dp
