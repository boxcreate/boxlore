package cx.aswin.boxlore.feature.briefing

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.R
import cx.aswin.boxlore.core.designsystem.briefing.BriefingRegionMenu
import cx.aswin.boxlore.core.designsystem.briefing.BriefingStoryBadgeSize
import cx.aswin.boxlore.core.designsystem.briefing.briefingRegionLabel
import cx.aswin.boxlore.core.designsystem.briefing.briefingTextStyle
import cx.aswin.boxlore.core.designsystem.components.BoxloreScrollableCenteredColumn
import cx.aswin.boxlore.core.designsystem.layout.boxloreHorizontalSafePadding
import cx.aswin.boxlore.core.designsystem.layout.boxloreReadingColumn
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.designsystem.theme.ShimmerScope
import cx.aswin.boxlore.core.designsystem.theme.m3Shimmer
import cx.aswin.boxlore.feature.briefing.R as BriefingR
import java.time.LocalDate

/**
 * The edition loading in the page's own layout. The cover art is bundled, so the head for the chosen
 * edition shows at once with its edition menu; the headline, buttons, seek bar and stories shimmer in
 * their final places, so the page settles in place instead of swapping a spinner for content.
 */
@Composable
internal fun BriefingLoadingContent(region: String, layout: BriefingPageLayout, onRegion: (String) -> Unit) {
    val label = stringResource(R.string.briefing_loading_edition, stringResource(briefingRegionLabel(region)))
    val today = remember { LocalDate.now().toString() }
    val page = Modifier.fillMaxSize().testTag("briefingLoading").semantics { contentDescription = label }
    ShimmerScope(active = true) {
        val header: @Composable () -> Unit = {
            Column {
                BriefingHeadBlock(region, today, layout, onRegion)
                LoadingHeaderBlocks()
            }
        }
        val split = layout.split
        if (split != null) {
            Row(page.boxloreHorizontalSafePadding(), horizontalArrangement = Arrangement.spacedBy(split.gap)) {
                Box(Modifier.width(split.start).fillMaxHeight().verticalScroll(rememberScrollState())) { header() }
                Column(Modifier.weight(1f).widthIn(max = BRIEFING_STORY_LIST_MAX_DP.dp).padding(end = BRIEFING_LIST_END_DP.dp).fillMaxHeight().verticalScroll(rememberScrollState())) {
                    Spacer(Modifier.height(layout.top + if (layout.short) 6.dp else 16.dp))
                    StoryLineSkeleton()
                }
            }
        } else {
            // Scrolls in short windows, where the placeholders run past the first screen.
            Column(page.verticalScroll(rememberScrollState())) {
                Column(Modifier.boxloreReadingColumn().boxloreHorizontalSafePadding()) {
                    header()
                    StoryLineSkeleton(Modifier.padding(start = 8.dp, top = 10.dp, end = 8.dp))
                    Spacer(Modifier.height(layout.bottom))
                }
            }
        }
    }
}

/** The two-line headline, the buttons and the seek bar, as placeholders. */
@Composable
private fun LoadingHeaderBlocks() {
    Column(Modifier.padding(start = 20.dp, top = 30.dp, end = 20.dp)) {
        LoadingBlock(Modifier.fillMaxWidth(0.9f).height(26.dp), CircleShape)
        LoadingBlock(Modifier.padding(top = 12.dp).fillMaxWidth(0.66f).height(26.dp), CircleShape)
        LoadingBlock(Modifier.padding(top = 26.dp).fillMaxWidth().height(60.dp), CircleShape)
        LoadingBlock(Modifier.padding(top = 25.dp, bottom = 19.dp).fillMaxWidth().height(10.dp), CircleShape)
    }
}

/** The stories' line with its shapes, the first story open, as placeholders. Inside a [ShimmerScope]. */
@Composable
private fun StoryLineSkeleton(modifier: Modifier = Modifier) {
    val line = MaterialTheme.colorScheme.surfaceContainer
    Column(
        modifier.fillMaxWidth().drawBehind {
            val start = 34.dp.toPx()
            val x = if (layoutDirection == LayoutDirection.Ltr) start else size.width - start
            drawLine(line, Offset(x, 32.dp.toPx()), Offset(x, size.height), 4.dp.toPx(), StrokeCap.Round)
        },
    ) {
        StorySkeleton(0.78f, lines = 4)
        StorySkeleton(0.66f)
        StorySkeleton(0.78f)
    }
}

@Composable
private fun StorySkeleton(title: Float, lines: Int = 0) {
    Row(Modifier.padding(start = 18.dp, top = 16.dp, end = 22.dp, bottom = 20.dp)) {
        // Opaque under its shimmer, so the line stays behind it as it does behind a story's shape.
        Box(Modifier.background(MaterialTheme.colorScheme.surface, CircleShape)) { LoadingBlock(Modifier.size(BriefingStoryBadgeSize), CircleShape) }
        Column(Modifier.padding(start = 17.dp, top = 6.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            LoadingBlock(Modifier.fillMaxWidth(title).height(20.dp), CircleShape)
            repeat(lines) { line -> LoadingBlock(Modifier.fillMaxWidth(if (line == lines - 1) 0.5f else 0.95f).height(12.dp), CircleShape) }
        }
    }
}

@Composable
private fun LoadingBlock(modifier: Modifier, shape: Shape) {
    val ink = MaterialTheme.colorScheme.onSurface
    Box(modifier.m3Shimmer(baseColor = ink.copy(alpha = 0.10f), highlightColor = ink.copy(alpha = 0.20f), shape = shape))
}

/** In the stories' place: their placeholders while they load, or a line saying there is no text. Both are read out. */
@Composable
internal fun BriefingStoriesPlaceholder(loading: Boolean) {
    val text = stringResource(storiesPlaceholderText(loading))
    if (loading) {
        ShimmerScope(active = true) {
            StoryLineSkeleton(
                Modifier.testTag(BRIEFING_STORIES_LOADING_TAG).clearAndSetSemantics {
                    contentDescription = text
                    liveRegion = LiveRegionMode.Polite
                },
            )
        }
        return
    }
    Text(
        text,
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(32.dp)).padding(horizontal = 20.dp, vertical = 22.dp).semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.onSurface,
        style = briefingTextStyle(16, 24),
    )
}

/** The stories' loading placeholder's test tag. */
internal const val BRIEFING_STORIES_LOADING_TAG = "briefing_stories_loading"

@StringRes
internal fun storiesPlaceholderText(loading: Boolean): Int =
    if (loading) BriefingR.string.briefing_screen_stories_loading else BriefingR.string.briefing_screen_stories_unavailable

/**
 * An edition that failed to load: what happened, then Try again and the edition menu. It clears the
 * floating buttons at the top and the mini player at the bottom, and scrolls in short windows.
 */
@Composable
internal fun BriefingErrorContent(state: BriefingUiState.Error, top: Dp, bottom: Dp, onRegionSelect: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    // Every message says what happened, then what to do: the first sentence is the title.
    val (title, advice) = remember(state.message) { state.message.substringBefore(". ") to state.message.substringAfter(". ", "") }
    BoxloreScrollableCenteredColumn(
        modifier = Modifier.fillMaxSize().boxloreHorizontalSafePadding().testTag("briefingError"),
        contentPadding = PaddingValues(start = 32.dp, end = 32.dp, top = top + BRIEFING_TOP_BAND_HEIGHT + 8.dp, bottom = bottom),
    ) {
        Box(Modifier.size(116.dp).background(scheme.surfaceContainer, RoundedCornerShape(topStart = 58.dp, topEnd = 58.dp, bottomStart = 22.dp, bottomEnd = 22.dp)), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Close, null, Modifier.size(44.dp), tint = scheme.tertiary)
        }
        Text(title.removeSuffix("."), Modifier.padding(top = 24.dp).widthIn(max = 420.dp), textAlign = TextAlign.Center, style = briefingTextStyle(24, 30))
        if (advice.isNotEmpty()) {
            Text(advice, Modifier.padding(top = 10.dp).widthIn(max = 420.dp), color = scheme.onSurfaceVariant, textAlign = TextAlign.Center, style = briefingTextStyle(16, 24, GoogleSansWeight.regular))
        }
        // The page's one way forward, filled; the edition menu below stays quiet.
        Button(onClick = { onRegionSelect(state.selectedRegion) }, modifier = Modifier.padding(top = 24.dp).heightIn(min = 56.dp), contentPadding = PaddingValues(horizontal = 32.dp)) {
            Text(stringResource(R.string.briefing_try_again), style = briefingTextStyle(16, 21))
        }
        BriefingRegionMenu(state.selectedRegion, onRegionSelect, Modifier.padding(top = 10.dp))
    }
}
