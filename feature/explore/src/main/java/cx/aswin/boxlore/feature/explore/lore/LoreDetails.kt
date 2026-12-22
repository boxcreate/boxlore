package cx.aswin.boxlore.feature.explore.lore

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.feature.explore.LearnCuriosityCard
import cx.aswin.boxlore.feature.explore.R
import cx.aswin.boxlore.feature.explore.loreControlClickable
import kotlin.math.max
import kotlin.math.min

/**
 * Where the tapped-open page puts its cover and its text, in dp. The shape reaches down behind the
 * cover and ends just under it; the text starts below the lowest point of the shape's edge.
 */
internal data class LoreOpenLayout(val cover: Float, val coverTop: Float, val textTop: Float, val side: Float, val centreY: Float) {
    companion object {
        fun of(frame: LoreFrame, look: LoreLook, textScale: Float): LoreOpenLayout {
            val outline = look.outline
            val halfPage = frame.width / 2f
            // A little past the page's sides, for windows with a camera cutout or rounded corners beside it.
            val reach = max(OPEN_REACH, outline.reachToCover(halfPage + BESIDE))
            // Large text needs the room more than the cover does.
            val share = COVER_SHARE / max(1f, textScale * COVER_YIELDS)
            val cover = min(min(COVER_LARGE, frame.infoWidth), (frame.actionsTop - frame.top) * share).coerceAtLeast(COVER_LEAST)
            val underCover = outline.bottomEdge((cover / 2f + UNDER_COVER) / reach)
            val underPage = outline.bottomEdge(min(1f, halfPage / reach))
            val coverBottom = frame.top + COVER_GAP + cover
            val centreY = coverBottom + UNDER_COVER - underCover.start * reach
            return LoreOpenLayout(cover, frame.top + COVER_GAP, centreY + underPage.endInclusive * reach + TEXT_GAP, reach * 2f, centreY)
        }

        private const val OPEN_REACH = 410f
        private const val BESIDE = 48f
        private const val COVER_LARGE = 280f
        private const val COVER_LEAST = 96f
        private const val COVER_SHARE = 0.46f
        private const val COVER_YIELDS = 0.85f
        private const val COVER_GAP = 14f
        private const val UNDER_COVER = 20f
        private const val TEXT_GAP = 26f
    }
}

/** The tapped-open question: the whole cover, the question, a hint of the answer and the episode. */
@Composable
internal fun LoreOpened(
    look: LoreCardLook,
    frame: LoreFrame,
    layout: LoreOpenLayout,
    scroll: LoreScrolling,
    onEpisode: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val card = look.card
    val scene = look.scene
    val ink = scene.palette.ink
    Column(
        modifier.testTag(LORE_OPENED_TAG)
            .loreAt(frame.infoStart, frame.top)
            .size(frame.infoWidth.dp, (frame.actionsTop - frame.top - 8f).coerceAtLeast(0f).dp)
            .softEnds(scroll.state, above = scene.palette.shape, below = scene.palette.ground)
            .nestedScroll(scroll.guard)
            .verticalScroll(scroll.state),
    ) {
        Spacer(Modifier.height((layout.coverTop - frame.top).dp))
        LoreCover(card, scene.palette, Modifier.align(Alignment.CenterHorizontally).size(layout.cover.dp), corner = 28.dp, proxyWidth = 640)
        Spacer(Modifier.height((layout.textTop - layout.coverTop - layout.cover).dp))
        Text(scene.slide.sentence, color = ink, style = loreText(30, 34, 500, LineBreak.Heading), modifier = Modifier.semantics { heading() })
        LoreHint(card, scene.palette, Modifier.padding(top = 12.dp))
        LoreEpisodeRow(card, scene.palette, look.minutesLeft, onEpisode, Modifier.padding(top = 8.dp, bottom = 12.dp))
    }
}

@Composable
private fun LoreHint(card: LearnCuriosityCard, palette: LorePalette, modifier: Modifier = Modifier) {
    val hint = card.explanation?.takeIf { it.isNotBlank() } ?: return
    Text(hint, color = palette.ink, style = loreText(17, 25, 450), overflow = TextOverflow.Ellipsis, modifier = modifier)
}

@Composable
private fun LoreEpisodeRow(card: LearnCuriosityCard, palette: LorePalette, minutesLeft: Long?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth()
            .testTag(LORE_EPISODE_TAG)
            .loreControlClickable(enabled = true, shape = RoundedCornerShape(12.dp), onClickLabel = stringResource(R.string.lore_action_details), onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(loreEpisodeLine(card, minutesLeft), color = palette.ink, style = loreText(16, 23, 600), maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = palette.ink)
    }
}

/**
 * The column beside the shape in wide windows: the show, the episode and a hint of the answer. It
 * scrolls when large text needs more room; a sideways phone gets a short one that ends cleanly.
 */
@Composable
internal fun LoreBeside(card: LearnCuriosityCard, palette: LorePalette, frame: LoreFrame, minutesLeft: Long?, onPodcast: () -> Unit, onEpisode: () -> Unit) {
    val height = (frame.actionsTop - frame.top - 8f).coerceAtLeast(0f)
    val place = Modifier.loreAt(frame.infoStart, frame.top).size(frame.infoWidth.dp, height.dp)
    // Held for the short column too, so the long one keeps its place when the window grows back.
    val scroll = rememberLoreScroll("beside-${card.episodeId}")
    if (height < SHORT_COLUMN) {
        Column(place.padding(top = 6.dp)) {
            LoreSource(card, palette, minutesLeft, metaLines = 2, onPodcast = onPodcast)
            LoreHint(card, palette, Modifier.padding(top = 10.dp).weight(1f, fill = false))
        }
        return
    }
    val show = card.podcastTitle ?: stringResource(R.string.lore_podcast_fallback)
    val open = stringResource(R.string.lore_open_podcast, show)
    Column(place.softEnds(scroll, above = palette.ground, below = palette.ground).verticalScroll(scroll)) {
        Column(
            Modifier.padding(top = 20.dp).fillMaxWidth()
                .testTag(LORE_SOURCE_TAG)
                .loreControlClickable(enabled = true, shape = RoundedCornerShape(24.dp), onClickLabel = open, onClick = onPodcast),
        ) {
            LoreCover(card, palette, Modifier.size(min(COVER_BESIDE, height * COVER_BESIDE_SHARE).dp), corner = 24.dp, proxyWidth = 480)
            Text(show, color = palette.ink, style = loreText(28, 33, 600), maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 18.dp))
        }
        LoreEpisodeRow(card, palette, minutesLeft, onEpisode, Modifier.padding(top = 6.dp))
        LoreHint(card, palette, Modifier.padding(top = 8.dp, bottom = 12.dp))
    }
}

internal const val LORE_OPENED_TAG = "lore_opened"
internal const val LORE_EPISODE_TAG = "lore_episode"

private const val SHORT_COLUMN = 260f
private const val COVER_BESIDE = 168f
private const val COVER_BESIDE_SHARE = 0.36f
