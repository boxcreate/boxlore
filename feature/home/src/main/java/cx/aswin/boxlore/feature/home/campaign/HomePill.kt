package cx.aswin.boxlore.feature.home.campaign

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
import androidx.compose.ui.graphics.ImageBitmap
import com.airbnb.lottie.LottieComposition
import cx.aswin.boxlore.core.catalog.campaign.ActiveCampaign
import cx.aswin.boxlore.core.catalog.campaign.CampaignEntry
import cx.aswin.boxlore.core.catalog.campaign.CampaignPresence
import cx.aswin.boxlore.core.catalog.campaign.CampaignSurface
import cx.aswin.boxlore.feature.home.HomeCampaignActions
import cx.aswin.boxlore.feature.home.components.HeroPromoPlays
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A pill image decoded for drawing: its still and, when the arm-time check kept it, its animation. */
@Immutable
class PillImage(val still: ImageBitmap, val animation: LottieComposition?)

/** A part of the pill in the light theme and, when the payload has one, the dark theme. */
@Immutable
class PillImages(val light: PillImage, val dark: PillImage?) {
    fun forTheme(dark: Boolean): PillImage = if (dark) this.dark ?: light else light
}

/** The pill's art and thumbnail, decoded before the pill shows; never a skeleton or a broken image. */
@Immutable
class HomePillArt(val art: PillImages?, val thumbnail: PillImages?)

/**
 * The Home pill of the active campaign: what to draw ([pill], [art]), whether its animation has had
 * its one play in this run ([plays]), and what opening it, its first showing and its × do.
 */
@Stable
class HomePill(
    val key: String,
    val pill: ActiveCampaign.Pill,
    val art: HomePillArt,
    val plays: HeroPromoPlays,
    val onOpen: () -> Unit,
    val onShown: () -> Unit,
    val onClose: () -> Unit,
)

/** The pill Home shows below Your shows; null while the active campaign shows none. */
val LocalHomePill = staticCompositionLocalOf<HomePill?> { null }

/**
 * The active campaign's pill while [presence] shows it, opening its page, reporting its showing and
 * taking its ×; null until its art is decoded (art that fails to decode leaves it out).
 */
@Composable
internal fun rememberHomePill(campaign: ActiveCampaign?, presence: CampaignPresence?, actions: HomeCampaignActions): HomePill? {
    val current by rememberUpdatedState(actions)
    val pill = campaign?.pill?.takeIf { presence?.key == campaign.key && presence.pill }
    val key = campaign?.let { HomePillArtCache.keyOf(it) }?.takeIf { pill != null }
    var art by remember(key) { mutableStateOf(key?.let(HomePillArtCache::get)) }
    LaunchedEffect(key) {
        if (key != null && pill != null && art == null) art = HomePillArtCache.load(key, pill)
    }
    val decoded = art
    return remember(key, decoded) {
        if (pill == null || key == null || decoded == null) return@remember null
        HomePill(
            key = key,
            pill = pill,
            art = decoded,
            // Kept per campaign version apart from the decoded art: the animation plays once in this run, even after A, B, A.
            plays = HomePillArtCache.plays(key),
            onOpen = { current.onOpen(CampaignEntry.PILL) },
            onShown = { current.onShown(CampaignEntry.PILL) },
            onClose = { current.onClose(CampaignSurface.PILL) },
        )
    }
}

/**
 * Decodes the pill's files once per campaign version and keeps the last, so coming back to Home, a
 * resize or a fold never decodes it again. Whether its animation has played ([HeroPromoPlays]) is
 * kept per key for the last few keys, apart from the one decoded art, so a campaign that comes back
 * (A, B, A) never plays again. A pill whose still fails to decode is remembered as failed: it stays
 * out until the campaign changes.
 */
internal object HomePillArtCache {
    private class Entry(val key: String, val art: HomePillArt?)

    @Volatile private var last: Entry? = null

    private val plays = object : LinkedHashMap<String, HeroPromoPlays>(PLAYS_KEPT, LOAD_FACTOR, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, HeroPromoPlays>?) = size > PLAYS_KEPT
    }

    /** The longest side a pill still is decoded at: its widest allowed art. */
    private const val MAX_PILL_PX = 2048
    private const val PLAYS_KEPT = 8
    private const val LOAD_FACTOR = 0.75f

    fun keyOf(campaign: ActiveCampaign): String? = campaign.pill?.let { pill -> "${campaign.key.digest}|${pill.files.joinToString("|") { it.path }}" }

    fun get(key: String): HomePillArt? = last?.takeIf { it.key == key }?.art

    /** Whether [key]'s animation has played in this run of the app; the same object for the same key. */
    fun plays(key: String): HeroPromoPlays = synchronized(plays) { plays.getOrPut(key, ::HeroPromoPlays) }

    suspend fun load(key: String, pill: ActiveCampaign.Pill): HomePillArt? {
        last?.takeIf { it.key == key }?.let { return it.art }
        val art = withContext(Dispatchers.Default) { decode(pill) }
        last = Entry(key, art)
        return art
    }

    /** Lottie's own cache is skipped: this one keeps the last decode, so an older version's pictures are let go. */
    private fun decode(pill: ActiveCampaign.Pill): HomePillArt? {
        fun image(still: File, lottie: File?, pictures: CampaignPictureLimits): PillImage? =
            PillImage(
                still = CampaignArtFiles.readStill(still, MAX_PILL_PX) ?: return null,
                animation = lottie?.let { CampaignArtFiles.readAnimation(it, cacheKey = null, pictures) },
            )
        fun images(files: ActiveCampaign.PillFiles, pictures: CampaignPictureLimits): PillImages? =
            PillImages(
                light = image(files.still, files.lottie, pictures) ?: return null,
                dark = files.darkStill?.let { image(it, files.darkLottie, pictures) ?: return null },
            )
        return HomePillArt(
            art = pill.art?.let { images(it, CampaignPictureLimits.ART) ?: return null },
            thumbnail = pill.thumbnail?.let { images(it, CampaignPictureLimits.THUMBNAIL) ?: return null },
        )
    }
}
