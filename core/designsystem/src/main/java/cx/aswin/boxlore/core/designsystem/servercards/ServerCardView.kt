package cx.aswin.boxlore.core.designsystem.servercards

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import cx.aswin.boxlore.core.designsystem.R
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.model.ServerCard
import cx.aswin.boxlore.core.model.ServerCardColor
import cx.aswin.boxlore.core.model.ServerCardImage

/** Test tags of a card's parts. */
object ServerCardTags {
    const val CARD = "server_card"
    const val PICTURE = "server_card_picture"
    const val CLOSE = "server_card_close"
}

/**
 * One server card: a solid Material 3 surface in its colour role, in the message sheet's shape and
 * spacing. The picture comes first, whole at its own ratio and never cropped (no taller than
 * [SERVER_CARD_PICTURE_WINDOW_SHARE] of the window, narrower instead); then the title, the body and up
 * to two buttons, the main one filled tonal and the second a text button. The × sits in the top end
 * corner on a solid circle of the card's colour, so it reads over a picture. [calm] (the player)
 * draws on the neutral surface; without [picture] the card leaves its picture out. A picture that won't load leaves the words alone.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ServerCardView(card: ServerCard, calm: Boolean, onButton: (Int) -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier, picture: Boolean = !calm) {
    val colors = serverCardColors(MaterialTheme.colorScheme, if (calm) ServerCardColor.SURFACE else card.color)
    var pictureFailed by remember(card.image) { mutableStateOf(false) }
    val shownPicture = card.image?.takeUnless { !picture || pictureFailed }
    Surface(
        modifier = modifier.fillMaxWidth().testTag(ServerCardTags.CARD),
        shape = RoundedCornerShape(SERVER_CARD_CORNER),
        color = colors.container,
        contentColor = colors.content,
    ) {
        Box {
            Column(Modifier.fillMaxWidth().padding(SERVER_CARD_EDGE)) {
                shownPicture?.let { ServerCardPicture(it, colors, onError = { pictureFailed = true }, Modifier.padding(bottom = 14.dp)) }
                // Clear of the × when the words start the card.
                val besideClose = if (card.dismissible && shownPicture == null) Modifier.padding(end = CLOSE_ROOM) else Modifier
                Column(besideClose.semantics(mergeDescendants = true) {}) {
                    Text(
                        card.title,
                        Modifier.semantics { heading() },
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = GoogleSansWeight.bold, lineBreak = LineBreak.Heading),
                    )
                    card.body?.let { body ->
                        Text(body, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = colors.content.copy(alpha = BODY_ALPHA))
                    }
                }
                if (card.buttons.isNotEmpty()) {
                    FlowRow(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        card.buttons.forEachIndexed { index, button ->
                            if (index == 0) {
                                FilledTonalButton(
                                    onClick = { onButton(index) },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                    colors = ButtonDefaults.filledTonalButtonColors(containerColor = colors.action, contentColor = colors.onAction),
                                ) { Text(button.label) }
                            } else {
                                TextButton(onClick = { onButton(index) }, modifier = Modifier.heightIn(min = 48.dp), colors = ButtonDefaults.textButtonColors(contentColor = colors.text)) {
                                    Text(button.label)
                                }
                            }
                        }
                    }
                }
            }
            if (card.dismissible) {
                FilledIconButton(
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).testTag(ServerCardTags.CLOSE),
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = colors.container, contentColor = colors.content.copy(alpha = BODY_ALPHA)),
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.server_card_hide), modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

/** The picture, whole: as wide as the card at its ratio, or narrower and centred when that would be too tall. */
@Composable
private fun ServerCardPicture(image: ServerCardImage, colors: ServerCardColors, onError: () -> Unit, modifier: Modifier = Modifier) {
    val window = LocalBoxloreWindowLayout.current
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        val tallest = if (window.isSpecified) (window.heightDp * SERVER_CARD_PICTURE_WINDOW_SHARE).dp else Dp.Infinity
        val size = serverCardPictureSize(maxWidth, tallest, image.aspectRatio)
        Box(Modifier.size(size.first, size.second).clip(RoundedCornerShape(SERVER_CARD_PICTURE_CORNER)).background(colors.placeholder).testTag(ServerCardTags.PICTURE)) {
            AsyncImage(model = image.url, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize(), onError = { onError() })
        }
    }
}

/**
 * The picture's width and height inside [maxWidth] at [aspectRatio] (width over height): full width,
 * unless that is taller than [maxHeight], when it keeps the ratio at that height. Never cropped.
 */
internal fun serverCardPictureSize(maxWidth: Dp, maxHeight: Dp, aspectRatio: Float): Pair<Dp, Dp> {
    val height = maxWidth / aspectRatio
    return if (height <= maxHeight) maxWidth to height else maxHeight * aspectRatio to maxHeight
}

/** A card's colours: its container and words, the main button's, the text button's and the picture's placeholder. */
internal data class ServerCardColors(
    val container: Color,
    val content: Color,
    val action: Color,
    val onAction: Color,
    val text: Color,
    val placeholder: Color,
)

/** The colours of [role] in [scheme]: the role's container, its accent on the main button; surface uses the defaults. */
internal fun serverCardColors(scheme: ColorScheme, role: ServerCardColor): ServerCardColors = when (role) {
    ServerCardColor.PRIMARY -> ServerCardColors(scheme.primaryContainer, scheme.onPrimaryContainer, scheme.primary, scheme.onPrimary, scheme.onPrimaryContainer, scheme.surfaceContainerHighest)
    ServerCardColor.SECONDARY -> ServerCardColors(scheme.secondaryContainer, scheme.onSecondaryContainer, scheme.secondary, scheme.onSecondary, scheme.onSecondaryContainer, scheme.surfaceContainerHighest)
    ServerCardColor.TERTIARY -> ServerCardColors(scheme.tertiaryContainer, scheme.onTertiaryContainer, scheme.tertiary, scheme.onTertiary, scheme.onTertiaryContainer, scheme.surfaceContainerHighest)
    ServerCardColor.SURFACE -> ServerCardColors(scheme.surfaceContainerHigh, scheme.onSurface, scheme.secondaryContainer, scheme.onSecondaryContainer, scheme.primary, scheme.surfaceContainerHighest)
}

/** At most this share of the window's height goes to a picture. */
internal const val SERVER_CARD_PICTURE_WINDOW_SHARE = 0.4f

private val SERVER_CARD_CORNER = 24.dp
private val SERVER_CARD_PICTURE_CORNER = 16.dp
private val SERVER_CARD_EDGE = 16.dp

/** The room the words leave for the × beside them. */
private val CLOSE_ROOM = 36.dp
private const val BODY_ALPHA = 0.8f
