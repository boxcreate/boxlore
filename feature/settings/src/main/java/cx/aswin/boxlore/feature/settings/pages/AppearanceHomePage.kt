package cx.aswin.boxlore.feature.settings.pages

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Home
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.analytics.TrackScreenView
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.prefs.HeroCardStyle
import cx.aswin.boxlore.core.prefs.HeroCoverShade
import cx.aswin.boxlore.core.prefs.HeroTideProgress
import cx.aswin.boxlore.feature.settings.R
import cx.aswin.boxlore.feature.settings.components.SettingsGroup
import cx.aswin.boxlore.feature.settings.components.SettingsNavigationRow
import cx.aswin.boxlore.feature.settings.components.SettingsPicture
import cx.aswin.boxlore.feature.settings.components.SettingsPictureGrid
import cx.aswin.boxlore.feature.settings.components.SettingsPictureTile
import cx.aswin.boxlore.feature.settings.components.SettingsScaffold
import cx.aswin.boxlore.feature.settings.components.SettingsSwitchRow
import cx.aswin.boxlore.feature.settings.components.SettingsTileSection

private data class HeroStyleOption(val key: String, val label: Int, val description: Int)

private val HeroStyleOptions = listOf(
    HeroStyleOption(HeroCardStyle.BLOCK, R.string.hero_card_style_block, R.string.hero_card_style_block_description),
    HeroStyleOption(HeroCardStyle.COVER, R.string.hero_card_style_cover, R.string.hero_card_style_cover_description),
    HeroStyleOption(HeroCardStyle.TIDE, R.string.hero_card_style_tide, R.string.hero_card_style_tide_description),
    HeroStyleOption(HeroCardStyle.DUOTONE, R.string.hero_card_style_duotone, R.string.hero_card_style_duotone_description),
    HeroStyleOption(HeroCardStyle.HALO, R.string.hero_card_style_halo, R.string.hero_card_style_halo_description),
    HeroStyleOption(HeroCardStyle.MARQUEE, R.string.hero_card_style_marquee, R.string.hero_card_style_marquee_description),
    HeroStyleOption(HeroCardStyle.HEADLINE, R.string.hero_card_style_headline, R.string.hero_card_style_headline_description),
    HeroStyleOption(HeroCardStyle.BIG_PLAY, R.string.hero_card_style_big_play, R.string.hero_card_style_big_play_description),
    HeroStyleOption(HeroCardStyle.SHAPES, R.string.hero_card_style_shapes, R.string.hero_card_style_shapes_description),
)

/** The colour choice's name and footer for each style. */
private fun heroColorsCopy(style: String): Pair<Int, Int> = when (style) {
    HeroCardStyle.DUOTONE -> R.string.hero_duotone_colors_title to R.string.hero_duotone_colors_footer
    HeroCardStyle.COVER, HeroCardStyle.MARQUEE -> R.string.hero_cover_shade_title to R.string.hero_cover_shade_footer
    else -> R.string.hero_card_colors_title to R.string.hero_card_colors_footer
}

/** How many styles sit side by side in [width]: three on a phone, two when its text is very large, five on wide windows. */
internal fun heroPickerColumns(width: Dp, fontScale: Float): Int = when {
    width >= HeroWidePicker -> 5
    width / fontScale.coerceAtLeast(1f) < HeroNarrowPicker -> 2
    else -> 3
}

private val HeroWidePicker = 560.dp
private val HeroNarrowPicker = 220.dp

/** A Home hero card's width over its height. */
private const val HeroPictureShape = 320f / 416f

/**
 * Home: the picked hero card style large at the top with its Jump back in card, every style at once in
 * a grid drawn from the real cards, the picked style's own options, and the top bar shortcuts.
 */
@Composable
internal fun AppearanceHomePage(
    state: AppearanceUiState,
    actions: AppearanceActions,
    heroPreview: AppearanceHeroPreview?,
    onBack: () -> Unit,
    onOpenRecommendations: () -> Unit = {},
) {
    TrackScreenView("appearance_home")
    val style = HeroCardStyle.sanitize(state.heroCardStyle)
    // The stored choice, unpicked until a colour is chosen: each preview applies its own style's default.
    val storedColors = state.heroCoverShade
    val shade = HeroCoverShade.forStyle(style, storedColors)
    // Marquee is a phone layout; tablets show Cover cards, so the preview does too.
    val tablet = LocalBoxloreWindowLayout.current.usesTabletLayout
    val previewStyle = if (tablet && style == HeroCardStyle.MARQUEE) HeroCardStyle.COVER else style
    SettingsScaffold(title = stringResource(R.string.settings_page_home), onBack = onBack) {
        val picked = HeroStyleOptions.first { it.key == style }
        SettingsTileSection(title = stringResource(R.string.hero_card_style_title), footer = stringResource(R.string.hero_card_style_footer)) {
            AppearanceHeroStage(
                style = previewStyle,
                name = stringResource(picked.label),
                description = stringResource(if (tablet && style == HeroCardStyle.MARQUEE) R.string.hero_card_style_marquee_description_tablet else picked.description),
                coverShade = storedColors,
                heroPreview = heroPreview,
            )
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                SettingsPictureGrid(HeroStyleOptions, heroPickerColumns(maxWidth, LocalDensity.current.fontScale)) { option, modifier ->
                    SettingsPictureTile(
                        label = stringResource(option.label),
                        selected = style == option.key,
                        onClick = { actions.onSetHeroCardStyle(option.key) },
                        modifier = modifier,
                    ) {
                        val size = Modifier.fillMaxWidth().aspectRatio(HeroPictureShape)
                        if (heroPreview != null) SettingsPicture { heroPreview(option.key, storedColors, false, size) } else AppearancePicturePlaceholder(size)
                    }
                }
            }
        }
        // The picked style's own options, whose effect shows in every picture above.
        SettingsTileSection(title = stringResource(R.string.hero_card_look_title, stringResource(picked.label))) {
            AppearanceLookCard {
                // Every style takes the colour choice; Block fills its card with it.
                val (colorsTitle, colorsFooter) = heroColorsCopy(style)
                AppearanceLookChoice(
                    label = stringResource(colorsTitle),
                    help = stringResource(colorsFooter),
                    options = listOf(
                        HeroCoverShade.DARK to stringResource(R.string.hero_cover_shade_dark),
                        HeroCoverShade.ARTWORK to stringResource(R.string.hero_cover_shade_artwork),
                        HeroCoverShade.THEME to stringResource(R.string.hero_cover_shade_theme),
                    ),
                    selected = shade,
                    onSelect = actions.onSetHeroCoverShade,
                )
                // Tide's panel edge is its progress bar, so only it offers the line's shape.
                if (style == HeroCardStyle.TIDE) {
                    AppearanceLookChoice(
                        label = stringResource(R.string.hero_tide_progress_title),
                        help = stringResource(R.string.hero_tide_progress_footer),
                        options = listOf(
                            HeroTideProgress.WAVY to stringResource(R.string.hero_tide_progress_wavy),
                            HeroTideProgress.CIRCLE to stringResource(R.string.hero_tide_progress_circle),
                        ),
                        selected = HeroTideProgress.sanitize(state.heroTideProgress),
                        onSelect = actions.onSetHeroTideProgress,
                    )
                }
            }
        }
        // Home's switchable sections live on Library > Recommendations; this opens the same page.
        SettingsGroup {
            SettingsNavigationRow(
                title = stringResource(R.string.recommendations_title),
                supportingText = stringResource(R.string.recommendations_row_description),
                icon = Icons.Rounded.AutoAwesome,
                onClick = onOpenRecommendations,
            )
        }
        SettingsGroup(title = stringResource(R.string.settings_home_top_bar_title)) {
            SettingsSwitchRow(
                title = stringResource(R.string.settings_home_shortcuts_in_library),
                supportingText = stringResource(R.string.settings_home_shortcuts_in_library_description),
                checked = state.homeShortcutsInLibrary,
                onCheckedChange = actions.onSetHomeShortcutsInLibrary,
                icon = Icons.Rounded.Home,
            )
        }
    }
}
