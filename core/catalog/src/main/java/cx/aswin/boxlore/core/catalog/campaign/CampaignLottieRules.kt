package cx.aswin.boxlore.core.catalog.campaign

import java.io.File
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
    const val MAX_LOOP_MS = 5_000.0
    const val MAX_FRAME_RATE = 60.0

    private const val MILLIS_PER_SECOND = 1_000.0
    private const val PRECOMP_LAYER = 0
    private const val IMAGE_LAYER = 2
    private const val TEXT_LAYER = 5
    private const val CAMERA_LAYER = 13
    private const val MERGE_PATHS = "mm"
    private const val THREE_D = 1
    private const val GREY = 1
    private const val BLACK = 2

    private val json = Json { isLenient = false }

    /** [CampaignArtCheck.FULL] when the hero's stored animation [file] keeps every rule, else [CampaignArtCheck.STILL_ONLY]. */
    fun checkHero(file: File?): CampaignArtCheck {
        val text = file?.let { stored -> guarded { stored.readText() } } ?: return CampaignArtCheck.STILL_ONLY
        return if (accepts(text, MAX_HERO_CANVAS_PX)) CampaignArtCheck.FULL else CampaignArtCheck.STILL_ONLY
    }

    /** Whether the Lottie [text] keeps every rule on a canvas of at most [maxCanvasPx] each way. */
    fun accepts(text: String, maxCanvasPx: Int): Boolean {
        val root = guarded { json.parseToJsonElement(text) } as? JsonObject ?: return false
        return timingAndCanvasFit(root, maxCanvasPx) && !hasText(root) && unsupported(root) == null && !precompsLoop(root)
    }

    /**
     * Whether a precomp reaches itself through its layers (directly or through other precomps).
     * Lottie builds each referenced precomp's layers recursively, so a loop overflows the stack when
     * the animation is drawn; such a file draws its still.
     */
    fun precompsLoop(text: String): Boolean = (guarded { json.parseToJsonElement(text) } as? JsonObject)?.let(::precompsLoop) ?: true

    private fun precompsLoop(root: JsonObject): Boolean {
        val precomps = (root["assets"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
            .mapNotNull { asset -> (asset["id"] as? JsonPrimitive)?.content?.let { id -> id to refsOf(asset["layers"]) } }
            .toMap()
        // Depth-first with an explicit stack; GREY marks a precomp still being walked, so meeting it again is a loop.
        val colour = HashMap<String, Int>()
        val stack = ArrayDeque<Pair<String, Iterator<String>>>()
        for (start in refsOf(root["layers"]) + precomps.keys) {
            if (colour[start] != null) continue
            colour[start] = GREY
            stack.addLast(start to precomps[start].orEmpty().iterator())
            while (stack.isNotEmpty()) {
                val (id, next) = stack.last()
                if (!next.hasNext()) {
                    colour[id] = BLACK
                    stack.removeLast()
                    continue
                }
                val ref = next.next()
                when (colour[ref]) {
                    GREY -> return true
                    null -> {
                        colour[ref] = GREY
                        stack.addLast(ref to precomps[ref].orEmpty().iterator())
                    }
                }
            }
        }
        return false
    }

    /** The precomp ids that [layers] (a layers array) reference. */
    private fun refsOf(layers: JsonElement?): List<String> =
        (layers as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
            .filter { it.int("ty") == PRECOMP_LAYER }
            .mapNotNull { (it["refId"] as? JsonPrimitive)?.content }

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
