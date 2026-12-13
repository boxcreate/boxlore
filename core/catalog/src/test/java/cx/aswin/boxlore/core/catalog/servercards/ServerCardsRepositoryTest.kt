package cx.aswin.boxlore.core.catalog.servercards

import app.cash.turbine.test
import cx.aswin.boxlore.core.catalog.servercards.ServerCardsParserTest.Companion.card
import cx.aswin.boxlore.core.catalog.servercards.ServerCardsParserTest.Companion.document
import cx.aswin.boxlore.core.model.ServerCard
import cx.aswin.boxlore.core.model.ServerCardPlace
import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import retrofit2.Response

/**
 * The phone's own filter (device clock, build, content region, app language), at most two cards a
 * place in document order and in the app's language, buttons the router refuses dropped, hiding that
 * lasts across process death until Undo, and one view report per card, rev and place a day.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ServerCardsRepositoryTest {
    @TempDir lateinit var dir: File

    private val start = Instant.parse("2026-12-10T12:00:00Z").toEpochMilli()
    private val region = MutableStateFlow("in")
    private var language: String? = null
    private var requests = 0

    private val cards = listOf(
        card("first-top", title = """{"en":"Hello","de":"Hallo"}""", extra = """"buttons":[{"label":{"en":"Open"},"link":"boxlore://explore"},{"label":{"en":"Web"},"link":"https://example.com"}]"""),
        card("second-top"),
        card("third-top"),
        card("later-settings", place = "\"settings\"", starts = "2026-12-11T00:00:00Z"),
        card("old-build", place = "\"explore\"", extra = """"maxBuild":35"""),
        card("us-only", place = "\"library\"", extra = """"countries":["US"]"""),
        card("german-only", place = "\"show\"", extra = """"languages":["de"]"""),
        card("ended", place = "\"lore\"", starts = "2026-11-01T00:00:00Z", ends = "2026-12-09T00:00:00Z"),
    )

    private fun TestScope.repository(): ServerCardsRepository {
        val io = StandardTestDispatcher(testScheduler)
        return ServerCardsRepository(
            client = ServerCardsClient(ServerCardsStore(File(dir, ServerCardsStore.FILE_NAME))) {
                requests++
                Response.success(document(cards.joinToString(",")).toResponseBody())
            },
            memory = ServerCardMemory(File(dir, ServerCardMemory.FILE_NAME)),
            environment = ServerCardEnvironment(versionCode = 36, region = region, languageTag = { language }, canOpen = { it.startsWith("boxlore://") }),
            scope = backgroundScope,
            clock = { start + testScheduler.currentTime },
            zone = { ZoneOffset.UTC },
            io = io,
        )
    }

    @Test
    fun `the phone picks its own cards and follows its clock, region and language`() = runTest {
        val repository = repository()
        repository.refresh(network = false)
        assertEquals(0, requests, "the stored copy alone asks nothing")
        repository.refresh()
        repository.refresh()
        assertEquals(1, requests, "a copy that holds asks nothing either")

        repository.cards.test {
            val now = awaitItem()
            assertEquals(mapOf(ServerCardPlace.HOME_TOP to listOf("first-top", "second-top")), now.mapValues { (_, placed) -> placed.map { it.id } })
            val first = now.getValue(ServerCardPlace.HOME_TOP).first()
            assertEquals("Hello", first.title)
            assertEquals(listOf("boxlore://explore"), first.buttons.map { it.link }, "a link the router refuses drops its button")

            testScheduler.advanceTimeBy(12 * HOUR + 1)
            assertEquals(listOf("later-settings"), awaitItem()[ServerCardPlace.SETTINGS]?.map { it.id }, "a card shows when its time comes")

            region.value = "US"
            assertEquals(listOf("us-only"), awaitItem()[ServerCardPlace.LIBRARY]?.map { it.id })

            language = "de-DE"
            repository.reselect()
            val german = awaitItem()
            assertEquals(listOf("german-only"), german[ServerCardPlace.SHOW]?.map { it.id })
            assertEquals("Hallo", german.getValue(ServerCardPlace.HOME_TOP).first().title)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `a hidden card stays hidden after process death until Undo, and a view counts once a day`() = runTest {
        val repository = repository()
        repository.refresh()
        repository.dismiss("first-top")
        assertEquals(listOf("second-top", "third-top"), repository.cards.first()[ServerCardPlace.HOME_TOP]?.map { it.id }, "the next card steps in")
        val shown = repository.cards.first().getValue(ServerCardPlace.HOME_TOP).first()
        assertTrue(repository.claimView(shown, ServerCardPlace.HOME_TOP))
        assertFalse(repository.claimView(shown, ServerCardPlace.HOME_TOP))
        assertTrue(repository.claimView(shown, ServerCardPlace.SETTINGS))
        advanceUntilIdle()

        val restarted = repository()
        restarted.refresh(network = false)
        assertEquals(listOf("second-top", "third-top"), restarted.cards.first()[ServerCardPlace.HOME_TOP]?.map { it.id })
        assertFalse(restarted.claimView(shown, ServerCardPlace.HOME_TOP), "a view stays counted across process death")
        testScheduler.advanceTimeBy(DAY)
        assertTrue(restarted.claimView(shown, ServerCardPlace.HOME_TOP), "and counts again the next day")

        // Watched before anything is read: no emission may show the hidden card first.
        val coldStart = repository()
        coldStart.cards.test {
            coldStart.refresh(network = false)
            var shown: List<String>
            do {
                shown = awaitItem()[ServerCardPlace.HOME_TOP].orEmpty().map(ServerCard::id)
                assertFalse("first-top" in shown, "the hidden card showed before the memory was read")
            } while (shown.isEmpty())
            assertEquals(listOf("second-top", "third-top"), shown)
            cancelAndIgnoreRemainingEvents()
        }

        restarted.restore("first-top")
        assertEquals(listOf("first-top", "second-top"), restarted.cards.first()[ServerCardPlace.HOME_TOP]?.map { it.id })
    }

    private companion object {
        const val HOUR = 60 * 60 * 1000L
        const val DAY = 24 * HOUR
    }
}
