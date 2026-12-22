package cx.aswin.boxlore.feature.history.insights

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.model.ListeningPeriod
import cx.aswin.boxlore.feature.history.R
import cx.aswin.boxlore.feature.history.story.StoryArt
import cx.aswin.boxlore.feature.history.story.StoryNames
import cx.aswin.boxlore.feature.history.story.StoryPalette
import cx.aswin.boxlore.feature.history.story.StoryShow
import cx.aswin.boxlore.feature.history.story.StoryText
import cx.aswin.boxlore.feature.history.story.StoryType
import kotlin.math.sqrt

/** The genre the period is told by, its two amounts drawn to scale, over tiles for the two biggest others. */
@Composable
internal fun GenresCard(story: GenreStory, period: ListeningPeriod, palette: StoryPalette) {
    val joined = story.others.isNotEmpty()
    val foot = if (joined) JoinCorner else CardCorner
    Column(verticalArrangement = Arrangement.spacedBy(JoinGap)) {
        ColorCard(palette.onContainer, shape = RoundedCornerShape(CardCorner, CardCorner, foot, foot)) {
            CardHeadline(story.headline(), palette.deep, palette.vivid)
            GenreScale(story, period, palette, Modifier.padding(top = 20.dp))
        }
        if (joined) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(JoinGap)) {
                story.others.forEachIndexed { index, genre ->
                    val shape = RoundedCornerShape(
                        topStart = JoinCorner,
                        topEnd = JoinCorner,
                        bottomEnd = if (index == story.others.lastIndex) CardCorner else JoinCorner,
                        bottomStart = if (index == 0) CardCorner else JoinCorner,
                    )
                    val (color, text) = if (index == 0) palette.dusk to palette.onContainer else palette.onGreen to palette.greenInk
                    GenreTile(genre, story.totalMs, color, text, Modifier.weight(1f).clip(shape))
                }
            }
        }
    }
}

/** One of the two amounts: its listening, what it is, and its colours. */
private class Amount(val ms: Long, val caption: String?, val color: Color, val text: Color)

/** The bigger amount as a big scallop and the smaller one beside its foot, each as large as its hours. */
@Composable
private fun GenreScale(story: GenreStory, period: ListeningPeriod, palette: StoryPalette, modifier: Modifier) {
    val genre = story.main
    val now = Amount(genre.ms, null, palette.vivid, Color.White)
    val before = genre.previousMs?.let { Amount(it, beforeText(period), palette.paleBar, palette.deep) }
    val shrank = story.move == GenreMove.SHRANK
    val big = if (shrank && before != null) before else now
    val small = when {
        story.move == GenreMove.LEADS -> null
        shrank -> Amount(genre.ms, stringResource(R.string.history_ins_now), palette.vivid, Color.White)
        else -> before
    }
    val style = StoryType.of(15f, 20f)
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val scale = small?.let { sqrt(it.ms.toFloat() / big.ms.coerceAtLeast(1L)).coerceIn(0f, 1f) } ?: 0f
        val side = minOf(MOST_SIDE, (maxWidth - 8.dp) / (1f + scale))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
                if (small != null) ColorShape(small.color, Scallops.small, Modifier.size(maxOf(side * scale, LEAST_SIDE))) else Spacer(Modifier.width(0.dp))
                BigGenre(big, genre.shows.takeIf { !shrank }.orEmpty(), side)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.Top) {
                if (small != null) {
                    Column(Modifier.weight(1f).semantics(mergeDescendants = true) { }) {
                        BigNumber(StoryText.hoursShort(small.ms), 24f, 18f, palette.deep)
                        small.caption?.let { Text(it, style = style, color = palette.deep) }
                    }
                }
                if (shrank) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { genre.shows.forEach { StoryArt(it, 48f, 13f) } }
                } else {
                    Text(mostly(genre, story.totalMs, palette), style = style, color = palette.deep, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

private val MOST_SIDE = 256.dp
private val LEAST_SIDE = 20.dp

@Composable
private fun BigGenre(amount: Amount, shows: List<StoryShow>, side: Dp) {
    ColorShape(amount.color, Scallops.large, Modifier.size(side)) {
        Column(Modifier.semantics(mergeDescendants = true) { }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (shows.isNotEmpty()) {
                val cover = side.value * COVER_SHARE
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { shows.forEach { StoryArt(it, cover, cover * 0.23f) } }
            }
            BigNumber(StoryText.hoursLong(amount.ms), side.value * NUMBER_SHARE, 16f, amount.text, Modifier.padding(horizontal = 20.dp))
            amount.caption?.let { Text(it, style = StoryType.of(15f, 19f, GoogleSansWeight.medium), color = amount.text, textAlign = TextAlign.Center, modifier = Modifier.width(side * 0.7f)) }
        }
    }
}

private const val COVER_SHARE = 0.335f
private const val NUMBER_SHARE = 0.145f

/** "Mostly Sherlock Holmes Short Stories" when one show had most of the genre; else the genre's part of the listening. */
@Composable
private fun mostly(genre: GenreTime, totalMs: Long, palette: StoryPalette) =
    genre.shows.firstOrNull()?.takeIf { it.ms * 2 >= genre.ms }?.let { StoryNames.colored(StoryNames.read(stringResource(R.string.history_ins_genre_mostly, StoryNames.mark(it.name))), palette.vivid) }
        ?: StoryNames.read(stringResource(R.string.history_ins_share, InsightsWording.percent(genre.ms.toFloat() / totalMs)))

@Composable
private fun GenreTile(genre: GenreTime, totalMs: Long, color: Color, text: Color, modifier: Modifier) {
    Column(modifier.fillMaxHeight().background(color).heightIn(min = 176.dp).padding(horizontal = 20.dp, vertical = 18.dp), verticalArrangement = Arrangement.SpaceBetween) {
        Column(Modifier.semantics(mergeDescendants = true) { }) {
            Text(StoryText.genre(genre.genre), style = StoryType.of(16f, 20f, GoogleSansWeight.semiBold), color = text)
            BigNumber(StoryText.hoursShort(genre.ms), 40f, 24f, text)
            Text(genre.changeText(totalMs), style = StoryType.of(15f, 20f), color = text)
        }
        Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) { genre.shows.forEach { Box { StoryArt(it, 36f, 10f) } } }
    }
}
