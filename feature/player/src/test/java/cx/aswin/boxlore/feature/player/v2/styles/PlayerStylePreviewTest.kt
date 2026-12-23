package cx.aswin.boxlore.feature.player.v2.styles

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import cx.aswin.boxlore.core.model.Chapter
import cx.aswin.boxlore.core.playback.PlayerState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What Settings' player previews show. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w900dp-h900dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayerStylePreviewTest {
    @get:Rule val compose = createComposeRule()

    private val episode = StyleEpisode.copy(duration = 1_000)
    private val playing = PlayerState(currentEpisode = episode, currentPodcast = StylePodcast, queue = listOf(episode, StyleEpisode.copy(id = "next", title = "Next episode")))

    @Test
    fun `a preview shows what is playing, or a sample for a video or for nothing`() {
        fun shown(state: PlayerState?) = previewSubject(state, "test").state
        assertEquals(listOf(episode.id, "next"), shown(playing).queue.take(2).map { it.id })
        val sample = shown(null)
        assertEquals(sample, shown(playing.copy(currentEpisode = episode.copy(enclosureType = "video/mp4"))))
        assertNotEquals(episode.id, sample.currentEpisode?.id)
        assertEquals("a short queue is filled up", sample.queue.size, shown(playing).queue.size)
    }

    @Test
    fun `chapters that arrive for the same episode show up, at any preview size`() {
        var state by mutableStateOf(playing)
        var width by mutableStateOf(300.dp)
        compose.setContent {
            BoxLoreTheme(darkTheme = false, dynamicColor = false) {
                PlayerStylePreview("stage", state, special = false, moves = false, Modifier.size(width, width / PLAYER_STYLE_PREVIEW_ASPECT))
            }
        }
        compose.onNodeWithText("The first chapter").assertDoesNotExist()
        state = playing.copy(currentChapters = listOf(Chapter(startTime = 0.0, title = "The first chapter")))
        listOf(300.dp, 120.dp, 240.dp).forEach {
            width = it
            compose.onNodeWithText("The first chapter").assertIsDisplayed()
        }
    }
}
