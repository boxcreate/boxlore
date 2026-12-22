package cx.aswin.boxlore.feature.briefing

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowOutward
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.analytics.AnalyticsHelper
import cx.aswin.boxlore.core.designsystem.R
import cx.aswin.boxlore.core.designsystem.analytics.TrackScreenView
import cx.aswin.boxlore.core.designsystem.briefing.briefingHeadlineStyle
import cx.aswin.boxlore.core.designsystem.briefing.briefingRegionLabel
import cx.aswin.boxlore.core.designsystem.briefing.briefingTextStyle
import cx.aswin.boxlore.core.designsystem.components.BoxloreModalBottomSheet as ModalBottomSheet
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.model.Briefing
import cx.aswin.boxlore.core.prefs.BriefingEdition
import java.net.URI

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BriefingPreferencesSheet(defaultEdition: String, onSelect: (String) -> Unit, onDismiss: () -> Unit) {
    TrackScreenView("briefing_preferences")
    val scheme = MaterialTheme.colorScheme
    val editions = listOf(BriefingEdition.FOLLOW_APP) + BriefingEdition.regions
    // Opens in full, so the last choice and Done are never below the fold.
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = scheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(stringResource(R.string.briefing_default_region), Modifier.padding(horizontal = 8.dp), style = briefingHeadlineStyle(26, 32))
            Text(
                stringResource(R.string.briefing_default_region_description),
                Modifier.padding(start = 8.dp, top = 8.dp, end = 8.dp, bottom = 18.dp),
                color = scheme.onSurfaceVariant,
                style = briefingTextStyle(15, 21, GoogleSansWeight.regular),
            )
            // One choice list, read out as one.
            Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(ROW_GAP)) {
                editions.forEachIndexed { index, edition ->
                    val chosen = edition == defaultEdition
                    val container by animateColorAsState(if (chosen) scheme.primaryContainer else scheme.surfaceContainerHigh, label = "briefEditionRow")
                    Surface(
                        modifier = Modifier.fillMaxWidth().selectable(selected = chosen, role = Role.RadioButton, onClick = { onSelect(edition) }),
                        shape = sheetRowShape(index, editions.size, chosen),
                        color = container,
                        contentColor = if (chosen) scheme.onPrimaryContainer else scheme.onSurface,
                    ) {
                        Row(Modifier.heightIn(min = 58.dp).padding(start = 20.dp, top = 10.dp, end = 18.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                stringResource(if (edition == BriefingEdition.FOLLOW_APP) R.string.briefing_follow_app_region else briefingRegionLabel(edition)),
                                modifier = Modifier.weight(1f),
                                style = briefingTextStyle(16, 22, if (chosen) GoogleSansWeight.semiBold else GoogleSansWeight.regular),
                            )
                            RadioButton(selected = chosen, onClick = null)
                        }
                    }
                }
            }
            TextButton(onDismiss, modifier = Modifier.align(Alignment.End).padding(top = 8.dp)) { Text(stringResource(R.string.briefing_done)) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BriefingSourcesSheet(briefing: Briefing, onDismiss: () -> Unit) {
    TrackScreenView("briefing_sources")
    val uriHandler = LocalUriHandler.current
    val scheme = MaterialTheme.colorScheme
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = scheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(stringResource(R.string.briefing_sources), Modifier.padding(start = 8.dp, end = 8.dp, bottom = 18.dp), style = briefingHeadlineStyle(26, 32))
            // The title stays put while a long list scrolls.
            LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(ROW_GAP)) {
                itemsIndexed(briefing.sources) { index, source ->
                    Surface(
                        onClick = {
                            AnalyticsHelper.trackDailyBriefingInteraction("source_clicked", briefing.region, briefing.date, mapOf("source_title" to source.title, "source_url" to source.url))
                            uriHandler.openUri(source.url)
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = sheetRowShape(index, briefing.sources.size),
                        color = scheme.surfaceContainerHigh,
                        contentColor = scheme.onSurface,
                    ) {
                        Row(Modifier.heightIn(min = 76.dp).padding(start = 20.dp, top = 14.dp, end = 20.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(getDomainName(source.url), color = scheme.primary, style = briefingTextStyle(13, 18, GoogleSansWeight.regular))
                                Text(source.title, style = briefingTextStyle(16, 22, GoogleSansWeight.regular))
                            }
                            Icon(Icons.Rounded.ArrowOutward, null, Modifier.padding(start = 12.dp).size(20.dp))
                        }
                    }
                }
            }
        }
    }
}

/** Rows of one list: round at the list's ends, tight where they meet, and the [chosen] one round all over. */
@Composable
private fun sheetRowShape(index: Int, count: Int, chosen: Boolean = false): Shape {
    val top by animateDpAsState(if (chosen || index == 0) ROW_ROUND else ROW_TIGHT, label = "briefRowTop")
    val bottom by animateDpAsState(if (chosen || index == count - 1) ROW_ROUND else ROW_TIGHT, label = "briefRowBottom")
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}

private val ROW_GAP = 3.dp
private val ROW_ROUND = 28.dp
private val ROW_TIGHT = 8.dp

/** The source's site, such as "bbc.co.uk"; the address itself when it can't be read. */
internal fun getDomainName(url: String): String = try {
    val domain = URI(url).host ?: ""
    if (domain.startsWith("www.")) domain.substring(4) else domain
} catch (e: Exception) {
    url
}
