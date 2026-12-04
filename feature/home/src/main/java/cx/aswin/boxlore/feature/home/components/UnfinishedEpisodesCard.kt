package cx.aswin.boxlore.feature.home.components

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
 * how many and how much is left, × to hide it for two weeks, then Review and Mark all played (side
 * by side when both fit, else stacked).
 */
@Composable
internal fun UnfinishedEpisodesCard(card: UnfinishedCardUi, modifier: Modifier = Modifier) {
    val color = homeMixRestingCardColor()
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = color,
        modifier = modifier.fillMaxWidth().testTag(UNFINISHED_CARD_TAG),
    ) {
        BoxWithConstraints {
            // A narrow card (a small phone, a split screen) fans two covers, leaving the words room.
            val coverCount = if (maxWidth < NARROW_CARD) NARROW_FANNED_COVERS else FANNED_COVERS
            UnfinishedCardContent(card, color, coverCount)
        }
    }
}

@Composable
private fun UnfinishedCardContent(card: UnfinishedCardUi, color: androidx.compose.ui.graphics.Color, coverCount: Int) {
    Column(
        modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FannedCovers(card.episodes.take(coverCount), ringColor = color)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f).padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = pluralStringResource(R.plurals.home_unfinished_title, card.episodes.size, card.episodes.size),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = GoogleSansWeight.semiBold,
                )
                Text(unfinishedDetailsText(card.totalRemainingMs), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = card.onHide, modifier = Modifier.align(Alignment.Top)) {
                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.home_unfinished_hide), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        TidyUpButtonPair(
            modifier = Modifier.padding(end = 8.dp),
            secondary = {
                TidyUpButton(
                    text = stringResource(R.string.home_unfinished_review),
                    icon = Icons.AutoMirrored.Rounded.List,
                    container = MaterialTheme.colorScheme.secondaryContainer,
                    content = MaterialTheme.colorScheme.onSecondaryContainer,
                    onClick = card.onReview,
                    modifier = Modifier.testTag(UNFINISHED_REVIEW_TAG),
                )
            },
            primary = {
                TidyUpButton(
                    text = stringResource(R.string.home_unfinished_mark_all),
                    icon = Icons.Rounded.DoneAll,
                    container = MaterialTheme.colorScheme.primaryContainer,
                    content = MaterialTheme.colorScheme.onPrimaryContainer,
                    onClick = card.onMarkAll,
                    modifier = Modifier.testTag(UNFINISHED_MARK_ALL_TAG),
                )
            },
        )
    }
}

@Composable
private fun TidyUpButton(text: String, icon: ImageVector, container: androidx.compose.ui.graphics.Color, content: androidx.compose.ui.graphics.Color, onClick: () -> Unit, modifier: Modifier) {
    FilledTonalButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 44.dp),
        colors = ButtonDefaults.filledTonalButtonColors(containerColor = container, contentColor = content),
        // A little tighter than Material's default, so both fit side by side on most phones.
        contentPadding = PaddingValues(start = 12.dp, top = 8.dp, end = 16.dp, bottom = 8.dp),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** "Not played in a week · 6h 25m left", or just how long they've waited when the length isn't known. */
@Composable
internal fun unfinishedDetailsText(totalRemainingMs: Long): String =
    if (totalRemainingMs > 0L) {
        // The time left stays on one line, so the text breaks after the dot rather than before "left".
        stringResource(R.string.home_unfinished_details, tidyUpDurationText(totalRemainingMs).replace(' ', '\u00A0'))
    } else {
        stringResource(R.string.home_unfinished_idle)
    }

/** Up to three covers, the middle one on top of a gentle fan, each ringed in the card's colour. */
@Composable
private fun FannedCovers(episodes: List<UnfinishedEpisode>, ringColor: androidx.compose.ui.graphics.Color) {
    Box(Modifier.size(width = COVER_SIZE + FAN_STEP * (episodes.size - 1).coerceAtLeast(0), height = 52.dp)) {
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
                    .size(COVER_SIZE)
                    .border(2.dp, ringColor, shape)
                    .clip(shape)
                    .testTag(UNFINISHED_COVER_TAG),
            )
        }
    }
}

/** A total or remaining length as Home writes it ("4h 29m"), in the app language; at least a minute. */
@Composable
internal fun tidyUpDurationText(ms: Long): String =
    LocaleFormats.duration((ms / 1_000L).coerceAtLeast(60L) / 60L * 60L, currentLocale(), LocaleFormats.DurationWidth.NARROW)

private const val FANNED_COVERS = 3
private const val NARROW_FANNED_COVERS = 2

/** Card width below which it fans fewer covers: a 360dp phone's card (296dp) still gets three. */
private val NARROW_CARD: Dp = 280.dp
private val COVER_SIZE: Dp = 44.dp
private val FAN_STEP: Dp = 21.dp
private val FAN_TILTS = listOf(-9f, 0f, 9f)

internal const val UNFINISHED_CARD_TAG = "home_unfinished_card"
internal const val UNFINISHED_COVER_TAG = "home_unfinished_cover"
internal const val UNFINISHED_REVIEW_TAG = "home_unfinished_review"
internal const val UNFINISHED_MARK_ALL_TAG = "home_unfinished_mark_all"
