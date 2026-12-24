package cx.aswin.boxlore.feature.home.components

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import cx.aswin.boxlore.core.playback.PlaybackSession
import cx.aswin.boxlore.core.prefs.HeroCardStyle
import cx.aswin.boxlore.core.prefs.HeroCoverShade
import cx.aswin.boxlore.core.testing.BoxloreTestWindows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w400dp-h1000dp-mdpi")
class HeroStylePreviewTest {
    @get:Rule val composeRule = createComposeRule()

    @Test fun `every style's preview draws its own card and collection, on tall and short windows`() {
        val style = mutableStateOf(HeroCardStyle.HEADLINE)
        val collection = mutableStateOf(false)
        val window = mutableStateOf(BoxloreTestWindows.PHONE)
        composeRule.setContent {
            BoxLoreTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalBoxloreWindowLayout provides window.value) {
                    HeroStylePreview(style.value, HeroCoverShade.ARTWORK, collection.value, emptyList(), Modifier.size(320.dp, 420.dp))
                }
            }
        }
        for (next in listOf(HeroCardStyle.HEADLINE, HeroCardStyle.BIG_PLAY, HeroCardStyle.SHAPES)) {
            style.value = next
            for (layout in listOf(BoxloreTestWindows.PHONE, BoxloreTestWindows.PHONE_LAND, BoxloreTestWindows.PHONE)) {
                window.value = layout
                collection.value = false
                composeRule.waitForIdle()
                composeRule.onNodeWithTag("home_hero_$next").assertExists("$next at ${layout.heightDp}dp")
                collection.value = true
                composeRule.waitForIdle()
                composeRule.onNodeWithTag("home_hero_$next").assertDoesNotExist()
                composeRule.onNodeWithTag("home_hero_collection_1").assertExists("$next collection at ${layout.heightDp}dp")
            }
        }
    }

    private fun session(id: String) = PlaybackSession(
        podcastId = "show-$id",
        episodeId = id,
        positionMs = 60_000L,
        durationMs = 120_000L,
        timestamp = 1L,
        episodeTitle = "Episode $id",
        podcastTitle = "Show $id",
        imageUrl = "https://art/$id.jpg",
        podcastImageUrl = "https://art/show-$id.jpg",
        audioUrl = "https://audio/$id.mp3",
    )

    @Test fun `previews use the listener's recent episodes when there are enough`() {
        val single = heroPreviewPodcasts(listOf(session("a")), collection = false, packageName = "app")
        assertEquals(listOf("Episode a"), single.map { it.latestEpisode?.title })
        val collection = heroPreviewPodcasts((1..6).map { session("$it") }, collection = true, packageName = "app")
        assertEquals(listOf("Episode 1", "Episode 2", "Episode 3", "Episode 4"), collection.map { it.latestEpisode?.title })
    }

    @Test fun `with nothing played yet the previews use bundled covers and sample names`() {
        val single = heroPreviewPodcasts(emptyList(), collection = false, packageName = "cx.aswin.boxlore")
        assertEquals(listOf("Radiolab"), single.map { it.title })
        assertTrue(single.first().imageUrl.startsWith("android.resource://cx.aswin.boxlore/"))
        // One played episode is not enough for a collection, so the collection shows samples.
        val collection = heroPreviewPodcasts(listOf(session("a")), collection = true, packageName = "cx.aswin.boxlore")
        assertEquals(listOf("Radiolab", "Hidden Brain", "Short Wave", "Ologies"), collection.map { it.title })
        assertTrue(collection.all { (it.resumeProgress ?: 0f) > 0f && (it.latestEpisode?.duration ?: 0) > 0 })
    }
}
