package cx.aswin.boxlore.feature.home.components

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.components.OptimizedImage
import cx.aswin.boxlore.core.designsystem.text.currentLocale
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.model.text.LocaleFormats
import cx.aswin.boxlore.core.playback.UnfinishedEpisode
import cx.aswin.boxlore.feature.home.R

/** What Home's unfinished-episodes card shows and does; null in [LocalUnfinishedCard] when it is hidden. */
@Immutable
internal data class UnfinishedCardUi(
    val episodes: List<UnfinishedEpisode>,
    val totalRemainingMs: Long,
    val onReview: () -> Unit,
    val onMarkAll: () -> Unit,
    val onHide: () -> Unit,
)

/** The card the Daily Mix module shows at its foot; provided by Home so Your shows needs no new parameters. */
internal val LocalUnfinishedCard = compositionLocalOf<UnfinishedCardUi?> { null }

/**
 * Started episodes not played for a week, at the foot of Daily Mix: up to three covers fanned out,
 * how many and how much is left, × to hide it for two weeks, then Review and Mark all played.
 */
@Composable
internal fun UnfinishedEpisodesCard(card: UnfinishedCardUi, modifier: Modifier = Modifier) {
    val color = homeMixRestingCardColor()
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = color,
        modifier = modifier.fillMaxWidth().testTag(UNFINISHED_CARD_TAG),
    ) {
        Column(
            modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FannedCovers(card.episodes.take(FANNED_COVERS), ringColor = color)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f).padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = pluralStringResource(R.plurals.home_unfinished_title, card.episodes.size, card.episodes.size),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = GoogleSansWeight.semiBold,
                    )
                    Text(stringResource(R.string.home_unfinished_idle), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (card.totalRemainingMs > 0L) {
                        Text(
                            text = stringResource(R.string.home_unfinished_total_left, tidyUpDurationText(card.totalRemainingMs)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                IconButton(onClick = card.onHide, modifier = Modifier.align(Alignment.Top)) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.home_unfinished_hide), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Row(Modifier.padding(end = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TidyUpButton(
                    text = stringResource(R.string.home_unfinished_review),
                    icon = Icons.AutoMirrored.Rounded.List,
                    container = MaterialTheme.colorScheme.secondaryContainer,
                    content = MaterialTheme.colorScheme.onSecondaryContainer,
                    onClick = card.onReview,
                    modifier = Modifier.weight(1f).testTag(UNFINISHED_REVIEW_TAG),
                )
                TidyUpButton(
                    text = stringResource(R.string.home_unfinished_mark_all),
                    icon = Icons.Rounded.DoneAll,
                    container = MaterialTheme.colorScheme.primaryContainer,
                    content = MaterialTheme.colorScheme.onPrimaryContainer,
                    onClick = card.onMarkAll,
                    modifier = Modifier.weight(1f).testTag(UNFINISHED_MARK_ALL_TAG),
                )
            }
        }
    }
}

@Composable
private fun TidyUpButton(text: String, icon: ImageVector, container: androidx.compose.ui.graphics.Color, content: androidx.compose.ui.graphics.Color, onClick: () -> Unit, modifier: Modifier) {
    FilledTonalButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 44.dp),
        colors = ButtonDefaults.filledTonalButtonColors(containerColor = container, contentColor = content),
        contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Up to three covers, the middle one on top of a gentle fan, each ringed in the card's colour. */
@Composable
private fun FannedCovers(episodes: List<UnfinishedEpisode>, ringColor: androidx.compose.ui.graphics.Color) {
    Box(Modifier.size(width = FAN_WIDTH, height = 52.dp)) {
        episodes.forEachIndexed { index, episode ->
            val tilt = FAN_TILTS.getOrElse(index) { 0f }
            val shape = RoundedCornerShape(13.dp)
            OptimizedImage(
                url = episode.imageUrl,
                fallbackUrls = listOf(episode.podcastImageUrl),
                proxyWidth = 128,
                contentDescription = null,
                modifier = Modifier
                    .offset(x = FAN_STEP * index, y = if (index == 1) 2.dp else 4.dp)
                    .rotate(tilt)
                    .size(44.dp)
                    .border(2.dp, ringColor, shape)
                    .clip(shape),
            )
        }
    }
}

/** A total or remaining length as Home writes it ("4h 29m"), in the app language; at least a minute. */
@Composable
internal fun tidyUpDurationText(ms: Long): String =
    LocaleFormats.duration((ms / 1_000L).coerceAtLeast(60L) / 60L * 60L, currentLocale(), LocaleFormats.DurationWidth.NARROW)

private const val FANNED_COVERS = 3
private val FAN_STEP: Dp = 21.dp
private val FAN_WIDTH: Dp = 86.dp
private val FAN_TILTS = listOf(-9f, 0f, 9f)

internal const val UNFINISHED_CARD_TAG = "home_unfinished_card"
internal const val UNFINISHED_REVIEW_TAG = "home_unfinished_review"
internal const val UNFINISHED_MARK_ALL_TAG = "home_unfinished_mark_all"
