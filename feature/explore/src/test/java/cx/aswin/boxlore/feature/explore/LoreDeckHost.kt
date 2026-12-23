package cx.aswin.boxlore.feature.explore

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.component.appBottomChromeContentPadding
import cx.aswin.boxlore.core.designsystem.layout.BoxloreLayoutBounds
import cx.aswin.boxlore.core.designsystem.layout.BoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxlorePaneBounds
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxlorePaneWidth
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.theme.ArtworkNavigationColors
import cx.aswin.boxlore.core.designsystem.theme.ArtworkNavigationEntry
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import cx.aswin.boxlore.core.designsystem.theme.LocalArtworkNavigationColors
import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.core.playback.PlaybackRepository
import cx.aswin.boxlore.core.playback.PlayerState
import cx.aswin.boxlore.core.testing.BoxloreTestWindows
import cx.aswin.boxlore.core.testing.PhoneGoldenRule
import cx.aswin.boxlore.feature.explore.lore.LORE_QUESTION_TAG
import kotlinx.coroutines.flow.MutableStateFlow
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockingDetails
import org.mockito.Mockito.`when`

/**
 * The real [LearnScreen] over a stand-in ViewModel whose deck moves as the real one does, in a test
 * window that tests can change while it runs: [window], the shell's [pane] (null for a page filling
 * the window), the text [fontScale] and the screen's [state].
 */
internal class LoreDeckHost(private val fixture: PhoneGoldenRule) {
    val window = mutableStateOf(BoxloreTestWindows.PHONE)
    val pane = mutableStateOf<BoxloreLayoutBounds?>(null)
    val fontScale = mutableFloatStateOf(1f)
    val state = MutableStateFlow<LearnUiState>(LearnUiState.Success(cards()))
    val playerState = MutableStateFlow(PlayerState())

    /** The colours the page lends the app's navigation bar. */
    val navigation = ArtworkNavigationColors()
    val viewModel: LearnViewModel = mock(LearnViewModel::class.java)
    val openedEpisodes = mutableListOf<String>()
    val queuedEpisodes = mutableListOf<String>()
    var historyOpened = 0
        private set

    /** What moving on does to the deck; a test can have a new one arrive at that moment instead. */
    var moveOn: () -> Unit = ::toNext

    fun toNext() {
        val deck = state.value as LearnUiState.Success
        state.value = deck.copy(questionsStack = deck.questionsStack.drop(1), passed = deck.passed + deck.questionsStack.first())
    }

    /** [chrome] goes over the page, where the app has its navigation bar. */
    fun render(miniPlayer: Boolean = false, dark: Boolean = false, chrome: @Composable BoxScope.() -> Unit = {}) {
        `when`(viewModel.uiState).thenReturn(state)
        doAnswer { moveOn() }.`when`(viewModel).nextCuriosity(any() ?: cards().first())
        doAnswer {
            val deck = state.value as LearnUiState.Success
            // Nothing to go back to leaves the deck as it is, like the real one.
            deck.passed.lastOrNull()?.let { state.value = deck.copy(questionsStack = listOf(it) + deck.questionsStack, passed = deck.passed.dropLast(1)) }
        }.`when`(viewModel).previousCuriosity()
        val playback = mock(PlaybackRepository::class.java)
        `when`(playback.playerState).thenReturn(playerState)
        fixture.prepare()
        // The arrows and the loading shape never stop moving, so tests move time themselves.
        fixture.compose.mainClock.autoAdvance = false
        fixture.compose.setContent {
            val size = window.value
            val bounds = pane.value
            val width = bounds?.width ?: size.widthDp
            val height = bounds?.height ?: size.heightDp
            CompositionLocalProvider(
                LocalBoxloreWindowLayout provides size,
                LocalBoxlorePaneWidth provides width,
                LocalBoxlorePaneBounds provides bounds,
                LocalDensity provides Density(LocalDensity.current.density, fontScale.floatValue),
                LocalArtworkNavigationColors provides navigation,
            ) {
                BoxLoreTheme(darkTheme = dark, dynamicColor = false) {
                    Box(Modifier.requiredSize(width.dp, height.dp).testTag(ROOT)) {
                        ArtworkNavigationEntry(ENTRY) {
                            LearnScreen(
                                viewModel = viewModel,
                                playbackRepository = playback,
                                bottomContentPadding = appBottomChromeContentPadding(isMiniPlayerVisible = miniPlayer),
                                onEpisodeClick = { openedEpisodes += it.id },
                                onQueueEpisode = { queuedEpisodes += it.id },
                                onNavigateToHistory = { historyOpened++ },
                            )
                        }
                        chrome()
                    }
                }
            }
        }
        settle()
    }

    fun show(next: LearnUiState) {
        state.value = next
        settle()
    }

    fun settle() {
        repeat(2) {
            Snapshot.sendApplyNotifications()
            fixture.compose.mainClock.advanceTimeBy(SETTLE_MS)
            fixture.compose.waitForIdle()
        }
    }

    fun moveTo(next: BoxloreWindowLayout, nextPane: BoxloreLayoutBounds? = null) {
        fixture.compose.runOnUiThread {
            window.value = next
            pane.value = nextPane
        }
        settle()
    }

    fun play(id: String, positionMs: Long = 0L, durationMs: Long = 0L) {
        playerState.value = PlayerState(currentEpisode = Episode(id = id, title = "", description = "", audioUrl = ""), isPlaying = true, position = positionMs, duration = durationMs)
        settle()
    }

    /** The player holds episode [id] in its queue, with nothing playing. */
    fun queue(id: String) {
        playerState.value = PlayerState(queue = listOf(Episode(id = id, title = "", description = "", audioUrl = "")))
        settle()
    }

    fun rootBounds(): DpRect = bounds(node(ROOT))

    fun node(tag: String): SemanticsNodeInteraction = fixture.compose.onNode(hasTestTag(tag))

    fun exists(tag: String): Boolean = fixture.compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    /** Whether [tag] is on the page now, not only kept ready behind it. */
    fun shows(tag: String): Boolean = fixture.compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().any { it.layoutInfo.isPlaced }

    fun question(): SemanticsNodeInteraction = fixture.compose.onNode(hasTestTag(LORE_QUESTION_TAG))

    fun assertQuestion(index: Int) {
        question().assertTextContains(questionAt(index))
    }

    fun described(id: Int): SemanticsNodeInteraction = fixture.compose.onNode(hasContentDescription(string(id)))

    fun string(id: Int): String = fixture.compose.activity.getString(id)

    fun bounds(node: SemanticsNodeInteraction): DpRect = with(fixture.compose.density) {
        val rect = node.fetchSemanticsNode().boundsInRoot
        DpRect(rect.left.toDp(), rect.top.toDp(), rect.right.toDp(), rect.bottom.toDp())
    }

    fun calls(name: String): Int = mockingDetails(viewModel).invocations.count { it.method.name == name }

    /** The episodes the screen last said the player holds. */
    fun heldByPlayer(): Any? = mockingDetails(viewModel).invocations.last { it.method.name == "onPlayerHolds" }.arguments.first()

    companion object {
        const val ROOT = "lore_test_root"
        const val ENTRY = "lore_test_entry"
        private const val SETTLE_MS = 800L
        private val Words = listOf("Why", "How", "Who", "What")

        fun questionAt(index: Int) = "${Words[index]} do familiar places feel different when we return?"

        /** Four cards, each with its own question, so the one on screen can be told apart. */
        fun cards(question: (Int) -> String = ::questionAt, explanation: String? = "Discover how memory and attention shape the places we call home.") =
            List(4) { index ->
                LearnCuriosityCard(
                    "episode-$index", question(index), explanation, 8, "How we find our way", "Curious world",
                    PhoneGoldenRule.ARTWORK_URL, PhoneGoldenRule.ARTWORK_URL, "1", null, 3_600, null,
                )
            }
    }
}
