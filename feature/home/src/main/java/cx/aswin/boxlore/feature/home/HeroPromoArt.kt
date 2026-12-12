package cx.aswin.boxlore.feature.home

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.scale
import com.airbnb.lottie.LottieComposition
import com.airbnb.lottie.LottieCompositionFactory
import cx.aswin.boxlore.core.catalog.campaign.ActiveCampaign
import cx.aswin.boxlore.core.designsystem.theme.ArtworkPalette
import cx.aswin.boxlore.core.designsystem.theme.artworkPaletteOf
import cx.aswin.boxlore.feature.home.components.HeroPromoPlays
import java.io.File
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The campaign slide's artwork, decoded at card size before the slide shows, with the palette its
 * colours and Marquee's top bar take from it ([ArtworkPalette.average] is the art's tone; null for art
 * with no meaningful colour). Every hero style draws it from its first frame. [animation], parsed with
 * it, plays over it; null draws the still only.
 */
@Immutable
class HeroPromoArt(
    val image: ImageBitmap,
    val palette: ArtworkPalette?,
    val animation: LottieComposition? = null,
    /** The payload's art for wide cards, decoded alongside; a still only. */
    val wide: ImageBitmap? = null,
    val widePalette: ArtworkPalette? = null,
)

/**
 * Decodes the campaign hero art once per stored file and keeps the last one, so Home draws the slide
 * at once when the listener comes back to it. A file that fails to decode is remembered as failed:
 * the slide stays out until the campaign changes. Whether the slide's animation has had its one play
 * ([HeroPromoPlays]) is kept per key for the last few keys, so it plays once per campaign version in this run of the app.
 */
internal object HeroPromoArtCache {
    private class Entry(val key: String, val art: HeroPromoArt?)

    // Snapshot state, so Home recomposes when a decode lands (or fails) and [pending] changes.
    private var last by mutableStateOf<Entry?>(null)

    /** Each recent key's plays, kept apart from the one decoded art, so a campaign that comes back (A, B, A) doesn't play again. */
    private val plays = object : LinkedHashMap<String, HeroPromoPlays>(PLAYS_KEPT, LOAD_FACTOR, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, HeroPromoPlays>?) = size > PLAYS_KEPT
    }

    /** The cache key for [campaign]'s hero art and animation, or null when it has none. */
    fun keyOf(campaign: ActiveCampaign): String? = campaign.hero?.let { "${campaign.key.digest}|${it.artwork.path}|${it.animation?.path}|${it.wideArtwork?.path}" }

    /**
     * Whether [key]'s art is still to be decoded: the slide is coming, not gone (after the app's process
     * is recreated the cache starts empty), so Home keeps the listener's place for it.
     */
    fun pending(key: String?): Boolean = key != null && last?.key != key

    /** The art decoded for [key], or null while it is not decoded or failed. */
    fun get(key: String): HeroPromoArt? = last?.takeIf { it.key == key }?.art

    /** Whether [key]'s animation has played in this run of the app; the same object for the same key. */
    fun plays(key: String): HeroPromoPlays = synchronized(plays) { plays.getOrPut(key, ::HeroPromoPlays) }

    /**
     * The art for [key], decoding [file], [animation] and [wide] off the main thread the first time;
     * null when the art fails. Wide art that fails leaves the main art in every card.
     */
    suspend fun load(key: String, file: File, cardSidePx: Int, animation: File? = null, wide: File? = null): HeroPromoArt? {
        last?.takeIf { it.key == key }?.let { return it.art }
        val art = withContext(Dispatchers.Default) {
            decodeHeroPromoArt(file, cardSidePx, animation)?.let { main ->
                val wideArt = wide?.let { decodeHeroPromoArt(it, cardSidePx) } ?: return@let main
                HeroPromoArt(main.image, main.palette, main.animation, wideArt.image, wideArt.palette)
            }
        }
        last = Entry(key, art)
        return art
    }
}

/**
 * [file] decoded so its shorter side is at most [cardSidePx] and its longer side at most
 * [MAX_DECODED_SIDE_PX] (so a hostile or very thin image cannot allocate a huge bitmap), with its palette and [animationFile] parsed; null when the art does not decode. An
 * animation that does not parse, or whose canvas is not the art's shape (so it would crop differently
 * from the still), is left out and the still is drawn.
 */
internal fun decodeHeroPromoArt(file: File, cardSidePx: Int, animationFile: File? = null): HeroPromoArt? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    val shorter = minOf(bounds.outWidth, bounds.outHeight)
    if (shorter <= 0 || cardSidePx <= 0) return null
    val longer = maxOf(bounds.outWidth, bounds.outHeight)
    var sample = 1
    while (shorter / (sample * 2) >= cardSidePx || longer / sample > MAX_DECODED_SIDE_PX) sample *= 2
    val options = BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    val decoded = runCatching { BitmapFactory.decodeFile(file.path, options) }.getOrNull() ?: return null
    val bitmap = decoded.scaledToShorterSide(cardSidePx)
    bitmap.prepareToDraw()
    val animation = animationFile?.let(::readHeroAnimation)?.takeIf { sameShape(it.bounds.width(), it.bounds.height(), bounds.outWidth, bounds.outHeight) }
    return HeroPromoArt(bitmap.asImageBitmap(), artworkPaletteOf(bitmap), animation)
}

/** [file] parsed as a Lottie, or null when it does not parse. Lottie's own cache is skipped: [HeroPromoArtCache] keeps it. */
private fun readHeroAnimation(file: File): LottieComposition? =
    try {
        file.inputStream().use { LottieCompositionFactory.fromJsonInputStreamSync(it, null).value }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

/** Whether a canvas of [width] × [height] has the art's shape, within 1%, so both crop alike around the focus. */
internal fun sameShape(width: Int, height: Int, artWidth: Int, artHeight: Int): Boolean {
    if (minOf(width, height, artWidth, artHeight) <= 0) return false
    val ratio = width.toFloat() / height
    val artRatio = artWidth.toFloat() / artHeight
    return abs(ratio - artRatio) <= artRatio * SHAPE_TOLERANCE
}

private const val SHAPE_TOLERANCE = 0.01f

/** The longest side a decoded hero art keeps, however long and thin the file is (a card never needs more). */
internal const val MAX_DECODED_SIDE_PX = 4096
private const val PLAYS_KEPT = 8
private const val LOAD_FACTOR = 0.75f

private fun Bitmap.scaledToShorterSide(side: Int): Bitmap {
    val shorter = minOf(width, height)
    val longer = maxOf(width, height)
    if (shorter <= side && longer <= MAX_DECODED_SIDE_PX) return this
    val factor = minOf(side.toFloat() / shorter, MAX_DECODED_SIDE_PX.toFloat() / longer)
    val scaled = scale((width * factor).roundToInt().coerceAtLeast(1), (height * factor).roundToInt().coerceAtLeast(1))
    if (scaled !== this) recycle()
    return scaled
}
