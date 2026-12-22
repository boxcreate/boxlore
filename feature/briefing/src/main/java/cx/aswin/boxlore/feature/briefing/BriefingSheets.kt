package cx.aswin.boxlore.feature.briefing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.analytics.AnalyticsHelper
import cx.aswin.boxlore.core.designsystem.R
import cx.aswin.boxlore.core.designsystem.analytics.TrackScreenView
import cx.aswin.boxlore.core.designsystem.briefing.briefingRegionLabel
import cx.aswin.boxlore.core.designsystem.components.BoxloreModalBottomSheet as ModalBottomSheet
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.designsystem.theme.rememberGoogleSansFamily
import cx.aswin.boxlore.core.model.Briefing
import cx.aswin.boxlore.core.prefs.BriefingEdition
import java.net.URI

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BriefingPreferencesSheet(defaultEdition: String, onSelect: (String) -> Unit, onDismiss: () -> Unit) {
    TrackScreenView("briefing_preferences")
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 12.dp)) {
            Text(stringResource(R.string.briefing_default_region), style = briefingSheetHeadline())
            Text(stringResource(R.string.briefing_default_region_description), modifier = Modifier.padding(top = 8.dp, bottom = 16.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            // One choice list, read out as one, like boxlore's other region picker: solid rows, the chosen one filled, the radio at the end.
            Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                (listOf(BriefingEdition.FOLLOW_APP) + BriefingEdition.regions).forEach { edition ->
                    val selected = edition == defaultEdition
                    val scheme = MaterialTheme.colorScheme
                    Surface(
                        modifier = Modifier.fillMaxWidth().selectable(selected = selected, role = Role.RadioButton, onClick = { onSelect(edition) }),
                        shape = MaterialTheme.shapes.large,
                        color = if (selected) scheme.primaryContainer else scheme.surfaceContainerHigh,
                        contentColor = if (selected) scheme.onPrimaryContainer else scheme.onSurface,
                    ) {
                        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                stringResource(if (edition == BriefingEdition.FOLLOW_APP) R.string.briefing_follow_app_region else briefingRegionLabel(edition)),
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            RadioButton(selected = selected, onClick = null)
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
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 24.dp, vertical = 16.dp)) {
            Text(stringResource(R.string.briefing_sources), style = briefingSheetHeadline(), modifier = Modifier.padding(bottom = 16.dp))
            // The title stays put while a long list scrolls.
            LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(briefing.sources) { source ->
                    Surface(onClick = {
                        AnalyticsHelper.trackDailyBriefingInteraction("source_clicked", briefing.region, briefing.date, mapOf("source_title" to source.title, "source_url" to source.url))
                        uriHandler.openUri(source.url)
                    }, color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(getDomainName(source.url), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                Text(source.title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp))
                            }
                            Icon(Icons.Rounded.ArrowOutward, null, Modifier.padding(start = 12.dp).size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

/**
 * The Brief sheets' headline: headlineSmall drawn bold. The theme's styles carry their weight in the
 * font, so the font itself is taken at the bold weight.
 */
@Composable
private fun briefingSheetHeadline(): TextStyle = MaterialTheme.typography.headlineSmall.copy(
    fontFamily = rememberGoogleSansFamily(GoogleSansWeight.bold.weight),
    fontWeight = GoogleSansWeight.bold,
)

/** The source's site, such as "bbc.co.uk"; the address itself when it can't be read. */
internal fun getDomainName(url: String): String = try {
    val domain = URI(url).host ?: ""
    if (domain.startsWith("www.")) domain.substring(4) else domain
} catch (e: Exception) {
    url
}
