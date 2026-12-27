package cx.aswin.boxlore.feature.home.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.layout.BoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxlorePaneWidth
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import cx.aswin.boxlore.core.model.EpisodeStatus
import cx.aswin.boxlore.core.testing.TestFixtures
import cx.aswin.boxlore.feature.home.SelectedShowStatus
import cx.aswin.boxlore.feature.home.StableEpisodeList
import cx.aswin.boxlore.feature.home.StablePlaybackStateMap
import cx.aswin.boxlore.feature.home.StablePodcastList
import cx.aswin.boxlore.feature.home.logic.HomeMixMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Your shows' joined blocks: how the mix's cards sit under its heading, and what a picked show's
 * list says about its episodes, at every width and text size.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1280dp-h1500dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class JoinedBlocksTest {
    @get:Rule val composeRule = createComposeRule()

    private data class Scenario(
        val count: Int = 3,
        val selected: String? = null,
        val width: Int = 337,
        val scale: Float = 1f,
        val rtl: Boolean = false,
        val tablet: Boolean = false,
        val episodeCount: Int = 1,
        val status: SelectedShowStatus = SelectedShowStatus(),
        val showTitle: String = "A show",
        val finished: String? = null,
        val started: String? = null,
    )

    private val state = mutableStateOf(Scenario())
    private val episode = TestFixtures.episode(id = "episode", title = "An exceptionally long episode name with enough words to fill three lines and still need truncation", duration = 7500)
    private val podcasts = List(8) { index ->
        TestFixtures.podcast(id = "show-$index", imageUrl = "")
            .copy(latestEpisode = episode.copy(id = "ep-$index"), episodeStatus = EpisodeStatus.IN_PROGRESS, resumeProgress = 0.4f)
    }

    /** The mix's cards once looked squashed under their heading, so they must stay well over twice as tall. */
    @Test fun `episode cards stay much taller than the mix's heading at every text size`() {
        render()
        for (scale in listOf(1f, 1.3f, 2f)) {
            state.value = Scenario(scale = scale)
            composeRule.waitForIdle()
            assertTrue("at ${scale}x", bounds("home_mix_episode_ep-0").height >= bounds("home_mix_header").height * 2f)
        }
    }

    @Test fun `another card always shows at the edge while the mix has more to swipe to`() {
        state.value = Scenario(count = 8)
        render()
        for ((width, tablet) in listOf(288 to false, 337 to false, 380 to false, 640 to true, 768 to true, 1_248 to true)) {
            state.value = Scenario(count = 8, width = width, tablet = tablet)
            composeRule.waitForIdle()
            if (composeRule.onAllNodesWithTag("home_mix_stacked_rail").fetchSemanticsNodes().isNotEmpty()) continue
            val pane = if (composeRule.onAllNodesWithTag("home_shows_content_pane", useUnmergedTree = true).fetchSemanticsNodes().isEmpty()) "home_your_shows_surface" else "home_shows_content_pane"
            val surface = bounds(pane)
            val cut = (0 until 8).mapNotNull { composeRule.onAllNodesWithTag("home_mix_episode_ep-$it", useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()?.boundsInRoot }
                .count { it.left < surface.right - 8f && it.right >= surface.right - 0.5f }
            assertEquals("$width dp: a card runs off the edge", 1, cut)
        }
    }

    @Test fun `a picked show marks its latest and its next episode and says when one is played`() {
        state.value = Scenario(selected = "show-0", episodeCount = 4, status = SelectedShowStatus(latestEpisodeId = "episode", nextEpisodeId = "selected-1"), finished = "episode")
        render()
        for ((width, tablet) in listOf(337 to false, 1_200 to true, 337 to false)) {
            state.value = state.value.copy(width = width, tablet = tablet)
            composeRule.waitForIdle()
            val latest = bounds("home_filtered_episode_episode")
            assertTrue("$width: Latest marks the first row", latest.contains(bounds("home_filtered_tag_latest").center))
            assertTrue("$width: Next marks the one to play", bounds("home_filtered_episode_selected-1").contains(bounds("home_filtered_tag_next").center))
            assertTrue("$width: a played latest episode stays and says so", textLayout("home_filtered_meta_episode").layoutInput.text.text.contains("Played"))
        }
        // One episode can be both: it is the latest first of all.
        state.value = state.value.copy(status = SelectedShowStatus(latestEpisodeId = "episode", nextEpisodeId = "episode"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home_filtered_tag_latest", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag("home_filtered_tag_next", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test fun `long names, titles and tags stay inside their blocks at narrow widths, large text and RTL`() {
        state.value = Scenario(selected = "show-0", showTitle = "Daniel and Kelly’s Extraordinary Universe")
        render()
        val sizes = listOf(288, 337).flatMap { width -> listOf(1f, 1.3f, 2f).map { scale -> width to scale } }
        for ((width, scale) in sizes) {
            for ((rtl, caughtUp) in listOf(false to false, true to false, false to true, true to true)) {
                state.value = state.value.copy(width = width, scale = scale, rtl = rtl, status = SelectedShowStatus(caughtUp = caughtUp, latestEpisodeId = "episode"))
                composeRule.waitForIdle()
                assertPickedShowFits("$width dp at ${scale}x RTL=$rtl caughtUp=$caughtUp", rtl)
            }
        }
    }

    /** The words and the bar used to get half the line each, which cut the time left beside a bar with room to spare. */
    @Test fun `a started episode's bar never cuts its time left`() {
        state.value = Scenario(selected = "show-0", status = SelectedShowStatus(latestEpisodeId = "episode"), started = "episode")
        render()
        for ((width, scale) in listOf(288, 337, 412).flatMap { width -> listOf(1f, 1.3f, 2f).map { scale -> width to scale } }) {
            state.value = state.value.copy(width = width, scale = scale)
            composeRule.waitForIdle()
            assertTrue("$width dp at ${scale}x: the time left is cut", !textLayout("home_filtered_meta_episode").isLineEllipsized(0))
            assertTrue("$width dp at ${scale}x: the bar is squeezed", bounds("home_filtered_progress_episode").width >= 23.5f)
        }
    }

    private fun assertPickedShowFits(label: String, rtl: Boolean) {
        val header = bounds("home_selected_show_header")
        val name = bounds("home_selected_show_name")
        val clear = bounds("home_selected_show_clear")
        assertTrue("$label: the name leaves its block", name.top >= header.top - 0.5f && name.bottom <= header.bottom + 0.5f)
        assertTrue("$label: the name runs under ×", if (rtl) name.left >= clear.right else name.right <= clear.left)
        val row = bounds("home_filtered_episode_episode")
        val title = bounds("home_filtered_title_episode")
        val play = bounds("home_mix_play_episode")
        assertTrue("$label: the title leaves its row", title.top >= row.top && bounds("home_filtered_meta_episode").bottom <= row.bottom)
        assertTrue("$label: the title runs under Play", if (rtl) title.left >= play.right else title.right <= play.left)
        assertTrue("$label: the tag leaves its row", row.contains(bounds("home_filtered_tag_latest").center))
        assertTrue("$label: the length is cut", !textLayout("home_filtered_meta_episode").isLineEllipsized(0))
    }

    private fun render() {
        composeRule.setContent {
            val scenario = state.value
            CompositionLocalProvider(
                LocalDensity provides Density(1f, scenario.scale),
                LocalBoxloreWindowLayout provides if (scenario.tablet) BoxloreWindowLayout(1280f, 800f) else BoxloreWindowLayout.Unspecified,
                LocalBoxlorePaneWidth provides scenario.width.toFloat(),
                LocalLayoutDirection provides if (scenario.rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
            ) {
                BoxLoreTheme(dynamicColor = false) {
                    Box(Modifier.width(scenario.width.dp).height(1300.dp)) { Module(scenario) }
                }
            }
        }
    }

    @Composable
    private fun Module(scenario: Scenario) {
        val shows = podcasts.take(scenario.count).map { it.copy(title = scenario.showTitle) }
        YourShowsSection(
            subscribedPodcasts = StablePodcastList(shows),
            latestEpisodes = StablePodcastList(shows),
            selectedPodcastId = scenario.selected,
            selectedPodcastEpisodes = StableEpisodeList(List(scenario.episodeCount) { episode.copy(id = if (it == 0) episode.id else "selected-$it") }),
            isSelectedPodcastLoading = false,
            isSelectedRssRefreshing = false,
            episodePlaybackState = StablePlaybackStateMap(
                listOfNotNull(
                    scenario.finished?.let { it to (EpisodeStatus.COMPLETED to 1f) },
                    scenario.started?.let { it to (EpisodeStatus.IN_PROGRESS to 0.4f) },
                ).toMap(),
            ),
            selectedShowStatus = scenario.status,
            onPodcastSelected = {},
            onPodcastClick = {},
            onEpisodeClick = { _, _, _ -> },
            onPlayMix = {},
            onMixModeChanged = {},
            selectedMixMode = HomeMixMode.DAILY,
            onPlayEpisode = { _, _, _ -> },
            onViewLibrary = {},
            onViewDownloads = {},
            wideWithoutBrief = scenario.tablet,
        )
    }

    private fun bounds(tag: String): Rect = composeRule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    private fun textLayout(tag: String): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        composeRule.onNodeWithTag(tag, useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        return results.single()
    }
}
