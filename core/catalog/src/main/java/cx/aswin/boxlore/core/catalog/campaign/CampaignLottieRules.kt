package cx.aswin.boxlore.core.catalog.campaign

import java.io.File
import java.util.Base64
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

/**
 * The authoring rules a campaign animation keeps to, read from its Lottie JSON when the campaign arms:
 * a loop of 20 s or less at 60 fps or less, a canvas within the size limit, and only what every phone
 * draws the same way, so no expressions, effects or layer styles, text, 3D layers or cameras, and no
 * merge paths or precomps. Pictures are allowed only where a check says so (the hero's and the pill
 * art's), and only embedded in the file ([embeddedPictures]). A file that breaks a rule draws its
 * still instead; it never refuses the campaign.
 */
object CampaignLottieRules {
    /** The hero's canvas, at most this long on its longer side (hero art is about 16:9). */
    const val MAX_HERO_CANVAS_PX = 2048

    /** A pill animation's canvas, at most this long on either side. */
    const val MAX_PILL_CANVAS_PX = 2048
    const val MAX_LOOP_MS = 20_000.0
    const val MAX_FRAME_RATE = 60.0

    /** The longest side a picture in an animation may declare. */
    const val MAX_PICTURE_SIDE_PX = 2048

    /** The pixels an animation's pictures may declare together (2048 × 2048), so decoding them stays within about 16 MB. */
    const val MAX_PICTURE_PIXELS = 2048L * 2048

    private const val MILLIS_PER_SECOND = 1_000.0
    private const val PRECOMP_LAYER = 0
    private const val IMAGE_LAYER = 2
    private const val TEXT_LAYER = 5
    private const val CAMERA_LAYER = 13
    private const val MERGE_PATHS = "mm"
    private const val THREE_D = 1
    private const val ASPECT_TOLERANCE = 0.01
    private val PICTURE_SOURCES = listOf("data:image/png;base64,", "data:image/jpeg;base64,", "data:image/webp;base64,")

    private val json = Json { isLenient = false }

    /**
     * [CampaignArtCheck.FULL] when the hero's stored animation [file] keeps every rule, embedded
     * pictures allowed, else [CampaignArtCheck.STILL_ONLY].
     */
    fun checkHero(file: File?): CampaignArtCheck {
        val text = file?.let { stored -> guarded { stored.readText() } } ?: return CampaignArtCheck.STILL_ONLY
        return if (accepts(text, MAX_HERO_CANVAS_PX, pictures = true)) CampaignArtCheck.FULL else CampaignArtCheck.STILL_ONLY
    }

    /**
     * [CampaignArtCheck.FULL] when every Lottie of [pill] keeps the rules ([acceptsPill]; the art's may
     * carry pictures, the thumbnail's may not), else [CampaignArtCheck.STILL_ONLY] (the pill draws its
     * stills); null for a pill without animation. [files] maps each asset's hash to its stored file.
     */
    fun checkPill(pill: CampaignPill, files: Map<String, File>): CampaignArtCheck? {
        val animations = pill.animations.takeIf { it.isNotEmpty() } ?: return null
        val all = animations.all { (asset, aspect, pictures) ->
            files[asset.sha256]?.let { stored -> guarded { stored.readText() } }?.let { acceptsPill(it, aspect, pictures) } == true
        }
        return if (all) CampaignArtCheck.FULL else CampaignArtCheck.STILL_ONLY
    }

    /**
     * Whether the Lottie [text] keeps every rule on a canvas of at most [maxCanvasPx] each way; with
     * [pictures], image layers may draw pictures embedded in the file ([embeddedPictures]).
     */
    fun accepts(text: String, maxCanvasPx: Int, pictures: Boolean = false): Boolean {
        val root = json.parseLottie(text) ?: return false
        return accepts(root, maxCanvasPx, pictures)
    }

    private fun accepts(root: JsonObject, maxCanvasPx: Int, pictures: Boolean): Boolean {
        // Fonts or glyphs mean text, which draws differently from phone to phone; type must become shapes.
        val fonts = (root["fonts"] as? JsonObject)?.get("list") as? JsonArray
        val chars = root["chars"] as? JsonArray
        val embedded = if (pictures) embeddedPictures(root) ?: return false else emptyList()
        return timingAndCanvasFit(root, maxCanvasPx) &&
            fonts.isNullOrEmpty() &&
            chars.isNullOrEmpty() &&
            !root.hasPrecompAssets() &&
            firstMatching(root) { item -> breaksARule(item, pictures, embedded) } == null
    }

    /**
     * A pill animation: the hero's rules on a canvas of at most [MAX_PILL_CANVAS_PX] a side, the
     * width over height of its still ([aspectRatio], within 1%), and every animated value's last
     * keyframe kept ([lastKeyframesKept]); embedded pictures only with [pictures].
     */
    fun acceptsPill(text: String, aspectRatio: Double, pictures: Boolean = false): Boolean {
        val root = json.parseLottie(text) ?: return false
        val width = root.int("w") ?: return false
        val height = root.int("h") ?: return false
        val ratio = width.toDouble() / height
        return accepts(root, MAX_PILL_CANVAS_PX, pictures) && abs(ratio - aspectRatio) <= aspectRatio * ASPECT_TOLERANCE && lastKeyframesKept(root)
    }

    /**
     * The image assets of [root] (each asset without layers, as Lottie reads it) when every one is a
     * picture embedded in the file declaring 1 to [MAX_PICTURE_SIDE_PX] a side, and all together at
     * most [MAX_PICTURE_PIXELS]; null when one is not. Embedded means "p" is a PNG, JPEG or WebP data
     * URI whose base64 decodes, "u" is empty or absent and "e" is 1 where present: a picture named by
     * file or address is never fetched, so the phone would draw a gap.
     */
    private fun embeddedPictures(root: JsonObject): List<JsonObject>? {
        fun embedded(image: JsonObject): Boolean {
            val source = (image["p"] as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()
            val type = PICTURE_SOURCES.firstOrNull { source.startsWith(it) } ?: return false
            val noFolder = image["u"] == null || (image["u"] as? JsonPrimitive)?.takeIf { it.isString }?.content == ""
            val flagged = image["e"] == null || image.code("e") == 1
            return noFolder && flagged && guarded { Base64.getMimeDecoder().decode(source.substring(type.length)) }?.isNotEmpty() == true
        }
        val images = (root["assets"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>().filter { (it["layers"] as? JsonArray).isNullOrEmpty() }
        val sizes = images.map { image -> (image.int("w") ?: 0) to (image.int("h") ?: 0) }
        val fit = sizes.all { (width, height) -> width in 1..MAX_PICTURE_SIDE_PX && height in 1..MAX_PICTURE_SIDE_PX } &&
            sizes.sumOf { (width, height) -> width.toLong() * height } <= MAX_PICTURE_PIXELS
        return images.takeIf { fit && images.all(::embedded) }
    }

    /**
     * Whether Android draws every animated value's last keyframe. It drops a last keyframe that has a
     * start value (`s`) but neither an end value (`e`) nor a hold (`h: 1`), so its value would show only
     * when the keyframe before it happens to end there; holding it keeps the final frame the still.
     * Lottie reads keyframes from any `k` that lists them, whatever the property's `a` says, and a
     * quoted hold ("1") as a hold, so these are read the same way.
     */
    internal fun lastKeyframesKept(root: JsonElement): Boolean =
        firstMatching(root) { property ->
            val keyframes = property["k"] as? JsonArray ?: return@firstMatching false
            val last = keyframes.lastOrNull() as? JsonObject ?: return@firstMatching false
            if (keyframes.size < 2 || last["t"] == null || last["s"] == null) return@firstMatching false
            last.code("h") != 1 && last["e"] == null
        } == null

    /**
     * Whether [text] has a precomp: a precomp layer, or an asset that holds layers. Lottie builds a precomp's
     * layers again for every reference, so a small file of nested or looping precomps can exhaust memory or
     * the stack when it is drawn; campaign animations are flat shape layers, and a file with a precomp draws
     * its still. True too when [text] can't be read or repeats a key ([parseLottie]).
     */
    fun hasPrecomps(text: String): Boolean =
        json.parseLottie(text)?.let { root ->
            root.hasPrecompAssets() || firstMatching(root) { it.code("ty") == PRECOMP_LAYER } != null
        } ?: true

    private fun timingAndCanvasFit(root: JsonObject, maxCanvasPx: Int): Boolean {
        val width = root.int("w") ?: return false
        val height = root.int("h") ?: return false
        val frameRate = root.number("fr")?.takeIf { it > 0.0 } ?: return false
        val inPoint = root.number("ip") ?: return false
        val outPoint = root.number("op") ?: return false
        if (root["layers"] !is JsonArray) return false
        val loopMs = (outPoint - inPoint) / frameRate * MILLIS_PER_SECOND
        return width in 1..maxCanvasPx &&
            height in 1..maxCanvasPx &&
            frameRate <= MAX_FRAME_RATE &&
            outPoint > inPoint &&
            loopMs <= MAX_LOOP_MS
    }

    /** The first object anywhere in [root] that [matches], walked with a stack so deep nesting never overflows it. */
    private fun firstMatching(root: JsonElement, matches: (JsonObject) -> Boolean): JsonObject? {
        val pending = ArrayDeque<JsonElement>().apply { add(root) }
        while (pending.isNotEmpty()) {
            when (val element = pending.removeLast()) {
                is JsonArray -> pending.addAll(element)
                is JsonObject -> {
                    if (matches(element)) return element
                    pending.addAll(element.values)
                }
                else -> Unit
            }
        }
        return null
    }

    /** Whether [item] breaks a rule: an image layer only without [pictures], and a file name in "p" unless it is one of the [embedded] pictures. */
    private fun breaksARule(item: JsonObject, pictures: Boolean, embedded: List<JsonObject>): Boolean {
        val type = item["ty"] as? JsonPrimitive
        val layerType = item.code("ty")
        return layerType == PRECOMP_LAYER ||
            (layerType == IMAGE_LAYER && !pictures) ||
            layerType == TEXT_LAYER ||
            layerType == CAMERA_LAYER ||
            (type?.isString == true && type.content == MERGE_PATHS) ||
            // An expression is a script in a property's "x".
            (item["x"] as? JsonPrimitive)?.isString == true ||
            !(item["ef"] as? JsonArray).isNullOrEmpty() ||
            !(item["sy"] as? JsonArray).isNullOrEmpty() ||
            item.code("ddd") == THREE_D ||
            // An image asset names its file in "p"; everywhere else "p" is a position.
            ((item["p"] as? JsonPrimitive)?.isString == true && embedded.none { it === item })
    }

    /** A whole number, also when written with a decimal point (1920.0), as Lottie itself reads it. */
    private fun JsonObject.int(key: String): Int? =
        number(key)?.takeIf { it % 1.0 == 0.0 && it in Int.MIN_VALUE.toDouble()..Int.MAX_VALUE.toDouble() }?.toInt()

    private fun JsonObject.number(key: String): Double? = (this[key] as? JsonPrimitive)?.takeUnless { it.isString }?.doubleOrNull

    /**
     * A whole-number flag or type, also when quoted, as Lottie's reader accepts it: an int ("5"), else any
     * number without a fraction ("5.0", " 5", "5e0"), so a quoted layer type can't slip past a rule. Sizes
     * and timing stay strict numbers.
     */
    private fun JsonObject.code(key: String): Int? {
        val value = this[key] as? JsonPrimitive ?: return null
        if (!value.isString) return int(key)
        return value.content.toIntOrNull() ?: guarded { value.content.toDouble() }?.let { number -> number.toInt().takeIf { it.toDouble() == number } }
    }
}

/** [block]'s result, or null when it throws or overflows the stack; cancellation still propagates. */
private inline fun <T> guarded(block: () -> T): T? =
    try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    } catch (_: StackOverflowError) {
        null
    }

/** Whether an asset of this Lottie file holds layers, which makes it a precomp even when no layer draws it. */
private fun JsonObject.hasPrecompAssets(): Boolean = (this["assets"] as? JsonArray).orEmpty().any { asset -> asset is JsonObject && "layers" in asset }

/**
 * [text] as a Lottie file's root object, or null when it isn't one or an object in it names a key twice
 * ([repeatsAKey]). Lottie reads every copy of a repeated key ("layers", "assets", "fonts", "chars") where
 * this parser keeps only the last, so a file that repeats one could hide a precomp, text or a picture from
 * the rules; an exported file never repeats a key.
 */
private fun Json.parseLottie(text: String): JsonObject? = (guarded { parseToJsonElement(text) } as? JsonObject)?.takeIf { guarded { repeatsAKey(text) } == false }

/** Whether an object in [text], already read as valid JSON, names a key twice. */
private fun repeatsAKey(text: String): Boolean {
    // The keys of each open object, innermost last; null for an open array.
    val open = ArrayDeque<MutableSet<String>?>()
    var expectsKey = false
    var at = 0
    while (at < text.length) {
        when (val char = text[at]) {
            '{', '[' -> {
                open.addLast(if (char == '{') HashSet() else null)
                expectsKey = char == '{'
            }
            '}', ']' -> open.removeLast()
            ',' -> expectsKey = open.last() != null
            '"' -> {
                val end = closingQuote(text, at)
                if (expectsKey && open.last()?.add(unescaped(text.substring(at + 1, end))) == false) return true
                expectsKey = false
                at = end
            }
        }
        at++
    }
    return false
}

/** The index of the quote that closes the string opening at [start] in [text]. */
private fun closingQuote(text: String, start: Int): Int {
    var end = start + 1
    while (text[end] != '"') end += if (text[end] == '\\') 2 else 1
    return end
}

/** A JSON string's characters as they are read, so the key "l\u0061yers" is "layers". */
private fun unescaped(raw: String): String = if ('\\' in raw) (Json.parseToJsonElement("\"$raw\"") as JsonPrimitive).content else raw
