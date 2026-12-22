package cx.aswin.boxlore.core.catalog.campaign

import cx.aswin.boxlore.core.catalog.campaign.CampaignFixtures.read
import cx.aswin.boxlore.core.catalog.campaign.CampaignFixtures.spec
import cx.aswin.boxlore.core.catalog.campaign.CampaignFixtures.valid
import cx.aswin.boxlore.core.catalog.campaign.CampaignFixtures.withPill
import cx.aswin.boxlore.core.catalog.campaign.CampaignFixtures.withWebp
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/**
 * The animated WebP's arm-time checks, read from its RIFF container: what they keep, every file that
 * leaves the still only, and how arming folds them into each surface's own check.
 */
class CampaignWebpRulesTest {
    @TempDir
    lateinit var dir: File

    private fun stored(name: String, bytes: ByteArray) = File(dir, name).apply { writeBytes(bytes) }

    @Test
    fun aWebpReplacesItsLottieWhenArmedAndBreakingTheRulesKeepsEachSurfacesStill() = runTest {
        val fetched = mutableListOf<String>()
        val broken = CampaignFixtures.file("not-animated", "image/webp")
        val assets = CampaignAssetStore(File(dir, "assets"))
        val repository = CampaignRepository(
            store = CampaignStore(File(dir, CampaignStore.FILE_NAME)),
            files = assets,
            source = { asset, _ ->
                fetched += asset.url
                val fixture = (CampaignFixtures.ALL_FILES + broken).first { it.sha256 == asset.sha256 }
                CampaignFetchResult.Stored(assets.add(assets.newTempFile().apply { writeBytes(fixture.bytes) }, fixture.sha256, fixture.contentType))
            },
            artDecoder = { _, _ -> CampaignArtCheck.FULL },
            webViewProbe = object : CampaignWebViewProbe {
                override fun currentVersion(): Long = 1L

                override fun probe(): CampaignProbe = CampaignProbe(true, 1L)
            },
            events = { _, _, _ -> error("nothing is refused") },
            versionCode = CampaignFixtures.VERSION_CODE,
            languageTag = { null },
            clock = { CampaignFixtures.STARTS_AT_MS + 1 },
        )
        suspend fun armAndShow(payload: Map<String, Any?>): Pair<ActiveCampaign, CampaignRecord> {
            repository.onFlagsLoaded(read(payload))
            repository.applyNow()
            val shown = requireNotNull(repository.activeCampaign.value)
            return shown to repository.snapshot().records.single { it.key == shown.key }
        }

        val (shown, armed) = armAndShow(withWebp())
        assertEquals(CampaignFixtures.LOGO_WEBP.bytes.toList(), shown.logo?.animatedWebp?.readBytes()?.toList())
        assertEquals(CampaignFixtures.HERO_WEBP.bytes.toList(), shown.hero?.animatedWebp?.readBytes()?.toList())
        assertEquals(CampaignFixtures.PILL_WEBP.bytes.toList(), shown.pill?.art?.animatedWebp?.readBytes()?.toList())
        assertEquals(listOf(null, null, null), listOf(shown.logo?.lottie, shown.hero?.animation, shown.pill?.art?.lottie), "no Lottie plays beside a WebP")
        assertTrue(fetched.none { it in listOf(CampaignFixtures.LOTTIE, CampaignFixtures.PILL_LOTTIE).map { lottie -> lottie.url } }, "nor is it downloaded")
        assertEquals(listOf(CampaignArtCheck.FULL, CampaignArtCheck.FULL, CampaignArtCheck.FULL), listOf(armed.art, armed.heroArt, armed.pillArt))

        // A still WebP where an animation belongs: each surface draws its still, and the campaign still shows.
        val (fallback, record) = armAndShow(withWebp(withPill(spec(rev = 2)), logo = broken, hero = broken, pill = broken))
        assertEquals(2, fallback.key.rev)
        assertEquals(listOf(null, null, null), listOf(fallback.logo?.animatedWebp, fallback.hero?.animatedWebp, fallback.pill?.art?.animatedWebp))
        assertEquals(listOf(CampaignArtCheck.STILL_ONLY, CampaignArtCheck.STILL_ONLY, CampaignArtCheck.STILL_ONLY), listOf(record.art, record.heroArt, record.pillArt))
    }

    @Test
    fun theRealCampaignFilesKeepTheRules() {
        assertEquals(CampaignWebpRules.Animation(160, 24, 34, 1_980), CampaignWebpRules.read(CampaignFixtures.LOGO_WEBP.bytes))
        assertEquals(CampaignWebpRules.Animation(270, 54, 27, 3_000), CampaignWebpRules.read(CampaignFixtures.PILL_WEBP.bytes))
        assertEquals(CampaignWebpRules.Animation(112, 63, 57, 4_488), CampaignWebpRules.read(CampaignFixtures.HERO_WEBP.bytes))

        val spec = valid(withWebp()).spec
        val files = listOf(CampaignFixtures.LOGO_WEBP, CampaignFixtures.HERO_WEBP, CampaignFixtures.PILL_WEBP).associate { it.sha256 to stored(it.name, it.bytes) }
        assertEquals(CampaignArtCheck.FULL, CampaignWebpRules.checkLogo(spec.logo!!, files))
        assertEquals(CampaignArtCheck.FULL, CampaignWebpRules.checkHero(files[CampaignFixtures.HERO_WEBP.sha256]))
        assertEquals(CampaignArtCheck.FULL, CampaignWebpRules.checkPill(spec.pill!!, files))
        assertEquals(CampaignArtCheck.STILL_ONLY, CampaignWebpRules.checkPill(spec.pill!!, emptyMap()), "a missing file leaves the stills")
        assertNull(CampaignWebpRules.checkLogo(valid().spec.logo!!, files), "a logo without a WebP has nothing to check")
        assertNull(CampaignWebpRules.checkPill(valid(CampaignFixtures.withPill()).spec.pill!!, files))
    }

    @Test
    fun theCanvasMustFitItsSurfaceAndHaveItsStillsShape() {
        val logo = CampaignWebpRules.read(CampaignFixtures.LOGO_WEBP.bytes)
        assertTrue(CampaignWebpRules.accepts(logo, CampaignWebpRules.MAX_LOGO_CANVAS_PX, aspectRatio = 6.7), "within 1% of its shape")
        assertFalse(CampaignWebpRules.accepts(logo, CampaignWebpRules.MAX_LOGO_CANVAS_PX, aspectRatio = 6.0), "another shape")
        assertEquals(CampaignArtCheck.STILL_ONLY, CampaignWebpRules.checkLogo(valid(withWebp()).spec.logo!!.copy(aspectRatio = 5.0), mapOf(CampaignFixtures.LOGO_WEBP.sha256 to stored("logo", CampaignFixtures.LOGO_WEBP.bytes))))

        assertTrue(CampaignWebpRules.accepts(CampaignWebpRules.read(animated(1024, 154)), CampaignWebpRules.MAX_LOGO_CANVAS_PX))
        assertFalse(CampaignWebpRules.accepts(CampaignWebpRules.read(animated(1025, 154)), CampaignWebpRules.MAX_LOGO_CANVAS_PX), "a logo over 1024 px")
        assertTrue(CampaignWebpRules.accepts(CampaignWebpRules.read(animated(2048, 1152)), CampaignWebpRules.MAX_HERO_CANVAS_PX))
        assertEquals(CampaignArtCheck.STILL_ONLY, CampaignWebpRules.checkHero(stored("big", animated(2049, 1152))), "a hero over 2048 px")
        assertFalse(CampaignWebpRules.accepts(CampaignWebpRules.read(animated(2050, 410)), CampaignWebpRules.MAX_PILL_CANVAS_PX, aspectRatio = 5.0), "a strip over 2048 px")
    }

    @Test
    fun aLoopOf20sOrLessIn2To600FramesPlays() {
        fun accepts(durations: List<Int>) = CampaignWebpRules.accepts(CampaignWebpRules.read(animated(durations = durations)), CampaignWebpRules.MAX_HERO_CANVAS_PX)
        assertTrue(accepts(List(2) { 10_000 }), "exactly 20 s")
        assertFalse(accepts(List(2) { 10_001 }), "over 20 s")
        assertTrue(accepts(List(600) { 10 }), "600 frames")
        assertFalse(accepts(List(601) { 10 }), "601 frames")
        assertFalse(accepts(listOf(100)), "a single frame")
        assertFalse(accepts(List(3) { 0 }), "no time at all")
    }

    @Test
    fun aFileThatIsNotAnAnimatedWebpOrIsMalformedLeavesTheStill() {
        val frames = List(4) { frame(width = 500, height = 100, duration = 100) }
        val cases = mapOf(
            "not animated" to riff(vp8x(500, 100, flags = ALPHA), anim(), *frames.toTypedArray()),
            "a still WebP" to riff(chunk("VP8L", ByteArray(9))),
            "no ANIM chunk" to riff(vp8x(500, 100), *frames.toTypedArray()),
            "a frame before ANIM" to riff(vp8x(500, 100), frames[0], anim(), *frames.drop(1).toTypedArray()),
            "a frame outside the canvas" to riff(vp8x(500, 100), anim(), frame(width = 500, height = 100, duration = 100, x = 2), *frames.toTypedArray()),
            "a frame without image data" to riff(vp8x(500, 100), anim(), chunk("ANMF", frameHeader(500, 100, 100)), *frames.toTypedArray()),
            "not RIFF" to animated().copyOf().also { "RIFX".toByteArray().copyInto(it) },
            "a RIFF size past the file" to animated().also { le32(it.size).copyInto(it, destinationOffset = 4) },
            "a truncated file" to animated().let { it.copyOf(it.size - 3) },
            "a truncated real file" to CampaignFixtures.HERO_WEBP.bytes.let { it.copyOf(it.size / 2) },
            "a chunk running past the end" to animated().also { bytes -> le32(bytes.size).copyInto(bytes, destinationOffset = firstFrameAt(bytes) + 4) },
            "an image chunk running past its frame" to riff(vp8x(500, 100), anim(), chunk("ANMF", frameHeader(500, 100, 100) + "VP8L".toByteArray() + le32(64) + ByteArray(8)), *frames.toTypedArray()),
            "a missing pad byte" to riff(vp8x(500, 100), anim(), *frames.toTypedArray()).let { bytes -> (bytes + chunk("XMP ", ByteArray(3))).copyOf(bytes.size + 11).withRiffSize() },
            "empty" to ByteArray(0),
        )
        for ((label, bytes) in cases) {
            assertFalse(CampaignWebpRules.accepts(CampaignWebpRules.read(bytes), CampaignWebpRules.MAX_HERO_CANVAS_PX), label)
            assertEquals(CampaignArtCheck.STILL_ONLY, CampaignWebpRules.checkHero(stored(label, bytes)), label)
        }
        assertEquals(CampaignArtCheck.STILL_ONLY, CampaignWebpRules.checkHero(null))
        assertEquals(CampaignArtCheck.STILL_ONLY, CampaignWebpRules.checkHero(File(dir, "gone.webp")))
        // Chunks the rules don't read are walked past, padding and all.
        val withExtras = riff(vp8x(500, 100), chunk("ICCP", ByteArray(3)), anim(), *frames.toTypedArray(), chunk("EXIF", ByteArray(5)))
        assertTrue(CampaignWebpRules.accepts(CampaignWebpRules.read(withExtras), CampaignWebpRules.MAX_HERO_CANVAS_PX))
    }

    /** An animated WebP of [width] × [height] whose frames last [durations] ms, each a whole-canvas frame. */
    private fun animated(width: Int = 500, height: Int = 100, durations: List<Int> = List(10) { 100 }): ByteArray =
        riff(vp8x(width, height), anim(), *durations.map { frame(width, height, it) }.toTypedArray())

    private fun riff(vararg chunks: ByteArray): ByteArray {
        val body = "WEBP".toByteArray() + chunks.fold(ByteArray(0)) { all, chunk -> all + chunk }
        return "RIFF".toByteArray() + le32(body.size) + body
    }

    private fun ByteArray.withRiffSize(): ByteArray = also { le32(it.size - 8).copyInto(it, destinationOffset = 4) }

    private fun chunk(tag: String, payload: ByteArray): ByteArray = tag.toByteArray() + le32(payload.size) + payload + ByteArray(payload.size % 2)

    private fun vp8x(width: Int, height: Int, flags: Int = ALPHA or ANIMATION): ByteArray = chunk("VP8X", byteArrayOf(flags.toByte(), 0, 0, 0) + le24(width - 1) + le24(height - 1))

    private fun anim() = chunk("ANIM", ByteArray(6))

    private fun frameHeader(width: Int, height: Int, duration: Int, x: Int = 0) = le24(x / 2) + le24(0) + le24(width - 1) + le24(height - 1) + le24(duration) + byteArrayOf(0)

    private fun frame(width: Int, height: Int, duration: Int, x: Int = 0) = chunk("ANMF", frameHeader(width, height, duration, x) + chunk("VP8L", ByteArray(5)))

    /** Where the first `ANMF` chunk starts in a file [animated] built. */
    private fun firstFrameAt(bytes: ByteArray): Int = String(bytes, Charsets.US_ASCII).indexOf("ANMF")

    private fun le24(value: Int) = byteArrayOf(value.toByte(), (value shr 8).toByte(), (value shr 16).toByte())

    private fun le32(value: Int) = le24(value) + (value ushr 24).toByte()

    private companion object {
        const val ALPHA = 0x10
        const val ANIMATION = 0x02
    }
}
