package cx.aswin.boxlore.feature.home.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.components.OptimizedImage
import cx.aswin.boxlore.core.designsystem.theme.ArtworkTones
import cx.aswin.boxlore.core.designsystem.theme.expressiveClickable
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.core.prefs.HeroCardStyle
import cx.aswin.boxlore.core.prefs.HeroCoverShade
import cx.aswin.boxlore.feature.home.HeroPromo
import cx.aswin.boxlore.feature.home.HeroType
import cx.aswin.boxlore.feature.home.R
import cx.aswin.boxlore.feature.home.SmartHeroItem
import cx.aswin.boxlore.feature.home.StableHeroList
import kotlinx.coroutines.launch

/**
 * The Lineup hero: no card around it, just the current cover wide with the next ones narrow beside it,
 * and the words on the page below ([LineupPage]). Swiping, or tapping a waiting cover, goes to it; a
 * collection lines up its own episodes instead. Rows as wide as a tablet's, and short ones, put the words
 * beside the covers. The campaign slide ([promo]) takes its page in [pages]; [onPageShown], [playAction]
 * and [collectionPlayback] get hero item positions, never counting the slide.
 */
@Composable
@Suppress("LongParameterList")
internal fun LineupHero(
    heroItems: StableHeroList,
    pages: HeroPages,
    promo: HeroPromo?,
    playing: HeroPlayingState,
    playAction: (SmartHeroItem, Int) -> () -> Unit,
    collectionPlayback: (SmartHeroItem, Int) -> (Podcast) -> Unit,
    onDetailsClick: (Podcast) -> Unit,
    onArrowClick: (SmartHeroItem, Int) -> Unit,
    onPageShown: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val items = heroItems.list
    key(pages.promoAt) {
        val pager = rememberHeroPagerState(pages)
        val scope = rememberCoroutineScope()
        val currentOnPageShown by rememberUpdatedState(onPageShown)
        val currentPages by rememberUpdatedState(pages)
        LaunchedEffect(pager) {
            snapshotFlow { pager.settledPage }.collect { page -> if (!currentPages.isPromo(page)) currentOnPageShown(currentPages.itemIndex(page)) }
        }
        HorizontalPager(pager, modifier.fillMaxWidth().height(homeHeroHeight()).testTag("home_hero_row"), pageSpacing = HeroGap) { page ->
            if (promo != null && pages.isPromo(page)) {
                LineupPromo(promo, onPage = { pager.settledPage == page }, settled = { !pager.isScrollInProgress })
                return@HorizontalPager
            }
            val index = pages.itemIndex(page)
            val item = items[index]
            if (item.type == HeroType.RESUME_GRID || item.type == HeroType.NEW_EPISODES_GRID) {
                val resume = item.type == HeroType.RESUME_GRID
                LineupCollection(
                    items = item.gridItems,
                    title = stringResource(if (resume) R.string.home_hero_resume_collection else R.string.home_hero_new_collection),
                    mode = if (resume) HeroGridMode.Resume else HeroGridMode.NewEpisodes,
                    onCellClick = onDetailsClick,
                    onPlaybackClick = collectionPlayback(item, index),
                    playing = playing,
                )
            } else {
                LineupPage(
                    item = item,
                    onClick = playAction(item, index),
                    onArrowClick = { onArrowClick(item, index) },
                    playing = playing,
                    upNext = heroUpNext(items, pages, page, LineupWaiting),
                    onUpNext = { scope.launch { pager.animateScrollToPage(it) } },
                )
            }
        }
    }
}

/** The campaign slide as one page of the lineup, reporting its showing and playing only while it is on screen. */
@Composable
private fun LineupPromo(promo: HeroPromo, onPage: () -> Boolean, settled: () -> Boolean) {
    var attached by remember { mutableStateOf(false) }
    val currentOnPage by rememberUpdatedState(onPage)
    val currentSettled by rememberUpdatedState(settled)
    ReportPromoShown(promo) { attached && currentOnPage() }
    val cue = remember(promo) { PromoMotionCue(promo.plays, onScreen = { attached && currentOnPage() }, settled = { currentSettled() }) }
    ReportPromoSeen(promo) { cue.onScreen() && cue.settled() }
    CompositionLocalProvider(LocalPromoMotionCue provides cue) {
        Box(Modifier.widthIn(max = LineupPromoWidth).fillMaxSize().clip(HomeHeroStyle.CardShape).onScreenChanged { attached = it }) {
            PromoHeroCard(HeroCardStyle.LINEUP, promo.ui, promo.onOpen, Modifier.fillMaxSize())
            PromoClose(promo, Modifier.align(Alignment.TopEnd).padding(PromoCloseInset))
        }
    }
}

/** A collection's page: the chosen episode is wide and the others wait beside it; tapping one swaps it in. */
@Composable
@Suppress("LongParameterList")
internal fun LineupCollection(
    items: List<Podcast>,
    title: String,
    mode: HeroGridMode,
    onCellClick: (Podcast) -> Unit,
    onPlaybackClick: (Podcast) -> Unit,
    playing: HeroPlayingState,
    modifier: Modifier = Modifier,
) {
    val display = items.take(4)
    if (display.isEmpty()) return
    var selected by rememberSaveable(display.size) { mutableIntStateOf(0) }
    val index = selected.coerceIn(0, display.lastIndex)
    val podcast = display[index]
    LineupPage(
        item = heroCollectionItem(podcast, mode),
        onClick = { onPlaybackClick(podcast) },
        onArrowClick = { onCellClick(podcast) },
        playing = playing,
        upNext = heroOtherEpisodes(display, index),
        onUpNext = { selected = it },
        modifier = modifier,
        place = LineupPlace(title, index, display.size),
    )
}

/** Where the chosen episode is in its collection. */
internal data class LineupPlace(val title: String, val index: Int, val count: Int)

/**
 * One page: the covers with Play on the wide one's corner, then the time on a chip that fills as far as
 * the listener has got, the title and the show. Tapping the wide cover or the words opens the episode.
 */
@Composable
@Suppress("LongParameterList")
internal fun LineupPage(
    item: SmartHeroItem,
    onClick: () -> Unit,
    onArrowClick: () -> Unit,
    playing: HeroPlayingState,
    upNext: List<MarqueeNext>,
    onUpNext: (Int) -> Unit,
    modifier: Modifier = Modifier,
    place: LineupPlace? = null,
) {
    val state = heroCardState(item, playing.podcastId, playing.episodeId, playing.isPlaying)
    val tones = lineupTones(rememberHeroTones(state.imageUrl))
    BoxWithConstraints(
        modifier.fillMaxSize().clip(LineupPageShape).testTag(if (place == null) "home_hero_lineup" else "home_hero_lineup_collection")
            .expressiveClickable(shape = LineupPageShape, onClick = onArrowClick),
    ) {
        val covers: @Composable (Modifier) -> Unit = { size -> LineupCovers(item, state, tones, onClick, onArrowClick, upNext, onUpNext, place != null, size) }
        val words: @Composable (Modifier) -> Unit = { size -> LineupWords(item, state, tones, place, size) }
        if (lineupSideBySide(maxWidth, maxHeight)) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                covers(Modifier.weight(1f).widthIn(max = LineupCoversMost).fillMaxHeight())
                words(Modifier.weight(1f).padding(end = 16.dp))
            }
        } else {
            val coverHeight = minOf(LineupCoverHeight, maxHeight * 0.55f)
            Column(Modifier.fillMaxSize()) {
                covers(Modifier.fillMaxWidth().height(coverHeight))
                Spacer(Modifier.height(16.dp))
                words(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 4.dp))
            }
        }
    }
}

/** Lineup sits on the page itself, so the Dark choice's near-black card colours become the page's own neutrals. */
@Composable
private fun lineupTones(tones: ArtworkTones): ArtworkTones {
    if (HeroCoverShade.sanitize(LocalHeroCoverShade.current) != HeroCoverShade.DARK) return tones
    val colors = MaterialTheme.colorScheme
    return tones.copy(
        accent = colors.onSurface,
        onAccent = colors.surface,
        track = colors.surfaceContainerHighest,
        fill = colors.outlineVariant,
        onTrack = colors.onSurface,
    )
}

/** Whether a page [width] × [height] puts the words beside the covers: on tablets, sideways phones and short halves. */
internal fun lineupSideBySide(width: Dp, height: Dp): Boolean = width >= LineupWideWidth || height < ShortHeroHeight

/**
 * The widths of [count] covers across [width] dp: the current one wide, the rest narrower towards the
 * edge, each at least a 48dp target. A row too narrow for them all shows fewer.
 */
internal fun lineupCoverWidths(width: Float, count: Int, collection: Boolean): List<Float> {
    val shares = when {
        count <= 1 -> listOf(1f)
        count == 2 -> listOf(270f, 102f)
        count == 3 && collection -> listOf(218f, 74f, 72f)
        count == 3 -> listOf(218f, 86f, 60f)
        else -> listOf(176f, 62f, 63f, 55f)
    }
    val room = width - LineupGap.value * (shares.size - 1)
    val scaled = shares.map { it / shares.sum() * room }
    // The narrow covers keep their target; the wide one gives up what they need.
    val waiting = scaled.drop(1).map { it.coerceAtLeast(LineupLeastCover) }
    val lead = room - waiting.sum()
    return if (count > 1 && lead < LineupLeastLead) lineupCoverWidths(width, count - 1, collection) else listOf(lead) + waiting
}

@Composable
@Suppress("LongParameterList")
private fun LineupCovers(
    item: SmartHeroItem,
    state: HeroCardState,
    tones: ArtworkTones,
    onClick: () -> Unit,
    onArrowClick: () -> Unit,
    upNext: List<MarqueeNext>,
    onUpNext: (Int) -> Unit,
    collection: Boolean,
    modifier: Modifier,
) {
    BoxWithConstraints(modifier) {
        val widths = lineupCoverWidths(maxWidth.value, upNext.size + 1, collection)
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(LineupGap)) {
            widths.forEachIndexed { index, width ->
                val size = Modifier.width(width.dp).fillMaxHeight()
                if (index == 0) {
                    Box(size) {
                        HeroCover(item, state, Modifier.fillMaxSize().clip(RoundedCornerShape(LineupLeadCorner)), proxyWidth = 600)
                        LineupPlay(item, state, tones, onClick, onArrowClick)
                    }
                } else {
                    LineupWaitingCover(upNext[index - 1], collection, onUpNext, size)
                }
            }
        }
    }
}

/** Play on the wide cover's bottom corner, ringed in the page's colour. */
@Composable
private fun BoxScope.LineupPlay(item: SmartHeroItem, state: HeroCardState, tones: ArtworkTones, onClick: () -> Unit, onArrowClick: () -> Unit) {
    val hasEpisode = item.podcast.latestEpisode != null
    Box(
        Modifier.align(Alignment.BottomEnd).offset(x = 2.dp, y = 2.dp).size(LineupPlayRing)
            .background(MaterialTheme.colorScheme.surface, heroPlayShape(state.pause, rest = LineupPlayRing / 2, playing = 28.dp)),
        contentAlignment = Alignment.Center,
    ) {
        HeroPlayButton(
            label = heroActionOptions(item, state.pause, state.resume, withTime = true).first(),
            icon = heroPlayIcon(hasEpisode, state.pause),
            container = tones.accent,
            content = tones.onAccent,
            shape = heroPlayShape(state.pause, rest = LineupPlaySize / 2, playing = 22.dp),
            onClick = if (hasEpisode) onClick else onArrowClick,
            modifier = Modifier.size(LineupPlaySize).testTag("home_hero_play"),
        )
    }
}

@Composable
private fun LineupWaitingCover(next: MarqueeNext, collection: Boolean, onSelect: (Int) -> Unit, modifier: Modifier) {
    Box(
        modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .testTag(if (collection) "home_hero_collection_${next.index}" else "home_hero_up_next_${next.index}")
            .semantics {
                contentDescription = next.label
                role = Role.Button
            }
            .expressiveClickable(shape = CircleShape) { onSelect(next.index) },
    ) {
        OptimizedImage(url = next.imageUrl, proxyWidth = 400, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}

@Composable
private fun LineupWords(item: SmartHeroItem, state: HeroCardState, tones: ArtworkTones, place: LineupPlace?, modifier: Modifier) {
    Column(modifier) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val most = maxWidth
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (place != null) {
                    Box(Modifier.weight(1f, fill = false).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(horizontal = 12.dp, vertical = 6.dp)) {
                        HeroCollectionPlace(place.title, place.index, place.count, MaterialTheme.colorScheme.onSurface)
                    }
                }
                // Beside a collection's name the chip is only the time, which never takes more than half the row.
                HeroFactsPill(item, state, tones, Modifier.widthIn(max = if (place == null) most else most / 2), if (place == null) heroFacts(item) else heroTimeOptions(item.podcast, item.type == HeroType.RESUME))
            }
        }
        Spacer(Modifier.height(8.dp))
        val colors = MaterialTheme.colorScheme
        HeroWords(heroTitle(item), heroSupportingName(item), colors.onSurface, colors.onSurfaceVariant, LineupTitleSteps, Modifier.weight(1f, fill = false))
    }
}

/** How many covers wait beside the current one. */
private const val LineupWaiting = 2
internal val LineupGap = 8.dp
internal val LineupCoverHeight = 228.dp
internal val LineupLeadCorner = 60.dp
internal val LineupCoversMost = 460.dp
private val LineupWideWidth = 560.dp
private val LineupPromoWidth = 480.dp
private val LineupPlayRing = 80.dp
private val LineupPlaySize = 68.dp
private const val LineupLeastCover = 48f
private const val LineupLeastLead = 120f
private val LineupPageShape = RoundedCornerShape(topStart = LineupLeadCorner, topEnd = 32.dp, bottomStart = 16.dp, bottomEnd = 16.dp)
private val LineupTitleSteps = listOf(HeroTitleStep(30, 34, 2), HeroTitleStep(27, 31, 2), HeroTitleStep(24, 28, 3), HeroTitleStep(21, 25, 4), HeroTitleStep(18, 22, 5))
