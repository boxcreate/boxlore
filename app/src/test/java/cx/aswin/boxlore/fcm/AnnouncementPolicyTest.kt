package cx.aswin.boxlore.fcm

import cx.aswin.boxlore.core.prefs.UserPreferencesRepository.Announcement
import cx.aswin.boxlore.ui.announcement.AnnouncementActionKind
import cx.aswin.boxlore.ui.announcement.announcementActions
import cx.aswin.boxlore.ui.announcement.feedbackRouteFromMessage
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AnnouncementPolicyTest {
    private fun alert() = Announcement("News", "Body", null, null, null, false, 1, "NEW RELEASE")

    @Test fun `legacy release alerts remain suppressed on Play but ordinary alerts do not`() {
        assertFalse(announcementAllowed(alert(), true, false, 28))
        assertTrue(announcementAllowed(alert().copy(releaseAlert = false), true, false, 28))
        assertTrue(announcementAllowed(alert().copy(includePlay = true), true, false, 28))
    }

    @Test fun `release version and test consent are checked independently`() {
        assertFalse(announcementAllowed(alert().copy(releaseAlert = true, releaseVersionCode = 28), false, false, 28))
        assertTrue(announcementAllowed(alert().copy(releaseVersionCode = 29), false, false, 28))
        assertFalse(announcementAllowed(alert().copy(testOnly = true, releaseAlert = false), false, false, 28))
        assertTrue(announcementAllowed(alert().copy(testOnly = true, releaseAlert = false), false, true, 28))
        assertFalse(announcementAllowed(alert().copy(releaseAlert = false), false, true, 28, isolated = true))
        assertTrue(announcementAllowed(alert().copy(testOnly = true, releaseAlert = false), false, true, 28, isolated = true))
    }

    @Test fun `isolated builds unsubscribe every production audience and Play preserves normal audiences`() {
        val isolated = announcementTopics(false, true, false)
        assertEquals(setOf("test_users", "client_caps_1"), isolated.first)
        assertTrue(isolated.second.containsAll(setOf("all_users", "prod_users", "play_users", "direct_users")))
        assertEquals(setOf("all_users", "prod_users", "play_users", "client_caps_1"), announcementTopics(false, false, true).first)
        // Every build joins the capability topic beside its audience, and none ever leaves it.
        for ((debug, test, play) in listOf(Triple(true, false, false), Triple(false, false, false))) {
            val (joined, left) = announcementTopics(debug, test, play)
            assertTrue("client_caps_1" in joined && "all_users" in joined)
            assertFalse("client_caps_1" in left)
        }
    }

    @Test fun `legacy payload defaults to compact and new payload preserves exact presentation`() {
        val old = FcmPayloadParser.parse(mapOf("title" to "News", "body" to "Exact text"), PushTextFallbacks("", "", ""))
        assertEquals("compact", old.presentation)
        assertNull(old.style, "Without a style the type comes from the category")
        val current = FcmPayloadParser.parse(mapOf("presentation" to "fullscreen", "tone" to "tertiary", "release_alert" to "false", "include_play" to "true", "test_mode" to "true", "style" to " Question "), PushTextFallbacks("", "", ""))
        assertEquals("fullscreen", current.presentation)
        assertEquals("question", current.style)
        assertEquals("question", current.toAnnouncement().style)
        assertNull(FcmPayloadParser.parse(mapOf("style" to "poll"), PushTextFallbacks("", "", "")).style, "An unknown style is ignored")
        assertFalse(current.releaseAlert!!)
        assertTrue(current.includePlay)
        assertTrue(current.testOnly)
    }

    @Test fun `a fallback for an unknown type is never a release card and keeps the test-mode check`() {
        val payload = mapOf(
            "type" to "listening_poll",
            "fallback_type" to "in-app",
            "title" to "News",
            "body" to "Body",
            "category" to "NEW RELEASE",
            "release_alert" to "true",
            "route" to "feedback",
        )
        fun fallback(data: Map<String, String>) =
            (FcmPayloadParser.route(data, PushTextFallbacks("", "", "")) as FcmRoute.Announcement).notification.toAnnouncement()

        val card = fallback(payload)
        assertFalse(isReleaseAnnouncement(card))
        assertEquals(listOf(AnnouncementActionKind.CUSTOM), announcementActions(card) { true }.map { it.kind })
        assertTrue(announcementAllowed(card, play = true, testBuild = false, installedVersion = 28))
        assertFalse(announcementAllowed(fallback(payload + ("test_mode" to "true")), play = false, testBuild = false, installedVersion = 28))
    }

    @Test fun `message keys give a schedule only with a valid id, read the window and cap it at 30 days`() {
        val none = PushTextFallbacks("", "", "")
        val keys = mapOf("message_id" to "tip:2026-12.a_b", "starts_at" to "2026-12-20T00:00:00Z", "ends_at" to "2027-03-01T00:00:00Z", "max_shows" to "3")
        val parsed = FcmPayloadParser.parse(keys, none)
        val start = java.time.Instant.parse("2026-12-20T00:00:00Z").toEpochMilli()
        val schedule = parsed.toAnnouncement(nowMs = 5L).schedule!!
        assertEquals("tip:2026-12.a_b", schedule.messageId)
        assertEquals(start, schedule.startsAtMs)
        assertEquals(start + MAX_MESSAGE_WINDOW_MS, schedule.endsAtMs, "ends_at past 30 days from the start is cut back")
        assertEquals(3, schedule.maxShows)
        assertEquals(5L + MAX_MESSAGE_WINDOW_MS, FcmPayloadParser.parse(keys - "starts_at", none).toAnnouncement(nowMs = 5L).schedule!!.endsAtMs)
        val openEnded = FcmPayloadParser.parse(keys - "ends_at", none).toAnnouncement(nowMs = 5L).schedule!!
        assertEquals(start + MAX_MESSAGE_WINDOW_MS, openEnded.endsAtMs, "Without ends_at it ends 30 days after its start")
        assertEquals(5L + MAX_MESSAGE_WINDOW_MS, FcmPayloadParser.parse(mapOf("message_id" to "a"), none).toAnnouncement(nowMs = 5L).schedule!!.endsAtMs)

        // A malformed id leaves the message as it always was: the single slot, no window, no limit.
        listOf("", "has space", "x".repeat(65), "emoji\u2728").forEach { id ->
            val plain = FcmPayloadParser.parse(keys + ("message_id" to id), none)
            assertNull(plain.toAnnouncement().schedule, id)
            assertNull(plain.startsAtMs, id)
        }
        val loose = FcmPayloadParser.parse(mapOf("message_id" to "a", "starts_at" to "soon", "max_shows" to "4"), none)
        assertNull(loose.startsAtMs)
        assertEquals(1, loose.maxShows)
        assertNull(FcmPayloadParser.parse(keys - "message_id", none).toAnnouncement().schedule)
    }

    @Test fun `a poll needs its ids, question and two to five different answers, and is never a release card`() {
        val keys = mapOf(
            "type" to "poll", "message_id" to "poll-1", "survey_id" to "0190-abc", "question_id" to "q-1",
            "title" to " How do you find new shows? ", "choices" to """[" Search ","Friends","Charts"]""", "max_shows" to "2",
            "style" to "tip", "test_mode" to "true",
        )
        val poll = PollMessages.parse(keys, nowMs = 5L)!!
        assertEquals("How do you find new shows?", poll.title)
        assertEquals("", poll.body, "The line under the question is optional")
        assertEquals(listOf("Search", "Friends", "Charts"), poll.poll!!.choices)
        assertEquals("0190-abc" to "q-1", poll.poll!!.surveyId to poll.poll!!.questionId)
        assertEquals(2, poll.schedule!!.maxShows)
        assertEquals(5L + MAX_MESSAGE_WINDOW_MS, poll.schedule!!.endsAtMs)
        assertNull(poll.style, "Polls always draw the poll look")
        assertTrue(poll.testOnly)
        assertFalse(isReleaseAnnouncement(poll))
        assertTrue(announcementAllowed(poll.copy(testOnly = false), play = true, testBuild = false, installedVersion = 28))
        assertEquals("One line", PollMessages.parse(keys + ("body" to "One line"))!!.body)
        // An emoji counts as one character, as the senders count it.
        val mic = "\uD83C\uDF99"
        val emojiPoll = keys + ("title" to mic.repeat(PollMessages.MAX_QUESTION_CHARS)) +
            ("choices" to """["${mic.repeat(PollMessages.MAX_CHOICE_CHARS)}","Fine"]""")
        assertEquals(PollMessages.MAX_CHOICE_CHARS * 2, PollMessages.parse(emojiPoll)!!.poll!!.choices.first().length)

        listOf(
            keys - "message_id", keys + ("message_id" to "has space"), keys - "survey_id", keys + ("question_id" to ""),
            keys - "title", keys + ("title" to "x".repeat(PollMessages.MAX_QUESTION_CHARS + 1)),
            keys + ("body" to "x".repeat(PollMessages.MAX_BODY_CHARS + 1)), keys + ("type" to "in-app"),
            keys + ("choices" to """["Only one"]"""), keys + ("choices" to """["1","2","3","4","5","6"]"""),
            keys + ("choices" to """["Same","Same "]"""), keys + ("choices" to """["Fine"," "]"""), keys + ("choices" to """["Fine",2]"""),
            keys + ("choices" to """["Fine","${"x".repeat(PollMessages.MAX_CHOICE_CHARS + 1)}"]"""),
            keys + ("choices" to "Search, Friends"), keys + ("choices" to """{"a":"b"}"""), keys - "choices",
        ).forEach { broken -> assertNull(PollMessages.parse(broken), broken.toString()) }
    }

    @Test fun `release actions download internally and Github view preserves the announcement`() {
        val value = alert().copy(releaseAlert = true, route = "https://github.com/boxcreate/boxlore/releases/download/v29/app.apk")
        assertEquals("https://github.com/boxcreate/boxlore/releases/tag/v29", releaseAnnouncementUrl(value))
        assertTrue(isUpdaterAnnouncementAction(value, "boxlore://updates/download"))
        assertTrue(isUpdaterAnnouncementAction(value.copy(releaseAlert = null), value.route!!))
        assertFalse(shouldDismissAnnouncementForAction(value, releaseAnnouncementUrl(value)))
        assertTrue(shouldDismissAnnouncementForAction(value, "boxlore://updates/download"))
        assertEquals("https://github.com/boxcreate/boxlore/releases/tag/v29", releaseAnnouncementUrl(value.copy(releaseUrl = "https://evil.example/releases/tag/v30")))
    }

    @Test fun `a card stays up when its button opened nothing`() {
        val ordinary = alert().copy(releaseAlert = false, route = "feedback")
        assertTrue(clearsAnnouncementAfterAction(ordinary, "feedback", opened = true))
        assertFalse(clearsAnnouncementAfterAction(ordinary, "feedback", opened = false))
        val release = alert().copy(releaseAlert = true)
        assertTrue(clearsAnnouncementAfterAction(release, "boxlore://updates/download", opened = true))
        assertFalse(clearsAnnouncementAfterAction(release, "boxlore://updates/download", opened = false))
        assertFalse(clearsAnnouncementAfterAction(release, releaseAnnouncementUrl(release), opened = true))
    }

    @Test fun `a message's Feedback button names the message as its source, never over one it names`() {
        assertEquals("feedback?category=bug&source=news.42", feedbackRouteFromMessage("feedback?category=bug", "news.42"))
        assertEquals("feedback?source=news.42", feedbackRouteFromMessage("feedback", "news.42"))
        assertEquals("boxlore://feedback?source=news.42", feedbackRouteFromMessage("boxlore://feedback", "news.42"))
        assertEquals("feedback?source=other", feedbackRouteFromMessage("feedback?source=other", "news.42"))
        assertEquals("podcast/7", feedbackRouteFromMessage("podcast/7", "news.42"))
        assertEquals("feedback", feedbackRouteFromMessage("feedback", null))
        assertEquals("feedback", feedbackRouteFromMessage("feedback", "not allowed!"))
    }
}
