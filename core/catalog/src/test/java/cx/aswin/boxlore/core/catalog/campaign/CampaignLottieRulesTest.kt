package cx.aswin.boxlore.core.catalog.campaign

import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/** The hero and pill animations' arm-time checks: what they keep, and every rule that leaves the still only. */
class CampaignLottieRulesTest {
    @TempDir
    lateinit var dir: File

    private val good: JsonObject = Json.parseToJsonElement(CampaignFixtures.HERO_LOTTIE_JSON).jsonObject

    private fun accepts(root: JsonElement) = CampaignLottieRules.accepts(root.toString(), CampaignLottieRules.MAX_HERO_CANVAS_PX)

    private fun with(vararg top: Pair<String, JsonElement>) = JsonObject(good + top)

    /** [good] with [change] made to its one layer. */
    private fun layer(change: MutableMap<String, JsonElement>.() -> Unit): JsonObject {
        val layer = good.getValue("layers").jsonArray.single().jsonObject.toMutableMap().apply(change)
        return with("layers" to buildJsonArray { add(JsonObject(layer)) })
    }

    /** [good] with [shape] added to its layer's shapes. */
    private fun shape(shape: JsonObject) = layer {
        val shapes = getValue("shapes").jsonArray
        put("shapes", JsonArray(shapes + shape))
    }

    @Test
    fun aPlainShapeAnimationPlaysAndEasingIsNotAnExpression() {
        assertTrue(accepts(good))
        val stored = File(dir, "hero.json").apply { writeText(CampaignFixtures.HERO_LOTTIE_JSON) }
        assertEquals(CampaignArtCheck.FULL, CampaignLottieRules.checkHero(stored))
    }

    @Test
    fun aMissingOrUnreadableFileLeavesTheStill() {
        assertEquals(CampaignArtCheck.STILL_ONLY, CampaignLottieRules.checkHero(null))
        assertEquals(CampaignArtCheck.STILL_ONLY, CampaignLottieRules.checkHero(File(dir, "gone.json")))
        assertEquals(CampaignArtCheck.STILL_ONLY, CampaignLottieRules.checkHero(File(dir, "bad.json").apply { writeText("{not json") }))
        assertFalse(CampaignLottieRules.accepts("[]", CampaignLottieRules.MAX_HERO_CANVAS_PX))
    }

    @Test
    fun theCanvasTimingAndFrameRateStayWithinTheirLimits() {
        val max = CampaignLottieRules.MAX_HERO_CANVAS_PX
        assertTrue(accepts(with("w" to JsonPrimitive(max), "h" to JsonPrimitive(max * 9 / 16))))
        assertFalse(accepts(with("w" to JsonPrimitive(max + 1))), "canvas too wide")
        assertFalse(accepts(with("h" to JsonPrimitive(0))), "no height")
        assertFalse(accepts(with("fr" to JsonPrimitive(61))), "over 60 fps")
        assertTrue(accepts(with("op" to JsonPrimitive(600))), "a 20 s loop")
        assertFalse(accepts(with("op" to JsonPrimitive(601))), "over 20 s a loop")
        assertFalse(accepts(with("op" to JsonPrimitive(0))), "ends where it starts")
        assertFalse(accepts(JsonObject(good - "layers")), "no layers")
        assertFalse(accepts(with("w" to JsonPrimitive("1920"))), "a size as text")
        assertTrue(accepts(with("w" to JsonPrimitive(1920.0), "h" to JsonPrimitive(1080.0))), "a whole size written with a decimal point")
        assertFalse(accepts(with("w" to JsonPrimitive(1920.5))), "a fractional size")
    }

    @Test
    fun expressionsEffectsImagesText3dAndMergePathsLeaveTheStill() {
        val expression = buildJsonObject {
            put("a", 0)
            put("k", 100)
            put("x", "var t = time;")
        }
        assertFalse(accepts(layer { put("ks", JsonObject(getValue("ks").jsonObject + ("o" to expression))) }), "expression")
        assertFalse(accepts(layer { put("ef", buildJsonArray { add(buildJsonObject { put("ty", 29) }) }) }), "effect")
        assertFalse(accepts(layer { put("sy", buildJsonArray { add(buildJsonObject { put("ty", 1) }) }) }), "layer style")
        assertFalse(accepts(layer { put("ty", JsonPrimitive(2)) }), "image layer")
        assertFalse(accepts(layer { put("ty", JsonPrimitive(5)) }), "text layer")
        assertFalse(accepts(layer { put("ty", JsonPrimitive(13)) }), "camera")
        assertFalse(accepts(layer { put("ddd", JsonPrimitive(1)) }), "3D layer")
        assertFalse(accepts(shape(buildJsonObject { put("ty", "mm") })), "merge paths")
        val image = buildJsonObject {
            put("id", "image_0")
            put("w", 10)
            put("h", 10)
            put("u", "")
            put("p", "data:image/png;base64,AAAA")
        }
        assertFalse(accepts(with("assets" to buildJsonArray { add(image) })), "embedded image")
        assertFalse(accepts(with("chars" to buildJsonArray { add(buildJsonObject { put("ch", "A") }) })), "glyphs")
        assertFalse(accepts(with("fonts" to buildJsonObject { put("list", buildJsonArray { add(buildJsonObject { put("fName", "Sans") }) }) })), "fonts")
        assertTrue(accepts(layer { put("ef", buildJsonArray { }) }), "an empty effects list is no effect")
    }

    @Test
    fun precompsAndQuotedLayerTypesLeaveTheStill() {
        fun precompLayer(ref: String, type: JsonElement = JsonPrimitive(0)) = buildJsonObject {
            put("ty", type)
            put("refId", ref)
            put("ks", buildJsonObject {})
        }
        fun precomp(id: String, vararg refs: String) = buildJsonObject {
            put("id", id)
            put("layers", buildJsonArray { refs.forEach { ref -> add(precompLayer(ref)) } })
        }
        fun withPrecomps(root: JsonObject, vararg precomps: JsonObject) = with(
            "assets" to buildJsonArray { precomps.forEach(::add) },
            "layers" to buildJsonArray { add(root) },
        )
        // Lottie builds a precomp again for every reference: a loop overflows the stack and a doubling chain exhausts memory.
        assertFalse(accepts(withPrecomps(precompLayer("self"), precomp("self", "self"))), "a precomp that holds itself")
        assertFalse(accepts(withPrecomps(precompLayer("a"), precomp("a", "b", "b"), precomp("b"))), "a chain that doubles")
        // Lottie reads a quoted type as any whole number: "0", and also "0.0", " 0" or "0e0".
        for (type in listOf("0", "0.0", " 0", "0e0")) {
            val quoted = layer { put("ty", JsonPrimitive(type)) }
            assertFalse(accepts(quoted), "a precomp typed \"$type\", as Lottie reads it")
            assertTrue(CampaignLottieRules.hasPrecomps(quoted.toString()), "a precomp typed \"$type\"")
        }
        assertFalse(accepts(layer { put("ty", JsonPrimitive("5")) }), "a quoted text layer")
        // An asset that holds layers is a precomp, even when no layer draws it.
        val unused = with("assets" to buildJsonArray { add(precomp("unused")) })
        assertFalse(accepts(unused), "an unused precomp")
        assertTrue(CampaignLottieRules.hasPrecomps(unused.toString()), "an unused precomp")
        assertTrue(CampaignLottieRules.hasPrecomps(withPrecomps(precompLayer("a"), precomp("a")).toString()))
        assertFalse(CampaignLottieRules.hasPrecomps(good.toString()))
        // Lottie reads every copy of a repeated key where these rules would keep the last, so a key written twice, even escaped, leaves the still.
        for (key in listOf("layers", "l\\u0061yers")) {
            val repeated = good.toString().replaceFirst("{", """{"$key":[${precompLayer("self")}],""")
            assertFalse(CampaignLottieRules.accepts(repeated, CampaignLottieRules.MAX_HERO_CANVAS_PX), "a precomp behind a repeated \"$key\"")
            assertTrue(CampaignLottieRules.hasPrecomps(repeated), "a precomp behind a repeated \"$key\"")
        }
    }

    @Test
    fun aRuleBrokenInsideAPrecompStillCounts() {
        val precomp = buildJsonObject {
            put("id", "comp_0")
            put("layers", buildJsonArray { add(buildJsonObject { put("ty", 5) }) })
        }
        assertFalse(accepts(with("assets" to buildJsonArray { add(precomp) })))
    }

    @Test
    fun theHeroAndThePillArtMayCarryPicturesEmbeddedInTheFileWithinTheirSizes() {
        /** An image asset; [extra] replaces or adds keys. */
        fun picture(width: Int = 1920, height: Int = 1080, source: String = "data:image/png;base64,iVBORw0KGgo=", extra: Map<String, JsonElement> = emptyMap()) =
            JsonObject(
                mapOf("id" to JsonPrimitive("image_$width"), "w" to JsonPrimitive(width), "h" to JsonPrimitive(height), "u" to JsonPrimitive(""), "p" to JsonPrimitive(source), "e" to JsonPrimitive(1)) +
                    extra,
            )

        /** The hero's check of [good] drawing [pictures] in an image layer. */
        fun hero(vararg pictures: JsonObject): CampaignArtCheck {
            val imageLayer = layer {
                put("ty", JsonPrimitive(2))
                put("refId", JsonPrimitive("image_1920"))
            }
            val file = File(dir, "pictured.json").apply { writeText(JsonObject(imageLayer + ("assets" to JsonArray(pictures.toList()))).toString()) }
            return CampaignLottieRules.checkHero(file)
        }
        val full = CampaignArtCheck.FULL
        val still = CampaignArtCheck.STILL_ONLY
        val max = CampaignLottieRules.MAX_PICTURE_SIDE_PX
        val cases = mapOf(
            "a PNG" to (hero(picture()) to full),
            "a JPEG without u or e" to (hero(JsonObject(picture(source = "data:image/jpeg;base64,/9j/") - "u" - "e")) to full),
            "a WebP" to (hero(picture(source = "data:image/webp;base64,UklGRg==")) to full),
            "pictures declaring 2048 x 2048 in all" to (hero(picture(max, max / 2), picture(max - 1, max / 2), picture(1, max / 2)) to full),
            "more than that" to (hero(picture(max, max / 2), picture(max, max / 2), picture(1, 1)) to still),
            "a side over 2048" to (hero(picture(max + 1, 10)) to still),
            "no size" to (hero(picture(0, 10)) to still),
            "a picture named by file" to (hero(picture(source = "img_0.png", extra = mapOf("u" to JsonPrimitive("images/"), "e" to JsonPrimitive(0)))) to still),
            "a folder" to (hero(picture(extra = mapOf("u" to JsonPrimitive("images/")))) to still),
            "not flagged embedded" to (hero(picture(extra = mapOf("e" to JsonPrimitive(0)))) to still),
            "a GIF" to (hero(picture(source = "data:image/gif;base64,R0lGODlh")) to still),
            "an SVG" to (hero(picture(source = "data:image/svg+xml;base64,PHN2Zz4=")) to still),
            "data that doesn't decode" to (hero(picture(source = "data:image/png;base64,%%%")) to still),
        )
        assertEquals(cases.mapValues { it.value.second }, cases.mapValues { it.value.first })

        // The pill's art animations may carry pictures; its thumbnail's stay shapes only.
        val pictured = JsonObject(
            Json.parseToJsonElement(CampaignFixtures.PILL_LOTTIE_JSON).jsonObject + ("assets" to buildJsonArray { add(picture(1500, 300)) }),
        ).toString()
        val spec = CampaignFixtures.valid(CampaignFixtures.withPill()).spec.pill!!
        val thumbnail = CampaignFixtures.file("thumb-motion")
        val withThumbnail = spec.copy(thumbnail = spec.thumbnail!!.copy(light = spec.thumbnail!!.light.copy(lottie = CampaignAsset(thumbnail.url, thumbnail.sha256, 1, CampaignAssetKind.LOTTIE))))
        fun pill(thumbnailJson: String) = CampaignLottieRules.checkPill(
            withThumbnail,
            mapOf(
                CampaignFixtures.PILL_LOTTIE.sha256 to File(dir, "art.json").apply { writeText(pictured) },
                thumbnail.sha256 to File(dir, "thumb.json").apply { writeText(thumbnailJson) },
            ),
        )
        val square = CampaignFixtures.PILL_LOTTIE_JSON.replace("\"w\":1500", "\"w\":300")
        assertEquals(
            listOf(full, still),
            listOf(pill(square), pill(JsonObject(Json.parseToJsonElement(square).jsonObject + ("assets" to buildJsonArray { add(picture(300, 300)) })).toString())),
        )
    }

    @Test
    fun aPillAnimationKeepsItsStillsShapeAndHoldsEveryLastKeyframe() {
        val pill = CampaignFixtures.PILL_LOTTIE_JSON
        assertTrue(CampaignLottieRules.acceptsPill(pill, aspectRatio = 5.0))
        assertTrue(CampaignLottieRules.acceptsPill(pill, aspectRatio = 5.04), "within 1% of the still's shape")
        assertFalse(CampaignLottieRules.acceptsPill(pill, aspectRatio = 5.1), "another shape than its still")
        assertFalse(CampaignLottieRules.acceptsPill(pill.replace("\"w\":1500", "\"w\":2500").replace("\"h\":300", "\"h\":500"), 5.0), "canvas over 2048")
        assertFalse(CampaignLottieRules.acceptsPill(pill.replace(",\"h\":1}", "}"), 5.0), "Android drops a last keyframe that isn't held")
        assertTrue(CampaignLottieRules.acceptsPill(pill.replace(",\"h\":1}", ",\"e\":[1400,150,0]}"), 5.0), "or one with its own end value")
        // Lottie animates any keyframe list, whatever "a" says, and reads a quoted hold as a hold.
        for (flag in listOf("\"a\":0,", "\"a\":\"1\",", "")) {
            assertFalse(CampaignLottieRules.acceptsPill(pill.replace(",\"h\":1}", "}").replace("\"p\":{\"a\":1,", "\"p\":{$flag"), 5.0), "unheld with $flag")
        }
        assertTrue(CampaignLottieRules.acceptsPill(pill.replace(",\"h\":1}", ",\"h\":\"1\"}"), 5.0), "held with a quoted 1")
        assertFalse(CampaignLottieRules.acceptsPill(CampaignFixtures.HERO_LOTTIE_JSON, 16.0 / 9), "the hero's file ends on a keyframe Android drops")

        val spec = CampaignFixtures.valid(CampaignFixtures.withPill()).spec.pill!!
        val good = File(dir, "pill.json").apply { writeText(pill) }
        assertEquals(CampaignArtCheck.FULL, CampaignLottieRules.checkPill(spec, mapOf(CampaignFixtures.PILL_LOTTIE.sha256 to good)))
        assertEquals(CampaignArtCheck.STILL_ONLY, CampaignLottieRules.checkPill(spec, emptyMap()), "a missing file leaves the stills")
        assertNull(CampaignLottieRules.checkPill(spec.copy(art = spec.art!!.copy(light = spec.art!!.light.copy(lottie = null))), emptyMap()), "no animation, nothing to check")
    }
}
