package cx.aswin.boxlore.feature.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalResources
import cx.aswin.boxlore.core.catalog.campaign.ActiveCampaign
import cx.aswin.boxlore.core.catalog.campaign.CampaignEntry
import cx.aswin.boxlore.core.catalog.campaign.CampaignHeroPosition
import cx.aswin.boxlore.feature.home.components.HeroPromoPlays

/**
 * The campaign slide in the Home hero, all from the campaign's payload: its artwork (no words drawn
 * in it), already decoded with its colours, label, title, optional body, call to action and colour
 * seed. It changes only at a presentation boundary, like the campaign it comes from.
 */
@Immutable
data class HeroPromoUi(
    /** The campaign spec's digest: a new one is new content. */
    val key: String,
    val art: HeroPromoArt,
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
    /** How many times [HeroPromoArt.animation] plays before it rests on the still, 1 to 3. */
    val loops: Int = 1,
) {
    companion object {
        /** The hero slide of [campaign] drawn with [art], or null when it has no hero entry or its art is not decoded. */
        fun from(campaign: ActiveCampaign?, art: HeroPromoArt?): HeroPromoUi? {
            val hero = campaign?.hero ?: return null
            return HeroPromoUi(
                key = campaign.key.digest,
                art = art ?: return null,
                focusX = hero.focus.x.toFloat(),
                focusY = hero.focus.y.toFloat(),
                seed = hero.seed,
                label = hero.label,
                title = hero.title,
                body = hero.body,
                cta = hero.cta,
                position = hero.position,
                loops = hero.loops,
            )
        }
    }
}

/**
 * The hero slide with what opening it ([onOpen]) and its first showing with Home resumed ([onShown])
 * do, and whether its animation has had its one play ([plays]).
 */
@Stable
class HeroPromo(val ui: HeroPromoUi, val onOpen: () -> Unit, val onShown: () -> Unit = {}, val plays: HeroPromoPlays = HeroPromoPlays())

/** The campaign slide Home's hero shows; null while no campaign with a hero entry is showing. */
val LocalHeroPromo = staticCompositionLocalOf<HeroPromo?> { null }

/** True while the active campaign's slide waits for its art to decode: coming, not gone. */
val LocalHeroPromoPending = staticCompositionLocalOf { false }

/** Whether [campaign]'s slide still waits for its art ([HeroPromoArtCache.pending]); a snapshot read. */
internal fun heroPromoPending(campaign: ActiveCampaign?): Boolean = HeroPromoArtCache.pending(campaign?.let(HeroPromoArtCache::keyOf))

/**
 * The hero slide of the campaign shown since the last presentation boundary, opening its page and
 * reporting its showing for the hero entry. Null without a campaign hero, and until its art is
 * decoded at card size, so the slide never draws without it; art that fails to decode leaves the
 * slide out.
 */
@Composable
internal fun rememberHeroPromo(campaign: ActiveCampaign?, onOpen: (CampaignEntry) -> Unit, onShown: (CampaignEntry) -> Unit): HeroPromo? {
    val open by rememberUpdatedState(onOpen)
    val shown by rememberUpdatedState(onShown)
    val key = campaign?.let(HeroPromoArtCache::keyOf)
    val art = rememberHeroPromoArt(campaign, key)
    return remember(campaign, art) {
        HeroPromoUi.from(campaign, art)?.let { ui ->
            // The played mark outlives Home's screen, so coming back never plays the slide again.
            HeroPromo(ui, onOpen = { open(CampaignEntry.HERO) }, onShown = { shown(CampaignEntry.HERO) }, plays = key?.let(HeroPromoArtCache::plays) ?: HeroPromoPlays())
        }
    }
}

/** [campaign]'s hero art: at once when already decoded, otherwise once decoded off the main thread. */
@Composable
private fun rememberHeroPromoArt(campaign: ActiveCampaign?, key: String?): HeroPromoArt? {
    val file = campaign?.hero?.artwork
    val animation = campaign?.hero?.animation
    // The largest card (Marquee's, across a phone's whole width and most of its height) is never longer than the display.
    val metrics = LocalResources.current.displayMetrics
    val cardSide = maxOf(metrics.widthPixels, metrics.heightPixels)
    var art by remember(key) { mutableStateOf(key?.let(HeroPromoArtCache::get)) }
    LaunchedEffect(key) {
        if (key != null && file != null && art == null) art = HeroPromoArtCache.load(key, file, cardSide, animation)
    }
    return art
}
