package cx.aswin.boxlore.updates

import cx.aswin.boxlore.core.network.AppUpdateAsk
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** When the server's update ask shows the page or the prompt, and when it fails open. */
class ServerUpdateAsksTest {
    private val ask = MutableStateFlow<AppUpdateAsk>(AppUpdateAsk.None)
    private val online = MutableStateFlow(true)
    private val store = MemoryUpdateAskStore()
    private var today = LocalDate.of(2026, 12, 10)
    private val events = mutableListOf<Pair<String, String>>()
    private val offers = mutableListOf<String?>()

    private fun asks(scope: CoroutineScope, version: Long = 35, session: String? = "launch") =
        ServerUpdateAsks(ask, online, store, version, { today }, scope, track = { kind, action, offer ->
            events += kind to action
            offers += offer
        }).also { asks -> session?.let(asks::inSession) }

    private fun TestScope.settle() = testScheduler.runCurrent()

    @Test
    fun `the page shows only after the server said required, only online, and closes for the process`() = runTest {
        val asks = asks(backgroundScope)
        settle()
        assertEquals(UpdateAskScreen.None, asks.screen.value, "nothing until the server says so")

        online.value = false
        ask.value = AppUpdateAsk.Required
        settle()
        assertEquals(UpdateAskScreen.None, asks.screen.value, "never while offline")
        online.value = true
        settle()
        assertEquals(UpdateAskScreen.Required, asks.screen.value)

        ask.value = AppUpdateAsk.None
        settle()
        assertEquals(UpdateAskScreen.None, asks.screen.value, "a lifted rule lets the listener back in")
        ask.value = AppUpdateAsk.Required
        settle()
        asks.continueWithoutUpdating(UpdateCheckState())
        settle()
        assertEquals(UpdateAskScreen.None, asks.screen.value, "continuing without updating closes it")
        ask.value = AppUpdateAsk.None
        ask.value = AppUpdateAsk.Required
        settle()
        assertEquals(UpdateAskScreen.None, asks.screen.value, "for the rest of the process")

        // A new process starts from the server's ask, which starts at none: nothing is carried over.
        ask.value = AppUpdateAsk.None
        val relaunched = asks(backgroundScope)
        settle()
        assertEquals(UpdateAskScreen.None, relaunched.screen.value)
    }

    @Test
    fun `the prompt shows once a day for each version, and stays until it is closed`() = runTest {
        val until = LocalDate.of(2027, 1, 12)
        val asks = asks(backgroundScope)
        ask.value = AppUpdateAsk.Soft(until)
        settle()
        assertEquals(UpdateAskScreen.Prompt(until), asks.screen.value)

        asks.promptShown()
        asks.foreground()
        settle()
        assertEquals(UpdateAskScreen.Prompt(until), asks.screen.value, "an open prompt stays across foreground and recreation")
        asks.promptNotNow()
        settle()
        assertEquals(UpdateAskScreen.None, asks.screen.value)
        assertEquals(UpdateAskScreen.None, asks(backgroundScope).also { settle() }.screen.value, "not again today, even after a restart")

        today = today.plusDays(1)
        asks.foreground()
        settle()
        assertEquals(UpdateAskScreen.Prompt(until), asks.screen.value, "again the next day")
        asks.promptShown()
        asks.promptUpdate()

        val updated = asks(backgroundScope, version = 36)
        settle()
        assertEquals(UpdateAskScreen.Prompt(until), updated.screen.value, "a new version is asked again the same day")
    }

    @Test
    fun `a prompt gives way to the page, only a soft ask prompts, and the day to update by is named through that day`() {
        val soft = AppUpdateAsk.Soft(null)
        val day = LocalDate.of(2026, 12, 10)
        fun screen(ask: AppUpdateAsk, online: Boolean = true, continued: Boolean = false, open: Boolean = true, due: Boolean = true, held: Boolean = false) =
            updateAskScreen(ask, online = online, continued = continued, promptOpen = open, promptDue = due, promptHeld = held, today = day)
        assertEquals(UpdateAskScreen.Required, screen(AppUpdateAsk.Required))
        assertEquals(UpdateAskScreen.Required, screen(AppUpdateAsk.Required, held = true), "a release message never holds the page")
        assertEquals(UpdateAskScreen.None, screen(AppUpdateAsk.Required, online = false))
        assertEquals(UpdateAskScreen.None, screen(AppUpdateAsk.None))
        assertEquals(UpdateAskScreen.None, screen(soft, open = false, due = false))
        assertEquals(UpdateAskScreen.None, screen(soft, held = true), "held for the session, even if it was open")
        assertEquals(UpdateAskScreen.Prompt(null), screen(soft, online = false, continued = true, open = false))
        assertEquals(UpdateAskScreen.Prompt(day.plusDays(1)), screen(AppUpdateAsk.Soft(day.plusDays(1))))
        assertEquals(UpdateAskScreen.Prompt(day), screen(AppUpdateAsk.Soft(day)), "the day to update by is still named on that day")
        assertEquals(UpdateAskScreen.Prompt(null), screen(AppUpdateAsk.Soft(day.minusDays(1))), "a day gone is not")
    }

    @Test
    fun `messages and polls wait only while the page is up`() = runTest {
        val asks = asks(backgroundScope)
        ask.value = AppUpdateAsk.Soft(null)
        settle()
        assertFalse(asks.messagesWait.value, "a prompt never holds messages back")
        ask.value = AppUpdateAsk.Required
        settle()
        assertTrue(asks.messagesWait.value, "the page always wins")
        online.value = false
        settle()
        assertFalse(asks.messagesWait.value, "no page offline, so nothing to wait for")
        online.value = true
        settle()
        assertTrue(asks.messagesWait.value)
        asks.continueWithoutUpdating(UpdateCheckState())
        settle()
        assertFalse(asks.messagesWait.value, "after the page closes, a waiting message shows")
    }

    @Test
    fun `after a release message the prompt waits for the next session, even across a restored process`() = runTest {
        ask.value = AppUpdateAsk.Soft(null)
        val asks = asks(backgroundScope, session = null)
        settle()
        assertEquals(UpdateAskScreen.None, asks.screen.value, "nothing until the screen names its session")
        asks.inSession("a")
        settle()
        assertEquals(UpdateAskScreen.Prompt(null), asks.screen.value)

        // The message comes up in session a and is closed: the prompt doesn't follow it.
        asks.releaseMessageUp("a")
        settle()
        assertEquals(UpdateAskScreen.None, asks.screen.value)
        asks.foreground()
        asks.inSession("a") // a recreated screen keeps its session
        settle()
        assertEquals(UpdateAskScreen.None, asks.screen.value, "not later in the session")

        // Android ended the process in the background and restored the screen: still session a.
        val restored = asks(backgroundScope, session = "a")
        settle()
        assertEquals(UpdateAskScreen.None, restored.screen.value, "the same session after a restored process")

        restored.inSession("b")
        settle()
        assertEquals(UpdateAskScreen.Prompt(null), restored.screen.value, "the next session")

        // A prompt already open behind a message closes.
        restored.promptShown()
        restored.releaseMessageUp("b")
        settle()
        assertEquals(UpdateAskScreen.None, restored.screen.value)
        today = today.plusDays(1)
        assertEquals(UpdateAskScreen.Prompt(null), asks(backgroundScope, session = "c").also { settle() }.screen.value, "a fresh launch is a new session")
    }

    @Test
    fun `each showing and each choice is sent once`() = runTest {
        val asks = asks(backgroundScope)
        ask.value = AppUpdateAsk.Soft(null)
        settle()
        asks.promptShown()
        asks.promptShown() // shown again after a message or a recreated screen
        asks.promptNotNow()
        today = today.plusDays(1)
        asks.promptShown()
        asks.promptUpdate()
        assertEquals(listOf("soft" to "shown", "soft" to "not_now", "soft" to "shown", "soft" to "update"), events)
        assertEquals(List(4) { null }, offers, "The prompt shows only with an update, so it names none")

        events.clear()
        offers.clear()
        ask.value = AppUpdateAsk.Required
        settle()
        repeat(3) { asks.pageShown() } // the updater opened and closed over it, the window changed
        asks.pageCheck(UpdateCheckState(UpdateCheckStatus.INCOMPATIBLE))
        asks.pageUpdate(UpdateCheckState(UpdateCheckStatus.AVAILABLE, UpdateOffer(36, "0.0.36")))
        asks.continueWithoutUpdating(UpdateCheckState(UpdateCheckStatus.CURRENT))
        asks.continueWithoutUpdating(UpdateCheckState(UpdateCheckStatus.FAILED))
        assertEquals(
            listOf("required" to "shown", "required" to "check", "required" to "update", "required" to "continue"),
            events,
        )
        // Shown once, before the check may have answered; each choice says what the page offered then.
        assertEquals(listOf(null, "incompatible", "available", "current"), offers)
    }

    @Test
    fun `a choice on the page names what the updater had found`() {
        val offer = UpdateOffer(36, "0.0.36")
        assertEquals("available", UpdateCheckState(UpdateCheckStatus.AVAILABLE, offer).askOffer())
        assertEquals("available", UpdateCheckState(UpdateCheckStatus.CHECKING, offer).askOffer(), "a found update stays offered while checking again")
        assertEquals("current", UpdateCheckState(UpdateCheckStatus.CURRENT).askOffer())
        assertEquals("incompatible", UpdateCheckState(UpdateCheckStatus.INCOMPATIBLE).askOffer())
        assertEquals("failed", UpdateCheckState(UpdateCheckStatus.FAILED).askOffer())
        assertEquals("checking", UpdateCheckState(UpdateCheckStatus.IDLE).askOffer())
        assertEquals("checking", UpdateCheckState(UpdateCheckStatus.CHECKING).askOffer())
    }

    @Test
    fun `only a finished check that found nothing to install counts as no update`() {
        val offer = UpdateOffer(36, "0.0.36")
        assertTrue(UpdateCheckState(UpdateCheckStatus.CURRENT).noUpdateToInstall())
        assertTrue(UpdateCheckState(UpdateCheckStatus.INCOMPATIBLE).noUpdateToInstall())
        listOf(UpdateCheckStatus.IDLE, UpdateCheckStatus.CHECKING, UpdateCheckStatus.FAILED).forEach {
            assertFalse(UpdateCheckState(it).noUpdateToInstall(), "$it: not known yet, so the update stays offered")
        }
        assertFalse(UpdateCheckState(UpdateCheckStatus.AVAILABLE, offer).noUpdateToInstall())
        assertFalse(UpdateCheckState(UpdateCheckStatus.CHECKING, offer).noUpdateToInstall())
    }
}
