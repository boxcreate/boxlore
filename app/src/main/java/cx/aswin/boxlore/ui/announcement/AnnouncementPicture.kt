package cx.aswin.boxlore.ui.announcement

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight

/**
 * A message's picture in place of the header art, drawn whole and never cropped: a banner at its own
 * 16:9 ([announcementPictureSize]), a `cover` fitted inside a panel of the type's colour, which also
 * shows while the picture loads, no taller than [maxHeight] ([announcementPictureRoom]). Nothing is
 * drawn over it; its label and close icon sit above it in [AnnouncementPictureBar]. A picture that
 * fails to load gives way to the header art.
 */
@Composable
internal fun AnnouncementPicture(parts: AnnouncementParts, maxHeight: Dp, modifier: Modifier = Modifier) {
    val url = parts.imageUrl ?: return
    val cover = parts.announcement.imageStyle == "cover"
    val colors = announcementRoleColors(MaterialTheme.colorScheme, parts.kind.role)
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        val size = announcementPictureSize(cover, maxWidth, maxHeight)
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

/**
 * The row above a picture, or above the words when a short panel has no room for the header art:
 * the type's label at the start and the close icon at the end, clear of what follows.
 */
@Composable
internal fun AnnouncementPictureBar(parts: AnnouncementParts, dismiss: () -> Unit, containerColor: Color, modifier: Modifier = Modifier) {
    val colors = announcementRoleColors(MaterialTheme.colorScheme, parts.kind.role)
    Box(modifier.fillMaxWidth().padding(bottom = 8.dp).heightIn(min = 48.dp)) {
        parts.label?.let { AnnouncementLabelPill(it, parts.kind, colors, Modifier.align(Alignment.CenterStart).padding(end = 56.dp)) }
        AnnouncementCloseButton(dismiss, containerColor, Modifier.align(Alignment.CenterEnd))
    }
}

/** The type's label: one line in a solid pill of the role colour. */
@Composable
internal fun AnnouncementLabelPill(text: String, kind: AnnouncementKind, colors: AnnouncementColors, modifier: Modifier = Modifier) {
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

/** A picture is at most this share of the window's height, so the title still shows below it. */
internal const val ANNOUNCEMENT_PICTURE_MAX_WINDOW_SHARE = 0.4f

/** The shortest a picture is drawn, however little room its panel has. */
internal val ANNOUNCEMENT_PICTURE_MIN_HEIGHT = 72.dp

/** The height of the panel a `cover` picture sits in, at most. */
internal val ANNOUNCEMENT_COVER_PANEL_HEIGHT = 220.dp

/**
 * How big a picture is drawn in [width]: a banner at 16:9, the whole width while that keeps it within
 * [maxHeight], else narrower at the same 16:9. A [cover] keeps the whole width for its panel, as
 * tall as [ANNOUNCEMENT_COVER_PANEL_HEIGHT] and [maxHeight] allow.
 */
internal fun announcementPictureSize(cover: Boolean, width: Dp, maxHeight: Dp): DpSize {
    if (cover) return DpSize(width, minOf(ANNOUNCEMENT_COVER_PANEL_HEIGHT, maxHeight))
    val height = width * 9f / 16f
    return if (height <= maxHeight) DpSize(width, height) else DpSize(maxHeight * 16f / 9f, maxHeight)
}
