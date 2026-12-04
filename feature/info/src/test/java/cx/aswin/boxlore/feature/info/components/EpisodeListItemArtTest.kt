package cx.aswin.boxlore.feature.info.components

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.core.testing.PhoneGoldenConfiguration
import cx.aswin.boxlore.core.testing.PhoneGoldenRule
import cx.aswin.boxlore.core.testing.TestFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The picture on a show page's episode card lines up with the words beside it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EpisodeListItemArtTest {
    @get:Rule val fixture = PhoneGoldenRule(PhoneGoldenConfiguration(1_280, 915, false))
    private val cardWidth = mutableFloatStateOf(PHONE_CARD_WIDTH)

    @Test
    fun `beside a two-line title and notes the picture sits in their middle, beside short words at their top`() {
        // Reported: under a two-line title and two lines of notes the picture hung at the top of the card.
        render()
        // Across the one-line card's width gate and back: the phone card lines its picture up again.
        for (width in listOf(PHONE_CARD_WIDTH, WIDE_CARD_WIDTH, PHONE_CARD_WIDTH)) {
            fixture.compose.runOnIdle { cardWidth.floatValue = width }
            fixture.compose.waitForIdle()
            val wideCards = fixture.compose.onAllNodes(hasTestTag(WIDE_EPISODE_CARD_TAG), useUnmergedTree = true).fetchSemanticsNodes().size
            if (width == WIDE_CARD_WIDTH) {
                assertEquals("Both cards take the one-line form", 2, wideCards)
                continue
            }
            assertEquals("Both cards take the phone form", 0, wideCards)
            val title = bounds(LONG, hasTestTag(EPISODE_CARD_TITLE_TAG))
            val notes = bounds(LONG, hasText(LONG_NOTES))
            val art = bounds(LONG, hasTestTag(EPISODE_CARD_ART_TAG))
            assertTrue("The title runs to two lines", title.height > 40f)
            assertTrue("The words stand taller than the picture", notes.bottom - title.top > art.height + 16f)
            assertEquals("The picture sits in the words' middle", (title.top + notes.bottom) / 2, art.center.y, 1f)

            val shortTitle = bounds(SHORT, hasTestTag(EPISODE_CARD_TITLE_TAG))
            val shortArt = bounds(SHORT, hasTestTag(EPISODE_CARD_ART_TAG))
            assertEquals("Short words start at the picture's top", shortArt.top, shortTitle.top, 0.5f)
        }
    }

    private fun render() {
        fixture.prepare()
        fixture.compose.mainClock.autoAdvance = true
        fixture.compose.setContent {
            BoxLoreTheme(dynamicColor = false) {
                Column(Modifier.width(cardWidth.floatValue.dp)) {
                    Card(LONG, TestFixtures.episode(id = LONG, title = LONG_TITLE, description = LONG_NOTES))
                    Card(SHORT, TestFixtures.episode(id = SHORT, title = "Short", description = ""))
                }
            }
        }
        fixture.compose.waitForIdle()
    }

    @androidx.compose.runtime.Composable
    private fun Card(tag: String, episode: Episode) {
        Box(Modifier.testTag(tag)) {
            EpisodeListItem(
                episode = episode,
                isLiked = false,
                accentColor = Color.Blue,
                isPlaying = false,
                isResume = false,
                progress = 0f,
                timeLeft = null,
                isDownloaded = false,
                isDownloading = false,
                isQueued = false,
                isCompleted = false,
                onClick = {},
                onPlayClick = {},
                onToggleLike = {},
                onQueueClick = {},
                onDownloadClick = {},
                onMarkPlayedClick = {},
            )
        }
    }

    private fun bounds(card: String, matcher: SemanticsMatcher): Rect {
        val node = fixture.compose.onNode(matcher and hasAnyAncestor(hasTestTag(card)), useUnmergedTree = true).fetchSemanticsNode()
        val density = node.layoutInfo.density.density
        return node.boundsInRoot.let { Rect(it.left / density, it.top / density, it.right / density, it.bottom / density) }
    }

    private companion object {
        const val LONG = "long"
        const val SHORT = "short"
        const val LONG_TITLE = "A long episode title that runs well past a single line on a phone card"
        val LONG_NOTES = List(6) { "Notes long enough to fill both lines the card shows under the title." }.joinToString(" ")
        const val PHONE_CARD_WIDTH = 380f
        const val WIDE_CARD_WIDTH = 760f
    }
}
