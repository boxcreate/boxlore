package cx.aswin.boxlore.feature.home.campaign

import android.graphics.Bitmap
import android.graphics.Canvas
import com.airbnb.lottie.LottieDrawable
import cx.aswin.boxlore.core.catalog.campaign.ActiveCampaign
import cx.aswin.boxlore.core.catalog.campaign.CampaignArtCheck
import cx.aswin.boxlore.core.catalog.campaign.CampaignAsset
import cx.aswin.boxlore.core.catalog.campaign.CampaignAssetKind
import cx.aswin.boxlore.core.catalog.campaign.CampaignEntry
import cx.aswin.boxlore.core.catalog.campaign.CampaignFocus
import cx.aswin.boxlore.core.catalog.campaign.CampaignHero
import cx.aswin.boxlore.core.catalog.campaign.CampaignHeroPosition
import cx.aswin.boxlore.core.catalog.campaign.CampaignLogo
import cx.aswin.boxlore.core.catalog.campaign.CampaignLogoArt as CampaignLogoFiles
import cx.aswin.boxlore.core.catalog.campaign.CampaignLogoTint
import cx.aswin.boxlore.core.catalog.campaign.CampaignPage
import cx.aswin.boxlore.core.catalog.campaign.CampaignPill
import cx.aswin.boxlore.core.catalog.campaign.CampaignPillArt
import cx.aswin.boxlore.core.catalog.campaign.CampaignPillLayout
import cx.aswin.boxlore.core.catalog.campaign.CampaignPillThumbnail
import cx.aswin.boxlore.core.catalog.campaign.CampaignPresentation
import cx.aswin.boxlore.core.catalog.campaign.CampaignSpec
import cx.aswin.boxlore.core.catalog.campaign.CampaignText
import cx.aswin.boxlore.feature.home.campaign.CampaignLogoFixtures.campaign
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Base64 characters that decode to exactly the 24 KB embedded-image limit. */
private const val EMBEDDED_LIMIT_CHARS = CampaignLottieLimits.MAX_EMBEDDED_IMAGE_BYTES * 4 / 3

/**
 * The arm-time art check and the boundary decode: a still that doesn't decode refuses the spec, an
 * animation that breaks an authoring limit leaves the still only, and the decode Home draws from
 * keeps the dark files for full-colour art.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LottieCampaignArtDecoderTest {
    @get:Rule val folder = TemporaryFolder()

    private val files = mutableMapOf<String, File>()

    private fun stored(name: String, write: (File) -> Unit): CampaignAsset {
        val file = folder.newFile(name).also(write)
        val sha = name.hashCode().toUInt().toString(16).padStart(64, '0')
        files[sha] = file
        val kind = if (name.endsWith(".json")) CampaignAssetKind.LOTTIE else CampaignAssetKind.IMAGE
        return CampaignAsset("https://boxlore.in/c/ipl-2027/$name", sha, file.length().toInt(), kind)
    }

    private fun png(name: String, width: Int = 160, height: Int = 20) = stored(name) { file ->
        file.outputStream().use { Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun lottie(name: String, json: String = CampaignLogoFixtures.lottieJson()) = stored(name) { it.writeText(json) }

    private fun spec(
        still: CampaignAsset,
        animation: CampaignAsset?,
        darkStill: CampaignAsset? = null,
        heroArtwork: CampaignAsset? = null,
    ) = CampaignSpec(
        id = "ipl-2027",
        rev = 1,
        minVersionCode = null,
        startsAtMs = 0L,
        endsAtMs = 1L,
        entries = setOf(CampaignEntry.LOGO),
        logo = CampaignLogo(
            light = CampaignLogoFiles(still, animation),
            dark = darkStill?.let { CampaignLogoFiles(it, null) },
            tint = if (darkStill != null) CampaignLogoTint.NONE else CampaignLogoTint.THEME,
            aspectRatio = 7.58,
            loops = 1,
            label = CampaignText(mapOf("en" to CampaignLogoFixtures.LABEL)),
            tapHint = CampaignText(mapOf("en" to CampaignLogoFixtures.TAP_HINT)),
        ),
        hero = heroArtwork?.let { artwork ->
            CampaignHero(
                artwork = artwork,
                focus = CampaignFocus.CENTER,
                seed = null,
                label = CampaignText(mapOf("en" to "IPL")),
                title = CampaignText(mapOf("en" to "Cricket picks")),
                body = null,
                cta = CampaignText(mapOf("en" to "Open")),
                position = CampaignHeroPosition.FIRST,
            )
        },
        page = CampaignPage("https://boxlore.in/c/ipl-2027/", CampaignPresentation.FULLSCREEN, CampaignText(mapOf("en" to "Picks"))),
    )

    private fun check(spec: CampaignSpec) = runBlocking { LottieCampaignArtDecoder().validate(spec, files) }

    @Test
    fun `a decodable still and an animation within the limits arm in full`() {
        assertEquals(CampaignArtCheck.FULL, check(spec(png("still.png"), lottie("logo.json"))))
        assertEquals(CampaignArtCheck.FULL, check(spec(png("only.png"), null)))
    }

    @Test
    fun `a still, dark still or hero artwork that doesn't decode refuses the spec`() {
        val broken = stored("still.webp") { it.writeText("not an image") }
        val still = png("good.png")
        assertEquals(CampaignArtCheck.BROKEN, check(spec(broken, lottie("logo.json"))))
        assertEquals("a broken dark still", CampaignArtCheck.BROKEN, check(spec(still, null, darkStill = broken)))
        assertEquals("a broken hero artwork", CampaignArtCheck.BROKEN, check(spec(still, null, heroArtwork = broken)))
        assertEquals(CampaignArtCheck.FULL, check(spec(still, null, darkStill = png("dark.png"), heroArtwork = png("hero.png"))))
    }

    @Test
    fun `pill stills must keep their pixel rules or the spec is refused`() {
        fun withPill(art: CampaignAsset, thumbnail: CampaignAsset) = spec(png("logo-${art.url.hashCode()}-${thumbnail.url.hashCode()}.png"), null).copy(
            pill = CampaignPill(
                layout = CampaignPillLayout.ART,
                label = CampaignText(mapOf("en" to "Year one")),
                actionLabel = null,
                title = null,
                subtitle = null,
                edgeColor = 0x120B18,
                edgeColorDark = null,
                textColor = null,
                art = CampaignPillArt(CampaignLogoFiles(art, null), null, aspectRatio = 5.0, safeStart = 0.1, safeEnd = 0.9),
                thumbnail = CampaignPillThumbnail(CampaignLogoFiles(thumbnail, null), null),
                loops = 1,
            ),
        )
        val art = png("art.png", 1080, 216)
        val thumbnail = png("thumb.png", 168, 168)
        assertEquals(CampaignArtCheck.FULL, check(withPill(art, thumbnail)))
        assertEquals("art too short", CampaignArtCheck.BROKEN, check(withPill(png("short.png", 1000, 200), thumbnail)))
        assertEquals("art of another shape", CampaignArtCheck.BROKEN, check(withPill(png("wide.png", 1300, 216), thumbnail)))
        assertEquals("a thumbnail that isn't square", CampaignArtCheck.BROKEN, check(withPill(art, png("oblong.png", 200, 168))))
        assertEquals("a broken still", CampaignArtCheck.BROKEN, check(withPill(stored("broken.webp") { it.writeText("no") }, thumbnail)))
    }

    @Test
    fun `an animation that breaks a limit or doesn't parse leaves the still only`() {
        val still = png("still.png")
        val cases = mapOf(
            "longer than 5 s" to CampaignLogoFixtures.lottieJson(frames = 180),
            "with text" to CampaignLogoFixtures.lottieJson(extra = ""","fonts":{"list":[{"fName":"Sans","fFamily":"Sans","fStyle":"Regular","ascent":70}]}"""),
            "over 60 fps" to CampaignLogoFixtures.lottieJson().replace("\"fr\":30", "\"fr\":120"),
            "a canvas over 1024 px" to CampaignLogoFixtures.lottieJson().replace("\"w\":200", "\"w\":2048"),
            "not Lottie" to "{\"oops\":",
            "characters without fonts" to CampaignLogoFixtures.lottieJson(
                extra = ""","chars":[{"ch":"A","size":10,"style":"Regular","w":50,"fFamily":"Sans","data":{"shapes":[]}}]""",
            ),
            "an embedded image over 24 KB" to withImage(embedded(EMBEDDED_LIMIT_CHARS + 4)),
            "an image referenced by file name" to withImage(""""u":"images/","p":"img_0.png","e":0"""),
            // Lottie would build this precomp inside itself forever when drawing it.
            "a precomp that holds itself" to CampaignLogoFixtures.lottieJson().replace(
                "\"assets\":[]",
                "\"assets\":[{\"id\":\"self\",\"layers\":[{\"ty\":0,\"refId\":\"self\",\"ks\":{},\"ip\":0,\"op\":30,\"st\":0}]}]",
            ),
        )
        for ((label, json) in cases) {
            assertEquals(label, CampaignArtCheck.STILL_ONLY, check(spec(still, lottie("${label.hashCode()}.json", json))))
        }
    }

    @Test
    fun `an embedded image within 24 KB keeps the animation, decoded before it is drawn`() {
        assertEquals(CampaignArtCheck.FULL, check(spec(png("still.png"), lottie("small.json", withImage(embedded(EMBEDDED_LIMIT_CHARS))))))

        // Compose's LottieAnimation has no drawable callback, so Lottie never decodes an embedded
        // picture itself: drawing one left undecoded crashed Home. It is decoded as the file is read.
        val file = folder.newFile("picture.json").apply { writeText(withImage(embedded(EMBEDDED_LIMIT_CHARS))) }
        val composition = CampaignArtFiles.readAnimation(file, cacheKey = null)!!
        assertNotNull(composition.images.getValue("image_0").bitmap)
        val drawable = LottieDrawable().apply { setComposition(composition) }
        drawable.draw(Canvas(Bitmap.createBitmap(200, 40, Bitmap.Config.ARGB_8888)))

        // A picture that doesn't decode leaves the still instead of a crash.
        val broken = withImage(""""u":"","p":"data:image/png;base64,${"A".repeat(64)}","e":1""")
        assertEquals(CampaignArtCheck.STILL_ONLY, check(spec(png("still2.png"), lottie("broken.json", broken))))
        // So does a small picture that declares a huge size: nothing that big is ever allocated.
        val huge = withImage(embedded(EMBEDDED_LIMIT_CHARS)).replace(""""w":10,"h":10""", """"w":16384,"h":16384""")
        assertNull(CampaignArtFiles.readAnimation(folder.newFile("huge.json").apply { writeText(huge) }, cacheKey = null))
    }

    @Test
    fun `the hero's and the pill art's pictures decode within their own limits`() {
        fun decoded(json: String, limits: CampaignPictureLimits = CampaignPictureLimits.ART) =
            CampaignArtFiles.readAnimation(folder.newFile().apply { writeText(json) }, cacheKey = null, limits)?.images?.values?.map { it.bitmap?.width to it.bitmap?.height }
        val wide = withImage(embedded(64), listOf(2048 to 10))
        val cases = mapOf(
            "wider than the logo's canvas" to (decoded(wide) to listOf(2048 to 10)),
            "the same in the logo" to (decoded(wide, CampaignPictureLimits.LOGO) to null),
            "encoded larger than drawn" to (decoded(withImage(embedded(64, 4000, 10), listOf(2000 to 5))) to listOf(2000 to 5)),
            "encoded over twice the side limit" to (decoded(withImage(embedded(64, 4100, 10), listOf(2048 to 5))) to null),
            "over 2048 x 2048 declared in all" to (decoded(withImage(embedded(64), listOf(2048 to 2048, 1 to 1))) to null),
        )
        assertEquals(cases.mapValues { it.value.second }, cases.mapValues { it.value.first })

        // A picture encoded at under twice its drawn size is still sampled when decoding it whole would hold more than
        // 2048 x 2048 (a 4K export alone is 33 MB): it is scaled up a little instead.
        val budget = CampaignPictureLimits.ART.maxPixels
        for ((encoded, drawn) in listOf((3840 to 2160) to (2048 to 1152), (4095 to 4095) to (2048 to 2048), (4095 to 4095) to (2048 to 1))) {
            val sample = CampaignArtFiles.sampleSize(encoded.first, encoded.second, drawn.first, drawn.second, budget)
            val held = ((encoded.first + sample - 1) / sample).toLong() * ((encoded.second + sample - 1) / sample)
            assertTrue("$encoded drawn at $drawn holds $held pixels", held <= budget)
        }

        // As the pill is drawn its art may carry pictures, while its thumbnail stays shapes only, as it armed.
        val parts = ActiveCampaign.PillFiles(files.getValue(png("pill.png").sha256), folder.newFile("pictured.json").apply { writeText(withImage(embedded(64))) }, null, null)
        val pill = ActiveCampaign.Pill(
            layout = CampaignPillLayout.ART, label = "Year one", actionLabel = null, title = null, subtitle = null, edgeColor = null, edgeColorDark = null,
            textColor = null, art = parts, aspectRatio = 5.0, safeStart = 0.1, safeEnd = 0.9, thumbnail = parts, loops = 1,
        )
        val drawn = runBlocking { HomePillArtCache.load("pictured-pill", pill, density = 1f) }
        assertEquals(listOf(true, false), listOf(drawn?.art?.light?.animation != null, drawn?.thumbnail?.light?.animation != null))

        // The strip's animated WebP decodes no taller than any window draws the pill: 72dp, here at 2x.
        val strip = pill.copy(art = parts.copy(lottie = null, animatedWebp = folder.newFile("strip.webp").apply { writeBytes(animatedWebp(1080, 216)) }), loops = 2)
        val decoder = FakeWebpDecoder()
        val webp = runBlocking { HomePillArtCache.load("webp-pill", strip, density = 2f, webps = decoder) }
        assertNotNull(webp?.art?.light?.webp)
        assertEquals(listOf(listOf(720, 144, 2)), decoder.asked)
        val failed = runBlocking { HomePillArtCache.load("failed-pill", strip, density = 2f, webps = FakeWebpDecoder { throw OutOfMemoryError() }) }
        assertNotNull("a WebP that fails to decode keeps the pill", failed?.art?.light?.still)
        assertNull("on its still", failed?.art?.light?.motion)
    }

    /** A data URI holding a real [width] x [height] PNG padded to a base64 part [chars] long (3 bytes every 4 characters). */
    private fun embedded(chars: Int, width: Int = 10, height: Int = 10): String {
        val png = java.io.ByteArrayOutputStream().also { Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        val bytes = png + ByteArray(maxOf(0, chars * 3 / 4 - png.size))
        val base64 = java.util.Base64.getEncoder().encodeToString(bytes)
        return """"u":"","p":"data:image/png;base64,$base64","e":1"""
    }

    /** The fixture animation with an image asset of each declared size (10 x 10 by default), each with the source [source]. */
    private fun withImage(source: String, sizes: List<Pair<Int, Int>> = listOf(10 to 10)): String {
        val assets = sizes.mapIndexed { index, (width, height) -> """{"id":"image_$index","w":$width,"h":$height,$source}""" }
        return CampaignLogoFixtures.lottieJson().replace("\"assets\":[]", """"assets":[${assets.joinToString(",")}]""")
    }

    @Test
    fun `the boundary decode reads the dark files only for full-colour art`() {
        val still = folder.newFile("decode.png").also { file ->
            file.outputStream().use { Bitmap.createBitmap(160, 20, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        val animation = folder.newFile("decode.json").also { it.writeText(CampaignLogoFixtures.lottieJson()) }
        fun active(tint: CampaignLogoTint) = campaign(tint = tint).let { campaign ->
            campaign.copy(logo = campaign.logo!!.copy(still = still, lottie = animation, darkStill = still.takeIf { tint == CampaignLogoTint.NONE }))
        }

        val theme = runBlocking { CampaignArtFiles.decode(active(CampaignLogoTint.THEME)) }
        assertNotNull(theme?.animation)
        assertNull(theme?.darkStill)
        assertNotNull(runBlocking { CampaignArtFiles.decode(active(CampaignLogoTint.NONE)) }?.darkStill)

        val missing = active(CampaignLogoTint.THEME).let { it.copy(logo = it.logo!!.copy(still = File(folder.root, "gone.png"))) }
        assertNull("a still that's gone draws the wordmark", runBlocking { CampaignArtFiles.decode(missing) })

        // An animated WebP plays in place of a Lottie, decoded no taller than the logo draws (160dp / 7.58 wide, so 21.1dp, at 3x).
        val webp = folder.newFile("logo.webp").apply { writeBytes(animatedWebp(758, 100)) }
        fun withWebp(tint: CampaignLogoTint) = active(tint).let { it.copy(logo = it.logo!!.copy(lottie = null, animatedWebp = webp, darkAnimatedWebp = webp, loops = 3)) }
        val decoder = FakeWebpDecoder()
        val themed = CampaignArtFiles.decode(withWebp(CampaignLogoTint.THEME), density = 3f, webps = decoder)
        assertNotNull(themed?.webpFor(dark = false))
        assertNull("theme art has no dark file", themed?.webpFor(dark = true))
        assertEquals(listOf(listOf(485, 64, 3)), decoder.asked)
        assertNotNull(CampaignArtFiles.decode(withWebp(CampaignLogoTint.NONE), density = 3f, webps = FakeWebpDecoder())?.webpFor(dark = true))
        val failed = CampaignArtFiles.decode(withWebp(CampaignLogoTint.THEME), density = 3f, webps = FakeWebpDecoder { error("broken") })
        assertNotNull("a WebP that fails to decode keeps the logo", failed)
        assertNull("on its still", failed?.webpFor(dark = false))
    }
}
