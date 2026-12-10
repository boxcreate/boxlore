package cx.aswin.boxlore.core.catalog

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import cx.aswin.boxlore.core.catalog.homesection.HomeSectionAnswer
import cx.aswin.boxlore.core.catalog.homesection.HomeSectionKey
import cx.aswin.boxlore.core.catalog.homesection.HomeSectionStore
import cx.aswin.boxlore.core.database.BoxLoreDatabase
import cx.aswin.boxlore.core.database.PodcastDao
import cx.aswin.boxlore.core.database.RssEpisodeDao
import cx.aswin.boxlore.core.network.NetworkModule
import cx.aswin.boxlore.core.rss.RssPodcastRepository
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Home's section answer through [PodcastRepository.homeSection] against a fake server: the stored
 * answer is reused with no request until it expires (from the server's clock, whatever the
 * phone's), survives a new repository (process death), belongs to its key, revalidates with its
 * ETag, and failures, refusals and clock mismatches fall back as the route's contract says.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PodcastRepositoryHomeSectionTest {
    private lateinit var server: MockWebServer
    private lateinit var context: Context
    private val seen = CopyOnWriteArrayList<RecordedRequest>()
    private val answers = java.util.concurrent.ConcurrentLinkedQueue<() -> MockResponse>()

    @Volatile
    private var hidden: Set<String> = emptySet()

    /** The server's clock: 2027-01-12 13:30 UTC, 19:00 in Kolkata (the server's evening answer). */
    private val serverNow = Instant.parse("2027-01-12T13:30:00Z").toEpochMilli()

    private val kolkata = HomeSectionKey.current("in", listOf("en"), "0.0.36", ZoneId.of("Asia/Kolkata"), Instant.ofEpochMilli(serverNow))

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        File(context.noBackupFilesDir, HomeSectionStore.FILE_NAME).delete()
        server = MockWebServer()
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    seen += request
                    return answers.poll()?.invoke() ?: MockResponse().setResponseCode(500)
                }
            }
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
        RssPodcastRepository.clearInstanceForTests()
    }

    @Test
    fun aStoredSectionIsUsedWithNoRequestUntilItExpiresAndOutlivesTheProcess() = runTest {
        answers += { section(validUntil = "2027-01-12T17:30:00Z") }
        val repository = repository()

        val first = repository.homeSection(kolkata, allowNetwork = true, nowMs = serverNow) as HomeSectionAnswer.Section
        assertEquals("default_evening", first.section.sectionId)
        assertEquals("Evening Unwind", first.section.header.titleFallback)
        assertEquals("evening", first.section.header.mark)
        assertEquals(listOf("comedy_gold", "tv_film_buff", "sports_fan", "history_buff"), first.section.rows.map { it.id })
        assertEquals(listOf(false, false, false, true), first.section.rows.map { it.reserve })
        assertEquals(4 * HOUR, first.expiresAtMs - serverNow)
        val path = seen.single().path.orEmpty()
        assertTrue(path, path.startsWith("/v2/home/section?tz=Asia%2FKolkata&country=in&languages=en"))

        // A new process: a new repository reads the same file and asks nothing until expiry.
        val afterRestart = repository()
        val stored = afterRestart.homeSection(kolkata, allowNetwork = true, nowMs = serverNow + 3 * HOUR) as HomeSectionAnswer.Section
        assertEquals(first.section, stored.section)
        assertEquals(1, seen.size)

        // Expired: the next call asks again, sending the stored validator.
        answers += { section(validUntil = "2027-01-12T21:30:00Z") }
        afterRestart.homeSection(kolkata, allowNetwork = true, nowMs = serverNow + 4 * HOUR)
        assertEquals(2, seen.size)
        assertEquals("W/\"hs1-evening\"", seen.last().getHeader("If-None-Match"))
    }

    @Test
    fun theAnswerBelongsToItsZoneOffsetRegionAndLanguages() = runTest {
        answers += { section(validUntil = "2027-01-12T17:30:00Z") }
        val repository = repository()
        repository.homeSection(kolkata, allowNetwork = true, nowMs = serverNow)

        val others =
            listOf(
                kolkata.copy(zone = "Europe/Berlin"),
                kolkata.copy(offsetMinutes = 390),
                kolkata.copy(country = "us"),
                kolkata.copy(languages = "en,hi"),
                kolkata.copy(englishOff = true),
            )
        others.forEach { key -> assertNull(key.toString(), repository.homeSection(key, allowNetwork = false, nowMs = serverNow)) }
        // The app version alone doesn't matter to a section.
        assertTrue(repository.homeSection(kolkata.copy(appVersion = "0.0.37"), allowNetwork = false, nowMs = serverNow) is HomeSectionAnswer.Section)
    }

    @Test
    fun expiryFollowsTheServersClockWhateverThePhonesSays() = runTest {
        val repository = repository()
        for (skew in listOf(-2 * HOUR, 2 * HOUR)) {
            File(context.noBackupFilesDir, HomeSectionStore.FILE_NAME).delete()
            answers += { section(validUntil = "2027-01-12T17:30:00Z") }
            val phoneNow = serverNow + skew

            val answer = repository.homeSection(kolkata, allowNetwork = true, nowMs = phoneNow) as HomeSectionAnswer.Section

            assertEquals("skew $skew", phoneNow + 4 * HOUR, answer.expiresAtMs)
            assertEquals("skew $skew", phoneNow + 4 * HOUR, answer.endsAtMs)
            assertTrue(repository.homeSection(kolkata, allowNetwork = false, nowMs = phoneNow + 4 * HOUR - 1) is HomeSectionAnswer.Section)
            assertNull(repository.homeSection(kolkata, allowNetwork = false, nowMs = phoneNow + 4 * HOUR))
        }
        // A phone clock moved back before the answer came counts as expired.
        assertNull(repository.homeSection(kolkata, allowNetwork = false, nowMs = serverNow + 2 * HOUR - 1))
        // validUntil is capped at 6 h (and a little slack) whatever the server says.
        File(context.noBackupFilesDir, HomeSectionStore.FILE_NAME).delete()
        answers += { section(validUntil = "2027-01-13T13:30:00Z") }
        val capped = repository.homeSection(kolkata, allowNetwork = true, nowMs = serverNow) as HomeSectionAnswer.Section
        assertEquals(6 * HOUR + 5 * MINUTE, capped.expiresAtMs - serverNow)
    }

    @Test
    fun a304KeepsTheBodyWithNewTimesAndOneWithNothingToKeepAsksAgain() = runTest {
        answers += { section(validUntil = "2027-01-12T14:30:00Z") }
        val repository = repository()
        val first = repository.homeSection(kolkata, allowNetwork = true, nowMs = serverNow) as HomeSectionAnswer.Section

        answers += {
            MockResponse().setResponseCode(304).setHeader("Date", HTTP_DATE_PLUS_1H).setHeader("ETag", "W/\"hs1-evening\"")
                .setHeader("X-Valid-Until", "2027-01-12T17:30:00Z").setHeader("X-Section-Ends-At", "2027-01-12T17:30:00Z")
        }
        val revalidated = repository.homeSection(kolkata, allowNetwork = true, nowMs = serverNow + HOUR) as HomeSectionAnswer.Section
        assertEquals(first.section, revalidated.section)
        assertEquals(serverNow + 4 * HOUR, revalidated.expiresAtMs)

        // The file went: a 304 can't be used, so the whole answer is asked for without the validator.
        File(context.noBackupFilesDir, HomeSectionStore.FILE_NAME).delete()
        answers += { section(validUntil = "2027-01-12T17:30:00Z") }
        repository.homeSection(kolkata, allowNetwork = true, nowMs = serverNow + 5 * HOUR)
        assertNull(seen.last().getHeader("If-None-Match"))
    }

    @Test
    fun failuresBackOffFiveThenThirtyMinutesAndA429WaitsForRetryAfter() = runTest {
        val repository = repository()
        answers += { MockResponse().setResponseCode(503) }

        val failed = repository.homeSection(kolkata, allowNetwork = true, nowMs = serverNow)
        assertEquals(HomeSectionAnswer.Unavailable(HomeSectionAnswer.ERROR, serverNow + 5 * MINUTE), failed)
        // During the backoff nothing is asked, network allowed or not.
        assertEquals(HomeSectionAnswer.Unavailable(HomeSectionAnswer.BACKOFF, serverNow + 5 * MINUTE), repository.homeSection(kolkata, allowNetwork = true, nowMs = serverNow + MINUTE))
        assertEquals(1, seen.size)

        answers += { MockResponse().setResponseCode(500) }
        val again = repository.homeSection(kolkata, allowNetwork = true, nowMs = serverNow + 5 * MINUTE) as HomeSectionAnswer.Unavailable
        assertEquals(serverNow + 35 * MINUTE, again.retryAtMs)

        answers += { MockResponse().setResponseCode(429).setHeader("Retry-After", "7200") }
        val limited = repository.homeSection(kolkata, allowNetwork = true, nowMs = serverNow + 35 * MINUTE) as HomeSectionAnswer.Unavailable
        assertEquals(serverNow + 35 * MINUTE + 2 * HOUR, limited.retryAtMs)

        // Another key never waits on this one's backoff.
        assertNull(repository.homeSection(kolkata.copy(country = "us"), allowNetwork = false, nowMs = serverNow + 36 * MINUTE))
    }

    @Test
    fun aRefusalHoldsUntilADayPassesTheKeyOrTheAppVersionChanges() = runTest {
        answers += { MockResponse().setResponseCode(400).setBody("""{"error":"invalid_request","field":"tz"}""") }
        val repository = repository()

        val refused = repository.homeSection(kolkata, allowNetwork = true, nowMs = serverNow) as HomeSectionAnswer.Refused
        assertEquals("http_400", refused.reason)
        assertEquals(refused, repository.homeSection(kolkata, allowNetwork = true, nowMs = serverNow + 23 * HOUR))
        assertEquals(1, seen.size)
        assertNull(repository.homeSection(kolkata, allowNetwork = false, nowMs = serverNow + 24 * HOUR))
        assertNull(repository.homeSection(kolkata.copy(appVersion = "0.0.37"), allowNetwork = false, nowMs = serverNow + HOUR))
        assertNull(repository.homeSection(kolkata.copy(zone = "Asia/Calcutta"), allowNetwork = false, nowMs = serverNow + HOUR))
    }

    @Test
    fun aClockMismatchAsksOnceMoreWithTheEtcZoneThenStaysBuiltIn() = runTest {
        // A phone in Almaty on new rules (UTC+5) and a server on old ones (UTC+6).
        val almaty = kolkata.copy(zone = "Asia/Almaty", offsetMinutes = 300)
        answers += { section(validUntil = "2027-01-12T17:30:00Z", offsetMinutes = 360) }
        answers += { section(validUntil = "2027-01-12T17:30:00Z", offsetMinutes = 300) }
        val repository = repository()

        val answer = repository.homeSection(almaty, allowNetwork = true, nowMs = serverNow)

        assertTrue(answer is HomeSectionAnswer.Section)
        assertEquals(listOf("Asia/Almaty", "Etc/GMT-5"), seen.map { it.requestUrl!!.queryParameter("tz") })
        // Stored under the phone's own zone and offset.
        assertTrue(repository.homeSection(almaty, allowNetwork = false, nowMs = serverNow) is HomeSectionAnswer.Section)

        // Still wrong after the retry: built-in, with no third request.
        File(context.noBackupFilesDir, HomeSectionStore.FILE_NAME).delete()
        answers += { section(validUntil = "2027-01-12T17:30:00Z", offsetMinutes = 360) }
        answers += { section(validUntil = "2027-01-12T17:30:00Z", offsetMinutes = 360) }
        val mismatch = repository.homeSection(almaty, allowNetwork = true, nowMs = serverNow) as HomeSectionAnswer.Refused
        assertEquals(HomeSectionAnswer.CLOCK_MISMATCH, mismatch.reason)
        assertEquals(4, seen.size)

        // A half-hour offset can't be sent as an Etc zone: built-in at once.
        File(context.noBackupFilesDir, HomeSectionStore.FILE_NAME).delete()
        answers += { section(validUntil = "2027-01-12T17:30:00Z", offsetMinutes = 300) }
        val kolkataOldRules = repository.homeSection(kolkata, allowNetwork = true, nowMs = serverNow) as HomeSectionAnswer.Refused
        assertEquals(HomeSectionAnswer.CLOCK_MISMATCH, kolkataOldRules.reason)
        assertEquals(5, seen.size)
    }

    @Test
    fun fixedOffsetPhonesSendAnEtcZoneOrDontAskAtAll() = runTest {
        assertEquals("Etc/GMT-5", HomeSectionKey.requestZoneFor("+05:00", 300))
        assertEquals("Etc/GMT+3", HomeSectionKey.requestZoneFor("GMT-03:00", -180))
        assertEquals("Etc/GMT", HomeSectionKey.requestZoneFor("Z", 0))
        assertEquals("Asia/Kolkata", HomeSectionKey.requestZoneFor("Asia/Kolkata", 330))
        assertNull(HomeSectionKey.requestZoneFor("+05:30", 330))

        val refused = repository().homeSection(kolkata.copy(zone = "+05:30"), allowNetwork = true, nowMs = serverNow) as HomeSectionAnswer.Refused
        assertEquals(HomeSectionAnswer.UNSUPPORTED_ZONE, refused.reason)
        assertTrue(seen.isEmpty())
    }

    @Test
    fun aUseBuiltInAnswerIsStoredAndRowsLeaveHiddenShowsOutAndCarryTheirOutline() = runTest {
        answers += { json("""{"schemaVersion":1,"status":"use_built_in","reason":"too_few_rows","validUntil":"2027-01-12T14:30:00Z","utcOffsetMinutes":330}""") }
        val repository = repository()
        assertEquals(HomeSectionAnswer.UseBuiltIn("too_few_rows", serverNow + HOUR), repository.homeSection(kolkata, allowNetwork = true, nowMs = serverNow))
        assertEquals(HomeSectionAnswer.UseBuiltIn("too_few_rows", serverNow + HOUR), repository.homeSection(kolkata, allowNetwork = false, nowMs = serverNow + MINUTE))

        File(context.noBackupFilesDir, HomeSectionStore.FILE_NAME).delete()
        val withOutline =
            fixture("default_evening.json")
                .replace("\"mark\": \"evening\"", "\"icon\": {\"name\": \"sports\", \"outline\": \"bat\"}")
                .replace("\"maxRows\": 3,", "\"maxRows\": 3, \"outlines\": {\"bat\": \"M 2 2 L 22 2 L 22 22 Z\"},")
        answers += { json(withOutline) }
        hidden = setOf("105003")
        val section = (repository.homeSection(kolkata, allowNetwork = true, nowMs = serverNow) as HomeSectionAnswer.Section).section

        assertEquals("M 2 2 L 22 2 L 22 22 Z", section.header.icon?.outlinePath)
        assertNull(section.header.mark)
        assertEquals(listOf("105004", "106003", "106004", "106007", "106009", "106010", "106014"), section.rows.first().podcasts.map { it.id })
        assertEquals("https://audio.example/5/4/0.mp3", section.rows.first().podcasts.first().latestEpisode?.audioUrl)
        // Hidden later: the stored answer leaves the show out too.
        hidden = setOf("111003")
        val again = (repository.homeSection(kolkata, allowNetwork = false, nowMs = serverNow) as HomeSectionAnswer.Section).section
        assertEquals(listOf("111004", "112003", "112004"), again.rows[1].podcasts.take(3).map { it.id })
        assertTrue(again.rows.none { row -> row.podcasts.any { it.id == "111003" } })
    }

    @Test
    fun theServersCampaignAnswerDecodesWithItsOutlineAndCompactList() = runTest {
        answers += { json(fixture("campaign_example.json")) }
        val answer = repository().homeSection(kolkata, allowNetwork = true, nowMs = serverNow) as HomeSectionAnswer.Section

        val section = answer.section
        assertEquals("cricket_test", section.sectionId)
        assertNull(section.header.mark)
        assertEquals("sports", section.header.icon?.name)
        assertTrue(section.header.icon?.outlinePath.orEmpty().startsWith("M 3.51 18.51"))
        assertEquals(listOf("compact_list", "episode_rail", "episode_rail", "episode_rail"), section.rows.map { it.layout })
        assertEquals(section.header.icon?.outlinePath, section.rows.first().icon?.outlinePath)
        assertEquals(4, section.rows.first().podcasts.size)
        assertEquals(serverNow + HOUR, answer.expiresAtMs)
        assertEquals(serverNow + 4 * HOUR, answer.endsAtMs)
    }

    @Test
    fun aSessionProblemBacksOffLikeAFailureAndOtherRefusalsHoldForADay() = runTest {
        val repository = repository()
        for (code in listOf("session_expired", "session_invalid", "session_revoked", "attestation_required", "session_required")) {
            File(context.noBackupFilesDir, HomeSectionStore.FILE_NAME).delete()
            answers += { MockResponse().setResponseCode(401).setBody("""{"error":"$code"}""") }
            assertEquals(code, HomeSectionAnswer.Unavailable(HomeSectionAnswer.ERROR, serverNow + 5 * MINUTE), repository.homeSection(kolkata, allowNetwork = true, nowMs = serverNow))
        }
        // A limited session the route won't take until this phone is checked: refused for a day.
        File(context.noBackupFilesDir, HomeSectionStore.FILE_NAME).delete()
        answers += { MockResponse().setResponseCode(401).setBody("""{"error":"verification_required"}""") }
        assertEquals(HomeSectionAnswer.Refused("http_401", serverNow + 24 * HOUR), repository.homeSection(kolkata, allowNetwork = true, nowMs = serverNow))
    }

    @Test
    fun a304ChecksTheClockLikeAnAnswerSoAnEtcRetryKeepsTheListenersTime() = runTest {
        // A phone in Almaty on new rules (UTC+5) and a server on old ones (UTC+6): the body came from the Etc retry.
        val almaty = kolkata.copy(zone = "Asia/Almaty", offsetMinutes = 300)
        answers += { section(validUntil = "2027-01-12T14:30:00Z", offsetMinutes = 360) }
        answers += { section(validUntil = "2027-01-12T14:30:00Z", offsetMinutes = 300) }
        val repository = repository()
        val first = repository.homeSection(almaty, allowNetwork = true, nowMs = serverNow) as HomeSectionAnswer.Section

        // Revalidation: the server's 304 for Asia/Almaty carries times from its own (old) offset; the
        // phone doesn't keep them and asks again as Etc/GMT-5, whose 304 it keeps.
        answers += { notModified(validUntil = "2027-01-12T18:30:00Z", offsetMinutes = 360) }
        answers += { notModified(validUntil = "2027-01-12T17:30:00Z", offsetMinutes = 300) }
        val revalidated = repository.homeSection(almaty, allowNetwork = true, nowMs = serverNow + HOUR) as HomeSectionAnswer.Section

        assertEquals(listOf("Asia/Almaty", "Etc/GMT-5", "Asia/Almaty", "Etc/GMT-5"), seen.map { it.requestUrl!!.queryParameter("tz") })
        assertEquals(listOf(null, null, "W/\"hs1-evening\"", "W/\"hs1-evening\""), seen.map { it.getHeader("If-None-Match") })
        assertEquals(first.section, revalidated.section)
        assertEquals(serverNow + 4 * HOUR, revalidated.expiresAtMs)

        // A 304 whose offset still disagrees after the retry: built-in until the key changes.
        answers += { notModified(validUntil = "2027-01-12T18:30:00Z", offsetMinutes = 360) }
        answers += { notModified(validUntil = "2027-01-12T18:30:00Z", offsetMinutes = 360) }
        val mismatch = repository.homeSection(almaty, allowNetwork = true, nowMs = serverNow + 4 * HOUR) as HomeSectionAnswer.Refused
        assertEquals(HomeSectionAnswer.CLOCK_MISMATCH, mismatch.reason)
        assertEquals(6, seen.size)
    }

    /** A 304 sent an hour after [serverNow]. */
    private fun notModified(validUntil: String, offsetMinutes: Int): MockResponse = MockResponse().setResponseCode(304).setHeader("Date", HTTP_DATE_PLUS_1H)
        .setHeader("ETag", "W/\"hs1-evening\"").setHeader("X-Valid-Until", validUntil).setHeader("X-Section-Ends-At", "2027-01-12T17:30:00Z")
        .setHeader("X-Utc-Offset-Minutes", offsetMinutes.toString())

    private fun section(validUntil: String, offsetMinutes: Int = 330): MockResponse =
        json(
            fixture("default_evening.json")
                .replace("\"validUntil\": \"2027-01-12T17:30:00Z\"", "\"validUntil\": \"$validUntil\"")
                .replace("\"utcOffsetMinutes\": 330", "\"utcOffsetMinutes\": $offsetMinutes"),
        ).setHeader("ETag", "W/\"hs1-evening\"")

    private fun fixture(name: String): String = requireNotNull(javaClass.classLoader?.getResource("fixtures/home_section/$name")) { name }.readText()

    private fun json(body: String): MockResponse = MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json").setHeader("Date", HTTP_DATE).setBody(body)

    private fun repository(): PodcastRepository {
        val client = OkHttpClient.Builder().readTimeout(5, TimeUnit.SECONDS).build()
        val base = server.url("/").toString()
        val database = mock(BoxLoreDatabase::class.java)
        `when`(database.podcastDao()).thenReturn(mock(PodcastDao::class.java))
        `when`(database.rssEpisodeDao()).thenReturn(mock(RssEpisodeDao::class.java))
        return PodcastRepository(
            baseUrl = base,
            publicKey = "test-app-key",
            context = context,
            rssRepository = RssPodcastRepository.createForTests(context, database),
            boxLoreApi = NetworkModule.createBoxLoreApi(base, client),
            boxLoreApiV2 = NetworkModule.createBoxLoreApiV2(base, client),
            hiddenShows = { hidden },
        )
    }

    private companion object {
        const val MINUTE = 60_000L
        const val HOUR = 60 * MINUTE

        /** The server's `Date` at [serverNow], and an hour later. */
        const val HTTP_DATE = "Tue, 12 Jan 2027 13:30:00 GMT"
        const val HTTP_DATE_PLUS_1H = "Tue, 12 Jan 2027 14:30:00 GMT"
    }
}
