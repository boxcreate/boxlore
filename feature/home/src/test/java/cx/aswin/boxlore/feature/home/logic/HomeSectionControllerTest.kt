package cx.aswin.boxlore.feature.home.logic

import cx.aswin.boxlore.core.catalog.homesection.HomeSection
import cx.aswin.boxlore.core.catalog.homesection.HomeSectionAnswer
import cx.aswin.boxlore.core.catalog.homesection.HomeSectionHeader
import cx.aswin.boxlore.core.catalog.homesection.HomeSectionKey
import cx.aswin.boxlore.feature.home.HomeSectionSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * When Home asks for its section and what it draws meanwhile, with a fake store and server on a
 * virtual clock: a stored answer draws with no request, an answer within 3 s draws on this load,
 * a late one waits for the next load or daypart change, revalidation swaps in one step, failures
 * back off, refusals hold, travel asks again, and a phone showing the built-in section takes the
 * server's section again when what it held runs out.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeSectionControllerTest {
    private val key = HomeSectionKey("Asia/Kolkata", 330, "in", "en,hi", false, "0.0.36")

    /** A fake stored answer and server; the server answers when the test says. */
    private inner class FakePort(private val clock: () -> Long) : HomeSectionPort {
        var stored: HomeSectionAnswer? = null
        var storedFor: HomeSectionKey? = null
        val calls = mutableListOf<HomeSectionKey>()
        private var pending: CompletableDeferred<HomeSectionAnswer>? = null

        override suspend fun local(key: HomeSectionKey, nowMs: Long): HomeSectionAnswer? {
            val answer = stored?.takeIf { storedFor == key } ?: return null
            val holds =
                when (answer) {
                    is HomeSectionAnswer.Section -> nowMs < answer.expiresAtMs
                    is HomeSectionAnswer.UseBuiltIn -> nowMs < answer.expiresAtMs
                    is HomeSectionAnswer.Refused -> nowMs < answer.untilMs
                    is HomeSectionAnswer.Unavailable -> nowMs < answer.retryAtMs
                }
            return answer.takeIf { holds }?.let { if (it is HomeSectionAnswer.Unavailable) it.copy(reason = HomeSectionAnswer.BACKOFF) else it }
        }

        override suspend fun fetch(key: HomeSectionKey, nowMs: Long): HomeSectionAnswer {
            calls += key
            val answer = CompletableDeferred<HomeSectionAnswer>().also { pending = it }.await()
            stored = answer
            storedFor = key
            return answer
        }

        fun answer(answer: HomeSectionAnswer) = requireNotNull(pending) { "no request" }.complete(answer)

        fun section(id: String, validForMs: Long = HOUR, endsInMs: Long = 4 * HOUR) =
            HomeSectionAnswer.Section(HomeSection(id, HomeSectionHeader(null, id, "evening", null), 3, emptyList()), clock() + validForMs, clock() + endsInMs)
    }

    private class Harness(scope: TestScope, port: HomeSectionPort) {
        val controller = HomeSectionController(scope.backgroundScope, port, { scope.testScheduler.currentTime }, jitterMs = { 0L })
        val seen = mutableListOf<HomeSectionDisplay>()

        init {
            scope.backgroundScope.launch { controller.display.collect { seen += it } }
        }

        val display get() = controller.display.value
    }

    @Test
    fun `a stored answer draws with no request, and so does a stored refusal`() = runTest {
        val port = FakePort { testScheduler.currentTime }
        port.stored = port.section("default_evening")
        port.storedFor = key
        val home = Harness(this, port)

        home.controller.onKey(key)
        home.controller.onStart()
        runCurrent()

        assertEquals(HomeSectionDisplay.Server(port.stored as HomeSectionAnswer.Section), home.display)
        assertEquals(emptyList<HomeSectionKey>(), port.calls)

        val refused = FakePort { testScheduler.currentTime }.apply {
            stored = HomeSectionAnswer.Refused("http_400", testScheduler.currentTime + DAY)
            storedFor = key
        }
        val other = Harness(this, refused)
        other.controller.onKey(key)
        other.controller.onStart()
        runCurrent()
        assertEquals(HomeSectionDisplay.BuiltIn(HomeSectionSource.BUILT_IN_REFUSED), other.display)
        assertEquals(emptyList<HomeSectionKey>(), refused.calls)
    }

    @Test
    fun `an answer within three seconds draws on this load`() = runTest {
        val port = FakePort { testScheduler.currentTime }
        val home = Harness(this, port)

        home.controller.onKey(key)
        runCurrent()
        assertEquals(HomeSectionDisplay.Pending, home.display)
        advanceTimeBy(2_000)
        val answer = port.section("default_evening")
        port.answer(answer)
        runCurrent()

        assertEquals(HomeSectionDisplay.Server(answer), home.display)
        advanceTimeBy(5_000)
        assertEquals(HomeSectionDisplay.Server(answer), home.display)
        assertEquals(listOf(key), port.calls)
    }

    @Test
    fun `a late answer draws at the next Home load, never mid-view or at ON_START, and the daypart edge asks for the next section`() = runTest {
        val port = FakePort { testScheduler.currentTime }
        val home = Harness(this, port)
        home.controller.onKey(key)
        home.controller.onStart()
        advanceTimeBy(3_001)
        assertEquals(HomeSectionDisplay.BuiltIn(HomeSectionSource.BUILT_IN_TIMEOUT), home.display)

        advanceTimeBy(1_000)
        // As with the default schedule, the answer holds until its section ends, at the app's own daypart edge.
        val edge = testScheduler.currentTime + 4 * HOUR
        val late = port.section("default_morning", validForMs = 4 * HOUR, endsInMs = 4 * HOUR)
        port.answer(late)
        runCurrent()
        assertEquals(HomeSectionDisplay.BuiltIn(HomeSectionSource.BUILT_IN_TIMEOUT), home.display, "not mid-view")
        home.controller.onStop()
        home.controller.onStart()
        runCurrent()
        assertEquals(HomeSectionDisplay.BuiltIn(HomeSectionSource.BUILT_IN_TIMEOUT), home.display, "not at ON_START alone")
        assertEquals(1, port.calls.size)

        // The next Home load (a new ViewModel, as after process death) draws it with no request.
        val next = Harness(this, port)
        next.controller.onKey(key)
        runCurrent()
        assertEquals(HomeSectionDisplay.Server(late), next.display)
        assertEquals(1, port.calls.size)

        // At the edge the answer has run out: the daypart change (and the timer, at the same moment)
        // ask once for the next section, which draws as at a Home load.
        advanceTimeBy(edge - testScheduler.currentTime)
        home.controller.onDaypartChanged()
        runCurrent()
        assertEquals(2, port.calls.size)
        assertEquals(HomeSectionDisplay.Pending, home.display)
        val afternoon = port.section("default_afternoon")
        port.answer(afternoon)
        runCurrent()
        assertEquals(HomeSectionDisplay.Server(afternoon), home.display)
    }

    @Test
    fun `while the built-in section shows, a timer asks again when the server's word runs out and draws the section in one step`() = runTest {
        val port = FakePort { testScheduler.currentTime }
        // The Worker-side stop was on: built-in for an hour.
        port.stored = HomeSectionAnswer.UseBuiltIn("switched_off", testScheduler.currentTime + HOUR)
        port.storedFor = key
        val home = Harness(this, port)
        home.controller.onKey(key)
        home.controller.onStart()
        runCurrent()
        assertEquals(HomeSectionDisplay.BuiltIn(HomeSectionSource.BUILT_IN_USE_BUILT_IN), home.display)

        advanceTimeBy(HOUR - 1)
        assertEquals(0, port.calls.size)
        advanceTimeBy(2)
        assertEquals(1, port.calls.size)
        assertEquals(HomeSectionDisplay.BuiltIn(HomeSectionSource.BUILT_IN_USE_BUILT_IN), home.display, "built-in until the answer")
        val evening = port.section("default_evening")
        port.answer(evening)
        runCurrent()
        assertEquals(listOf(HomeSectionDisplay.BuiltIn(HomeSectionSource.BUILT_IN_USE_BUILT_IN), HomeSectionDisplay.Server(evening)), home.seen.dropWhile { it == HomeSectionDisplay.Pending })
    }

    @Test
    fun `a daypart change draws an answer already on its way, and one still held`() = runTest {
        val port = FakePort { testScheduler.currentTime }
        port.stored = HomeSectionAnswer.Unavailable(HomeSectionAnswer.ERROR, testScheduler.currentTime + 5 * MINUTE)
        port.storedFor = key
        val home = Harness(this, port)
        home.controller.onKey(key)
        runCurrent()
        assertEquals(HomeSectionDisplay.BuiltIn(HomeSectionSource.BUILT_IN_BACKOFF), home.display)

        // ON_START after the backoff only stores what comes back...
        advanceTimeBy(5 * MINUTE)
        home.controller.onStart()
        runCurrent()
        assertEquals(1, port.calls.size)
        // ...unless the app's daypart changes while it is on its way: then it draws when it comes.
        home.controller.onDaypartChanged()
        runCurrent()
        assertEquals(1, port.calls.size)
        val evening = port.section("default_evening")
        port.answer(evening)
        runCurrent()
        assertEquals(HomeSectionDisplay.Server(evening), home.display)
    }

    @Test
    fun `revalidation keeps the section drawn and swaps header and rows in one step`() = runTest {
        val port = FakePort { testScheduler.currentTime }
        val campaign = port.section("cricket_fanatic_2027", validForMs = HOUR, endsInMs = 3 * HOUR)
        port.stored = campaign
        port.storedFor = key
        val home = Harness(this, port)
        home.controller.onKey(key)
        runCurrent()

        advanceTimeBy(HOUR + 1)
        home.controller.onStart()
        runCurrent()
        assertEquals(HomeSectionDisplay.Server(campaign), home.display, "still drawn while asking")
        val next = port.section("cricket_fanatic_2027_b")
        port.answer(next)
        runCurrent()

        assertEquals(HomeSectionDisplay.Server(next), home.display)
        // Never the built-in section or skeletons in between.
        assertEquals(listOf(HomeSectionDisplay.Server(campaign), HomeSectionDisplay.Server(next)), home.seen.dropWhile { it == HomeSectionDisplay.Pending })
    }

    @Test
    fun `while Home is started a timer asks again at expiry, and a failure draws the built-in section`() = runTest {
        val port = FakePort { testScheduler.currentTime }
        port.stored = port.section("default_evening", validForMs = 2 * HOUR, endsInMs = 2 * HOUR)
        port.storedFor = key
        val home = Harness(this, port)
        home.controller.onKey(key)
        home.controller.onStart()
        runCurrent()

        advanceTimeBy(2 * HOUR - 1)
        assertEquals(0, port.calls.size)
        advanceTimeBy(2)
        assertEquals(1, port.calls.size)
        assertEquals(HomeSectionDisplay.Server(port.stored as HomeSectionAnswer.Section), home.display, "drawn until the answer")

        port.answer(HomeSectionAnswer.Unavailable(HomeSectionAnswer.ERROR, testScheduler.currentTime + 5 * MINUTE))
        runCurrent()
        assertEquals(HomeSectionDisplay.BuiltIn(HomeSectionSource.BUILT_IN_ERROR), home.display)

        // During the backoff ON_START asks nothing, and the built-in section stays.
        home.controller.onStart()
        runCurrent()
        assertEquals(1, port.calls.size)
        assertEquals(HomeSectionDisplay.BuiltIn(HomeSectionSource.BUILT_IN_ERROR), home.display)
        // The next Home load draws the built-in section for the backoff, with no request either.
        val next = Harness(this, port)
        next.controller.onKey(key)
        runCurrent()
        assertEquals(HomeSectionDisplay.BuiltIn(HomeSectionSource.BUILT_IN_BACKOFF), next.display)
        assertEquals(1, port.calls.size)

        // While Home stays on screen, the backoff's end asks again; the built-in section stays until the answer.
        advanceTimeBy(5 * MINUTE + 1)
        assertEquals(2, port.calls.size)
        val evening = port.section("default_evening")
        port.answer(evening)
        runCurrent()
        assertEquals(HomeSectionDisplay.Server(evening), home.display)
    }

    @Test
    fun `a timer stops when Home stops, and ON_START after the section ended starts over`() = runTest {
        val port = FakePort { testScheduler.currentTime }
        port.stored = port.section("default_evening", validForMs = HOUR, endsInMs = HOUR)
        port.storedFor = key
        val home = Harness(this, port)
        home.controller.onKey(key)
        home.controller.onStart()
        runCurrent()
        home.controller.onStop()
        runCurrent()

        advanceTimeBy(2 * HOUR)
        assertEquals(0, port.calls.size)

        home.controller.onStart()
        runCurrent()
        assertEquals(HomeSectionDisplay.Pending, home.display)
        assertEquals(1, port.calls.size)
    }

    @Test
    fun `a refusal is stored and asked again only when the key changes`() = runTest {
        val port = FakePort { testScheduler.currentTime }
        val home = Harness(this, port)
        home.controller.onKey(key)
        runCurrent()
        port.answer(HomeSectionAnswer.Refused("http_400", testScheduler.currentTime + DAY))
        runCurrent()
        assertEquals(HomeSectionDisplay.BuiltIn(HomeSectionSource.BUILT_IN_REFUSED), home.display)

        home.controller.onStart()
        home.controller.onDaypartChanged()
        runCurrent()
        assertEquals(1, port.calls.size)

        home.controller.onKey(key.copy(country = "us"))
        runCurrent()
        assertEquals(2, port.calls.size)
    }

    @Test
    fun `a clock mismatch draws the built-in section`() = runTest {
        val port = FakePort { testScheduler.currentTime }
        val home = Harness(this, port)
        home.controller.onKey(key)
        runCurrent()
        port.answer(HomeSectionAnswer.Refused(HomeSectionAnswer.CLOCK_MISMATCH, testScheduler.currentTime + DAY))
        runCurrent()

        assertEquals(HomeSectionDisplay.BuiltIn(HomeSectionSource.BUILT_IN_CLOCK_MISMATCH), home.display)
    }

    @Test
    fun `travel asks again and keeps the section drawn until the answer`() = runTest {
        val port = FakePort { testScheduler.currentTime }
        port.stored = port.section("default_evening")
        port.storedFor = key
        val home = Harness(this, port)
        home.controller.onKey(key)
        runCurrent()

        val berlin = key.copy(zone = "Europe/Berlin", offsetMinutes = 60)
        home.controller.onKey(berlin)
        runCurrent()
        assertEquals(listOf(berlin), port.calls)
        assertEquals(HomeSectionDisplay.Server(port.stored as HomeSectionAnswer.Section), home.display)

        val afternoon = port.section("default_afternoon")
        port.answer(afternoon)
        runCurrent()
        assertEquals(HomeSectionDisplay.Server(afternoon), home.display)
        // The phone's own DST change (same zone, new offset) asks again too.
        home.controller.onKey(berlin.copy(offsetMinutes = 120))
        runCurrent()
        assertEquals(2, port.calls.size)
    }

    @Test
    fun `the app's own daypart change asks nothing while a server section shows, and no key stops everything`() = runTest {
        val port = FakePort { testScheduler.currentTime }
        port.stored = port.section("default_evening")
        port.storedFor = key
        val home = Harness(this, port)
        home.controller.onKey(key)
        home.controller.onStart()
        runCurrent()

        home.controller.onDaypartChanged()
        runCurrent()
        assertEquals(0, port.calls.size)

        home.controller.onKey(null)
        runCurrent()
        advanceTimeBy(DAY)
        assertEquals(HomeSectionDisplay.Pending, home.display)
        assertEquals(0, port.calls.size)
    }

    private companion object {
        const val MINUTE = 60_000L
        const val HOUR = 60 * MINUTE
        const val DAY = 24 * HOUR
    }
}
