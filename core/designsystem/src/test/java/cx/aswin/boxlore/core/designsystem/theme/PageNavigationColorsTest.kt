package cx.aswin.boxlore.core.designsystem.theme

import android.app.Application
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class PageNavigationColorsTest {
    @get:Rule val compose = createComposeRule()

    private val bars = ArtworkNavigationColors()

    private fun scheme(primary: Color) = lightColorScheme(primary = primary)

    private fun bar(): Color = bars.movingColorsFor("page")!!().primary

    @Test
    fun `the next page's bar starts from the colours lent to this one, but the page itself never does`() {
        val app = scheme(Color.Black)
        val lent = scheme(Color.Red)
        for (artworkColors in listOf(true, false)) {
            bars.beginEntry("lore", app, artworkColors)
            bars.follow("lore") { lent }
            bars.beginEntry("next", app, artworkColors)
            assertSame(lent, bars.initialBarColorsFor("next"))
            assertSame(app, bars.initialColorsFor("next"))
            assertSame(app, bars.colorsFor("next"))
        }
    }

    private fun advance(millis: Long) {
        Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeBy(millis)
        compose.waitForIdle()
    }

    @Test
    fun `a page brings its colours in, fades to new content, moves them at once and takes them along`() {
        val open = mutableStateOf(true)
        val content = mutableStateOf("loading")
        val colors = mutableStateOf<ColorScheme>(scheme(Color.Red))
        compose.mainClock.autoAdvance = false
        bars.beginEntry("page", scheme(Color.Black), true)
        compose.setContent {
            CompositionLocalProvider(LocalArtworkNavigationColors provides bars) {
                ArtworkNavigationEntry("page") {
                    val shown = colors.value
                    if (open.value) PageNavigationColors(content.value) { shown }
                }
            }
        }
        assertEquals("starts from the page before it", Color.Black, bar())
        advance(1_000)
        assertEquals(Color.Red, bar())

        // A swipe moves the colours themselves, with nothing in between to lag behind the finger.
        compose.runOnUiThread { colors.value = scheme(Color.Green) }
        advance(32)
        assertEquals(Color.Green, bar())

        compose.runOnUiThread {
            colors.value = scheme(Color.Blue)
            content.value = "questions"
        }
        advance(100)
        assertNotEquals("new content fades in", Color.Blue, bar())
        advance(1_000)
        assertEquals(Color.Blue, bar())

        compose.runOnUiThread { open.value = false }
        advance(100)
        assertNull(bars.movingColorsFor("page"))
    }
}
