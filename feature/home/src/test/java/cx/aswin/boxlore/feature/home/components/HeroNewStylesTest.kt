package cx.aswin.boxlore.feature.home.components

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import cx.aswin.boxlore.core.prefs.HeroCardStyle
import cx.aswin.boxlore.core.testing.BoxloreTestWindows
import cx.aswin.boxlore.core.testing.TestFixtures
import cx.aswin.boxlore.feature.home.HeroType
import cx.aswin.boxlore.feature.home.SmartHeroItem
import cx.aswin.boxlore.feature.home.StableHeroList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Headline, Lineup, Big Play and Shapes: what their taps do, and where they put the cover. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1300dp-h1500dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HeroNewStylesTest {
    @get:Rule val composeRule = createComposeRule()

    private val style = mutableStateOf(HeroCardStyle.HEADLINE)
    private val items = mutableStateOf(listOf(resume("a")))
    private val window = mutableStateOf(BoxloreTestWindows.PHONE)
    private val plays = mutableListOf<String>()
    private val arrows = mutableListOf<String>()
    private val details = mutableListOf<String>()

    private fun show(id: String) = TestFixtures.podcast(id = "show-$id", title = "Show $id", imageUrl = "").copy(
        latestEpisode = TestFixtures.episode(id = id, title = "Episode number $id", podcastId = "show-$id").copy(duration = 3600),
        resumeProgress = 0.4f,
    )

    private fun resume(id: String) = SmartHeroItem(HeroType.RESUME, show(id), "Resume", description = "Episode number $id")

    private fun render() = composeRule.setContent {
        BoxLoreTheme(dynamicColor = false) {
            CompositionLocalProvider(LocalHeroCardStyle provides style.value, LocalBoxloreWindowLayout provides window.value) {
                HeroCarousel(
                    heroItems = StableHeroList(items.value),
                    onPlayClick = { podcast, _ -> plays += podcast.id },
                    onDetailsClick = { details += it.id },
                    onArrowClick = { hero, _ -> arrows += hero.podcast.id },
                    onToggleSubscription = {},
                    onTogglePlayback = {},
                    modifier = Modifier.width(window.value.widthDp.dp),
                )
            }
        }
    }

    @Test
    fun `Play plays the episode and the title opens it in every new style`() {
        render()
        NEW_STYLES.forEach { next ->
            style.value = next
            plays.clear()
            arrows.clear()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("home_hero_play").assertHasClickAction().performClick()
            assertEquals(next, listOf("show-a"), plays)
            composeRule.onNodeWithTag("home_hero_title", useUnmergedTree = true).performClick()
            assertEquals(next, listOf("show-a"), arrows)
        }
    }

    @Test
    fun `Lineup brings a waiting cover forward and keeps it through every window change`() {
        style.value = HeroCardStyle.LINEUP
        items.value = listOf("a", "b", "c").map(::resume)
        render()
        composeRule.onNodeWithContentDescription("Go to Episode number c").performClick()
        for (layout in listOf(BoxloreTestWindows.PHONE, BoxloreTestWindows.TABLET, BoxloreTestWindows.PHONE_LAND, BoxloreTestWindows.PIXEL_FOLD, BoxloreTestWindows.SPLIT_HALF, BoxloreTestWindows.PHONE)) {
            window.value = layout
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Episode number c").assertExists()
            composeRule.onNodeWithText("Episode number a").assertDoesNotExist()
        }
        composeRule.onNodeWithTag("home_hero_play").performClick()
        assertEquals(listOf("show-c"), plays)
    }

    @Test
    fun `Lineup's collection plays and opens the episode whose cover is in front`() {
        style.value = HeroCardStyle.LINEUP
        val shows = listOf("a", "b", "c", "d").map(::show)
        items.value = listOf(SmartHeroItem(HeroType.RESUME_GRID, shows.first(), "", gridItems = shows))
        render()
        composeRule.onNodeWithText("Jump back in · 1 of 4").assertExists()
        composeRule.onNodeWithTag("home_hero_collection_1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Jump back in · 2 of 4").assertExists()
        composeRule.onNodeWithTag("home_hero_play").performClick()
        composeRule.onNodeWithTag("home_hero_title", useUnmergedTree = true).performClick()
        assertEquals(listOf("show-b"), plays)
        assertEquals(listOf("show-b"), details)
    }

    @Test
    fun `Headline sets the cover between whole words, or under a title without spaces`() {
        for (title in listOf("Why we remember", "The the the", "  Two words", "A much longer title that runs over quite a few lines of the card")) {
            val clean = title.trim()
            val slot = headlineCoverSlot(clean)
            assertTrue(title, slot in 1 until clean.length && clean[slot] == ' ')
        }
        assertTrue(headlineStandsAlone("Radiolab "))
        assertTrue(headlineStandsAlone("深海について知りたかったこと"))
        assertEquals(false, headlineStandsAlone("Two words"))
    }

    @Test
    fun `a show keeps its shape and shows spread over all of them`() {
        assertEquals(heroShapeIndex("show-a"), heroShapeIndex("show-a"))
        assertEquals((0 until 8).toSet(), (0 until 200).map { heroShapeIndex("show-$it") }.toSet())
    }

    private companion object {
        val NEW_STYLES = listOf(HeroCardStyle.HEADLINE, HeroCardStyle.LINEUP, HeroCardStyle.BIG_PLAY, HeroCardStyle.SHAPES)
    }
}
