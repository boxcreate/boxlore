package cx.aswin.boxlore.feature.home.components

import android.content.Context
import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import cx.aswin.boxlore.core.catalog.campaign.CampaignHeroPosition
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.theme.ArtworkTones
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import cx.aswin.boxlore.core.prefs.HeroCardStyle
import cx.aswin.boxlore.core.testing.BoxloreTestWindows
import cx.aswin.boxlore.core.testing.TestFixtures
import cx.aswin.boxlore.feature.home.HeroPromo
import cx.aswin.boxlore.feature.home.HeroPromoArt
import cx.aswin.boxlore.feature.home.HeroPromoUi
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

/** Headline, Big Play and Shapes: what their taps do, and where they put the cover. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1300dp-h1500dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HeroNewStylesTest {
    @get:Rule val composeRule = createComposeRule()

    private val style = mutableStateOf(HeroCardStyle.HEADLINE)
    private val items = mutableStateOf(listOf(resume("a")))
    private val window = mutableStateOf(BoxloreTestWindows.PHONE)
    private val promo = mutableStateOf<HeroPromo?>(null)
    private val plays = mutableListOf<String>()
    private val arrows = mutableListOf<String>()
    private val details = mutableListOf<String>()

    private fun show(id: String) = TestFixtures.podcast(id = "show-$id", title = "Show $id", imageUrl = "").copy(
        latestEpisode = TestFixtures.episode(id = id, title = "Episode number $id", podcastId = "show-$id").copy(duration = 3600),
        resumeProgress = 0.4f,
    )

    private fun resume(id: String) = SmartHeroItem(HeroType.RESUME, show(id), "Resume", description = "Episode number $id")

    private fun slide() = HeroPromo(
        HeroPromoUi(
            "slide", HeroPromoArt(ImageBitmap(8, 8), null), 0.5f, 0.5f, 0x1E6B3A,
            "Cricket season", "A slide", "Hear the shows fans love.", "See the picks", CampaignHeroPosition.AFTER_RESUME,
        ),
        onOpen = {},
    )

    private fun render() = composeRule.setContent {
        BoxLoreTheme(dynamicColor = false) {
            CompositionLocalProvider(LocalHeroCardStyle provides style.value, LocalBoxloreWindowLayout provides window.value, LocalMarqueeAutoAdvance provides false) {
                HeroCarousel(
                    heroItems = StableHeroList(items.value),
                    onPlayClick = { podcast, _ -> plays += podcast.id },
                    onDetailsClick = { details += it.id },
                    onArrowClick = { hero, _ -> arrows += hero.podcast.id },
                    onTogglePlayback = {},
                    modifier = Modifier.width(window.value.widthDp.dp),
                    promo = promo.value,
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
    fun `a collection's pick outlives the campaign slide arriving and its list changing`() {
        val shows = listOf("a", "b", "c", "d").map(::show)
        style.value = HeroCardStyle.MARQUEE
        items.value = listOf(SmartHeroItem(HeroType.RESUME_GRID, shows.first(), "", gridItems = shows))
        render()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home_hero_collection_2").performClick()
        composeRule.waitForIdle()
        promo.value = slide()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home_hero_play").performClick()
        assertEquals(listOf("show-c"), plays)
        items.value = listOf(SmartHeroItem(HeroType.RESUME_GRID, shows[1], "", gridItems = shows.drop(1)))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home_hero_play").performClick()
        assertEquals(listOf("show-c", "show-c"), plays)
    }

    @Test
    fun `nothing turns while playing when the phone's animations are off`() {
        val resolver = ApplicationProvider.getApplicationContext<Context>().contentResolver
        Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        val playing = HeroPlayingState("show-a", "a", isPlaying = true)
        composeRule.setContent {
            BoxLoreTheme(dynamicColor = false) { HeroStyleCard(style.value, resume("a"), {}, {}, playing) }
        }
        // A turning card asks for frames for ever, so it would never come to rest.
        for (next in listOf(HeroCardStyle.BIG_PLAY, HeroCardStyle.TIDE, HeroCardStyle.HALO)) {
            style.value = next
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("home_hero_play").assertExists(next)
        }
    }

    @Test
    fun `a card eases between covers but switches at once between light and dark`() {
        val light = ArtworkTones.fromColor(Color(0xFF8A4B12), dark = false)
        assertTrue(heroTonesEase(light, ArtworkTones.fromColor(Color(0xFF12608A), dark = false)))
        assertEquals(false, heroTonesEase(light, ArtworkTones.Dark))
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

    @Test
    fun `shows seen together never share a shape`() {
        val same = (0 until 200).map { "show-$it" }.filter { heroShapeIndex(it) == 3 }.take(4)
        assertEquals(4, heroShapeIndexes(same).toSet().size)
        assertEquals("the first keeps its own", 3, heroShapeIndexes(same).first())
    }

    @Test
    fun `Headline's title grows as it gets shorter, and is whole at every length`() {
        val title = mutableStateOf("")
        composeRule.setContent {
            BoxLoreTheme(dynamicColor = false) {
                val item = SmartHeroItem(HeroType.RESUME, show("a").let { it.copy(latestEpisode = it.latestEpisode!!.copy(title = title.value)) }, "Resume", description = title.value)
                Box(Modifier.size(292.dp, 416.dp)) { HeadlineHeroCard(item, {}, {}, null, null, false) }
            }
        }
        val sizes = listOf("Is it over?", "The sound of an empty room", "How the people who map the deep ocean find what nobody has ever seen before, part three of four").map {
            title.value = it
            val results = mutableListOf<TextLayoutResult>()
            val node = composeRule.onNodeWithTag("home_hero_title", useUnmergedTree = true).fetchSemanticsNode()
            composeRule.runOnIdle { node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results) }
            assertEquals(it, false, results.first().hasVisualOverflow)
            results.first().layoutInput.style.fontSize.value
        }
        assertEquals("$sizes", sizes.sortedDescending().distinct(), sizes)
    }

    private companion object {
        val NEW_STYLES = listOf(HeroCardStyle.HEADLINE, HeroCardStyle.BIG_PLAY, HeroCardStyle.SHAPES)
    }
}
