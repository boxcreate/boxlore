package cx.aswin.boxlore.feature.home.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.catalog.campaign.CampaignHeroPart
import cx.aswin.boxlore.core.designsystem.components.FeedMediaCardPresentation
import cx.aswin.boxlore.core.designsystem.components.FeedMediaCardSkeleton
import cx.aswin.boxlore.core.designsystem.components.FeedPosterSpacing
import cx.aswin.boxlore.core.designsystem.layout.BoxloreCardFamily
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.layout.boxloreCardWidth
import cx.aswin.boxlore.core.designsystem.theme.SkeletonBlock
import cx.aswin.boxlore.core.designsystem.theme.SkeletonTextLines
import cx.aswin.boxlore.core.designsystem.theme.m3Shimmer
import cx.aswin.boxlore.core.prefs.HeroCardStyle
import kotlin.math.roundToInt

/**
 * Skeletal Loader for Home Screen.
 * Uses Material 3 Shimmer effect (Gray Pulse) to indicate data loading.
 */
@Composable
fun HomeSkeleton(modifier: Modifier = Modifier) {
    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Adaptive(150.dp),
        contentPadding = PaddingValues(bottom = 24.dp, start = 16.dp, end = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(HomeFeedSpacing.GridGap),
        verticalItemSpacing = 16.dp,
        modifier = modifier.fillMaxSize(),
    ) {
        // 1. Hero Skeleton
        item(span = StaggeredGridItemSpan.FullLine) {
            HeroSkeleton()
        }

        // 2. On The Rise Skeleton
        item(span = StaggeredGridItemSpan.FullLine) {
            RisingSkeleton()
        }

        // 3. Grid Skeleton
        GridSkeletonItems()
    }
}

/**
 * Mirrors the real hero carousel ([ResponsiveHeroCarousel]): on phones and wider compact windows one
 * large card and the narrow peek beside it, at the carousel's own widths (see [heroSkeletonGeometry]);
 * on tablets and sideways phones a row of cards. The large card follows the chosen hero style
 * ([HeroSkeletonCard]), so content settles in place instead of replacing a different shape. With a
 * campaign slide at page [promoAt], that card is the slide's own skeleton with its [promoParts] ([PromoHeroSkeletonCard]).
 * Plain layouts only: nothing here subcomposes on a cold start.
 */
@Composable
fun HeroSkeleton(modifier: Modifier = Modifier, promoAt: Int? = null, promoParts: Set<CampaignHeroPart> = CampaignHeroPart.ALL) {
    val style = HeroCardStyle.sanitize(LocalHeroCardStyle.current)
    val card: @Composable (Int) -> Unit = { page -> if (page == promoAt) PromoHeroSkeletonCard(style, promoParts) else HeroSkeletonCard(style) }
    val window = LocalBoxloreWindowLayout.current
    if (style == HeroCardStyle.MARQUEE && !window.usesTabletLayout) {
        // One card across the whole width, as tall as Marquee's hero.
        Box(modifier.fillMaxWidth().height(marqueeHeroHeight()).testTag("home_hero_skeleton")) { card(0) }
        return
    }
    if (style == HeroCardStyle.LINEUP) {
        // One page across the row, as Lineup's pager shows.
        Box(modifier.fillMaxWidth().height(homeHeroHeight()).testTag("home_hero_skeleton")) { card(0) }
        return
    }
    if (heroRowMode(window) == HeroRowMode.Row) {
        // Tablets and sideways phones show a row of hero cards as wide as the loaded row draws them: material3's
        // uncontained carousel draws each card one gap wider than [heroTabletItemWidth] asks. Home already
        // swaps Marquee for Cover on tablets (see homeHeroStyle).
        Layout(
            content = { repeat(HeroSkeletonRowCards) { card(it) } },
            modifier = modifier.fillMaxWidth().height(homeHeroHeight()).clipToBounds().testTag("home_hero_skeleton"),
        ) { measurables, constraints ->
            val available = (constraints.maxWidth / density).dp - UncontainedEndPadding
            // A narrow pane's single card fills the row, which is as wide as material3 draws it.
            val card = minOf((heroTabletItemWidth(available, HeroPreferredCard, HeroGap) + HeroGap).roundToPx(), constraints.maxWidth)
            val step = card + HeroGap.roundToPx()
            val height = constraints.maxHeight
            val cards = measurables.map { it.measure(Constraints.fixed(card, height)) }
            layout(constraints.maxWidth, height) {
                cards.forEachIndexed { index, placeable -> if (index * step < constraints.maxWidth) placeable.placeRelative(index * step, 0) }
            }
        }
        return
    }
    Layout(
        content = {
            card(0)
            HeroSkeletonPeek(style, promo = promoAt == 1)
        },
        modifier = modifier.fillMaxWidth().height(homeHeroHeight()).testTag("home_hero_skeleton"),
    ) { measurables, constraints ->
        val geometry = heroSkeletonGeometry(constraints.maxWidth, density)
        val height = constraints.maxHeight
        val card = measurables[0].measure(Constraints.fixed(geometry.cardWidth, height))
        val peek = measurables[1].measure(Constraints.fixed(geometry.peekWidth, height))
        layout(constraints.maxWidth, height) {
            card.placeRelative(0, 0)
            peek.placeRelative(geometry.cardWidth + geometry.gap, 0)
        }
    }
}

/** Enough loading cards to fill the widest hero row. */
private const val HeroSkeletonRowCards = 6

internal data class HeroSkeletonGeometry(val cardWidth: Int, val peekWidth: Int, val gap: Int)

/** [heroCompactGeometry] in pixels: the carousel's card, gap and peek for a row [width] pixels wide. */
internal fun heroSkeletonGeometry(width: Int, density: Float): HeroSkeletonGeometry {
    fun px(value: androidx.compose.ui.unit.Dp) = (value.value * density).roundToInt()
    val gap = px(HeroGap)
    val peek = (width - gap - px(HeroPreferredCard)).coerceIn(px(HeroMinPeek), px(HeroMaxPeek))
    val card = (width - gap - peek).coerceAtLeast(0)
    return HeroSkeletonGeometry(cardWidth = card, peekWidth = (width - card - gap).coerceAtLeast(0), gap = gap)
}

@Composable
fun RisingSkeleton() {
    val baseColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    val highlightColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f)

    Column {
        // Header handled by real component now
        Spacer(modifier = Modifier.height(12.dp))

        // Rail
        LazyRow(
            contentPadding = PaddingValues(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(HomeFeedSpacing.RailItemGap),
        ) {
            items(4) {
                Box(
                    modifier =
                    Modifier
                        .fillParentMaxWidth(HomeFeedSpacing.RAIL_CARD_WIDTH_FRACTION)
                        .height(200.dp)
                        .clip(MaterialTheme.shapes.large)
                        .m3Shimmer(baseColor, highlightColor, shape = MaterialTheme.shapes.large),
                )
            }
        }
        Spacer(modifier = Modifier.height(32.dp))
    }
}

fun androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridScope.GridSkeletonItems() {
    items(6) {
        HomeMediaCardSkeleton()
    }
}

@Composable
fun GridSkeletonItem(modifier: Modifier = Modifier) {
    val baseColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    val highlightColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f)

    OutlinedCard(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column {
            // Image area skeleton matching aspect ratio 1f
            Box(
                modifier =
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 16.dp))
                    .m3Shimmer(baseColor, highlightColor, shape = RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 16.dp)),
            )

            // Text area skeleton matching title-only FeedMediaCard grid foot
            Column(
                modifier =
                Modifier
                    .height(FeedPosterSpacing.textFootHeight(3) + HomeFeedSpacing.CardTextPadding * 2)
                    .padding(HomeFeedSpacing.CardTextPadding),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                // Title line 1
                Box(
                    modifier =
                    Modifier
                        .fillMaxWidth(0.9f)
                        .height(14.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .m3Shimmer(baseColor, highlightColor, shape = RoundedCornerShape(4.dp)),
                )
                // Title line 2
                Box(
                    modifier =
                    Modifier
                        .fillMaxWidth(0.6f)
                        .height(14.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .m3Shimmer(baseColor, highlightColor, shape = RoundedCornerShape(4.dp)),
                )
            }
        }
    }
}

@Composable
fun YourShowsSkeleton(
    subscribedCount: Int = 0,
    modifier: Modifier = Modifier,
) {
    if (LocalBoxloreWindowLayout.current.usesTabletLayout) {
        TabletYourShowsSkeleton(subscribedCount, modifier)
        return
    }
    val baseColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    val highlightColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f)

    Column(modifier = modifier.boxloreCardWidth(BoxloreCardFamily.Utility).padding(bottom = 16.dp)) {
        YourShowsHeaderSkeleton(baseColor, highlightColor)

        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(30.dp)).background(homeMixModuleColor())) {
            YourShowsSelectorSkeletons(subscribedCount, baseColor, highlightColor)
            YourShowsDivider()
            Column(Modifier.padding(top = HomeMixLayout.TopPadding, bottom = HomeMixLayout.BottomPadding)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = HomeMixLayout.ContentInset).height(HomeMixLayout.HeaderHeight), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    SkeletonBlock(Modifier.width(132.dp).height(34.dp), baseColor = baseColor, highlightColor = highlightColor)
                    SkeletonBlock(Modifier.width(88.dp).height(HomeMixLayout.HeaderHeight), baseColor = baseColor, highlightColor = highlightColor)
                }
                Spacer(Modifier.height(HomeMixLayout.HeaderGap))
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val cardWidth = HomeMixLayout.railCardWidth(maxWidth)
                    // A plain row, clipped at the edge like the real rail, avoids a lazy layout on cold start.
                    Row(
                        Modifier.fillMaxWidth().clipToBounds().wrapContentWidth(Alignment.Start, unbounded = true)
                            .padding(horizontal = HomeMixLayout.ContentInset),
                        horizontalArrangement = Arrangement.spacedBy(HomeMixLayout.CardGap),
                    ) {
                        repeat(3) {
                            Box(
                                Modifier.width(cardWidth).height(homeMixCardHeight())
                                    .testTag("home_mix_skeleton_$it")
                                    .m3Shimmer(baseColor, highlightColor, shape = RoundedCornerShape(24.dp)),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** One loading rail occupies the same keyed section as its eventual editorial row. */
@Composable
fun EditorialRowSkeleton(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    isLast: Boolean = false,
    modifier: Modifier = Modifier,
    tone: HomeChildHeaderTone = HomeChildHeaderTone.PRIMARY,
) {
    Column(
        modifier = modifier.padding(bottom = if (isLast) 0.dp else HomeFeedSpacing.RelatedRailGap - HomeFeedSpacing.GridGap),
        verticalArrangement = Arrangement.spacedBy(HomeFeedSpacing.HeaderContentGap),
    ) {
        HomeChildSectionHeader(title = title, icon = icon, tone = tone)
        HomeDiscoveryRail { cardWidth ->
            items(4) {
                HomeMediaCardSkeleton(modifier = Modifier.width(cardWidth))
            }
        }
    }
}

@Composable
internal fun HomeMediaCardSkeleton(
    modifier: Modifier = Modifier,
    presentation: FeedMediaCardPresentation = FeedMediaCardPresentation.ExpressivePoster,
) {
    val baseColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    val highlightColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f)
    FeedMediaCardSkeleton(modifier = modifier, presentation = presentation) { placeholderModifier ->
        Box(placeholderModifier.m3Shimmer(baseColor, highlightColor))
    }
}

/** Your shows' heading while Home loads, in the loaded heading's row: icon, title line and browse button. */
@Composable
internal fun YourShowsHeaderSkeleton(baseColor: Color, highlightColor: Color) {
    YourShowsHeaderRow(
        modifier = Modifier.testTag("home_your_shows_header_skeleton"),
        lead = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SkeletonBlock(Modifier.size(24.dp), shape = RoundedCornerShape(6.dp), baseColor = baseColor, highlightColor = highlightColor)
                Spacer(Modifier.width(8.dp))
                SkeletonTextLines(yourShowsHeadingStyle(), lines = 1, modifier = Modifier.width(120.dp), widths = listOf(1f), baseColor = baseColor, highlightColor = highlightColor)
            }
        },
        action = { SkeletonBlock(Modifier.size(48.dp).testTag("home_your_shows_header_skeleton_action"), shape = CircleShape, baseColor = baseColor, highlightColor = highlightColor) },
    )
}

/**
 * The cover picker's placeholders, laid out as the loaded picker lays out its covers above the episodes:
 * five a row at the picker's tile width, or one row of full tiles for a few shows.
 */
@Composable
internal fun YourShowsSelectorSkeletons(subscribedCount: Int, baseColor: Color, highlightColor: Color) {
    val count = if (subscribedCount == 0) 10 else subscribedCount + if (subscribedCount > 1) 1 else 0
    BoxWithConstraints(
        Modifier.fillMaxWidth().padding(YourShowsLayout.Padding),
    ) {
        val tileWidth = ((maxWidth - YourShowsLayout.Gap * 4) / 5).coerceAtMost(YourShowsLayout.TileWidth)
        Column(verticalArrangement = Arrangement.spacedBy(YourShowsLayout.Gap)) {
            val rows = if (subscribedCount == 0 || subscribedCount > 4) 2 else 1
            repeat(rows) { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(YourShowsLayout.Gap)) {
                    repeat((count - row * 5).coerceIn(0, 5)) { column ->
                        Column(
                            modifier = Modifier.width(if (rows == 1) YourShowsLayout.TileWidth else tileWidth)
                                .height(if (rows == 1) YourShowsLayout.TileHeight else tileWidth)
                                .testTag("home_show_skeleton_${row}_$column").padding(YourShowsLayout.TilePadding),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Box(
                                Modifier.widthIn(max = YourShowsLayout.CoverSize).fillMaxWidth().aspectRatio(1f).m3Shimmer(baseColor, highlightColor, shape = RoundedCornerShape(15.dp))
                            )
                        }
                    }
                }
            }
        }
    }
}
