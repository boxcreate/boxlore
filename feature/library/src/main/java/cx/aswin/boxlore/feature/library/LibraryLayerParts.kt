package cx.aswin.boxlore.feature.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cx.aswin.boxlore.core.designsystem.components.WordSafeAutoSize
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.designsystem.theme.LocalEffectiveDarkTheme
import cx.aswin.boxlore.core.designsystem.theme.expressiveClickable
import cx.aswin.boxlore.feature.library.logic.LibraryHubShow

/** One section of the hub: its name, up to three [covers] (null while they load) and its colours. Subscriptions' covers come from its shows ([LibraryHeroFan]). */
@Immutable
internal data class LibraryLayer(
    val key: String,
    val title: String,
    val covers: List<String>?,
    val icon: ImageVector,
    val color: Color,
    val contentColor: Color,
    val onClick: () -> Unit,
)

/** Up to three different covers, the newest first: several episodes of one show share a cover. */
internal fun libraryCovers(urls: Sequence<String?>): List<String> = urls.mapNotNull { it?.takeIf(String::isNotBlank) }.distinct().take(LIBRARY_LAYER_COVERS).toList()

/**
 * A section's layer: its name at the start, a fan of covers at the end, all one button. Its colour
 * reaches under the rounded top of the layer after it. [padding] is for system bars and chrome.
 */
@Composable
internal fun LibraryLayerRow(layer: LibraryLayer, shape: Shape, plan: LibraryLayersPlan, reveal: LibrarySectionReveal, padding: PaddingValues, contentModifier: Modifier = Modifier) {
    // At the largest text one cover leaves the name its room.
    val largeText = LocalDensity.current.fontScale > LARGE_TEXT
    val under = Modifier.drawBehind {
        drawRect(layer.color, topLeft = Offset(0f, size.height / 2), size = Size(size.width, size.height / 2 + LibraryLayerCorner.toPx()))
    }
    Box(under, propagateMinConstraints = true) {
        Surface(
            color = layer.color,
            contentColor = layer.contentColor,
            shape = shape,
            modifier = Modifier.fillMaxWidth().testTag(LIBRARY_LAYER_TAG + layer.key).expressiveClickable(shape = shape, onClick = layer.onClick),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(contentModifier)
                    .padding(padding)
                    .padding(start = if (plan.large) 40.dp else 24.dp, end = if (plan.large) 40.dp else 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                LibraryLayerName(
                    layer.title,
                    if (plan.large) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.headlineSmall,
                    Modifier.weight(1f).padding(vertical = 14.dp),
                )
                when {
                    layer.covers == null -> LibraryFanRoom(plan.fanCover, largeText)
                    layer.covers.isEmpty() -> LibraryFanMark(layer.icon, plan.fanCover, lerp(layer.color, layer.contentColor, MARK_TONE), layer.contentColor, reveal, largeText)
                    else -> LibraryCoverFan(layer.covers, plan.fanCover, layer.color, lerp(layer.color, layer.contentColor, MARK_TONE), reveal, largeText)
                }
            }
        }
    }
}

/** A section's name, shrinking before a word would break. */
@Composable
private fun LibraryLayerName(title: String, style: TextStyle, modifier: Modifier = Modifier) {
    Text(
        text = title,
        style = style.copy(lineBreak = LineBreak.Heading),
        fontWeight = GoogleSansWeight.bold,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        autoSize = WordSafeAutoSize(min = NameMinSize, max = style.fontSize),
        modifier = modifier.testTag(LIBRARY_LAYER_TITLE_TAG),
    )
}

/** What Subscriptions shows: its [layer], its [shows]' covers once it has [loaded], and Explore ([onFindPodcasts]) only while there is nothing in it. */
@Immutable
internal data class LibraryHeroContent(
    val layer: LibraryLayer,
    val loaded: Boolean,
    val shows: List<LibraryHubShow>,
    val onOpenShow: (String) -> Unit,
    val onFindPodcasts: (() -> Unit)?,
)

/** What stands above Subscriptions' name: its covers, or its mark while it has none, and how tall that is. */
internal data class LibraryHeroArt(val fan: Dp?, val mark: Dp?) {
    val height: Dp get() = fan ?: mark ?: 0.dp
}

internal fun LibraryHeroContent.art(plan: LibraryLayersPlan): LibraryHeroArt {
    val room = plan.artRoom
    return when {
        !loaded || room.height < HeroArtMin -> LibraryHeroArt(null, null)
        shows.isNotEmpty() -> LibraryHeroArt(libraryHeroFanSize(room), null)
        else -> LibraryHeroArt(null, minOf(room.height, EmptyMarkMax))
    }
}

/** How Subscriptions moves: its covers' entrance, and how many pixels of their height it has given up to the scroll. */
@Immutable
internal class LibraryHeroMotion(val reveal: LibraryReveal, val shrunk: () -> Float)

/**
 * Subscriptions on the page's first layer: its shows' covers, its name and a button that says it
 * opens. A cover opens its show; the rest of the area is one button, which **See all** repeats for
 * sighted listeners. With no shows yet the button finds some instead. On scroll the covers shrink
 * and the name moves up with them.
 */
@Composable
internal fun LibraryHeroBody(
    content: LibraryHeroContent,
    art: LibraryHeroArt,
    plan: LibraryLayersPlan,
    motion: LibraryHeroMotion,
    padding: PaddingValues,
    contentModifier: Modifier = Modifier,
) {
    val layer = content.layer
    val shrinking = Modifier.graphicsLayer {
        transformOrigin = TransformOrigin(0.5f, 0f)
        val scale = if (size.height > 0f) 1 - motion.shrunk() / size.height else 1f
        scaleX = scale
        scaleY = scale
    }
    val following = Modifier.graphicsLayer { translationY = -motion.shrunk() }
    // Beside the name on phones and tablets; under it in a narrow pane, at large text or when it says more.
    val beside = content.onFindPodcasts == null && plan.heroWidth >= ButtonBesideFrom && LocalDensity.current.fontScale <= LARGE_TEXT
    val textPadding = if (plan.large) PaddingValues(start = LargeEdge, end = LargeEdge, top = 16.dp, bottom = 28.dp) else PaddingValues(start = 24.dp, end = HeroEdge, top = 10.dp, bottom = 18.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(LIBRARY_LAYER_TAG + layer.key)
            .expressiveClickable(onClick = layer.onClick)
            .then(contentModifier)
            .padding(padding),
        verticalArrangement = if (plan.spread) Arrangement.SpaceBetween else Arrangement.Top,
    ) {
        Spacer(Modifier.height(HeroTop))
        if (art.fan != null) {
            LibraryHeroFan(content.shows, art.fan, motion.reveal, libraryHeroColors(layer), Modifier.align(Alignment.CenterHorizontally).then(shrinking), content.onOpenShow)
        } else if (art.mark != null) {
            LibraryMark(
                layer.icon,
                art.mark,
                MaterialTheme.colorScheme.tertiaryContainer,
                MaterialTheme.colorScheme.onTertiaryContainer,
                Modifier.align(Alignment.CenterHorizontally).then(shrinking),
            )
        }
        if (beside) {
            Row(following.fillMaxWidth().padding(textPadding), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                LibraryHeroName(content, plan.large, Modifier.weight(1f))
                LibraryHeroAction(plan.large, content)
            }
        } else {
            Column(following.fillMaxWidth().padding(textPadding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                LibraryHeroName(content, plan.large, Modifier.fillMaxWidth())
                LibraryHeroAction(plan.large, content)
            }
        }
    }
}

/** The pins take the button's colours: the two things on this layer that stand out from it. */
@Composable
private fun libraryHeroColors(layer: LibraryLayer): LibraryHeroColors {
    val button = libraryHeroButtonColors()
    return LibraryHeroColors(layer.color, lerp(layer.color, layer.contentColor, MARK_TONE), button.containerColor, button.contentColor)
}

@Composable
private fun LibraryHeroName(content: LibraryHeroContent, large: Boolean, modifier: Modifier) {
    val type = MaterialTheme.typography
    LibraryLayerName(content.layer.title, if (large) type.displayMedium else type.headlineLarge, modifier)
}

@Composable
private fun LibraryHeroAction(large: Boolean, content: LibraryHeroContent) {
    if (content.onFindPodcasts != null) {
        LibraryHeroButton(stringResource(R.string.library_find_podcasts), large, content.onFindPodcasts, Modifier.testTag(LIBRARY_HERO_BUTTON_TAG))
    } else {
        // The area around it is already this button for a screen reader.
        LibraryHeroButton(stringResource(R.string.library_hub_see_all), large, content.layer.onClick, Modifier.clearAndSetSemantics { testTag = LIBRARY_HERO_BUTTON_TAG })
    }
}

@Composable
private fun LibraryHeroButton(label: String, large: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Button(
        onClick = onClick,
        colors = libraryHeroButtonColors(),
        contentPadding = PaddingValues(start = 20.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
        modifier = modifier.heightIn(min = if (large) 60.dp else 50.dp),
    ) {
        Text(label, style = if (large) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium, fontWeight = GoogleSansWeight.bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, modifier = Modifier.padding(start = 6.dp).size(if (large) 26.dp else 22.dp))
    }
}

@Composable
private fun libraryHeroButtonColors(): ButtonColors {
    val scheme = MaterialTheme.colorScheme
    val dark = LocalEffectiveDarkTheme.current
    return ButtonDefaults.buttonColors(
        containerColor = if (dark) scheme.onPrimary else scheme.tertiaryContainer,
        contentColor = if (dark) scheme.onPrimaryContainer else scheme.onTertiaryContainer,
    )
}

/** The rounded top of a layer. */
internal val LibraryLayerCorner = 48.dp

/** How many covers a layer shows at most. */
internal const val LIBRARY_LAYER_COVERS = 3
private const val LARGE_TEXT = 1.4f
private const val MARK_TONE = 0.14f
private val NameMinSize = 15.sp
private val HeroArtMin = 88.dp
private val EmptyMarkMax = 180.dp

/** Test tags: a layer is [LIBRARY_LAYER_TAG] and its key. */
internal const val LIBRARY_LAYER_TAG = "library_layer_"
internal const val LIBRARY_LAYER_TITLE_TAG = "library_layer_title"
internal const val LIBRARY_HERO_BUTTON_TAG = "library_hero_button"
