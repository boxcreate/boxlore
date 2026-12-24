package cx.aswin.boxlore.feature.home.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.components.OptimizedImage
import cx.aswin.boxlore.core.designsystem.layout.BoxloreCardFamily
import cx.aswin.boxlore.core.designsystem.layout.boxloreCardWidth
import cx.aswin.boxlore.core.designsystem.theme.ArtworkTones
import cx.aswin.boxlore.feature.home.SmartHeroItem

/**
 * A single hero card's outer card: its shape, width, colours, name while peeking and tap to the episode.
 * Styles with no picture at the card's middle show the title there while it peeks ([peekTitle]).
 */
@Composable
@Suppress("LongParameterList")
internal fun HeroCardShell(
    item: SmartHeroItem,
    tag: String,
    container: Color,
    content: Color,
    onOpen: () -> Unit,
    modifier: Modifier,
    peekTitle: Boolean = false,
    body: @Composable BoxWithConstraintsScope.() -> Unit,
) {
    Card(
        onClick = onOpen,
        shape = HomeHeroStyle.CardShape,
        colors = CardDefaults.cardColors(containerColor = container, contentColor = content),
        modifier = modifier.heroPeekCardLabel(heroPeekContent(), heroTitle(item)).boxloreCardWidth(BoxloreCardFamily.Hero).fillMaxSize().testTag(tag),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            body()
            if (peekTitle) HeroPeekLabel(heroTitle(item), count = null, container, content)
        }
    }
}

/** A single card's cover, with its fallbacks. */
@Composable
internal fun HeroCover(item: SmartHeroItem, state: HeroCardState, modifier: Modifier, colorFilter: ColorFilter? = null, proxyWidth: Int = 800) {
    OptimizedImage(
        url = state.imageUrl,
        fallbackUrls = heroArtworkSources(item),
        proxyWidth = proxyWidth,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        colorFilter = colorFilter,
        modifier = modifier.testTag("home_hero_artwork"),
    )
}

/**
 * The shared body of a short card (above a tabletop fold, on sideways phones and in split-screen
 * halves), where a style's own layout has no room: its cover in the style's [artShape] beside the
 * words, and Play across the foot at its full height.
 */
@Composable
@Suppress("LongParameterList")
internal fun BoxWithConstraintsScope.HeroShortBody(
    item: SmartHeroItem,
    state: HeroCardState,
    tones: ArtworkTones,
    artShape: Shape,
    onPlayClick: () -> Unit,
    onDetailsClick: () -> Unit,
    colorFilter: ColorFilter? = null,
) {
    val art = heroShortArt(maxWidth, maxHeight)
    Column(Modifier.fillMaxSize().padding(HeroShortInset)) {
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            HeroCover(item, state, Modifier.size(art).clip(artShape), colorFilter, proxyWidth = 400)
            Box(Modifier.weight(1f)) {
                HeroWords(heroTitle(item), heroSupportingLine(item), tones.content, tones.softContent, HeroShortTitleSteps)
            }
        }
        Spacer(Modifier.height(12.dp))
        HeroActions(
            pause = state.pause,
            resume = state.resume,
            colors = HeroActionColors.filling(tones, state.progress),
            item = item,
            onPlayClick = onPlayClick,
            onDetailsClick = onDetailsClick,
            progress = state.progress,
            withTime = true,
            look = HeroShortActions,
        )
    }
}

/** The side of a short card's cover, on a card [width] × [height]. */
internal fun heroShortArt(width: Dp, height: Dp): Dp = minOf(width * 0.34f, height * 0.52f)

internal val HeroShortInset = 16.dp
internal val HeroShortActions = HeroActionLook(height = 48.dp, details = 56.dp, outer = 24.dp)

private val HeroShortTitleSteps = listOf(HeroTitleStep(24, 28, 3), HeroTitleStep(21, 25, 4), HeroTitleStep(18, 22, 5), HeroTitleStep(16, 20, 5))

/** Title sizes for the words under a card's artwork. */
internal val HeroTitleSteps = listOf(
    HeroTitleStep(28, 32, 2),
    HeroTitleStep(25, 29, 2),
    HeroTitleStep(22, 25, 3),
    HeroTitleStep(20, 23, 4),
    HeroTitleStep(18, 21, 4),
)
