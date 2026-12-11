package cx.aswin.boxlore.ui.announcement

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withStarted
import cx.aswin.boxlore.R
import cx.aswin.boxlore.core.analytics.AnalyticsHelper
import cx.aswin.boxlore.core.analytics.SurveyQuestionRef
import cx.aswin.boxlore.core.designsystem.analytics.TrackScreenView
import cx.aswin.boxlore.core.prefs.AnnouncementOutcome
import cx.aswin.boxlore.core.prefs.AnnouncementPoll
import cx.aswin.boxlore.core.prefs.AnnouncementQueue
import cx.aswin.boxlore.core.prefs.UserPreferencesRepository.Announcement
import java.util.UUID
import kotlinx.coroutines.launch

internal const val POLL_CHOICES_TAG = "poll_choices"
internal const val POLL_THANKS_TAG = "poll_thanks"

/**
 * A one-tap poll in the message sheet. Its first view in [session] counts as a show and sends
 * `survey shown`. One tap on an answer thanks the listener at once and marks the poll answered;
 * `survey sent` (a new submission id, the answer as the question's response) goes only once that is
 * saved, so a poll that comes back after a failed save or a lost process is never counted twice. It
 * then never shows again, and the thank-you stays until Done, the close icon, Back or a swipe closes
 * it. Not now, the close icon, a swipe or Back before an answer sends `survey dismissed` and sets it
 * aside for the rest of the session, so it comes back only while it has shows left; a tap outside
 * leaves it open. A close that can't be saved goes to
 * [onUnsavedEnding], which keeps the poll off screen for the session. Whether it was answered or
 * closed is saved with the screen, so a window change or a recreated screen keeps the thank-you,
 * never shows a closed poll again and never sends anything twice. An answer is never tied to the
 * Play review prompt.
 */
@Composable
internal fun PollMessageHost(
    announcement: Announcement,
    poll: AnnouncementPoll,
    session: String,
    store: InAppMessageStore,
    onUnsavedEnding: (Announcement) -> Unit,
) {
    TrackScreenView("in_app_announcement", send = {}) // survey shown is its view
    val scope = rememberCoroutineScope()
    val key = AnnouncementQueue.key(announcement)
    val messageId = announcement.schedule?.messageId
    var answeredHere by rememberSaveable(key) { mutableStateOf(false) }
    var closed by rememberSaveable(key) { mutableStateOf(false) }
    val answered = answeredHere || announcement.schedule?.answered == true
    // Left open into a new session, it counts there too.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(key, session) {
        // A poll composed while boxlore is in the background counts as shown only once it can be seen.
        lifecycle.withStarted {}
        if (!answered && announcementWrite(true) { store.recordView(announcement, session) }) AnalyticsHelper.trackSurveyShown(poll.surveyId, messageId)
    }
    if (closed) return
    val answer: (String) -> Unit = { choice ->
        if (!answeredHere && announcement.schedule?.answered != true) {
            answeredHere = true
            scope.launch {
                val saved = announcementWrite(false) {
                    store.finish(announcement, AnnouncementOutcome.Answered(session, poll.questionKey))
                    true
                }
                // Not saved: the question comes back so the answer can be sent again, never lost behind a thank-you.
                if (!saved) answeredHere = false
                if (saved) {
                    AnalyticsHelper.trackSurveySent(
                        surveyId = poll.surveyId,
                        submissionId = UUID.randomUUID().toString(),
                        questions = listOf(SurveyQuestionRef(poll.questionId, announcement.title)),
                        responses = mapOf(poll.questionId to choice),
                        completed = true,
                        messageId = messageId,
                    )
                }
            }
        }
    }
    val close = {
        if (!closed) {
            closed = true
            val outcome = if (answered) {
                AnnouncementOutcome.Finished
            } else {
                AnalyticsHelper.trackSurveyDismissed(poll.surveyId, messageId)
                AnnouncementOutcome.SetAside(session)
            }
            scope.launch { store.end(announcement, outcome, onUnsavedEnding) }
        }
    }
    // Hoisted so the question keeps its scroll when the window crosses into or out of the tablet layout.
    val scroll = rememberScrollState()
    val label = stringResource(R.string.announcement_poll_label)
    val parts = remember(announcement, label) { AnnouncementParts.of(announcement, pollLabel = label) }
    MaterialTheme(colorScheme = announcementColors(MaterialTheme.colorScheme, "secondary")) {
        AnnouncementSheetFrame(
            parts,
            scroll,
            dismiss = close,
            allWordsInView = true,
            words = { if (answered) PollThanks() else PollQuestion(parts, poll.choices, answer) },
        ) { modifier, _ ->
            if (answered) {
                Button(onClick = close, modifier = modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text(stringResource(R.string.announcement_poll_done), textAlign = TextAlign.Center) }
            } else {
                TextButton(onClick = close, modifier = modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.announcement_dismiss), textAlign = TextAlign.Center) }
            }
        }
    }
}

/** The question and its line, then one full-width button per answer; a long answer wraps and is never cut short. */
@Composable
private fun PollQuestion(parts: AnnouncementParts, choices: List<String>, answer: (String) -> Unit) {
    AnnouncementWords(parts)
    Column(Modifier.fillMaxWidth().padding(top = 20.dp).testTag(POLL_CHOICES_TAG), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        choices.forEach { choice ->
            FilledTonalButton(onClick = { answer(choice) }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                Text(choice, textAlign = TextAlign.Center)
            }
        }
    }
}

/** The thank-you in the question's place, read out when it appears. */
@Composable
private fun PollThanks() {
    Column(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            stringResource(R.string.announcement_poll_thanks),
            Modifier.fillMaxWidth().padding(horizontal = 12.dp).testTag(POLL_THANKS_TAG).semantics {
                heading()
                liveRegion = LiveRegionMode.Polite
            },
            style = MaterialTheme.typography.headlineMedium.copy(lineBreak = LineBreak.Heading),
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
    }
}
