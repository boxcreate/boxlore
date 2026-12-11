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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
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
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import cx.aswin.boxlore.core.designsystem.theme.ExpressiveMotion
import cx.aswin.boxlore.core.designsystem.theme.LocalEffectiveDarkTheme
import cx.aswin.boxlore.core.designsystem.theme.expressiveClickable
import cx.aswin.boxlore.feature.home.R
import cx.aswin.boxlore.feature.home.components.AnimatedStill
import cx.aswin.boxlore.feature.home.components.PromoMotionCue
import cx.aswin.boxlore.feature.home.components.onScreenChanged
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first

/** Test tags of the Home pill's parts. */
object PillTags {
    const val PILL = "home_campaign_pill"
    const val ART = "home_campaign_pill_art"
    const val ANIMATION = "home_campaign_pill_animation"
    const val THUMBNAIL = "home_campaign_pill_thumbnail"
    const val TITLE = "home_campaign_pill_title"
}

/**
 * Home's pill slot: [pill] [top] below what is above it (negative to draw into that element's own
 * empty room under it), growing in when it appears at a boundary and shrinking away after its ×. A
 * pill already there when the slot is first drawn (coming back to Home, a resize, a fold) just shows,
 * with no entrance.
 */
@Composable
internal fun HomePillSlot(pill: HomePill?, modifier: Modifier = Modifier, top: Dp = PillGap) {
    var last by remember { mutableStateOf(pill) }
    if (pill != null) last = pill
    AnimatedVisibility(
        visible = pill != null,
        modifier = modifier.then(if (top < 0.dp) Modifier.pullUp(-top) else Modifier),
        enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(ExpressiveMotion.FormalSpring),
        exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(ExpressiveMotion.FormalSpring),
    ) {
        last?.let { CampaignPill(it, Modifier.padding(top = top.coerceAtLeast(0.dp))) }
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
 * the theme's surfaces. Its animation plays once per campaign version in this run, while it is on
 * screen with Home resumed and motion is allowed, then rests on its still. A window where the art
 * can't fit and there is no compact fallback shows no pill.
 */
@Composable
internal fun CampaignPill(pill: HomePill, modifier: Modifier = Modifier) {
    val model = pill.pill
    val content = remember(model, pill.art) {
        PillContent(model.layout, model.aspectRatio, model.safeStart, model.safeEnd, hasTitle = !model.title.isNullOrBlank(), hasThumbnail = pill.art.thumbnail != null)
    }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val geometry = remember(maxWidth, content) { CampaignPillFit.layout(maxWidth.value, content) }
        if (geometry.look == PillLook.NONE) return@BoxWithConstraints
        var onScreen by remember { mutableStateOf(false) }
        ReportPillShown(pill) { onScreen }
        val cue = remember(pill) { PromoMotionCue(pill.plays, onScreen = { onScreen }, settled = { true }) }
        val dark = LocalEffectiveDarkTheme.current
        val compact = geometry.look == PillLook.COMPACT
        val edge = (if (dark) model.edgeColorDark ?: model.edgeColor else model.edgeColor)?.takeUnless { compact }
        val background = edge?.let { Color(it or OPAQUE) } ?: MaterialTheme.colorScheme.surfaceContainerHigh
        val page = MaterialTheme.colorScheme.background.toArgb() and RGB
        val stroke = edge != null && PillContrast.needsEdgeStroke(edge, page)
        val open = stringResource(R.string.home_campaign_open)
        Box(
            Modifier.fillMaxWidth().then(if (compact) Modifier.heightIn(min = PillHeight) else Modifier.height(PillHeight))
                .onScreenChanged { onScreen = it }
                .testTag(PillTags.PILL),
        ) {
            Box(
                Modifier.matchParentSize().clip(PillShape).background(background)
                    .then(if (stroke) Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, PillShape) else Modifier)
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
                        PillLook.ART_TEXT -> PillArtText(pill, geometry, cue, dark, edge ?: 0)
                        else -> PillCompact(pill, cue, dark)
                    }
                }
            }
            CampaignCloseButton(
                label = stringResource(R.string.home_campaign_close_hide, model.label),
                onClick = pill.onClose,
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = CloseEndPadding).testTag(CampaignCloseTags.PILL),
            )
        }
    }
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
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val stops = if (rtl) {
        arrayOf(0f to Color.Transparent, (1f - solidShare) to edgeColor, 1f to edgeColor)
    } else {
        arrayOf(0f to edgeColor, solidShare to edgeColor, 1f to Color.Transparent)
    }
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
    Column(modifier.fillMaxHeight(), verticalArrangement = Arrangement.Center) {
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
    val animation = image.animation
    if (animation != null) {
        AnimatedStill(image.still, animation, loops, cue, Alignment.Center, scale, tags, modifier)
    } else {
        Image(image.still, contentDescription = null, contentScale = scale, modifier = modifier.testTag(tags.first))
    }
}

/** Sends [HomePill.onShown] once it is on screen ([onScreen]) with Home resumed; the app counts it once per campaign. */
@Composable
private fun ReportPillShown(pill: HomePill, onScreen: () -> Boolean) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val visible by rememberUpdatedState(onScreen)
    LaunchedEffect(pill.key, lifecycle) {
        combine(lifecycle.currentStateFlow, androidx.compose.runtime.snapshotFlow { visible() }) { state, shown -> shown && state.isAtLeast(Lifecycle.State.RESUMED) }
            .first { it }
        pill.onShown()
    }
}

/** Measures this element at [box]'s size and places it at [box]'s start offset, mirrored for right-to-left. */
private fun Modifier.pillBox(box: PillBox): Modifier = layout { measurable, constraints ->
    val width = box.width.dp.roundToPx().coerceAtLeast(0)
    val height = box.height.dp.roundToPx().coerceAtLeast(0)
    val placeable = measurable.measure(Constraints.fixed(width, height))
    layout(constraints.maxWidth, constraints.maxHeight) { placeable.placeRelative(box.x.dp.roundToPx(), box.y.dp.roundToPx()) }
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

/** The × target's end sits this far in, so its 32dp circle is centred 36dp from the pill's end. */
private val CloseEndPadding = (CampaignPillFit.CLOSE_CENTRE - CloseTarget.value / 2).dp
