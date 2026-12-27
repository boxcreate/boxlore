package cx.aswin.boxlore.feature.home.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import cx.aswin.boxlore.core.downloads.CompletedDownloadItem
import cx.aswin.boxlore.core.testing.BoxloreTestWindows
import cx.aswin.boxlore.core.testing.TestFixtures
import cx.aswin.boxlore.feature.home.StableCompletedDownloadList
import cx.aswin.boxlore.feature.home.StablePlaybackStateMap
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
 * Your shows' controls: the mix's heading switches between Daily and Offline and picks once, and a
 * cover's Pin menu acts once and stays inside the window on a sideways phone.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1000dp-h1000dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE) // Taps on blocks with uneven corners need real shapes.
class HomeMenusTest {
    @get:Rule val composeRule = createComposeRule()
    private val window = mutableStateOf(BoxloreTestWindows.PHONE)
    private val shows = List(6) { TestFixtures.podcast(id = "show-$it", title = "Show $it").copy(latestEpisode = TestFixtures.episode(id = "e$it", podcastId = "show-$it")) }

    @Test
    fun `the mix's heading offers the other mix only with downloads and picks it once`() {
        val picks = mutableListOf<HomeMixMode>()
        val mode = mutableStateOf(HomeMixMode.DAILY)
        val downloads = mutableStateOf(emptyList<CompletedDownloadItem>())
        val daily = mutableStateOf(shows)
        composeRule.setContent {
            CompositionLocalProvider(LocalBoxloreWindowLayout provides window.value) {
                BoxLoreTheme(dynamicColor = false) {
                    Box(Modifier.size(412.dp, 600.dp)) {
                        HomeMixModule(
                            dailyPodcasts = daily.value,
                            subscribedPodcastCount = shows.size,
                            completedDownloads = StableCompletedDownloadList(downloads.value),
                            selectedMode = mode.value,
                            episodePlaybackState = StablePlaybackStateMap(emptyMap()),
                            softExpireProgressEpisodeIds = emptySet(),
                            currentPlayingEpisodeId = null,
                            isPlaying = false,
                            downloadedEpisodeIds = emptySet(),
                            onModeChanged = {
                                picks += it
                                mode.value = it
                            },
                            onPlayMix = {},
                            onEpisodeClick = { _, _, _ -> },
                            onPlayEpisode = { _, _, _ -> },
                            onViewDownloads = {},
                        )
                    }
                }
            }
        }
        composeRule.onNodeWithTag("home_mix_switch").assertDoesNotExist()
        composeRule.onNodeWithText("Offline").assertDoesNotExist()

        downloads.value = listOf(CompletedDownloadItem(shows[0].latestEpisode!!, shows[0], 1L))
        composeRule.waitForIdle()
        // The word is on show, not only read out, and the open mix is the selected one.
        composeRule.onNodeWithTag("home_mix_switch_label", useUnmergedTree = true).assertTextEquals("Offline")
        composeRule.onNodeWithTag("home_mix_open").assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, true))
        composeRule.onNodeWithTag("home_mix_switch").assertContentDescriptionEquals("Offline Mix").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(HomeMixMode.OFFLINE), picks)
        composeRule.onNodeWithTag("home_mix_title", useUnmergedTree = true).assertTextEquals("Offline Mix")

        // The way back is in the same place, on both kinds of window.
        for (layout in listOf(BoxloreTestWindows.TABLET, BoxloreTestWindows.PHONE)) {
            window.value = layout
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("home_mix_switch").assertContentDescriptionEquals("Daily Mix")
        }
        composeRule.onNodeWithTag("home_mix_switch").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(HomeMixMode.OFFLINE, HomeMixMode.DAILY), picks)

        // Caught up, downloads are the one thing left to play, so the switch stays.
        daily.value = emptyList()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("You’re all caught up").assertExists()
        composeRule.onNodeWithTag("home_mix_play").assertDoesNotExist()
        composeRule.onNodeWithTag("home_mix_switch").assertExists()
    }

    @Test
    fun `Play says so in words only while the mix's name and size still fit beside it`() {
        val width = mutableStateOf(300)
        val offline = mutableStateOf(false)
        val size = mutableStateOf("4 episodes · 2h 42m")
        composeRule.setContent {
            BoxLoreTheme(dynamicColor = false) {
                Box(Modifier.width(width.value.dp)) {
                    JoinedMixHeader(JoinedMixUi(HomeMixMode.DAILY, listOf(size.value), canOfferOffline = offline.value, alone = false), onModeSelected = {}, onPlay = {})
                }
            }
        }
        val word = { composeRule.onAllNodesWithText("Play", useUnmergedTree = true).fetchSemanticsNodes().size }
        assertEquals("room for the word", 1, word())
        size.value = "14 episodes · 12 hours, 42 minutes"
        composeRule.waitForIdle()
        assertEquals("a long line takes the word's room", 0, word())
        composeRule.onNodeWithTag("home_mix_play").assertContentDescriptionEquals("Play")
        width.value = 700
        composeRule.waitForIdle()
        assertEquals("wide again", 1, word())
        offline.value = true
        composeRule.waitForIdle()
        assertEquals("Offline takes the word's room", 0, word())
    }

    @Test
    fun `a cover's Pin menu acts once and stays inside a sideways phone's window`() {
        var toggles = 0
        window.value = BoxloreTestWindows.PHONE_LAND
        composeRule.setContent {
            CompositionLocalProvider(LocalBoxloreWindowLayout provides window.value) {
                BoxLoreTheme(dynamicColor = false) {
                    Box(Modifier.size(915.dp, 412.dp)) {
                        Row(Modifier.fillMaxSize()) {
                            shows.forEach { show -> SelectorCover(show, null, isSelected = false, onClick = {}, pin = CoverPin(onToggle = { toggles++ })) }
                        }
                    }
                }
            }
        }
        composeRule.onAllNodesWithTag("home_show_selector_${shows.last().id}").onFirst().performSemanticsAction(SemanticsActions.OnLongClick)
        composeRule.waitForIdle()
        // Screen positions: the menu is a popup window of its own.
        val node = composeRule.onAllNodesWithTag("home_pin_menu").onFirst().fetchSemanticsNode()
        val screen = composeRule.onAllNodesWithTag("home_show_selector_${shows.first().id}").onFirst().fetchSemanticsNode().positionOnScreen
        val left = node.positionOnScreen.x - screen.x
        val top = node.positionOnScreen.y - screen.y
        assertTrue("The Pin menu at $left,$top leaves the window", left >= -0.5f && left + node.size.width <= 915.5f && top + node.size.height <= 412.5f)
        composeRule.onNode(hasText("Pin show") and hasAnyAncestor(hasTestTag("home_pin_menu"))).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(1, toggles)
    }
}
