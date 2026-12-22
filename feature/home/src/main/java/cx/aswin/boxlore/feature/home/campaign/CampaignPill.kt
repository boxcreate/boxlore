package cx.aswin.boxlore.feature.home.campaign

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.theme.ExpressiveMotion
import cx.aswin.boxlore.core.designsystem.theme.LocalEffectiveDarkTheme
import cx.aswin.boxlore.core.designsystem.theme.expressiveClickable
import cx.aswin.boxlore.feature.home.R
import cx.aswin.boxlore.feature.home.components.AnimatedStill
import cx.aswin.boxlore.feature.home.components.PromoMotionCue
import cx.aswin.boxlore.feature.home.components.onScreenChanged
import kotlinx.coroutines.flow.first

/** Test tags of the Home pill's parts. */
object PillTags {
    const val PILL = "home_campaign_pill"
    const val ART = "home_campaign_pill_art"
    const val ANIMATION = "home_campaign_pill_animation"
    const val THUMBNAIL = "home_campaign_pill_thumbnail"
    const val TITLE = "home_campaign_pill_title"
    const val ROW = "home_campaign_pill_row"
}

/**
 * Home's pill slot: [pills] ([HomePillRow]) [top] below what is above them (negative to draw into that
 * element's own empty room under it), growing in when they appear at a boundary and shrinking away after
 * the last ×. Pills already there when the slot is first drawn (coming back to Home, a resize, a fold)
 * just show, with no entrance, and the row keeps its place through a resize or fold.
 */
@Composable
internal fun HomePillSlot(pills: List<HomePill>, modifier: Modifier = Modifier, top: Dp = PillGap) {
    var last by remember { mutableStateOf(pills) }
    if (pills.isNotEmpty()) last = pills
    var pages by remember { mutableIntStateOf(last.size) }
    val row = rememberPagerState { pages }
    AnimatedVisibility(
        visible = pills.isNotEmpty(),
        modifier = modifier.then(if (top < 0.dp) Modifier.pullUp(-top) else Modifier),
        enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(ExpressiveMotion.FormalSpring),
        exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(ExpressiveMotion.FormalSpring),
    ) {
        if (last.isNotEmpty()) Box(Modifier.padding(top = top.coerceAtLeast(0.dp))) { HomePillRow(last, row, onPages = { pages = it }) }
    }
}

/** Lays this element out [by] higher, taking that much less room below what is above it. */
private fun Modifier.pullUp(by: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val shift = by.roundToPx()
    layout(placeable.width, (placeable.height - shift).coerceAtLeast(0)) { placeable.place(0, -shift) }
}

/**
 * The Home pill: a 72dp bar with fully round ends that opens the campaign's page, in the payload's
 * layout fitted to the slot ([CampaignPillFit]), with its × at the end. ART and ART_TEXT sit on the
 * campaign's edge colour, with a 1dp outline where that colour is close to the page's; COMPACT uses
 * the theme's surfaces. Its animation plays once per campaign version in this run (an endless one, as
 * long as it is there), while it is on screen, [inFront] of its row, with Home resumed and motion
 * allowed, then rests on its still. A window where the art can't fit and there is no compact fallback
 * shows no pill.
 */
@Composable
internal fun CampaignPill(pill: HomePill, modifier: Modifier = Modifier, inFront: () -> Boolean = { true }) {
    val model = pill.pill
    val content = remember(model, pill.art) { pill.content() }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val geometry = remember(maxWidth, content) { CampaignPillFit.layout(maxWidth.value, content) }
        if (geometry.look == PillLook.NONE) return@BoxWithConstraints
        var onScreen by remember { mutableStateOf(false) }
        val front by rememberUpdatedState(inFront)
        ReportPillShown(pill) { onScreen && front() }
        val cue = remember(pill) { PromoMotionCue(pill.plays, onScreen = { onScreen && front() }, settled = { true }) }
        val dark = LocalEffectiveDarkTheme.current
        val compact = geometry.look == PillLook.COMPACT
        val colors = pillColors(pill, compact, dark)
        val open = stringResource(R.string.home_campaign_open)
        Box(
            Modifier.fillMaxWidth().then(if (compact) Modifier.heightIn(min = PillHeight) else Modifier.height(PillHeight))
                .onScreenChanged { onScreen = it }
                .testTag(PillTags.PILL),
        ) {
            // COMPACT's words set its height, so large text grows the pill; ART and ART_TEXT stay 72dp.
            Box(
                Modifier.then(if (compact) Modifier.fillMaxWidth() else Modifier.matchParentSize()).clip(PillShape).background(colors.background)
                    .then(if (colors.outlined) Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, PillShape) else Modifier)
                    .clearAndSetSemantics {
                        role = Role.Button
                        contentDescription = model.label
                        onClick(label = model.actionLabel ?: open) {
                            pill.onOpen()
                            true
                        }
                    }
                    .expressiveClickable(shape = PillShape, onClick = pill.onOpen),
            ) {
                // A new fit (a resize, fold or rotation) draws afresh: a play under way ends on its still.
                key(geometry) {
                    when (geometry.look) {
                        PillLook.ART -> PillArt(pill, geometry, cue, dark)
                        PillLook.ART_TEXT -> PillArtText(pill, geometry, cue, dark, colors.edge ?: 0)
                        else -> PillCompact(pill, cue, dark)
                    }
                }
            }
            // The art's pixels never mirror, so ART and ART_TEXT keep the × on the art's right in right-to-left
            // too, clear of the words drawn in it; COMPACT mirrors as a whole.
            val closePlace = if (compact) Modifier.align(Alignment.CenterEnd).padding(end = CloseEndPadding) else Modifier.align(AbsoluteAlignment.CenterRight).absolutePadding(right = CloseEndPadding)
            CampaignPillCloseButton(
                label = stringResource(R.string.home_campaign_close_hide, model.label),
                tint = colors.close,
                onClick = pill.onClose,
                modifier = closePlace.testTag(CampaignCloseTags.PILL),
            )
        }
    }
}

/** What [CampaignPillFit] needs to know about this pill. */
internal fun HomePill.content() =
    PillContent(pill.layout, pill.aspectRatio, pill.safeStart, pill.safeEnd, hasTitle = !pill.title.isNullOrBlank(), hasThumbnail = art.thumbnail != null)

/** What a pill is drawn on: its art's [edge] colour (null for COMPACT, which uses the theme's), and the × that reads on it. */
private class PillColors(val edge: Int?, val background: Color, val close: Color, val outlined: Boolean)

@Composable
private fun pillColors(pill: HomePill, compact: Boolean, dark: Boolean): PillColors {
    val scheme = MaterialTheme.colorScheme
    val model = pill.pill
    val edge = PillContrast.edgeColor(model.edgeColor, model.edgeColorDark, dark, hasDarkArt = pill.art.art?.dark != null)?.takeUnless { compact }
        ?: return PillColors(null, scheme.surfaceContainerHigh, scheme.onSurface, outlined = false)
    return PillColors(
        edge,
        background = Color(edge or OPAQUE),
        close = Color(PillContrast.textColor(edge, model.textColor) or OPAQUE),
        outlined = PillContrast.needsEdgeStroke(edge, scheme.background.toArgb() and RGB),
    )
}

/** ART: the art fitted around its words' safe area, on the edge colour. */
@Composable
private fun PillArt(pill: HomePill, geometry: PillGeometry, cue: PromoMotionCue, dark: Boolean) {
    val image = pill.art.art?.forTheme(dark) ?: return
    PillImageBox(image, pill.pill.loops, cue, ContentScale.FillBounds, Modifier.pillBox(requireNotNull(geometry.art)))
}

/**
 * ART_TEXT: the art pinned to the end under the ×, the title and subtitle on a local scrim of the edge
 * colour that fades out over the art, in the payload's text colour when it reads, else white or black.
 */
@Composable
private fun PillArtText(pill: HomePill, geometry: PillGeometry, cue: PromoMotionCue, dark: Boolean, edge: Int) {
    val model = pill.pill
    pill.art.art?.forTheme(dark)?.let { image -> PillImageBox(image, model.loops, cue, ContentScale.FillBounds, Modifier.pillBox(requireNotNull(geometry.art))) }
    val scrimEnd = requireNotNull(geometry.scrimEnd)
    val edgeColor = Color(edge or OPAQUE)
    val solidShare = scrimEnd / (scrimEnd + ScrimFade)
    val stops = arrayOf(0f to edgeColor, solidShare to edgeColor, 1f to Color.Transparent)
    Box(Modifier.pillBox(PillBox(0f, 0f, scrimEnd + ScrimFade, CampaignPillFit.HEIGHT)).background(Brush.horizontalGradient(*stops)))
    val textColor = Color(PillContrast.textColor(edge, model.textColor) or OPAQUE)
    PillWords(model.title.orEmpty(), model.subtitle, textColor, textColor, maxTitleLines = 1, Modifier.pillBox(requireNotNull(geometry.text)))
}

/** COMPACT: a 56dp round thumbnail and the words on the theme's surface; only it may grow with large text. */
@Composable
private fun PillCompact(pill: HomePill, cue: PromoMotionCue, dark: Boolean) {
    val fontScale = LocalDensity.current.fontScale
    Row(
        Modifier.fillMaxWidth().heightIn(min = PillHeight).padding(start = ThumbnailInset, end = CampaignPillFit.CLOSE_LANE.dp, top = ThumbnailInset, bottom = ThumbnailInset),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ThumbnailGap),
    ) {
        pill.art.thumbnail?.forTheme(dark)?.let { image ->
            PillImageBox(image, pill.pill.loops, cue, ContentScale.Crop, Modifier.size(ThumbnailSize).clip(CircleShape), tags = PillTags.THUMBNAIL to PillTags.ANIMATION)
        }
        PillWords(
            title = pill.pill.title.orEmpty(),
            subtitle = pill.pill.subtitle.takeIf { fontScale <= DROP_SUBTITLE_ABOVE },
            titleColor = MaterialTheme.colorScheme.onSurface,
            subtitleColor = MaterialTheme.colorScheme.onSurfaceVariant,
            maxTitleLines = if (fontScale > WRAP_TITLE_ABOVE) 2 else 1,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
@Suppress("LongParameterList")
private fun PillWords(title: String, subtitle: String?, titleColor: Color, subtitleColor: Color, maxTitleLines: Int, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.Center) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = titleColor, maxLines = maxTitleLines, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag(PillTags.TITLE))
        subtitle?.takeIf { it.isNotBlank() }?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = subtitleColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A still with its animation over it when it has one ([AnimatedStill]), the still alone otherwise. */
@Composable
@Suppress("LongParameterList")
private fun PillImageBox(
    image: PillImage,
    loops: Int,
    cue: PromoMotionCue,
    scale: ContentScale,
    modifier: Modifier,
    tags: Pair<String, String> = PillTags.ART to PillTags.ANIMATION,
) {
    val motion = image.motion
    if (motion != null) {
        AnimatedStill(image.still, motion, loops, cue, Alignment.Center, scale, tags, modifier)
    } else {
        Image(image.still, contentDescription = null, contentScale = scale, modifier = modifier.testTag(tags.first))
    }
}

/** Sends [HomePill.onShown] once it is on screen ([onScreen]) in front of the listener ([rememberHomeShowing]); the app counts it once per campaign. */
@Composable
private fun ReportPillShown(pill: HomePill, onScreen: () -> Boolean) {
    val showing = rememberHomeShowing(onScreen)
    LaunchedEffect(pill.key, showing) {
        showing.first { it }
        pill.onShown()
    }
}

/**
 * Measures this element at [box]'s size and places it [box]'s x from the left edge, in right-to-left
 * too: the art's pixels don't mirror, so its words, the scrim and the × keep the art's own sides.
 */
private fun Modifier.pillBox(box: PillBox): Modifier = layout { measurable, constraints ->
    val width = box.width.dp.roundToPx().coerceAtLeast(0)
    val height = box.height.dp.roundToPx().coerceAtLeast(0)
    val placeable = measurable.measure(Constraints.fixed(width, height))
    layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(box.x.dp.roundToPx(), box.y.dp.roundToPx()) }
}

private const val OPAQUE = -0x1000000
private const val RGB = 0xFFFFFF
private const val WRAP_TITLE_ABOVE = 1.3f
private const val DROP_SUBTITLE_ABOVE = 1.5f

internal val PillHeight = CampaignPillFit.HEIGHT.dp
private val PillShape = RoundedCornerShape(percent = 50)

/** The gap between Your shows (or the import banner) and the pill. */
internal val PillGap = 16.dp
private const val ScrimFade = 40f
private val ThumbnailInset = 8.dp
private val ThumbnailSize = 56.dp
private val ThumbnailGap = 12.dp

/** The × target's end sits this far in, so its mark is centred 36dp from the pill's end. */
private val CloseEndPadding = (CampaignPillFit.CLOSE_CENTRE - CloseTarget.value / 2).dp
