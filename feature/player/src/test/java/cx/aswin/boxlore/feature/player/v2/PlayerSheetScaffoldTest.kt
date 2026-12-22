package cx.aswin.boxlore.feature.player.v2

import android.app.Application
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.component.NavigationStyle
import cx.aswin.boxlore.core.designsystem.component.appMiniPlayerTopOffset
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import cx.aswin.boxlore.core.downloads.DownloadRepository
import cx.aswin.boxlore.core.playback.PlaybackRepository
import cx.aswin.boxlore.core.playback.PlayerState
import cx.aswin.boxlore.core.prefs.FullPlayerStyle
import cx.aswin.boxlore.core.prefs.UserPreferencesRepository
import cx.aswin.boxlore.core.testing.TestFixtures
import cx.aswin.boxlore.feature.player.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The phone sheet keeps the listener's open or closed choice while the window rotates or the shell re-hosts it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class PlayerSheetScaffoldTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val episode = TestFixtures.episode(title = "A curious journey")
    private val store = PlayerPresentationStore()
    private val windowHeight = mutableStateOf(PORTRAIT)
    private val shown = mutableStateOf(true)

    // A page under the player with its own Back, as Settings and Echo have; it opens after the sheet is composed.
    private val pageOpen = mutableStateOf(false)
    private var pageBacks = 0

    // Mirrors the app shell: a notification's request reaches the sheet until the sheet reports it handled.
    private val openRequest = mutableLongStateOf(0L)
    private val handledRequest = mutableLongStateOf(0L)
    private val handled = mutableListOf<Long>()

    @Test
    fun `rotating either way keeps the sheet where the listener left it`() {
        render()
        rotate(expanded = false)
        compose.onNodeWithText(episode.title).performClick()
        compose.waitForIdle()
        assertTrue(store.expanded)
        rotate(expanded = true)
    }

    @Test
    fun `an open request from outside expands the sheet once and is not replayed`() {
        render()
        compose.runOnIdle { openRequest.longValue = 1_000L }
        compose.waitForIdle()
        assertTrue("The notification tap opens the player", store.expanded)
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        assertFalse(store.expanded)

        // Phone to tablet and back removes the phone sheet and composes it again.
        compose.runOnIdle { shown.value = false }
        compose.waitForIdle()
        compose.runOnIdle { shown.value = true }
        compose.waitForIdle()
        assertFalse("A handled request never reopens the player", store.expanded)
        rotate(expanded = false)
        assertEquals(listOf(1_000L), handled)

        compose.runOnIdle { openRequest.longValue = 2_000L }
        compose.waitForIdle()
        assertTrue("A later tap opens the player again", store.expanded)
        assertEquals(listOf(1_000L, 2_000L), handled)
    }

    @Test
    fun `a sheet removed before its expansion settles leaves the request to the next sheet`() {
        render()
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { openRequest.longValue = 1_000L }
        Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeBy(EXPANSION_UNDER_WAY_MS)
        assertFalse("The sheet is still opening", store.expanded)
        assertTrue("The request stays pending while the sheet is still opening", handled.isEmpty())

        // A rotation or window change replaces the sheet mid-expansion.
        compose.runOnUiThread { shown.value = false }
        Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeByFrame()
        assertTrue(handled.isEmpty())
        compose.runOnUiThread { shown.value = true }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertTrue("The notification tap still opens the player", store.expanded)
        assertEquals(listOf(1_000L), handled)
    }

    @Test
    fun `Back closes the open player before a page opened under it, across rotations`() {
        render()
        compose.runOnIdle { pageOpen.value = true }
        compose.waitForIdle()
        compose.onNodeWithText(episode.title).performClick()
        compose.waitForIdle()
        assertTrue(fullPlayerShown())
        rotate(expanded = true)
        // The player's own layers still close before the player.
        compose.runOnIdle { store.ui.showInlineTranscript = true }
        compose.waitForIdle()
        back()
        assertFalse(store.ui.showInlineTranscript)
        assertTrue(fullPlayerShown())
        back()
        assertFalse(fullPlayerShown())
        assertEquals("The page under the player stays", 0, pageBacks)
        back()
        assertEquals(1, pageBacks)
    }

    @Test
    fun `a back swipe moves the player while an opening or let-go spring is still settling`() {
        // Reported: the player barely answered a back swipe, and sometimes not at all.
        render()
        compose.onNodeWithText(episode.title).performClick()
        compose.waitForIdle()
        val open = collapseButtonTop()
        back()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText(episode.title).performClick()
        compose.mainClock.advanceTimeBy(NEARLY_OPEN_MS)
        val dispatcher = compose.activity.onBackPressedDispatcher
        listOf("just after opening", "just after a swipe was let go").forEach { moment ->
            swipeBackTo(0.5f)
            val pulled = collapseButtonTop()
            assertTrue("$moment the player follows the finger: $open -> $pulled", pulled - open > 40f)
            compose.mainClock.advanceTimeBy(NEARLY_OPEN_MS)
            assertEquals("$moment the player stays under a still finger", pulled, collapseButtonTop(), 2f)
            compose.runOnUiThread { dispatcher.dispatchOnBackCancelled() }
            compose.mainClock.advanceTimeBy(NEARLY_OPEN_MS)
        }
        swipeBackTo(0.5f)
        compose.runOnUiThread { dispatcher.onBackPressed() }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertFalse("letting go past the edge closes it", fullPlayerShown() || store.expanded)
    }

    private fun swipeBackTo(progress: Float) {
        val dispatcher = compose.activity.onBackPressedDispatcher
        compose.runOnUiThread { dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 0f, 0f, BackEventCompat.EDGE_LEFT)) }
        compose.mainClock.advanceTimeByFrame()
        compose.runOnUiThread { dispatcher.dispatchOnBackProgressed(BackEventCompat(0f, 0f, progress, BackEventCompat.EDGE_LEFT)) }
        repeat(3) { compose.mainClock.advanceTimeByFrame() }
    }

    private fun collapseButtonTop(): Float =
        compose.onNodeWithContentDescription(compose.activity.getString(R.string.player_collapse)).getUnclippedBoundsInRoot().top.value

    @Test
    fun `the host closing the full player collapses the sheet, as a link opening a page does`() {
        render()
        compose.onNodeWithText(episode.title).performClick()
        compose.waitForIdle()
        rotate(expanded = true)
        compose.runOnIdle {
            store.expanded = false
            pageOpen.value = true
        }
        compose.waitForIdle()
        assertFalse(fullPlayerShown())
        rotate(expanded = false)
        assertFalse(fullPlayerShown())
        back()
        assertEquals("Back leaves the page the link opened", 1, pageBacks)
        // The mini player opens it again.
        reopenFromMiniPlayer()
        // Back cutting a close short closes the player, and the host's next close still applies.
        cutShortHostClose { compose.activity.onBackPressedDispatcher.onBackPressed() }
        assertFalse(fullPlayerShown() || store.expanded)
        reopenFromMiniPlayer()
        compose.runOnIdle { store.expanded = false }
        compose.waitForIdle()
        assertFalse("A later link still closes the player", fullPlayerShown())
        // An open request cutting a close short keeps the player open, and the host's next close still applies.
        reopenFromMiniPlayer()
        cutShortHostClose { openRequest.longValue = 3_000L }
        assertTrue(fullPlayerShown() && store.expanded)
        compose.runOnIdle { store.expanded = false }
        compose.waitForIdle()
        assertFalse(fullPlayerShown())
    }

    private fun reopenFromMiniPlayer() {
        compose.onNodeWithText(episode.title).performClick()
        compose.waitForIdle()
        assertTrue(fullPlayerShown() && store.expanded)
    }

    /** The host closes the player, as a link does, and [takeOver] acts while the sheet is still closing. */
    private fun cutShortHostClose(takeOver: () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { store.expanded = false }
        Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeBy(EXPANSION_UNDER_WAY_MS)
        assertTrue("The sheet is still closing", fullPlayerShown())
        compose.runOnUiThread(takeOver)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
    }

    private fun back() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    /** Whether the full player shows: its collapse button is on screen only while it does. */
    private fun fullPlayerShown() = compose.onAllNodesWithContentDescription(compose.activity.getString(R.string.player_collapse)).fetchSemanticsNodes().isNotEmpty()

    private fun rotate(expanded: Boolean) {
        listOf(LANDSCAPE, PORTRAIT, LANDSCAPE, PORTRAIT).forEach { height ->
            compose.runOnIdle { windowHeight.value = height }
            compose.waitForIdle()
            assertEquals("Window height $height", expanded, store.expanded)
        }
    }

    private fun render() {
        val playback = mock(PlaybackRepository::class.java)
        `when`(playback.playerState).thenReturn(
            MutableStateFlow(PlayerState(currentEpisode = episode, currentPodcast = TestFixtures.podcast(), duration = 3_600_000L)),
        )
        val downloads = mock(DownloadRepository::class.java)
        `when`(downloads.isDownloaded(episode.id)).thenReturn(flowOf(false))
        `when`(downloads.isDownloading(episode.id)).thenReturn(flowOf(false))
        val prefs = mock(UserPreferencesRepository::class.java)
        `when`(prefs.fullPlayerStyleStream).thenReturn(flowOf(FullPlayerStyle.STANDARD))
        `when`(prefs.cachedFullPlayerStyle).thenReturn(FullPlayerStyle.STANDARD)
        `when`(prefs.sameShowQueueOnlyStream).thenReturn(flowOf(false))
        `when`(prefs.hasSeenSwipeDismissTip).thenReturn(flowOf(true))
        `when`(prefs.hasSeenSwipeMinimizeTip).thenReturn(flowOf(true))
        compose.setContent {
            CompositionLocalProvider(LocalPlayerPresentationStore provides store) {
                BoxLoreTheme(dynamicColor = false) {
                    Box(Modifier.fillMaxSize()) {
                        if (pageOpen.value) {
                            BackHandler {
                                pageBacks++
                                pageOpen.value = false
                            }
                        }
                        if (shown.value) {
                            val height = windowHeight.value
                            PlayerSheetScaffold(
                                playback,
                                downloads,
                                prefs,
                                PlayerSheetLayout(
                                    collapsedTargetY = with(LocalDensity.current) { appMiniPlayerTopOffset(NavigationStyle.Floating, height, 24.dp).toPx() },
                                    containerHeight = height + 74.dp,
                                    expandTrigger = openRequest.longValue.takeIf { it != handledRequest.longValue } ?: 0L,
                                ),
                                PlayerSheetActions(
                                    onExpandRequestHandled = { request ->
                                        handled += request
                                        handledRequest.longValue = request
                                    },
                                ),
                            )
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private companion object {
        val PORTRAIT = 914.dp
        val LANDSCAPE = 411.dp
        const val EXPANSION_UNDER_WAY_MS = 64L

        /** Long enough for the sheet to look settled, while its spring still runs for about another half second. */
        const val NEARLY_OPEN_MS = 480L
    }
}
