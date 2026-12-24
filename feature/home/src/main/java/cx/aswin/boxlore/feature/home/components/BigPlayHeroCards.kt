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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.WavyProgressIndicatorDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cx.aswin.boxlore.core.designsystem.theme.ExpressivePressFeedback
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.designsystem.theme.expressiveClickable
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.feature.home.R
import cx.aswin.boxlore.feature.home.SmartHeroItem
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin

/**
 * Where Big Play puts its button on a [width] × [height] card (dp): a scalloped disc [size] across,
 * centred so it runs off the bottom end corner, in a ring of [ringRadius]. Only the ring's part on the
 * card carries progress: it starts where the ring rises over the card's foot and ends at its end edge.
 */
internal data class BigPlayGeometry(val size: Float, val centerX: Float, val centerY: Float) {
    val ringRadius: Float get() = size / 2f + BigPlayRingGap

    /** The highest the ring reaches; the words end above it. */
    val top: Float get() = centerY - ringRadius
}

internal fun bigPlayGeometry(width: Float, height: Float): BigPlayGeometry {
    val size = minOf(BigPlaySize, width * 0.67f, height * 0.51f)
    return BigPlayGeometry(size, width - size * BigPlayCenter, height - size * BigPlayCenterUp)
}

/** The visible ring's start and sweep on a card, in degrees clockwise from 3 o'clock. */
internal fun bigPlayArc(geometry: BigPlayGeometry, width: Float, height: Float): Pair<Float, Float> {
    val foot = ((height - geometry.centerY) / geometry.ringRadius).coerceIn(-1f, 1f)
    val edge = ((width - geometry.centerX) / geometry.ringRadius).coerceIn(-1f, 1f)
    val start = 180f - Math.toDegrees(asin(foot).toDouble()).toFloat()
    val end = 360f - Math.toDegrees(acos(edge).toDouble()).toFloat()
    return start to end - start
}

/**
 * The Big Play hero card: a giant scalloped Play button running off the bottom corner, ringed by Resume
 * progress and turning slowly while its episode plays. The time is the big line at the top beside a
 * small cover, with the title under them, always ending above the button.
 */
@Composable
@Suppress("LongParameterList")
internal fun BigPlayHeroCard(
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
    val rotation = rememberHaloRotation(item.podcast.latestEpisode?.id ?: item.podcast.id, running = state.pause, everyFrame = true)
    HeroCardShell(item, "home_hero_big_play", tones.field, tones.content, onArrowClick, modifier, peekTitle = true) {
        if (maxHeight < ShortHeroHeight) {
            HeroShortBody(item, state, tones, BigPlayArtShape, onClick, onArrowClick)
            return@HeroCardShell
        }
        val peek = heroPeekContent()
        val geometry = bigPlayGeometry(maxWidth.value, maxHeight.value)
        Column(Modifier.fillMaxWidth().height((geometry.top - 4f).dp).padding(start = 18.dp, end = 18.dp, top = 18.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                HeroCover(item, state, Modifier.size(76.dp).clip(BigPlayArtShape), proxyWidth = 400)
                BigPlayFacts(item, tones.content, tones.softContent, Modifier.weight(1f).heroPeekFade(peek))
            }
            HeroTitleText(heroTitle(item), tones.content, BigPlayTitleSteps, Modifier.padding(top = 12.dp).weight(1f, fill = false).heroPeekFade(peek))
        }
        BigPlayRing(geometry, state.progress, rotation, tones.raised, tones.accent, Modifier.fillMaxSize().heroPeekFade(peek))
        BigPlayButton(
            label = heroActionOptions(item, state.pause, state.resume, withTime = true).first(),
            hasEpisode = hasEpisode,
            pause = state.pause,
            rotation = rotation,
            container = tones.accent,
            content = tones.onAccent,
            onClick = if (hasEpisode) onClick else onArrowClick,
            modifier = Modifier.offset((geometry.centerX - geometry.size / 2f).dp, (geometry.centerY - geometry.size / 2f).dp).size(geometry.size.dp)
                .heroPeekFade(peek),
        )
        if (hasEpisode) {
            Box(Modifier.align(Alignment.BottomStart).padding(16.dp).heroPeekFade(peek)) {
                HeroDetailsButton(item, tones.raised, tones.content, CircleShape, onArrowClick, Modifier.size(56.dp))
            }
        }
    }
}

/** The time, rank or trend in big type over the show's name; a new episode's status goes with the show. */
@Composable
private fun BigPlayFacts(item: SmartHeroItem, color: Color, softColor: Color, modifier: Modifier) {
    val time = heroTime(item)
    val reason = heroReason(item)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        HeroFitLine(
            listOfNotNull(time ?: reason),
            MaterialTheme.typography.headlineSmall.copy(fontSize = 26.sp, lineHeight = 30.sp, fontWeight = GoogleSansWeight.bold),
            color,
            "home_hero_context",
        )
        HeroSupportingText(if (time != null) heroSupportingLine(item) else heroSupportingName(item), softColor, maxLines = 2)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
@Suppress("LongParameterList")
private fun BigPlayRing(geometry: BigPlayGeometry, progress: HeroProgressState?, rotation: State<Float>, track: Color, color: Color, modifier: Modifier) {
    val description = stringResource(R.string.home_hero_listening_progress)
    val eased by animateFloatAsState(progress?.value ?: 0f, WavyProgressIndicatorDefaults.ProgressAnimationSpec, label = "bigPlayProgress")
    val named = if (progress != null) Modifier.testTag("home_hero_progress").semantics { contentDescription = description } else Modifier
    Canvas(modifier.then(named)) {
        val (start, sweep) = bigPlayArc(geometry, size.width / density, size.height / density)
        val stroke = Stroke(BigPlayStroke.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        mirrored {
            drawPath(bigPlayRingPath(geometry, start - BigPlayOffCard, sweep + BigPlayOffCard * 2, rotation.value), track, style = stroke)
            if (progress != null && eased > 0f) {
                drawPath(bigPlayRingPath(geometry, start - BigPlayOffCard, BigPlayOffCard + sweep * eased, rotation.value), color, style = stroke)
            }
        }
    }
}

private fun DrawScope.bigPlayRingPath(geometry: BigPlayGeometry, from: Float, sweep: Float, rotation: Float): Path = Path().apply {
    val steps = sweep.toInt().coerceAtLeast(2) * 3
    for (step in 0..steps) {
        val angle = Math.toRadians((from + sweep * step / steps).toDouble())
        val radius = haloCookieRadius(geometry.size, angle, rotation, HeroScallopLobes) + BigPlayRingGap
        val x = (geometry.centerX + radius * cos(angle).toFloat()).dp.toPx()
        val y = (geometry.centerY + radius * sin(angle).toFloat()).dp.toPx()
        if (step == 0) moveTo(x, y) else lineTo(x, y)
    }
}

/**
 * The scalloped button; only its lobes turn, so the glyph stays upright. The press is clipped to the
 * circle around the lobes: a still scallop there would cut the turning ones.
 */
@Composable
@Suppress("LongParameterList")
private fun BigPlayButton(
    label: String,
    hasEpisode: Boolean,
    pause: Boolean,
    rotation: State<Float>,
    container: Color,
    content: Color,
    onClick: () -> Unit,
    modifier: Modifier,
    tag: String = "home_hero_play",
) {
    BoxWithConstraints(
        modifier.testTag(tag)
            .semantics {
                contentDescription = label
                role = Role.Button
            }
            .expressiveClickable(enabled = heroPeekContent().shown, shape = CircleShape, feedback = ExpressivePressFeedback.Control, onClick = onClick)
            .drawBehind { drawPath(haloCookiePath(size, rotation.value, layoutDirection == LayoutDirection.Rtl, HeroScallopLobes), container) },
        contentAlignment = Alignment.Center,
    ) {
        Icon(heroPlayIcon(hasEpisode, pause), null, Modifier.size(maxWidth * 0.42f), tint = content)
    }
}

/**
 * Big Play's Jump back in and New episodes cards: a tile each, with a small cover, the time and title,
 * and a scalloped Play button running off the tile's corner.
 */
@Composable
@Suppress("LongParameterList")
internal fun BigPlayHeroGridCard(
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
        tag = "home_hero_big_play_collection",
        modifier = modifier,
    ) { tile, wide, cell -> BigPlayTile(tile, wide, cell) }
}

@Composable
private fun BigPlayTile(tile: HeroTile, wide: Boolean, modifier: Modifier) {
    val tones = tile.tones
    val peek = heroPeekContent()
    val label = stringResource(if (tile.playing) R.string.home_hero_pause else R.string.home_hero_play)
    val rotation = rememberHaloRotation(tile.podcast.latestEpisode?.id ?: tile.podcast.id, running = tile.playing, everyFrame = true)
    BoxWithConstraints(modifier.clip(BigPlayTileShape).background(tones.raised).heroTileOpens(tile, BigPlayTileShape)) {
        val button = minOf(maxHeight * 0.5f, 88.dp)
        // The words end above the button; the button takes only the part of the tile below them.
        Column(Modifier.fillMaxWidth().height(maxHeight - button * 0.86f).heroPeekFade(peek).padding(start = 10.dp, end = 10.dp, top = 10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                HeroTileCover(tile, Modifier.size(if (wide) 44.dp else 36.dp).clip(RoundedCornerShape(12.dp)))
                HeroTileTime(tile, tones.content, Modifier.weight(1f))
            }
            HeroTileTitle(tile, tones.content, if (wide) HeroWideTileSteps else HeroTileSteps, Modifier.padding(top = 6.dp).weight(1f, fill = false))
        }
        if (tile.podcast.latestEpisode != null) {
            BigPlayButton(
                label = label,
                hasEpisode = true,
                pause = tile.playing,
                rotation = rotation,
                container = tones.accent,
                content = tones.onAccent,
                onClick = tile.play,
                modifier = Modifier.align(Alignment.BottomEnd).offset(button * 0.16f, button * 0.16f).size(button).heroPeekFade(peek),
                tag = "${tile.tag}_play",
            )
        }
    }
}

private val BigPlayTitleSteps = listOf(HeroTitleStep(27, 30, 2), HeroTitleStep(24, 27, 2), HeroTitleStep(21, 24, 3), HeroTitleStep(19, 22, 4), HeroTitleStep(17, 20, 4))
private val BigPlayArtShape = RoundedCornerShape(24.dp)
private val BigPlayTileShape = RoundedCornerShape(22.dp)
private val BigPlayStroke = 8.dp
private const val BigPlaySize = 212f
private const val BigPlayCenter = 0.425f
private const val BigPlayCenterUp = 0.4625f
private const val BigPlayRingGap = 14f
private const val BigPlayOffCard = 12f
