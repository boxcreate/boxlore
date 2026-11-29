package cx.aswin.boxlore.feature.home.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.analytics.TrackScreenView
import cx.aswin.boxlore.core.designsystem.components.BoxloreModalBottomSheet
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.feature.home.R
import cx.aswin.boxlore.feature.home.TidyUpQuestion

/**
 * Asked once, after the first Mark all played: the result with Undo on top, then whether boxlore
 * should mark episodes played after 30 days without a listen. Not now, Back or a tap outside close
 * it without turning anything on; it is never asked again. A centred dialog on wide windows.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun UnfinishedQuestionSheet(question: TidyUpQuestion, onUndo: () -> Unit, onAnswer: (turnOn: Boolean) -> Unit) {
    TrackScreenView("unfinished_auto_cleanup_question")
    BoxloreModalBottomSheet(
        onDismissRequest = { onAnswer(false) },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 24.dp).testTag(UNFINISHED_QUESTION_TAG),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (question.undo != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.tertiaryContainer, contentColor = MaterialTheme.colorScheme.onTertiaryContainer, modifier = Modifier.size(40.dp)) {
                        Box(contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(22.dp)) }
                    }
                    Text(
                        text = pluralStringResource(R.plurals.home_unfinished_marked_all, question.count, question.count),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = GoogleSansWeight.semiBold,
                        modifier = Modifier.weight(1f).padding(horizontal = 14.dp),
                    )
                    TextButton(onClick = onUndo, modifier = Modifier.testTag(UNFINISHED_QUESTION_UNDO_TAG)) { Text(stringResource(R.string.home_unfinished_undo)) }
                }
                HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)
            }
            Text(stringResource(R.string.home_unfinished_question_title), style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(R.string.home_unfinished_question_body), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.home_unfinished_question_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilledTonalButton(onClick = { onAnswer(false) }, modifier = Modifier.weight(1f).heightIn(min = 56.dp)) {
                    Text(stringResource(R.string.home_unfinished_question_not_now))
                }
                Button(onClick = { onAnswer(true) }, modifier = Modifier.weight(1f).heightIn(min = 56.dp).testTag(UNFINISHED_QUESTION_TURN_ON_TAG)) {
                    Text(stringResource(R.string.home_unfinished_question_turn_on))
                }
            }
        }
    }
}

internal const val UNFINISHED_QUESTION_TAG = "home_unfinished_question"
internal const val UNFINISHED_QUESTION_UNDO_TAG = "home_unfinished_question_undo"
internal const val UNFINISHED_QUESTION_TURN_ON_TAG = "home_unfinished_question_turn_on"
