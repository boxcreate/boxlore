package cx.aswin.boxlore.fcm

import cx.aswin.boxlore.core.prefs.UserPreferencesRepository.Announcement
import cx.aswin.boxlore.ui.announcement.AnnouncementActionKind
import cx.aswin.boxlore.ui.announcement.announcementActions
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
}
