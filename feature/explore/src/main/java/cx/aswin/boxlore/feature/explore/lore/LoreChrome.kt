package cx.aswin.boxlore.feature.explore.lore

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import cx.aswin.boxlore.core.designsystem.components.OptimizedImage
import cx.aswin.boxlore.core.designsystem.text.currentLocale
import cx.aswin.boxlore.core.designsystem.theme.rememberGoogleSansFamily
import cx.aswin.boxlore.core.model.text.LocaleFormats
import cx.aswin.boxlore.feature.explore.LearnCuriosityCard
import cx.aswin.boxlore.feature.explore.R
import cx.aswin.boxlore.feature.explore.artworkSources
import cx.aswin.boxlore.feature.explore.loreControlClickable
import cx.aswin.boxlore.feature.explore.loreDurationMinutes

/** A button's words, as large as fits on one line. */
@Composable
internal fun LoreButtonLabel(text: String, color: Color, modifier: Modifier = Modifier, maxLines: Int = 1, size: Int = LABEL_SIZE) =
    LoreButtonLabel(text, { color }, modifier, maxLines, size)

/** The same in a [color] that changes while the page turns. */
@Composable
internal fun LoreButtonLabel(text: String, color: ColorProducer, modifier: Modifier = Modifier, maxLines: Int = 1, size: Int = LABEL_SIZE) {
    BasicText(
        text = text,
        modifier = modifier,
        color = color,
        style = TextStyle(fontFamily = rememberGoogleSansFamily(weight = 600, opticalSize = 20f), fontSize = size.sp, lineHeight = 1.15.em, textAlign = TextAlign.Center),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = size.sp, stepSize = 0.5.sp),
    )
}

/** Turns a question back from its hint. */
@Composable
internal fun LoreBackButton(palette: LorePalette, height: Float, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.testTag(LORE_BACK_TAG)
            .height(height.dp)
            .loreControlClickable(enabled = true, shape = CircleShape, onClick = onClick)
            .background(palette.shape)
            .padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = null, tint = palette.onShape, modifier = Modifier.size(22.dp))
        LoreButtonLabel(stringResource(R.string.lore_back_to_question), palette.onShape, Modifier.weight(1f, fill = false), size = BACK_LABEL_SIZE)
    }
}

/**
 * The episode behind the question: its cover, its name, and its length and show. Opens the episode.
 * The second line has [metaLines], and what a short name leaves over. With a [motion] it
 * fills its place, which is the same for every question, and moves while the page turns.
 */
@Composable
internal fun LoreSource(
    look: LoreCardLook,
    metaLines: Int,
    onEpisode: () -> Unit,
    modifier: Modifier = Modifier,
    showsCover: Boolean = true,
    motion: LoreMotion? = null,
) {
    val card = look.card
    val palette = look.scene.palette
    val still = motion?.cover ?: Modifier
    Row(
        modifier.fillMaxWidth()
            .testTag(LORE_SOURCE_TAG)
            .loreControlClickable(enabled = true, shape = RoundedCornerShape(12.dp), onClickLabel = stringResource(R.string.lore_action_details), onClick = onEpisode),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showsCover) LoreCover(card, palette, Modifier.size(LoreFrame.COVER.dp).then(still), corner = 8.dp, proxyWidth = 160)
        var titleLines by remember(card.episodeTitle) { mutableIntStateOf(LoreFrame.TITLE_LINES) }
        Column(Modifier.weight(1f).then(if (motion == null) Modifier else Modifier.fillMaxHeight().then(motion.words)), verticalArrangement = Arrangement.Center) {
            Text(
                card.episodeTitle,
                color = palette.ink,
                style = loreText(18, 24, 600),
                maxLines = LoreFrame.TITLE_LINES,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { titleLines = it.lineCount },
            )
            Text(
                loreShowLine(card, look.minutesLeft),
                color = palette.ink,
                style = loreText(15, 21, 450),
                maxLines = metaLines + (LoreFrame.TITLE_LINES - titleLines).coerceAtLeast(0),
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = palette.ink, modifier = still)
    }
}

/** The whole cover, never cropped. */
@Composable
internal fun LoreCover(card: LearnCuriosityCard, palette: LorePalette, modifier: Modifier, corner: Dp, proxyWidth: Int) {
    val sources = remember(card) { card.artworkSources }
    OptimizedImage(
        url = sources.firstOrNull(),
        proxyWidth = proxyWidth,
        contentDescription = null,
        contentScale = ContentScale.Fit,
        fallbackUrls = sources.drop(1),
        modifier = modifier.clip(RoundedCornerShape(corner)).background(palette.soft),
    )
}

/** "15 min · Episode name", or what is left of it while it plays. */
@Composable
internal fun loreEpisodeLine(card: LearnCuriosityCard, minutesLeft: Long?): String =
    listOfNotNull(loreLength(card, minutesLeft), card.episodeTitle.takeIf { it.isNotBlank() }).joinToString(" · ")

/** "15 min · Show name", or what is left of the episode while it plays. */
@Composable
internal fun loreShowLine(card: LearnCuriosityCard, minutesLeft: Long?): String =
    listOfNotNull(loreLength(card, minutesLeft), card.podcastTitle ?: stringResource(R.string.lore_podcast_fallback)).joinToString(" · ")

@Composable
private fun loreLength(card: LearnCuriosityCard, minutesLeft: Long?): String? = if (minutesLeft != null) {
    stringResource(R.string.lore_time_left, LocaleFormats.duration(minutesLeft * SECONDS_PER_MINUTE, currentLocale()))
} else {
    loreDurationMinutes(card.duration)?.let { stringResource(R.string.explore_duration_minutes, it) }
}

/** Lore's smaller text. Sizes are in sp, so it follows the phone's text size. */
@Composable
internal fun loreText(size: Int, line: Int, weight: Int, lineBreak: LineBreak = LineBreak.Paragraph): TextStyle =
    TextStyle(fontFamily = rememberGoogleSansFamily(weight = weight, opticalSize = size.toFloat()), fontSize = size.sp, lineHeight = line.sp, lineBreak = lineBreak)

internal const val LORE_SOURCE_TAG = "lore_source"
internal const val LORE_BACK_TAG = "lore_back"

private const val LABEL_SIZE = 20
private const val BACK_LABEL_SIZE = 17
private const val SECONDS_PER_MINUTE = 60L
