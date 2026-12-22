package cx.aswin.boxlore.feature.explore

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import cx.aswin.boxlore.core.catalog.PodcastRepository
import cx.aswin.boxlore.core.network.model.CuratedCuriosityResponseDto
import cx.aswin.boxlore.core.network.model.DailyCuriosityDto
import cx.aswin.boxlore.core.network.model.EpisodeItem
import cx.aswin.boxlore.core.ranking.RankingFeedbackRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentMatchers.anyBoolean
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Moving through the Lore deck: on, back, past a queued question and off the end. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LearnDeckTurnTest {
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val store = LearnCuriosityHistoryStore(application)
    private val repository = mock(PodcastRepository::class.java)

    /** The server's pages; a missing one couldn't be read. */
    private var pages = mapOf<Int, List<Long>>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        store.clearAll()
        runBlocking {
            `when`(repository.getCuratedCuriosity(anyInt(), anyBoolean())).thenAnswer { call ->
                pages[call.getArgument<Int>(0)]?.let { ids -> CuratedCuriosityResponseDto(questionsStack = ids.map(::question)) }
            }
        }
    }

    @After
    fun tearDown() {
        store.clearAll()
        Dispatchers.resetMain()
    }

    @Test
    fun `next puts a question in the history and back takes it out again`() {
        val model = model(1 to listOf(1, 2, 3, 4, 5, 6), 2 to emptyList())
        val (first, second) = model.deck().questionsStack

        model.nextCuriosity(first)
        assertEquals(second, model.deck().questionsStack.first())
        assertEquals(listOf(first), model.deck().passed)
        assertEquals(LearnHistoryAction.DISMISS, store.getEntries().single().action)

        model.previousCuriosity()
        assertEquals(listOf(first, second), model.deck().questionsStack.take(2))
        assertTrue(model.deck().passed.isEmpty())
        assertTrue(store.getEntries().isEmpty() && store.getDismissedIds().isEmpty())

        // There is nothing before the first question.
        model.previousCuriosity()
        assertEquals(first, model.deck().questionsStack.first())
    }

    @Test
    fun `a queued question stays on screen and stays queued when moved past and back`() {
        val model = model(1 to listOf(1, 2, 3, 4, 5, 6), 2 to emptyList())
        val first = model.deck().questionsStack.first()

        model.queueCuriosity(first)
        assertEquals(first, model.deck().questionsStack.first())
        model.nextCuriosity(first)
        model.previousCuriosity()

        assertEquals(first, model.deck().questionsStack.first())
        assertTrue(store.isQueued(first.episodeId))
    }

    @Test
    fun `moving past the last question says so once the list has ended`() {
        val model = model(1 to listOf(1, 2), 2 to emptyList())
        repeat(2) { model.nextCuriosity(model.deck().questionsStack.first()) }
        assertEquals(LearnUiState.CaughtUp(), model.uiState.value)
    }

    @Test
    fun `moving past the last question offers another try when more couldn't be read`() {
        val model = model(1 to listOf(1))
        model.nextCuriosity(model.deck().questionsStack.first())
        assertTrue("${model.uiState.value}", model.uiState.value is LearnUiState.Error)
    }

    private fun model(vararg pages: Pair<Int, List<Long>>): LearnViewModel {
        this.pages = pages.toMap()
        return LearnViewModel(repository, application, mock(RankingFeedbackRepository::class.java), store)
    }

    private fun LearnViewModel.deck() = uiState.value as LearnUiState.Success

    private fun question(id: Long) = DailyCuriosityDto(
        date = "",
        question = "Why $id?",
        curiosityScore = 5,
        episode = EpisodeItem(id = id, title = "Episode $id", enclosureUrl = "https://audio.test/$id.mp3"),
    )
}
