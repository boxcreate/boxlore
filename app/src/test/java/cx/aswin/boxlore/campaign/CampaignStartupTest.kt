package cx.aswin.boxlore.campaign

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import cx.aswin.boxlore.core.catalog.campaign.CampaignArtCheck
import cx.aswin.boxlore.core.catalog.campaign.CampaignArtDecoder
import cx.aswin.boxlore.core.catalog.campaign.CampaignAssetStore
import cx.aswin.boxlore.core.catalog.campaign.CampaignEntry
import cx.aswin.boxlore.core.catalog.campaign.CampaignFetchResult
import cx.aswin.boxlore.core.catalog.campaign.CampaignHeroOutcome
import cx.aswin.boxlore.core.catalog.campaign.CampaignHeroPosition
import cx.aswin.boxlore.core.catalog.campaign.CampaignProbe
import cx.aswin.boxlore.core.catalog.campaign.CampaignRepository
import cx.aswin.boxlore.core.catalog.campaign.CampaignStatus
import cx.aswin.boxlore.core.catalog.campaign.CampaignStore
import cx.aswin.boxlore.core.catalog.campaign.CampaignSurface
import cx.aswin.boxlore.core.catalog.campaign.CampaignWebViewProbe
import cx.aswin.boxlore.feature.home.HeroPromoArt
import cx.aswin.boxlore.feature.home.HeroPromoUi
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.random.Random
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * The app's campaign wiring: flag reads, the startup gate and boundaries reach the repository in order.
 * Its coroutines run in `backgroundScope`, so the steps use `runCurrent` (which runs background work).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CampaignStartupTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val dir: File get() = temp.root
    private val art = "still".toByteArray()
    private val artSha = sha(art)

    /** Another campaign's art, the same size. */
    private val otherArt = "STILL".toByteArray()
    private var now = START_MS + TimeUnit.DAYS.toMillis(1)
    private val gate = CompletableDeferred<Unit>()

    /** When set, downloads wait on it, holding the repository as a slow download does. */
    private var download: CompletableDeferred<Unit>? = null

    private val payload =
        """
        {"schema":1,"id":"ipl-2027","rev":1,"startsAt":"2027-03-14T00:00:00+05:30","endsAt":"2027-06-01T00:00:00+05:30",
        "entries":["hero"],"hero":{"artwork":{"url":"https://boxlore.in/c/ipl-2027/hero.webp","sha256":"$artSha","bytes":${art.size}},
        "label":{"en":"Cricket season"},"title":{"en":"Podcasts for cricket season"},"cta":{"en":"See the picks"},"maxSessions":1},
        "page":{"url":"https://boxlore.in/c/ipl-2027/","title":{"en":"Best podcasts for this IPL"}}}
        """.trimIndent()

    private fun TestScope.startup(): Pair<CampaignStartup, CampaignRepository> {
        val files = CampaignAssetStore(File(dir, "assets"))
        val repository =
            CampaignRepository(
                store = CampaignStore(File(dir, CampaignStore.FILE_NAME)),
                files = files,
                source = { asset, _ ->
                    download?.await()
                    val bytes = if (asset.sha256 == artSha) art else otherArt
                    CampaignFetchResult.Stored(files.add(files.newTempFile().apply { writeBytes(bytes) }, asset.sha256, "image/webp"))
                },
                artDecoder = CampaignArtDecoder { _, _ -> CampaignArtCheck.FULL },
                webViewProbe =
                object : CampaignWebViewProbe {
                    override fun currentVersion(): Long = 1L

                    override fun probe() = CampaignProbe(passed = true, webViewVersion = 1L)
                },
                events = { _, _, _ -> },
                versionCode = 40,
                languageTag = { null },
                clock = { now },
                random = object : Random() {
                    override fun nextBits(bitCount: Int): Int = 0
                },
            )
        val dispatcher = StandardTestDispatcher(testScheduler)
        return CampaignStartup({ repository }, backgroundScope, 40, { gate.await() }, dispatcher) to repository
    }

    private fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private val owner =
        object : LifecycleOwner {
            override val lifecycle: Lifecycle get() = error("unused")
        }

    @Test
    fun aFlagReadArmsTheCampaignOnlyAfterTheStartupGateAndShowsItFromTheNextBoundary() = runTest {
        val (startup, repository) = startup()
        startup.start(LifecycleRegistry.createUnsafe(owner))
        startup.onActivityCreated(restoredState = false)

        startup.onFlagsLoaded(flag = "ipl_2027_in", payload = payload)
        runCurrent()
        assertEquals(CampaignStatus.PENDING, repository.snapshot().records.single().status)

        gate.complete(Unit)
        runCurrent()
        assertEquals(CampaignStatus.ARMED, repository.snapshot().records.single().status)
        assertNull(repository.activeCampaign.value)

        startup.onActivityCreated(restoredState = false)
        runCurrent()
        assertEquals("ipl-2027", repository.activeCampaign.value?.key?.id)
    }

    @Test
    fun homeGetsTheActiveCampaignsHeroSlideAndCountsItShownOnce() = runTest {
        gate.complete(Unit)
        val (startup, repository) = startup()
        startup.start(LifecycleRegistry.createUnsafe(owner))
        startup.onFlagsLoaded(flag = true, payload = payload)
        runCurrent()
        startup.onActivityCreated(restoredState = false)
        runCurrent()

        assertNull("no slide until its art is decoded", HeroPromoUi.from(repository.activeCampaign.value, art = null))
        val slide = HeroPromoUi.from(repository.activeCampaign.value, HeroPromoArt(DecodedArt, palette = null))
        assertEquals("Podcasts for cricket season", slide?.title)
        assertEquals("See the picks", slide?.cta)
        assertEquals("a payload without a position puts the slide first", CampaignHeroPosition.FIRST, slide?.position)

        val shown = mutableListOf<String>()
        repeat(2) { reportCampaignShown(repository, CampaignEntry.HERO) { id, rev, entry, surface -> shown += "$id|$rev|$entry|$surface" } }
        assertEquals(listOf("ipl-2027|1|hero|null"), shown)
    }

    @Test
    fun homesSessionCountAndCloseReachTheRepositoryAndAnalyticsOnce() = runTest {
        gate.complete(Unit)
        val (startup, repository) = startup()
        startup.start(LifecycleRegistry.createUnsafe(owner))
        startup.onFlagsLoaded(flag = true, payload = payload)
        runCurrent()
        startup.onActivityCreated(restoredState = false)
        runCurrent()
        val events = mutableListOf<String>()
        val home = AppHomeCampaigns({ repository }, onHidden = { id, rev, surface, outcome -> events += "hidden|$id|$rev|$surface|$outcome" }, onCapped = { id, rev -> events += "capped|$id|$rev" })

        repeat(2) { home.noteHeroSeen() }
        assertEquals("the hero stays until the next boundary", CampaignHeroOutcome.FIRST, home.presence.value?.hero)
        assertEquals(CampaignHeroOutcome.HIDE, home.close(CampaignSurface.HERO))
        assertEquals("the × applies at once", CampaignHeroOutcome.HIDE, home.presence.value?.hero)
        assertFalse("the pill had no ×", home.undoClose(CampaignSurface.PILL))
        assertTrue(home.undoClose(CampaignSurface.HERO))
        assertEquals(CampaignHeroOutcome.FIRST, home.presence.value?.hero)
        assertNull("no pill to close", home.close(CampaignSurface.PILL))
        assertEquals(listOf("capped|ipl-2027|1", "hidden|ipl-2027|1|hero|hide"), events)

        // A boundary brings another campaign while a count and a × wait for the repository: each event
        // names the campaign the repository counted or closed.
        val held = CompletableDeferred<Unit>().also { download = it }
        startup.onFlagsLoaded(flag = true, payload = payload.replace("ipl-2027", "wpl-2027").replace(artSha, sha(otherArt)))
        runCurrent()
        startup.onActivityCreated(restoredState = false)
        runCurrent()
        backgroundScope.launch { home.noteHeroSeen() }
        backgroundScope.launch { home.close(CampaignSurface.HERO) }
        runCurrent()
        held.complete(Unit)
        runCurrent()
        assertEquals("wpl-2027", repository.activeCampaign.value?.key?.id)
        assertEquals(listOf("capped|wpl-2027|1", "hidden|wpl-2027|1|hero|hide"), events.drop(2))
    }

    @Test
    fun aLongTimeAwayIsABoundaryAndAnUnknownReadChangesNothing() = runTest {
        gate.complete(Unit)
        val (startup, repository) = startup()
        startup.start(LifecycleRegistry.createUnsafe(owner))
        startup.onFlagsLoaded(flag = true, payload = payload)
        startup.onFlagsLoaded(flag = null, payload = null)
        runCurrent()

        startup.onStop(owner)
        runCurrent()
        now += TimeUnit.MINUTES.toMillis(30)
        startup.onStart(owner)
        runCurrent()
        assertNotNull(repository.activeCampaign.value)

        startup.onFlagsLoaded(flag = false, payload = payload)
        startup.onStop(owner)
        runCurrent()
        now += TimeUnit.MINUTES.toMillis(30)
        startup.onStart(owner)
        runCurrent()
        assertNull(repository.activeCampaign.value)
    }

    private companion object {
        /** 2027-03-14T00:00:00+05:30. */
        const val START_MS = 1_804_962_600_000L

        /** Stands in for the decoded art, which Home decodes on a device. */
        val DecodedArt =
            object : ImageBitmap {
                override val width = 1
                override val height = 1
                override val colorSpace = ColorSpaces.Srgb
                override val hasAlpha = false
                override val config = ImageBitmapConfig.Argb8888

                override fun readPixels(buffer: IntArray, startX: Int, startY: Int, width: Int, height: Int, bufferOffset: Int, stride: Int) = Unit

                override fun prepareToDraw() = Unit
            }
    }
}
