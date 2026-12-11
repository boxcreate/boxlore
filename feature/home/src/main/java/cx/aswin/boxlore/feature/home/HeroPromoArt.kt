package cx.aswin.boxlore.feature.home

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.scale
import cx.aswin.boxlore.core.catalog.campaign.ActiveCampaign
import cx.aswin.boxlore.core.designsystem.theme.ArtworkPalette
import cx.aswin.boxlore.core.designsystem.theme.artworkPaletteOf
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The campaign slide's artwork, decoded at card size before the slide shows, with the palette its
 * colours and Marquee's top bar take from it ([ArtworkPalette.average] is the art's tone; null for art
 * with no meaningful colour). Every hero style draws it from its first frame.
 */
@Immutable
class HeroPromoArt(val image: ImageBitmap, val palette: ArtworkPalette?)

/**
 * Decodes the campaign hero art once per stored file and keeps the last one, so Home draws the slide
 * at once when the listener comes back to it. A file that fails to decode is remembered as failed:
 * the slide stays out until the campaign changes.
 */
internal object HeroPromoArtCache {
    private class Entry(val key: String, val art: HeroPromoArt?)

    @Volatile private var last: Entry? = null

    /** The cache key for [campaign]'s hero art, or null when it has none. */
    fun keyOf(campaign: ActiveCampaign): String? = campaign.hero?.let { "${campaign.key.digest}|${it.artwork.path}" }

    /** The art decoded for [key], or null while it is not decoded or failed. */
    fun get(key: String): HeroPromoArt? = last?.takeIf { it.key == key }?.art

    /** The art for [key], decoding [file] off the main thread the first time; null when it fails. */
    suspend fun load(key: String, file: File, cardSidePx: Int): HeroPromoArt? {
        last?.takeIf { it.key == key }?.let { return it.art }
        val art = withContext(Dispatchers.Default) { decodeHeroPromoArt(file, cardSidePx) }
        last = Entry(key, art)
        return art
    }
}

/**
 * [file] decoded so its shorter side is at most [cardSidePx] (so a hostile image cannot allocate a
 * huge bitmap), with its palette; null when it does not decode.
 */
internal fun decodeHeroPromoArt(file: File, cardSidePx: Int): HeroPromoArt? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    val shorter = minOf(bounds.outWidth, bounds.outHeight)
    if (shorter <= 0 || cardSidePx <= 0) return null
    var sample = 1
    while (shorter / (sample * 2) >= cardSidePx) sample *= 2
    val options = BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    val decoded = runCatching { BitmapFactory.decodeFile(file.path, options) }.getOrNull() ?: return null
    val bitmap = decoded.scaledToShorterSide(cardSidePx)
    bitmap.prepareToDraw()
    return HeroPromoArt(bitmap.asImageBitmap(), artworkPaletteOf(bitmap))
}

private fun Bitmap.scaledToShorterSide(side: Int): Bitmap {
    val shorter = minOf(width, height)
    if (shorter <= side) return this
    val factor = side.toFloat() / shorter
    val scaled = scale((width * factor).roundToInt().coerceAtLeast(1), (height * factor).roundToInt().coerceAtLeast(1))
    if (scaled !== this) recycle()
    return scaled
}
