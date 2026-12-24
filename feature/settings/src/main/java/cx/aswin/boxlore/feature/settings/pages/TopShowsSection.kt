package cx.aswin.boxlore.feature.settings.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.R as DesignR
import cx.aswin.boxlore.core.designsystem.analytics.TrackScreenView
import cx.aswin.boxlore.core.designsystem.components.BoxloreModalBottomSheet
import cx.aswin.boxlore.core.designsystem.components.OptimizedImage
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.prefs.HomePinnedShows
import cx.aswin.boxlore.core.prefs.LibraryShowOrder
import cx.aswin.boxlore.feature.settings.R
import cx.aswin.boxlore.feature.settings.components.SettingsChoiceRow
import cx.aswin.boxlore.feature.settings.components.SettingsDivider
import cx.aswin.boxlore.feature.settings.components.SettingsGroup
import cx.aswin.boxlore.feature.settings.components.SettingsNavigationRow

/** A show the listener follows, as the pin sheet lists it. */
data class PinnableShow(val id: String, val title: String, val imageUrl: String)

/** Which shows lead the Library page: a [LibraryShowOrder], after the shows pinned to Home. */
data class TopShowsControl(
    val order: String = LibraryShowOrder.DEFAULT,
    val onSetOrder: (String) -> Unit = {},
    /** In pin order; one that is no longer followed is left out of what the page shows. */
    val pinnedIds: List<String> = emptyList(),
    /** Every followed show; null until they are read. */
    val shows: List<PinnableShow>? = null,
    val onTogglePin: (String) -> Unit = {},
) {
    val pinned: List<PinnableShow>
        get() {
            val byId = shows.orEmpty().associateBy { it.id }
            return pinnedIds.mapNotNull(byId::get)
        }
}

/** Library settings › Shows at the top of Library: how they are ordered, and the pinned ones that always come first. */
@Composable
internal fun TopShowsSection(control: TopShowsControl, onOpen: () -> Unit) {
    // Saveable, so the open sheet survives rotation, folding and window resizes.
    var choosing by rememberSaveable { mutableStateOf(false) }
    val pinned = remember(control.shows, control.pinnedIds) { control.pinned }
    SettingsGroup(
        title = stringResource(R.string.settings_library_top_shows_title),
        footer = stringResource(R.string.settings_library_top_shows_footer, HomePinnedShows.MAX),
    ) {
        Column(Modifier.selectableGroup()) {
            SettingsChoiceRow(
                title = stringResource(R.string.settings_library_order_smart),
                supportingText = stringResource(R.string.settings_library_order_smart_description),
                selected = control.order == LibraryShowOrder.SMART,
                onClick = { control.onSetOrder(LibraryShowOrder.SMART) },
            )
            SettingsDivider()
            SettingsChoiceRow(
                title = stringResource(R.string.settings_library_order_latest),
                supportingText = stringResource(R.string.settings_library_order_latest_description),
                selected = control.order == LibraryShowOrder.LATEST,
                onClick = { control.onSetOrder(LibraryShowOrder.LATEST) },
            )
        }
        SettingsDivider()
        SettingsNavigationRow(
            title = stringResource(R.string.settings_library_pinned_title),
            supportingText = if (pinned.isEmpty()) stringResource(R.string.settings_library_pinned_none) else pluralStringResource(R.plurals.settings_library_pinned_count, pinned.size, pinned.size),
            icon = Icons.Rounded.PushPin,
            trailingContent = {
                // Large text needs the row's width more than the covers do.
                if (pinned.isNotEmpty() && LocalDensity.current.fontScale <= LARGE_TEXT) {
                    Row(Modifier.padding(end = 10.dp), horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
                        pinned.take(PINNED_PREVIEWS).forEach { PinShowArtwork(it, 36.dp) }
                    }
                }
            },
            onClick = {
                onOpen()
                choosing = true
            },
        )
    }
    if (choosing) PinnedShowsSheet(control, onDismiss = { choosing = false })
}

/** Every followed show with its pin. Shows pinned when it opened lead the list and stay put while pins change. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PinnedShowsSheet(control: TopShowsControl, onDismiss: () -> Unit) {
    TrackScreenView("library_pinned_shows")
    val pinnedAtFirst = rememberSaveable { ArrayList(control.pinnedIds) }
    val shows = remember(control.shows) { pinSheetOrder(control.shows.orEmpty(), pinnedAtFirst) }
    val pinned = remember(control.shows, control.pinnedIds) { control.pinned.mapTo(mutableSetOf()) { it.id } }
    val full = pinned.size >= HomePinnedShows.MAX
    BoxloreModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(Modifier.fillMaxWidth().padding(bottom = 20.dp)) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.settings_library_pinned_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = GoogleSansWeight.bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = when {
                        control.shows?.isEmpty() == true -> stringResource(R.string.settings_library_pinned_no_shows)
                        full -> stringResource(R.string.settings_library_pinned_full, HomePinnedShows.MAX)
                        else -> stringResource(R.string.settings_library_pinned_picked, pinned.size, HomePinnedShows.MAX)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false).testTag(PINNED_SHOWS_LIST_TAG)) {
                items(shows, key = { it.id }) { show ->
                    val isPinned = show.id in pinned
                    PinnedShowRow(show, isPinned, enabled = isPinned || !full) { control.onTogglePin(show.id) }
                }
            }
            Button(onClick = onDismiss, modifier = Modifier.align(Alignment.End).padding(top = 12.dp, end = 24.dp).heightIn(min = 48.dp)) {
                Text(stringResource(DesignR.string.content_languages_done))
            }
        }
    }
}

/** Pinned shows in their pin order, then the others by name. */
internal fun pinSheetOrder(shows: List<PinnableShow>, pinnedIds: List<String>): List<PinnableShow> {
    val byId = shows.associateBy { it.id }
    val pinned = pinnedIds.distinct().mapNotNull(byId::get)
    return (pinned + shows.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })).distinctBy { it.id }
}

@Composable
private fun PinnedShowRow(show: PinnableShow, pinned: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = pinned, enabled = enabled, role = Role.Checkbox) { onToggle() }
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .padding(horizontal = 24.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        PinShowArtwork(show, 52.dp)
        Text(show.title, style = MaterialTheme.typography.bodyLarge, color = scheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Box(Modifier.size(40.dp).clip(CircleShape).background(if (pinned) scheme.primary else Color.Transparent), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = if (pinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
                // The row already says whether it is checked.
                contentDescription = null,
                tint = if (pinned) scheme.onPrimary else scheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

/** A show's cover in the shape it has on the Library page. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PinShowArtwork(show: PinnableShow, size: Dp) {
    OptimizedImage(
        url = show.imageUrl.ifBlank { null },
        proxyWidth = PIN_ART_PROXY_WIDTH,
        contentDescription = null,
        modifier = Modifier.size(size).clip(MaterialShapes.Cookie4Sided.toShape()),
    )
}

internal const val PINNED_SHOWS_LIST_TAG = "pinned_shows_list"
private const val PINNED_PREVIEWS = 2
private const val LARGE_TEXT = 1.3f
private const val PIN_ART_PROXY_WIDTH = 160
private const val DISABLED_ALPHA = 0.38f
