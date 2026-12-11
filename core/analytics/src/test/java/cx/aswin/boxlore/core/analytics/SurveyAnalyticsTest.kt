package cx.aswin.boxlore.core.analytics

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** boxlore's own survey sheet sends PostHog's standard survey events, shaped as its results page reads them. */
class SurveyAnalyticsTest {
    private val recorder = mutableListOf<Pair<String, Map<String, Any>>>()
    private lateinit var restore: () -> Unit

    @BeforeEach
    fun setUp() {
        restore = AnalyticsEmit.installRecordingSink(recorder)
    }

    @AfterEach
    fun tearDown() = restore()

    @Test
    fun `a send carries the submission, its questions, every answer so far and a poll's message`() {
        AnalyticsHelper.trackSurveySent(
            surveyId = "s1",
            submissionId = "sub1",
            questions = listOf(SurveyQuestionRef("q1", "How likely?"), SurveyQuestionRef("q2", "Why?")),
            responses = mapOf("q1" to 7, "q2" to "Faster search"),
            completed = true,
        )

        val (name, props) = recorder.first()
        assertEquals("survey sent", name)
        assertEquals("s1", props["\$survey_id"])
        assertEquals("sub1", props["\$survey_submission_id"])
        assertEquals(true, props["\$survey_completed"])
        assertEquals(7, props["\$survey_response_q1"])
        assertEquals("Faster search", props["\$survey_response_q2"])
        assertEquals(
            listOf(mapOf("id" to "q1", "question" to "How likely?"), mapOf("id" to "q2", "question" to "Why?")),
            props["\$survey_questions"],
        )
        assertFalse("message_id" in props, "The NPS survey has no message")

        // A poll's answer names the in-app message it came in.
        AnalyticsHelper.trackSurveySent("s2", "sub2", listOf(SurveyQuestionRef("q9", "Pick one")), mapOf("q9" to "Search"), completed = true, messageId = "poll-1")
        assertEquals("poll-1", recorder.last().second["message_id"])
    }

    @Test
    fun `shown and dismissed name the survey only, and a poll's message too`() {
        AnalyticsHelper.trackSurveyShown("s1")
        AnalyticsHelper.trackSurveyDismissed("s1")
        AnalyticsHelper.trackSurveyShown("s2", messageId = "poll-1")
        AnalyticsHelper.trackSurveyDismissed("s2", messageId = "poll-1")

        val poll = mapOf("\$survey_id" to "s2", "message_id" to "poll-1")
        assertEquals(
            listOf(
                "survey shown" to mapOf("\$survey_id" to "s1"),
                "survey dismissed" to mapOf("\$survey_id" to "s1"),
                "survey shown" to poll,
                "survey dismissed" to poll,
            ),
            recorder,
        )
    }

    @Test
    fun `wording overrides keep only string values of an object payload`() {
        assertEquals(
            mapOf("ideaTag" to "", "question" to "Would you recommend boxlore?"),
            SurveyAnalyticsTracks.parseCopyOverrides(mapOf("ideaTag" to "", "question" to "Would you recommend boxlore?", "n" to 3, 4 to "x")),
        )
        assertTrue(SurveyAnalyticsTracks.parseCopyOverrides("{\"ideaTag\":\"\"}").isEmpty())
        assertTrue(SurveyAnalyticsTracks.parseCopyOverrides(null).isEmpty())
    }
}
