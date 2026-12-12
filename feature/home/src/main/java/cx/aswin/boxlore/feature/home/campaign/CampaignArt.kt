package cx.aswin.boxlore.feature.home.campaign

import android.content.res.Resources
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.scale
import com.airbnb.lottie.LottieComposition
import com.airbnb.lottie.LottieCompositionFactory
import com.airbnb.lottie.LottieImageAsset
import cx.aswin.boxlore.core.catalog.campaign.ActiveCampaign
import cx.aswin.boxlore.core.catalog.campaign.CampaignArtCheck
import cx.aswin.boxlore.core.catalog.campaign.CampaignArtDecoder
import cx.aswin.boxlore.core.catalog.campaign.CampaignAsset
import cx.aswin.boxlore.core.catalog.campaign.CampaignLogoTint
import cx.aswin.boxlore.core.catalog.campaign.CampaignLottieRules
import cx.aswin.boxlore.core.catalog.campaign.CampaignPillStills
import cx.aswin.boxlore.core.catalog.campaign.CampaignSpec
import java.io.File
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.ceil

/**
 * A campaign logo ready to draw: the still and, when the arm-time check kept it, the animation (a
 * Lottie, or an animated WebP decoded at the logo's drawn height), each read once. The dark files exist
 * only for the `none` tint.
 */
class CampaignLogoArt(
    val still: ImageBitmap,
    val darkStill: ImageBitmap?,
    val animation: LottieComposition?,
    val darkAnimation: LottieComposition?,
    val webp: CampaignWebpMotion? = null,
    val darkWebp: CampaignWebpMotion? = null,
) {
    /** The still to draw; [dark] picks the dark file (the `none` tint in a dark theme). */
    fun stillFor(dark: Boolean): ImageBitmap = if (dark) darkStill ?: still else still

    /** The Lottie to play, or null for the still; a dark theme never borrows the light file. */
    fun animationFor(dark: Boolean): LottieComposition? = if (dark) darkAnimation else animation

    /** The animated WebP to play in place of a Lottie while it is still held, as [animationFor] picks. */
    fun webpFor(dark: Boolean): CampaignWebpMotion? = (if (dark) darkWebp else webp)?.takeIf { it.available }

    /** An animated WebP has played and been let go, so a later boundary decodes the art again to play it there. */
    val spent: Boolean get() = listOfNotNull(webp, darkWebp).any { !it.available }
}

/** Turns the active campaign's logo files into [CampaignLogoArt]; null when it can't be drawn. */
fun interface CampaignLogoDecoder {
    suspend fun decode(campaign: ActiveCampaign): CampaignLogoArt?
}

/** Decodes campaign files from disk. Call it off the main thread. */
object CampaignArtFiles : CampaignLogoDecoder {
    /** The longest side a still is decoded at; the logo draws at most 160dp wide. */
    private const val MAX_STILL_PX = 1024

    override suspend fun decode(campaign: ActiveCampaign): CampaignLogoArt? = decode(campaign, Resources.getSystem().displayMetrics.density, platformWebpDecoder)

    /** [campaign]'s logo art, its animated WebPs decoded by [webps] no taller than the logo draws at [density]. */
    internal fun decode(campaign: ActiveCampaign, density: Float, webps: AnimatedWebpDecoder): CampaignLogoArt? {
        val logo = campaign.logo ?: return null
        val dark = logo.tint == CampaignLogoTint.NONE
        val key = "campaign:${campaign.key.digest}"
        val heightPx = ceil(CampaignLogoGeometry.drawnHeight(logo.aspectRatio).value * density).toInt()
        fun webp(file: File?) = file?.let { CampaignWebpFiles.read(it, logo.loops, webps) { canvas -> CampaignWebpFiles.heightScale(canvas.height, heightPx) } }
        return CampaignLogoArt(
            still = readStill(logo.still) ?: return null,
            darkStill = if (dark) readStill(logo.darkStill ?: return null) ?: return null else null,
            animation = logo.lottie?.let { readAnimation(it, "$key:logo") },
            darkAnimation = if (dark) logo.darkLottie?.let { readAnimation(it, "$key:logo-dark") } else null,
            webp = webp(logo.animatedWebp),
            darkWebp = if (dark) webp(logo.darkAnimatedWebp) else null,
        )
    }

    /** The still at no more than [maxPx] on its longest side, or null when it doesn't decode. */
    fun readStill(file: File, maxPx: Int = MAX_STILL_PX): ImageBitmap? = guarded {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@guarded null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxPx) sample *= 2
        BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
    }

    /** Whether [file] is an image Android can decode, read from its header only. */
    fun isImage(file: File): Boolean = size(file) != null

    /** The image's width and height from its header, or null when Android can't decode it. */
    fun size(file: File): Pair<Int, Int>? = guarded {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        (bounds.outWidth to bounds.outHeight).takeIf { bounds.outWidth > 0 && bounds.outHeight > 0 }
    }

    /** Whether [file] has a precomp layer ([CampaignLottieRules.hasPrecomps]); true when it can't be read. */
    fun hasPrecomps(file: File): Boolean = guarded { CampaignLottieRules.hasPrecomps(file.readText()) } ?: true

    /**
     * The Lottie file parsed with its embedded pictures decoded within [pictures], or null when it
     * doesn't parse or a picture can't be decoded. [cacheKey] keeps it in Lottie's memory cache, so a
     * later boundary with the same files doesn't parse it again; null skips the cache.
     */
    fun readAnimation(file: File, cacheKey: String?, pictures: CampaignPictureLimits = CampaignPictureLimits.LOGO): LottieComposition? = guarded {
        LottieCompositionFactory.fromJsonInputStreamSync(file.inputStream(), cacheKey).value?.takeIf { decodeEmbeddedImages(it, pictures) }
    }

    /**
     * Decodes each picture the file carries inside itself (a `data:` base64 URI) onto its asset, at the
     * asset's size. Lottie decodes these only through a drawable's callback, which Compose's
     * LottieAnimation doesn't have, so an undecoded picture would be drawn as a missing bitmap and
     * crash Home. False when a picture isn't embedded, doesn't decode or runs out of memory, or is
     * sized beyond [limits] (declared, or twice the side limit as encoded), so the still shows; the
     * pictures already decoded are let go.
     */
    private fun decodeEmbeddedImages(composition: LottieComposition, limits: CampaignPictureLimits): Boolean {
        val images = composition.images.values
        // Declared sizes are checked before anything is allocated.
        val sized = images.all { it.width in 1..limits.maxSidePx && it.height in 1..limits.maxSidePx } &&
            images.sumOf { it.width.toLong() * it.height } <= limits.maxPixels
        val decoded = sized && guarded { images.all { decodeEmbeddedImage(it, limits) } } == true
        if (!decoded) images.forEach { it.bitmap = null }
        return decoded
    }

    /** [asset]'s embedded picture decoded onto it at its declared size; false when it isn't embedded, is encoded over twice the side limit or doesn't decode. */
    private fun decodeEmbeddedImage(asset: LottieImageAsset, limits: CampaignPictureLimits): Boolean {
        if (asset.bitmap != null) return true
        val source = asset.fileName.orEmpty()
        val start = source.indexOf(BASE64_MARK)
        if (!source.startsWith(DATA_URI) || start < 0) return false
        val bytes = Base64.decode(source.substring(start + BASE64_MARK.length), Base64.DEFAULT)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth !in 1..limits.maxSidePx * 2 || bounds.outHeight !in 1..limits.maxSidePx * 2) return false
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, asset.width, asset.height, limits.maxPixels) }
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return false
        asset.bitmap = if (bitmap.width == asset.width && bitmap.height == asset.height) bitmap else bitmap.scale(asset.width, asset.height).also { bitmap.recycle() }
        return true
    }

    /**
     * A picture encoded larger than it is drawn decodes at a fraction of its size: the largest power of two
     * that keeps it at least [width] x [height], halved further while the decode would hold more than
     * [maxPixels] (counted rounded up, as some decoders sample), so it is scaled up a little instead.
     */
    internal fun sampleSize(encodedWidth: Int, encodedHeight: Int, width: Int, height: Int, maxPixels: Long): Int {
        var sample = 1
        while (encodedWidth / (sample * 2) >= width && encodedHeight / (sample * 2) >= height) sample *= 2
        fun held(by: Int) = ((encodedWidth + by - 1) / by).toLong() * ((encodedHeight + by - 1) / by)
        while (held(sample) > maxPixels.coerceAtLeast(1)) sample *= 2
        return sample
    }

    private const val DATA_URI = "data:"
    private const val BASE64_MARK = "base64,"

    private inline fun <T> guarded(block: () -> T?): T? =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        } catch (_: OutOfMemoryError) {
            null
        }
}

/**
 * The art check that arms a campaign: every still (the hero artwork and the pill's too) must decode,
 * and the pill's must keep their pixel rules ([CampaignPillStills]), or the spec is refused; a logo
 * animation that doesn't parse or breaks [CampaignLottieLimits] leaves the still only. The pill's
 * animations have their own check ([CampaignLottieRules.checkPill]), and every animated WebP is
 * checked from its container as the campaign arms ([cx.aswin.boxlore.core.catalog.campaign.CampaignWebpRules]).
 */
class LottieCampaignArtDecoder : CampaignArtDecoder {
    override suspend fun validate(spec: CampaignSpec, files: Map<String, File>): CampaignArtCheck {
        fun file(asset: CampaignAsset): File? = files[asset.sha256]
        val logo = spec.logo
        val arts = listOfNotNull(logo?.light, logo?.dark)
        val stills = arts.map { it.still } + listOfNotNull(spec.hero?.artwork)
        if (stills.any { asset -> file(asset)?.let(CampaignArtFiles::isImage) != true }) return CampaignArtCheck.BROKEN
        if (!pillStillsFit(spec, ::file)) return CampaignArtCheck.BROKEN
        val animations = arts.mapNotNull { it.lottie }
        val animates = animations.all { asset ->
            val stored = file(asset) ?: return@all false
            // Precomps can expand without bound when drawn; campaign animations are flat, so check before Lottie parses it.
            if (CampaignArtFiles.hasPrecomps(stored)) return@all false
            CampaignArtFiles.readAnimation(stored, cacheKey = null)?.let(CampaignLottieLimits::accepts) == true
        }
        return if (animates) CampaignArtCheck.FULL else CampaignArtCheck.STILL_ONLY
    }
}

/** Whether every pill still decodes with its pixel rules: the art's size and shape, the thumbnail square. */
internal fun pillStillsFit(spec: CampaignSpec, file: (CampaignAsset) -> File?): Boolean {
    val pill = spec.pill ?: return true
    fun sizes(vararg stills: CampaignAsset?): List<Pair<Int, Int>?> = stills.filterNotNull().map { still -> file(still)?.let(CampaignArtFiles::size) }
    val art = pill.art
    val artFits = art == null || sizes(art.light.still, art.dark?.still).all { it != null && CampaignPillStills.artFits(it.first, it.second, art.aspectRatio) }
    val thumbnail = pill.thumbnail
    val thumbnailFits = thumbnail == null || sizes(thumbnail.light.still, thumbnail.dark?.still).all { it != null && CampaignPillStills.thumbnailFits(it.first, it.second) }
    return artFits && thumbnailFits
}

/**
 * How big the pictures inside a campaign animation may be when they are decoded: each declared side at
 * most [maxSidePx], all declared pixels together at most [maxPixels].
 */
class CampaignPictureLimits(val maxSidePx: Int, val maxPixels: Long) {
    companion object {
        /** The logo's: no bigger than its canvas, its 24 KB of pictures keeping them few ([CampaignLottieLimits]). */
        val LOGO = CampaignPictureLimits(CampaignLottieLimits.MAX_CANVAS_PX, Long.MAX_VALUE)

        /** The hero's and the pill art's ([CampaignLottieRules]): 2048 a side and 2048 × 2048 in all, about 16 MB decoded. */
        val ART = CampaignPictureLimits(CampaignLottieRules.MAX_PICTURE_SIDE_PX, CampaignLottieRules.MAX_PICTURE_PIXELS)

        /** The pill thumbnail's: none, so it stays shapes only, as its arm-time check kept it ([CampaignLottieRules.checkPill]). */
        val THUMBNAIL = CampaignPictureLimits(0, 0)
    }
}

/** The authoring limits a logo animation must keep to (checked when a campaign arms). */
object CampaignLottieLimits {
    const val MAX_DURATION_MS = 5_000f
    const val MAX_FRAME_RATE = 60f
    const val MAX_CANVAS_PX = 1024
    const val MAX_EMBEDDED_IMAGE_BYTES = 24 * 1024

    private const val DATA_URI = "data:"
    private const val BASE64_BYTES_PER_CHAR = 0.75

    /**
     * True when [composition] plays a loop of 5 s or less at 60 fps or less, on a canvas of 1024 px
     * or less, with no text (type converted to shapes) and only embedded images totalling 24 KB or less.
     */
    fun accepts(composition: LottieComposition): Boolean {
        val images = composition.images.values
        val embeddedBytes = images.sumOf { image ->
            val name = image.fileName.orEmpty()
            if (name.startsWith(DATA_URI)) name.substringAfter(',').length * BASE64_BYTES_PER_CHAR else Double.MAX_VALUE
        }
        return composition.duration in 1f..MAX_DURATION_MS &&
            composition.frameRate <= MAX_FRAME_RATE &&
            composition.unscaledWidth in 1..MAX_CANVAS_PX &&
            composition.unscaledHeight in 1..MAX_CANVAS_PX &&
            composition.fonts.isEmpty() &&
            composition.characters.size() == 0 &&
            embeddedBytes <= MAX_EMBEDDED_IMAGE_BYTES
    }
}
