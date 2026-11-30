package cx.aswin.boxlore.feature.home.components

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import cx.aswin.boxlore.core.playback.UnfinishedEpisode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The tidy-up's button pairs: side by side while both labels fit, stacked at full width with the
 * main action on top when they don't (a small phone's card), and back again as the space changes.
 * The card also fans one cover fewer when narrow, leaving its words room.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w800dp-h1200dp-mdpi", application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TidyUpButtonPairTest {
    @get:Rule val compose = createComposeRule()

    private val cardWidth = mutableStateOf(256.dp)
    private val episodes = List(4) { index ->
        UnfinishedEpisode("ep-$index", "show", "Episode $index", "Show", null, null, 60_000L, 600_000L, lastPlayedAt = 1_000L)
    }

    @Test
    fun `a narrow card fans two covers and stacks its buttons with Mark all played on top, a wide one fans three side by side`() {
        compose.setContent {
            BoxLoreTheme(darkTheme = false, dynamicColor = false) {
                Box(Modifier.width(cardWidth.value)) {
                    UnfinishedEpisodesCard(UnfinishedCardUi(episodes, 1_620_000L, onReview = {}, onMarkAll = {}, onHide = {}))
                }
            }
        }
        // A 320dp phone's card: two covers, stacked, the same width, Mark all played first.
        assertCovers(2)
        assertStacked()

        cardWidth.value = 420.dp
        compose.waitForIdle()
        assertCovers(3)
        val review = bounds(UNFINISHED_REVIEW_TAG)
        val markAll = bounds(UNFINISHED_MARK_ALL_TAG)
        assertEquals("side by side", review.top, markAll.top)
        assertTrue("Review first, then Mark all played", review.right <= markAll.left)

        cardWidth.value = 256.dp
        compose.waitForIdle()
        assertCovers(2)
        assertStacked()
    }

    @Test
    fun `two buttons share a row when both labels fit in it, each getting half of the spare width`() {
        assertTrue(TidyUpButtonLayout.fitsSideBySide(secondaryWidth = 100, primaryWidth = 192, width = 300, gap = 8))
        assertFalse(TidyUpButtonLayout.fitsSideBySide(secondaryWidth = 100, primaryWidth = 193, width = 300, gap = 8))
        assertEquals(120, TidyUpButtonLayout.secondaryShare(secondaryWidth = 100, primaryWidth = 152, width = 300, gap = 8))
    }

    private fun assertStacked() {
        val review = bounds(UNFINISHED_REVIEW_TAG)
        val markAll = bounds(UNFINISHED_MARK_ALL_TAG)
        assertTrue("Mark all played above Review", markAll.bottom <= review.top)
        assertEquals("full width each", (review.right - review.left).value, (markAll.right - markAll.left).value, 0.5f)
    }

    private fun assertCovers(count: Int) = compose.onAllNodesWithTag(UNFINISHED_COVER_TAG, useUnmergedTree = true).assertCountEquals(count)

    private fun bounds(tag: String): DpRect = compose.onNodeWithTag(tag).getUnclippedBoundsInRoot()
}
