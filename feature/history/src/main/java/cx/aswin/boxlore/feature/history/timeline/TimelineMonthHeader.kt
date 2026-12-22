package cx.aswin.boxlore.feature.history.timeline

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.components.ConnectedOptionSelector
import cx.aswin.boxlore.feature.history.R
import cx.aswin.boxlore.feature.history.insights.BigNumber
import cx.aswin.boxlore.feature.history.insights.numberWidth
import cx.aswin.boxlore.feature.history.story.StoryType

/** A month's name and its facts, with the Days|Shows toggle on the right when [grouping] is given (the first month). */
@Composable
internal fun TimelineMonthHeader(
    title: String,
    meta: String,
    grouping: TimelineGrouping?,
    onGroupingChange: (TimelineGrouping) -> Unit,
    modifier: Modifier = Modifier,
) {
    val titles = @Composable { place: Modifier ->
        Column(modifier = place.semantics(mergeDescendants = true) { }, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            BigNumber(title, 34f, 20f, MaterialTheme.colorScheme.onSurface, Modifier.semantics { heading() })
            Text(meta, style = StoryType.of(16f, 20f), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    val titleWidth = numberWidth(title, 24f)
    val toggleWidth = groupingToggleWidth()
    BoxWithConstraints(modifier.fillMaxWidth()) {
        if (grouping != null && titleWidth + 12.dp + toggleWidth > maxWidth) {
            // No room beside a long month: the toggle goes under it.
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                titles(Modifier.fillMaxWidth())
                TimelineGroupingToggle(grouping, onGroupingChange)
            }
        } else {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                titles(Modifier.weight(1f))
                if (grouping != null) TimelineGroupingToggle(grouping, onGroupingChange)
            }
        }
    }
}

/** The options' names in the listener's language, and the width two equal halves need for them. */
@Composable
private fun groupingOptions() = listOf(TimelineGrouping.DAYS to stringResource(R.string.history_group_days), TimelineGrouping.SHOWS to stringResource(R.string.history_group_shows))

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun groupingToggleWidth(): Dp {
    val style = TimelineType.label
    val measurer = rememberTextMeasurer()
    val options = groupingOptions()
    val widest = with(LocalDensity.current) { options.maxOf { (_, text) -> measurer.measure(text, style).size.width }.toDp() }
    return (widest + GroupingPadding * 2 + 2.dp) * 2 + ButtonGroupDefaults.ConnectedSpaceBetween
}

/** Days|Shows: two 40dp halves, 2dp apart, outer corners 20 and inner 6; the chosen one primary. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TimelineGroupingToggle(grouping: TimelineGrouping, onChange: (TimelineGrouping) -> Unit) {
    val label = stringResource(R.string.history_group_by)
    // As wide as its two equal segments need (the connected selector fills whatever width it gets).
    val wanted = groupingToggleWidth()
    BoxWithConstraints {
        ConnectedOptionSelector(
            options = groupingOptions(),
            selected = grouping,
            onSelect = onChange,
            labelStyle = TimelineType.label,
            contentPadding = PaddingValues(horizontal = GroupingPadding),
            colors = historySelectorColors(),
            modifier = Modifier.width(wanted).then(groupingToggleHeight(maxWidth, wanted)?.let { Modifier.height(it) } ?: Modifier).semantics { contentDescription = label },
        )
    }
}

/**
 * The toggle's fixed height when it gets the [wanted] width out of [available]: then both halves sit
 * side by side. In less room the selector may wrap or stack its options, so its height is left free.
 */
internal fun groupingToggleHeight(available: Dp, wanted: Dp): Dp? = if (available >= wanted) GroupingHeight else null

private val GroupingHeight = 40.dp

private val GroupingPadding = 14.dp
