package cx.aswin.boxlore.feature.settings.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.analytics.TrackScreenView
import cx.aswin.boxlore.core.prefs.FullPlayerStyle
import cx.aswin.boxlore.feature.settings.R
import cx.aswin.boxlore.feature.settings.components.SettingsGroup
import cx.aswin.boxlore.feature.settings.components.SettingsPicture
import cx.aswin.boxlore.feature.settings.components.SettingsPictureRow
import cx.aswin.boxlore.feature.settings.components.SettingsPictureTile
import cx.aswin.boxlore.feature.settings.components.SettingsScaffold
import cx.aswin.boxlore.feature.settings.components.SettingsSwitchRow
import cx.aswin.boxlore.feature.settings.components.SettingsTileSection

/** Player: the full player's style as picture tiles, then the miniplayer's seek buttons. */
@Composable
internal fun AppearancePlayerPage(state: AppearanceUiState, actions: AppearanceActions, playerPreview: AppearancePlayerPreview?, onBack: () -> Unit) {
    TrackScreenView("appearance_player")
    SettingsScaffold(title = stringResource(R.string.settings_page_player), onBack = onBack) {
        PlayerStyleSection(state.fullPlayerStyle, actions.onSetFullPlayerStyle, playerPreview)
        SettingsGroup(title = stringResource(R.string.settings_player_miniplayer_title)) {
            SettingsSwitchRow(
                title = stringResource(R.string.settings_player_seek_buttons),
                supportingText = stringResource(R.string.settings_player_seek_buttons_description),
                checked = state.miniPlayerSeekButtonsEnabled,
                onCheckedChange = actions.onSetMiniPlayerSeekButtonsEnabled,
                icon = Icons.Rounded.Replay,
            )
        }
    }
}

private data class PlayerStyleOption(val key: String, val label: Int, val description: Int)

private val PlayerStyleOptions = listOf(
    PlayerStyleOption(FullPlayerStyle.STANDARD, R.string.player_style_standard, R.string.player_style_standard_description),
    PlayerStyleOption(FullPlayerStyle.SHAPES, R.string.player_style_shapes, R.string.player_style_shapes_description),
    PlayerStyleOption(FullPlayerStyle.STACK, R.string.player_style_stack, R.string.player_style_stack_description),
    PlayerStyleOption(FullPlayerStyle.HEADLINE, R.string.player_style_headline, R.string.player_style_headline_description),
    PlayerStyleOption(FullPlayerStyle.STAGE, R.string.player_style_stage, R.string.player_style_stage_description),
    PlayerStyleOption(FullPlayerStyle.WHEEL, R.string.player_style_wheel, R.string.player_style_wheel_description),
    PlayerStyleOption(FullPlayerStyle.BUNPOD, R.string.player_style_bunpod, R.string.player_style_bunpod_description),
)

/** The name listeners see for a stored player style. */
internal fun playerStyleName(style: String): Int = PlayerStyleOptions.first { it.key == FullPlayerStyle.sanitize(style) }.label

/**
 * The full player's styles as a scrolling row of picture tiles drawn from the real players, then the
 * picked style's look: two live phones, one playing and one showing what sets the style apart.
 */
@Composable
internal fun PlayerStyleSection(selected: String, onSelect: (String) -> Unit, preview: AppearancePlayerPreview? = null) {
    val current = FullPlayerStyle.sanitize(selected)
    val drawn = rememberDrawnPictures(PlayerStyleOptions.size)
    SettingsTileSection(title = stringResource(R.string.player_style_title), footer = stringResource(R.string.player_style_footer)) {
        SettingsPictureRow(PlayerStyleOptions, selectedIndex = PlayerStyleOptions.indexOfFirst { it.key == current }) { option, modifier, _ ->
            SettingsPictureTile(
                label = stringResource(option.label),
                description = stringResource(option.description),
                selected = current == option.key,
                onClick = { onSelect(option.key) },
                modifier = modifier,
            ) {
                PlayerStage(Modifier.height(PlayerPictureHeight)) {
                    if (preview != null && PlayerStyleOptions.indexOf(option) < drawn) preview(option.key, false, false, Modifier.fillMaxSize())
                }
            }
        }
    }
    if (preview != null) PlayerLookCard(current, preview)
    if (current == FullPlayerStyle.BUNPOD) BunpodCredit()
}

@Composable
private fun BunpodCredit() {
    val uriHandler = LocalUriHandler.current
    TextButton(onClick = { uriHandler.openUri("https://github.com/kamranbekirovyz/bunpod") }, modifier = Modifier.padding(start = 4.dp)) {
        Text(stringResource(R.string.player_style_credit), style = MaterialTheme.typography.labelLarge)
    }
}

/** Whole phones in the tiles, big enough to tell the controls apart. */
private val PlayerPictureHeight = 360.dp
private val PlayerLookMaxHeight = 460.dp

/** The players are full screens, so they are drawn one a frame instead of all at once as the page opens. */
@Composable
private fun rememberDrawnPictures(count: Int): Int {
    var drawn by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(count) { while (drawn < count) withFrameNanos { drawn++ } }
    return drawn
}

/** The quiet ground a phone stands on. */
@Composable
private fun PlayerStage(modifier: Modifier, content: @Composable () -> Unit) {
    SettingsPicture(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHighest).then(modifier).padding(vertical = 14.dp, horizontal = 12.dp)) { content() }
}

@Composable
private fun PlayerLookCard(style: String, preview: AppearancePlayerPreview) {
    val name = stringResource(playerStyleName(style))
    val description = stringResource(R.string.player_style_preview_description, name)
    SettingsTileSection(title = stringResource(R.string.player_style_look_title, name)) {
        Surface(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = description }, shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            SettingsPicture(Modifier.fillMaxWidth()) {
                BoxWithConstraints(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                    val height = ((maxWidth - PhoneGap) / 2 / PhoneShape).coerceAtMost(PlayerLookMaxHeight)
                    Row(Modifier.height(height), horizontalArrangement = Arrangement.spacedBy(PhoneGap, Alignment.CenterHorizontally)) {
                        listOf(false, true).forEach { special ->
                            // A new style is a new phone, so nothing of the last one melts into it.
                            key(style, special) { preview(style, special, true, Modifier.fillMaxHeight().aspectRatio(PhoneShape, matchHeightConstraintsFirst = true)) }
                        }
                    }
                }
            }
        }
    }
}

private val PhoneGap = 14.dp

/** The previewed phone's width over its height. */
private const val PhoneShape = 412f / 880f
