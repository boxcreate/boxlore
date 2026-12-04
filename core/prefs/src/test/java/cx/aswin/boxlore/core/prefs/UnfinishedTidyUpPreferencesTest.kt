package cx.aswin.boxlore.core.prefs

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The tidy-up's setting and remembered steps: off by default, the question asked once, one clean-up run a day. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UnfinishedTidyUpPreferencesTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        runBlocking { context.userPreferencesDataStore.edit { it.clear() } }
    }

    @After
    fun tearDown() {
        runBlocking { context.userPreferencesDataStore.edit { it.clear() } }
    }

    @Test
    fun `the clean-up is off until turned on, and the card's hide time and swipes are kept`() = runTest {
        val tidyUp = UserPreferencesRepository(context).unfinishedTidyUp
        assertFalse(tidyUp.markOldEpisodesPlayedStream.first())
        tidyUp.setMarkOldEpisodesPlayed(true)
        tidyUp.hideCardUntil(1_234L)
        repeat(4) { tidyUp.countSwipe() }

        val reopened = UserPreferencesRepository(context).unfinishedTidyUp
        assertTrue(reopened.markOldEpisodesPlayedStream.first())
        assertEquals(1_234L, reopened.cardHiddenUntilStream.first())
        assertEquals(4, reopened.swipeCountStream.first())
    }

    @Test
    fun `the question is claimed once ever and a clean-up run only when due`() = runTest {
        val tidyUp = UserPreferencesRepository(context).unfinishedTidyUp
        assertFalse(tidyUp.questionAskedStream.first())
        assertTrue(tidyUp.claimQuestion())
        assertTrue(tidyUp.questionAskedStream.first())
        assertFalse(tidyUp.claimQuestion())
        assertFalse(UserPreferencesRepository(context).unfinishedTidyUp.claimQuestion())

        val seen = mutableListOf<Long>()
        fun due(answer: (Long) -> Boolean): (Long) -> Boolean = { lastRun -> answer(lastRun).also { seen += lastRun } }
        assertTrue(tidyUp.claimAutoCleanupRun(100L, due { true }))
        assertFalse(tidyUp.claimAutoCleanupRun(200L, due { false }))
        assertTrue(tidyUp.claimAutoCleanupRun(300L, due { it == 100L }))
        // Each check saw the last recorded run (0: never); a refused one recorded nothing.
        assertEquals(listOf(0L, 100L, 100L), seen)
    }

    @Test
    fun `episodes kept from the clean-up survive a new repository, take any ID and stay capped`() = runTest {
        val tidyUp = UserPreferencesRepository(context).unfinishedTidyUp
        tidyUp.keepFromAutoCleanup(mapOf("rss:https://feed.example/a|b,c" to 5L, "42" to 7L))
        tidyUp.forgetKeptFromAutoCleanup(setOf("42"))
        assertEquals(mapOf("rss:https://feed.example/a|b,c" to 5L), UserPreferencesRepository(context).unfinishedTidyUp.autoCleanupKeptStream.first())

        val max = UnfinishedTidyUpSettings.MAX_KEPT_EPISODES
        tidyUp.keepFromAutoCleanup((1..max).associate { "ep-$it" to 100L + it })
        val kept = tidyUp.autoCleanupKeptStream.first()
        assertEquals(max, kept.size)
        assertFalse("the oldest play goes first", "rss:https://feed.example/a|b,c" in kept)
    }
}
