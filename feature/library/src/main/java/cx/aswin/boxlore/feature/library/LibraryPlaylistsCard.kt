package cx.aswin.boxlore.feature.library

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

/**
 * The Library hub's Playlists layer: [coverUrls] are the first playlists' covers. The hub shows it
 * only when the app passes one, as its last layer.
 */
data class LibraryPlaylistsCard(val coverUrls: List<String> = emptyList(), val onClick: () -> Unit)

/**
 * The colour of Playlists' own pages: the primary container a quarter of the way deeper. It follows
 * every theme (brand, preset, wallpaper, light, dark and Pure), with [ColorScheme.onPrimaryContainer] on it.
 */
internal fun ColorScheme.playlistsCardContainer(): Color {
    // Away from the card's text colour: toward primary in light themes, toward the page in dark ones.
    val deeper = if (primary.luminance() < primaryContainer.luminance()) primary else surface
    return lerp(primaryContainer, deeper, PLAYLISTS_TONE_SHIFT)
}

private const val PLAYLISTS_TONE_SHIFT = 0.25f
