package cx.aswin.boxlore.feature.home.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cx.aswin.boxlore.core.designsystem.theme.ArtworkTones
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.feature.home.HeroType
import cx.aswin.boxlore.feature.home.SmartHeroItem

/**
 * The Headline hero card: the title fills the card in the largest type that fits, with the cover as a
 * pill set among its words. A title of one word stands alone, with the cover as a large pill under
 * it. The show's name (and why the card is here) runs along the top; Play is the progress bar.
 */
@Composable
@Suppress("LongParameterList")
internal fun HeadlineHeroCard(
    item: SmartHeroItem,
    onClick: () -> Unit,
    onArrowClick: () -> Unit,
    currentPlayingPodcastId: String?,
    currentPlayingEpisodeId: String?,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    val state = heroCardState(item, currentPlayingPodcastId, currentPlayingEpisodeId, isPlaying)
    val tones = rememberHeroTones(state.imageUrl)
    HeroCardShell(item, "home_hero_headline", tones.field, tones.content, onArrowClick, modifier, peekTitle = true) {
        if (maxHeight < ShortHeroHeight) {
            HeroShortBody(item, state, tones, CircleShape, onClick, onArrowClick)
            return@HeroCardShell
        }
        Column(Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 14.dp)) {
            HeadlineTop(item, tones, Modifier.padding(horizontal = 4.dp))
            Spacer(Modifier.height(10.dp))
            HeadlineTitle(item, state, tones.content, Modifier.weight(1f).fillMaxWidth().padding(horizontal = 4.dp))
            Spacer(Modifier.height(12.dp))
            HeroActions(
                pause = state.pause,
                resume = state.resume,
                colors = HeroActionColors.bold(tones, state.progress),
                item = item,
                onPlayClick = onClick,
                onDetailsClick = onArrowClick,
                progress = state.progress,
                withTime = true,
                look = HeadlineActions,
            )
        }
    }
}

/** The show's name, giving way to why the card is here, which keeps at most 60% of the line. */
@Composable
private fun HeadlineTop(item: SmartHeroItem, tones: ArtworkTones, modifier: Modifier) {
    BoxWithConstraints(modifier.fillMaxWidth().heroPeekFade(heroPeekContent())) {
        val most = maxWidth * 0.6f
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            HeroSupportingText(heroSupportingName(item), tones.softContent, Modifier.weight(1f))
            HeroFitLine(
                if (item.type == HeroType.SPOTLIGHT) heroFacts(item) else listOfNotNull(heroReason(item)),
                HeroContextTypography.label().copy(fontWeight = GoogleSansWeight.bold),
                tones.content,
                "home_hero_context",
                Modifier.widthIn(max = most),
            )
        }
    }
}

/** Where the cover goes among a title's words: after the first, or after the third of a long title. */
internal fun headlineCoverSlot(title: String): Int {
    val words = title.trim().split(HeadlineSpaces)
    if (words.size < 2) return 0
    val after = minOf(words.size - 1, if (title.length > HeadlineLongTitle) 3 else 1)
    var end = 0
    repeat(after) { index -> end = title.indexOf(words[index], end) + words[index].length }
    return end
}

/** A title without spaces (one word, or a language written without them) gets the cover under it rather than among its letters. */
internal fun headlineStandsAlone(title: String): Boolean = !title.trim().contains(HeadlineSpaces)

@Composable
private fun HeadlineTitle(item: SmartHeroItem, state: HeroCardState, color: Color, modifier: Modifier) {
    val title = heroTitle(item).trim()
    val style = heroTitleStyle().copy(letterSpacing = (-0.5).sp)
    if (headlineStandsAlone(title)) {
        BoxWithConstraints(modifier) {
            val titleMost = maxHeight * 0.6f
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                HeroTitleText(title, color, HeadlineLoneSteps, Modifier.heightIn(max = titleMost).heroPeekFade(heroPeekContent()), style)
                HeroCover(item, state, Modifier.fillMaxWidth().weight(1f).clip(CircleShape))
            }
        }
        return
    }
    val measurer = rememberTextMeasurer()
    val text = remember(title) {
        val slot = headlineCoverSlot(title)
        buildAnnotatedString {
            append(title.substring(0, slot))
            if (slot > 0) append(' ')
            appendInlineContent(HeadlineCoverId, " ")
            append(' ')
            append(title.substring(slot).trimStart())
        }
    }
    BoxWithConstraints(modifier) {
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val density = LocalDensity.current
        val fitted = remember(text, style, width, height, density) {
            fitHeroTitle(text, style, HeadlineSteps, measurer, width, height) { step ->
                text.getStringAnnotations(0, text.length).filter { it.item == HeadlineCoverId }.map { AnnotatedString.Range(headlinePlaceholder(step.size.toFloat()), it.start, it.end) }
            }
        }
        Text(
            text,
            style = fitted.style,
            color = color,
            maxLines = fitted.maxLines,
            overflow = TextOverflow.Ellipsis,
            inlineContent = mapOf(
                HeadlineCoverId to InlineTextContent(headlinePlaceholder(fitted.style.fontSize.value)) {
                    HeroCover(item, state, Modifier.fillMaxSize().clip(CircleShape), proxyWidth = 400)
                },
            ),
            modifier = Modifier.fillMaxWidth().heroPeekFade(heroPeekContent()).testTag("home_hero_title").semantics {
                heading()
                contentDescription = title
            },
        )
    }
}

/** The cover's pill beside type of [size]: as tall as its capitals, twice as wide. */
private fun headlinePlaceholder(size: Float) = Placeholder((size * 1.95f).sp, (size * 0.86f).sp, PlaceholderVerticalAlign.TextCenter)

/**
 * Headline's Jump back in and New episodes cards: a band for each episode in its own colour, with its
 * title in heavy type, its time and show, and the cover in a Material shape of the show's own, no two alike.
 */
@Composable
@Suppress("LongParameterList")
internal fun HeadlineHeroGridCard(
    items: List<Podcast>,
    title: String,
    mode: HeroGridMode,
    onCellClick: (Podcast) -> Unit,
    onPlaybackClick: (Podcast) -> Unit,
    currentPlayingPodcastId: String?,
    currentPlayingEpisodeId: String?,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    val shown = items.take(4)
    val shapes = heroShapeIndexes(shown.map { it.id })
    HeroCollectionCard(
        shown,
        title,
        mode,
        onCellClick,
        onPlaybackClick,
        HeroPlayingState(currentPlayingPodcastId, currentPlayingEpisodeId, isPlaying),
        tag = "home_hero_headline_collection",
        modifier = modifier,
        layout = HeroCollectionLayout.Rows,
    ) { tile, _, cell -> HeadlineBand(tile, heroShapeAt(shapes[shown.indexOfFirst { it === tile.podcast }.coerceAtLeast(0)]), cell) }
}

@Composable
private fun HeadlineBand(tile: HeroTile, coverShape: Shape, modifier: Modifier) {
    val tones = tile.tones
    val peek = heroPeekContent()
    Row(
        modifier.clip(HeadlineBandShape).background(tones.raised).heroTileOpens(tile, HeadlineBandShape).padding(start = 14.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).heroPeekFade(peek), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            HeroTileTitle(tile, tones.content, HeadlineBandSteps, Modifier.weight(1f, fill = false))
            HeroFitLine(
                listOf(listOfNotNull(tile.times.firstOrNull(), tile.podcast.title.takeIf { it.isNotBlank() }).joinToString(" · ")),
                MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp, lineHeight = 17.sp),
                tones.softContent,
                "${tile.tag}_time",
                minSize = 12.sp,
            )
        }
        BoxWithConstraints(contentAlignment = Alignment.Center) {
            val side = minOf(maxHeight, HeadlineBandCover)
            // Play hangs off the cover's corner, cut out of it, so the artwork stays readable.
            Box(Modifier.size(side + HeadlinePlayHang, side)) {
                HeroTileCover(tile, Modifier.size(side).clip(coverShape))
                Box(Modifier.align(Alignment.BottomEnd).offset(x = 6.dp, y = 6.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.heroPeekFade(peek).size(42.dp).background(tones.raised, CircleShape))
                    HeroTilePlay(tile, tones.accent, tones.onAccent, size = 36.dp)
                }
            }
        }
    }
}

internal val HeadlineActions = HeroActionLook(height = 64.dp, details = 66.dp, outer = 32.dp)
private val HeadlineSpaces = Regex("\\s+")
private const val HeadlineLongTitle = 60
private const val HeadlineCoverId = "cover"
private val HeadlineSteps = listOf(72 to 74, 66 to 68, 60 to 63, 55 to 58, 50 to 54, 46 to 50, 43 to 47, 40 to 44, 37 to 41, 34 to 38, 32 to 36, 30 to 34, 27 to 31, 24 to 28, 21 to 25).map { (size, line) -> HeroTitleStep(size, line, 10) }
private val HeadlineLoneSteps = listOf(84 to 86, 76 to 79, 70 to 73, 64 to 68, 59 to 63, 54 to 58, 46 to 50, 38 to 42, 32 to 36, 26 to 30).map { (size, line) -> HeroTitleStep(size, line, 1) } + HeroTitleStep(26, 30, 5)
private val HeadlineBandSteps = listOf(26 to 30, 23 to 27, 21 to 24, 19 to 22, 17 to 20, 15 to 18).map { (size, line) -> HeroTitleStep(size, line, 3) }
private val HeadlineBandCover = 100.dp
private val HeadlinePlayHang = 20.dp
private val HeadlineBandShape = RoundedCornerShape(20.dp)
