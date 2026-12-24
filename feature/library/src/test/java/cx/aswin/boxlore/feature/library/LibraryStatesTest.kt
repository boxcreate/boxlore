package cx.aswin.boxlore.feature.library

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import cx.aswin.boxlore.core.testing.BoxloreTestWindows
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.`when`
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Loading shows the page's outline only after a moment, and empty pages show their section mark
 * with a button that stays reachable in short windows.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1000dp-h1000dp-mdpi", application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LibraryStatesTest {
    @get:Rule val compose = createComposeRule()

    private val fixtures = LibraryCaptureFixtures
    private val window = mutableStateOf(BoxloreTestWindows.PHONE)

    @Test
    fun `the loading hub already has its layers, in the places they keep once loaded`() {
        val state = mutableStateOf<LibraryUiState>(LibraryUiState.Loading)
        val opened = mutableListOf<String>()
        compose.setContent {
            CompositionLocalProvider(LocalBoxloreWindowLayout provides window.value) {
                BoxLoreTheme(dynamicColor = false) {
                    Box(Modifier.size(window.value.widthDp.dp, window.value.heightDp.dp)) {
                        LibraryContent(state.value, { opened += "liked" }, {}, {}, {}, playlists = LibraryPlaylistsCard(onClick = {}))
                    }
                }
            }
        }
        val keys = with(LibraryHubKeys) { listOf(SUBSCRIPTIONS, LIKED, DOWNLOADS, HISTORY, PLAYLISTS) }
        fun tops() = keys.map { compose.onNodeWithTag(LIBRARY_LAYER_TAG + it).fetchSemanticsNode().positionInRoot.y }
        for (step in listOf(BoxloreTestWindows.PHONE, BoxloreTestWindows.TABLET)) {
            compose.runOnIdle {
                window.value = step
                state.value = LibraryUiState.Loading
            }
            compose.onNodeWithTag(LIBRARY_LOADING_TAG).assertIsDisplayed()
            // Nothing says a section is empty before it is known to be.
            compose.onNodeWithTag(LIBRARY_LAYER_MARK_TAG, useUnmergedTree = true).assertDoesNotExist()
            val loading = tops()
            compose.runOnIdle { state.value = fixtures.loaded() }
            assertEquals(loading, tops())
        }
        compose.onNodeWithTag(LIBRARY_LAYER_TAG + LibraryHubKeys.LIKED).performClick()
        assertEquals(listOf("liked"), opened)
    }

    @Test
    fun `an empty Liked page shows its mark and keeps Find podcasts reachable in short windows`() {
        var explored = 0
        compose.setContent {
            CompositionLocalProvider(LocalBoxloreWindowLayout provides window.value) {
                BoxLoreTheme(dynamicColor = false) {
                    Box(Modifier.size(window.value.widthDp.dp, window.value.heightDp.dp)) {
                        LikedEpisodesScreen(fixtures.viewModel(LibraryUiState.Success()), {}, { explored++ }, { _, _ -> })
                    }
                }
            }
        }
        for (step in listOf(BoxloreTestWindows.PHONE_LAND, BoxloreTestWindows.SPLIT_HALF, BoxloreTestWindows.PHONE)) {
            compose.runOnIdle { window.value = step }
            compose.onNodeWithTag(LIBRARY_EMPTY_ICON_TAG, useUnmergedTree = true).assertExists()
            compose.onNodeWithText("Find podcasts").performScrollTo().assertIsDisplayed()
        }
        compose.onNodeWithText("Find podcasts").performClick()
        assertEquals(1, explored)
    }

    @Test
    fun `a Liked page that fails to load says so, and Play all shows only while an episode can be queued`() {
        val state = MutableStateFlow<LibraryUiState>(LibraryUiState.Error("offline"))
        val vm = fixtures.viewModel(LibraryUiState.Success())
        `when`(vm.uiState).thenReturn(state)
        compose.setContent {
            CompositionLocalProvider(LocalBoxloreWindowLayout provides BoxloreTestWindows.PHONE) {
                BoxLoreTheme(dynamicColor = false) {
                    LikedEpisodesScreen(vm, {}, {}, { _, _ -> }, onPlayEpisodes = { _, _ -> })
                }
            }
        }
        compose.onNodeWithText("Error loading library").assertExists()
        compose.onNodeWithTag(LIBRARY_SKELETON_TAG, useUnmergedTree = true).assertDoesNotExist()

        compose.runOnIdle { state.value = LibraryUiState.Success(likedEpisodes = fixtures.liked(3).map { it.copy(isCompleted = true) }) }
        compose.waitForIdle()
        compose.onNodeWithTag(LIKED_PLAY_ALL_TAG).assertDoesNotExist()
        compose.runOnIdle { state.value = LibraryUiState.Success(likedEpisodes = fixtures.liked(3)) }
        compose.waitForIdle()
        compose.onNodeWithTag(LIKED_PLAY_ALL_TAG).assertExists()
    }
}
