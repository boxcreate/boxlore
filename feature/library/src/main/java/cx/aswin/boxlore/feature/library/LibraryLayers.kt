package cx.aswin.boxlore.feature.library

import android.app.Activity
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import cx.aswin.boxlore.core.designsystem.component.appBottomChromeContentPadding
import cx.aswin.boxlore.core.designsystem.layout.BoxloreFoldOrientation
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxlorePaneBounds
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.layout.boxloreContentBottomPadding
import cx.aswin.boxlore.core.designsystem.servercards.ServerCardSlot
import cx.aswin.boxlore.core.designsystem.servercards.hasServerCards
import cx.aswin.boxlore.core.designsystem.theme.LocalEffectiveDarkTheme
import cx.aswin.boxlore.core.model.ServerCardPlace
import cx.aswin.boxlore.feature.library.logic.LibraryHubShowsLogic
import kotlin.math.roundToInt

/** The hub's sections, for keys and test tags. */
internal object LibraryHubKeys {
    const val SUBSCRIPTIONS = "subscriptions"
    const val LIKED = "liked"
    const val DOWNLOADS = "downloads"
    const val HISTORY = "history"
    const val PLAYLISTS = "playlists"
}

/** Where each section leads, and Explore for a listener with no shows yet. */
internal data class LibraryHubDestinations(
    val subscriptions: () -> Unit,
    val liked: () -> Unit,
    val downloads: () -> Unit,
    val history: () -> Unit,
    /** One of the shows on Subscriptions' covers, by its ID. */
    val show: (String) -> Unit = {},
    val findPodcasts: () -> Unit = {},
)

/** What the hub shows. [state] is null while the Library loads: the layers are already there, without covers. */
internal data class LibraryHubContent(
    val state: LibraryUiState.Success?,
    /** Null leaves the Playlists layer out. */
    val playlists: LibraryPlaylistsCard? = null,
)

/**
 * The hub: full-width layers of colour, each sliding over the one before it. Subscriptions comes
 * first with its shows' covers, then Liked episodes, Downloads, Listening history and Playlists.
 * As the page scrolls, Subscriptions shrinks and the others close in over each other ([LibraryFold]).
 * Wide panes put Subscriptions beside the others ([libraryLayersPlan]); it is the same layout and
 * [scroll] either way, so folding or unfolding keeps the listener's place.
 */
@Composable
internal fun LibraryLayersHub(
    content: LibraryHubContent,
    scroll: ScrollState,
    destinations: LibraryHubDestinations,
    reveal: LibraryReveal,
    modifier: Modifier = Modifier,
    actions: (@Composable () -> Unit)? = null,
) {
    val layers = libraryLayers(content, destinations)
    val hero = libraryHero(content, layers.first(), destinations)
    val insets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    val vertical = insets.asPaddingValues()
    val top = vertical.calculateTopPadding()
    val tablet = LocalBoxloreWindowLayout.current.usesTabletLayout
    val bar = appBottomChromeContentPadding(isMiniPlayerVisible = false, systemNavigationInset = vertical.calculateBottomPadding())
    // Phones keep room for the floating bar and mini player under the last layer; tablets only for the player.
    val bottom = vertical.calculateBottomPadding() + boxloreContentBottomPadding(PhoneBottomPadding)
    KeepPlaceAcrossWindows(scroll)
    // The bar already shows where this is, so only screen readers hear the page's name.
    val title = stringResource(R.string.library_title)
    BoxWithConstraints(modifier.semantics { paneTitle = title }.fillMaxSize().background(layers.last().color)) {
        val hinge = hingeInPane()
        val space = LibraryLayersSpace(maxWidth, maxHeight, top, if (tablet) bottom else bar, hinge, shortcuts = actions != null)
        val plan = remember(space, layers.size) { libraryLayersPlan(space, layers.size - 1) }
        val art = hero.art(plan)
        val motion = rememberLayerMotion(scroll, art, plan.sideBySide, layers.size - 1)
        val colors = layers.map { it.color }
        LibraryStatusBarIcons(motion, colors, with(LocalDensity.current) { top.roundToPx() / 2 })
        LayersLayout(
            plan = plan,
            motion = motion,
            firstLayerExtra = if (plan.sideBySide) top else 0.dp,
            lastLayerExtra = bottom,
            modifier = Modifier.statusBarStrip(top, motion, colors, plan).verticalScroll(scroll),
        ) {
            LibraryHero(hero, art, plan, LibraryHeroMotion(reveal, motion::heroShrunk), insets, PaddingValues(top = top, bottom = if (plan.sideBySide) bottom else 0.dp), actions)
            layers.drop(1).forEachIndexed { index, layer ->
                key(layer.key) {
                    LibraryLayerRow(
                        layer = layer,
                        shape = if (plan.sideBySide) RoundedCornerShape(topStart = LibraryLayerCorner) else RoundedCornerShape(topStart = LibraryLayerCorner, topEnd = LibraryLayerCorner),
                        plan = plan,
                        reveal = remember(reveal, index) { reveal.section(index) },
                        padding = PaddingValues(
                            top = if (plan.sideBySide && index == 0) top else 0.dp,
                            bottom = if (index == layers.size - 2) bottom else 0.dp,
                        ),
                        // The name stays in the middle of what shows while the next layer slides over this one.
                        contentModifier = Modifier
                            .graphicsLayer { if (index < layers.size - 2) translationY = -motion.closed() * LayerGap.toPx() / 2 }
                            .windowInsetsPadding(insets.only(if (plan.sideBySide) WindowInsetsSides.End else WindowInsetsSides.Horizontal)),
                    )
                }
            }
        }
    }
}

/** The sections, Subscriptions first and Playlists (when the app has it) last. */
@Composable
private fun libraryLayers(content: LibraryHubContent, destinations: LibraryHubDestinations): List<LibraryLayer> {
    val (state, playlists) = content
    val scheme = MaterialTheme.colorScheme
    val liked = remember(state?.likedEpisodes) { libraryCovers(state?.likedEpisodes.orEmpty().asSequence().map { episode -> episode.episodeImageUrl?.takeIf(String::isNotBlank) ?: episode.podcastImageUrl }) }
    val downloads = remember(state?.downloadedEpisodes) { libraryCovers(state?.downloadedEpisodes.orEmpty().asSequence().map { episode -> episode.episodeImageUrl?.takeIf(String::isNotBlank) ?: episode.podcastImageUrl }) }
    val history = remember(state?.recentHistory) { libraryCovers(state?.recentHistory.orEmpty().asSequence().map { episode -> episode.episodeImageUrl?.takeIf(String::isNotBlank) ?: episode.podcastImageUrl }) }
    return buildList {
        add(LibraryLayer(LibraryHubKeys.SUBSCRIPTIONS, stringResource(R.string.library_hub_subscriptions), null, Icons.Rounded.Podcasts, remember(scheme) { libraryHeroColor(scheme.primary, scheme.onPrimary) }, scheme.onPrimary, destinations.subscriptions))
        add(LibraryLayer(LibraryHubKeys.LIKED, stringResource(R.string.library_hub_liked_episodes), liked.takeIf { state != null }, Icons.Rounded.Favorite, scheme.tertiaryContainer, scheme.onTertiaryContainer, destinations.liked))
        add(LibraryLayer(LibraryHubKeys.DOWNLOADS, stringResource(R.string.library_hub_downloads), downloads.takeIf { state != null }, Icons.Rounded.DownloadDone, scheme.primaryContainer, scheme.onPrimaryContainer, destinations.downloads))
        add(LibraryLayer(LibraryHubKeys.HISTORY, stringResource(R.string.library_hub_listening_history), history.takeIf { state != null }, Icons.Rounded.History, scheme.surfaceContainerHigh, scheme.onSurface, destinations.history))
        playlists?.let { card ->
            add(LibraryLayer(LibraryHubKeys.PLAYLISTS, stringResource(R.string.library_hub_playlists), libraryCovers(card.coverUrls.asSequence()).takeIf { state != null }, Icons.AutoMirrored.Rounded.PlaylistPlay, scheme.secondaryContainer, scheme.onSecondaryContainer, card.onClick))
        }
    }
}

/** What Subscriptions shows, on its [layer]. */
@Composable
private fun libraryHero(content: LibraryHubContent, layer: LibraryLayer, destinations: LibraryHubDestinations): LibraryHeroContent {
    val state = content.state
    val shows = remember(state?.subscribedPodcasts, state?.smartOrderIds, state?.hubOrder) {
        state?.let { LibraryHubShowsLogic.pick(it.subscribedPodcasts, it.smartOrderIds, it.hubOrder, LIBRARY_LAYER_COVERS) }.orEmpty()
    }
    return LibraryHeroContent(
        layer = layer,
        loaded = state != null,
        shows = shows,
        onOpenShow = destinations.show,
        onFindPodcasts = destinations.findPodcasts.takeIf { state?.subscribedPodcasts?.isEmpty() == true },
    )
}

/** The first layer: Subscriptions, under the shortcuts and any server cards. [padding] is for the status bar and chrome. */
@Composable
private fun LibraryHero(
    content: LibraryHeroContent,
    art: LibraryHeroArt,
    plan: LibraryLayersPlan,
    motion: LibraryHeroMotion,
    insets: WindowInsets,
    padding: PaddingValues,
    actions: (@Composable () -> Unit)?,
) {
    val sides = Modifier.windowInsetsPadding(insets.only(if (plan.sideBySide) WindowInsetsSides.Start else WindowInsetsSides.Horizontal))
    CompositionLocalProvider(LocalContentColor provides content.layer.contentColor) {
        HeaderAndBody(
            modifier = Modifier.heroBackground(content.layer.color, plan.sideBySide).padding(top = padding.calculateTopPadding()),
            header = {
                Column(sides.fillMaxWidth()) {
                    actions?.let {
                        Box(Modifier.align(Alignment.End).padding(end = if (plan.large) 28.dp else 12.dp, top = 8.dp)) { it() }
                    }
                    if (hasServerCards(ServerCardPlace.LIBRARY)) ServerCardSlot(ServerCardPlace.LIBRARY, Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                }
            },
            body = { LibraryHeroBody(content, art, plan, motion, PaddingValues(bottom = padding.calculateBottomPadding()), sides) },
        )
    }
}

/** [header], then [body] in all the height that is left, or taller when its content needs it. */
@Composable
private fun HeaderAndBody(modifier: Modifier, header: @Composable () -> Unit, body: @Composable () -> Unit) {
    Layout(contents = listOf(header, body), modifier = modifier) { (headers, bodies), constraints ->
        val loose = constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity)
        val head = headers.single().measure(loose)
        val rest = bodies.single().measure(loose.copy(minHeight = (constraints.minHeight - head.height).coerceAtLeast(0)))
        layout(constraints.maxWidth, head.height + rest.height) {
            head.placeRelative(0, 0)
            rest.placeRelative(0, head.height)
        }
    }
}

/** Subscriptions' colour, reaching under the rounded corners of the layers after it. */
private fun Modifier.heroBackground(color: Color, sideBySide: Boolean) = drawBehind {
    val corner = LibraryLayerCorner.toPx()
    if (!sideBySide) {
        drawRect(color, size = Size(size.width, size.height + corner))
    } else {
        drawRect(color, topLeft = Offset(if (layoutDirection == LayoutDirection.Ltr) 0f else -corner, 0f), size = Size(size.width + corner, size.height))
    }
}

/**
 * The hub's scroll and what it does to the layers. [starts] is where each layer of the folding
 * column begins on the page, from the last layout: all of them, or ([heroes] is 0) without
 * Subscriptions, which then has a column of its own.
 */
private class LayerMotion(val scroll: ScrollState, private val fold: LibraryFold, val heroes: Int) {
    var starts: List<Int> = listOf(0)

    fun closed(): Float = fold.closed(scroll.value)

    fun heroShrunk(): Float = if (heroes == 1) fold.gaps.first() * closed() else 0f

    /** How far down the page the layer at [index] is held back, against the page's own scroll. */
    fun held(index: Int): Int = scroll.value - fold.moved(index, scroll.value).roundToInt()

    fun layerAt(y: Int): Int = fold.layerAt(y, scroll.value, starts)
}

/** Under each other, Subscriptions shrinks by a part of its [art] and the [others] after it close in; side by side only they do. */
@Composable
private fun rememberLayerMotion(scroll: ScrollState, art: LibraryHeroArt, sideBySide: Boolean, others: Int): LayerMotion {
    val gaps = with(LocalDensity.current) {
        val hero = if (sideBySide) emptyList() else listOf((art.height * HERO_SHRINK).toPx())
        hero + List(others - 1) { LayerGap.toPx() }
    }
    return remember(scroll, gaps, sideBySide) { LayerMotion(scroll, LibraryFold(gaps), if (sideBySide) 0 else 1) }
}

/**
 * Places Subscriptions and the other layers by [plan], under each other or side by side, and moves
 * them with the scroll. Beside the others, Subscriptions stays in view once all of it has shown.
 */
@Composable
private fun LayersLayout(plan: LibraryLayersPlan, motion: LayerMotion, firstLayerExtra: Dp, lastLayerExtra: Dp, modifier: Modifier, content: @Composable () -> Unit) {
    Layout(content, modifier) { measurables, constraints ->
        val width = constraints.maxWidth
        val heroWidth = if (plan.sideBySide) plan.heroWidth.roundToPx().coerceAtMost(width) else width
        val layerWidth = if (plan.sideBySide) width - heroWidth else width
        val last = measurables.lastIndex
        val layers = measurables.mapIndexedNotNull { index, measurable ->
            // The first and last layers also hold what sits under the status bar and the bottom chrome.
            val extra = (if (index == 1) firstLayerExtra else 0.dp) + if (index == last) lastLayerExtra else 0.dp
            if (index == 0) null else measurable.measure(Constraints(layerWidth, layerWidth, ((if (index == last) plan.lastLayerMinHeight else plan.layerMinHeight) + extra).roundToPx()))
        }
        val stacked = layers.sumOf { it.height }
        val heroMin = plan.heroMinHeight.roundToPx()
        val hero = measurables.first().measure(Constraints(heroWidth, heroWidth, heroMin))
        val firstTop = if (plan.sideBySide) 0 else hero.height
        val starts = layers.runningFold(firstTop) { y, layer -> y + layer.height }
        motion.starts = if (plan.sideBySide) starts.dropLast(1) else listOf(0) + starts.dropLast(1)
        layout(width, if (plan.sideBySide) maxOf(hero.height, stacked) else hero.height + stacked) {
            val scrolled = motion.scroll.value
            hero.placeRelativeWithLayer(0, if (plan.sideBySide) (scrolled - (hero.height - heroMin)).coerceAtLeast(0) else motion.held(0))
            layers.forEachIndexed { index, layer -> layer.placeRelativeWithLayer(if (plan.sideBySide) heroWidth else 0, starts[index] + motion.held(index + motion.heroes)) }
        }
    }
}

/** Once the page scrolls, the status bar keeps a solid strip in the colour of the layer under it. */
private fun Modifier.statusBarStrip(height: Dp, motion: LayerMotion, colors: List<Color>, plan: LibraryLayersPlan): Modifier = drawWithContent {
    drawContent()
    if (motion.scroll.value == 0) return@drawWithContent
    val strip = height.toPx()
    val at = motion.layerAt(strip.toInt())
    if (!plan.sideBySide) {
        drawRect(colors[at], size = Size(size.width, strip))
    } else {
        val hero = plan.heroWidth.toPx()
        val ltr = layoutDirection == LayoutDirection.Ltr
        drawRect(colors[0], topLeft = Offset(if (ltr) 0f else size.width - hero, 0f), size = Size(hero, strip))
        drawRect(colors[at + 1], topLeft = Offset(if (ltr) hero else 0f, 0f), size = Size(size.width - hero, strip))
    }
}

/**
 * Status bar icons that read on the layer under them: beside each other, that is the end pane's,
 * where the battery and signal are. The theme's own icons come back as soon as the listener leaves,
 * and ours again on return, after the page before has put its own away.
 */
@Composable
private fun LibraryStatusBarIcons(motion: LayerMotion, colors: List<Color>, statusCenter: Int) {
    val palette by rememberUpdatedState(colors.drop(1 - motion.heroes))
    val darkIcons by remember(motion, statusCenter) { derivedStateOf { palette[motion.layerAt(statusCenter).coerceAtMost(palette.lastIndex)].luminance() > ICON_LUMINANCE } }
    val themeDarkIcons by rememberUpdatedState(!LocalEffectiveDarkTheme.current)
    val view = LocalView.current
    val window = (view.context as? Activity)?.window ?: return
    LifecycleResumeEffect(view, darkIcons, themeDarkIcons) {
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = darkIcons
        onPauseOrDispose { controller.isAppearanceLightStatusBars = themeDarkIcons }
    }
}

/** Keeps how far down the page the listener was when the window, or the page's height, changes. */
@Composable
private fun KeepPlaceAcrossWindows(scroll: ScrollState) {
    var place by rememberSaveable { mutableFloatStateOf(0f) }
    LaunchedEffect(scroll) {
        snapshotFlow { if (scroll.isScrollInProgress && scroll.maxValue in 1 until Int.MAX_VALUE) scroll.value / scroll.maxValue.toFloat() else null }
            .collect { moved -> if (moved != null) place = moved }
    }
    LaunchedEffect(scroll) {
        snapshotFlow { scroll.maxValue }.collect { max -> if (max in 1 until Int.MAX_VALUE) scroll.scrollTo((place * max).roundToInt()) }
    }
}

/** How far into this pane an upright hinge sits, from its start edge; null without one. */
@Composable
private fun hingeInPane(): Dp? {
    val window = LocalBoxloreWindowLayout.current
    val pane = LocalBoxlorePaneBounds.current
    val fold = window.folds.firstOrNull { it.orientation == BoxloreFoldOrientation.Vertical && (it.isSeparating || it.isOccluding) } ?: return null
    val left = pane?.left ?: 0f
    val right = pane?.right ?: window.widthDp
    val middle = (fold.bounds.left + fold.bounds.right) / 2f
    return (if (LocalLayoutDirection.current == LayoutDirection.Ltr) middle - left else right - middle).dp
}

private const val ICON_LUMINANCE = 0.4f

/** How much of its covers' height Subscriptions gives up on scroll, and how far each other layer closes in on the one before it. */
private const val HERO_SHRINK = 0.35f
private val LayerGap = 24.dp

/** Phones: room under the last layer for the floating bar and mini player. */
private val PhoneBottomPadding = 180.dp
