package cx.aswin.boxlore.core.catalog.campaign

import cx.aswin.boxlore.core.catalog.campaign.CampaignFixtures.ENDS_AT_MS
import cx.aswin.boxlore.core.catalog.campaign.CampaignFixtures.OTHER_ID
import cx.aswin.boxlore.core.catalog.campaign.CampaignFixtures.STARTS_AT_MS
import cx.aswin.boxlore.core.catalog.campaign.CampaignFixtures.otherCampaign
import cx.aswin.boxlore.core.catalog.campaign.CampaignFixtures.read
import cx.aswin.boxlore.core.catalog.campaign.CampaignFixtures.section
import cx.aswin.boxlore.core.catalog.campaign.CampaignFixtures.spec
import cx.aswin.boxlore.core.catalog.campaign.CampaignFixtures.valid
import cx.aswin.boxlore.core.catalog.campaign.CampaignFixtures.withHeroAnimation
import cx.aswin.boxlore.core.catalog.campaign.CampaignFixtures.withPill
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.random.Random
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/** Learning, downloading, arming and presentation boundaries, with a fake clock, files and checks. */
@Suppress("LargeClass") // One repository fixture walks a campaign's whole life; splitting it would copy the fixture.
class CampaignRepositoryTest {
    @TempDir
    lateinit var dir: File

    private var now = STARTS_AT_MS + TimeUnit.DAYS.toMillis(1)
    private var delayMs = 0L
    private var language: String? = null
    private var art = CampaignArtCheck.FULL
    private var webView = 100L
    private var probePasses = true
    private var probes = 0
    private val fetched = mutableListOf<String>()
    private var fetch: (CampaignAsset) -> CampaignFetchResult = ::storeFixture
    private val rejections = mutableListOf<Triple<String?, Int?, CampaignRejectReason>>()

    private val assetDir get() = File(dir, "assets")
    private val assets get() = CampaignAssetStore(assetDir)

    private fun storeFixture(asset: CampaignAsset): CampaignFetchResult = store(CampaignFixtures.ALL_FILES.first { it.sha256 == asset.sha256 })

    private fun store(fixture: CampaignFixtures.FixtureFile): CampaignFetchResult {
        val temp = assets.newTempFile().apply { writeBytes(fixture.bytes) }
        return CampaignFetchResult.Stored(assets.add(temp, fixture.sha256, fixture.contentType))
    }

    private fun repository(decoder: CampaignArtDecoder? = CampaignArtDecoder { _, _ -> art }) =
        CampaignRepository(
            store = CampaignStore(File(dir, CampaignStore.FILE_NAME)),
            files = assets,
            source = { asset, _ ->
                fetched += asset.url
                fetch(asset)
            },
            artDecoder = decoder,
            webViewProbe =
            object : CampaignWebViewProbe {
                override fun currentVersion(): Long = webView

                override fun probe(): CampaignProbe {
                    probes++
                    return CampaignProbe(probePasses, webView)
                }
            },
            events = { id, rev, reason -> rejections += Triple(id, rev, reason) },
            versionCode = CampaignFixtures.VERSION_CODE,
            languageTag = { language },
            clock = { now },
            random = object : Random() {
                override fun nextBits(bitCount: Int): Int = 0

                override fun nextLong(until: Long): Long = delayMs
            },
        )

    /** Learns and arms [payload], then applies a boundary. */
    private suspend fun CampaignRepository.armAndShow(payload: Any? = spec()) {
        onFlagsLoaded(read(payload))
        runPendingWork()
        boundary()
    }

    /** A fresh Activity: a presentation boundary. */
    private suspend fun CampaignRepository.boundary() = onActivityCreated(restoredState = false)

    private val CampaignRepository.shownKey: CampaignSpecKey get() = requireNotNull(activeCampaign.value).key

    /** Home's count, × and open for the campaign on screen now, at this boundary. */
    private suspend fun CampaignRepository.noteHeroSeen() = noteHeroSeen(shownKey, boundaries.value.number)

    private suspend fun CampaignRepository.close(surface: CampaignSurface) = close(surface, shownKey, boundaries.value.number)

    private suspend fun CampaignRepository.markOpened() = markOpened(shownKey)

    /** Every state write fails until [allowWrites], as on a full disk. */
    private fun blockWrites() {
        val stateFile = File(dir, CampaignStore.FILE_NAME).apply { delete() }
        File(stateFile, "blocker").apply { parentFile.mkdirs() }.writeText("x")
    }

    private fun allowWrites() {
        File(dir, CampaignStore.FILE_NAME).deleteRecursively()
    }

    private suspend fun CampaignRepository.status(digest: String) = snapshot().records.single { it.key.digest == digest }.status

    @Test
    fun aFirstLaunchShowsNothing() = runTest {
        val repository = repository()
        repository.boundary()

        assertNull(repository.activeCampaign.value)
    }

    @Test
    fun anArmedSpecShowsOnlyFromTheNextBoundary() = runTest {
        val repository = repository()
        repository.boundary()
        repository.onFlagsLoaded(valid())
        repository.runPendingWork()
        assertNull(repository.activeCampaign.value, "arming never changes what is on screen")

        repository.onActivityCreated(restoredState = true)
        assertNull(repository.activeCampaign.value, "a recreated Activity is not a boundary")

        repository.onAppStopped()
        now += RETURN_MS - 1
        repository.onAppStarted()
        assertNull(repository.activeCampaign.value, "a short trip away is not a boundary")

        assertEquals(1, repository.boundaries.value.number, "only the first Activity was a boundary")

        repository.onAppStopped()
        now += RETURN_MS
        repository.onAppStarted()
        assertEquals(valid().digest, repository.activeCampaign.value?.key?.digest)
        assertEquals(CampaignBoundary(2, repository.activeCampaign.value), repository.boundaries.value)

        // A boundary that keeps the same campaign is still a new boundary, so Home gets its next chance.
        val shown = repository.activeCampaign.value
        repository.onAppStopped()
        now += RETURN_MS
        repository.onAppStarted()
        assertEquals(shown, repository.activeCampaign.value)
        assertEquals(CampaignBoundary(3, shown), repository.boundaries.value)
    }

    @Test
    fun theLogoHintFollowsTheAppLanguageAndALogoWithoutOneStillShows() = runTest {
        language = "pt-BR"
        val repository = repository()
        repository.armAndShow(spec().apply { section("logo")["tapHint"] = mutableMapOf("en" to "See cricket picks", "pt" to "Ver as escolhas") })
        assertEquals("Ver as escolhas", repository.activeCampaign.value?.logo?.tapHint)

        repository.armAndShow(spec(rev = 2).apply { section("logo").remove("tapHint") })
        val logo = requireNotNull(repository.activeCampaign.value?.logo) { "the logo shows without a hint" }
        assertEquals(2, repository.shownKey.rev)
        assertNull(logo.tapHint)
        assertEquals("boxlore, temporada de críquete", logo.label)
    }

    @Test
    fun theNextLaunchShowsWhatTheLastLaunchArmedBeforeFlagsLoad() = runTest {
        val inBrowser = spec().apply {
            section("page").apply {
                put("url", "https://example.com/season?from=boxlore")
                put("opensIn", "browser")
            }
        }
        repository().armAndShow(inBrowser)

        language = "pt-BR"
        val nextProcess = repository()
        val waiting = async { nextProcess.presentedCampaign.first() }
        runCurrent()
        assertFalse(waiting.isCompleted, "a restored route waits for the first boundary")
        nextProcess.onActivityCreated(restoredState = true)

        val active = requireNotNull(nextProcess.activeCampaign.value)
        assertEquals(valid(inBrowser).digest, waiting.await()?.key?.digest)
        assertEquals(valid(inBrowser).digest, active.key.digest)
        assertEquals("boxlore, temporada de críquete", active.logo?.label)
        assertEquals(CampaignFixtures.LOTTIE.bytes.toList(), active.logo?.lottie?.readBytes()?.toList())
        assertEquals(CampaignPresentation.FULLSCREEN, active.presentation)
        assertEquals(CampaignOpensIn.BROWSER, active.opensIn)
        assertEquals("https://example.com/season?from=boxlore", active.pageUrl)
        assertEquals(3, fetched.size, "files download once")
    }

    @Test
    fun anUnknownReadKeepsTheCampaignAndOffWithdrawsItAtTheNextBoundary() = runTest {
        val repository = repository()
        repository.armAndShow()

        repository.onFlagsLoaded(CampaignFlagRead.Unknown)
        repository.boundary()
        assertNotNull(repository.activeCampaign.value, "null (a reset, a failed load, a disabled flag) keeps it")

        repository.onFlagsLoaded(CampaignFlagRead.Off)
        assertNotNull(repository.activeCampaign.value, "never mid-view")
        repository.boundary()
        assertNull(repository.activeCampaign.value)
        assertEquals(CampaignStatus.WITHDRAWN, repository.status(valid().digest))
    }

    @Test
    fun theSameContentAfterAWithdrawalReArmsWithoutDownloading() = runTest {
        val repository = repository()
        repository.armAndShow()
        repository.onFlagsLoaded(CampaignFlagRead.Off)
        repository.runPendingWork()

        repository.onFlagsLoaded(valid())
        repository.boundary()

        assertEquals(valid().digest, repository.activeCampaign.value?.key?.digest)
        assertEquals(3, fetched.size)
    }

    @Test
    fun anInvalidPayloadWithdrawsAndIsReportedOncePerDigest() = runTest {
        val repository = repository()
        repository.armAndShow()
        val broken = spec().apply { remove("page") }

        repository.onFlagsLoaded(read(broken))
        repository.onFlagsLoaded(read(broken))
        repository.boundary()

        assertNull(repository.activeCampaign.value)
        assertEquals(listOf(Triple(null, null, CampaignRejectReason.INVALID_PAYLOAD)), rejections)

        repository.onFlagsLoaded(read(spec().apply { put("rev", 0.0) }))
        assertEquals(2, rejections.size)

        // A rejection that can't be saved isn't reported; the next read saves and reports it once.
        blockWrites()
        repository.onFlagsLoaded(read(spec().apply { put("rev", -1.0) }))
        assertEquals(2, rejections.size)
        allowWrites()
        repository.onFlagsLoaded(read(spec().apply { put("rev", -1.0) }))
        repository.onFlagsLoaded(read(spec().apply { put("rev", -1.0) }))
        assertEquals(3, rejections.size)
    }

    @Test
    fun aSpecForANewerBuildWithdrawsSilently() = runTest {
        val repository = repository()
        repository.armAndShow()

        repository.onFlagsLoaded(read(spec().apply { put("schema", 2.0) }))
        repository.boundary()

        assertNull(repository.activeCampaign.value)
        assertTrue(rejections.isEmpty())
    }

    @Test
    fun changedContentWithTheSameRevIsNewAndTheArmedOneShowsUntilItArms() = runTest {
        val repository = repository()
        repository.armAndShow()
        val edited = valid(spec(title = "Podcasts for the IPL"))

        repository.onFlagsLoaded(edited)
        repository.boundary()
        assertEquals(valid().digest, repository.activeCampaign.value?.key?.digest)
        assertTrue(repository.snapshot().records.single { it.key == CampaignSpecKey(edited.spec.id, 1, edited.digest) }.changedWithoutRev)

        repository.runPendingWork()
        repository.boundary()
        assertEquals(edited.digest, repository.activeCampaign.value?.key?.digest)
        assertEquals("Podcasts for the IPL", repository.activeCampaign.value?.pageTitle)
        assertEquals(3, fetched.size, "a text-only change downloads nothing")
        assertEquals(listOf(edited.digest), repository.snapshot().records.map { it.key.digest })
    }

    @Test
    fun aRollbackToTheArmedSpecWithdrawsTheNewerPendingOne() = runTest {
        val repository = repository()
        repository.armAndShow()
        val edited = valid(spec(title = "Podcasts for the IPL"))

        repository.onFlagsLoaded(edited)
        repository.onFlagsLoaded(valid())
        repository.runPendingWork()
        repository.boundary()
        assertEquals(valid().digest, repository.activeCampaign.value?.key?.digest)
        assertEquals(CampaignStatus.WITHDRAWN, repository.status(edited.digest))

        repository.onFlagsLoaded(CampaignFlagRead.Off)
        repository.onFlagsLoaded(edited)
        repository.onFlagsLoaded(valid())
        repository.runPendingWork()
        repository.boundary()
        assertEquals(valid().digest, repository.activeCampaign.value?.key?.digest, "a re-armed spec also withdraws the pending one")
        assertEquals(CampaignStatus.WITHDRAWN, repository.status(edited.digest))
    }

    @Test
    fun aMissingPageHidesTheEntriesForADayAndEndedLastsUntilNewContent() = runTest {
        val repository = repository()
        repository.armAndShow()
        val digest = valid().digest

        repository.onPageSignal(digest, CampaignPageSignal.MISSING)
        assertNotNull(repository.activeCampaign.value)
        repository.boundary()
        assertNull(repository.activeCampaign.value)
        now += TimeUnit.HOURS.toMillis(24)
        repository.boundary()
        assertNotNull(repository.activeCampaign.value)

        repository.onPageSignal(digest, CampaignPageSignal.ENDED)
        repository.onFlagsLoaded(valid())
        repository.boundary()
        assertNull(repository.activeCampaign.value)

        repository.armAndShow(spec(rev = 2))
        assertEquals(2, repository.activeCampaign.value?.key?.rev)
    }

    @Test
    fun theCampaignsDatesAreCheckedAtEachBoundary() = runTest {
        now = STARTS_AT_MS - 1
        val repository = repository()
        repository.armAndShow()
        assertNull(repository.activeCampaign.value)

        now = STARTS_AT_MS
        repository.boundary()
        assertNotNull(repository.activeCampaign.value)

        now = ENDS_AT_MS
        repository.boundary()
        assertNull(repository.activeCampaign.value)
    }

    @Test
    fun eachEntryIsMarkedShownOncePerIdAndRev() = runTest {
        val repository = repository()
        assertNull(repository.markShown(CampaignEntry.LOGO), "nothing on screen")
        repository.armAndShow()

        // The mark names the campaign it marked, so the shown event reports that same campaign.
        assertEquals(repository.activeCampaign.value?.key, repository.markShown(CampaignEntry.LOGO))
        assertNull(repository.markShown(CampaignEntry.LOGO))
        // A mark that can't be saved isn't reported; once saving works it is, once.
        blockWrites()
        assertNull(repository.markShown(CampaignEntry.HERO), "not saved, not reported")
        allowWrites()
        assertNotNull(repository.markShown(CampaignEntry.HERO))
        assertNull(repository.markShown(CampaignEntry.HERO))
        assertTrue(repository.noteHint(CampaignHint.SHOWING))
        assertTrue(repository.noteHint(CampaignHint.SHOWING))
        assertFalse(repository.noteHint(CampaignHint.SHOWING), "the hint shows at most twice per digest")

        val nextProcess = repository()
        nextProcess.boundary()
        assertNull(nextProcess.markShown(CampaignEntry.LOGO))
    }

    @Test
    fun aTapOnTheLogoRetiresItsHint() = runTest {
        val repository = repository()
        assertFalse(repository.noteHint(CampaignHint.SHOWING), "nothing on screen")
        repository.armAndShow()

        assertTrue(repository.noteHint(CampaignHint.SHOWING))
        assertFalse(repository.noteHint(CampaignHint.TAPPED))
        assertFalse(repository.noteHint(CampaignHint.SHOWING), "no hint after a tap")

        val nextProcess = repository()
        nextProcess.boundary()
        assertFalse(nextProcess.noteHint(CampaignHint.SHOWING), "the tap is kept across launches")
    }

    @Test
    fun theDownloadDelayIsDrawnOnceAndSurvivesProcessDeath() = runTest {
        delayMs = TimeUnit.HOURS.toMillis(3)
        val repository = repository()
        repository.onFlagsLoaded(valid())

        assertEquals(TimeUnit.HOURS.toMillis(3), repository.runPendingWork())
        assertTrue(fetched.isEmpty())

        delayMs = TimeUnit.HOURS.toMillis(11)
        now += TimeUnit.HOURS.toMillis(1)
        assertEquals(TimeUnit.HOURS.toMillis(2), repository().runPendingWork())

        now += TimeUnit.HOURS.toMillis(2)
        val nextProcess = repository()
        assertNull(nextProcess.runPendingWork())
        nextProcess.boundary()
        assertNotNull(nextProcess.activeCampaign.value)
    }

    @Test
    fun spreadHoursScalesTheDrawnWaitAndZeroDownloadsAtOnce() = runTest {
        delayMs = TimeUnit.HOURS.toMillis(10)
        val repository = repository()
        repository.onFlagsLoaded(valid(spec().apply { put("spreadHours", 6.0) }))
        assertEquals(TimeUnit.HOURS.toMillis(5), repository.runPendingWork(), "6 of 12 hours halves the drawn wait")

        // The same spec with no spread replaces it and downloads at once, without Apply now.
        repository.armAndShow(spec().apply { put("spreadHours", 0.0) })
        assertNotNull(repository.activeCampaign.value)
    }

    @Test
    fun applyNowSkipsTheDownloadDelay() = runTest {
        delayMs = TimeUnit.HOURS.toMillis(3)
        val repository = repository()
        repository.onFlagsLoaded(valid())

        repository.applyNow()

        assertNotNull(repository.activeCampaign.value)
    }

    @Test
    fun downloadsTryAtMostThreeTimesADay() = runTest {
        fetch = { CampaignFetchResult.Failed("HTTP 503") }
        val repository = repository()
        repository.onFlagsLoaded(valid())

        assertEquals(CampaignPreparer.RETRY_MS, repository.runPendingWork())
        assertEquals(CampaignPreparer.RETRY_MS, repository.runPendingWork())
        assertNull(repository.runPendingWork())
        assertNull(repository.runPendingWork())
        assertEquals(3, fetched.size)

        now += TimeUnit.DAYS.toMillis(1)
        fetch = ::storeFixture
        repository.runPendingWork()
        repository.boundary()
        assertNotNull(repository.activeCampaign.value)
    }

    @Test
    fun aFileThatBreaksARuleRejectsTheSpecOnce() = runTest {
        fetch = { CampaignFetchResult.Rejected(CampaignRejectReason.ASSET_HASH) }
        val repository = repository()
        repository.onFlagsLoaded(valid())

        repository.runPendingWork()
        repository.runPendingWork()
        repository.onFlagsLoaded(valid())
        repository.runPendingWork()
        repository.boundary()

        assertNull(repository.activeCampaign.value)
        assertEquals(1, fetched.size)
        assertEquals(listOf(Triple(CampaignFixtures.ID, 1, CampaignRejectReason.ASSET_HASH)), rejections)
        assertEquals(CampaignStatus.REJECTED, repository.status(valid().digest))
    }

    @Test
    fun aFailedAnimationCheckKeepsTheStillAndBrokenArtRejects() = runTest {
        art = CampaignArtCheck.STILL_ONLY
        val repository = repository()
        repository.armAndShow()
        val logo = requireNotNull(repository.activeCampaign.value?.logo)
        assertNull(logo.lottie)
        assertEquals(CampaignFixtures.STILL.bytes.toList(), logo.still.readBytes().toList())

        art = CampaignArtCheck.BROKEN
        repository.armAndShow(spec(rev = 2))
        assertEquals(1, repository.activeCampaign.value?.key?.rev, "the armed one keeps showing")
        assertEquals(CampaignRejectReason.ART_LIMITS, rejections.single().third)
    }

    @Test
    fun theHeroCarriesItsPartsAndItsStoredWideArtToHome() = runTest {
        val repository = repository()
        repository.armAndShow(CampaignFixtures.withHeroParts())
        val hero = requireNotNull(repository.activeCampaign.value?.hero)
        assertEquals(setOf(CampaignHeroPart.TITLE, CampaignHeroPart.BUTTON), hero.show)
        assertEquals(CampaignFixtures.HERO_WIDE.bytes.toList(), hero.wideArtwork?.readBytes()?.toList())
        assertEquals(CampaignFocus(0.7, 0.4), hero.wideFocus)
        assertEquals("Podcasts for cricket season", hero.title, "words that aren't drawn are still there to read aloud")
    }

    @Test
    fun theHeroAnimationHasItsOwnCheckAndBreakingItKeepsTheHeroStillWithoutRefusingTheSpec() = runTest {
        val repository = repository()
        repository.armAndShow(withHeroAnimation())
        val hero = requireNotNull(repository.activeCampaign.value?.hero)
        assertEquals(CampaignFixtures.HERO_LOTTIE.bytes.toList(), hero.animation?.readBytes()?.toList())
        assertEquals(2, hero.loops)

        val broken = CampaignFixtures.file("hero-motion-broken")
        fetch = { asset -> if (asset.sha256 == broken.sha256) store(broken) else storeFixture(asset) }
        val next = withHeroAnimation(spec(rev = 2), lottie = broken)
        repository.armAndShow(next)
        val shown = requireNotNull(repository.activeCampaign.value)
        assertEquals(2, shown.key.rev, "a hero animation that breaks a rule never refuses the campaign")
        assertNull(shown.hero?.animation, "the hero draws its still")
        assertNotNull(shown.logo?.lottie, "the logo keeps its own check")
        assertTrue(rejections.isEmpty())

        val nextProcess = repository()
        nextProcess.boundary()
        assertEquals(2, nextProcess.activeCampaign.value?.key?.rev)
        assertNull(nextProcess.activeCampaign.value?.hero?.animation, "the stored check holds in the next launch")
        assertEquals(CampaignArtCheck.STILL_ONLY, nextProcess.snapshot().records.single { it.key.digest == valid(next).digest }.heroArt)
    }

    @Test
    fun aWebViewThatFailsTheProbeLeavesTheSpecUnarmedUntilTheWebViewChanges() = runTest {
        probePasses = false
        val repository = repository()
        repository.armAndShow()
        repository.runPendingWork()
        assertNull(repository.activeCampaign.value)
        assertEquals(1, probes, "the same web view is not probed again")

        webView = 101L
        probePasses = true
        repository.runPendingWork()
        repository.boundary()
        assertNotNull(repository.activeCampaign.value)
    }

    @Test
    fun aPageThatOpensInTheBrowserArmsWithoutTheWebViewProbe() = runTest {
        probePasses = false
        val repository = repository()
        repository.armAndShow(spec().apply { section("page")["opensIn"] = "browser" })
        assertNotNull(repository.activeCampaign.value, "a failing web view never holds a browser page back")

        webView = 102L
        repository.runPendingWork()
        repository.boundary()
        assertNotNull(repository.activeCampaign.value)
        assertEquals(0, probes, "the web view is never probed for it")
    }

    @Test
    fun anArmedSpecIsProbedAgainWhenTheWebViewUpdates() = runTest {
        val repository = repository()
        repository.armAndShow()

        webView = 102L
        probePasses = false
        repository.runPendingWork()
        repository.boundary()

        assertEquals(2, probes)
        assertNull(repository.activeCampaign.value)
    }

    @Test
    fun withoutAnArtDecoderNothingDownloadsOrArms() = runTest {
        val repository = repository(decoder = null)
        repository.armAndShow()

        assertNull(repository.activeCampaign.value)
        assertTrue(fetched.isEmpty())
        assertEquals(CampaignStatus.PENDING, repository.status(valid().digest))

        // Clean-up still runs: a week after the end the record is gone.
        now = ENDS_AT_MS + TimeUnit.DAYS.toMillis(7)
        repository.runPendingWork()
        assertTrue(repository.snapshot().records.isEmpty())
    }

    @Test
    fun filesGoOnceNothingNeedsThemAndRecordsWeekAfterTheEnd() = runTest {
        val repository = repository()
        repository.armAndShow()
        repository.onPageSignal(valid().digest, CampaignPageSignal.ENDED)

        repository.runPendingWork()
        assertEquals(3, assetDir.list()?.size, "the campaign on screen keeps its files")

        repository.boundary()
        repository.runPendingWork()
        assertEquals(0, assetDir.list()?.size)

        repository.armAndShow(spec(rev = 2))
        repository.onFlagsLoaded(CampaignFlagRead.Off)
        now = ENDS_AT_MS + TimeUnit.DAYS.toMillis(7)
        repository.boundary()
        repository.runPendingWork()
        assertTrue(repository.snapshot().records.isEmpty())
        assertEquals(0, assetDir.list()?.size)
    }

    @Test
    fun theHeroCountsOnlySessionsItWasTheMainCardInAndItsCapAppliesFromTheNextBoundary() = runTest {
        val repository = repository()
        repository.armAndShow(withPill(listed = false, rules = mapOf("maxSessions" to 2.0, "afterCap" to "pill")))
        val pill = requireNotNull(repository.activeCampaign.value?.pill)
        assertNotNull(pill.art?.lottie, "a pill animation that keeps the rules plays")
        assertEquals(CampaignPresence(repository.activeCampaign.value!!.key, CampaignHeroOutcome.FIRST, pill = false, heroOnClose = CampaignHeroOutcome.HIDE), repository.presence.value)

        assertNull(repository.noteHeroSeen(), "session 1 of 2")
        assertNull(repository.noteHeroSeen(), "once per session")
        repository.boundary()
        repository.boundary()
        assertEquals(1, repository.snapshot().listeners.getValue(CampaignFixtures.ID).sessions, "sessions without the hero on screen don't count")

        assertEquals(repository.activeCampaign.value?.key, repository.noteHeroSeen(), "session 2 reaches the cap")
        assertEquals(CampaignHeroOutcome.FIRST, repository.presence.value?.hero, "the cap waits for the next boundary")
        repository.boundary()
        assertEquals(CampaignHeroOutcome.PILL, repository.presence.value?.hero)
        assertTrue(repository.presence.value!!.pill, "the hero left for the pill")
        assertNull(repository.noteHeroSeen(), "a hero off the carousel counts nothing")

        val nextProcess = repository()
        nextProcess.boundary()
        assertEquals(CampaignHeroOutcome.PILL, nextProcess.presence.value?.hero, "kept in the next launch")
    }

    @Test
    fun theCapIsReportedOncePerCampaignEvenWhenALaterRevRaisesIt() = runTest {
        val repository = repository()
        repository.armAndShow(withPill(listed = false, rules = mapOf("maxSessions" to 1.0, "afterCap" to "end")))
        assertNotNull(repository.noteHeroSeen(), "session 1 reaches the cap")
        repository.boundary()
        assertEquals(CampaignHeroOutcome.END, repository.presence.value?.hero)

        repository.armAndShow(withPill(spec(rev = 2), listed = false, rules = mapOf("maxSessions" to 3.0, "afterCap" to "end")))
        repeat(2) {
            assertNull(repository.noteHeroSeen(), "the raised limit counts on, and never reports the cap again")
            repository.boundary()
        }
        assertEquals(3, repository.snapshot().listeners.getValue(CampaignFixtures.ID).sessions, "the count carries across revs")
        assertTrue(repository().snapshot().listeners.getValue(CampaignFixtures.ID).capReported, "kept for the next launch")
    }

    @Test
    fun anOpenMovesTheHeroAtTheNextBoundaryAndItNeverMovesBack() = runTest {
        val repository = repository()
        repository.armAndShow(withPill(rules = mapOf("maxSessions" to 1.0, "afterCap" to "hide")))
        assertTrue(repository.presence.value!!.pill, "a listed pill shows from the start, beside the hero")
        repository.markOpened()
        assertEquals(CampaignHeroOutcome.FIRST, repository.presence.value?.hero)
        repository.boundary()
        assertEquals(CampaignHeroOutcome.END, repository.presence.value?.hero, "afterOpen: the end of the hero")
        assertNotNull(repository.noteHeroSeen(), "still replayable at the end, so its sessions count")
        repository.boundary()
        assertEquals(CampaignHeroOutcome.HIDE, repository.presence.value?.hero, "afterCap")
        assertTrue(repository.presence.value!!.pill, "the listed pill stays")
    }

    @Test
    fun aCloseAppliesAtOnceUndoReversesItAndTheBoundaryEndsTheUndo() = runTest {
        val repository = repository()
        repository.armAndShow(withPill(listed = false, rules = mapOf("onClose" to "pill")))
        assertEquals(CampaignHeroOutcome.PILL, repository.presence.value?.heroOnClose, "Home knows where the × sends the hero")
        assertEquals(CampaignClosed(repository.activeCampaign.value!!.key, CampaignHeroOutcome.PILL), repository.close(CampaignSurface.HERO))
        assertEquals(CampaignHeroOutcome.PILL, repository.presence.value?.hero, "at once")
        assertTrue(repository.presence.value!!.pill)
        assertEquals(repository.shownKey, repository.undoClose(CampaignSurface.HERO), "names the campaign it restored")
        assertEquals(CampaignHeroOutcome.FIRST, repository.presence.value?.hero)
        assertFalse(repository.presence.value!!.pill)
        assertNull(repository.undoClose(CampaignSurface.HERO), "one Undo per ×")

        repository.close(CampaignSurface.HERO)
        assertEquals(CampaignHeroOutcome.HIDE, repository.close(CampaignSurface.PILL)?.outcome, "the pill's × hides it")
        assertFalse(repository.presence.value!!.pill)
        assertNull(repository.close(CampaignSurface.PILL), "nothing left to close")
        // Each × has its own snackbar: the hero's Undo brings the hero back and leaves the pill's × standing.
        assertNotNull(repository.undoClose(CampaignSurface.HERO))
        assertEquals(CampaignHeroOutcome.FIRST, repository.presence.value?.hero)
        assertEquals(CampaignHeroOutcome.HIDE, repository.presence.value?.heroOnClose, "with the pill gone, the × hides the hero")
        assertNotNull(repository.undoClose(CampaignSurface.PILL), "the pill's own Undo still works")
        assertEquals(CampaignHeroOutcome.PILL, repository.presence.value?.heroOnClose)
        repository.close(CampaignSurface.HERO)
        repository.close(CampaignSurface.PILL)
        repository.boundary()
        assertNull(repository.undoClose(CampaignSurface.HERO), "a boundary ends the Undo")
        assertNull(repository.undoClose(CampaignSurface.PILL))
        assertFalse(repository.presence.value!!.pill, "hidden for good")

        val endsOnClose = valid(withPill(rules = mapOf("onClose" to "end"))).spec
        assertNull(CampaignListenerRules.close(endsOnClose, CampaignListener(hero = CampaignHeroOutcome.END), CampaignSurface.HERO), "a × that would change nothing")
        // A listed pill already closed: the hero's × has no pill to move into, so it hides the hero and says so.
        val toListedPill = valid(withPill(rules = mapOf("onClose" to "pill")))
        val pillClosed = CampaignListener(pillHidden = true)
        assertEquals(CampaignHeroOutcome.HIDE, CampaignListenerRules.close(toListedPill.spec, pillClosed, CampaignSurface.HERO)?.hero)
        val key = CampaignSpecKey(toListedPill.spec.id, toListedPill.spec.rev, toListedPill.digest)
        assertEquals(CampaignHeroOutcome.HIDE, CampaignListenerRules.presence(key, toListedPill.spec, pillClosed).heroOnClose)
        assertEquals(CampaignHeroOutcome.PILL, CampaignListenerRules.presence(key, toListedPill.spec, CampaignListener()).heroOnClose)
    }

    @Test
    fun aCountCloseOrUndoThatCantBeSavedChangesNothingAndCanBeTriedAgain() = runTest {
        val repository = repository()
        repository.armAndShow(withPill(rules = mapOf("maxSessions" to 1.0, "onClose" to "end")))
        blockWrites()
        assertNull(repository.close(CampaignSurface.HERO), "not saved: nothing moves")
        assertEquals(CampaignHeroOutcome.FIRST, repository.presence.value?.hero)
        assertNull(repository.noteHeroSeen(), "not saved: not counted")
        allowWrites()

        assertEquals(CampaignHeroOutcome.HIDE, repository.close(CampaignSurface.PILL)?.outcome)
        assertEquals(CampaignHeroOutcome.FIRST, repository.presence.value?.hero, "the failed × never applies with a later one")
        assertEquals(repository.shownKey, repository.noteHeroSeen(), "the session counts once saving works")
        assertEquals(CampaignHeroOutcome.END, repository.close(CampaignSurface.HERO)?.outcome)
        blockWrites()
        assertNull(repository.undoClose(CampaignSurface.HERO))
        assertEquals(CampaignHeroOutcome.END, repository.presence.value?.hero)
        allowWrites()
        assertEquals(repository.shownKey, repository.undoClose(CampaignSurface.HERO), "its Undo stays for another try")
        assertEquals(CampaignHeroOutcome.FIRST, repository.presence.value?.hero)
    }

    @Test
    fun aCountOrCloseFromBeforeABoundaryChangesNothingAndAnOpenMarksTheCampaignOpened() = runTest {
        val repository = repository()
        repository.armAndShow(withPill(rules = mapOf("maxSessions" to 1.0)))
        val first = repository.shownKey
        val firstBoundary = repository.boundaries.value.number
        repository.armAndShow(otherCampaign(withPill(rules = mapOf("maxSessions" to 1.0))))
        val second = repository.shownKey

        assertNull(repository.noteHeroSeen(first, firstBoundary), "the campaign Home showed is gone")
        assertNull(repository.close(CampaignSurface.HERO, first, firstBoundary))
        assertNull(repository.close(CampaignSurface.PILL, second, firstBoundary), "a tap from before this boundary")
        assertEquals(CampaignPresence(second, CampaignHeroOutcome.FIRST, pill = true, heroOnClose = CampaignHeroOutcome.HIDE, pillListed = true), repository.presence.value)
        val untouched = CampaignListener()
        assertEquals(untouched, repository.snapshot().listeners[OTHER_ID] ?: untouched, "nothing counted or closed for the new campaign")

        repository.markOpened(first)
        assertTrue(repository.snapshot().listeners.getValue(CampaignFixtures.ID).opened, "the campaign whose page opened")
        assertEquals(untouched, repository.snapshot().listeners[OTHER_ID] ?: untouched)
        assertEquals(second, repository.noteHeroSeen(second, repository.boundaries.value.number), "its own count still counts")
    }

    @Test
    fun listenerStateFollowsTheCampaignIdAcrossRevsAndGoesWithItsRecords() = runTest {
        val repository = repository()
        repository.armAndShow(withPill())
        repository.noteHeroSeen()
        repository.close(CampaignSurface.HERO)
        repository.close(CampaignSurface.PILL)

        repository.armAndShow(withPill(spec(rev = 2, title = "New title"), rules = mapOf("onClose" to "end")))
        assertEquals(2, repository.activeCampaign.value?.key?.rev)
        assertEquals(
            CampaignPresence(repository.activeCampaign.value!!.key, CampaignHeroOutcome.HIDE, pill = false, pillListed = true),
            repository.presence.value,
            "a new rev brings nothing back; the spec still lists the pill",
        )
        repository.markOpened()
        val stored = repository().snapshot().listeners[CampaignFixtures.ID]
        assertEquals(CampaignListener(sessions = 1, opened = true, hero = CampaignHeroOutcome.HIDE, pillHidden = true), stored, "as the next launch reads it")

        // A field this build can't read is its default; the rest of the state stays.
        val stateFile = File(dir, CampaignStore.FILE_NAME)
        val encoded = Json.parseToJsonElement(stateFile.readText()).jsonObject
        val malformed = buildJsonObject {
            put("sessions", 2)
            put("opened", buildJsonObject {})
            put("hero", "end")
            put("pillHidden", buildJsonArray {})
        }
        stateFile.writeText(JsonObject(encoded + ("listeners" to buildJsonObject { put(CampaignFixtures.ID, malformed) })).toString())
        val reread = repository().snapshot()
        assertEquals(CampaignListener(sessions = 2, hero = CampaignHeroOutcome.END), reread.listeners[CampaignFixtures.ID])
        assertEquals(repository.snapshot().records.map { it.key }, reread.records.map { it.key }, "the records stay")

        repository.onFlagsLoaded(CampaignFlagRead.Off)
        now = ENDS_AT_MS + TimeUnit.DAYS.toMillis(7)
        repository.boundary()
        assertNull(repository.presence.value)
        repository.runPendingWork()
        assertTrue(repository.snapshot().listeners.isEmpty(), "pruned with the campaign")
    }

    @Test
    fun theCampaignOnScreenKeepsItsListenerStateAfterANewerOneArmsUntilItLeaves() = runTest {
        val repository = repository()
        repository.armAndShow(withPill(rules = mapOf("onClose" to "pill")))
        repository.close(CampaignSurface.PILL)
        assertEquals(CampaignHeroOutcome.HIDE, repository.presence.value?.heroOnClose, "no pill left to move into")

        // Another campaign arms with no boundary: the first one's record goes, but it stays on screen.
        repository.onFlagsLoaded(read(otherCampaign(withPill())))
        repository.runPendingWork()
        repository.runPendingWork()
        assertEquals(CampaignHeroOutcome.HIDE, repository.close(CampaignSurface.HERO)?.outcome, "its pill's × still stands")
        assertFalse(repository.presence.value!!.pill)

        repository.boundary()
        repository.runPendingWork()
        assertEquals(setOf(OTHER_ID), repository.snapshot().listeners.keys, "released once it left the screen")
    }

    private companion object {
        val RETURN_MS = CampaignRepository.AWAY_BOUNDARY_MS
    }
}
