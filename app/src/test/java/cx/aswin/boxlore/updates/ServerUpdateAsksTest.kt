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

    private fun asks(scope: CoroutineScope, version: Long = 35) = ServerUpdateAsks(ask, online, store, version, { today }, scope)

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
        asks.keepListening()
        settle()
        assertEquals(UpdateAskScreen.None, asks.screen.value, "keep listening closes it")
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
        asks.closePrompt()
        settle()
        assertEquals(UpdateAskScreen.None, asks.screen.value)
        assertEquals(UpdateAskScreen.None, asks(backgroundScope).also { settle() }.screen.value, "not again today, even after a restart")

        today = today.plusDays(1)
        asks.foreground()
        settle()
        assertEquals(UpdateAskScreen.Prompt(until), asks.screen.value, "again the next day")
        asks.promptShown()
        asks.closePrompt()

        val updated = asks(backgroundScope, version = 36)
        settle()
        assertEquals(UpdateAskScreen.Prompt(until), updated.screen.value, "a new version is asked again the same day")
    }

    @Test
    fun `a prompt gives way to the page, only a soft ask prompts, and a day that came is not named`() {
        val soft = AppUpdateAsk.Soft(null)
        val day = LocalDate.of(2026, 12, 10)
        fun screen(ask: AppUpdateAsk, online: Boolean = true, kept: Boolean = false, open: Boolean = true, due: Boolean = true) =
            updateAskScreen(ask, online = online, keptListening = kept, promptOpen = open, promptDue = due, today = day)
        assertEquals(UpdateAskScreen.Required, screen(AppUpdateAsk.Required))
        assertEquals(UpdateAskScreen.None, screen(AppUpdateAsk.Required, online = false))
        assertEquals(UpdateAskScreen.None, screen(AppUpdateAsk.None))
        assertEquals(UpdateAskScreen.None, screen(soft, open = false, due = false))
        assertEquals(UpdateAskScreen.Prompt(null), screen(soft, online = false, kept = true, open = false))
        assertEquals(UpdateAskScreen.Prompt(day.plusDays(1)), screen(AppUpdateAsk.Soft(day.plusDays(1))))
        assertEquals(UpdateAskScreen.Prompt(null), screen(AppUpdateAsk.Soft(day)), "today is no deadline")
        assertEquals(UpdateAskScreen.Prompt(null), screen(AppUpdateAsk.Soft(day.minusDays(3))), "nor is a day gone")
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
