package cx.aswin.boxlore.fcm

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class FcmPayloadParserTest {
    private companion object {
        /** The English fallbacks the app's resources hold ([PushTextFallbacksTest] checks them). */
        val FALLBACKS = PushTextFallbacks("boxlore Update", "Check out what's new in boxlore!", "View")
    }

    @Test
    fun testParse_emptyPayloadResolvesDefaults() {
        val payload = emptyMap<String, String>()
        val parsed = FcmPayloadParser.parse(payload, FALLBACKS)

        assertEquals("boxlore Update", parsed.title)
        assertEquals("Check out what's new in boxlore!", parsed.body)
        assertEquals("both", parsed.type)
        assertNull(parsed.route)
        assertNull(parsed.imageUrl)
        assertEquals("default", parsed.sound)
        assertEquals("View", parsed.actionLabel)
        assertTrue(parsed.showActionInPush)
        assertTrue(parsed.showActionInApp)
        assertEquals("WHAT'S NEW", parsed.category)
    }

    @Test
    fun testParse_readsValuesFromPayload() {
        val payload =
            mapOf(
                "title" to "Custom Title",
                "body" to "Custom body content",
                "type" to "push",
                "route" to "boxlore://podcast/123",
                "image" to "https://example.com/banner.png",
                "sound" to "chime",
                "action_label" to "Listen Now",
                "show_action_in_push" to "false",
                "show_action_in_app" to "true",
                "category" to "UPDATE",
            )
        val parsed = FcmPayloadParser.parse(payload, FALLBACKS)

        assertEquals("Custom Title", parsed.title)
        assertEquals("Custom body content", parsed.body)
        assertEquals("push", parsed.type)
        assertEquals("boxlore://podcast/123", parsed.route)
        assertEquals("https://example.com/banner.png", parsed.imageUrl)
        assertEquals("chime", parsed.sound)
        assertEquals("Listen Now", parsed.actionLabel)
        assertFalse(parsed.showActionInPush)
        assertTrue(parsed.showActionInApp)
        assertEquals("UPDATE", parsed.category)
    }

    @Test
    fun testParse_readsOtherToggleStates() {
        val payload =
            mapOf(
                "show_action_in_push" to "true",
                "show_action_in_app" to "false",
            )
        val parsed = FcmPayloadParser.parse(payload, FALLBACKS)

        assertTrue(parsed.showActionInPush)
        assertFalse(parsed.showActionInApp)
        assertEquals("WHAT'S NEW", parsed.category)
    }

    @Test
    fun route_knownTypesAndMissingTypeBehaveAsBefore() {
        assertEquals(FcmRoute.NewEpisode, FcmPayloadParser.route(mapOf("type" to "new_episode", "fallback_type" to "both"), FALLBACKS))
        assertEquals(FcmRoute.SupportReply, FcmPayloadParser.route(mapOf("type" to "support_reply"), FALLBACKS))
        for (type in listOf("push", "in-app", "both")) {
            val payload = mapOf("type" to type, "title" to "News", "release_alert" to "true")
            assertEquals(FcmRoute.Announcement(FcmPayloadParser.parse(payload, FALLBACKS)), FcmPayloadParser.route(payload, FALLBACKS), type)
        }
        assertEquals(FcmRoute.Announcement(FcmPayloadParser.parse(emptyMap(), FALLBACKS)), FcmPayloadParser.route(emptyMap(), FALLBACKS))
    }

    // Regression: a message type this build doesn't know was dropped, even when it said how to show it instead.
    @Test
    fun route_unknownTypeWithFallbackBecomesAnOrdinaryAnnouncement() {
        val payload = mapOf(
            "type" to "listening_poll",
            "fallback_type" to "both",
            "title" to "Quick question",
            "body" to "What should boxlore add next?",
            "route" to "feedback",
            "release_alert" to "true",
            "category" to "NEW RELEASE",
        )

        val route = FcmPayloadParser.route(payload, FALLBACKS) as FcmRoute.Announcement

        assertEquals("both", route.notification.type)
        assertEquals(false, route.notification.releaseAlert)
        assertEquals("Quick question", route.notification.title)
        assertEquals("feedback", route.notification.route)
    }

    @Test
    fun route_unknownTypeWithoutAUsableFallbackIsIgnored() {
        val text = mapOf("type" to "listening_poll", "title" to "Quick question", "body" to "Tell us")
        assertEquals(FcmRoute.Ignore("listening_poll"), FcmPayloadParser.route(text, FALLBACKS))
        assertEquals(FcmRoute.Ignore("listening_poll"), FcmPayloadParser.route(text + ("fallback_type" to "sms"), FALLBACKS))
        assertEquals(FcmRoute.Ignore("listening_poll"), FcmPayloadParser.route(text + mapOf("fallback_type" to "push", "body" to " "), FALLBACKS))
        assertEquals(FcmRoute.Ignore("listening_poll"), FcmPayloadParser.route(mapOf("type" to "listening_poll", "fallback_type" to "push", "body" to "Tell us"), FALLBACKS))
    }

    @Test
    fun podcastAndEpisodeIds_preferSnakeCaseThenCamelCase() {
        assertEquals(
            "p-snake",
            FcmPayloadParser.podcastId(mapOf("podcast_id" to "p-snake", "podcastId" to "p-camel")),
        )
        assertEquals("p-camel", FcmPayloadParser.podcastId(mapOf("podcastId" to "p-camel")))
        assertEquals(
            "e-snake",
            FcmPayloadParser.episodeId(mapOf("episode_id" to "e-snake", "episodeId" to "e-camel")),
        )
        assertEquals("e-camel", FcmPayloadParser.episodeId(mapOf("episodeId" to "e-camel")))
        assertNull(FcmPayloadParser.podcastId(emptyMap()))
        assertNull(FcmPayloadParser.episodeId(emptyMap()))
    }

    @Test
    fun testParse_propagatesNotificationTypeAndIds() {
        val parsed =
            FcmPayloadParser.parse(
                mapOf(
                    "type" to "new_episode",
                    "podcast_id" to "pod-1",
                    "episodeId" to "ep-9",
                ),
                FALLBACKS,
            )
        assertEquals("new_episode", parsed.type)
        assertEquals("pod-1", parsed.podcastId)
        assertEquals("ep-9", parsed.episodeId)
    }

    @Test
    fun testParse_readsFeedUrlGuidAndEnclosure() {
        val parsed =
            FcmPayloadParser.parse(
                mapOf(
                    "type" to "new_episode",
                    "podcastId" to "123",
                    "feedUrl" to "https://feeds.example/show.xml",
                    "guid" to "guid-new",
                    "enclosureUrl" to "https://cdn.example.com/ep.mp3",
                ),
                FALLBACKS,
            )
        assertEquals("https://feeds.example/show.xml", parsed.feedUrl)
        assertEquals("guid-new", parsed.guid)
        assertEquals("https://cdn.example.com/ep.mp3", parsed.enclosureUrl)
    }

    @Test
    fun newEpisodePushIdentityFieldsAreReadOnlyWhenValid() {
        val parsed = FcmPayloadParser.parse(
            mapOf("type" to "new_episode", "recipeId" to "4503599627370500", "showId" to "920666", "catalogKey" to " guid-1\n"),
            FALLBACKS,
        )
        assertEquals(4_503_599_627_370_500L, parsed.recipeId)
        assertEquals("guid-1", parsed.catalogKey)
        assertEquals("920666", parsed.podcastId, "the show ID stands in for a missing podcast ID")
        assertEquals("777", FcmPayloadParser.podcastId(mapOf("podcastId" to "777", "showId" to "920666")))
        assertEquals(4_503_599_627_370_500L, FcmPayloadParser.recipeId(mapOf("recipe_id" to "4503599627370500")))

        // A Podcast Index ID, a sign, a leading zero or text is not a recipe ID; a recipe-range or
        // non-canonical show is not a show.
        listOf("5001", "-4503599627370500", "04503599627370500", "x", "9007199254740992").forEach {
            assertNull(FcmPayloadParser.recipeId(mapOf("recipeId" to it)), it)
        }
        listOf("0920666", "rss:abc", "4503599627370500", "").forEach { assertNull(FcmPayloadParser.showId(mapOf("showId" to it)), it) }
        assertNull(FcmPayloadParser.catalogKey(mapOf("catalogKey" to "  ")))
        assertNull(FcmPayloadParser.parse(emptyMap(), FALLBACKS).recipeId)
    }

    @Test
    fun aPollOnlyEverJoinsTheInAppQueueAndOneThatDoesNotReadIsDropped() {
        val poll = mapOf(
            "type" to "poll",
            "message_id" to "poll-1",
            "survey_id" to "survey-1",
            "question_id" to "q-1",
            "title" to "How do you find new shows?",
            "choices" to """["Search","Friends"]""",
        )
        // Whatever else it carries, a poll never becomes an announcement, and so never a notification.
        listOf(poll, poll + ("fallback_type" to "both"), poll + ("sound" to "default") + ("show_action_in_push" to "true")).forEach { payload ->
            val route = FcmPayloadParser.route(payload, FALLBACKS, nowMs = 1L)
            assertTrue(route is FcmRoute.Poll, payload.toString())
            assertEquals("q-1", (route as FcmRoute.Poll).poll!!.poll!!.questionId)
        }
        assertEquals(FcmRoute.Poll(null), FcmPayloadParser.route(poll - "survey_id", FALLBACKS), "A broken poll is dropped, not shown as an announcement")
        assertEquals(FcmRoute.Poll(null), FcmPayloadParser.route(poll - "choices" + ("fallback_type" to "push"), FALLBACKS))

        // A delivery-list message is never read as an announcement before its list is checked; a broken list drops it.
        val targeted = TargetedMessagesTest.payload()
        assertEquals(FcmRoute.Targeted(TargetedMessages.audience(targeted)!!), FcmPayloadParser.route(targeted, FALLBACKS))
        assertEquals(FcmRoute.Targeted(null), FcmPayloadParser.route(targeted - "audience_salt" + ("fallback_type" to "both"), FALLBACKS))

        assertEquals(FcmRoute.NewEpisode, FcmPayloadParser.route(mapOf("type" to "new_episode"), FALLBACKS))
        assertEquals(FcmRoute.SupportReply, FcmPayloadParser.route(mapOf("type" to "support_reply"), FALLBACKS))
        listOf("push", "in-app", "both").forEach { type ->
            assertEquals(FcmRoute.Announcement(FcmPayloadParser.parse(mapOf("type" to type), FALLBACKS)), FcmPayloadParser.route(mapOf("type" to type), FALLBACKS))
        }
    }

    @Test
    fun aPreviewTakesTheRouteADeliveredMessageTakes() {
        val message = mapOf("type" to "both", "title" to "Now on the web", "body" to "Try boxlore.in", "category" to "TIP")
        assertEquals("Now on the web", previewMessage(message, FALLBACKS)?.title)
        assertEquals("Now on the web", previewMessage(message + ("type" to "push"), FALLBACKS)?.title, "a push-only message still previews its card")
        assertNull(previewMessage(mapOf("type" to "new_episode", "title" to "Episode", "body" to "Body"), FALLBACKS))
        assertNull(previewMessage(mapOf("type" to "support_reply", "title" to "Reply", "body" to "Body"), FALLBACKS))
        // A poll previews as the poll a phone would queue, and one that doesn't read previews nothing.
        val poll = mapOf(
            "type" to "poll",
            "message_id" to "poll-1",
            "survey_id" to "survey-1",
            "question_id" to "q-1",
            "title" to "How do you find new shows?",
            "choices" to """["Search","Friends"]""",
        )
        assertEquals(listOf("Search", "Friends"), previewMessage(poll, FALLBACKS)?.poll?.choices)
        assertNull(previewMessage(poll - "survey_id", FALLBACKS))
        // A list message previews as the ordinary message its phones show, whoever is on the list.
        val listed = previewMessage(TargetedMessagesTest.payload(mode = "exclude"), FALLBACKS)
        assertEquals("A tip for you", listed?.title)
        assertEquals("winter-tip", listed?.schedule?.messageId)
        assertNull(previewMessage(TargetedMessagesTest.payload() - "audience_salt", FALLBACKS))
        // A type this build doesn't know and that names no fallback previews nothing, never a release card.
        assertNull(previewMessage(mapOf("type" to "quiz", "title" to "Quiz", "body" to "Body"), FALLBACKS))
        val fallback = previewMessage(mapOf("type" to "quiz", "fallback_type" to "in-app", "title" to "Quiz", "body" to "Body"), FALLBACKS)
        assertEquals("Quiz", fallback?.title)
        assertEquals(false, fallback?.releaseAlert)
    }
}
