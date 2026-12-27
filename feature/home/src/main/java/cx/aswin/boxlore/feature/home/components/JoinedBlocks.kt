package cx.aswin.boxlore.feature.home.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RssFeed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import cx.aswin.boxlore.core.designsystem.theme.ExpressivePressFeedback
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.designsystem.theme.expressiveClickable
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.feature.home.R
import cx.aswin.boxlore.feature.home.logic.HomeMixMode
import kotlin.math.abs

/** What the open mix says ([subtitles], fullest wording first) and whether the other mix is offered beside it. */
internal data class JoinedMixUi(
    val mode: HomeMixMode,
    val subtitles: List<String>,
    val canOfferOffline: Boolean,
    /** Nothing is joined underneath, as in a caught-up Daily Mix, so the group is round at the bottom too. */
    val alone: Boolean = false,
)

/**
 * The top of the joined blocks: the open mix, the other one as a small block to switch to while there
 * are downloads, and Play. Daily always comes before Offline, so picking one slides their sizes over
 * and neither changes sides. Play keeps its word only while what the mix says still fits beside it.
 */
@Composable
internal fun JoinedMixHeader(ui: JoinedMixUi, onModeSelected: (HomeMixMode) -> Unit, onPlay: (() -> Unit)?, modifier: Modifier = Modifier) {
    val play = stringResource(R.string.home_mix_play)
    BoxWithConstraints(modifier.fillMaxWidth().height(homeMixHeaderHeight()).testTag("home_mix_header")) {
        val fit = rememberMixHeaderFit(ui, play.takeIf { onPlay != null }, maxWidth)
        val offline = animateFloatAsState(if (ui.mode == HomeMixMode.OFFLINE) 1f else 0f, YourShowsMotion.spatial(), label = "joined_mix_sides")
        val offered = if (ui.canOfferOffline) HomeMixMode.entries else listOf(ui.mode)
        Row(Modifier.fillMaxHeight(), horizontalArrangement = Arrangement.spacedBy(HomeMixLayout.BlockGap)) {
            offered.forEach { mode ->
                key(mode) {
                    val first = mode == offered.first()
                    val last = mode == offered.last() && onPlay == null
                    MixBlock(
                        mode = mode,
                        ui = ui,
                        open = { if (ui.canOfferOffline) openShare(mode, offline.value) else 1f },
                        widths = fit.blocks,
                        shape = joinedShape(topStart = first, topEnd = last, bottomStart = first && ui.alone, bottomEnd = last && ui.alone),
                        onOpen = { onModeSelected(mode) },
                    )
                }
            }
            if (onPlay != null) PlayBlock(play, fit.playLabelled, onPlay)
        }
    }
}

/** How open [mode]'s block is while Offline is [offline] open: the two always add up to one. */
private fun openShare(mode: HomeMixMode, offline: Float): Float = if (mode == HomeMixMode.OFFLINE) offline else 1f - offline

private data class MixHeaderFit(val blocks: MixBlockWidths, val playLabelled: Boolean)

/** How [maxWidth] is shared out, and whether [play] (null without a Play) has room for its word. */
@Composable
private fun rememberMixHeaderFit(ui: JoinedMixUi, play: String?, maxWidth: Dp): MixHeaderFit {
    val title = mixTitle(ui.mode)
    val titleStyle = joinedTitleStyle()
    val subtitle = ui.subtitles.firstOrNull().orEmpty()
    val metaStyle = joinedMetaStyle()
    val playStyle = playLabelStyle()
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val otherWidth = HomeMixLayout.OtherMixWidth * homeMixTextScale().coerceAtMost(OtherMixMaxScale)
    val (words, labelledPlay) = remember(title, titleStyle, subtitle, metaStyle, play, playStyle, density) {
        fun width(text: String, style: TextStyle) = with(density) { measurer.measure(text, style, maxLines = 1, softWrap = false).size.width.toDp() + 1.dp }
        maxOf(width(title, titleStyle), width(subtitle, metaStyle)) to width(play.orEmpty(), playStyle) + PlayLabelledRoom
    }
    val labelled = play != null && !ui.canOfferOffline && words + BlockStart + BlockEnd + HomeMixLayout.BlockGap + labelledPlay <= maxWidth
    val playWidth = if (play == null) 0.dp else (if (labelled) labelledPlay else PlayIconWidth) + HomeMixLayout.BlockGap
    val switchWidth = if (ui.canOfferOffline) otherWidth + HomeMixLayout.BlockGap else 0.dp
    return MixHeaderFit(MixBlockWidths(otherWidth, maxWidth - playWidth - switchWidth), labelled)
}

private data class MixBlockWidths(val other: Dp, val open: Dp)

/** One mix's block at any size between small (its icon and short name) and open (its name and what is in it). */
@Composable
private fun MixBlock(mode: HomeMixMode, ui: JoinedMixUi, open: () -> Float, widths: MixBlockWidths, shape: Shape, onOpen: () -> Unit) {
    val current = mode == ui.mode
    val title = mixTitle(mode)
    val small = MaterialTheme.colorScheme.surfaceContainerHighest
    val large = MaterialTheme.colorScheme.primaryContainer
    val latestOpen = rememberUpdatedState(open)
    val wordsOpen by remember { derivedStateOf { latestOpen.value() >= 0.5f } }
    Box(
        Modifier
            .layout { measurable, constraints ->
                val width = lerp(widths.other, widths.open, open()).roundToPx().coerceAtLeast(0)
                val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
                layout(width, placeable.height) { placeable.place(0, 0) }
            }
            .fillMaxHeight()
            .then(
                if (current) {
                    Modifier.clip(shape).semantics(mergeDescendants = true) { if (ui.canOfferOffline) selected = true }
                } else {
                    Modifier
                        .expressiveClickable(feedback = ExpressivePressFeedback.Control, shape = shape, onClick = onOpen)
                        .semantics {
                            role = Role.Button
                            contentDescription = title
                            selected = false
                        }
                },
            )
            .drawBehind { drawRect(lerp(small, large, open())) }
            .testTag(if (current) "home_mix_open" else "home_mix_switch"),
    ) {
        // Each wording keeps its own width while the block slides, so no line re-breaks on the way.
        Box(Modifier.fillMaxHeight().wrapContentWidth(Alignment.Start, unbounded = true).graphicsLayer { alpha = abs(open() * 2f - 1f) }) {
            if (wordsOpen) OpenMixWords(title, ui.subtitles, Modifier.width(widths.open)) else OtherMixWords(mode, Modifier.width(widths.other))
        }
    }
}

@Composable
private fun OpenMixWords(title: String, subtitles: List<String>, modifier: Modifier) {
    val color = MaterialTheme.colorScheme.onPrimaryContainer
    Column(modifier.fillMaxHeight().padding(start = BlockStart, end = BlockEnd), verticalArrangement = Arrangement.Center) {
        JoinedName(title, color, tag = "home_mix_title", large = JoinedTitleSize, small = JoinedTitleSize, lines = if (homeMixTextScale() >= VeryLargeText) 2 else 1)
        HeroFitLine(subtitles, joinedMetaStyle(), color, tag = "home_mix_subtitle")
    }
}

@Composable
private fun OtherMixWords(mode: HomeMixMode, modifier: Modifier) {
    val daily = mode == HomeMixMode.DAILY
    val color = MaterialTheme.colorScheme.onSurface
    // Large text grows the short name only as far as the small block has room for it.
    val size = (OtherMixLabelSize.value * homeMixTextScale()).coerceAtMost(OtherMixLabelMax.value).dp
    val fontSize = with(LocalDensity.current) { size.toSp() }
    val lineHeight = with(LocalDensity.current) { (size * 1.2f).toSp() }
    Column(
        modifier.fillMaxHeight().padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        Icon(if (daily) Icons.AutoMirrored.Rounded.QueueMusic else Icons.Rounded.Download, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
        Text(
            text = stringResource(if (daily) R.string.home_mix_daily_short else R.string.home_mix_offline_short),
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = GoogleSansWeight.semiBold, fontSize = fontSize, lineHeight = lineHeight, letterSpacing = 0.sp),
            color = color,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.testTag("home_mix_switch_label"),
        )
    }
}

@Composable
private fun PlayBlock(label: String, labelled: Boolean, onPlay: () -> Unit) {
    val shape = joinedShape(topEnd = true)
    val color = MaterialTheme.colorScheme.onPrimary
    Row(
        modifier = Modifier
            .fillMaxHeight()
            .then(if (labelled) Modifier else Modifier.width(PlayIconWidth))
            .expressiveClickable(feedback = ExpressivePressFeedback.Control, shape = shape, onClick = onPlay)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                if (!labelled) contentDescription = label
            }
            .background(MaterialTheme.colorScheme.primary)
            .testTag("home_mix_play")
            .padding(start = if (labelled) PlayStart else 0.dp, end = if (labelled) PlayEnd else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PlayIconGap, Alignment.CenterHorizontally),
    ) {
        Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = color, modifier = Modifier.size(if (labelled) PlayIcon else 26.dp))
        if (labelled) Text(label, style = playLabelStyle(), color = color, maxLines = 1, softWrap = false)
    }
}

/** What a picked show's block says under its name, if anything, and whether × is offered beside it. */
internal data class JoinedShowUi(
    val podcast: Podcast,
    /** False for a listener's only show, which stays picked. */
    val canClear: Boolean,
    val subtitle: String? = null,
    val subtitleTag: String = "",
)

/** The picked show in Daily Mix's place: its name opens the show, and × goes back to the mix. */
@Composable
internal fun JoinedShowHeader(ui: JoinedShowUi, onOpenShow: () -> Unit, onClear: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth().height(homeMixHeaderHeight()).testTag("home_selected_show_header"),
        horizontalArrangement = Arrangement.spacedBy(HomeMixLayout.BlockGap),
    ) {
        PickedShowBlock(ui, joinedShape(topStart = true, topEnd = !ui.canClear), onOpenShow)
        if (ui.canClear) {
            val clear = stringResource(R.string.home_shows_clear_filter)
            Box(
                Modifier
                    .width(HomeMixLayout.ClearWidth)
                    .fillMaxHeight()
                    .expressiveClickable(feedback = ExpressivePressFeedback.Control, shape = joinedShape(topEnd = true), onClick = onClear)
                    .semantics {
                        role = Role.Button
                        contentDescription = clear
                    }
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .testTag("home_selected_show_clear"),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.Close, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(22.dp)) }
        }
    }
}

@Composable
private fun RowScope.PickedShowBlock(ui: JoinedShowUi, shape: Shape, onOpenShow: () -> Unit) {
    val open = stringResource(R.string.home_shows_open_show)
    val color = MaterialTheme.colorScheme.onPrimaryContainer
    Row(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .expressiveClickable(feedback = ExpressivePressFeedback.Control, shape = shape, onClick = onOpenShow)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                onClick(label = open) {
                    onOpenShow()
                    true
                }
            }
            .background(MaterialTheme.colorScheme.primaryContainer)
            .testTag("home_selected_show_title")
            .padding(start = BlockStart, end = BlockEnd),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            // Very large text makes the block tall enough for a third line.
            val lines = if (homeMixTextScale() >= VeryLargeText) 3 else 2
            JoinedName(ui.podcast.title, color, tag = "home_selected_show_name", large = 22.sp, small = 18.sp, lines = if (ui.subtitle == null) lines else lines - 1)
            ui.subtitle?.let {
                Text(it, style = joinedMetaStyle(), color = color, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag(ui.subtitleTag))
            }
        }
        if (ui.podcast.isRss || ui.podcast.id.startsWith("rss:")) {
            Icon(Icons.Rounded.RssFeed, stringResource(R.string.home_rss_feed_source), tint = color, modifier = Modifier.size(16.dp))
        }
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = color, modifier = Modifier.size(24.dp))
    }
}

/** An episode's Play or Pause: a 40dp disc in a 48dp target, at its strongest while the episode plays. */
@Composable
internal fun JoinedPlayDisc(playing: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, ring: Color = Color.Transparent) {
    val description = stringResource(if (playing) R.string.home_hero_pause else R.string.home_hero_play)
    val container = if (playing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer
    Box(
        modifier
            .size(48.dp)
            .expressiveClickable(feedback = ExpressivePressFeedback.Control, shape = CircleShape, onClick = onClick)
            .semantics {
                role = Role.Button
                contentDescription = description
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(46.dp).background(ring, CircleShape), contentAlignment = Alignment.Center) {
            Box(Modifier.size(40.dp).background(container, CircleShape), contentAlignment = Alignment.Center) {
                Icon(
                    if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = if (playing) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

@Composable
private fun mixTitle(mode: HomeMixMode): String = stringResource(if (mode == HomeMixMode.DAILY) R.string.home_mix_daily_title else R.string.home_mix_offline_title)

@Composable
private fun joinedMetaStyle(): TextStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 18.sp, letterSpacing = 0.sp)

@Composable
private fun playLabelStyle(): TextStyle = MaterialTheme.typography.labelLarge.copy(fontWeight = GoogleSansWeight.semiBold, fontSize = 15.sp, lineHeight = 20.sp, letterSpacing = 0.sp)

/** Text this large doubles the header's height, so its names may take a line more. */
private const val VeryLargeText = 1.5f
private val BlockStart = 16.dp
private val BlockEnd = 12.dp
private val PlayStart = 18.dp
private val PlayEnd = 22.dp
private val PlayIcon = 22.dp
private val PlayIconGap = 7.dp
private val PlayIconWidth = 66.dp

/** What a labelled Play needs besides its word. */
private val PlayLabelledRoom = PlayStart + PlayIcon + PlayIconGap + PlayEnd
private val OtherMixLabelSize = 11.5.dp
private val OtherMixLabelMax = 13.dp
private const val OtherMixMaxScale = 1.12f
