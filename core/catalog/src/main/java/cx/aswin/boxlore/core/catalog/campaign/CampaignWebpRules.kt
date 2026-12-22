package cx.aswin.boxlore.core.catalog.campaign

import java.io.File
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs

/**
 * The rules a campaign's animated WebP keeps to, read from its RIFF container when the campaign arms,
 * never from a platform decoder: an extended WebP whose `VP8X` header sets the animation flag, an
 * `ANIM` chunk before 2 to [MAX_FRAMES] `ANMF` frames, each inside the canvas with its image data, and
 * one loop of 1 ms to [MAX_LOOP_MS]. The canvas stays within the surface's limit and has its still's
 * shape (within 1%): the logo's and the pill art's `aspectRatio` here, the hero artwork's when the
 * hero is decoded. Every chunk, its padding included, stays inside the file. A file that breaks a rule
 * or is malformed draws its still instead; it never refuses the campaign.
 */
object CampaignWebpRules {
    /** The logo's canvas, at most this long on either side. */
    const val MAX_LOGO_CANVAS_PX = 1024

    /** The hero's canvas, at most this long on either side. */
    const val MAX_HERO_CANVAS_PX = 2048

    /** The pill art's canvas, at most this long on either side. */
    const val MAX_PILL_CANVAS_PX = 2048
    const val MAX_LOOP_MS = 20_000L
    const val MAX_FRAMES = 600

    private const val SHAPE_TOLERANCE = 0.01

    /** What a well-formed file says about itself: its canvas, how many frames it has and one loop's length. */
    data class Animation(val width: Int, val height: Int, val frames: Int, val loopMs: Long)

    /** [file] read as an animated WebP, or null when it is missing, larger than any campaign file, unreadable or malformed. */
    fun read(file: File?): Animation? {
        val bytes = file?.let { stored -> guardedRead { stored.takeIf { it.length() in 1..CampaignSpecParser.MAX_ANIMATED_WEBP_BYTES }?.readBytes() } }
        return bytes?.let(::read)
    }

    /** [bytes] read as an animated WebP, or null when they are not one or are malformed. */
    fun read(bytes: ByteArray): Animation? = guardedRead { WebpContainer(bytes).animation() }

    /** Whether [animation] keeps every rule on a canvas of at most [maxCanvasPx] a side and, when given, of [aspectRatio]'s shape. */
    fun accepts(animation: Animation?, maxCanvasPx: Int, aspectRatio: Double? = null): Boolean =
        animation != null &&
            animation.width in 1..maxCanvasPx &&
            animation.height in 1..maxCanvasPx &&
            animation.frames in 2..MAX_FRAMES &&
            animation.loopMs in 1..MAX_LOOP_MS &&
            (aspectRatio == null || sameShape(animation.width, animation.height, aspectRatio))

    /** Whether a canvas of [width] × [height] is [aspectRatio] wide, within 1%. */
    fun sameShape(width: Int, height: Int, aspectRatio: Double): Boolean =
        height > 0 && abs(width.toDouble() / height - aspectRatio) <= aspectRatio * SHAPE_TOLERANCE

    /**
     * The logo's animated WebPs ([CampaignArtCheck.FULL] when each keeps the rules at the logo's
     * `aspectRatio`, else [CampaignArtCheck.STILL_ONLY]); null for a logo without one. [files] maps each
     * asset's hash to its stored file.
     */
    fun checkLogo(logo: CampaignLogo, files: Map<String, File>): CampaignArtCheck? =
        check(listOfNotNull(logo.light.animatedWebp, logo.dark?.animatedWebp), files, MAX_LOGO_CANVAS_PX, logo.aspectRatio)

    /** The hero's stored animated WebP [file]; its shape is checked against the artwork as the hero is decoded. */
    fun checkHero(file: File?): CampaignArtCheck = if (accepts(read(file), MAX_HERO_CANVAS_PX)) CampaignArtCheck.FULL else CampaignArtCheck.STILL_ONLY

    /** The pill art's animated WebPs at the art's `aspectRatio`, as [checkLogo]; null for a pill without one. */
    fun checkPill(pill: CampaignPill, files: Map<String, File>): CampaignArtCheck? {
        val art = pill.art ?: return null
        return check(pill.animatedWebps, files, MAX_PILL_CANVAS_PX, art.aspectRatio)
    }

    private fun check(assets: List<CampaignAsset>, files: Map<String, File>, maxCanvasPx: Int, aspectRatio: Double): CampaignArtCheck? {
        if (assets.isEmpty()) return null
        val all = assets.all { asset -> accepts(read(files[asset.sha256]), maxCanvasPx, aspectRatio) }
        return if (all) CampaignArtCheck.FULL else CampaignArtCheck.STILL_ONLY
    }
}

/**
 * One WebP file's RIFF container, walked chunk by chunk with every length checked against the bytes
 * that hold it. Lengths are read as unsigned 32-bit numbers and added in [Long], so none wraps.
 */
private class WebpContainer(private val bytes: ByteArray) {
    private class Chunk(val tag: String, val payload: Int, val size: Int, val next: Long)

    private var canvasWidth = 0
    private var canvasHeight = 0
    private var hasAnim = false
    private var frames = 0
    private var loopMs = 0L

    /** The animation, or null when the file is not an animated WebP or a chunk breaks the format. */
    fun animation(): CampaignWebpRules.Animation? {
        if (bytes.size < HEADER_BYTES || tag(0) != "RIFF" || tag(WEBP_AT) != "WEBP") return null
        val end = RIFF_DATA_AT + u32(RIFF_SIZE_AT)
        if (end > bytes.size || end < HEADER_BYTES) return null
        val header = chunk(HEADER_BYTES.toLong(), end)?.takeIf { it.tag == "VP8X" } ?: return null
        if (!readHeader(header) || !readChunks(header.next, end)) return null
        return CampaignWebpRules.Animation(canvasWidth, canvasHeight, frames, loopMs).takeIf { hasAnim }
    }

    /** The chunks after `VP8X` from [start] to [end]; false when one breaks the format. */
    private fun readChunks(start: Long, end: Long): Boolean {
        var at = start
        // More frames than allowed are not read on: the file is refused either way.
        while (at < end && frames <= CampaignWebpRules.MAX_FRAMES) {
            val chunk = chunk(at, end) ?: return false
            when (chunk.tag) {
                "ANIM" -> hasAnim = chunk.size >= ANIM_BYTES
                "ANMF" -> if (!readFrame(chunk)) return false
            }
            at = chunk.next
        }
        return true
    }

    /** The `VP8X` chunk: its animation flag set, and the canvas it declares. */
    private fun readHeader(header: Chunk): Boolean {
        if (header.size < VP8X_BYTES) return false
        val animated = bytes[header.payload].toInt() and ANIMATION_FLAG != 0
        canvasWidth = 1 + u24(header.payload + CANVAS_WIDTH_AT)
        canvasHeight = 1 + u24(header.payload + CANVAS_HEIGHT_AT)
        return animated
    }

    /** One `ANMF` frame after the `ANIM` chunk: inside the canvas, holding image data in chunks that fit it. */
    private fun readFrame(frame: Chunk): Boolean {
        if (!hasAnim || frame.size < ANMF_HEADER_BYTES) return false
        val p = frame.payload
        val x = 2 * u24(p)
        val y = 2 * u24(p + FRAME_Y_AT)
        val width = 1 + u24(p + FRAME_WIDTH_AT)
        val height = 1 + u24(p + FRAME_HEIGHT_AT)
        if (x + width > canvasWidth || y + height > canvasHeight) return false
        var at = (p + ANMF_HEADER_BYTES).toLong()
        val end = p.toLong() + frame.size
        var image = false
        while (at < end) {
            val inner = chunk(at, end) ?: return false
            image = image || inner.tag == "VP8 " || inner.tag == "VP8L"
            at = inner.next
        }
        frames++
        loopMs += u24(p + FRAME_DURATION_AT)
        return image
    }

    /** The chunk at [at], when its header, payload and padding byte all end by [end]. */
    private fun chunk(at: Long, end: Long): Chunk? {
        if (at + CHUNK_HEADER_BYTES > end) return null
        val size = u32((at + TAG_BYTES).toInt())
        val next = at + CHUNK_HEADER_BYTES + size + (size and 1L)
        if (next > end) return null
        return Chunk(tag(at.toInt()), (at + CHUNK_HEADER_BYTES).toInt(), size.toInt(), next)
    }

    private fun tag(at: Int): String = String(bytes, at, TAG_BYTES, Charsets.US_ASCII)

    private fun byte(at: Int): Long = (bytes[at].toInt() and BYTE_MASK).toLong()

    private fun u24(at: Int): Int = (byte(at) or (byte(at + 1) shl 8) or (byte(at + 2) shl 16)).toInt()

    private fun u32(at: Int): Long = byte(at) or (byte(at + 1) shl 8) or (byte(at + 2) shl 16) or (byte(at + 3) shl 24)

    private companion object {
        const val HEADER_BYTES = 12
        const val RIFF_SIZE_AT = 4
        const val RIFF_DATA_AT = 8L
        const val WEBP_AT = 8
        const val TAG_BYTES = 4
        const val CHUNK_HEADER_BYTES = 8
        const val VP8X_BYTES = 10
        const val ANIMATION_FLAG = 0x02
        const val CANVAS_WIDTH_AT = 4
        const val CANVAS_HEIGHT_AT = 7
        const val ANIM_BYTES = 6
        const val ANMF_HEADER_BYTES = 16
        const val FRAME_Y_AT = 3
        const val FRAME_WIDTH_AT = 6
        const val FRAME_HEIGHT_AT = 9
        const val FRAME_DURATION_AT = 12
        const val BYTE_MASK = 0xFF
    }
}

/** [block]'s result, or null when it throws or runs out of memory; cancellation still propagates. */
private inline fun <T> guardedRead(block: () -> T?): T? =
    try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    } catch (_: OutOfMemoryError) {
        null
    }
