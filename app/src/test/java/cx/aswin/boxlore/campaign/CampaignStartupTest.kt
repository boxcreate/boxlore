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
import cx.aswin.boxlore.core.catalog.campaign.CampaignPresence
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
        repeat(2) { reportCampaignShown(repository, CampaignEntry.HERO) { id, rev, entry, surface, placement -> shown += "$id|$rev|$entry|$surface|$placement" } }
        assertEquals("the hero's shown carries no placement", listOf("ipl-2027|1|hero|null|null"), shown)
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
        val home = AppHomeCampaigns(
            { repository },
            onHidden = { id, rev, surface, outcome -> events += "hidden|$id|$rev|$surface|$outcome" },
            onCapped = { id, rev -> events += "capped|$id|$rev" },
            onUnhidden = { id, rev, surface -> events += "unhidden|$id|$rev|$surface" },
        )
        val shown = requireNotNull(repository.activeCampaign.value)
        val at = repository.boundaries.value.number

        repeat(2) { home.noteHeroSeen(shown.key, at) }
        assertEquals("the hero stays until the next boundary", CampaignHeroOutcome.FIRST, home.presence.value?.hero)
        assertEquals(CampaignHeroOutcome.HIDE, home.close(CampaignSurface.HERO, shown.key, at))
        assertEquals("the × applies at once", CampaignHeroOutcome.HIDE, home.presence.value?.hero)
        assertFalse("the pill had no ×", home.undoClose(CampaignSurface.PILL))
        assertTrue(home.undoClose(CampaignSurface.HERO))
        assertEquals(CampaignHeroOutcome.FIRST, home.presence.value?.hero)
        assertNull("no pill to close", home.close(CampaignSurface.PILL, shown.key, at))
        assertFalse("one Undo per ×", home.undoClose(CampaignSurface.HERO))
        assertEquals(listOf("capped|ipl-2027|1", "hidden|ipl-2027|1|hero|hide", "unhidden|ipl-2027|1|hero"), events)

        // A boundary brings another campaign while a count, a × and a page open from the first one wait
        // for the repository: none of them acts on the new campaign, and the open marks the first.
        val held = CompletableDeferred<Unit>().also { download = it }
        startup.onFlagsLoaded(flag = true, payload = payload.replace("ipl-2027", "wpl-2027").replace(artSha, sha(otherArt)))
        runCurrent()
        startup.onActivityCreated(restoredState = false)
        runCurrent()
        backgroundScope.launch { home.noteHeroSeen(shown.key, at) }
        backgroundScope.launch { home.close(CampaignSurface.HERO, shown.key, at) }
        openCampaign(shown, hasWebView = { true }, openBrowser = { false }, navigate = {}, markOpened = { key -> backgroundScope.launch { repository.markOpened(key) } })
        runCurrent()
        held.complete(Unit)
        runCurrent()
        val next = requireNotNull(repository.activeCampaign.value)
        assertEquals("wpl-2027", next.key.id)
        assertEquals("nothing counted or closed for the new campaign", 3, events.size)
        assertEquals(CampaignHeroOutcome.FIRST, home.presence.value?.hero)
        val listeners = repository.snapshot().listeners
        assertTrue("the open marks the campaign whose page opened", listeners.getValue("ipl-2027").opened)
        assertFalse(listeners["wpl-2027"]?.opened == true)
        home.noteHeroSeen(next.key, repository.boundaries.value.number)
        assertEquals("its own count still counts", "capped|wpl-2027|1", events.last())
    }

    @Test
    fun aCampaignPageOpensInTheAppOrTheBrowserAndOnlyAnOpenThatHappenedIsNoted() {
        val campaign = testCampaign()
        val steps = mutableListOf<String>()
        fun open(webView: Boolean, browserOpens: Boolean) =
            openCampaign(
                campaign,
                hasWebView = { webView },
                openBrowser = { browserOpens.also { steps += "browser" } },
                navigate = { steps += "route" },
                markOpened = { key -> steps += "opened|${key.id}" },
            )

        open(webView = true, browserOpens = false)
        assertEquals(listOf("route", "opened|ipl-2027"), steps)
        steps.clear()
        open(webView = false, browserOpens = false)
        assertEquals("no app could open it: nothing to note", listOf("browser"), steps)
        steps.clear()
        open(webView = false, browserOpens = true)
        assertEquals(listOf("browser", "opened|ipl-2027"), steps)
    }

    @Test
    fun anOpenOrShowingSaysWhereTheHeroOrPillWasAtThatMoment() {
        val key = testCampaign().key
        fun at(hero: CampaignHeroOutcome, pill: Boolean = true) = CampaignPresence(key, hero, pill)
        fun placement(entry: CampaignEntry, presence: CampaignPresence?) = campaignPlacement(entry, key) { presence }

        assertEquals("first", placement(CampaignEntry.HERO, at(CampaignHeroOutcome.FIRST)))
        assertEquals("end", placement(CampaignEntry.HERO, at(CampaignHeroOutcome.END)))
        assertEquals(PLACEMENT_LISTED, placement(CampaignEntry.PILL, at(CampaignHeroOutcome.FIRST)))
        assertEquals(PLACEMENT_LISTED, placement(CampaignEntry.PILL, at(CampaignHeroOutcome.HIDE)))
        assertEquals("the hero's rules moved it into the pill", PLACEMENT_FROM_HERO, placement(CampaignEntry.PILL, at(CampaignHeroOutcome.PILL)))
        assertNull("the logo has no place", campaignPlacement(CampaignEntry.LOGO, key) { error("the logo never reads presence") })
        assertNull("another campaign's presence", placement(CampaignEntry.HERO, CampaignPresence(key.copy(id = "wpl-2027"), CampaignHeroOutcome.FIRST, pill = false)))
        assertNull(placement(CampaignEntry.PILL, presence = null))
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
