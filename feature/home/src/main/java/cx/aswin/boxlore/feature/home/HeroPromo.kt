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
import cx.aswin.boxlore.core.catalog.campaign.CampaignHeroOutcome
import cx.aswin.boxlore.core.catalog.campaign.CampaignHeroPart
import cx.aswin.boxlore.core.catalog.campaign.CampaignHeroPosition
import cx.aswin.boxlore.core.catalog.campaign.CampaignLineup
import cx.aswin.boxlore.core.catalog.campaign.CampaignPresence
import cx.aswin.boxlore.core.catalog.campaign.CampaignSurface
import cx.aswin.boxlore.core.catalog.campaign.ShownCampaign
import cx.aswin.boxlore.feature.home.components.HeroPromoPlays

/**
 * The campaign slide in the Home hero, all from the campaign's payload: its artwork, already decoded
 * with its colours, label, title, optional body, call to action, colour seed and the parts it draws
 * ([show]). It changes only at a presentation boundary, like the campaign it comes from.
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
    /** How many times [HeroPromoArt.motion] plays before it rests on the still, 1 to 3. */
    val loops: Int = 1,
    /** The listener's rules moved the slide to the hero's last page ([CampaignHeroOutcome.END]). */
    val atEnd: Boolean = false,
    /** Where the slide's × sends it; null draws no × (it would change nothing). */
    val closesTo: CampaignHeroOutcome? = null,
    /** The parts the payload draws over the art; screen readers hear [label], [title] and [body] whether drawn or not. */
    val show: Set<CampaignHeroPart> = CampaignHeroPart.ALL,
    /** Where [HeroPromoArt.wide]'s subject sits, 0 to 1 across and down. */
    val wideFocusX: Float = 0.5f,
    val wideFocusY: Float = 0.5f,
) {
    /** The parts drawn: [show], less a body the payload doesn't have. */
    val drawn: Set<CampaignHeroPart> get() = if (body.isNullOrBlank()) show - CampaignHeroPart.BODY else show

    /** The words screen readers hear for the slide, in reading order. */
    val spokenWords: List<String> get() = listOfNotNull(label, title, body?.takeIf { it.isNotBlank() })

    /**
     * Whether a word screen readers hear is not drawn on a card that is [short] (a short card drops the
     * body), so the card names all of them itself.
     */
    fun hidesWords(short: Boolean = false): Boolean {
        val parts = drawn
        val bodyHidden = !body.isNullOrBlank() && (CampaignHeroPart.BODY !in parts || short)
        return CampaignHeroPart.LABEL !in parts || CampaignHeroPart.TITLE !in parts || bodyHidden
    }

    companion object {
        /**
         * The hero slide of [campaign] drawn with [art] where [presence] puts it, or null when it has no
         * hero entry, its art is not decoded, or the listener's rules took it out of the hero. Without a
         * presence (previews, tests) it sits at its payload position with no ×.
         */
        fun from(campaign: ActiveCampaign?, art: HeroPromoArt?, presence: CampaignPresence? = null): HeroPromoUi? {
            val hero = campaign?.hero ?: return null
            val shown = presence?.takeIf { it.key == campaign.key }
            if (presence != null && shown?.heroShown != true) return null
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
                atEnd = shown?.hero == CampaignHeroOutcome.END,
                closesTo = shown?.heroOnClose?.takeIf { it != shown.hero },
                show = hero.show,
                wideFocusX = hero.wideFocus.x.toFloat(),
                wideFocusY = hero.wideFocus.y.toFloat(),
            )
        }
    }
}

/**
 * The hero slide with what opening it ([onOpen]), its first showing with Home resumed ([onShown]),
 * becoming the main card with Home resumed ([onSeen]) and its × ([onClose]) do, and whether its
 * animation has had its one play ([plays]).
 */
@Stable
class HeroPromo(
    val ui: HeroPromoUi,
    val onOpen: () -> Unit,
    val onShown: () -> Unit = {},
    val plays: HeroPromoPlays = HeroPromoPlays(),
    val onSeen: () -> Unit = {},
    val onClose: () -> Unit = {},
)

/** The campaign slide Home's hero shows; null while no campaign with a hero entry is showing. */
val LocalHeroPromo = staticCompositionLocalOf<HeroPromo?> { null }

/** True while the active campaign's slide waits for its art to decode: coming, not gone. */
val LocalHeroPromoPending = staticCompositionLocalOf { false }

/** Whether the slide of [lineup]'s hero campaign still waits for its art ([HeroPromoArtCache.pending]); a snapshot read. */
internal fun heroPromoPending(lineup: CampaignLineup): Boolean = HeroPromoArtCache.pending(lineup.hero?.campaign?.let(HeroPromoArtCache::keyOf))

/**
 * The hero slide of the campaign shown since the last presentation boundary ([boundary]), where
 * [presence] puts it, opening its page, reporting its showing for the hero entry and its sessions, and taking its ×.
 * Null without a campaign hero, once the listener's rules took it out of the hero, and until its art
 * is decoded at card size, so the slide never draws without it; art that fails to decode leaves the
 * slide out.
 */
@Composable
internal fun rememberHeroPromo(campaign: ActiveCampaign?, presence: CampaignPresence?, actions: HomeCampaignActions, boundary: Int = 0): HeroPromo? {
    val current by rememberUpdatedState(actions)
    val key = campaign?.let(HeroPromoArtCache::keyOf)
    val art = rememberHeroPromoArt(campaign, key)
    // A new slide each boundary, so a hero that stays the main card across one still counts the new session.
    return remember(campaign, art, presence, boundary) {
        HeroPromoUi.from(campaign, art, presence)?.let { ui ->
            HeroPromo(
                ui,
                onOpen = { current.onOpen(CampaignEntry.HERO) },
                onShown = { current.onShown(CampaignEntry.HERO) },
                // The played mark outlives Home's screen, so coming back never plays the slide again.
                plays = key?.let { HeroPromoArtCache.plays(it, ui.loops) } ?: HeroPromoPlays(),
                onSeen = { current.onHeroSeen() },
                onClose = { current.onClose(CampaignSurface.HERO) },
            )
        }
    }
}

/** The hero slide of [lineup]'s hero campaign, with what [actionsFor] it do. */
@Composable
internal fun rememberHeroPromo(lineup: CampaignLineup, actionsFor: (ShownCampaign) -> HomeCampaignActions): HeroPromo? {
    val hero = lineup.hero
    val actions = remember(hero, actionsFor) { hero?.let(actionsFor) ?: HomeCampaignActions() }
    return rememberHeroPromo(hero?.campaign, hero?.presence, actions, lineup.number)
}

/** [campaign]'s hero art: at once when already decoded, otherwise once decoded off the main thread. */
@Composable
private fun rememberHeroPromoArt(campaign: ActiveCampaign?, key: String?): HeroPromoArt? {
    val hero = campaign?.hero
    // The largest card (Marquee's, across a phone's whole width and most of its height) is never longer than the display.
    val metrics = LocalResources.current.displayMetrics
    val cardSide = maxOf(metrics.widthPixels, metrics.heightPixels)
    var art by remember(key) { mutableStateOf(key?.let(HeroPromoArtCache::get)) }
    LaunchedEffect(key) {
        if (key != null && hero != null && art == null) art = HeroPromoArtCache.load(key, hero.artwork, cardSide, hero.animation, hero.animatedWebp, hero.loops, hero.wideArtwork)
    }
    return art
}
