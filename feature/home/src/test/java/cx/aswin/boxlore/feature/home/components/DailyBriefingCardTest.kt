package cx.aswin.boxlore.feature.home.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.analytics.AnalyticsHelper
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import cx.aswin.boxlore.core.model.Briefing
import cx.aswin.boxlore.core.model.Chapter
import cx.aswin.boxlore.core.model.EpisodeStatus
import cx.aswin.boxlore.feature.home.BriefPlace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w800dp-h2400dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DailyBriefingCardTest {
    @get:Rule val compose = createComposeRule()
    private val dark = mutableStateOf(false)
    private val large = mutableStateOf(false)
    private val rtl = mutableStateOf(false)
    private val fontScale = mutableStateOf<Float?>(null)
    private val cardWidth = mutableStateOf(364.dp)
    private val stories = mutableStateOf(chapters)
    private val playback = mutableStateOf(DailyBriefingPlayback())
    private val place = mutableStateOf<BriefPlace?>(null)
    private val played = mutableListOf<Long?>()
    private var paused = 0
    private var open = 0
    private var hide = 0
    private var hideAll = 0

    private fun render() {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, fontScale.value ?: if (large.value) 2f else 1f),
                LocalLayoutDirection provides if (large.value || rtl.value) LayoutDirection.Rtl else LayoutDirection.Ltr,
            ) {
                BoxLoreTheme(darkTheme = dark.value) {
                    Box(Modifier.width(cardWidth.value)) {
                        DailyBriefingCard(
                            briefing,
                            stories.value,
                            playback.value,
                            DailyBriefingActions(onPlay = { played += it }, onPause = { paused++ }, onPlayFrom = { played += it }, onOpen = { open++ }, onDismiss = { hide++ }, onDismissForever = { hideAll++ }),
                        )
                    }
                }
            }
        }
    }

    /** The player on the Brief at [positionMs]. */
    private fun playAt(positionMs: Long, playing: Boolean = true, status: EpisodeStatus = EpisodeStatus.IN_PROGRESS) {
        place.value = BriefPlace("brief", positionMs, 480_000)
        playback.value = DailyBriefingPlayback(isPlaying = playing, isCurrent = true, status = status, place = { place.value })
        compose.waitForIdle()
    }

    @Test fun `Listen, Open and the story list each do one thing`() {
        render()
        compose.onNodeWithText("Listen").performClick()
        assertEquals(listOf<Long?>(null), played)
        assertEquals(0, open)
        playAt(1_000, playing = false)
        compose.onNodeWithContentDescription("Open the Brief").performClick()
        assertEquals(1, open)
        assertEquals(chapters.map { it.title }.take(3), shownStories())
        compose.onNodeWithText("Show all 6 stories").performClick()
        assertEquals(chapters.map { it.title }, shownStories())
        compose.onNodeWithText("Show fewer stories").performClick()
        assertEquals(chapters.map { it.title }.take(3), shownStories())
        assertEquals(1, open)
    }

    @Test fun `a story plays from its start, and Previous and Next move by story`() {
        render()
        compose.onNodeWithText(chapters[1].title).performClick()
        assertEquals(listOf<Long?>(75_000L), played)
        playAt(160_000)
        compose.mainClock.advanceTimeBy(6_000)
        compose.onNodeWithContentDescription("Next story").performClick()
        compose.mainClock.advanceTimeBy(6_000)
        compose.onNodeWithContentDescription("Previous story").performClick()
        assertEquals(listOf<Long?>(75_000L, 225_000L, 75_000L), played)
        compose.onNodeWithText("Pause").performClick()
        assertEquals(1, paused)
        assertEquals("None of it opens the Brief", 0, open)
    }

    @Test fun `the three stories shown follow playback, with the length left`() {
        render()
        compose.onNodeWithText("7 min", substring = true).assertExists()
        playAt(230_000)
        assertEquals(chapters.map { it.title }.subList(2, 5), shownStories())
        compose.onNode(hasText(chapters[3].title) and SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Playing")).assertExists()
        compose.onNodeWithText("5 min left", substring = true).assertExists()
        place.value = BriefPlace("brief", 470_000, 480_000)
        compose.waitForIdle()
        assertEquals(chapters.map { it.title }.takeLast(3), shownStories())
        compose.onNodeWithContentDescription("Next story").assertIsNotEnabled()
    }

    @Test fun `a finished Brief starts over`() {
        playback.value = DailyBriefingPlayback(status = EpisodeStatus.COMPLETED, progress = 1f)
        render()
        assertEquals(chapters.map { it.title }.take(3), shownStories())
        compose.onNodeWithText("Listen").performClick()
        assertEquals(listOf<Long?>(0L), played)
    }

    @Test fun `the player's place says whether a Brief heard before is over`() {
        render()
        playAt(200_000, status = EpisodeStatus.COMPLETED)
        // Paused while it is played again: saved as finished until its new place is saved.
        playAt(200_000, playing = false, status = EpisodeStatus.COMPLETED)
        compose.onNodeWithText("Resume").performClick()
        assertEquals(listOf<Long?>(null), played)
        playAt(480_000, playing = false)
        compose.mainClock.advanceTimeBy(6_000)
        compose.onNodeWithText("Listen").performClick()
        assertEquals("Played to its end", listOf(null, 0L), played)
    }

    @Test fun `few or no stories leave out what they can't fill`() {
        stories.value = chapters.take(1)
        render()
        compose.onNodeWithText("1 story").assertIsDisplayed()
        stories.value = emptyList()
        compose.waitForIdle()
        compose.onNodeWithTag(HOME_BRIEF_STORIES_TAG, useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithText("Listen").assertIsDisplayed()
    }

    @Test fun `the card stays usable in dark RTL enlarged text and hiding is explicit`() {
        dark.value = true
        large.value = true
        cardWidth.value = 320.dp
        render()
        compose.onNodeWithContentDescription("The boxlore brief", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Listen").assertIsDisplayed().performClick()
        assertEquals(1, played.size)
        compose.onNodeWithContentDescription("Hide the Brief").performClick()
        compose.onNodeWithText("Hide today’s Brief?").assertIsDisplayed()
        assertEquals(0, hide)
        compose.onNodeWithText("Always hide the Brief").performClick()
        compose.onNodeWithText("Always hide the Brief?").assertIsDisplayed()
        compose.onNodeWithText("Always hide").performClick()
        assertEquals(1, hideAll)
        assertEquals(0, hide)
        assertEquals(0, open)
    }

    @Test fun `hide steps use full-width paired buttons that grow together and count each choice once`() {
        val events = mutableListOf<Pair<String, Map<String, Any>>>()
        val restore = AnalyticsHelper.installRecordingSink(events)
        try {
            fontScale.value = 1.3f
            render()
            compose.onNodeWithContentDescription("Hide the Brief").performClick()
            assertPairFillsCard("hide today")
            compose.onNodeWithTag("home_brief_always_hide", useUnmergedTree = true).performClick()
            assertPairFillsCard("always hide")
            compose.onNodeWithTag("home_brief_confirm_always_hide", useUnmergedTree = true).performClick()
            assertEquals(1, hideAll)
            val actions = events.mapNotNull { (_, properties) -> properties["action"] as? String }
            assertEquals(listOf("dismiss_initiated", "dismiss_forever_initiated", "dismissed_forever"), actions.filter { it.startsWith("dismiss") })
        } finally {
            restore()
        }
    }

    @Test fun `the cover stands beside the text once the card is wide, and the open list stays open`() {
        render()
        // The picture says which edition it is, also to TalkBack.
        compose.onNodeWithContentDescription("Global edition", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("Show all 6 stories").performClick()
        for (mirrored in listOf(false, true)) {
            rtl.value = mirrored
            for ((width, beside) in listOf(320.dp to false, 559.dp to false, 560.dp to true, 720.dp to true, 364.dp to false)) {
                cardWidth.value = width
                compose.waitForIdle()
                val case = "$width, right to left: $mirrored"
                val cover = compose.onNodeWithTag("home_brief_cover", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
                val headline = compose.onNodeWithText(briefing.title, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
                assertEquals("$case: the cover beside the headline", beside, headline.left >= cover.right)
                assertEquals("$case: the cover above the headline", !beside, headline.top >= cover.bottom)
                assertEquals("$case: the full list", 6, shownStories().size)
                val close = compose.onNodeWithTag("home_brief_hide", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
                assertTrue("$case: Hide is on the right", close.left > width.value / 2)
                assertTrue("$case: Hide stays off the picture's edge", if (beside) close.left > cover.right else close.right < cover.right && close.top > cover.top)
                assertTrue("$case: Hide stays off the headline", headline.right <= close.left || headline.top >= close.bottom)
            }
        }
    }

    @Test fun `a story the player hasn't started yet stays asked for when the card changes layout or is asked to hide`() {
        render()
        compose.onNodeWithText(chapters[1].title).performClick()
        val asked = hasText(chapters[1].title) and SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Playing")
        for (width in listOf(720.dp, 364.dp)) {
            cardWidth.value = width
            compose.waitForIdle()
            compose.onNode(asked).assertExists()
            compose.onNodeWithText("Pause").assertExists()
        }
        compose.onNodeWithContentDescription("Hide the Brief").performClick()
        compose.onNodeWithContentDescription("Cancel hiding the Brief").performClick()
        compose.onNode(asked).assertExists()
    }

    private fun assertPairFillsCard(step: String) {
        compose.waitForIdle()
        val pair = compose.onNodeWithTag("home_brief_confirm_pair", useUnmergedTree = true).fetchSemanticsNode()
        val buttons = pair.children
        assertEquals("$step: two buttons", 2, buttons.size)
        val (first, second) = buttons.map { it.boundsInRoot }
        assertEquals("$step: equal heights", first.height, second.height, 0.5f)
        assertTrue("$step: buttons at least 48dp", first.height >= 48f - 0.5f)
        assertEquals("$step: the pair spans the card", pair.boundsInRoot.width, second.right - first.left, 1f)
    }

    /** The stories on the card that can be reached, top to bottom. */
    private fun shownStories(): List<String> {
        compose.waitForIdle()
        return compose.onAllNodes(hasText("Story title", substring = true) and hasClickAction()).fetchSemanticsNodes()
            .sortedBy { it.boundsInRoot.top }
            .map { node -> node.config[SemanticsProperties.Text].first().text }
    }

    private companion object {
        val briefing = Briefing("2026-10-11", "global", "Energy, technology and the week ahead", "", "https://example.invalid/audio", "")
        val chapters = (0 until 6).map { Chapter(it * 75.0, "Story title ${it + 1}") }
    }
}
