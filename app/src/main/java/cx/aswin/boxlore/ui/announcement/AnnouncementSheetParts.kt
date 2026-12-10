package cx.aswin.boxlore.ui.announcement

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import coil.compose.AsyncImage
import cx.aswin.boxlore.R
import cx.aswin.boxlore.core.designsystem.echo.EchoCharacter
import cx.aswin.boxlore.core.designsystem.echo.EchoFloorLine
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.designsystem.theme.LocalEffectiveDarkTheme
import cx.aswin.boxlore.updates.ReleaseNotesBlock
import cx.aswin.boxlore.updates.releaseNotesInline
import cx.aswin.boxlore.updates.releaseNotesTextStyle

internal const val ANNOUNCEMENT_HEADER_TAG = "announcement_header"
internal const val ANNOUNCEMENT_LABEL_TAG = "announcement_label"
internal const val ANNOUNCEMENT_ECHO_TAG = "announcement_echo"
internal const val ANNOUNCEMENT_IMAGE_TAG = "announcement_image"
internal const val ANNOUNCEMENT_STEPS_TAG = "announcement_steps"
internal const val ANNOUNCEMENT_CLOSE_TAG = "announcement_close"

/** Echo's part when it asks a question. */
internal const val ANNOUNCEMENT_ECHO_SEQUENCE = "survey-ask"

/**
 * The coloured header and the label sitting on its bottom edge. The label's lower half hangs below
 * the header, so this reports the header's height plus that half, whatever the text size.
 */
@Composable
internal fun AnnouncementHeader(parts: AnnouncementParts, metrics: AnnouncementHeaderMetrics, ringColor: Color) {
    val colors = announcementRoleColors(MaterialTheme.colorScheme, parts.kind.role)
    val shape = if (metrics.bottomCornersOnly) RoundedCornerShape(bottomStart = 44.dp, bottomEnd = 44.dp) else RoundedCornerShape(24.dp)
    Layout(
        content = {
            Box(Modifier.fillMaxWidth().height(metrics.height).clip(shape).background(colors.container).testTag(ANNOUNCEMENT_HEADER_TAG)) {
                HeaderArt(parts, metrics, colors)
            }
            parts.label?.let { AnnouncementLabel(it, parts.kind, colors, ringColor) }
        },
    ) { measurables, constraints ->
        val panel = measurables[0].measure(constraints)
        val label = measurables.getOrNull(1)?.measure(constraints.copy(minWidth = 0, minHeight = 0))
        val below = (label?.height ?: 0) / 2
        layout(panel.width, panel.height + below) {
            panel.place(0, 0)
            label?.place((panel.width - label.width) / 2, panel.height - label.height / 2)
        }
    }
}

/**
 * A message's picture in place of the header art, drawn whole and never cropped: a banner at its own
 * 16:9 ([announcementPictureSize]), a `cover` fitted inside a panel of the type's colour, which also
 * shows while the picture loads. Nothing is drawn over it; its label and close icon sit above it in
 * [AnnouncementPictureBar]. A picture that fails to load gives way to the header art.
 */
@Composable
internal fun AnnouncementPicture(parts: AnnouncementParts, windowHeight: Dp, modifier: Modifier = Modifier) {
    val url = parts.imageUrl ?: return
    val cover = parts.announcement.imageStyle == "cover"
    val colors = announcementRoleColors(MaterialTheme.colorScheme, parts.kind.role)
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        val size = announcementPictureSize(cover, maxWidth, windowHeight)
        Box(Modifier.size(size).clip(RoundedCornerShape(24.dp)).background(colors.container).testTag(ANNOUNCEMENT_HEADER_TAG)) {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(if (cover) 16.dp else 0.dp).testTag(ANNOUNCEMENT_IMAGE_TAG),
                onError = { parts.onImageError() },
            )
        }
    }
}

/** The row above a picture: the type's label at the start and the close icon at the end, clear of the picture. */
@Composable
internal fun AnnouncementPictureBar(parts: AnnouncementParts, dismiss: () -> Unit, containerColor: Color, modifier: Modifier = Modifier) {
    val colors = announcementRoleColors(MaterialTheme.colorScheme, parts.kind.role)
    Box(modifier.fillMaxWidth().padding(bottom = 8.dp).heightIn(min = 48.dp)) {
        parts.label?.let { AnnouncementLabelPill(it, parts.kind, colors, Modifier.align(Alignment.CenterStart).padding(end = 56.dp)) }
        AnnouncementCloseButton(dismiss, containerColor, Modifier.align(Alignment.CenterEnd))
    }
}

/** Echo for a question, else the type's shapes. */
@Composable
private fun BoxScope.HeaderArt(parts: AnnouncementParts, metrics: AnnouncementHeaderMetrics, colors: AnnouncementColors) {
    val faint = if (LocalEffectiveDarkTheme.current) 0.14f else 0.12f
    Box(Modifier.matchParentSize().padding(top = metrics.topInset)) {
        if (parts.kind == AnnouncementKind.QUESTION) {
            EchoArt(metrics, colors, faint)
        } else {
            ShapeArt(parts.kind, metrics, colors, faint)
        }
    }
}

/** Echo standing in the header with its feet on the label, a faint cookie behind it. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BoxScope.EchoArt(metrics: AnnouncementHeaderMetrics, colors: AnnouncementColors, faint: Float) {
    val s = metrics.scale
    val echo = 220.dp * s
    val artHeight = metrics.height - metrics.topInset
    Decoration(MaterialShapes.Cookie9Sided, 250.dp * s, lerp(colors.container, colors.accent, faint), Alignment.TopCenter, 0.dp, (-24).dp * s)
    Decoration(MaterialShapes.Sunny, 40.dp * s, lerp(colors.container, colors.accent, faint * 2), Alignment.TopStart, 30.dp * s, 26.dp * s)
    Decoration(MaterialShapes.Clover4Leaf, 30.dp * s, lerp(colors.container, colors.accent, faint * 2), Alignment.TopEnd, (-34).dp * s, 116.dp * s)
    EchoCharacter(
        sequence = ANNOUNCEMENT_ECHO_SEQUENCE,
        modifier = Modifier.align(Alignment.TopCenter)
            .offset(y = artHeight - LABEL_HALF_HEIGHT - echo * EchoFloorLine)
            .wrapContentSize(Alignment.TopCenter, unbounded = true)
            .requiredSize(echo)
            .testTag(ANNOUNCEMENT_ECHO_TAG),
    )
}

/** Two faint copies of the type's shape and one solid one holding its icon. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BoxScope.ShapeArt(kind: AnnouncementKind, metrics: AnnouncementHeaderMetrics, colors: AnnouncementColors, faint: Float) {
    val s = metrics.scale
    val polygon = announcementShape(kind)
    val decoration = lerp(colors.container, colors.accent, faint)
    Decoration(polygon, 200.dp * s, decoration, Alignment.TopStart, (-46).dp * s, (-56).dp * s)
    Decoration(polygon, 130.dp * s, decoration, Alignment.TopEnd, 24.dp * s, 54.dp * s)
    Box(
        Modifier.align(Alignment.Center).offset(y = (-4).dp * s).size(92.dp * s).background(colors.accent, polygon.toShape()),
        contentAlignment = Alignment.Center,
    ) {
        Icon(announcementIcon(kind), contentDescription = null, tint = colors.onAccent, modifier = Modifier.size(40.dp * s))
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BoxScope.Decoration(polygon: RoundedPolygon, size: Dp, color: Color, alignment: Alignment, x: Dp, y: Dp) {
    Box(
        Modifier.align(alignment).offset(x, y).wrapContentSize(alignment, unbounded = true).requiredSize(size).background(color, polygon.toShape()),
    )
}

/** The type's label on the header's edge, ringed in the surface behind it. */
@Composable
private fun AnnouncementLabel(text: String, kind: AnnouncementKind, colors: AnnouncementColors, ringColor: Color) {
    Box(Modifier.fillMaxWidth().padding(horizontal = 24.dp), contentAlignment = Alignment.Center) {
        AnnouncementLabelPill(text, kind, colors, Modifier.background(ringColor, CircleShape).padding(4.dp))
    }
}

/** The type's label: one line in a solid pill of the role colour. */
@Composable
private fun AnnouncementLabelPill(text: String, kind: AnnouncementKind, colors: AnnouncementColors, modifier: Modifier = Modifier) {
    Row(
        modifier.heightIn(min = 32.dp).background(colors.accent, CircleShape).padding(start = 11.dp, end = 14.dp)
            .testTag(ANNOUNCEMENT_LABEL_TAG),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(announcementIcon(kind), contentDescription = null, tint = colors.onAccent, modifier = Modifier.size(18.dp))
        Text(
            text,
            Modifier.weight(1f, fill = false),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = GoogleSansWeight.semiBold,
            color = colors.onAccent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * The title and body on one centre line; long bodies read start-aligned, list lines go in steps. They
 * sit closer to a header whose label hangs below its edge; a picture's label is in the row above it.
 */
@Composable
internal fun AnnouncementWords(parts: AnnouncementParts, modifier: Modifier = Modifier) {
    val labelBelowHeader = parts.label != null && parts.imageUrl == null
    Column(modifier.fillMaxWidth().padding(top = if (labelBelowHeader) 14.dp else 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            parts.announcement.title,
            Modifier.fillMaxWidth().padding(horizontal = 12.dp).semantics { heading() },
            style = MaterialTheme.typography.headlineMedium.copy(lineBreak = LineBreak.Heading),
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        parts.sections.forEach { section ->
            when (section) {
                is AnnouncementBodySection.Text -> AnnouncementBodyText(section.blocks, parts.longBody)
                is AnnouncementBodySection.Steps -> AnnouncementSteps(section.steps)
            }
        }
    }
}

@Composable
private fun AnnouncementBodyText(blocks: List<ReleaseNotesBlock>, long: Boolean) {
    val width = if (long) Modifier.fillMaxWidth().padding(horizontal = 16.dp) else Modifier.widthIn(max = 330.dp).padding(horizontal = 12.dp)
    Column(Modifier.padding(top = if (long) 12.dp else 8.dp).then(width), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        blocks.forEach { block -> AnnouncementBodyBlock(block, if (long) TextAlign.Start else TextAlign.Center) }
    }
}

@Composable
private fun AnnouncementBodyBlock(block: ReleaseNotesBlock, align: TextAlign) {
    val scheme = MaterialTheme.colorScheme
    val linkColor = if (block.callout) scheme.onPrimaryContainer else scheme.primary
    val text = remember(block.text, linkColor) { releaseNotesInline(block.text, SpanStyle(color = linkColor)) }
    when {
        block.callout -> Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = scheme.primaryContainer, contentColor = scheme.onPrimaryContainer) {
            Text(text, Modifier.padding(16.dp), style = MaterialTheme.typography.bodyLarge, textAlign = align)
        }
        block.heading > 0 -> Text(text, Modifier.fillMaxWidth(), style = releaseNotesTextStyle(block.heading), color = scheme.onSurface, textAlign = align)
        else -> Text(text, Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant, textAlign = align)
    }
}

/** Numbered lines in their own panel, numbers in the tip colours. */
@Composable
private fun AnnouncementSteps(steps: List<AnnouncementStep>) {
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier.padding(top = 20.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(scheme.surfaceContainer)
            .padding(horizontal = 18.dp, vertical = 16.dp).testTag(ANNOUNCEMENT_STEPS_TAG),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        steps.forEach { step ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                // Square, so the circle stays round when large text makes the number taller.
                Box(
                    Modifier.background(scheme.tertiaryContainer, CircleShape).square().defaultMinSize(26.dp, 26.dp).padding(horizontal = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(step.number, style = MaterialTheme.typography.labelMedium, fontWeight = GoogleSansWeight.bold, color = scheme.onTertiaryContainer)
                }
                val text = remember(step.text, scheme.primary) { releaseNotesInline(step.text, SpanStyle(color = scheme.primary)) }
                Text(text, Modifier.weight(1f).padding(top = 2.dp), style = MaterialTheme.typography.bodyLarge, color = scheme.onSurface)
            }
        }
    }
}

/** Lays its content out in the smallest square that holds it, centred. */
private fun Modifier.square(): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val side = maxOf(placeable.width, placeable.height)
    layout(side, side) { placeable.place((side - placeable.width) / 2, (side - placeable.height) / 2) }
}

/**
 * Full-width buttons, the main one first. With nothing to do, one button closes the message;
 * otherwise the actions come first and a text button closes it, in the type's words
 * ([announcementDismissLabel]). Release cards keep their update and GitHub buttons.
 */
@Composable
internal fun AnnouncementButtons(kind: AnnouncementKind, actions: List<AnnouncementAction>, dismiss: () -> Unit, act: (String) -> Unit, modifier: Modifier = Modifier) {
    val dismissLabel = stringResource(announcementDismissLabel(kind, hasActions = actions.isNotEmpty()))
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (actions.isEmpty()) {
            Button(onClick = dismiss, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text(dismissLabel) }
        } else {
            actions.forEach { item -> AnnouncementActionButton(item, Modifier.fillMaxWidth().heightIn(min = 56.dp), act) }
            TextButton(onClick = dismiss, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(dismissLabel) }
        }
    }
}

/**
 * The close icon every message keeps in its top end corner whatever the scroll: over the header art
 * ([ANNOUNCEMENT_CLOSE_INSET] in from its corner), or in the row above a picture so it never covers
 * it. It sits on a solid circle of the surface behind the message ([containerColor]) so it reads over
 * any header colour.
 */
@Composable
internal fun AnnouncementCloseButton(onClick: () -> Unit, containerColor: Color, modifier: Modifier = Modifier) {
    FilledIconButton(
        onClick = onClick,
        modifier = modifier.testTag(ANNOUNCEMENT_CLOSE_TAG),
        colors = IconButtonDefaults.filledIconButtonColors(containerColor = containerColor, contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
    ) {
        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.announcement_close))
    }
}

/** How far the close icon sits in from the header's top end corner. */
internal val ANNOUNCEMENT_CLOSE_INSET = 8.dp

/**
 * Material's handle, with its spoken "Drag handle" name and the sheet's swipe actions, drawn 32 by
 * 4 with 12dp above and below it before the header (Material's own handle keeps 22dp).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AnnouncementDragHandle() {
    BottomSheetDefaults.DragHandle(
        modifier = Modifier.layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            val trim = (DRAG_HANDLE_MATERIAL_GAP - DRAG_HANDLE_GAP).roundToPx()
            layout(placeable.width, placeable.height - 2 * trim) { placeable.place(0, -trim) }
        },
        width = 32.dp,
        height = 4.dp,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
    )
}

private val DRAG_HANDLE_GAP = 12.dp
private val DRAG_HANDLE_MATERIAL_GAP = 22.dp

private val LABEL_HALF_HEIGHT = 16.dp
