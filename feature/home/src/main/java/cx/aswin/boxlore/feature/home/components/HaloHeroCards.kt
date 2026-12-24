package cx.aswin.boxlore.feature.home.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cx.aswin.boxlore.core.designsystem.theme.ArtworkTones
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.feature.home.SmartHeroItem
import kotlin.math.roundToInt

/**
 * The Halo hero card: the cover, cut into a nine-sided cookie, inside a whole ring that follows the
 * cookie's edge and fills with Resume progress from the top ([haloGeometry]). The time left rides the
 * point the listener reached. While the episode plays, the cookie and ring turn like the compact
 * player ([rememberHaloRotation]). The title, show and Play sit centred below.
 */
@Composable
@Suppress("LongParameterList")
internal fun HaloHeroCard(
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
    val rotation = rememberHaloRotation(item.podcast.latestEpisode?.id ?: item.podcast.id, running = state.pause)
    HeroCardShell(item, "home_hero_halo", tones.field, tones.content, onArrowClick, modifier) {
        if (maxHeight < ShortHeroHeight) {
            HeroShortBody(item, state, tones, HaloCookie, onClick, onArrowClick)
            return@HeroCardShell
        }
        val geometry = haloGeometry(maxWidth.value, maxHeight.value)
        HaloRing(geometry, state.progress, rotation, track = tones.raised, color = tones.accent, Modifier.fillMaxSize())
        HeroCover(
            item,
            state,
            Modifier.offset(geometry.coverStart.dp, geometry.coverTop.dp).size(geometry.cover.dp).haloCookieClip(rotation),
            proxyWidth = 600,
        )
        HaloBadgeLayout(geometry, state.progress?.value, Modifier.fillMaxSize()) { HaloBadge(heroFacts(item), tones) }
        Column(Modifier.fillMaxSize().padding(top = geometry.artBottom.dp)) {
            Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), contentAlignment = Alignment.Center) {
                HeroWords(heroTitle(item), heroSupportingName(item), tones.content, tones.softContent, HeroTitleSteps, align = TextAlign.Center)
            }
            HeroActions(
                pause = state.pause,
                resume = state.resume,
                colors = HeroActionColors.solid(tones),
                item = item,
                onPlayClick = onClick,
                onDetailsClick = onArrowClick,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
            )
        }
    }
}

/** The card's time or reason to be here, on a pill in the accent. */
@Composable
private fun HaloBadge(facts: List<String>, tones: ArtworkTones) {
    if (facts.isEmpty()) return
    Box(
        Modifier.heroPeekFade(heroPeekContent()).background(tones.accent, CircleShape).padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        HeroFitLine(facts, HeroContextTypography.label().copy(fontWeight = GoogleSansWeight.bold), tones.onAccent, "home_hero_context")
    }
}

/**
 * Centres the [badge] on the point of the ring that [progress] has reached (on its lower end side
 * without any), then moves it in so it stays whole on the card and above the words.
 */
@Composable
private fun HaloBadgeLayout(geometry: HaloGeometry, progress: Float?, modifier: Modifier, badge: @Composable () -> Unit) {
    Layout(badge, modifier) { measurables, constraints ->
        val margin = HaloBadgeMargin.roundToPx()
        val point = haloRingPoint(geometry, progress?.let(::haloProgressAngle) ?: HaloRestAngle, 0f)
        val placeables = measurables.map { it.measure(Constraints(maxWidth = (constraints.maxWidth * HaloBadgeWidest).roundToInt())) }
        layout(constraints.maxWidth, constraints.maxHeight) {
            placeables.forEach { badge ->
                val x = (point.x.dp.roundToPx() - badge.width / 2).coerceIn(margin, maxOf(margin, constraints.maxWidth - margin - badge.width))
                val lowest = geometry.artBottom.dp.roundToPx() - badge.height
                badge.placeRelative(x, (point.y.dp.roundToPx() - badge.height / 2).coerceIn(margin, maxOf(margin, lowest)))
            }
        }
    }
}

/**
 * Halo's Jump back in and New episodes cards: each episode's cookie cover in a ring that fills with
 * Resume progress from the top, with Play on its corner. Four make a 2×2 grid with the words below each
 * cover; two or three put them beside it where a tile has the card's width.
 */
@Composable
@Suppress("LongParameterList")
internal fun HaloHeroGridCard(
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
    val card = rememberHeroTones(items.firstOrNull()?.imageUrl)
    HeroCollectionCard(
        items,
        title,
        mode,
        onCellClick,
        onPlaybackClick,
        HeroPlayingState(currentPlayingPodcastId, currentPlayingEpisodeId, isPlaying),
        tag = "home_hero_halo_collection",
        modifier = modifier,
    ) { tile, wide, cell ->
        HeroFigureTile(tile, wide, card, cell) { size ->
            val still = remember { mutableFloatStateOf(0f) }
            val radius = size.value / 2f
            val geometry = HaloGeometry(cover = size.value * HaloTileCoverScale, centerX = radius, centerY = radius, ringRadius = radius - HaloStrokeWidth / 2f, artBottom = size.value)
            HaloRing(
                geometry,
                tile.progress?.let { HeroProgressState(it, tile.playing) },
                still,
                track = card.raised,
                color = tile.tones.accent,
                Modifier.fillMaxSize(),
                tag = "${tile.tag}_progress",
            )
            HeroTileCover(tile, Modifier.align(Alignment.Center).size(size * HaloTileCoverScale).clip(HaloCookie))
        }
    }
}

/**
 * A collection episode drawn as a shaped [figure] with Play on its corner: its title and time go below
 * the figure, or beside it in a [wide] tile. The words keep their room first and the figure takes the
 * rest, so the time is never cut off at the card's foot.
 */
@Composable
internal fun HeroFigureTile(
    tile: HeroTile,
    wide: Boolean,
    card: ArtworkTones,
    modifier: Modifier,
    playCorner: Dp = HeroFigurePlay / 2,
    figure: @Composable BoxScope.(Dp) -> Unit,
) {
    val peek = heroPeekContent()
    BoxWithConstraints(modifier.clip(HeroFigureShape).heroTileOpens(tile, HeroFigureShape).padding(4.dp)) {
        val words = with(LocalDensity.current) { (18.sp * 2).toDp() + 17.sp.toDp() } + 8.dp
        val size = (if (wide) minOf(maxHeight, maxWidth * 0.42f) else minOf(maxHeight - words, maxWidth * 0.78f)).coerceIn(48.dp, HeroFigureMost)
        val drawn: @Composable () -> Unit = {
            Box(Modifier.size(size)) {
                figure(size)
                HeroTilePlay(tile, tile.tones.accent, tile.tones.onAccent, Modifier.align(Alignment.BottomEnd).offset(6.dp, 4.dp), HeroFigurePlay, playCorner)
            }
        }
        val align = if (wide) TextAlign.Start else TextAlign.Center
        val copy: @Composable (Modifier) -> Unit = { copyModifier ->
            Column(copyModifier.heroPeekFade(peek), horizontalAlignment = if (wide) Alignment.Start else Alignment.CenterHorizontally) {
                HeroTileTitle(tile, card.content, if (wide) HeroWideTileSteps else HeroTileSteps, Modifier.weight(1f, fill = false).fillMaxWidth(), align)
                HeroTileTime(tile, card.softContent, Modifier.padding(top = 2.dp), align)
            }
        }
        if (wide) {
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                drawn()
                Spacer(Modifier.width(18.dp))
                copy(Modifier.weight(1f))
            }
        } else {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                drawn()
                Spacer(Modifier.height(8.dp))
                copy(Modifier.weight(1f, fill = false).fillMaxWidth())
            }
        }
    }
}

private val HaloBadgeMargin = 8.dp
private const val HaloBadgeWidest = 0.72f
private const val HaloRestAngle = 48f
private const val HaloTileCoverScale = 0.82f
private val HeroFigureShape = RoundedCornerShape(20.dp)
private val HeroFigurePlay = 38.dp
private val HeroFigureMost = 132.dp
