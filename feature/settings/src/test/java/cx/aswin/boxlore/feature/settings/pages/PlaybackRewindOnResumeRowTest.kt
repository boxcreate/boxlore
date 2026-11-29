package cx.aswin.boxlore.feature.settings.pages

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import cx.aswin.boxlore.core.designsystem.layout.BoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import cx.aswin.boxlore.core.model.text.LocaleFormats
import cx.aswin.boxlore.feature.settings.R
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Settings › Playback › Rewind on resume shows the stored length (Off at zero) and saves the picked
 * length in milliseconds once, while the window crosses the 600dp width and 480dp height gates. The
 * picks are accessibility adjustments, which end before the row recomposes: every duration slider
 * on the page must save the new length, not the one it showed.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h780dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlaybackRewindOnResumeRowTest {
    @get:Rule val compose = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val stored = mutableLongStateOf(30_000L)
    private val layout = mutableStateOf(COMPACT)
    private val saves = mutableListOf<Long>()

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
                            rewindOnResumeMs = stored.longValue,
                        ),
                        actions = PlaybackActions({}, {}, {}, {}, {}, {}, {}, {}, onSetRewindOnResumeMs = { valueMs ->
                            saves += valueMs
                            stored.longValue = valueMs
                        }),
                        onBack = {},
                    )
                }
            }
        }
    }

    @Test
    fun `rewind on resume shows the stored length, saves the picked one in milliseconds and keeps it across window changes`() {
        render()
        assertEquals(upTo(30), sliderLabel())

        slider().performSemanticsAction(SemanticsActions.SetProgress) { it(60f) }
        compose.waitForIdle()
        assertEquals(listOf(60_000L), saves)
        assertEquals(upTo(60), sliderLabel())

        for (step in listOf(TABLET, SHORT_WIDE, COMPACT, TABLET)) {
            layout.value = step
            compose.waitForIdle()
            assertEquals(upTo(60), sliderLabel())
        }
        assertEquals("a window change saves nothing", listOf(60_000L), saves)

        slider().performSemanticsAction(SemanticsActions.SetProgress) { it(0f) }
        compose.waitForIdle()
        assertEquals(listOf(60_000L, 0L), saves)
        assertEquals(context.getString(R.string.settings_duration_off), sliderLabel())
    }

    private fun slider() = compose.onNodeWithContentDescription(context.getString(R.string.settings_playback_rewind_on_resume), substring = true).performScrollTo()

    /** The value half of the slider's spoken label, after "Rewind on resume, ". */
    private fun sliderLabel(): String =
        slider().fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single()
            .removePrefix(context.getString(R.string.settings_playback_rewind_on_resume) + ", ")

    private fun upTo(seconds: Long) = context.getString(
        R.string.settings_playback_rewind_on_resume_value,
        LocaleFormats.duration(seconds, Locale.getDefault(), LocaleFormats.DurationWidth.SHORT),
    )

    private companion object {
        val COMPACT = BoxloreWindowLayout(599f, 780f)
        val TABLET = BoxloreWindowLayout(1_000f, 780f)
        val SHORT_WIDE = BoxloreWindowLayout(1_000f, 479f)
    }
}
