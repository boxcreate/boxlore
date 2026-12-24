@file:Suppress("TooManyFunctions") // The Tide card's small parts.

package cx.aswin.boxlore.feature.home.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.WavyProgressIndicatorDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cx.aswin.boxlore.core.designsystem.layout.BoxloreCardFamily
import cx.aswin.boxlore.core.designsystem.layout.boxloreCardWidth
import cx.aswin.boxlore.core.designsystem.theme.ArtworkTones
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.designsystem.theme.expressiveClickable
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.core.prefs.HeroTideProgress
import cx.aswin.boxlore.feature.home.R
import cx.aswin.boxlore.feature.home.SmartHeroItem
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The Tide hero card: the cover across the top, and a bright panel over its lower part whose edge is the
 * progress bar. The edge waves as far as the listener has got and runs flat after it, with Play riding
 * the spot they reached and the time left beside it; cards without progress wave all the way, with Play
 * at the end. The panel rises only as far as the words need ([tidePanelTop]).
 */
@Composable
@Suppress("LongParameterList")
internal fun TideHeroCard(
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
    val hasEpisode = item.podcast.latestEpisode != null
    val drift = rememberHaloRotation(item.podcast.latestEpisode?.id ?: item.podcast.id, running = state.pause)
    HeroCardShell(item, "home_hero_tide", tones.field, tones.content, onArrowClick, modifier) {
        if (maxHeight < ShortHeroHeight) {
            HeroShortBody(item, state, tones, TideShortArt, onClick, onArrowClick)
            return@HeroCardShell
        }
        val progress = tideProgress(state.progress)
        TideCardLayout(
            progress = progress,
            cover = { HeroCover(item, state, Modifier.fillMaxSize()) },
            panel = { TidePanel(tones.field, tones.accent, progress, drift) },
            copy = { HeroWords(heroTitle(item), heroSupportingName(item), tones.content, tones.softContent, TideTitleSteps) },
            disc = {
                TidePlayDisc(
                    label = heroActionOptions(item, state.pause, state.resume, withTime = true).first(),
                    hasEpisode = hasEpisode,
                    pause = state.pause,
                    tones = tones,
                    progress = state.progress,
                    onClick = if (hasEpisode) onClick else onArrowClick,
                )
            },
            time = { align ->
                HeroFitLine(
                    heroFacts(item),
                    HeroContextTypography.label().copy(fontWeight = GoogleSansWeight.bold),
                    tones.content,
                    "home_hero_context",
                    Modifier.heroPeekFade(heroPeekContent()),
                    align,
                    minSize = 10.sp,
                )
            },
        )
    }
}

/** Resume progress easing to its new value; null on cards without any. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun tideProgress(progress: HeroProgressState?): Float? {
    val eased by animateFloatAsState(progress?.value ?: 0f, WavyProgressIndicatorDefaults.ProgressAnimationSpec, label = "tideProgress")
    return if (progress == null) null else eased
}

/**
 * Where the panel's edge sits on a [width] × [height] card (dp) whose words are [copy] tall and whose
 * time line beside Play is [time] tall: far enough up to leave both below the edge, and no lower than
 * 42dp above the cover's bottom. On tall cards it stays over the cover's lower part, below 65% of the
 * width; on cards that are wide for their height it rises with the words, so they always sit on the panel.
 */
internal fun tidePanelTop(width: Float, height: Float, copy: Float, time: Float = 18f): Float {
    val highest = width * TidePanelHighest
    val lowest = maxOf(highest, width - TidePanelLowestGap)
    val needed = height - TideBottomInset - copy - tideCopyGap(time)
    return if (needed < highest) needed.coerceAtLeast(0f) else needed.coerceAtMost(lowest)
}

/** The words start under Play and the time line beside it. */
private fun tideCopyGap(time: Float) = maxOf(TideDiscSize.value / 2f, TideTimeDrop.value + time) + 4f

/** The middle of Play on a card [width] wide: over the reached spot, but never past the card's insets; at the end without [progress]. */
internal fun tideDiscCenter(width: Float, progress: Float?): Float {
    val inset = TideDiscSize.value / 2f + TideDiscMargin
    if (progress == null) return width - inset
    return (width * progress).coerceIn(inset, maxOf(inset, width - inset))
}

/**
 * The single card's layers: the square [cover] at the top, the [panel] from [tidePanelTop] down, the
 * [disc] on its edge ([tideDiscCenter]), the [time] in the wider space beside it and the [copy] below.
 * Shared with the loading card, so both put everything in the same place for the same words.
 */
@Composable
internal fun TideCardLayout(
    progress: Float?,
    cover: @Composable () -> Unit,
    panel: @Composable () -> Unit,
    copy: @Composable () -> Unit,
    disc: @Composable () -> Unit,
    time: @Composable (TextAlign) -> Unit,
    modifier: Modifier = Modifier,
) {
    Layout(content = {
        Box { cover() }
        Box { panel() }
        Box { copy() }
        Box { disc() }
        Box(contentAlignment = Alignment.CenterStart) { time(TextAlign.Start) }
    }, modifier = modifier.fillMaxSize()) { measurables, constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val inset = TideInset.roundToPx()
        val center = tideDiscCenter(width / density, progress).dp.roundToPx()
        val discSize = TideDiscSize.roundToPx()
        val gap = 8.dp.roundToPx()
        // The time takes the wider side of Play: before it once it has passed the middle, after it until then.
        val before = center > width / 2
        val timeStart = if (before) inset else center + discSize / 2 + gap
        val timeEnd = if (before) center - discSize / 2 - gap else width - inset
        val fact = measurables[4].measure(Constraints(maxWidth = (timeEnd - timeStart).coerceAtLeast(0)))
        val most = height - TideBottomInset.dp.roundToPx() - (tideCopyGap(fact.height / density) + TideLeastCover).dp.roundToPx()
        val words = measurables[2].measure(Constraints(maxWidth = (width - inset * 2).coerceAtLeast(0), maxHeight = most.coerceAtLeast(0)))
        val panelTop = tidePanelTop(width / density, height / density, words.height / density, fact.height / density).dp.roundToPx()
        val waveMid = TideWaveMid.roundToPx()
        val art = measurables[0].measure(Constraints.fixed(width, minOf(width, panelTop + waveMid * 2 + 1)))
        val ground = measurables[1].measure(Constraints.fixed(width, (height - panelTop + waveMid).coerceAtLeast(0)))
        val play = measurables[3].measure(Constraints.fixed(discSize, discSize))
        layout(width, height) {
            art.placeRelative(0, 0)
            ground.placeRelative(0, panelTop - waveMid)
            fact.placeRelative(timeStart, panelTop + TideTimeDrop.roundToPx())
            words.placeRelative(inset, panelTop + tideCopyGap(fact.height / density).dp.roundToPx())
            play.placeRelative(center - discSize / 2, panelTop - discSize / 2)
        }
    }
}

/**
 * The panel: solid [color] below an edge that waves from the start to [progress] (all the way without
 * any) and is flat after it. With the plain line picked in Appearance ([LocalHeroTideProgress]) the
 * edge stays straight and the listened stretch is a thick line in [accent] instead. [drift] moves the
 * waves while the episode plays, read only while drawing.
 */
@Composable
internal fun TidePanel(color: Color, accent: Color, progress: Float?, drift: State<Float>, modifier: Modifier = Modifier.fillMaxSize()) {
    val straight = HeroTideProgress.sanitize(LocalHeroTideProgress.current) == HeroTideProgress.CIRCLE
    Canvas(modifier.testTag("home_hero_tide_panel")) {
        val mid = TideWaveMid.toPx()
        val end = tideDiscCenter(size.width / density, progress).dp.toPx()
        val waves = if (progress == null) size.width + TideWaveTail.toPx() else end
        mirrored {
            drawPath(tideEdge(mid, if (straight) 0f else TideWaveAmplitude.toPx(), waves, drift.value / HaloLobeTurn), color)
            if (straight && progress != null) {
                drawLine(accent, Offset(0f, mid), Offset(end, mid), strokeWidth = TideLineWidth.toPx(), cap = StrokeCap.Round)
            }
        }
    }
}

/** The panel's outline: waves of [amplitude] around [mid] that settle to nothing at [waves], turned by [phase] of a wavelength. */
private fun DrawScope.tideEdge(mid: Float, amplitude: Float, waves: Float, phase: Float): Path {
    val wavelength = TideWavelength.toPx()
    val tail = TideWaveTail.toPx()
    val steps = (size.width / 2.dp.toPx()).roundToInt().coerceAtLeast(2)
    val height = size.height
    val width = size.width
    return Path().apply {
        moveTo(0f, height)
        for (step in 0..steps) {
            val x = width * step / steps
            val strength = ((waves - x) / tail).coerceIn(0f, 1f)
            lineTo(x, mid - amplitude * strength * sin(2 * PI * (x / wavelength - phase)).toFloat())
        }
        lineTo(width, height)
        close()
    }
}

/** How Tide's edge shows progress ([HeroTideProgress]): waves by default, or a plain line. */
val LocalHeroTideProgress = staticCompositionLocalOf { HeroTideProgress.DEFAULT }

/** Play on the panel's edge, ringed in the panel's colour. */
@Composable
@Suppress("LongParameterList")
private fun TidePlayDisc(label: String, hasEpisode: Boolean, pause: Boolean, tones: ArtworkTones, progress: HeroProgressState?, onClick: () -> Unit) {
    val marked = if (progress != null) Modifier.testTag("home_hero_progress") else Modifier
    Box(Modifier.heroPeekFade(heroPeekContent()).fillMaxSize().then(marked).background(tones.field, CircleShape), contentAlignment = Alignment.Center) {
        HeroPlayButton(
            label = label,
            icon = heroPlayIcon(hasEpisode, pause),
            container = tones.accent,
            content = tones.onAccent,
            shape = CircleShape,
            onClick = onClick,
            modifier = Modifier.size(64.dp).testTag("home_hero_play"),
        )
    }
}

/**
 * Tide's Jump back in and New episodes cards: every cover ends in its own panel in its own colour, whose
 * edge waves as far as the listener has got with Play riding it. Four covers make a 2×2 square, each
 * with its time, over the heading and the collection's length; two or three sit in one row over a list
 * with each episode's title and time.
 */
@Composable
@Suppress("LongParameterList")
internal fun TideHeroGridCard(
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
    val display = items.take(4)
    val card = rememberHeroTones(display.firstOrNull()?.imageUrl)
    val playing = HeroPlayingState(currentPlayingPodcastId, currentPlayingEpisodeId, isPlaying)
    BoxWithConstraints(modifier) {
        if (maxHeight < ShortHeroHeight) {
            HeroCollectionCard(display, title, mode, onCellClick, onPlaybackClick, playing, "home_hero_tide_collection") { _, _, _ -> }
            return@BoxWithConstraints
        }
        val square = display.size >= 4
        val tiles = display.mapIndexed { index, podcast -> rememberHeroTile(podcast, index, mode, playing, onCellClick, onPlaybackClick) }
        Card(
            shape = HomeHeroStyle.CardShape,
            colors = CardDefaults.cardColors(containerColor = card.field, contentColor = card.content),
            modifier = Modifier.boxloreCardWidth(BoxloreCardFamily.Hero).fillMaxSize().testTag("home_hero_tide_collection"),
        ) {
            Box(Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxSize()) {
                    val covers: @Composable (Modifier) -> Unit = { size ->
                        HeroTileGrid(display.size, HeroCollectionLayout.Grid, 0.dp, size) { index, _, cell -> TideTile(tiles[index], timed = square, cell) }
                    }
                    if (square) {
                        covers(Modifier.weight(1f))
                    } else {
                        Row(Modifier.weight(TideRowShare).fillMaxWidth()) {
                            tiles.forEach { TideTile(it, timed = false, Modifier.weight(1f).fillMaxSize()) }
                        }
                    }
                    Column(
                        (if (square) Modifier else Modifier.weight(1f - TideRowShare)).heroPeekFade(heroPeekContent())
                            .padding(start = TideInset, end = TideInset, top = 10.dp, bottom = if (square) 18.dp else 10.dp),
                    ) {
                        TideCollectionHeading(title, tideCollectionSummary(display, mode == HeroGridMode.Resume), card)
                        if (!square) tiles.forEach { TideEpisodeRow(it, card, Modifier.weight(1f)) }
                    }
                }
                HeroPeekLabel(title, display.size, card.field, card.content)
            }
        }
    }
}

@Composable
private fun TideCollectionHeading(title: String, summary: String, card: ArtworkTones) {
    Text(
        title,
        style = MaterialTheme.typography.headlineSmall.copy(fontSize = 24.sp, lineHeight = 29.sp, fontWeight = GoogleSansWeight.bold),
        color = card.content,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.testTag("home_hero_collection_heading").semantics { heading() },
    )
    Text(
        summary,
        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 18.sp),
        color = card.softContent,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 2.dp),
    )
}

/** "4 episodes · 1h 53m left", or the new episodes' total length; just the count when no lengths are known. */
@Composable
private fun tideCollectionSummary(items: List<Podcast>, resume: Boolean): String {
    val count = pluralStringResource(R.plurals.home_hero_episode_count, items.size, items.size)
    val minutes = items.mapNotNull { HomeHeroStyle.minutes(it, resume) }.takeIf { it.isNotEmpty() }?.sum() ?: return count
    val total = heroDurationText(minutes)
    return stringResource(R.string.home_hero_collection_summary, count, if (resume) stringResource(R.string.home_hero_remaining, total) else total)
}

/** One cover over its own waving foot, with Play riding its edge and, in the square, the time beside Play. */
@Composable
private fun TideTile(tile: HeroTile, timed: Boolean, modifier: Modifier) {
    val tones = tile.tones
    // The square prints no titles, so screen readers get them from the covers, once the card has slid in.
    val named = if (heroPeekContent().shown) Modifier.semantics { contentDescription = tile.title } else Modifier
    val drift = rememberHaloRotation(tile.podcast.latestEpisode?.id ?: tile.podcast.id, running = tile.playing)
    val straight = HeroTideProgress.sanitize(LocalHeroTideProgress.current) == HeroTideProgress.CIRCLE
    BoxWithConstraints(modifier.clipToBounds().background(tones.field).then(named).heroTileOpens(tile, RoundedCornerShape(0.dp))) {
        HeroTileCover(tile, Modifier.fillMaxWidth().height(maxHeight - TideTileFoot + TideWaveMid))
        val reach = HeroTileTarget / 2
        val center = tile.progress?.let { (maxWidth * it).coerceIn(reach, maxWidth - reach) } ?: (maxWidth - reach)
        Canvas(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(TideTileFoot).then(if (tile.progress != null) Modifier.testTag("${tile.tag}_progress") else Modifier)) {
            val waves = if (tile.progress == null) size.width + TideWaveTail.toPx() else center.toPx()
            val mid = TideWaveMid.toPx()
            mirrored {
                drawPath(tideEdge(mid, if (straight) 0f else TideTileAmplitude.toPx(), waves, drift.value / HaloLobeTurn), tones.field)
                if (straight && tile.progress != null) {
                    drawLine(tones.accent, Offset(0f, mid), Offset(center.toPx(), mid), strokeWidth = TideTileLineWidth.toPx(), cap = StrokeCap.Round)
                }
            }
        }
        val edge = maxHeight - TideTileFoot + TideWaveMid
        Box(Modifier.offset(center - TideTileNotch / 2, edge - TideTileNotch / 2).size(TideTileNotch).clip(CircleShape).background(tones.field))
        HeroTilePlay(tile, tones.accent, tones.onAccent, Modifier.offset(center - reach, edge - reach))
        if (timed) TideTileTime(tile, tones.content, center, edge, maxWidth)
    }
}

/** The time takes the wider side of the tile's Play, centred in the foot however large its text is. */
@Composable
private fun TideTileTime(tile: HeroTile, color: Color, center: Dp, edge: Dp, width: Dp) {
    val before = center > width / 2
    val start = if (before) 10.dp else center + TideTileNotch / 2 + 2.dp
    val room = (if (before) center - TideTileNotch / 2 - 2.dp else width - 10.dp) - start
    HeroTileTime(tile, color, Modifier.heroPeekFade(heroPeekContent()).offset(start, edge).width(room.coerceAtLeast(0.dp)).height(TideTileFoot - TideWaveMid).wrapContentHeight(unbounded = true))
}

/** One episode in a two- or three-episode card: its title and time, opening the episode. */
@Composable
private fun TideEpisodeRow(tile: HeroTile, card: ArtworkTones, modifier: Modifier) {
    Column(modifier.fillMaxWidth()) {
        HorizontalDivider(Modifier.padding(top = 6.dp), color = card.raised)
        Column(
            Modifier.weight(1f).fillMaxWidth().testTag("${tile.tag}_row").expressiveClickable(enabled = heroPeekContent().shown, onClick = tile.open),
            verticalArrangement = Arrangement.Center,
        ) {
            HeroTileTitle(tile, card.content, HeroTileSteps, Modifier.weight(1f, fill = false))
            HeroTileTime(tile, card.softContent, Modifier.padding(top = 1.dp))
        }
    }
}

private val TideTitleSteps = listOf(HeroTitleStep(26, 30, 2), HeroTitleStep(24, 27, 2), HeroTitleStep(21, 24, 3), HeroTitleStep(19, 22, 4))
private val TideShortArt = RoundedCornerShape(topStart = 20.dp, topEnd = 48.dp, bottomEnd = 20.dp, bottomStart = 48.dp)
private val TideInset = 20.dp
private val TideDiscSize = 78.dp
private const val TideDiscMargin = 12f
private val TideTimeDrop = 14.dp
private val TideWaveMid = 9.dp
private val TideWaveAmplitude = 7.dp
private val TideWavelength = 32.dp
private val TideWaveTail = 20.dp
private val TideLineWidth = 6.dp
private const val TideBottomInset = 18f
private const val TideLeastCover = 60f
private const val TidePanelHighest = 0.6f
private const val TidePanelLowestGap = 42f
private const val TideRowShare = 0.4f
private val TideTileFoot = 40.dp
private val TideTileNotch = 50.dp
private val TideTileAmplitude = 4.5.dp
private val TideTileLineWidth = 4.dp
