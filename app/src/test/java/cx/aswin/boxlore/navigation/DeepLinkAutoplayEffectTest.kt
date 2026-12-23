package cx.aswin.boxlore.navigation

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.media3.session.MediaController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navDeepLink
import cx.aswin.boxlore.core.domain.ports.LocalCatalogPort
import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.core.playback.PlaybackRepository
import cx.aswin.boxlore.core.playback.PlayerState
import cx.aswin.boxlore.core.playback.QueueManager
import cx.aswin.boxlore.feature.info.EpisodeInfoUiState
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockingDetails
import org.mockito.Mockito.`when`
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A link with a time starts its episode at that time, in one step with the start, and only once: the
 * page's state follows the player's position, so a link run again would keep pulling it back.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class DeepLinkAutoplayEffectTest {
    @get:Rule val compose = createComposeRule()
    private val restoration by lazy { StateRestorationTester(compose) }

    private val episode = Episode("-9", "Episode", "", "https://cdn.example/9.mp3", podcastId = "920666")
    private val loaded = EpisodeInfoUiState.Success(episode, podcastId = "920666", podcastTitle = "Show", requestedEpisodeId = "5001")
    private var page by mutableStateOf<EpisodeInfoUiState>(EpisodeInfoUiState.Loading)
    private var seconds by mutableStateOf(90L)

    private val playerState = MutableStateFlow(PlayerState())
    private val playbackRepository = mock(PlaybackRepository::class.java)
    private val queueManager = mock(QueueManager::class.java)

    /** The start time of each play the link asked for. */
    private val plays get() = mockingDetails(queueManager).invocations.filter { it.method.name == "playEpisode" }.map { it.arguments.last() }

    /** The place of each move within the loaded episode, and whether it also plays. */
    private val seeks get() = mockingDetails(playbackRepository).invocations.filter { it.method.name == "seekTo" }.map { it.arguments.toList() }

    @Before fun setUp() {
        `when`(playbackRepository.playerState).thenReturn(playerState)
    }

    @Test fun `another episode's link starts at its time once, however the page changes while it plays`() {
        playerHolds(items = 1, shown = Episode("7", "Other", "", "https://cdn.example/7.mp3"))
        openLink()
        assertEquals(listOf<Any?>(90_000L), plays)

        playerHolds(items = 1, shown = episode)
        playAndPause()
        restoration.emulateSavedInstanceStateRestore()
        compose.waitForIdle()

        assertEquals("the start carries the time", listOf<Any?>(90_000L), plays)
        assertEquals("nothing pulls the episode back", emptyList<Any?>(), seeks)
    }

    @Test fun `the link of the loaded episode moves it once, and the next link moves it again`() {
        playerHolds(items = 1, shown = episode)
        openLink()
        playAndPause()
        assertEquals(listOf(listOf<Any?>(90_000L, true)), seeks)

        seconds = 200L
        playAndPause()

        assertEquals(listOf(listOf<Any?>(90_000L, true), listOf<Any?>(200_000L, true)), seeks)
        assertEquals(emptyList<Any?>(), plays)
    }

    @Test fun `an episode shown from last time but not loaded is started at the link's time`() {
        playerHolds(items = 0, shown = episode)
        openLink()

        assertEquals(listOf<Any?>(90_000L), plays)
        assertEquals(emptyList<Any?>(), seeks)
    }

    @Test fun `a link that does not play leaves another episode where it is`() {
        playerHolds(items = 1, shown = Episode("7", "Other", "", "https://cdn.example/7.mp3"))
        openLink(autoplay = "false")
        playAndPause()

        assertEquals(emptyList<Any?>(), seeks)
        assertEquals(emptyList<Any?>(), plays)
    }

    @Test fun `a link that does not play moves its own episode, shown but not loaded, without starting it`() {
        playerHolds(items = 0, shown = episode)
        openLink(autoplay = "false")

        assertEquals(listOf(listOf<Any?>(90_000L, false)), seeks)
        assertEquals(emptyList<Any?>(), plays)
    }

    @Test fun `tapping the same link again runs it again on the page it opened, but a cold start runs it once`() {
        lateinit var navigation: TabletDetailNavigation
        var runs = 0
        restoration.setContent {
            navigation = rememberTabletDetailNavigation(rememberNavController())
            NavHost(navigation.primary, startDestination = "home") {
                composable("home") {}
                composable("episode/{id}", deepLinks = listOf(navDeepLink { uriPattern = "boxlore://episode/{id}?t={t}" })) { entry ->
                    DeepLinkAutoplayEffect(loaded, entry.linkRepeats()) {
                        runs++
                        true
                    }
                }
            }
        }
        val link = Uri.parse("boxlore://episode/5001?t=90")
        fun tapLink() {
            compose.runOnUiThread { navigation.handleDeepLink(Intent(Intent.ACTION_VIEW, link)) }
            compose.waitForIdle()
        }
        compose.waitForIdle()

        tapLink()
        assertEquals(1, runs)
        tapLink()
        assertEquals("tapped again", 2, runs)
        restoration.emulateSavedInstanceStateRestore()
        compose.waitForIdle()
        assertEquals("the screen was rebuilt", 2, runs)

        // On a cold start Navigation opens the link's page itself, and the router then hands it the same link.
        compose.runOnUiThread {
            navigation.primary.popBackStack("home", inclusive = false)
            navigation.primary.handleDeepLink(Intent(Intent.ACTION_VIEW, link).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        }
        compose.waitForIdle()
        tapLink()
        assertEquals("cold start", 3, runs)
        tapLink()
        assertEquals("tapped again after a cold start", 4, runs)
        assertEquals(listOf("home", "episode/{id}"), navigation.primary.currentBackStack.value.mapNotNull { it.destination.route })
    }

    private fun playerHolds(items: Int, shown: Episode) {
        val controller = mock(MediaController::class.java)
        `when`(controller.mediaItemCount).thenReturn(items)
        `when`(playbackRepository.controller).thenReturn(controller)
        playerState.value = PlayerState(currentEpisode = shown)
    }

    private fun openLink(autoplay: String = "true") {
        val catalog = mock(LocalCatalogPort::class.java)
        restoration.setContent {
            DeepLinkAutoplayEffect(page, "5001", seconds) { success ->
                autoplayDeepLinkEpisodeIfNeeded(playbackRepository, queueManager, catalog, "5001", autoplay = autoplay, t = seconds, start = null, success = success)
            }
        }
        compose.waitForIdle()
        page = loaded
        compose.waitForIdle()
    }

    /** What the page's state does as its episode plays on and is paused. */
    private fun playAndPause() {
        listOf(90_500L to true, 91_000L to true, 91_200L to false).forEach { (positionMs, isPlaying) ->
            page = loaded.copy(resumePositionMs = positionMs, isPlaying = isPlaying)
            compose.waitForIdle()
        }
    }
}
