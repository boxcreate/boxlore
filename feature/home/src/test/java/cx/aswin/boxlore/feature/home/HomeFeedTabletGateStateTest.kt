package cx.aswin.boxlore.feature.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.catalog.homesection.HomeSection
import cx.aswin.boxlore.core.catalog.homesection.HomeSectionAnswer
import cx.aswin.boxlore.core.catalog.homesection.HomeSectionHeader
import cx.aswin.boxlore.core.catalog.homesection.HomeSectionIcon
import cx.aswin.boxlore.core.catalog.homesection.HomeSectionKey
import cx.aswin.boxlore.core.catalog.homesection.HomeSectionRow
import cx.aswin.boxlore.core.designsystem.layout.BoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import cx.aswin.boxlore.core.downloads.CompletedDownloadItem
import cx.aswin.boxlore.core.model.Briefing
import cx.aswin.boxlore.core.model.Chapter
import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.core.prefs.HeroCardStyle
import cx.aswin.boxlore.core.testing.BoxloreTestWindows
import cx.aswin.boxlore.core.testing.TestFixtures
import cx.aswin.boxlore.feature.home.components.DailyBriefingCardState
import cx.aswin.boxlore.feature.home.components.LocalHeroCardStyle
import cx.aswin.boxlore.feature.home.components.homeHeroStyle
import cx.aswin.boxlore.feature.home.logic.HomeSectionController
import cx.aswin.boxlore.feature.home.logic.HomeSectionDisplay
import cx.aswin.boxlore.feature.home.logic.HomeSectionLogic
import cx.aswin.boxlore.feature.home.logic.HomeSectionPort
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Home's grid swaps its items when a window crosses the tablet size (600dp wide and 480dp tall) and
 * when the Brief appears beside Your shows on a tablet. The Daily Mix rail used to jump back to its
 * start, a selected show's list to its top, the mix menu closed and the Brief's "hide for today?"
 * question vanished. They now stay where the listener left them, in both directions.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1400dp-h1400dp-mdpi")
class HomeFeedTabletGateStateTest {
    @get:Rule val composeRule = createComposeRule()

    private val podcasts = List(8) { index ->
        TestFixtures.podcast(id = "${index + 1}", title = "Show ${index + 1}", imageUrl = "")
            .copy(latestEpisode = TestFixtures.episode(id = "daily-$index", title = "Daily $index", podcastId = "${index + 1}"))
    }
    private val brief = Briefing("2026-11-20", "us", "The world this morning", "", "", "")
    private val window = mutableStateOf(BoxloreTestWindows.W599_H900)
    private val style = mutableStateOf(HeroCardStyle.COVER)
    private val uiState = mutableStateOf(state())
    private val sections = HomeSectionsUiState.initial()
    private val opened = mutableListOf<Pair<String, String>>()
    private val played = mutableListOf<Pair<String, String>>()
    private val heroPlayed = mutableListOf<String>()

    @Test
    fun `the Daily Mix rail and its open menu keep their place across the tablet gates`() {
        render()
        composeRule.onNodeWithTag(GRID).performScrollToKey("your_shows")
        composeRule.runOnIdle { runBlocking { sections.dailyRail.scrollToItem(3) } }
        click("home_mix_mode_trigger")
        assertMenuAndRail("start")
        val steps = listOf(
            BoxloreTestWindows.W600_H900,
            BoxloreTestWindows.W599_H900,
            BoxloreTestWindows.GATE_600x480,
            BoxloreTestWindows.GATE_599x479,
            BoxloreTestWindows.GATE_600x480,
            BoxloreTestWindows.W599_H900,
        )
        for (layout in steps) {
            window.value = layout
            composeRule.waitForIdle()
            assertMenuAndRail("${layout.widthDp}x${layout.heightDp}")
        }
    }

    @Test
    fun `the Brief keeps its hide question when it moves beside Your shows and back`() {
        uiState.value = state(briefing = brief)
        render()
        composeRule.onNodeWithTag(GRID).performScrollToKey("briefing")
        click("home_brief_hide")
        assertEquals(DailyBriefingCardState.CONFIRM_DISMISS, sections.briefStep(HomeSectionsUiState.briefKey(brief.region, brief.date)))
        for (layout in listOf(BoxloreTestWindows.W600_H900, BoxloreTestWindows.TABLET, BoxloreTestWindows.W599_H900)) {
            window.value = layout
            composeRule.waitForIdle()
            composeRule.onNodeWithTag(GRID).performScrollToKey(if (layout.usesTabletLayout) "your_shows" else "briefing")
            assertTrue("${layout.widthDp}x${layout.heightDp}: the hide question is gone", exists("home_brief_hide_today"))
        }
        // On a tablet the Brief leaves and comes back (a new edition loading): the same edition keeps its step.
        window.value = BoxloreTestWindows.TABLET
        uiState.value = state(briefing = null)
        composeRule.waitForIdle()
        uiState.value = state(briefing = brief)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(GRID).performScrollToKey("your_shows")
        assertTrue("the hide question is gone after the Brief came back", exists("home_brief_hide_today"))
    }

    @Test
    fun `a Brief hidden and turned back on comes back as its normal card`() {
        uiState.value = state(briefing = brief)
        render()
        for ((confirm, layout) in listOf(
            "home_brief_hide_today" to BoxloreTestWindows.W599_H900,
            "home_brief_confirm_always_hide" to BoxloreTestWindows.W599_H900,
            "home_brief_hide_today" to BoxloreTestWindows.TABLET,
            "home_brief_confirm_always_hide" to BoxloreTestWindows.TABLET,
        )) {
            window.value = layout
            uiState.value = state(briefing = brief)
            composeRule.waitForIdle()
            val key = if (layout.usesTabletLayout) "your_shows" else "briefing"
            composeRule.onNodeWithTag(GRID).performScrollToKey(key)
            click("home_brief_hide")
            if (confirm == "home_brief_confirm_always_hide") click("home_brief_always_hide")
            click(confirm)
            // Home hides the Brief; Settings turns it back on and the same edition returns.
            uiState.value = state(briefing = null)
            composeRule.waitForIdle()
            uiState.value = state(briefing = brief)
            composeRule.waitForIdle()
            composeRule.onNodeWithTag(GRID).performScrollToKey(key)
            val label = "$confirm at ${layout.widthDp}x${layout.heightDp}"
            assertFalse("$label: the Brief came back on its hide question", exists("home_brief_hide_today"))
            assertFalse("$label: the Brief came back on its always-hide question", exists("home_brief_confirm_always_hide"))
            assertTrue("$label: the Brief came back without its hide button", exists("home_brief_hide"))
        }
    }

    @Test
    fun `a selected show's list keeps its scroll across the tablet gates`() {
        uiState.value = state(selected = podcasts[1].id)
        render()
        composeRule.onNodeWithTag(GRID).performScrollToKey("your_shows")
        composeRule.onNodeWithTag("home_filtered_episodes").performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 120f) }
        composeRule.waitForIdle()
        val scrolled = sections.showListScroll(podcasts[1].id).value
        assertTrue("the list scrolled", scrolled > 0)
        for (layout in listOf(BoxloreTestWindows.W600_H900, BoxloreTestWindows.W599_H900, BoxloreTestWindows.GATE_600x480, BoxloreTestWindows.GATE_599x479)) {
            window.value = layout
            composeRule.waitForIdle()
            composeRule.onNodeWithTag(GRID).performScrollToKey("your_shows")
            assertEquals("${layout.widthDp}x${layout.heightDp}", scrolled, sections.showListScroll(podcasts[1].id).value)
            val shown = composeRule.onNodeWithTag("home_filtered_episodes").fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
            assertEquals("${layout.widthDp}x${layout.heightDp}: the list on screen", scrolled.toFloat(), shown, 0.5f)
        }
        // A sideways phone caps the list well inside the window (it was almost as tall as the window).
        window.value = BoxloreTestWindows.PHONE_LAND
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(GRID).performScrollToKey("your_shows")
        val list = composeRule.onNodeWithTag("home_filtered_episodes").fetchSemanticsNode().boundsInRoot
        assertTrue("The list is ${list.height}dp tall in a 412dp window", list.height <= 412f * 0.6f + 0.5f)
        assertEquals("the list's scroll after turning", scrolled, sections.showListScroll(podcasts[1].id).value)
        // While the show's episodes load, the rows in their place keep to the same cap.
        uiState.value = state(selected = podcasts[1].id).copy(selectedPodcastEpisodes = emptyList(), isSelectedPodcastLoading = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(GRID).performScrollToKey("your_shows")
        val loading = composeRule.onNodeWithTag("home_selected_show_loading", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("The loading rows are ${loading.height}dp tall in a 412dp window", loading.height <= 412f * 0.6f + 0.5f)
    }

    /**
     * A server section (a campaign's still icon over a compact list and a rail) is held by Home's
     * ViewModel ([HomeSectionController]), so crossing the tablet gates in both directions only
     * redraws it: the header keeps its still icon (no animated mark), the list keeps its place,
     * episodes in reading order and its live row and play actions, and nothing is read or asked again.
     */
    @Test
    fun `a server section keeps its header, rows and place across the tablet gates without asking again`() {
        val port = StoredSectionPort(campaign())
        val scope = CoroutineScope(Dispatchers.Unconfined)
        val controller = HomeSectionController(scope, port, { 0L }, jitterMs = { 0L })
        controller.onKey(HomeSectionKey("Asia/Kolkata", 330, "in", "en", false, "0.0.36"))
        val ui = requireNotNull(HomeSectionLogic.ui((controller.display.value as HomeSectionDisplay.Server).answer.section, HomeOutlineIcons::parse))
        uiState.value = state().copy(sectionHeader = ui.header, editorialRows = ui.rows, sectionAnalytics = HomeSectionAnalytics(ui.sectionId, HomeSectionSource.SERVER))
        val reads = port.reads
        render()
        composeRule.onNodeWithTag(GRID).performScrollToKey("editorial_cricket_talk")
        val steps = listOf(
            BoxloreTestWindows.W600_H900,
            BoxloreTestWindows.W599_H900,
            BoxloreTestWindows.GATE_600x480,
            BoxloreTestWindows.GATE_599x479,
            BoxloreTestWindows.TABLET,
            BoxloreTestWindows.PHONE_LAND,
            BoxloreTestWindows.W599_H900,
        )
        for (layout in steps) {
            window.value = layout
            composeRule.waitForIdle()
            val label = "${layout.widthDp}x${layout.heightDp}"
            assertTrue("$label: the list left the screen", isOnScreen("home_editorial_list_cricket_talk"))
            assertEquals("$label: one list", 1, composeRule.onAllNodesWithTag("home_editorial_list_cricket_talk", useUnmergedTree = true).fetchSemanticsNodes().size)
            // The list reads in the server's order: down one column, or a row at a time in two.
            val rows = (0 until 4).map { "home_filtered_episode_daily-$it" }
            val readingOrder = rows.sortedWith(compareBy({ inQuickList(it).positionInRoot.y }, { inQuickList(it).positionInRoot.x }))
            assertEquals("$label: the list's episodes in order", rows, readingOrder)
            // A row and its artwork's play button still reach the current callbacks, once each.
            tapInQuickList("home_filtered_episode_daily-1")
            tapInQuickList("home_mix_play_daily-2")
            assertEquals("$label: opened", listOf("daily-1" to "2"), opened)
            assertEquals("$label: played", listOf("daily-2" to "3"), played)
            opened.clear()
            played.clear()
            // The header keeps the campaign's still icon, never an animated mark.
            composeRule.onNodeWithTag(GRID).performScrollToKey("discovery_greeting")
            assertTrue("$label: the header's icon", exists("home_section_icon"))
            assertFalse("$label: an animated mark", exists("home_daypart_mark"))
            assertTrue("$label: the header's title", composeRule.onAllNodesWithText("Cricket Fanatic").fetchSemanticsNodes().isNotEmpty())
            composeRule.onNodeWithTag(GRID).performScrollToKey("editorial_cricket_talk")
            assertEquals("$label: nothing read or asked again", reads, port.reads)
        }
        assertEquals(0, port.fetches)
        scope.cancel()
    }

    /** A stored campaign section: reads are counted, and the server is never asked. */
    private class StoredSectionPort(private val section: HomeSection) : HomeSectionPort {
        var reads = 0
        var fetches = 0

        override suspend fun local(key: HomeSectionKey, nowMs: Long): HomeSectionAnswer {
            reads++
            return HomeSectionAnswer.Section(section, Long.MAX_VALUE, Long.MAX_VALUE)
        }

        override suspend fun fetch(key: HomeSectionKey, nowMs: Long): HomeSectionAnswer {
            fetches++
            error("asked the server")
        }
    }

    private fun campaign() = HomeSection(
        sectionId = "cricket_fanatic_2027",
        header = HomeSectionHeader("home_section_cricket_fanatic_title", "Cricket Fanatic", null, HomeSectionIcon("sports", "M 7.25 3 L 9.5 3 L 9.5 16 L 7.25 16 Z")),
        maxRows = 3,
        rows =
        listOf(
            HomeSectionRow("cricket_talk", "cricket", "home_section_cricket_talk_title", "Cricket talk", HomeSectionIcon("sports"), "compact_list", 3, false, podcasts.take(4)),
            HomeSectionRow("match_day", "sports_fan", "mood_sports_fan_title", "Game time", HomeSectionIcon("sports"), "episode_rail", 3, false, podcasts.drop(4)),
        ),
    )

    private fun quickListNode(tag: String): SemanticsMatcher = hasTestTag(tag) and hasAnyAncestor(hasTestTag("home_editorial_list_cricket_talk"))

    private fun inQuickList(tag: String) = composeRule.onAllNodes(quickListNode(tag), useUnmergedTree = true).onFirst().fetchSemanticsNode()

    private fun tapInQuickList(tag: String) {
        composeRule.onAllNodes(quickListNode(tag), useUnmergedTree = true).onFirst().performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
    }

    private fun isOnScreen(tag: String): Boolean {
        val grid = composeRule.onNodeWithTag(GRID).fetchSemanticsNode().boundsInRoot
        return composeRule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().any { node ->
            node.boundsInRoot.bottom > grid.top && node.boundsInRoot.top < grid.bottom
        }
    }

    /**
     * With Marquee (the style the issue-1254 reporter uses), unfolding switches Home to the tablet
     * look. That used to rebuild all of Home: the hero went back to its first card and Your shows reset.
     */
    @Test
    fun `Marquee users keep their hero card and Your shows when folding and unfolding`() {
        style.value = HeroCardStyle.MARQUEE
        window.value = BoxloreWindowLayout(412f, 900f)
        uiState.value = state().copy(heroItems = podcasts.take(4).map { SmartHeroItem(HeroType.RESUME, it, "Continue listening") })
        render()
        composeRule.onNodeWithTag("home_hero_marquee").performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home_hero_marquee").performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        assertEquals("Marquee's card after two swipes", 2, sections.heroIndex.intValue)
        composeRule.onNodeWithTag(GRID).performScrollToKey("your_shows")
        composeRule.runOnIdle { runBlocking { sections.dailyRail.scrollToItem(3) } }
        click("home_mix_mode_trigger")
        for (layout in listOf(BoxloreTestWindows.PIXEL_FOLD, BoxloreWindowLayout(412f, 900f), BoxloreTestWindows.PIXEL_FOLD, BoxloreWindowLayout(412f, 900f))) {
            window.value = layout
            composeRule.waitForIdle()
            val label = "${layout.widthDp}x${layout.heightDp}"
            assertEquals("$label: hero card", 2, sections.heroIndex.intValue)
            assertMenuAndRail(label)
            composeRule.onNodeWithTag(GRID).performScrollToKey("hero")
            composeRule.waitForIdle()
            val hero = composeRule.onNodeWithTag(GRID).fetchSemanticsNode().boundsInRoot
            val shown = composeRule.onAllNodesWithText("Daily 2", useUnmergedTree = true).fetchSemanticsNodes().any { it.boundsInRoot.left >= hero.left - 0.5f && it.boundsInRoot.right <= hero.right + 0.5f }
            assertTrue("$label: the third card isn't on show", shown)
            composeRule.onNodeWithTag(GRID).performScrollToKey("your_shows")
            composeRule.waitForIdle()
        }
    }

    @Test
    fun `the episode picked in Marquee's Jump back in is still picked after unfolding to a tablet and back`() {
        style.value = HeroCardStyle.MARQUEE
        val shows = podcasts.take(4)
        uiState.value = state().copy(heroItems = listOf(SmartHeroItem(HeroType.RESUME_GRID, shows.first(), "", gridItems = shows)))
        window.value = BoxloreWindowLayout(412f, 900f)
        render()
        click("home_hero_collection_2")
        // Unfolding, then both tablet gates from just below to just at them and back.
        val steps = listOf(
            BoxloreTestWindows.PIXEL_FOLD, BoxloreWindowLayout(412f, 900f), BoxloreTestWindows.TABLET, BoxloreTestWindows.W599_H900,
            BoxloreTestWindows.W600_H900, BoxloreTestWindows.W599_H900, BoxloreTestWindows.W900_H480, BoxloreTestWindows.W900_H479,
            BoxloreTestWindows.W900_H480, BoxloreTestWindows.W900_H479, BoxloreWindowLayout(412f, 900f),
        )
        for (layout in steps) {
            window.value = layout
            composeRule.waitForIdle()
            val label = "${layout.widthDp}x${layout.heightDp}"
            assertEquals("$label: Marquee is a phone layout", !layout.usesTabletLayout, exists("home_hero_marquee_collection"))
            if (layout.usesTabletLayout) continue
            heroPlayed.clear()
            click("home_hero_play")
            assertEquals(label, listOf(shows[2].id), heroPlayed)
        }
    }

    private fun assertMenuAndRail(label: String) {
        assertTrue("$label: the mix menu closed", exists("home_mix_menu"))
        assertEquals("$label: the Daily Mix rail moved", 3, sections.dailyRail.firstVisibleItemIndex)
        assertTrue("$label: the rail's fourth card isn't shown", exists("home_mix_episode_daily-3"))
    }

    private fun exists(tag: String) = composeRule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun click(tag: String) {
        composeRule.onAllNodesWithTag(tag, useUnmergedTree = true).onFirst().performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
    }

    private fun render() {
        composeRule.setContent {
            val layout: BoxloreWindowLayout = window.value
            CompositionLocalProvider(
                LocalBoxloreWindowLayout provides layout,
                LocalHomeSectionsUiState provides sections,
                LocalHeroCardStyle provides homeHeroStyle(style.value, layout.usesTabletLayout),
            ) {
                BoxLoreTheme(dynamicColor = false) {
                    Box(Modifier.size(layout.widthDp.dp, layout.heightDp.dp)) {
                        HomeScreen(
                            uiState = uiState.value,
                            playback = HomePlaybackUi(
                                null,
                                null,
                                false,
                                completedDownloads = StableCompletedDownloadList(listOf(CompletedDownloadItem(podcasts[0].latestEpisode!!, podcasts[0], 1L))),
                            ),
                            sheets = HomeSheetUi(),
                            callbacks = HomeScreenCallbacks(feed = feedCallbacks()),
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun state(briefing: Briefing? = null, selected: String? = null) = HomeUiState(
        heroItems = emptyList(),
        discoverPodcasts = emptyList(),
        subscribedPodcasts = podcasts,
        latestEpisodes = podcasts,
        selectedPodcastId = selected,
        selectedPodcastEpisodes = if (selected == null) emptyList() else List(8) { TestFixtures.episode(id = "s$it", title = "Episode $it", podcastId = selected) },
        briefing = briefing,
        briefingChapters = List(5) { Chapter(startTime = it * 60.0, title = "Story $it") },
        isRecommendationsLoading = false,
        isEditorialRowsLoading = false,
    )

    private fun feedCallbacks() = HomeFeedCallbacks(
        onPodcastClick = { _, _, _, _ -> }, onHeroArrowClick = { _, _ -> },
        onEpisodeClick = { episode: Episode, podcast: Podcast, _: String? -> opened += episode.id to podcast.id },
        onPlayClick = { podcast, _ -> heroPlayed += podcast.id }, onNavigateToLibrary = null, onNavigateToDownloads = null, onNavigateToExplore = null,
        onTogglePlayback = {}, onSelectCategory = {}, onPodcastSelected = {},
        onPlayMix = {}, onMixModeChanged = {}, onPlayEpisode = { episode, podcast, _ -> played += episode.id to podcast.id }, onImportClick = {},
        onAiOnboardingClick = {}, onDismissImportBanner = {}, onBriefingClick = {}, onDismissBriefing = {},
        onDismissBriefingForever = {}, onFeedbackClick = {},
    )

    private companion object {
        const val GRID = "home_feed_grid"
    }
}
