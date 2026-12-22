package cx.aswin.boxlore.feature.briefing

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import cx.aswin.boxlore.core.model.Briefing
import cx.aswin.boxlore.core.model.BriefingSource
import cx.aswin.boxlore.core.model.Chapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w400dp-h2200dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BriefingScreenTest {
    @get:Rule val compose = createComposeRule()
    private val playback = mutableListOf<Long?>()
    private val seeks = mutableListOf<Long>()
    private var pauses = 0
    private var region = ""
    private var defaultRegion = ""
    private lateinit var view: View
    private val pageVisible = mutableStateOf(true)
    private val darkTheme = mutableStateOf(false)
    private val briefing = Briefing(
        date = "2026-10-11",
        region = "global",
        title = "Energy markets, digital policy and the week ahead",
        script = "The first story’s reporting in full.\n\nThe second story’s reporting in full.",
        audioUrl = "https://example.invalid/audio",
        coverUrl = "",
        sources = listOf(BriefingSource("Original reporting", "https://example.invalid/story")),
    )

    private fun render(state: BriefingUiState, large: Boolean = false, dark: Boolean = large, phone: Boolean = false) {
        compose.setContent {
            view = LocalView.current
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, if (large) 2f else 1f),
                LocalLayoutDirection provides if (large) LayoutDirection.Rtl else LayoutDirection.Ltr,
            ) {
                BoxLoreTheme(darkTheme = dark || darkTheme.value, dynamicColor = false) {
                    Box(Modifier.width(320.dp).then(if (phone) Modifier.height(720.dp) else Modifier).testTag("briefingViewport")) {
                        if (pageVisible.value) {
                            BriefingScreen(
                                uiState = state,
                                onBackClick = {},
                                onRegionSelect = { region = it },
                                onPlayClick = { _, position -> playback.add(position) },
                                onSeekTo = { seeks.add(it) },
                                onEpisodeClick = {},
                                onFeedbackClick = {},
                                defaultEdition = "global",
                                onDefaultEditionSelect = { defaultRegion = it },
                                onPauseClick = { pauses++ },
                            )
                        }
                    }
                }
            }
        }
    }

    @Test
    fun `the page is one colour in both themes, with its head clear of the buttons`() {
        render(sampleEdition(), phone = true)
        val background = pageColor()
        assertFalse(statusIconsAreDark())
        compose.runOnIdle { darkTheme.value = true }
        assertEquals(background, pageColor())
        assertFalse(statusIconsAreDark())
        compose.onNodeWithTag("briefingArticle").performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 450f) }
        assertFalse("Also once the cover has scrolled away", statusIconsAreDark())
    }

    private fun sampleEdition() = BriefingUiState.Success(
        briefing,
        "global",
        duration = 180_000,
        chapters = listOf(Chapter(0.0, "Energy markets"), Chapter(60.0, "Digital policy")),
    )

    @Test
    fun `the seek bar is easy to grab, says the time left once, and seeks`() {
        render(sampleEdition().copy(currentPosition = 60_000, isPlaying = true))
        val seekbar = compose.onNodeWithTag("briefingSeekbar")
        seekbar.assertIsDisplayed().assertTouchHeightIsEqualTo(48.dp)
        val bounds = seekbar.getUnclippedBoundsInRoot()
        val remaining = compose.onNodeWithText("2 min left").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(remaining.left >= bounds.right)
        seekbar.performSemanticsAction(SemanticsActions.SetProgress) { it(0.5f) }
        assertEquals(listOf(90_000L), seeks)
        assertTrue(playback.isEmpty())
    }

    @Test
    fun `seek bar follows playback in place and seeks from the new position`() {
        val state = mutableStateOf<BriefingUiState>(sampleEdition().copy(currentPosition = 30_000, isPlaying = true))
        compose.setContent {
            BoxLoreTheme(dynamicColor = false) {
                Box(Modifier.width(320.dp)) {
                    BriefingScreen(
                        uiState = state.value,
                        onBackClick = {},
                        onRegionSelect = {},
                        onPlayClick = { _, position -> playback.add(position) },
                        onSeekTo = { seeks.add(it) },
                        onEpisodeClick = {},
                        onFeedbackClick = {},
                        defaultEdition = "global",
                        onDefaultEditionSelect = {},
                    )
                }
            }
        }
        val seekbar = compose.onNodeWithTag("briefingSeekbar")
        val node = seekbar.fetchSemanticsNode().id
        assertEquals(30_000f / 180_000f, seekbar.progress(), 0.001f)

        compose.runOnIdle { state.value = (state.value as BriefingUiState.Success).copy(currentPosition = 120_000) }
        assertEquals(120_000f / 180_000f, seekbar.progress(), 0.001f)
        assertEquals(node, seekbar.fetchSemanticsNode().id)

        seekbar.performSemanticsAction(SemanticsActions.SetProgress) { it(0.25f) }
        assertEquals(listOf(45_000L), seeks)
    }

    private fun SemanticsNodeInteraction.progress(): Float = fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current

    @Test
    fun `seeking works with enlarged RTL controls`() {
        render(sampleEdition(), large = true)
        compose.onNodeWithTag("briefingSeekbar").performScrollTo()
            .performSemanticsAction(SemanticsActions.SetProgress) { it(0.75f) }
        assertEquals(listOf(135_000L), seeks)
    }

    @Test
    fun `unknown duration has no seek control`() {
        render(sampleEdition().copy(duration = 0))
        compose.onNodeWithTag("briefingSeekbar").assertDoesNotExist()
    }

    @Test
    fun `leaving the page restores the light theme status icons`() {
        render(sampleEdition(), phone = true)
        assertFalse(statusIconsAreDark())
        compose.runOnIdle { pageVisible.value = false }
        assertTrue(statusIconsAreDark())
    }

    private fun statusIconsAreDark(): Boolean = compose.runOnIdle {
        WindowCompat.getInsetsController((view.context as Activity).window, view).isAppearanceLightStatusBars
    }

    /** The page's colour, read off the screen beside the logo. */
    private fun pageColor(): Int {
        val logo = compose.onNodeWithContentDescription("The boxlore brief", useUnmergedTree = true).getUnclippedBoundsInRoot()
        return compose.runOnIdle {
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            bitmap.getPixel(logo.left.value.toInt() + 4, logo.top.value.toInt() - 4).also { bitmap.recycle() }
        }
    }

    @Test
    fun `stories still loading never say story text is unavailable`() {
        val state = mutableStateOf<BriefingUiState>(BriefingUiState.Success(briefing, "global", duration = 180_000, chaptersLoading = true))
        compose.setContent {
            BoxLoreTheme(dynamicColor = false) {
                Box(Modifier.width(320.dp)) { BriefingScreen(state.value, {}, {}, { _, _ -> }, {}, {}, {}) }
            }
        }
        compose.onNodeWithContentDescription("Loading stories…").performScrollTo().assertIsDisplayed()
        compose.onAllNodesWithText(UNAVAILABLE_STORIES, substring = true).assertCountEquals(0)

        compose.runOnIdle { state.value = BriefingUiState.Success(briefing, "global", duration = 180_000) }
        compose.onNodeWithText(UNAVAILABLE_STORIES, substring = true).performScrollTo().assertIsDisplayed()
        compose.onAllNodesWithContentDescription("Loading stories…").assertCountEquals(0)
    }

    @Test
    fun `Listen, stories and sources each do their own thing`() {
        render(sampleEdition())
        compose.onNodeWithText("Listen to the Brief").performClick()
        assertEquals(listOf<Long?>(null), playback)

        // Another story opens without playing; its own button plays it from its start.
        compose.onNode(hasTestTag(BRIEFING_STORY_TAG) and hasText("Digital policy")).performScrollTo().performClick()
        assertEquals(listOf<Long?>(null), playback)
        compose.onNodeWithText("The second story’s reporting in full.").assertExists()
        compose.onNodeWithText("The first story’s reporting in full.").assertDoesNotExist()
        compose.onNodeWithContentDescription("Play story: Digital policy").performScrollTo().performClick()
        assertEquals(listOf(null, 60_000L), playback)

        // It answers at once, before the player does, and pauses.
        compose.onNodeWithContentDescription("Pause story: Digital policy").performClick()
        assertEquals(1, pauses)

        compose.onNodeWithContentDescription("Sources").performScrollTo().performClick()
        compose.onAllNodesWithText("Original reporting").onLast().assertIsDisplayed()
        compose.onNodeWithText("example.invalid").assertIsDisplayed()
    }

    @Test
    fun `Previous and Next move by story, and a finished Brief starts over`() {
        val state = mutableStateOf<BriefingUiState>(sampleEdition().copy(currentPosition = 70_000, isPlaying = true))
        compose.setContent {
            BoxLoreTheme(dynamicColor = false) {
                Box(Modifier.width(380.dp)) { BriefingScreen(state.value, {}, {}, { _, position -> playback.add(position) }, {}, {}, {}) }
            }
        }
        compose.onNodeWithContentDescription("Next story").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Previous story").performClick()
        assertEquals(listOf<Long?>(0L), playback)
        compose.runOnIdle { state.value = sampleEdition().copy(currentPosition = 180_000) }
        compose.mainClock.advanceTimeBy(6_000)
        compose.onNodeWithText("Finished").assertIsDisplayed()
        compose.onNodeWithText("Listen to the Brief").performClick()
        assertEquals(listOf<Long?>(0L, 0L), playback)
    }

    @Test
    fun `successful edition remains usable in dark RTL with enlarged text`() {
        render(
            BriefingUiState.Success(
                briefing,
                "global",
                duration = 180_000,
                chapters = listOf(Chapter(0.0, "Energy markets")),
            ),
            large = true,
        )
        compose.onNodeWithContentDescription("The boxlore brief", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Listen to the Brief").performScrollTo().performClick()
        assertEquals(listOf<Long?>(null), playback)
        compose.onNodeWithContentDescription("Pause story: Energy markets").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("Brief preferences").assertIsDisplayed()
    }

    @Test
    fun `default edition and retry stay usable in dark RTL with enlarged text`() {
        render(BriefingUiState.Error("Couldn’t load this edition.", "global"), large = true)
        compose.onNodeWithText("Try again").assertIsDisplayed().performClick()
        assertEquals("global", region)
        compose.onNodeWithContentDescription("Brief preferences").performClick()
        compose.onNodeWithText("Default Brief region").assertIsDisplayed()
        compose.onNodeWithText("India").performScrollTo().performClick()
        assertEquals("in", defaultRegion)
        assertEquals("global", region)
        compose.onNodeWithText("Done").performScrollTo().assertIsDisplayed()
    }

    private companion object {
        const val UNAVAILABLE_STORIES = "Story text is unavailable"
    }
}
