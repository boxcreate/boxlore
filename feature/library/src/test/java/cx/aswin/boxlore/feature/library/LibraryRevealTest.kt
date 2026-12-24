package cx.aswin.boxlore.feature.library

import android.app.Application
import android.content.Context
import android.provider.Settings
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The covers' entrance plays when the listener comes to Library, not when they come back from something they opened there. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class LibraryRevealTest {
    @get:Rule val compose = createComposeRule()

    private val ready = mutableStateOf(true)

    /** The page on screen; the nav host saves a page's state the same way when another opens. */
    private val page = mutableStateOf("library")
    private lateinit var entrance: LibraryEntrance

    private fun show() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val holder = rememberSaveableStateHolder()
            holder.SaveableStateProvider(page.value) { if (page.value == "library") entrance = rememberLibraryEntrance(ready.value) }
        }
    }

    /** The clock is driven by hand, so a change is handed to Compose here rather than on the next idle. */
    private fun change(block: () -> Unit) {
        compose.runOnUiThread {
            block()
            Snapshot.sendApplyNotifications()
        }
        repeat(2) { compose.mainClock.advanceTimeByFrame() }
    }

    private fun go(to: String) {
        val before = entrance
        change { page.value = to }
        assertTrue(to != "library" || entrance !== before)
    }

    private fun inPlace() = entrance.reveal.lead() == 1f && entrance.reveal.show(7) == 1f && entrance.reveal.section(3).behind() == 1f

    @Test
    fun `covers wait for the library to load, then arrive once`() {
        ready.value = false
        show()
        compose.mainClock.advanceTimeBy(2_000)
        assertEquals(0f, entrance.reveal.lead())
        change { ready.value = true }
        compose.mainClock.advanceTimeBy(300)
        assertTrue(entrance.reveal.lead() > 0f && !inPlace())
        compose.mainClock.advanceTimeBy(1_000)
        assertTrue(inPlace())
    }

    @Test
    fun `coming back from a section keeps them in place, coming back by the bar plays it again`() {
        show()
        compose.mainClock.advanceTimeBy(1_200)
        change { entrance.onLeave() }
        go("downloads")
        go("library")
        assertTrue(inPlace())

        go("home")
        go("library")
        assertTrue(!inPlace())
        compose.mainClock.advanceTimeBy(1_200)
        assertTrue(inPlace())
    }

    @Test
    fun `with animations off everything is in place from the first frame`() {
        val resolver = ApplicationProvider.getApplicationContext<Context>().contentResolver
        Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        try {
            show()
            assertTrue(inPlace())
        } finally {
            Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }
    }

    @Test
    fun `every cover has arrived when the entrance ends`() {
        val end = LibraryRevealTiming.END_MILLIS
        val last = listOf(LibraryRevealTiming.lead(end), LibraryRevealTiming.show(end, LIBRARY_LAYER_COVERS - 2), LibraryRevealTiming.front(end, 3), LibraryRevealTiming.behind(end, 3))
        assertEquals(listOf(1f, 1f, 1f, 1f), last)
    }
}
