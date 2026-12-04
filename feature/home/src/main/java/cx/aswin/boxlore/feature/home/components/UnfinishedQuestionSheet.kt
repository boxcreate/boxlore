package cx.aswin.boxlore.feature.home.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EventRepeat
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.analytics.TrackScreenView
import cx.aswin.boxlore.core.designsystem.components.BoxloreModalBottomSheet
import cx.aswin.boxlore.feature.home.R

/**
 * Asked once, after the snackbar of the first Mark all played has gone without Undo: whether boxlore
 * should mark episodes played after 30 days without a listen. Not now, Back or a tap outside close it
 * without turning anything on; it is never asked again. A centred dialog on wide windows.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun UnfinishedQuestionSheet(onAnswer: (turnOn: Boolean) -> Unit) {
    TrackScreenView("unfinished_auto_cleanup_question")
    BoxloreModalBottomSheet(
        onDismissRequest = { onAnswer(false) },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 24.dp).testTag(UNFINISHED_QUESTION_TAG),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.tertiaryContainer, contentColor = MaterialTheme.colorScheme.onTertiaryContainer, modifier = Modifier.size(48.dp)) {
                Box(contentAlignment = Alignment.Center) { Icon(Icons.Rounded.EventRepeat, contentDescription = null, modifier = Modifier.size(24.dp)) }
            }
            Text(
                text = stringResource(R.string.home_unfinished_question_title),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(top = 8.dp),
            )
            Text(stringResource(R.string.home_unfinished_question_body), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.home_unfinished_question_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TidyUpButtonPair(
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                gap = 10.dp,
                secondary = {
                    FilledTonalButton(onClick = { onAnswer(false) }, modifier = Modifier.heightIn(min = 52.dp)) {
                        Text(stringResource(R.string.home_unfinished_question_not_now))
                    }
                },
                primary = {
                    Button(onClick = { onAnswer(true) }, modifier = Modifier.heightIn(min = 52.dp).testTag(UNFINISHED_QUESTION_TURN_ON_TAG)) {
                        Text(stringResource(R.string.home_unfinished_question_turn_on))
                    }
                },
            )
        }
    }
}

internal const val UNFINISHED_QUESTION_TAG = "home_unfinished_question"
internal const val UNFINISHED_QUESTION_TURN_ON_TAG = "home_unfinished_question_turn_on"
