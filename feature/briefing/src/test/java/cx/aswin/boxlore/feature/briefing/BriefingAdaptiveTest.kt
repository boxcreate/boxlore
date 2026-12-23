package cx.aswin.boxlore.feature.briefing

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import cx.aswin.boxlore.core.analytics.AnalyticsHelper
import cx.aswin.boxlore.core.designsystem.layout.BoxloreLayoutBounds
import cx.aswin.boxlore.core.designsystem.layout.BoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxlorePaneBounds
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import cx.aswin.boxlore.core.model.Briefing
import cx.aswin.boxlore.core.model.BriefingSource
import cx.aswin.boxlore.core.model.Chapter
import cx.aswin.boxlore.core.testing.BoxloreTestWindows
import cx.aswin.boxlore.core.testing.SystemInsets
import cx.aswin.boxlore.core.testing.applyFakeSystemInsets
import cx.aswin.boxlore.core.testing.walkWindows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The Brief across window sizes, postures, side insets and states, with the same live state owner. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1700dp-h1400dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BriefingAdaptiveTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val window: MutableState<BoxloreWindowLayout> = mutableStateOf(BoxloreTestWindows.PHONE)
    private val pane: MutableState<BoxloreLayoutBounds?> = mutableStateOf(null)
    private val state: MutableState<BriefingUiState> = mutableStateOf(edition())
    private val direction = mutableStateOf(LayoutDirection.Ltr)
    private val fontScale = mutableStateOf(1f)
    private val regions = mutableListOf<String>()
    private val defaults = mutableListOf<String>()
    private var backs = 0

    private fun render(bottomContentPadding: Dp = 0.dp) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalBoxloreWindowLayout provides window.value,
                LocalBoxlorePaneBounds provides pane.value,
                LocalLayoutDirection provides direction.value,
                LocalDensity provides Density(density.density, fontScale.value),
            ) {
                BoxLoreTheme(dynamicColor = false) {
                    Box(Modifier.requiredSize(window.value.widthDp.dp, window.value.heightDp.dp)) {
                        BriefingScreen(
                            uiState = state.value,
                            onBackClick = { backs++ },
                            onRegionSelect = { regions += it },
                            onPlayClick = { _, _ -> },
                            onSeekTo = {},
                            onEpisodeClick = {},
                            onFeedbackClick = {},
                            bottomContentPadding = bottomContentPadding,
                            defaultEdition = "global",
                            onDefaultEditionSelect = { defaults += it },
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    @Test fun `the error page scrolls Try again above the mini player in short windows and retries once`() {
        state.value = BriefingUiState.Error(LONG_ERROR, "in")
        render(bottomContentPadding = 160.dp)
        compose.walkWindows(window, BoxloreTestWindows.PHONE_LAND, BoxloreTestWindows.SPLIT_HALF, BoxloreTestWindows.COVER_443, BoxloreTestWindows.PHONE) { size ->
            scrollToEnd(compose.onNode(hasScrollAction() and hasAnyAncestor(hasTestTag("briefingError"))))
            val retry = compose.onNodeWithText("Try again").bounds()
            assertTrue("$size: Try again ends at ${retry.bottom}", retry.bottom <= size.heightDp - 160f)
            assertTrue("$size: still the error page", state.value is BriefingUiState.Error)
        }
        compose.onNodeWithText("Try again").performClick()
        assertEquals(listOf("in"), regions)
    }

    @Test fun `on a sideways phone everything clears the cutout and side buttons`() {
        render()
        WindowCompat.setDecorFitsSystemWindows(compose.activity.window, false)
        for (size in listOf(BoxloreTestWindows.PHONE_LAND, BoxloreTestWindows.COVER_LAND)) {
            window.value = size
            compose.runOnUiThread { applyFakeSystemInsets(compose.activity, SystemInsets.SIDEWAYS_3_BUTTON) }
            compose.waitForIdle()
            val frame = compose.onNodeWithTag("briefing_reading_frame").bounds()
            val back = compose.onNodeWithTag("briefingBack").bounds()
            val logo = compose.onNodeWithContentDescription("The boxlore brief", useUnmergedTree = true).bounds()
            assertTrue("$size: Back starts at ${back.left - frame.left}", back.left - frame.left >= 32f)
            assertTrue("$size: the logo starts at ${logo.left - frame.left}", logo.left - frame.left >= 32f)
            assertTrue("$size: the stories end ${frame.right - compose.onNodeWithTag(BRIEFING_STORY_LINE_TAG).bounds().right} from the end", frame.right - compose.onNodeWithTag(BRIEFING_STORY_LINE_TAG).bounds().right >= 48f)
        }
    }

    @Test fun `Back and the edition sit at the start above the logo, Preferences at the end, all 48dp and calling once`() {
        render()
        for (layout in LayoutDirection.entries) {
            direction.value = layout
            compose.waitForIdle()
            val back = compose.onNodeWithTag("briefingBack").bounds()
            val preferences = compose.onNodeWithContentDescription("Brief preferences").bounds()
            val logo = compose.onNodeWithContentDescription("The boxlore brief", useUnmergedTree = true).bounds()
            assertEquals(48f, back.width, 0.5f)
            assertEquals(48f, preferences.width, 0.5f)
            assertTrue("$layout: Back stands clear of the logo", back.bottom <= logo.top)
            val inReadingOrder = listOf(back, editionButton().bounds(), preferences).let { if (layout == LayoutDirection.Ltr) it else it.reversed() }
            assertTrue("$layout: Back, the edition, Preferences", inReadingOrder.zipWithNext().all { (first, second) -> first.right < second.left })
            assertEquals(48f, editionButton().bounds().height, 0.5f)
        }
        compose.onNodeWithTag("briefingBack").performClick()
        assertEquals(1, backs)
    }

    @Test fun `the page keeps its place turning a phone sideways and back`() {
        render()
        val article = compose.onNodeWithTag("briefingArticle")
        article.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 120f) }
        compose.waitForIdle()
        assertEquals(120f, article.scroll(), 1f)
        window.value = BoxloreTestWindows.PHONE_LAND
        compose.waitForIdle()
        assertTrue(state.value is BriefingUiState.Success)
        window.value = BoxloreTestWindows.PHONE
        compose.waitForIdle()
        assertEquals("Above the stories the page comes back where it was", 120f, compose.onNodeWithTag("briefingArticle").scroll(), 1f)
    }

    @Test fun `in short panes the head is smaller, so the headline and Listen show on the first screen`() {
        render()
        val upright = compose.onNodeWithTag("briefingPageCover").bounds().height
        window.value = BoxloreTestWindows.PHONE_LAND
        compose.waitForIdle()
        assertTrue(compose.onNodeWithTag("briefingPageCover").bounds().height < upright)
        assertTrue("Listen starts below the first screen", compose.onNodeWithText("Listen to the Brief").bounds().bottom <= window.value.heightDp)
        // A tabletop fold's lower half is short though the window isn't.
        window.value = BoxloreTestWindows.FOLD_TABLETOP
        pane.value = BoxloreLayoutBounds(0f, 336f, 932f, 650f)
        compose.waitForIdle()
        assertTrue(compose.onNodeWithTag("briefingPageCover").bounds().height < upright)
    }

    @Test fun `loading scrolls in both panes of a very short window`() {
        state.value = BriefingUiState.Loading("global")
        window.value = BoxloreWindowLayout(700f, 260f)
        render()
        val panes = compose.onAllNodes(hasScrollAction() and hasAnyAncestor(hasTestTag("briefingLoading"))).fetchSemanticsNodes()
        assertEquals(2, panes.size)
        panes.forEach { pane -> assertTrue("Loading should scroll in a short window", pane.config[SemanticsProperties.VerticalScrollAxisRange].maxValue() > 0f) }
    }

    @Test fun `Brief preferences is one choice list that stays open through fold and width changes`() {
        render()
        compose.onNodeWithContentDescription("Brief preferences").performClick()
        compose.waitForIdle()
        val rows = compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
        assertEquals(5, rows.fetchSemanticsNodes().size)
        rows.fetchSemanticsNodes().forEach { node -> assertTrue(node.config.contains(SemanticsProperties.Selected)) }
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup)).assertExists()
        compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton) and hasText("Global")).assertIsSelected()
        compose.walkWindows(window, BoxloreTestWindows.FOLD_TABLETOP, BoxloreTestWindows.PHONE, BoxloreTestWindows.W839, BoxloreTestWindows.W841, BoxloreTestWindows.W839) { size ->
            compose.onNodeWithText("Default Brief region").assertExists()
            assertTrue("$size: the default changed", defaults.isEmpty())
        }
        compose.onNodeWithText("India").performScrollTo().performClick()
        assertEquals(listOf("in"), defaults)
    }

    @Test fun `the edition menu stays open through window and loading changes, then chooses once`() {
        val events = mutableListOf<Pair<String, Map<String, Any>>>()
        val restore = AnalyticsHelper.installRecordingSink(events)
        try {
            render()
            editionButton().performClick()
            val india = hasText("India") and hasClickAction()
            compose.walkWindows(window, BoxloreTestWindows.PHONE_LAND, BoxloreTestWindows.W839, BoxloreTestWindows.W841, BoxloreTestWindows.FOLD_TABLETOP, BoxloreTestWindows.PHONE) { size ->
                for (next in listOf(BriefingUiState.Loading("global"), BriefingUiState.Error(LONG_ERROR, "global"), edition())) {
                    state.value = next
                    compose.waitForIdle()
                    compose.onNode(india).assertExists("$size: the menu closed on $next")
                }
            }
            assertTrue("Nothing is chosen by a change around the menu", regions.isEmpty())
            compose.onNode(india).performClick()
            assertEquals(listOf("in"), regions)
            assertEquals(1, events.count { (_, properties) -> properties["action"] == "region_changed" })
            // After a failed edition the menu is another way to try again.
            state.value = BriefingUiState.Error(LONG_ERROR, "global")
            compose.waitForIdle()
            editionButton().performClick()
            compose.onNode(india).performClick()
            assertEquals(listOf("in", "in"), regions)
            assertEquals(1, events.count { (_, properties) -> properties["action"] == "region_changed" })
        } finally {
            restore()
        }
    }

    @Test fun `with many sources the sources title stays while the list scrolls to the last one`() {
        state.value = edition().let { it.copy(briefing = it.briefing.copy(sources = (1..12).map { n -> BriefingSource("Source story $n", "https://site$n.example.invalid/a") })) }
        window.value = BoxloreTestWindows.PHONE_LAND
        render()
        compose.onNodeWithContentDescription("Sources").performClick()
        compose.waitForIdle()
        compose.onNode(hasScrollToIndexAction() and hasAnyDescendant(hasText("Source story 1"))).performScrollToIndex(11)
        val last = compose.onNodeWithText("Source story 12").assertExists().bounds()
        val title = compose.onNode(hasText("Sources") and !hasClickAction()).assertIsDisplayed().bounds()
        assertTrue("The title stays above the list", title.bottom <= last.top)
    }

    @Test fun `Listen spans the row with no sources`() {
        render()
        val row = compose.onNodeWithContentDescription("Sources").bounds()
        assertTrue(compose.onNodeWithTag("briefingListen").bounds().right < row.left)
        state.value = edition().let { it.copy(briefing = it.briefing.copy(sources = emptyList())) }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Sources").assertDoesNotExist()
        assertEquals("Listen reaches where Sources ended", row.right, compose.onNodeWithTag("briefingListen").bounds().right, 1f)
    }

    @Test fun `the picture reaches a phone's edges, and is framed with its buttons inside on wider and short windows`() {
        render()
        compose.walkWindows(window, BoxloreTestWindows.PHONE, BoxloreTestWindows.PHONE_SMALL, BoxloreTestWindows.TABLET_PORTRAIT, BoxloreTestWindows.PHONE_LAND, BoxloreTestWindows.PHONE) { size ->
            val page = compose.onNodeWithTag("briefing_reading_frame").bounds()
            val cover = compose.onNodeWithTag("briefingPageCover").bounds()
            val phone = size.widthDp < 600f
            assertEquals("$size: from the page's edge", phone, cover.left == page.left && cover.top == page.top)
            listOf(compose.onNodeWithTag("briefingBack"), editionButton(), compose.onNodeWithContentDescription("Brief preferences")).map { it.bounds() }.forEach { button ->
                assertTrue("$size: $button stands on $cover", button.left > cover.left && button.right < cover.right && button.top > cover.top && button.bottom < cover.bottom)
            }
        }
    }

    @Test fun `text scrolls under a band, never under bare buttons`() {
        render()
        compose.onNodeWithTag(BRIEFING_TOP_BAND_TAG).assertDoesNotExist()
        scrollToEnd(compose.onNodeWithTag("briefingArticle"))
        val band = compose.onNodeWithTag(BRIEFING_TOP_BAND_TAG).bounds()
        assertTrue(compose.onNodeWithTag("briefingBack").bounds().bottom <= band.bottom)
        assertTrue(compose.onNodeWithContentDescription("Brief preferences").bounds().bottom <= band.bottom)
        assertTrue("The edition can still be changed", editionButton().bounds().bottom <= band.bottom)
    }

    @Test fun `opening a story further down closes the open one and keeps its title clear of the buttons`() {
        state.value = edition().let { it.copy(briefing = it.briefing.copy(script = (1..6).joinToString("\n\n") { n -> "Story $n. " + "A long report that fills many lines of the page. ".repeat(30) })) }
        render()
        val second = compose.onNode(hasTestTag(BRIEFING_STORY_TAG) and hasText("Story title 2"))
        second.performScrollTo().performClick()
        compose.waitForIdle()
        assertTrue("The title ends up at ${second.bounds().top}", second.bounds().top >= compose.onNodeWithTag("briefingBack").bounds().bottom)
        second.assertIsDisplayed()
        assertEquals(1, compose.onAllNodes(hasTestTag(STORY_PLAY_BUTTON_TAG)).fetchSemanticsNodes().size)
        compose.onNodeWithTag(STORY_PLAY_BUTTON_TAG).assertContentDescriptionEquals("Play story: Story title 2")
        // TalkBack hears where the story stands and that it can be closed.
        val config = second.fetchSemanticsNode().config
        assertEquals("Story 2 of 6", config[SemanticsProperties.StateDescription])
        assertTrue(config.contains(SemanticsActions.Collapse))
    }

    @Test fun `TalkBack names the seek bar and says where playback is`() {
        state.value = edition().copy(currentPosition = 60_000)
        render()
        val seek = compose.onNodeWithTag("briefingSeekbar")
        assertEquals("Playback position", seek.fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single())
        assertEquals("1:00 of 8:00", seek.fetchSemanticsNode().config[SemanticsProperties.StateDescription])
        state.value = edition().copy(currentPosition = 120_000)
        compose.waitForIdle()
        assertEquals("2:00 of 8:00", compose.onNodeWithTag("briefingSeekbar").fetchSemanticsNode().config[SemanticsProperties.StateDescription])
    }

    @Test fun `every edition's name fits between the buttons on a small phone, also with large text`() {
        window.value = BoxloreTestWindows.PHONE_SMALL
        render()
        for (scale in listOf(1f, 1.5f)) {
            fontScale.value = scale
            for (region in listOf("global", "us", "gb", "in")) {
                state.value = edition().copy(selectedRegion = region)
                compose.waitForIdle()
                val name = mapOf("global" to "Global", "us" to "US", "gb" to "UK", "in" to "India").getValue(region)
                val layouts = mutableListOf<TextLayoutResult>()
                compose.onAllNodesWithText(name, useUnmergedTree = true).onFirst().fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
                assertTrue("$name is cut at $scale", !layouts.single().hasVisualOverflow && !layouts.single().isLineEllipsized(0))
            }
        }
    }

    private fun editionButton() = compose.onNode(hasContentDescription("Choose Brief edition") and hasClickAction())

    private fun scrollToEnd(node: SemanticsNodeInteraction) {
        node.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 5_000f) }
        compose.waitForIdle()
    }

    private fun SemanticsNodeInteraction.bounds(): Rect = fetchSemanticsNode().boundsInRoot

    private fun SemanticsNodeInteraction.scroll(): Float = fetchSemanticsNode().config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.value?.invoke() ?: 0f

    private companion object {
        const val LONG_ERROR = "Couldn’t load this edition. Check your connection and try again. If it keeps happening, choose another edition below."

        fun edition() = BriefingUiState.Success(
            briefing = Briefing(
                date = "2026-10-30",
                region = "global",
                title = "Energy markets, digital policy and the week ahead",
                script = (1..6).joinToString("\n\n") { "Story $it’s reporting in full, with enough words to fill a few lines of the card." },
                audioUrl = "https://example.invalid/audio",
                coverUrl = "",
                sources = (1..4).map { BriefingSource("Original reporting $it", "https://example$it.invalid/story") },
            ),
            selectedRegion = "global",
            duration = 480_000,
            chapters = (0 until 6).map { Chapter(it * 75.0, "Story title ${it + 1}") },
        )
    }
}
