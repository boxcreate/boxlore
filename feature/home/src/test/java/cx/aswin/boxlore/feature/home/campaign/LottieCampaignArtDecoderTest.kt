package cx.aswin.boxlore.feature.home.campaign

import android.graphics.Bitmap
import cx.aswin.boxlore.core.catalog.campaign.CampaignArtCheck
import cx.aswin.boxlore.core.catalog.campaign.CampaignAsset
import cx.aswin.boxlore.core.catalog.campaign.CampaignAssetKind
import cx.aswin.boxlore.core.catalog.campaign.CampaignEntry
import cx.aswin.boxlore.core.catalog.campaign.CampaignLogo
import cx.aswin.boxlore.core.catalog.campaign.CampaignLogoArt as CampaignLogoFiles
import cx.aswin.boxlore.core.catalog.campaign.CampaignLogoTint
import cx.aswin.boxlore.core.catalog.campaign.CampaignPage
import cx.aswin.boxlore.core.catalog.campaign.CampaignPresentation
import cx.aswin.boxlore.core.catalog.campaign.CampaignSpec
import cx.aswin.boxlore.core.catalog.campaign.CampaignText
import cx.aswin.boxlore.feature.home.campaign.CampaignLogoFixtures.campaign
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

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

    private fun png(name: String) = stored(name) { file ->
        file.outputStream().use { Bitmap.createBitmap(160, 20, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun lottie(name: String, json: String = CampaignLogoFixtures.lottieJson()) = stored(name) { it.writeText(json) }

    private fun spec(still: CampaignAsset, animation: CampaignAsset?) = CampaignSpec(
        id = "ipl-2027",
        rev = 1,
        minVersionCode = null,
        startsAtMs = 0L,
        endsAtMs = 1L,
        entries = setOf(CampaignEntry.LOGO),
        logo = CampaignLogo(
            light = CampaignLogoFiles(still, animation),
            dark = null,
            tint = CampaignLogoTint.THEME,
            aspectRatio = 7.58,
            loops = 1,
            label = CampaignText(mapOf("en" to CampaignLogoFixtures.LABEL)),
            tapHint = CampaignText(mapOf("en" to CampaignLogoFixtures.TAP_HINT)),
        ),
        hero = null,
        page = CampaignPage("https://boxlore.in/c/ipl-2027/", CampaignPresentation.FULLSCREEN, CampaignText(mapOf("en" to "Picks"))),
    )

    private fun check(spec: CampaignSpec) = runBlocking { LottieCampaignArtDecoder().validate(spec, files) }

    @Test
    fun `a decodable still and an animation within the limits arm in full`() {
        assertEquals(CampaignArtCheck.FULL, check(spec(png("still.png"), lottie("logo.json"))))
        assertEquals(CampaignArtCheck.FULL, check(spec(png("only.png"), null)))
    }

    @Test
    fun `a still that doesn't decode refuses the spec`() {
        val broken = stored("still.webp") { it.writeText("not an image") }
        assertEquals(CampaignArtCheck.BROKEN, check(spec(broken, lottie("logo.json"))))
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
        )
        for ((label, json) in cases) {
            assertEquals(label, CampaignArtCheck.STILL_ONLY, check(spec(still, lottie("${label.hashCode()}.json", json))))
        }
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
    }
}
