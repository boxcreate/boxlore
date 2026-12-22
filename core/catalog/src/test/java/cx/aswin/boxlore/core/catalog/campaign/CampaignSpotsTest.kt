package cx.aswin.boxlore.core.catalog.campaign

import cx.aswin.boxlore.core.catalog.campaign.CampaignFixtures.ID
import cx.aswin.boxlore.core.catalog.campaign.CampaignFixtures.OTHER_ID
import cx.aswin.boxlore.core.catalog.campaign.CampaignFixtures.STARTS_AT_MS
import cx.aswin.boxlore.core.catalog.campaign.CampaignFixtures.otherCampaign
import cx.aswin.boxlore.core.catalog.campaign.CampaignFixtures.read
import cx.aswin.boxlore.core.catalog.campaign.CampaignFixtures.withPill
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/** A campaign per place on Home, each from its own flag, over real repositories with their own folders. */
class CampaignSpotsTest {
    @TempDir
    lateinit var dir: File

    private var now = STARTS_AT_MS + TimeUnit.DAYS.toMillis(1)
    private val spots by lazy { spots() }

    private fun spots() = CampaignSpots(CampaignSpot.entries.associateWith(::repository))

    private fun repository(spot: CampaignSpot): CampaignRepository {
        val root = File(dir, spot.flag)
        val files = CampaignAssetStore(File(root, CampaignAssetStore.DIRECTORY))
        return CampaignRepository(
            store = CampaignStore(File(root, CampaignStore.FILE_NAME)),
            files = files,
            source = { asset, _ ->
                val fixture = CampaignFixtures.ALL_FILES.first { it.sha256 == asset.sha256 }
                CampaignFetchResult.Stored(files.add(files.newTempFile().apply { writeBytes(fixture.bytes) }, fixture.sha256, fixture.contentType))
            },
            artDecoder = { _, _ -> CampaignArtCheck.FULL },
            webViewProbe =
            object : CampaignWebViewProbe {
                override fun currentVersion(): Long = 1L

                override fun probe() = CampaignProbe(passed = true, webViewVersion = 1L)
            },
            events = { _, _, _ -> },
            versionCode = CampaignFixtures.VERSION_CODE,
            languageTag = { null },
            clock = { now },
        )
    }

    /** A campaign called [id] listing [entries], downloaded at once. */
    private fun campaign(id: String, vararg entries: String, rules: Map<String, Any?> = emptyMap()): MutableMap<String, Any?> {
        val payload = withPill(rules = rules).apply {
            put("entries", entries.toList())
            put("spreadHours", 0.0)
        }
        if (id == ID) return payload
        val renamed = otherCampaign(payload).apply { put("id", id) }
        @Suppress("UNCHECKED_CAST")
        return replaceId(renamed, OTHER_ID, id) as MutableMap<String, Any?>
    }

    private fun replaceId(value: Any?, from: String, to: String): Any? = when (value) {
        is String -> value.replace(from, to)
        is Map<*, *> -> value.entries.associateTo(mutableMapOf<String, Any?>()) { (key, item) -> key as String to replaceId(item, from, to) }
        is List<*> -> value.map { replaceId(it, from, to) }
        else -> value
    }

    private suspend fun CampaignSpots.show(vararg payloads: Pair<CampaignSpot, Any?>) {
        payloads.forEach { (spot, payload) -> onFlagsLoaded(spot, if (payload == null) CampaignFlagRead.Off else read(payload)) }
        runPendingWork()
        onActivityCreated(restoredState = false)
    }

    private val CampaignSpots.ids: List<String?>
        get() = lineup.value.let { shown -> listOf(shown.logo, shown.hero).map { it?.campaign?.key?.id } + shown.strips.map { it.campaign.key.id } }

    @Test
    fun eachPlaceTakesItsOwnFlagsCampaignAheadOfTheSharedOneAndStoppingOneLeavesTheRest() = runTest {
        spots.show(CampaignSpot.ALL to campaign(ID, "logo", "hero", "pill"))
        assertEquals(listOf(ID, ID, ID), spots.ids, "one campaign still fills every place it lists")

        spots.show(
            CampaignSpot.LOGO to campaign("winter-logo", "logo", "pill"),
            CampaignSpot.HERO to campaign("year-hero", "hero"),
            CampaignSpot.STRIP to campaign("best-strip", "pill"),
        )
        assertEquals(listOf("winter-logo", "year-hero", "best-strip", ID), spots.ids, "a logo flag's campaign brings no strip of its own")

        spots.show(CampaignSpot.HERO to null, CampaignSpot.ALL to null)
        assertEquals(listOf("winter-logo", null, "best-strip"), spots.ids)

        // The next launch shows the same before any flag loads.
        val relaunched = spots()
        relaunched.onActivityCreated(restoredState = false)
        assertEquals(listOf("winter-logo", null, "best-strip"), relaunched.ids)
    }

    @Test
    fun aCloseEmptiesItsPlaceUntilTheNextBoundaryAndItsUndoBringsBackOnlyThat() = runTest {
        spots.show(
            CampaignSpot.ALL to campaign(ID, "hero", "pill"),
            CampaignSpot.HERO to campaign("year-hero", "hero", rules = mapOf("onClose" to "hide")),
            CampaignSpot.STRIP to campaign("best-strip", "pill"),
        )
        val number = spots.lineup.value.number
        val hero = requireNotNull(spots.lineup.value.hero)
        val strips = spots.lineup.value.strips

        assertNotNull(spots.close(CampaignSurface.HERO, hero.campaign.key, hero.boundary))
        assertFalse(requireNotNull(spots.lineup.value.hero).presence.heroShown, "the shared campaign's hero does not step in")
        strips.forEach { assertNotNull(spots.close(CampaignSurface.PILL, it.campaign.key, it.boundary)) }
        assertTrue(spots.lineup.value.strips.isEmpty())
        assertEquals(number, spots.lineup.value.number, "a × is no boundary")

        assertNotNull(spots.undoClose(CampaignSurface.PILL, strips.first().campaign.key))
        assertEquals(listOf("best-strip"), spots.lineup.value.strips.map { it.campaign.key.id })
        spots.onActivityCreated(restoredState = false)
        assertEquals(listOf(null, ID, "best-strip"), spots.ids, "the next boundary gives the hero to the shared campaign")
        assertNull(spots.close(CampaignSurface.HERO, hero.campaign.key, hero.boundary), "a tap from before the boundary changes nothing")
    }

    @Test
    fun aHeroThatTurnsIntoAStripJoinsTheRowAndTheSameCampaignInTwoFlagsShowsOnce() = runTest {
        spots.show(
            CampaignSpot.HERO to campaign("year-hero", "hero", rules = mapOf("onClose" to "pill")),
            CampaignSpot.STRIP to campaign("best-strip", "pill"),
            CampaignSpot.ALL to campaign("best-strip", "logo", "pill"),
        )
        assertEquals(listOf("best-strip", "year-hero", "best-strip"), spots.ids)
        val hero = requireNotNull(spots.lineup.value.hero)
        spots.close(CampaignSurface.HERO, hero.campaign.key, hero.boundary)
        assertEquals(listOf("best-strip", "year-hero"), spots.lineup.value.strips.map { it.campaign.key.id })
    }

    @Test
    fun aCampaignTwoFlagsCarryClosesAndComesBackAsOne() = runTest {
        for (shared in listOf(campaign("best-strip", "pill"), campaign("best-strip", "logo", "pill"))) {
            val spots = spots()
            spots.show(CampaignSpot.STRIP to campaign("best-strip", "pill"))
            // The shared flag joins a boundary later, so the two copies count their boundaries apart.
            spots.show(CampaignSpot.ALL to shared)
            val strip = spots.lineup.value.strips.single()
            assertNotNull(spots.close(CampaignSurface.PILL, strip.campaign.key, strip.boundary))
            assertTrue(spots.lineup.value.strips.isEmpty(), "its copy does not take the place it left")
            assertNotNull(spots.undoClose(CampaignSurface.PILL, strip.campaign.key))
            assertEquals(listOf("best-strip"), spots.lineup.value.strips.map { it.campaign.key.id })
        }
    }

    @Test
    fun countsAndPagesReachTheCampaignTheyNameOnceItIsOnHome() = runTest {
        val opened = async { spots.presentedCampaign("best-strip") }
        runCurrent()
        assertFalse(opened.isCompleted, "a restored page waits for the first boundary")
        spots.show(
            CampaignSpot.LOGO to campaign("winter-logo", "logo"),
            CampaignSpot.STRIP to campaign("best-strip", "pill"),
        )
        assertEquals("best-strip", opened.await()?.key?.id)
        assertNull(spots.presentedCampaign("gone"))

        val logo = requireNotNull(spots.lineup.value.logo).campaign.key
        val strip = spots.lineup.value.strips.single().campaign.key
        assertEquals(listOf(true, false), List(2) { spots.markShown(CampaignEntry.LOGO, logo) })
        assertTrue(spots.markShown(CampaignEntry.PILL, strip))
        assertTrue(spots.noteHint(CampaignHint.SHOWING, logo))
        assertFalse(spots.markShown(CampaignEntry.LOGO, logo.copy(digest = "gone")))
        spots.markOpened(strip)
        assertTrue(spots.snapshots().getValue(CampaignSpot.STRIP).listeners.getValue("best-strip").opened)

        spots.onPageSignal(strip.digest, CampaignPageSignal.ENDED)
        spots.onActivityCreated(restoredState = false)
        assertEquals(listOf<String?>("winter-logo", null), spots.ids, "the page that ended takes only its own campaign away")
    }

    @Test
    fun onlyALongTimeAwayBringsANewLineup() = runTest {
        spots.show(CampaignSpot.STRIP to campaign("best-strip", "pill"))
        val number = spots.lineup.value.number
        for ((away, expected) in listOf(CampaignRepository.AWAY_BOUNDARY_MS - 1 to number, CampaignRepository.AWAY_BOUNDARY_MS to number + 1)) {
            spots.onAppStopped()
            now += away
            spots.onAppStarted()
            assertEquals(expected, spots.lineup.value.number)
        }
    }
}
