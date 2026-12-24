@file:Suppress("TooManyFunctions") // The Marquee card's small parts.

package cx.aswin.boxlore.feature.home.components

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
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
import cx.aswin.boxlore.core.model.artworkUrls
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** How much room Marquee's hero leaves at its top for Home's floating top bar; 0 anywhere else. */
val LocalHeroTopInset = compositionLocalOf { 0.dp }

/** The slide's × target starts this far below the bar, so its 32dp circle starts where the bar's frost ends. */
internal val MarqueeCloseBelowFrost = MarqueeBarFrostReach - (CloseTarget - CloseCircle) / 2

/** Your shows' sheet starts this far up over Marquee's hero, with rounded top corners. */
internal val MarqueeSheetOverlap = 24.dp
internal val MarqueeSheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

/** Play and details beside it: Play keeps one width on every phone, and the up-next covers take the rest. */
internal val MarqueeActionsWidth = 224.dp
internal val MarqueeActionsHeight = 64.dp
internal val MarqueeActions = HeroActionLook(height = MarqueeActionsHeight, details = 52.dp, outer = 32.dp)

/**
 * The hero's height: the floating top bar's room, the cards' usual height less 48dp (never less than
 * [marqueeMinCover]), and the sheet's overlap.
 */
@Composable
internal fun marqueeHeroHeight() = LocalHeroTopInset.current + maxOf(homeHeroHeight() - MarqueeShorter, marqueeMinCover()) + MarqueeSheetOverlap

/**
 * The least room Marquee keeps between the top bar and the sheet's edge, so its bottom-anchored words
 * never slide under the floating top bar where the hero is short (sideways phones, split-screen
 * halves): the tallest card's words (a collection's name, two title lines, the show and Play) above the
 * page dots, with a little room under the bar. It grows with the text size; portrait phones' heroes are
 * taller, so they keep their height.
 */
@Composable
internal fun marqueeMinCover(): Dp = with(LocalDensity.current) {
    val words = MarqueeNameLine.toDp() + MarqueeTitleLine.toDp() * 2 + MarqueeShowLine.toDp()
    val play = (MarqueePlayLine.toDp() + 20.dp).coerceAtLeast(MarqueeActionsHeight)
    words + play + MarqueeWordsSpacing
}

// The line heights in Marquee's words: a collection's name, a short card's title, the show and Play's label.
private val MarqueeNameLine = 20.sp
private val MarqueeTitleLine = 30.sp
private val MarqueeShowLine = 20.sp
private val MarqueePlayLine = 20.sp

/** The fixed spacing in [marqueeMinCover]: around the words, above Play, the page dots' room and 8dp under the top bar. */
private val MarqueeWordsSpacing = 4.dp + 4.dp + 14.dp + MarqueeDotsReserve + 8.dp

/** The words and actions sit this far above the hero's foot: the sheet's overlap and the page dots' room. */
internal val MarqueeCopyBottom = MarqueeSheetOverlap + MarqueeDotsReserve

/**
 * A Marquee card's colours: the shade its words sit on, and the colour Home's top bar gives its wordmark
 * over the cover's top ([topContent], with its frost's tint, [veilAlpha]).
 */
internal data class MarqueeLook(val shade: ArtworkShade, val topContent: Color, val veilAlpha: Float)

/**
 * Marquee's colours for the cover at [imageUrl]: the same shade choice as Cover, with the cover always in
 * its own colours. The top bar's words turn dark over light covers ([marqueeTopContent]).
 */
@Composable
internal fun rememberMarqueeLook(imageUrl: String?): MarqueeLook {
    val shade = rememberCoverShade(imageUrl)
    val average = rememberCoverAverage(imageUrl)
    return MarqueeLook(shade, marqueeTopContent(average), marqueeVeilAlpha(toneKnown = average != null))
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
internal data class MarqueeNext(val index: Int, val imageUrl: String?, val label: String, val fallbacks: List<String?> = emptyList())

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
    picks: HeroCollectionPicks = rememberHeroCollectionPicks(),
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
    val scroll = LocalHeroScrollOffset.current
    val heroHeight = marqueeHeroHeight()
    MarqueeWarmColours(items)
    var touches by remember { mutableIntStateOf(0) }
    var holding by remember { mutableStateOf(false) }
    val dragged by pager.interactionSource.collectIsDraggedAsState()
    val held = holding || dragged
    val halfHeight = with(LocalDensity.current) { heroHeight.toPx() } / 2f
    val onScreen by remember(scroll, halfHeight) { derivedStateOf { scroll() < halfHeight } }
    val settled = pager.settledPage.coerceIn(0, pages.size - 1)
    val rotate = marqueeShouldRotate(pages.size, LocalMarqueeAutoAdvance.current && rememberMotionAllowed(), held, onScreen)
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
            val upNext = heroUpNext(items, pages, page, MarqueeUpNextCount)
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
                    held = held,
                    pick = picks.of(item.type),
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
internal fun rememberHeroPagerState(pages: HeroPages): androidx.compose.foundation.pager.PagerState {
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
 * mid-swipe then draws its shade from its first frame, instead of easing into it once its palette is read.
 */
@Composable
private fun MarqueeWarmColours(items: List<SmartHeroItem>) {
    val context = LocalContext.current
    LaunchedEffect(items) {
        val urls = items.flatMap { item ->
            listOf(heroArtworkUrl(item.podcast, showFirst = item.type == HeroType.SPOTLIGHT)) + item.gridItems.map { it.imageUrl }
        }.filterNotNull().distinct()
        ArtworkPrefetch.prefetch(context, urls, MarqueeCoverWidth)
        urls.forEach { url -> runCatching { loadArtworkPalette(context, url) } }
    }
}

/**
 * The next [count] hero items after [page], wrapping round, each by its cover and what it is, and
 * each going to its own page. The campaign slide is never one of them: its art is not a show's cover.
 */
@Composable
internal fun heroUpNext(items: List<SmartHeroItem>, pages: HeroPages, page: Int, count: Int): List<MarqueeNext> {
    val next = pages.nextItemPages(page, count)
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
        val fallbacks = when (item.type) {
            HeroType.RESUME_GRID, HeroType.NEW_EPISODES_GRID -> item.gridItems.firstOrNull()?.artworkUrls().orEmpty()
            else -> heroArtworkSources(item)
        }
        MarqueeNext(index, image, stringResource(R.string.home_hero_go_to, name), fallbacks)
    }
}

/**
 * Marquee's single-episode card: the cover, sharp and in its own colours, with a shade only behind the
 * words ([MarqueeBackdrop]), the title and show, and Play (which is also the progress bar) and details
 * with covers of the next cards in the room left over. While [active], it tells the top bar which words
 * read over its cover.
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
    val state = heroCardState(item, currentPlayingPodcastId, currentPlayingEpisodeId, isPlaying)
    val look = rememberMarqueeLook(state.imageUrl)
    // Clipped: a neighbouring card must never draw over this one.
    Box(modifier.fillMaxSize().clipToBounds().background(look.shade.deep).testTag("home_hero_marquee").expressiveClickable(onClick = onArrowClick)) {
        MarqueeBackdrop(state.imageUrl, heroArtworkSources(item), look)
        if (active) MarqueeReportTone(look.topContent)
        MarqueeWords(item, state, look.shade, name = null, onClick, onArrowClick, upNext, onUpNext, Modifier.align(Alignment.BottomStart))
    }
}

/**
 * Marquee's words and actions at the card's foot, for single episodes and collections alike: a
 * collection's [name] line, the title, the show, then Play, details and the [upNext] covers.
 */
@Composable
@Suppress("LongParameterList")
internal fun MarqueeWords(
    item: SmartHeroItem,
    state: HeroCardState,
    shade: ArtworkShade,
    name: (@Composable () -> Unit)?,
    onPlayClick: () -> Unit,
    onDetailsClick: () -> Unit,
    upNext: List<MarqueeNext>,
    onUpNext: (Int) -> Unit,
    modifier: Modifier,
    upNextTag: (Int) -> String = { "home_hero_up_next_$it" },
    coversAlwaysShow: Boolean = false,
) {
    Column(
        modifier.fillMaxWidth().padding(top = LocalHeroTopInset.current).coverWordsScrim(shade.deep, fade = 120.dp)
            .marqueeFadesUnderBar()
            .boxloreHorizontalSafePadding()
            .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = MarqueeCopyBottom),
    ) {
        name?.invoke()
        HeroWords(heroTitle(item), heroSupportingLine(item), shade.content, shade.softContent, MarqueeTitleSteps, Modifier.weight(1f, fill = false))
        Spacer(Modifier.height(14.dp))
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val actions = marqueeActionsWidth(maxWidth, upNext.size, LocalDensity.current.fontScale)
            val beside = marqueeUpNextWidths((maxWidth - actions - MarqueeUpNextLead).value, upNext.size).isNotEmpty()
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // A swipe reaches a single card's neighbours, but only these covers reach a collection's episodes.
                if (coversAlwaysShow && !beside && upNext.isNotEmpty()) MarqueeUpNextCovers(upNext, onUpNext, Modifier.fillMaxWidth(), tag = upNextTag, lead = 0.dp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(actions)) { CoverActions(item, state, shade, onPlayClick, onDetailsClick, look = MarqueeActions) }
                    if (beside) MarqueeUpNextCovers(upNext, onUpNext, Modifier.weight(1f), MarqueeActionsHeight, upNextTag)
                }
            }
        }
    }
}

/**
 * How wide Play and details are in a [row]: a little narrower on small phones, so one cover of the [waiting]
 * fits beside them. Where large text ([fontScale]) needs that room for Play's label, the covers give way (a collection's move above Play).
 */
internal fun marqueeActionsWidth(row: Dp, waiting: Int, fontScale: Float): Dp {
    val beside = row - MarqueeUpNextLead - MarqueeUpNextLeast
    val least = minOf(MarqueeActionsLeast * fontScale, MarqueeActionsLeastLarge)
    return if (waiting == 0 || beside < least) MarqueeActionsWidth else minOf(MarqueeActionsWidth, beside)
}

private val MarqueeTitleSteps = listOf(
    HeroTitleStep(33, 37, 2),
    HeroTitleStep(30, 34, 2),
    HeroTitleStep(27, 31, 3),
    HeroTitleStep(24, 28, 3),
    HeroTitleStep(21, 25, 4),
)

/** Tells Home's top bar which words read over the settled card's cover. */
@Composable
internal fun MarqueeReportTone(content: Color) {
    val tone = LocalMarqueeTopTone.current
    LaunchedEffect(tone, content) { tone?.content = content }
}

/**
 * The widths of the covers beside Play in [room] dp, up to [count]: as many as keep a 48dp target, the
 * first ones wider, so they shrink towards the edge and always end at it.
 */
internal fun marqueeUpNextWidths(room: Float, count: Int): List<Float> {
    val least = MarqueeUpNextLeast.value
    val gap = MarqueeUpNextGap.value
    val fit = ((room + gap) / (least + gap)).toInt().coerceIn(0, count.coerceAtLeast(0))
    if (fit == 0) return emptyList()
    var spare = room - fit * least - (fit - 1) * gap
    return List(fit) {
        val extra = minOf(spare, MarqueeUpNextMost.value - least).coerceAtLeast(0f) * if (it == fit - 1) 1f else MarqueeUpNextFirstShare
        spare -= extra
        least + extra
    }
}

/** The covers of what comes next beside Play, each going to its card ([marqueeUpNextWidths]). */
@Composable
internal fun MarqueeUpNextCovers(
    items: List<MarqueeNext>,
    onSelect: (Int) -> Unit,
    modifier: Modifier,
    height: Dp = MarqueeUpNextLeast,
    tag: (Int) -> String = { "home_hero_up_next_$it" },
    lead: Dp = MarqueeUpNextLead,
) {
    BoxWithConstraints(modifier.padding(start = lead), contentAlignment = Alignment.CenterStart) {
        val widths = marqueeUpNextWidths(maxWidth.value, items.size)
        Row(horizontalArrangement = Arrangement.spacedBy(MarqueeUpNextGap)) {
            widths.forEachIndexed { index, width -> MarqueeUpNextCover(items[index], tag(items[index].index), Modifier.size(width.dp, height), onSelect) }
        }
    }
}

@Composable
private fun MarqueeUpNextCover(next: MarqueeNext, tag: String, modifier: Modifier, onSelect: (Int) -> Unit) {
    Box(
        modifier.clip(MarqueeUpNextShape).background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .testTag(tag)
            .semantics {
                contentDescription = next.label
                role = Role.Button
            }
            .expressiveClickable(shape = MarqueeUpNextShape) { onSelect(next.index) },
    ) {
        OptimizedImage(
            url = next.imageUrl,
            proxyWidth = 240,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            fallbackUrls = next.fallbacks,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

private val MarqueeActionsLeast = 160.dp
private val MarqueeActionsLeastLarge = 220.dp
private const val MarqueeUpNextCount = 3
private const val MarqueeUpNextFirstShare = 0.75f
private val MarqueeUpNextLeast = 48.dp
private val MarqueeUpNextMost = 84.dp
private val MarqueeUpNextGap = 6.dp
private val MarqueeUpNextLead = 10.dp
private val MarqueeUpNextShape = RoundedCornerShape(22.dp)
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
