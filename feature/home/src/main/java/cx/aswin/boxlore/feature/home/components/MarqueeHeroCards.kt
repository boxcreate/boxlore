package cx.aswin.boxlore.feature.home.components

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import cx.aswin.boxlore.core.designsystem.components.ArtworkPrefetch
import cx.aswin.boxlore.core.designsystem.components.OptimizedImage
import cx.aswin.boxlore.core.designsystem.layout.boxloreHorizontalSafePadding
import cx.aswin.boxlore.core.designsystem.theme.ArtworkShade
import cx.aswin.boxlore.core.designsystem.theme.cachedArtworkPalette
import cx.aswin.boxlore.core.designsystem.theme.expressiveClickable
import cx.aswin.boxlore.core.designsystem.theme.loadArtworkPalette
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.core.prefs.HeroCoverShade
import cx.aswin.boxlore.feature.home.HeroPromo
import cx.aswin.boxlore.feature.home.HeroType
import cx.aswin.boxlore.feature.home.LocalHeroPromoPending
import cx.aswin.boxlore.feature.home.LocalHomeSectionsUiState
import cx.aswin.boxlore.feature.home.R
import cx.aswin.boxlore.feature.home.SmartHeroItem
import cx.aswin.boxlore.feature.home.StableHeroList
import cx.aswin.boxlore.feature.home.campaign.CloseCircle
import cx.aswin.boxlore.feature.home.campaign.CloseTarget
import cx.aswin.boxlore.feature.home.campaign.LocalHomeCovered
import cx.aswin.boxlore.feature.home.logic.HomePlaybackStateLogic
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** How much room Marquee's hero leaves at its top for Home's floating top bar; 0 anywhere else. */
val LocalHeroTopInset = compositionLocalOf { 0.dp }

/** The slide's × target starts this far below the bar, so its 32dp circle starts where the bar's frost ends. */
internal val MarqueeCloseBelowFrost = MarqueeBarFrostReach - (CloseTarget - CloseCircle) / 2

/** Your shows' sheet starts this far up over Marquee's hero, with rounded top corners. */
internal val MarqueeSheetOverlap = 24.dp
internal val MarqueeSheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

/** Play (172dp) and details beside it: Play keeps one width on every phone, and the up-next covers take the rest. */
internal val MarqueeActionsWidth = 223.dp

/**
 * The hero's height: the floating top bar's room, the cards' usual height less 48dp (never less than
 * [marqueeMinCover]), and the sheet's overlap.
 */
@Composable
internal fun marqueeHeroHeight() = LocalHeroTopInset.current + maxOf(homeHeroHeight() - MarqueeShorter, marqueeMinCover()) + MarqueeSheetOverlap

/**
 * The least room Marquee keeps between the top bar and the sheet's edge, so its bottom-anchored words
 * never slide under the floating top bar where the hero is short (sideways phones, split-screen
 * halves): the tallest card's words (a collection's chip, two title lines as short cards show them,
 * the show, Play and the strip of covers) above the page dots, with a little room under the bar. It
 * grows with the text size; portrait phones' heroes are taller, so they keep their height.
 */
@Composable
internal fun marqueeMinCover(): Dp = with(LocalDensity.current) {
    val words = MarqueeChipLine.toDp() + MarqueeTitleLine.toDp() * 2 + MarqueeShowLine.toDp()
    val play = (MarqueePlayLine.toDp() + 20.dp).coerceAtLeast(48.dp)
    words + play + MarqueeWordsSpacing
}

// The line heights in Marquee's words: the chip, a short card's title, the show and Play's label.
private val MarqueeChipLine = 18.sp
private val MarqueeTitleLine = 30.sp
private val MarqueeShowLine = 20.sp
private val MarqueePlayLine = 20.sp

/**
 * The fixed spacing in [marqueeMinCover]: the words' 4dp top padding, the chip's 10dp, the gaps after
 * the chip (10dp), the title (6dp), the actions (14dp + 16dp), the 104dp strip, the page dots' room
 * and 8dp under the top bar.
 */
private val MarqueeWordsSpacing = 4.dp + 10.dp + 10.dp + 6.dp + 14.dp + 16.dp + 104.dp + MarqueeDotsReserve + 8.dp

/** The words and actions sit this far above the hero's foot: the sheet's overlap and the page dots' room. */
internal val MarqueeCopyBottom = MarqueeSheetOverlap + MarqueeDotsReserve

/**
 * A Marquee cover's colours: an optional two-tone filter, the shade its words sit on, and the colour
 * Home's top bar gives its wordmark over the cover's top ([topContent], with its frost's tint, [veilAlpha]).
 */
internal data class MarqueeLook(val filter: ColorFilter?, val shade: ArtworkShade, val topContent: Color, val veilAlpha: Float)

/**
 * Marquee's colours for the cover at [imageUrl]: Dark (shown as Full color) keeps the cover as it is
 * under a plain shade; Artwork and App theme redraw it in two tones under the matching shade. Those
 * are the vivid pairs (a deep shadow and a light highlight), so the cover keeps its full-colour
 * contrast and brightness; the words have their own scrim. As the two tones keep the cover's light
 * and dark parts, the top bar's words turn dark over light covers in every choice ([marqueeTopContent]).
 */
@Composable
internal fun rememberMarqueeLook(imageUrl: String?): MarqueeLook {
    val fullColor = HeroCoverShade.sanitize(LocalHeroCoverShade.current) == HeroCoverShade.DARK
    val look = rememberDuotoneLook(imageUrl, vivid = true)
    val filter = remember(fullColor, look.duotone) { if (fullColor) null else look.duotone.colorFilter() }
    val average = rememberCoverAverage(imageUrl)
    return MarqueeLook(filter, look.shade, marqueeTopContent(average), marqueeVeilAlpha(toneKnown = average != null))
}

/** The cover's mean colour from the shared picker (cached ones at once, others once read); null for covers with no palette. */
@Composable
private fun rememberCoverAverage(imageUrl: String?): Int? {
    val context = LocalContext.current
    val url = imageUrl?.trim()?.takeIf(String::isNotEmpty)
    var average by remember(url) { mutableStateOf(url?.let(::cachedArtworkPalette)?.average) }
    LaunchedEffect(url) {
        if (url != null && average == null) average = runCatching { loadArtworkPalette(context, url) }.getOrNull()?.average
    }
    return average
}

/** A card further along the hero, shown as a small cover beside Play. */
internal data class MarqueeNext(val index: Int, val imageUrl: String?, val label: String)

/**
 * The Marquee hero: one card at a time across the whole width, from the top of the screen (under the
 * floating top bar) down to where Your shows' rounded sheet begins. Swiping moves between cards, as
 * do the up-next covers beside Play; collections pick their episode from a strip of covers. The hero
 * also moves on by itself ([marqueeDwellMillis]), holding while a finger is on it, counting again from
 * when it lifts, and resting while it is mostly scrolled away or Home is off screen. The campaign
 * slide ([promo]) takes its page in [pages] and stays as long as a Spotlight card; [onPageShown],
 * [playAction] and [collectionPlayback] get hero item positions, never counting the slide.
 */
@Composable
@Suppress("LongParameterList", "LongMethod")
internal fun MarqueeHero(
    heroItems: StableHeroList,
    playing: HeroPlayingState,
    playAction: (SmartHeroItem, Int) -> () -> Unit,
    collectionPlayback: (SmartHeroItem, Int) -> (Podcast) -> Unit,
    onDetailsClick: (Podcast) -> Unit,
    onArrowClick: (SmartHeroItem, Int) -> Unit,
    onPageShown: (Int) -> Unit,
    modifier: Modifier = Modifier,
    pages: HeroPages = HeroPages(heroItems.list.size, null),
    promo: HeroPromo? = null,
) {
    val items = heroItems.list
    key(pages.promoAt) {
    val pager = rememberMarqueePagerState(pages)
    val scope = rememberCoroutineScope()
    val currentOnPageShown by rememberUpdatedState(onPageShown)
    val currentPages by rememberUpdatedState(pages)
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.collect { page -> if (!currentPages.isPromo(page)) currentOnPageShown(currentPages.itemIndex(page)) }
    }
    val scroll = LocalHeroScrollOffset.current
    val heroHeight = marqueeHeroHeight()
    MarqueeWarmColours(items)
    var touches by remember { mutableIntStateOf(0) }
    var holding by remember { mutableStateOf(false) }
    val dragged by pager.interactionSource.collectIsDraggedAsState()
    val halfHeight = with(LocalDensity.current) { heroHeight.toPx() } / 2f
    val onScreen by remember(scroll, halfHeight) { derivedStateOf { scroll() < halfHeight } }
    val settled = pager.settledPage.coerceIn(0, pages.size - 1)
    val rotate = marqueeShouldRotate(pages.size, LocalMarqueeAutoAdvance.current && rememberMotionAllowed(), holding || dragged, onScreen)
    // The slide's play length is fixed as the pager settles (or is touched), so its play ending does not restart the wait.
    val playMillis = remember(settled, touches, promo?.plays) { promoPlayMillis(promo) }
    val dwell = marqueePageDwellMillis(items, pages, settled, playMillis)
    MarqueeAutoTurn(pager, pages, settled, rotate, touches, dwell, promo)
    Box(
        modifier.fillMaxWidth().height(heroHeight).clipToBounds().testTag("home_hero_marquee_hero")
            .marqueeTouches(onPress = {
                holding = true
                touches++
            }, onRelease = { holding = false }),
    ) {
        // The whole hero scrolls with Home; only the words fade as they slide under the top bar.
        HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
            val upNext = marqueeUpNext(items, pages, page)
            val goTo: (Int) -> Unit = { scope.launch { pager.animateScrollToPage(it) } }
            if (promo != null && pages.isPromo(page)) {
                // Marquee shows one card at a time: the slide is on screen once the pager settles on it and
                // the hero is not scrolled away (it stays composed, pinned in Home's grid).
                ReportPromoShown(promo) { pager.settledPage == page && onScreen }
                val cue = remember(promo, pager, page, scroll, halfHeight) {
                    PromoMotionCue(promo.plays, onScreen = { pager.settledPage == page && onScreen }, settled = { !pager.isScrollInProgress })
                }
                ReportPromoSeen(promo) { cue.onScreen() && cue.settled() }
                CompositionLocalProvider(LocalPromoMotionCue provides cue) {
                    Box(Modifier.fillMaxSize()) {
                        MarqueePromoCard(promo.ui, promo.onOpen, upNext, goTo, active = pager.settledPage == page)
                        // Below the floating top bar and the frost under it, so at rest it is never blurred or
                        // tinted; as Home scrolls it under the bar it fades like the slide's words.
                        PromoClose(
                            promo,
                            Modifier.align(Alignment.TopEnd).marqueeFadesUnderBar()
                                .padding(top = LocalHeroTopInset.current + MarqueeCloseBelowFrost)
                                .boxloreHorizontalSafePadding().padding(end = PromoCloseInset),
                        )
                    }
                }
                return@HorizontalPager
            }
            val index = pages.itemIndex(page)
            val item = items[index]
            if (item.type == HeroType.RESUME_GRID || item.type == HeroType.NEW_EPISODES_GRID) {
                val resume = item.type == HeroType.RESUME_GRID
                MarqueeCollectionCard(
                    items = item.gridItems,
                    title = stringResource(if (resume) R.string.home_hero_resume_collection else R.string.home_hero_new_collection),
                    mode = if (resume) HeroGridMode.Resume else HeroGridMode.NewEpisodes,
                    active = pager.settledPage == page,
                    onCellClick = onDetailsClick,
                    onPlaybackClick = collectionPlayback(item, index),
                    currentPlayingPodcastId = playing.podcastId,
                    currentPlayingEpisodeId = playing.episodeId,
                    isPlaying = playing.isPlaying,
                )
            } else {
                MarqueeHeroCard(
                    item = item,
                    onClick = playAction(item, index),
                    onArrowClick = { onArrowClick(item, index) },
                    currentPlayingPodcastId = playing.podcastId,
                    currentPlayingEpisodeId = playing.episodeId,
                    isPlaying = playing.isPlaying,
                    upNext = upNext,
                    onUpNext = goTo,
                    active = pager.settledPage == page,
                )
            }
        }
        MarqueePageDots(
            pages.size,
            pager.currentPage,
            Modifier.align(Alignment.BottomCenter).marqueeFadesUnderBar().padding(bottom = MarqueeSheetOverlap + MarqueeDotsBottom),
        )
        // Your shows' sheet begins over the hero's foot, so the hero reads as Home's backdrop.
        MarqueeSheetEdge(Modifier.align(Alignment.BottomCenter))
    }
    }
}

/** The pager, starting on the card the listener is on, shared with the tablet carousel so folding or unfolding keeps it. */
@Composable
private fun rememberMarqueePagerState(pages: HeroPages): androidx.compose.foundation.pager.PagerState {
    val sections = LocalHomeSectionsUiState.current
    val pending = LocalHeroPromoPending.current
    val pager = rememberPagerState(initialPage = sections?.heroPage(pages, pending) ?: 0) { pages.size }
    if (sections != null) {
        val current by rememberUpdatedState(pages to pending)
        LaunchedEffect(pager, sections) {
            snapshotFlow { pager.settledPage }.collect { sections.settleHeroPage(it, current.first, current.second) }
        }
    }
    return pager
}

/**
 * Reads every card's colours and fetches its images before the listener swipes to it: a card arriving
 * mid-swipe then draws its two-tone filter, wash and shade from its first frame, instead of showing its
 * plain cover until its palette is read.
 */
@Composable
private fun MarqueeWarmColours(items: List<SmartHeroItem>) {
    val context = LocalContext.current
    LaunchedEffect(items) {
        val urls = items.flatMap { item ->
            listOf(heroArtworkUrl(item.podcast, showFirst = item.type == HeroType.SPOTLIGHT)) + item.gridItems.map { it.imageUrl }
        }.filterNotNull().distinct()
        ArtworkPrefetch.prefetch(context, urls, MarqueeAmbientWidth)
        ArtworkPrefetch.prefetch(context, urls, MarqueeCoverWidth)
        urls.forEach { url -> runCatching { loadArtworkPalette(context, url) } }
    }
}

/**
 * The next three hero items after [page], wrapping round, each by its cover and what it is, and
 * each going to its own page. The campaign slide is never one of them: its art is not a show's cover.
 */
@Composable
private fun marqueeUpNext(items: List<SmartHeroItem>, pages: HeroPages, page: Int): List<MarqueeNext> {
    val next = pages.nextItemPages(page, MarqueeUpNextCount)
    return next.map { index ->
        val item = items[pages.itemIndex(index)]
        val name = when (item.type) {
            HeroType.RESUME_GRID -> stringResource(R.string.home_hero_resume_collection)
            HeroType.NEW_EPISODES_GRID -> stringResource(R.string.home_hero_new_collection)
            else -> heroTitle(item)
        }
        val image = when (item.type) {
            HeroType.RESUME_GRID, HeroType.NEW_EPISODES_GRID -> item.gridItems.firstOrNull()?.imageUrl
            else -> heroArtworkUrl(item.podcast, showFirst = item.type == HeroType.SPOTLIGHT)
        }
        MarqueeNext(index, image, stringResource(R.string.home_hero_go_to, name))
    }
}

/**
 * Marquee's single-episode card: [MarqueeBackdrop] in [rememberMarqueeLook]'s colours (the cover, sharp
 * at the top and softening behind the title, in a glow of its own colours), a shade behind the words, Cover's
 * words, and Play with a fixed width, details beside it, and covers of the next cards in the room left
 * over. While [active], it tells the top bar which words read over its cover.
 */
@Composable
@Suppress("LongParameterList")
internal fun MarqueeHeroCard(
    item: SmartHeroItem,
    onClick: () -> Unit,
    onArrowClick: () -> Unit,
    currentPlayingPodcastId: String?,
    currentPlayingEpisodeId: String?,
    isPlaying: Boolean,
    upNext: List<MarqueeNext>,
    onUpNext: (Int) -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
) {
    val current = HomePlaybackStateLogic.isHeroItemCurrent(
        itemEpisodeId = item.podcast.latestEpisode?.id,
        itemPodcastId = item.podcast.id,
        currentPlayingEpisodeId = currentPlayingEpisodeId,
        currentPlayingPodcastId = currentPlayingPodcastId,
    )
    val pause = isPlaying && current
    val progress = HomeHeroStyle.progress(item.podcast)
    val progressState = if (item.type == HeroType.RESUME && progress > 0f) HeroProgressState(progress, pause) else null
    val imageUrl = heroArtworkUrl(item.podcast, showFirst = item.type == HeroType.SPOTLIGHT)
    val look = rememberMarqueeLook(imageUrl)
    val shade = look.shade
    // Clipped: the backdrop reaches past the card, and a neighbouring card must never draw over this one.
    Box(modifier.fillMaxSize().clipToBounds().background(shade.deep).testTag("home_hero_marquee").expressiveClickable(onClick = onArrowClick)) {
        MarqueeBackdrop(imageUrl, heroArtworkSources(item), look)
        if (active) MarqueeReportTone(look.topContent)
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().marqueeWordsScrim(shade.deep)
                .marqueeFadesUnderBar()
                .boxloreHorizontalSafePadding()
                .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = MarqueeCopyBottom),
        ) {
            MarqueeChip(marqueeContext(item), shade, tag = "home_hero_marquee_chip")
            Spacer(Modifier.height(10.dp))
            CoverCopy(item, shade, progressState, showContext = false)
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(MarqueeActionsWidth)) {
                    HeroActions(
                        pause = pause,
                        resume = item.type == HeroType.RESUME || current,
                        colors = HeroActionColors(play = shade.accent, onPlay = shade.onAccent, details = shade.container, onDetails = shade.content),
                        item = item,
                        onPlayClick = onClick,
                        onDetailsClick = onArrowClick,
                    )
                }
                MarqueeUpNextCovers(upNext, ring = shade.deep, onUpNext, Modifier.weight(1f))
            }
        }
    }
}

/** Tells Home's top bar which words read over the settled card's cover. */
@Composable
internal fun MarqueeReportTone(content: Color) {
    val tone = LocalMarqueeTopTone.current
    LaunchedEffect(tone, content) { tone?.content = content }
}

/** As many up-next covers as fit beside Play (up to three), each overlapping the one before it. */
@Composable
internal fun MarqueeUpNextCovers(items: List<MarqueeNext>, ring: Color, onSelect: (Int) -> Unit, modifier: Modifier) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.CenterEnd) {
        val room = maxWidth - MarqueeUpNextLead
        val fit = if (room < MarqueeUpNextSize) 0 else ((room - MarqueeUpNextSize) / MarqueeUpNextStep).toInt() + 1
        val shown = items.take(fit.coerceAtMost(items.size))
        Layout(content = { shown.forEach { MarqueeUpNextCover(it, ring, onSelect) } }) { measurables, _ ->
            val size = MarqueeUpNextSize.roundToPx()
            val step = MarqueeUpNextStep.roundToPx()
            val placeables = measurables.map { it.measure(Constraints.fixed(size, size)) }
            val width = if (placeables.isEmpty()) 0 else size + step * (placeables.size - 1)
            layout(width, if (placeables.isEmpty()) 0 else size) {
                placeables.forEachIndexed { index, placeable -> placeable.placeRelative(index * step, 0) }
            }
        }
    }
}

@Composable
private fun MarqueeUpNextCover(next: MarqueeNext, ring: Color, onSelect: (Int) -> Unit) {
    val look = rememberMarqueeLook(next.imageUrl)
    Box(
        Modifier.size(MarqueeUpNextSize).clip(MarqueeUpNextShape).background(ring)
            .testTag("home_hero_up_next_${next.index}")
            .semantics {
                contentDescription = next.label
                role = Role.Button
            }
            .expressiveClickable(shape = MarqueeUpNextShape) { onSelect(next.index) }
            .padding(3.dp).clip(RoundedCornerShape(12.dp)),
    ) {
        OptimizedImage(
            url = next.imageUrl,
            proxyWidth = 160,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            colorFilter = look.filter,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

private const val MarqueeUpNextCount = 3
private val MarqueeUpNextSize = 48.dp
private val MarqueeUpNextStep = 38.dp
private val MarqueeUpNextLead = 10.dp
private val MarqueeUpNextShape = RoundedCornerShape(15.dp)
private val MarqueeShorter = 48.dp

/**
 * Turns Marquee to its next page [dwell] after it settles or is touched, while [rotate]. A slide whose
 * play is still to finish keeps the page with it: its animation pauses while Home is covered or not
 * resumed, so the wait does too, and turning the page never cuts the play short.
 */
@Composable
@Suppress("LongParameterList")
private fun MarqueeAutoTurn(pager: androidx.compose.foundation.pager.PagerState, pages: HeroPages, settled: Int, rotate: Boolean, touches: Int, dwell: Long, promo: HeroPromo?) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val playPending = promoPlayPending(pages, settled, promo)
    val playWaits = playPending && LocalHomeCovered.current
    LaunchedEffect(rotate, touches, settled, dwell, lifecycle, playWaits) {
        if (!rotate || playWaits) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(if (playPending) Lifecycle.State.RESUMED else Lifecycle.State.STARTED) {
            delay(dwell)
            pager.animateScrollToPage((settled + 1) % pages.size)
        }
    }
}
