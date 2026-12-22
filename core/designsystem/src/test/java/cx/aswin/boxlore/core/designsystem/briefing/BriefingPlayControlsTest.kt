package cx.aswin.boxlore.core.designsystem.briefing

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The Brief's connected buttons, from Listen through loading to playing and paused. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BriefingPlayControlsTest {
    @get:Rule val compose = createComposeRule()
    private val playing = mutableStateOf(false)
    private val buffering = mutableStateOf(false)
    private val hasNext = mutableStateOf(true)
    private val taps = mutableListOf<String>()

    @Test fun `the gaps stay the same all the way from Listen to playing`() {
        for (end in BriefingControlsEnd.entries) {
            for (step in 0..50) {
                // The spring runs a little past its end.
                val opened = step / 50f * 1.02f
                val edges = briefingControlEdges(364f, 64f, 3f, opened, end)
                val shown = edges.filter { (left, right) -> right - left > 0.5f }
                shown.zipWithNext { before, after ->
                    val gap = after.first - before.second
                    assertTrue("$end at $opened: a gap of $gap", gap in 0f..3.1f)
                }
                assertEquals("$end at $opened: the row's end", 364f, edges.last { it.second > it.first }.second, 0.5f)
                assertTrue(edges.all { (left, right) -> right >= left - 0.5f })
            }
        }
        val atRest = briefingControlEdges(364f, 64f, 3f, 0f, BriefingControlsEnd.Open)
        assertEquals("Listen and Open share the row", atRest[1].second - atRest[1].first, atRest[3].second - atRest[3].first, 0.5f)
    }

    @Test fun `Listen turns to Pause at once and never shows Resume while the player loads`() {
        render()
        compose.onNodeWithContentDescription("Next story").assertDoesNotExist()
        compose.onNodeWithTag(BRIEFING_PLAY_BUTTON_TAG).performClick()
        assertShows("Pause")
        // The player loads, reports "not playing" while it does, then plays.
        buffering.value = true
        assertShows("Pause")
        compose.mainClock.advanceTimeBy(7_000)
        assertShows("Pause")
        playing.value = true
        buffering.value = false
        assertShows("Pause")
        // Pausing changes the word, and Previous and Next stay.
        compose.onNodeWithTag(BRIEFING_PLAY_BUTTON_TAG).performClick()
        assertShows("Resume")
        playing.value = false
        assertShows("Resume")
        compose.onNodeWithContentDescription("Previous story").performClick()
        compose.onNodeWithContentDescription("Next story").performClick()
        compose.onNodeWithContentDescription("Open the Brief").performClick()
        assertEquals(listOf("play", "pause", "previous", "next", "open"), taps)
        hasNext.value = false
        compose.onNodeWithContentDescription("Next story").assertIsNotEnabled()
    }

    @Test fun `a Brief that never starts goes back to Listen`() {
        render()
        compose.onNodeWithTag(BRIEFING_PLAY_BUTTON_TAG).performClick()
        assertShows("Pause")
        compose.mainClock.advanceTimeBy(6_000)
        assertShows("Listen")
    }

    @Test fun `each tap waits for the player in full`() {
        render()
        val button = compose.onNodeWithTag(BRIEFING_PLAY_BUTTON_TAG)
        button.performClick()
        compose.mainClock.advanceTimeBy(3_000)
        button.performClick()
        button.performClick()
        assertShows("Pause")
        // Past the first tap's wait, inside the last one's.
        compose.mainClock.advanceTimeBy(3_000)
        assertShows("Pause")
        compose.mainClock.advanceTimeBy(3_000)
        assertShows("Listen")
    }

    @Test fun `a story asked for stays current until the player reaches it`() {
        val playerMs = mutableStateOf(59_200L)
        lateinit var intent: BriefingPlayIntent
        compose.setContent { intent = rememberBriefingPlayIntent("today", true, false) { playerMs.value } }
        compose.runOnIdle { intent.play(60_000) }
        compose.mainClock.advanceTimeBy(1_000)
        // A second before the story is still the story before it.
        assertEquals(60_000L, compose.runOnIdle { intent.placeMs(playerMs.value) })
        playerMs.value = 60_400
        compose.waitForIdle()
        assertEquals(60_400L, compose.runOnIdle { intent.placeMs(playerMs.value) })
    }

    private fun assertShows(word: String) {
        compose.waitForIdle()
        for (other in listOf("Listen", "Pause", "Resume")) {
            assertEquals("$other while $word shows", if (other == word) 1 else 0, compose.onAllNodesWithText(other, useUnmergedTree = true).fetchSemanticsNodes().size)
        }
    }

    private fun render() {
        compose.setContent {
            val intent = rememberBriefingPlayIntent("today", playing.value, buffering.value) { 0 }
            BoxLoreTheme(dynamicColor = false) {
                Box(Modifier.width(364.dp)) {
                    BriefingPlayControls(
                        BriefingControlsState(intent.showsPlaying || intent.hasPlayed, intent.showsPlaying, buffering.value, hasNext.value, BriefingControlsEnd.Open),
                        BriefingControlsLook("Listen", "Pause", "Resume"),
                        BriefingControlsActions(
                            onPlayPause = {
                                taps += if (intent.showsPlaying) "pause" else "play"
                                if (intent.showsPlaying) intent.pause() else intent.play()
                            },
                            onPrevious = { taps += "previous" },
                            onNext = { taps += "next" },
                            onEnd = { taps += "open" },
                        ),
                    )
                }
            }
        }
        compose.onNodeWithText("Listen", useUnmergedTree = true).assertExists()
    }
}
