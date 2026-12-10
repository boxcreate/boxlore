package cx.aswin.boxlore.feature.home

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import cx.aswin.boxlore.core.catalog.campaign.ActiveCampaign
import cx.aswin.boxlore.core.catalog.campaign.CampaignHeroPosition
import java.io.File

/**
 * The campaign slide in the Home hero, all from the campaign's payload: its stored artwork (no words
 * drawn in it), label, title, optional body, call to action and colour seed. It changes only at a
 * presentation boundary, like the campaign it comes from.
 */
@Immutable
data class HeroPromoUi(
    /** The campaign spec's digest: a new one is new content. */
    val key: String,
    val artwork: File,
    /** Where the art's subject sits, 0 to 1 across and down; every crop keeps it in view. */
    val focusX: Float,
    val focusY: Float,
    /** An optional colour seed, as `0xRRGGBB`. */
    val seed: Int?,
    val label: String,
    val title: String,
    val body: String?,
    val cta: String,
    val position: CampaignHeroPosition,
) {
    /** The artwork as Coil and the palette picker load it. */
    val artworkPath: String get() = artwork.absolutePath

    companion object {
        /** The hero slide of [campaign], or null when it has no hero entry. */
        fun from(campaign: ActiveCampaign?): HeroPromoUi? {
            val hero = campaign?.hero ?: return null
            return HeroPromoUi(
                key = campaign.key.digest,
                artwork = hero.artwork,
                focusX = hero.focus.x.toFloat(),
                focusY = hero.focus.y.toFloat(),
                seed = hero.seed,
                label = hero.label,
                title = hero.title,
                body = hero.body,
                cta = hero.cta,
                position = hero.position,
            )
        }
    }
}

/** The hero slide with what opening it ([onOpen]) and its first showing with Home resumed ([onShown]) do. */
@Stable
class HeroPromo(val ui: HeroPromoUi, val onOpen: () -> Unit, val onShown: () -> Unit = {})

/** The campaign slide Home's hero shows; null while no campaign with a hero entry is showing. */
val LocalHeroPromo = staticCompositionLocalOf<HeroPromo?> { null }
