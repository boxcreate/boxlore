package cx.aswin.boxlore.core.prefs

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AnnouncementPreferencesTest {
    private lateinit var repository: UserPreferencesRepository
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Before fun setUp() {
        runBlocking { context.userPreferencesDataStore.edit { it.clear() } }
        context.getSharedPreferences(PrefsFileMigrator.Files.THEME_FAST_CACHE, Context.MODE_PRIVATE).edit().clear().commit()
        repository = UserPreferencesRepository(context)
    }

    @After fun tearDown() {
        runBlocking { context.userPreferencesDataStore.edit { it.clear() } }
        context.getSharedPreferences(PrefsFileMigrator.Files.THEME_FAST_CACHE, Context.MODE_PRIVATE).edit().clear().commit()
    }

    // ---- Announcement ----

    @Test
    fun announcementDefaultsNullAndRoundTrips() = runTest {
        assertNull(repository.activeAnnouncementStream.first())

        val announcement =
            UserPreferencesRepository.Announcement(
                title = "Hello",
                body = "World",
                route = "boxcast://home",
                imageUrl = "https://example.com/x.jpg",
                actionLabel = "Open",
                showActionInApp = true,
                timestamp = 42L,
                category = "WHAT'S NEW",
                presentation = "fullscreen",
                tone = "tertiary",
                imageStyle = "cover",
                releaseAlert = true,
                includePlay = true,
                testOnly = true,
                releaseVersionCode = 29,
                releaseUrl = "https://github.com/boxcreate/boxlore/releases/tag/v29",
                style = "question",
            )
        repository.setAnnouncement(announcement)

        val stored = repository.activeAnnouncementStream.first()!!
        assertEquals("Hello", stored.title)
        assertEquals("boxcast://home", stored.route)
        assertEquals(42L, stored.timestamp)
        assertEquals("fullscreen", stored.presentation)
        assertEquals("tertiary", stored.tone)
        assertEquals("cover", stored.imageStyle)
        assertEquals(true, stored.releaseAlert)
        assertEquals(true, stored.includePlay)
        assertEquals(true, stored.testOnly)
        assertEquals(29L, stored.releaseVersionCode)
        assertEquals("https://github.com/boxcreate/boxlore/releases/tag/v29", stored.releaseUrl)
        assertEquals("question", stored.style)
        // A later message without a type leaves no type behind.
        repository.setAnnouncement(announcement.copy(style = null))
        assertNull(repository.activeAnnouncementStream.first()!!.style)

        repository.finishAnnouncement(repository.activeAnnouncementStream.first()!!)
        assertNull(repository.activeAnnouncementStream.first())
        assertEquals(emptyList<UserPreferencesRepository.Announcement>(), repository.announcementQueueStream.first())
    }

    @Test
    fun legacyAnnouncementKeepsDefaultsAndClearingPreservesOtherPreferences() = runTest {
        context.userPreferencesDataStore.edit {
            it[stringPreferencesKey("announcement_title")] = "Legacy"
            it[stringPreferencesKey("announcement_body")] = "Message"
            it[stringPreferencesKey("theme_brand")] = "classic"
            it[stringPreferencesKey("subscription_manual_order")] = "123"
        }
        val restored = UserPreferencesRepository(context).activeAnnouncementStream.first()!!
        assertEquals("compact", restored.presentation)
        assertEquals("primary", restored.tone)
        assertNull(restored.releaseAlert)
        assertEquals(false, restored.includePlay)
        assertNull("A message stored before types existed derives its type from its category", restored.style)
        assertEquals("An older build's stored message joins the queue as it is", listOf(restored), repository.announcementQueueStream.first())
        repository.finishAnnouncement(restored)
        assertNull(repository.activeAnnouncementStream.first())
        assertEquals("classic", repository.themeBrandStream.first())
        assertEquals(listOf("123"), repository.subscriptionManualOrderStream.first())
        assertEquals("cx.aswin.boxlore.core.prefs.UserPreferencesRepository$" + "Announcement", restored.javaClass.name)
    }

    @Test
    fun announcementWithBlankTitleIsNotSurfaced() = runTest {
        repository.setAnnouncement(
            UserPreferencesRepository.Announcement(
                title = "   ",
                body = "body",
                route = null,
                imageUrl = null,
                actionLabel = null,
                showActionInApp = false,
                timestamp = 1L,
                category = "X",
            ),
        )
        assertNull(repository.activeAnnouncementStream.first())
    }

    // ---- Queue ----

    private fun message(id: String?, at: Long, title: String = "Message $id") = UserPreferencesRepository.Announcement(
        title = title,
        body = "Body",
        route = null,
        imageUrl = null,
        actionLabel = null,
        showActionInApp = false,
        timestamp = at,
        category = "ANNOUNCEMENT",
        schedule = id?.let { AnnouncementSchedule(it) },
    )

    private suspend fun queuedTitles() = repository.announcementQueueStream.first().map { it.title }

    @Test
    fun messagesWithAnIdQueueInArrivalOrderAndOnlyTheSameIdUpdatesOne() = runTest {
        repository.setAnnouncement(message("spring", at = 10L), nowMs = 10L)
        repository.setAnnouncement(message(null, at = 20L, title = "Slot"), nowMs = 20L)
        repository.setAnnouncement(message("autumn", at = 30L), nowMs = 30L)
        assertEquals(listOf("Message spring", "Slot", "Message autumn"), queuedTitles())

        // An update keeps its place; a message without an id replaces only the slot, as before.
        repository.setAnnouncement(message("spring", at = 40L, title = "Spring, updated"), nowMs = 40L)
        repository.setAnnouncement(message(null, at = 50L, title = "New slot"), nowMs = 50L)
        assertEquals(listOf("Spring, updated", "Message autumn", "New slot"), queuedTitles())
        assertEquals("New slot", repository.activeAnnouncementStream.first()!!.title)

        // Finishing one leaves the rest, and a resent copy of a finished id stays away.
        val spring = repository.announcementQueueStream.first().first()
        repository.finishAnnouncement(spring)
        repository.setAnnouncement(message("spring", at = 60L), nowMs = 60L)
        assertEquals(listOf("Message autumn", "New slot"), queuedTitles())

        // A correction that has already ended takes its waiting copy away, for good.
        val autumnEnded = message("autumn", at = 70L).let { it.copy(schedule = it.schedule!!.copy(endsAtMs = 65L)) }
        repository.setAnnouncement(autumnEnded, nowMs = 70L)
        repository.setAnnouncement(message("autumn", at = 72L), nowMs = 72L)
        assertEquals(listOf("New slot"), queuedTitles())

        // An ended message another arrival cleans up is remembered too, so a resend without dates stays away.
        val brief = message("brief", at = 90L).let { it.copy(schedule = it.schedule!!.copy(endsAtMs = 95L)) }
        repository.setAnnouncement(brief, nowMs = 90L)
        repository.setAnnouncement(message("next", at = 96L), nowMs = 96L)
        repository.setAnnouncement(message("brief", at = 97L), nowMs = 97L)
        assertEquals(listOf("New slot", "Message next"), queuedTitles())
    }

    @Test
    fun aViewCountsOncePerSessionUntilTheShowLimitAndSpentMessagesAreCleanedUp() = runTest {
        val twice = message("twice", at = 1L).let { it.copy(schedule = it.schedule!!.copy(maxShows = 2)) }
        val ending = message("ending", at = 2L).let { it.copy(schedule = it.schedule!!.copy(endsAtMs = 100L)) }
        repository.setAnnouncement(twice, nowMs = 1L)
        repository.setAnnouncement(ending, nowMs = 2L)

        assertTrue(repository.recordAnnouncementView(twice, "first"))
        assertFalse("A window change in the same session is not a second view", repository.recordAnnouncementView(twice, "first"))
        assertTrue(repository.recordAnnouncementView(twice, "second"))
        val stored = repository.announcementQueueStream.first().first()
        assertEquals(2, stored.schedule!!.shows)
        assertTrue("It stays up for the rest of the session that used its last show", AnnouncementQueue.isEligible(stored, 50L, "second"))
        assertFalse(AnnouncementQueue.isEligible(stored, 50L, "third"))

        repository.pruneAnnouncements(nowMs = 100L, session = "third")
        assertEquals(emptyList<String>(), queuedTitles())
        repository.setAnnouncement(twice, nowMs = 101L)
        assertEquals("A shown-out id is remembered", emptyList<String>(), queuedTitles())

        // The slot's message counts once per session too, and a message that replaced it starts over.
        val slot = message(null, at = 102L, title = "Slot")
        repository.setAnnouncement(slot, nowMs = 102L)
        assertTrue(repository.recordAnnouncementView(slot, "third"))
        assertFalse(repository.recordAnnouncementView(slot, "third"))
        assertTrue(repository.recordAnnouncementView(slot, "fourth"))
        // Set aside, it stays away for the rest of that session only and keeps its place.
        repository.finishAnnouncement(slot, AnnouncementOutcome.SetAside("fourth"))
        val aside = repository.activeAnnouncementStream.first()!!
        assertFalse(AnnouncementQueue.isEligible(aside, Long.MAX_VALUE, "fourth"))
        assertTrue("It has no show limit, so it comes back", AnnouncementQueue.isEligible(aside, Long.MAX_VALUE, "fifth"))
        val replacement = message(null, at = 103L, title = "New slot")
        repository.setAnnouncement(replacement, nowMs = 103L)
        assertFalse("A replaced message is gone, so it counts nothing", repository.recordAnnouncementView(slot, "fifth"))
        assertTrue(repository.recordAnnouncementView(replacement, "fourth"))
        assertTrue("A new message is not set aside", AnnouncementQueue.isEligible(repository.activeAnnouncementStream.first()!!, 104L, "fourth"))
    }

    @Test
    fun theQueueKeepsTheNewestTenWithoutDroppingTheSlotAndReadsBackEveryField() = runTest {
        repository.setAnnouncement(message(null, at = 0L, title = "Slot"), nowMs = 0L)
        (1..10).forEach { repository.setAnnouncement(message("m$it", at = it.toLong()), nowMs = it.toLong()) }
        assertEquals("The slot stays although it is oldest", listOf("Slot") + (2..10).map { "Message m$it" }, queuedTitles())
        repository.finishAnnouncement(repository.activeAnnouncementStream.first()!!)
        repository.setAnnouncement(message("m11", at = 11L), nowMs = 11L)
        assertEquals((2..11).map { "Message m$it" }, queuedTitles())
        repository.setAnnouncement(message(null, at = 12L, title = "Slot"), nowMs = 12L)
        assertEquals("A new slot message makes room by dropping the oldest with an id", (3..11).map { "Message m$it" } + "Slot", queuedTitles())

        val queueKey = stringPreferencesKey("announcement_queue")
        context.userPreferencesDataStore.edit { it[queueKey] = "{not json" }
        assertEquals("An unreadable queue never hides the slot", listOf("Slot"), queuedTitles())

        val full = UserPreferencesRepository.Announcement(
            title = "Full",
            body = "Every field",
            route = "boxlore://home",
            imageUrl = "https://example.com/a.jpg",
            actionLabel = "Open",
            showActionInApp = false,
            timestamp = 13L,
            category = "TIP",
            presentation = "fullscreen",
            tone = "tertiary",
            imageStyle = "cover",
            releaseAlert = false,
            includePlay = true,
            testOnly = true,
            releaseVersionCode = 31,
            releaseUrl = "https://github.com/boxcreate/boxlore/releases/tag/v31",
            style = "tip",
            schedule = AnnouncementSchedule("full", startsAtMs = 5L, endsAtMs = 500L, maxShows = 3, shows = 1, lastShownSession = "s1"),
        )
        repository.setAnnouncement(full, nowMs = 13L)
        suspend fun queued() = repository.announcementQueueStream.first().filter { it.schedule != null }
        assertEquals(listOf(full), queued())

        // Unreadable entries are skipped one by one; the readable one stays.
        val stored = context.userPreferencesDataStore.data.first()[queueKey]!!.removeSurrounding("[", "]")
        context.userPreferencesDataStore.edit {
            it[queueKey] = """[{"title":"No id","body":"Body"},$stored,"text",{"title":"","body":"Body","message_id":"blank"}]"""
        }
        assertEquals(listOf(full), queued())
    }

    @Test
    fun aPollRoundTripsStaysAwayForTheSessionItWasSetAsideInAndAnAnswerKeepsOnlyItsThankYou() = runTest {
        val poll = message("poll-1", at = 1L, title = "How do you find new shows?").copy(
            body = "",
            poll = AnnouncementPoll("survey-1", "question-1", listOf("Search", "Friends, family or social media")),
            schedule = AnnouncementSchedule("poll-1", maxShows = 2),
        )
        repository.setAnnouncement(poll, nowMs = 1L)
        assertEquals("A poll needs no line under its question", listOf(poll), repository.announcementQueueStream.first())

        // Not now uses the session's show and keeps it away for the rest of that session only.
        assertTrue(repository.recordAnnouncementView(poll, "s1"))
        repository.finishAnnouncement(poll, AnnouncementOutcome.SetAside("s1"))
        val aside = repository.announcementQueueStream.first().single()
        assertFalse(AnnouncementQueue.isEligible(aside, 2L, "s1"))
        assertNull(AnnouncementQueue.next(listOf(aside), "id:poll-1", 2L, "s1"))
        assertTrue("It comes back in a later session while it has shows left", AnnouncementQueue.isEligible(aside, 2L, "s2"))
        repository.setAnnouncement(poll.copy(title = "Edited question"), nowMs = 3L)
        assertEquals("A resent copy keeps the set-aside session", "s1", repository.announcementQueueStream.first().single().schedule!!.asideSession)

        // An answer is remembered at once: the pinned poll stays for its thank-you, nothing else shows it,
        // a resent copy stays away, a recreated screen's clean-up in the same session keeps it, and Done
        // or a later session's clean-up removes it.
        assertTrue(repository.recordAnnouncementView(poll, "s2"))
        repository.finishAnnouncement(poll, AnnouncementOutcome.Answered("s2"))
        val answered = repository.announcementQueueStream.first().single()
        assertTrue(answered.schedule!!.answered)
        assertEquals(answered, AnnouncementQueue.next(listOf(answered), "id:poll-1", 4L, "s2"))
        assertNull(AnnouncementQueue.next(listOf(answered), null, 4L, "s2"))
        assertNull("A later session never brings the thank-you back", AnnouncementQueue.next(listOf(answered), "id:poll-1", 4L, "s3"))
        repository.setAnnouncement(message("other", at = 5L), nowMs = 5L)
        repository.setAnnouncement(poll, nowMs = 5L)
        assertEquals("Another arrival leaves the thank-you alone", listOf("Edited question", "Message other"), queuedTitles())
        repository.pruneAnnouncements(nowMs = 6L, session = "s2")
        assertEquals("The thank-you outlasts a recreated screen", listOf("Edited question", "Message other"), queuedTitles())
        repository.pruneAnnouncements(nowMs = 6L, session = "s3")
        assertEquals(listOf("Message other"), queuedTitles())
        repository.setAnnouncement(poll, nowMs = 7L)
        assertEquals("An answered poll never comes back", listOf("Message other"), queuedTitles())

        // The same question sent again under a new id is never asked again; a new question in that survey is.
        val resent = poll.copy(title = "Asked again", timestamp = 8L, schedule = AnnouncementSchedule("poll-2"))
        repository.setAnnouncement(resent, nowMs = 8L)
        assertEquals(listOf("Message other"), queuedTitles())
        val nextQuestion = resent.copy(title = "Next question", timestamp = 9L, poll = poll.poll!!.copy(questionId = "question-2"), schedule = AnnouncementSchedule("poll-3"))
        repository.setAnnouncement(nextQuestion, nowMs = 9L)
        assertEquals(listOf("Message other", "Next question"), queuedTitles())
        // Two copies of one question waiting under two ids: answering one takes the other away.
        val twin = nextQuestion.copy(title = "Twin", timestamp = 10L, schedule = AnnouncementSchedule("poll-4"))
        repository.setAnnouncement(twin, nowMs = 10L)
        repository.finishAnnouncement(nextQuestion, AnnouncementOutcome.Answered("s3"))
        assertEquals(listOf("Message other", "Next question"), queuedTitles())
        // The answer takes its twins away even when the answered copy has already left the queue.
        val third = nextQuestion.poll!!.copy(questionId = "question-3")
        val gone = nextQuestion.copy(title = "Gone", poll = third, schedule = AnnouncementSchedule("poll-5"))
        repository.setAnnouncement(gone.copy(title = "Twin of gone", timestamp = 11L, schedule = AnnouncementSchedule("poll-6")), nowMs = 11L)
        repository.finishAnnouncement(gone, AnnouncementOutcome.Answered("s3", third.questionKey))
        assertEquals(listOf("Message other", "Next question"), queuedTitles())

        // Answered questions outlast many more answers than message ids are kept for.
        repeat(AnnouncementQueue.MAX_DONE_IDS + 1) { n ->
            val other = nextQuestion.poll!!.copy(questionId = "many-$n")
            repository.finishAnnouncement(nextQuestion.copy(poll = other, schedule = AnnouncementSchedule("many-$n")), AnnouncementOutcome.Answered("s3", other.questionKey))
        }
        repository.setAnnouncement(poll.copy(title = "First question again", timestamp = 12L, schedule = AnnouncementSchedule("poll-7")), nowMs = 12L)
        assertEquals(listOf("Message other", "Next question"), queuedTitles())

        // A stored poll missing its ids or answers is skipped; any other message still needs its words.
        val queueKey = stringPreferencesKey("announcement_queue")
        context.userPreferencesDataStore.edit {
            it[queueKey] = """[{"title":"Q","body":"","message_id":"a","survey_id":"s","question_id":"q","choices":["Only one"]},""" +
                """{"title":"Tip","body":"","message_id":"b"}]"""
        }
        assertEquals(emptyList<String>(), queuedTitles())
    }

    @Test
    fun eligibilityFollowsTheWindowAndNextKeepsThePinnedMessage() {
        val early = message("early", at = 1L).let { it.copy(schedule = it.schedule!!.copy(startsAtMs = 100L, endsAtMs = 200L)) }
        val later = message("later", at = 2L)
        val queue = listOf(early, later)
        assertEquals("later", AnnouncementQueue.next(queue, null, 99L, "s")!!.schedule!!.messageId)
        assertEquals("early", AnnouncementQueue.next(queue, null, 100L, "s")!!.schedule!!.messageId)
        assertEquals("The card on screen stays up", "later", AnnouncementQueue.next(queue, "id:later", 150L, "s")!!.schedule!!.messageId)
        assertEquals("later", AnnouncementQueue.next(queue, "id:early", 200L, "s")!!.schedule!!.messageId)
        assertTrue(AnnouncementQueue.isEligible(message(null, at = 3L), Long.MAX_VALUE, "any"))

        // A message the caller puts first comes ahead of older ones, but never swaps the card on screen.
        val urgent = message(null, at = 4L, title = "Urgent")
        val waiting = listOf(early, later, urgent)
        assertEquals("Urgent", AnnouncementQueue.next(waiting, null, 150L, "s") { it.title == "Urgent" }!!.title)
        assertEquals("Message early", AnnouncementQueue.next(waiting, null, 150L, "s")!!.title)
        assertEquals("Message early", AnnouncementQueue.next(waiting, "id:early", 150L, "s") { it.title == "Urgent" }!!.title)
    }

    @Test
    fun aMessageIdIsNotifiedOnceAndAFinishedOneNeverAgain() = runTest {
        assertEquals(AnnouncementPushState.NEW, repository.announcementPushState("spring"))
        repository.rememberAnnouncementNotified("spring")
        repository.rememberAnnouncementNotified("spring")
        assertEquals(AnnouncementPushState.NOTIFIED, repository.announcementPushState("spring"))
        assertEquals("Other ids are untouched", AnnouncementPushState.NEW, repository.announcementPushState("summer"))

        val spring = message("spring", at = 10L)
        repository.setAnnouncement(spring, nowMs = 10L)
        repository.finishAnnouncement(spring)
        assertEquals("A finished card wins", AnnouncementPushState.DONE, repository.announcementPushState("spring"))
    }
}
