package cx.aswin.boxlore.core.catalog.campaign

import java.io.File
import kotlin.math.abs
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

/**
 * The authoring rules a campaign animation keeps to, read from its Lottie JSON when the campaign arms:
 * a loop of 5 s or less at 60 fps or less, a canvas within the size limit, and only what every phone
 * draws the same way, so no expressions, effects or layer styles, images, text, 3D layers or cameras,
 * and no merge paths. A file that breaks a rule draws its still instead; it never refuses the campaign.
 */
object CampaignLottieRules {
    /** The hero's canvas, at most this long on its longer side (hero art is about 16:9). */
    const val MAX_HERO_CANVAS_PX = 2048

    /** A pill animation's canvas, at most this long on either side. */
    const val MAX_PILL_CANVAS_PX = 2048
    const val MAX_LOOP_MS = 5_000.0
    const val MAX_FRAME_RATE = 60.0

    private const val MILLIS_PER_SECOND = 1_000.0
    private const val IMAGE_LAYER = 2
    private const val TEXT_LAYER = 5
    private const val CAMERA_LAYER = 13
    private const val MERGE_PATHS = "mm"
    private const val THREE_D = 1
    private const val ASPECT_TOLERANCE = 0.01

    private val json = Json { isLenient = false }

    /** [CampaignArtCheck.FULL] when the hero's stored animation [file] keeps every rule, else [CampaignArtCheck.STILL_ONLY]. */
    fun checkHero(file: File?): CampaignArtCheck {
        val text = file?.let { stored -> guarded { stored.readText() } } ?: return CampaignArtCheck.STILL_ONLY
        return if (accepts(text, MAX_HERO_CANVAS_PX)) CampaignArtCheck.FULL else CampaignArtCheck.STILL_ONLY
    }

    /**
     * [CampaignArtCheck.FULL] when every Lottie of [pill] keeps the rules ([acceptsPill]), else
     * [CampaignArtCheck.STILL_ONLY] (the pill draws its stills); null for a pill without animation.
     * [files] maps each asset's hash to its stored file.
     */
    fun checkPill(pill: CampaignPill, files: Map<String, File>): CampaignArtCheck? {
        val animations = pill.animations.takeIf { it.isNotEmpty() } ?: return null
        val all = animations.all { (asset, aspect) -> files[asset.sha256]?.let { stored -> guarded { stored.readText() } }?.let { acceptsPill(it, aspect) } == true }
        return if (all) CampaignArtCheck.FULL else CampaignArtCheck.STILL_ONLY
    }

    /** Whether the Lottie [text] keeps every rule on a canvas of at most [maxCanvasPx] each way. */
    fun accepts(text: String, maxCanvasPx: Int): Boolean {
        val root = guarded { json.parseToJsonElement(text) } as? JsonObject ?: return false
        return accepts(root, maxCanvasPx)
    }

    private fun accepts(root: JsonObject, maxCanvasPx: Int): Boolean =
        timingAndCanvasFit(root, maxCanvasPx) && !hasText(root) && unsupported(root) == null

    /**
     * A pill animation: the hero's rules on a canvas of at most [MAX_PILL_CANVAS_PX] a side, the
     * width over height of its still ([aspectRatio], within 1%), and every animated value's last
     * keyframe kept ([lastKeyframesKept]).
     */
    fun acceptsPill(text: String, aspectRatio: Double): Boolean {
        val root = guarded { json.parseToJsonElement(text) } as? JsonObject ?: return false
        val width = root.int("w") ?: return false
        val height = root.int("h") ?: return false
        val ratio = width.toDouble() / height
        return accepts(root, MAX_PILL_CANVAS_PX) && abs(ratio - aspectRatio) <= aspectRatio * ASPECT_TOLERANCE && lastKeyframesKept(root)
    }

    /**
     * Whether Android draws every animated value's last keyframe. It drops a last keyframe that has a
     * start value (`s`) but neither an end value (`e`) nor a hold (`h: 1`), so its value would show only
     * when the keyframe before it happens to end there; holding it keeps the final frame the still.
     */
    internal fun lastKeyframesKept(root: JsonElement): Boolean {
        val pending = ArrayDeque<JsonElement>().apply { add(root) }
        while (pending.isNotEmpty()) {
            when (val element = pending.removeLast()) {
                is JsonArray -> pending.addAll(element)
                is JsonObject -> {
                    if (dropsLastKeyframe(element)) return false
                    pending.addAll(element.values)
                }
                else -> Unit
            }
        }
        return true
    }

    private fun dropsLastKeyframe(property: JsonObject): Boolean {
        if (property.int("a") != 1) return false
        val keyframes = property["k"] as? JsonArray ?: return false
        val last = keyframes.lastOrNull() as? JsonObject ?: return false
        if (keyframes.size < 2 || last["t"] == null || last["s"] == null) return false
        return last.int("h") != 1 && last["e"] == null
    }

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

    /** Fonts or glyphs mean text, which draws differently from phone to phone; type must become shapes. */
    private fun hasText(root: JsonObject): Boolean {
        val fonts = (root["fonts"] as? JsonObject)?.get("list") as? JsonArray
        val chars = root["chars"] as? JsonArray
        return !fonts.isNullOrEmpty() || !chars.isNullOrEmpty()
    }

    /**
     * The first object anywhere in [root] that uses something the rules leave out, or null. Walked with
     * a stack, so a deeply nested file never overflows it.
     */
    internal fun unsupported(root: JsonElement): JsonObject? {
        val pending = ArrayDeque<JsonElement>().apply { add(root) }
        while (pending.isNotEmpty()) {
            when (val element = pending.removeLast()) {
                is JsonArray -> pending.addAll(element)
                is JsonObject -> {
                    if (breaksARule(element)) return element
                    pending.addAll(element.values)
                }
                else -> Unit
            }
        }
        return null
    }

    private fun breaksARule(item: JsonObject): Boolean {
        val type = item["ty"] as? JsonPrimitive
        val layerType = item.int("ty")
        return layerType == IMAGE_LAYER ||
            layerType == TEXT_LAYER ||
            layerType == CAMERA_LAYER ||
            (type?.isString == true && type.content == MERGE_PATHS) ||
            // An expression is a script in a property's "x".
            (item["x"] as? JsonPrimitive)?.isString == true ||
            !(item["ef"] as? JsonArray).isNullOrEmpty() ||
            !(item["sy"] as? JsonArray).isNullOrEmpty() ||
            item.int("ddd") == THREE_D ||
            // An image asset names its file in "p"; everywhere else "p" is a position.
            (item["p"] as? JsonPrimitive)?.isString == true
    }

    /** A whole number, also when written with a decimal point (1920.0), as Lottie itself reads it. */
    private fun JsonObject.int(key: String): Int? =
        number(key)?.takeIf { it % 1.0 == 0.0 && it in Int.MIN_VALUE.toDouble()..Int.MAX_VALUE.toDouble() }?.toInt()

    private fun JsonObject.number(key: String): Double? = (this[key] as? JsonPrimitive)?.takeUnless { it.isString }?.doubleOrNull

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
}
