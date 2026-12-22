package cx.aswin.boxlore.feature.player.v2.styles

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.text.HtmlCompat
import cx.aswin.boxlore.core.designsystem.analytics.TrackScreenView
import cx.aswin.boxlore.core.designsystem.layout.tabletSheetScroll
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.playback.PlaybackRouteState
import cx.aswin.boxlore.feature.player.R
import cx.aswin.boxlore.feature.player.v2.FullPlayerCastHero
import cx.aswin.boxlore.feature.player.v2.FullPlayerCastHeroActions
import cx.aswin.boxlore.feature.player.v2.FullPlayerCastHeroModel
import cx.aswin.boxlore.feature.player.v2.HeroDimensions

/** The episode's notes in full, and the way to its page. */
@Composable
internal fun PlayerNotesSheet(title: String, description: String, colors: ColorScheme, onEpisode: () -> Unit, onDismiss: () -> Unit) {
    TrackScreenView("player_notes")
    val notes = remember(description) { HtmlCompat.fromHtml(description, HtmlCompat.FROM_HTML_MODE_COMPACT).toString().trim() }
    PlayerSheetFrame(colors, onDismiss) {
        Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(1f, fill = false).tabletSheetScroll(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.player_show_notes), Modifier.semantics { heading() }, color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
                Text(title, color = colors.onSurface, style = MaterialTheme.typography.titleLarge, fontWeight = GoogleSansWeight.bold)
                Text(notes.ifEmpty { stringResource(R.string.player_no_notes) }, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
            }
            Button(onEpisode, Modifier.fillMaxWidth().heightIn(min = 56.dp), colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = colors.onPrimary)) {
                Text(stringResource(R.string.player_episode_details), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

/** Volume, another device, the next episode and Stop while the episode plays on a Cast device. */
@Composable
internal fun PlayerCastSheet(route: PlaybackRouteState, canSkipNext: Boolean, colors: ColorScheme, actions: FullPlayerCastHeroActions, onDismiss: () -> Unit) {
    TrackScreenView("player_cast_controls")
    PlayerSheetFrame(colors, onDismiss) {
        BoxWithConstraints(Modifier.fillMaxWidth().tabletSheetScroll().padding(start = 20.dp, end = 20.dp, bottom = 28.dp), contentAlignment = Alignment.Center) {
            FullPlayerCastHero(FullPlayerCastHeroModel(route, HeroDimensions(maxWidth, if (route.canControlVolume) 224.dp else 172.dp), canSkipNext, colors, elevation = 0.dp), actions)
        }
    }
}
