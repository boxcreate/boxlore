package cx.aswin.boxlore.feature.briefing

import androidx.compose.foundation.ScrollState
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BriefingStoriesStateTest {
    @Test
    fun `the open story follows playback until the listener opens or closes one`() {
        val stories = BriefingStoriesState()
        assertEquals(0, stories.open)
        stories.onPlaybackAt(2)
        assertEquals(2, stories.open)

        stories.toggle(4, current = 2)
        stories.onPlaybackAt(3)
        assertEquals(4, stories.open, "Playback doesn't close what the listener opened")

        stories.toggle(4, current = 3)
        assertNull(stories.open)
        stories.onPlaybackAt(4)
        assertNull(stories.open, "A closed story stays closed")

        stories.follow(4)
        stories.onPlaybackAt(5)
        assertEquals(5, stories.open, "Listen, Previous, Next and Play story go back to following")
    }

    @Test
    fun `opening the story that is playing follows on from it`() {
        val stories = BriefingStoriesState()
        stories.toggle(3, current = 1)
        stories.toggle(1, current = 1)
        assertTrue(stories.follows)
        stories.onPlaybackAt(2)
        assertEquals(2, stories.open)
    }

    @Test
    fun `a story scrolls only when its title is covered or too low`() {
        val scroll = BriefingStoryScroll(ScrollState(1_000), topInset = 100, bottomInset = 0, minimumShown = 0)
        assertEquals(700, scroll.targetFor(800f), "Under the top buttons")
        assertNull(scroll.targetFor(1_100f))
        assertEquals(0, scroll.targetFor(40f))
        assertFalse(BriefingStoryScroll(ScrollState(0), 100, 0, 0).amongStories(0f), "At the page's top the listener is at the buttons")
        assertTrue(BriefingStoryScroll(ScrollState(0), 100, 0, 0, storiesOnly = true).amongStories(0f), "Beside the buttons there are only stories")
    }
}
