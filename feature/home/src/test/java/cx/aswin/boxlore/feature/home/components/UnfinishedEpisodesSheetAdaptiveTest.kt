package cx.aswin.boxlore.feature.home.components

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import cx.aswin.boxlore.core.playback.UnfinishedEpisode
import cx.aswin.boxlore.core.playback.UnfinishedTidyUpAction
import cx.aswin.boxlore.core.playback.UnfinishedTidyUpUndo
import cx.aswin.boxlore.core.testing.BoxloreTestWindows
import cx.aswin.boxlore.feature.home.R
import cx.aswin.boxlore.feature.home.TidyUpMessage
import cx.aswin.boxlore.feature.home.TidyUpSnack
import cx.aswin.boxlore.feature.home.UnfinishedTidyUpUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The unfinished episodes list: a sheet on phones, a centred dialog on wide windows. Crossing the
 * 840dp width and the 480dp height both ways keeps the list open, its place and the pending Undo;
 * swipes and TalkBack actions reach the row's action once.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1300dp-h1300dp-mdpi", application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UnfinishedEpisodesSheetAdaptiveTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val window = mutableStateOf(BoxloreTestWindows.PHONE)
    private val episodes = List(14) { index ->
        UnfinishedEpisode("ep-$index", "show", "Episode $index of a show with a long name", "Show", null, null, 60_000L, 600_000L, lastPlayedAt = 1_000L + index)
    }
    private val ui = mutableStateOf(UnfinishedTidyUpUi(episodes = episodes, totalRemainingMs = 14 * 540_000L, listOpen = true, showSwipeHint = true))
    private var closes = 0
    private var markAlls = 0
    private val acts = mutableListOf<Triple<String, UnfinishedTidyUpAction, Boolean>>()
    private val undos = mutableListOf<Long>()
    private val dones = mutableListOf<Long>()

    private fun text(id: Int): String = compose.activity.getString(id)

    private fun archived() = text(R.string.home_unfinished_archived_one)

    private fun render() {
        compose.setContent {
            val layout = window.value
            CompositionLocalProvider(LocalBoxloreWindowLayout provides layout) {
                BoxLoreTheme(darkTheme = false, dynamicColor = false) {
                    Box(Modifier.requiredSize(layout.widthDp.dp, layout.heightDp.dp)) {
                        // Held above the sheet, as Home holds them.
                        val listState = rememberLazyListState()
                        val snackbar = remember { SnackbarHostState() }
                        UnfinishedEpisodesSheet(
                            ui = ui.value,
                            listState = listState,
                            snackbarHostState = snackbar,
                            actions = UnfinishedListActions(
                                onClose = { closes++ },
                                onAct = { id, action, bySwipe -> acts += Triple(id, action, bySwipe) },
                                onMarkAll = { markAlls++ },
                                onStartAllOver = {},
                                onUndo = { undos += it },
                                onSnackDone = { dones += it },
                            ),
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun `the list keeps its place and pending Undo across 840dp and 480dp both ways`() {
        render()
        // Row ep-10 at the top of the list, so a shorter list in another window still shows it while the place is kept.
        compose.onNodeWithTag(UNFINISHED_LIST_TAG).performScrollToKey("ep-10")
        val snack = TidyUpSnack(7L, TidyUpMessage.ARCHIVED_ONE, 1, UnfinishedTidyUpUndo(UnfinishedTidyUpAction.NOT_FOR_ME, episodes.take(1)))
        ui.value = ui.value.copy(listSnack = snack)
        compose.waitForIdle()
        compose.onNodeWithText(archived()).assertIsDisplayed()

        val windows = with(BoxloreTestWindows) { listOf(W841, W839, W841, W839, W900_H480, W900_H479, W900_H480, W900_H479, PHONE) }
        for (layout in windows) {
            window.value = layout
            compose.waitForIdle()
            val label = "${layout.widthDp}x${layout.heightDp}"
            runCatching { compose.onNodeWithTag("${UNFINISHED_ROW_TAG_PREFIX}ep-10").assertIsDisplayed() }.onFailure { throw AssertionError("$label: the row left the screen", it) }
            runCatching { compose.onNodeWithText(archived()).assertIsDisplayed() }.onFailure { throw AssertionError("$label: the Undo left the screen", it) }
            assertEquals("$label: the list closed", 0, closes)
            assertTrue("$label: the Undo was dropped", dones.isEmpty() && undos.isEmpty())
        }

        // After every window change, the snackbar's Undo still reaches the same pending Undo.
        compose.onNodeWithText(text(R.string.home_unfinished_undo)).performClick()
        compose.waitForIdle()
        assertEquals(listOf(7L), undos)

        compose.onNodeWithTag(UNFINISHED_LIST_MARK_ALL_TAG).performClick()
        assertEquals(1, markAlls)
    }

    @Test
    fun `swipes and TalkBack actions reach a row's action once`() {
        render()
        compose.onNodeWithTag("${UNFINISHED_ROW_TAG_PREFIX}ep-0").performTouchInput { swipeRight() }
        compose.waitForIdle()
        compose.onNodeWithTag("${UNFINISHED_ROW_TAG_PREFIX}ep-1").performTouchInput { swipeLeft() }
        compose.waitForIdle()
        assertEquals(
            listOf(Triple("ep-0", UnfinishedTidyUpAction.MARK_PLAYED, true), Triple("ep-1", UnfinishedTidyUpAction.NOT_FOR_ME, true)),
            acts,
        )

        val talkBack = compose.onNodeWithTag("${UNFINISHED_ROW_TAG_PREFIX}ep-2").fetchSemanticsNode().config[SemanticsActions.CustomActions]
        talkBack.single { it.label == text(R.string.home_unfinished_start_over) }.action()
        assertEquals(Triple("ep-2", UnfinishedTidyUpAction.START_OVER, false), acts.last())
        assertEquals(
            listOf(R.string.home_unfinished_mark_played, R.string.home_unfinished_start_over, R.string.home_unfinished_not_for_me).map(::text),
            talkBack.map { it.label },
        )
    }
}
