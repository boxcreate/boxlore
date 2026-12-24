package cx.aswin.boxlore.feature.home.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import cx.aswin.boxlore.core.designsystem.theme.ArtworkTones
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.feature.home.HeroType
import cx.aswin.boxlore.feature.home.R
import cx.aswin.boxlore.feature.home.SmartHeroItem

/**
 * The Duotone hero card: the cover redrawn in the card's two inks ([ArtworkTones.inkFilter]) across the
 * top, a scalloped sticker with the time or rank over its corner, and the words on plain colour below,
 * so they never sit on the cover's own lettering.
 */
@Composable
@Suppress("LongParameterList")
internal fun DuotoneHeroCard(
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
    val filter = tones.inkFilter()
    HeroCardShell(item, "home_hero_duotone", tones.field, tones.content, onArrowClick, modifier) {
        if (maxHeight < ShortHeroHeight) {
            HeroShortBody(item, state, tones, DuotoneShortArt, onClick, onArrowClick, filter)
            return@HeroCardShell
        }
        val artHeight = minOf(maxHeight * 0.59f, DuotoneArtHeight)
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxWidth().height(artHeight)) {
                HeroCover(item, state, Modifier.fillMaxSize().clip(DuotoneArtShape), filter)
                heroStamp(item)?.let { DuotoneSticker(it, tones, Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 10.dp)) }
            }
            Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), contentAlignment = Alignment.CenterStart) {
                HeroWords(heroTitle(item), heroSupportingName(item), tones.content, tones.softContent, HeroTitleSteps)
            }
            HeroActions(
                pause = state.pause,
                resume = state.resume,
                colors = HeroActionColors.filling(tones, state.progress),
                item = item,
                onPlayClick = onClick,
                onDetailsClick = onArrowClick,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                progress = state.progress,
            )
        }
    }
}

/** What a sticker says: a big [value] over a small [caption]. */
internal data class HeroStamp(val value: String, val caption: String?)

/** The time left or a new episode's length (hours over minutes), the chart rank, or the trend; null when there is nothing to say. */
@Composable
internal fun heroStamp(item: SmartHeroItem): HeroStamp? {
    if (item.type == HeroType.SPOTLIGHT) {
        return when (val context = remember(item.label, item.podcast.genre) { heroSpotlightContext(item.label, item.podcast.genre) }) {
            is HeroSpotlightContext.Rank ->
                HeroStamp(stringResource(R.string.home_hero_rank_number, context.number), stringResource(R.string.home_hero_rank_market, heroMarketName(context.market)))
            is HeroSpotlightContext.Genre -> HeroStamp(context.name, stringResource(R.string.home_hero_trending))
            is HeroSpotlightContext.General -> HeroStamp(heroStateLabel(context.label), null)
        }
    }
    val resume = item.type == HeroType.RESUME
    val minutes = HomeHeroStyle.minutes(item.podcast, resume) ?: return heroReason(item)?.let { HeroStamp(it, null) }
    val stacked = minutes >= 60 && minutes % 60 != 0
    val value = if (stacked) stringResource(R.string.home_hero_hours_minutes_stacked, minutes / 60, minutes % 60) else heroDurationText(minutes)
    return HeroStamp(value, if (resume) stringResource(R.string.home_hero_time_left) else heroReason(item))
}

@Composable
private fun DuotoneSticker(stamp: HeroStamp, tones: ArtworkTones, modifier: Modifier) {
    val side = DuotoneStickerSize * LocalDensity.current.fontScale.coerceIn(1f, 1.3f)
    Column(
        modifier.heroPeekFade(heroPeekContent()).size(side).background(tones.accent, HeroScallop).padding(DuotoneStickerEdge).background(tones.field, HeroScallop).testTag("home_hero_sticker")
            .padding(DuotoneStickerInset).rotate(-6f),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        val lines = stamp.value.count { it == '\n' } + 1
        // A genre or a state in words ("True Crime") is smaller than a number, on up to two lines.
        val wordy = stamp.value.none(Char::isDigit)
        val size =
            when {
                wordy -> 16.sp
                lines > 1 -> 21.sp
                else -> 27.sp
            }
        Text(
            stamp.value,
            style = MaterialTheme.typography.titleLarge.copy(fontSize = size, lineHeight = 1.05.em, fontWeight = GoogleSansWeight.bold),
            color = tones.content,
            textAlign = TextAlign.Center,
            maxLines = if (wordy) 2 else lines,
            softWrap = wordy,
            // An ellipsis without wrapping would fold "98h" over "39m" onto one line; numbers always shrink to fit.
            overflow = if (wordy) TextOverflow.Ellipsis else TextOverflow.Clip,
            autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = size, stepSize = 0.5.sp),
            modifier = Modifier.weight(1f, fill = false).testTag("home_hero_duration"),
        )
        stamp.caption?.let {
            HeroFitLine(
                listOf(it),
                MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, lineHeight = 13.sp),
                tones.softContent,
                "home_hero_context",
                align = TextAlign.Center,
                minSize = 8.sp,
            )
        }
    }
}

/**
 * The Duotone collection card: tiles of each episode's cover in its own two inks over a deep panel with
 * its title and time, and Play on the line where they meet.
 */
@Composable
@Suppress("LongParameterList")
internal fun DuotoneHeroGridCard(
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
    HeroCollectionCard(
        items,
        title,
        mode,
        onCellClick,
        onPlaybackClick,
        HeroPlayingState(currentPlayingPodcastId, currentPlayingEpisodeId, isPlaying),
        tag = "home_hero_duotone_collection",
        modifier = modifier,
        artworkFilter = { rememberHeroTones(it.imageUrl).inkFilter() },
    ) { tile, wide, cell -> DuotoneTile(tile, wide, cell) }
}

@Composable
private fun DuotoneTile(tile: HeroTile, wide: Boolean, modifier: Modifier) {
    val tones = tile.tones
    val peek = heroPeekContent()
    Box(modifier.clip(DuotoneTileShape).background(tones.raised).heroTileOpens(tile, DuotoneTileShape)) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                HeroTileCover(tile, Modifier.fillMaxSize(), tones.inkFilter())
            }
            Column(Modifier.fillMaxWidth().background(tones.accent).heroPeekFade(peek).padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 9.dp)) {
                HeroTileTitle(tile, tones.onAccent, if (wide) DuotoneWideSteps else HeroTileSteps, Modifier.fillMaxWidth().padding(end = if (wide) 48.dp else 0.dp))
                HeroTileTime(tile, tones.onAccent, Modifier.padding(top = 2.dp))
            }
        }
        HeroTilePlay(tile, tones.accent, tones.onAccent, Modifier.align(Alignment.TopEnd).padding(2.dp))
    }
}

/** A twelve-lobed scalloped sticker or button. */
internal object HeroScallop : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Generic(haloCookiePath(size, 0f, mirror = false, lobes = HeroScallopLobes))
}

internal const val HeroScallopLobes = 12
private val DuotoneArtHeight = 246.dp
private val DuotoneStickerSize = 96.dp

/** The sticker's outline, which keeps it apart from a cover as pale as itself. */
private val DuotoneStickerEdge = 3.dp
private val DuotoneStickerInset = 14.dp
private val DuotoneArtShape = RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp)
private val DuotoneShortArt = RoundedCornerShape(24.dp)
private val DuotoneTileShape = RoundedCornerShape(20.dp)
private val DuotoneWideSteps = listOf(HeroTitleStep(18, 22, 1), HeroTitleStep(16, 20, 2))
