package cx.aswin.boxlore.feature.settings.pages

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import cx.aswin.boxlore.core.designsystem.layout.BoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Settings › Playback's Trim silence and Close player at end of queue switches show the stored setting and
 * save each change once, while the window crosses the 600dp width and 480dp height gates in both directions.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h780dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlaybackSwitchRowsTest {
    @get:Rule val compose = createComposeRule()
    private val trimSilence = mutableStateOf(false)
    private val closePlayer = mutableStateOf(false)
    private val layout = mutableStateOf(COMPACT)
    private val trimSaves = mutableListOf<Boolean>()
    private val closeSaves = mutableListOf<Boolean>()

    private fun render() {
        compose.setContent {
            CompositionLocalProvider(LocalBoxloreWindowLayout provides layout.value) {
                BoxLoreTheme {
                    PlaybackSettingsPage(
                        state = PlaybackUiState(
                            skipBehavior = "just_skip",
                            skipBeginningMs = 0L,
                            skipEndingMs = 0L,
                            seekBackwardMs = 10_000L,
                            seekForwardMs = 30_000L,
                            hideCompletedInHome = true,
                            hideCompletedInSubs = true,
                            hideCompletedInShowDetails = false,
                            trimSilenceEnabled = trimSilence.value,
                            closePlayerAtQueueEnd = closePlayer.value,
                        ),
                        actions = PlaybackActions(
                            {}, {}, {}, {}, {}, {}, {}, {},
                            onSetTrimSilenceEnabled = { enabled ->
                                trimSaves += enabled
                                trimSilence.value = enabled
                            },
                            onSetClosePlayerAtQueueEnd = { enabled ->
                                closeSaves += enabled
                                closePlayer.value = enabled
                            },
                        ),
                        onBack = {},
                    )
                }
            }
        }
    }

    @Test
    fun `trim silence follows the stored setting across window changes and saves each change once`() =
        checkSwitch("Trim silence", trimSaves) { trimSilence.value }

    @Test
    fun `close player at end of queue follows the stored setting across window changes and saves each change once`() =
        checkSwitch("Close player at end of queue", closeSaves) { closePlayer.value }

    private fun checkSwitch(title: String, saves: List<Boolean>, stored: () -> Boolean) {
        render()
        for (step in listOf(TABLET, SHORT_WIDE, COMPACT)) {
            layout.value = step
            compose.waitForIdle()
            compose.onNodeWithText(title).performScrollTo()
        }

        compose.onNodeWithText(title).performClick()
        compose.waitForIdle()
        assertEquals(listOf(true), saves)

        for (step in listOf(TABLET, COMPACT, SHORT_WIDE, TABLET)) {
            layout.value = step
            compose.waitForIdle()
            compose.onNodeWithText(title).performScrollTo()
        }
        assertEquals("a window change saves nothing", listOf(true), saves)
        assertEquals(true, stored())
        assertEquals("only this switch saved", 1, trimSaves.size + closeSaves.size)

        compose.onNodeWithText(title).performClick()
        compose.waitForIdle()
        assertEquals(listOf(true, false), saves)
    }

    private companion object {
        val COMPACT = BoxloreWindowLayout(599f, 780f)
        val TABLET = BoxloreWindowLayout(1_000f, 780f)
        val SHORT_WIDE = BoxloreWindowLayout(1_000f, 479f)
    }
}
