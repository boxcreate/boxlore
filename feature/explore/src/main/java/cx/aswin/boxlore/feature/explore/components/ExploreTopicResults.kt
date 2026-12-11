package cx.aswin.boxlore.feature.explore.components

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridScope
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Newspaper
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SentimentVerySatisfied
import androidx.compose.material.icons.rounded.SportsBaseball
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.catalog.content.CuratedMoods
import cx.aswin.boxlore.core.designsystem.list.LazyListKeyPolicy
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.designsystem.theme.rememberSectionHeaderFontFamily
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.feature.explore.R
import cx.aswin.boxlore.feature.explore.logic.ExploreCheckedRead
import cx.aswin.boxlore.feature.explore.logic.ExploreQuickCheck
import cx.aswin.boxlore.feature.explore.orderedExploreItems

/**
 * Topic destinations retain the catalog's ordering and card positions. A collection refused until
 * this phone passes the quick check ([check]) offers the check instead of Try again. The heading
 * shows [titleRes] in the app's language (else [title]) and looks its mood up by [vibeId] (its icon
 * and translated subtitle); a server row's collection that isn't a mood shows its [iconName] and no
 * subtitle.
 */
@Suppress("LongParameterList") // The collection's answer and the actions for each of its states.
internal fun LazyStaggeredGridScope.exploreTopicResults(
    title: String,
    podcasts: List<Podcast>,
    loading: Boolean,
    onBack: () -> Unit,
    onPodcastClick: (Podcast, Int) -> Unit,
    failed: Boolean = false,
    onRetry: () -> Unit = {},
    check: ExploreQuickCheck = ExploreQuickCheck(),
    onStartCheck: () -> Unit = {},
    vibeId: String? = null,
    iconName: String? = null,
    @StringRes titleRes: Int? = null,
) {
    item(key = "topic_heading", span = StaggeredGridItemSpan.FullLine) {
        ExploreTopicHeading(titleRes?.let { stringResource(it) } ?: title, vibeId, iconName)
    }
    when {
        loading && podcasts.isEmpty() -> items(6, key = { "topic_loading_$it" }) { index ->
            Box(Modifier.testTag("topic_loading_$index")) { ExploreBrowseCardSkeleton(featured = false) }
        }
        failed && podcasts.isEmpty() && check.needs(ExploreCheckedRead.COLLECTION) -> item(key = "topic_quick_check", span = StaggeredGridItemSpan.FullLine) {
            ExploreQuickCheckNotice(
                title = stringResource(R.string.explore_check_collection_title),
                body = stringResource(R.string.explore_check_collection_body),
                checking = check.checking,
                missed = check.missed,
                onStartCheck = onStartCheck,
                modifier = Modifier.padding(vertical = 24.dp),
            )
        }
        failed && podcasts.isEmpty() -> item(key = "topic_failed", span = StaggeredGridItemSpan.FullLine) {
            ExploreLoadFailedState(
                title = stringResource(R.string.explore_topic_failed_title),
                onRetry = onRetry,
                modifier = Modifier.padding(vertical = 24.dp),
            )
        }
        podcasts.isEmpty() -> item(key = "topic_empty", span = StaggeredGridItemSpan.FullLine) {
            Column(
                Modifier.fillMaxWidth().padding(vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ExploreSearchLandingHeader(
                    title = stringResource(R.string.explore_topic_empty),
                    subtitle = stringResource(R.string.explore_topic_empty_body),
                )
                FilledTonalButton(onClick = onBack, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.explore_back_to_browse))
                }
            }
        }
        else -> orderedExploreItems(
            podcasts,
            itemKey = { index, podcast -> LazyListKeyPolicy.safeKey(podcast.id, index, prefix = "topic") },
        ) { podcast, index ->
            ExploreBrowsePodcastCard(
                podcast = podcast,
                featured = false,
                showGenre = false,
                onClick = { onPodcastClick(podcast, index) },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ExploreTopicHeading(title: String, vibeId: String?, iconName: String?) {
    val mood = remember(vibeId) { vibeId?.let(CuratedMoods::byId) }
    val icon = remember(mood?.id, iconName) { mood?.let { moodIconForId(it.id) } ?: topicIconForName(iconName) }
    val shape = MaterialShapes.Cookie6Sided.toShape()
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = shape,
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.size(52.dp),
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(26.dp))
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.headlineSmall.copy(fontFamily = rememberSectionHeaderFontFamily()),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
            mood?.let { Text(stringResource(it.subtitleRes), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

@Composable
internal fun ExploreTopicToolbar(onBack: () -> Unit, onSearch: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth().testTag("explore_topic_toolbar"),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilledTonalButton(
            onClick = onBack,
            modifier = Modifier.weight(1f, fill = false).heightIn(min = 48.dp).testTag("explore_topic_back"),
            shape = CircleShape,
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ),
        ) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(
                stringResource(R.string.explore_back_to_browse),
                modifier = Modifier.padding(start = 8.dp),
                fontWeight = GoogleSansWeight.semiBold,
            )
        }
        Box(Modifier.width(12.dp))
        FilledTonalIconButton(
            onClick = onSearch,
            modifier = Modifier.width(64.dp).height(48.dp).testTag("explore_topic_search"),
            shape = CircleShape,
        ) {
            Icon(Icons.Rounded.Search, contentDescription = stringResource(R.string.explore_search))
        }
    }
}

/**
 * The heading icon for a server row's collection by its icon name (the names Home's rows use),
 * drawn from the same icon family as the mood chips; any other name draws the generic one.
 */
internal fun topicIconForName(name: String?): ImageVector = topicIcons[name?.lowercase()] ?: Icons.Rounded.AutoAwesome

private val topicIcons: Map<String, ImageVector> =
    mapOf(
        "headlines" to Icons.Rounded.Newspaper,
        "uplifting" to Icons.Rounded.Bolt,
        "business" to Icons.Rounded.Work,
        "science" to Icons.Rounded.Science,
        "technology" to Icons.Rounded.Computer,
        "creativity" to Icons.Rounded.Palette,
        "comedy" to Icons.Rounded.SentimentVerySatisfied,
        "screen" to Icons.Rounded.Movie,
        "sports" to Icons.Rounded.SportsBaseball,
        "true_crime" to Icons.Rounded.Fingerprint,
        "history" to Icons.Rounded.AccountBalance,
        "mystery" to Icons.Rounded.Visibility,
        "commute" to Icons.Rounded.DirectionsCar,
        "learning" to Icons.Rounded.Psychology,
        "conversation" to Icons.Rounded.RecordVoiceOver,
        "explore" to Icons.Rounded.Explore,
    )
