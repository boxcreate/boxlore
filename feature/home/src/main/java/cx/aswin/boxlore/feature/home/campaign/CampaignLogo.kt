package cx.aswin.boxlore.feature.home.campaign

import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.airbnb.lottie.LottieComposition
import com.airbnb.lottie.LottieProperty
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.animateLottieCompositionAsState
import com.airbnb.lottie.compose.rememberLottieDynamicProperties
import com.airbnb.lottie.compose.rememberLottieDynamicProperty
import cx.aswin.boxlore.core.catalog.campaign.CampaignLogoTint
import cx.aswin.boxlore.core.catalog.campaign.CampaignLoops
import cx.aswin.boxlore.core.designsystem.components.BoxLoreLogo
import cx.aswin.boxlore.core.designsystem.theme.LocalEffectiveDarkTheme
import cx.aswin.boxlore.feature.home.components.rememberMotionAllowed
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Whether the campaign logo may animate; null reads the phone's settings (TalkBack, animation scale). Tests set it. */
val LocalCampaignMotionAllowed = staticCompositionLocalOf<Boolean?> { null }

/**
 * The campaign logo's size. It draws [drawnHeight] tall, at most [MaxHeight], and at most [MaxWidth]
 * wide, but measures only [MeasuredHeight] (the wordmark's height), so the top bar never grows; the
 * rest is drawn into the bar's own padding.
 */
object CampaignLogoGeometry {
    val MaxWidth: Dp = 160.dp
    val MaxHeight: Dp = 28.dp
    val MeasuredHeight: Dp = 20.dp

    /** The pill behind full-colour art over Marquee's cover reaches this far past the art. */
    val BackingPadding: Dp = 4.dp

    fun drawnHeight(aspectRatio: Double): Dp = minOf(MaxHeight, MaxWidth / aspectRatio.toFloat())

    fun drawnWidth(aspectRatio: Double): Dp = drawnHeight(aspectRatio) * aspectRatio.toFloat()
}

const val CAMPAIGN_LOGO_TAG = "home_campaign_logo"
const val CAMPAIGN_LOGO_ANIMATION_TAG = "home_campaign_logo_animation"
const val CAMPAIGN_LOGO_STILL_TAG = "home_campaign_logo_still"

/** How long the logo is on screen before its tap hint opens. */
private const val HINT_DELAY_MS = 1_200L

/** The crossfade when a presentation boundary swaps the wordmark and a campaign logo. */
private const val SWAP_MS = 150

/**
 * Home's top-bar mark: [logo] when a campaign shows one, otherwise the boxlore wordmark. A boundary
 * that changes it crossfades over 150 ms, or swaps at once with motion off.
 */
@Composable
fun CampaignLogoSlot(
    logo: HomeCampaignLogo?,
    color: Color,
    overArtwork: Boolean,
    callbacks: HomeCampaignCallbacks,
) {
    val motionAllowed = LocalCampaignMotionAllowed.current ?: rememberMotionAllowed()
    Crossfade(targetState = logo, animationSpec = if (motionAllowed) tween(SWAP_MS) else snap(), label = "campaignLogoSwap") { shown ->
        if (shown != null) {
            CampaignLogo(shown, color, overArtwork, callbacks)
        } else {
            BoxLoreLogo(Modifier.testTag("home_wordmark"), textColor = color)
        }
    }
}

/**
 * The campaign's mark in place of the boxlore wordmark: a button named by the payload's label whose
 * action is its tap hint. It plays its animation [ActiveCampaign.Logo.loops] times while Home is
 * on screen and motion is allowed, from its first frame, then rests on the still; an endless one never
 * rests while Home is on screen. The still never
 * shows before the animation at a boundary ([HomeCampaignLogo.drawsAnimation]). `theme` art takes
 * [color], the wordmark's colour (it changes with Marquee's cover); `none` art keeps its own
 * colours, follows the app's light or dark theme and sits on a small solid pill over the cover
 * ([overArtwork]).
 *
 * The first time it is on screen with nothing over Home (see [LocalHomeCovered]), a plain tooltip
 * under it shows the tap hint, at most twice per campaign version and never after a tap; a campaign
 * without a hint shows none. Played and hint state live in [logo].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CampaignLogo(
    logo: HomeCampaignLogo,
    color: Color,
    overArtwork: Boolean,
    callbacks: HomeCampaignCallbacks,
    modifier: Modifier = Modifier,
) {
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    // On screen: Home resumed with nothing in the window over it (a detail page, the full player or
    // a feature announcement); a dialog over Home (privacy, What's new) also takes the window's focus.
    val onScreen = lifecycleState.isAtLeast(Lifecycle.State.RESUMED) && !LocalHomeCovered.current
    val unobstructed = onScreen && LocalWindowInfo.current.isWindowFocused
    val current by rememberUpdatedState(callbacks)
    LaunchedEffect(logo, onScreen) { if (onScreen) current.onLogoShown(logo) }
    LaunchedEffect(logo, unobstructed) {
        if (unobstructed) {
            delay(HINT_DELAY_MS)
            current.onHintReady(logo)
        }
    }
    val tooltip = rememberTooltipState()
    LaunchedEffect(logo) {
        snapshotFlow { logo.hint }.first { it == CampaignHintStep.SHOW }
        logo.hint = CampaignHintStep.DONE
        tooltip.show()
    }
    LaunchedEffect(tooltip, unobstructed) { if (!unobstructed) tooltip.dismiss() }
    val scope = rememberCoroutineScope()
    val backing = MaterialTheme.colorScheme.surfaceContainerHigh.takeIf { overArtwork && logo.logo.tint == CampaignLogoTint.NONE }
    val label = logo.logo.label
    val tapHint = logo.logo.tapHint
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
        // No hint: the presenter never asks, so this tooltip never opens.
        tooltip = { tapHint?.let { PlainTooltip { Text(it) } } },
        state = tooltip,
        enableUserInput = false,
    ) {
        Box(
            modifier
                .testTag(CAMPAIGN_LOGO_TAG)
                .semantics { contentDescription = label }
                .clickable(onClickLabel = tapHint, role = Role.Button) {
                    scope.launch { tooltip.dismiss() }
                    current.onLogoClick(logo)
                }.campaignLogoSize(logo.logo.aspectRatio)
                .tonalBacking(backing),
        ) {
            CampaignLogoArtwork(logo, color, onScreen)
        }
    }
}

@Composable
private fun CampaignLogoArtwork(logo: HomeCampaignLogo, color: Color, onScreen: Boolean) {
    val theme = logo.logo.tint == CampaignLogoTint.THEME
    val dark = !theme && LocalEffectiveDarkTheme.current
    val tint by animateColorAsState(color, label = "campaignLogoTint")
    val still = logo.art.stillFor(dark)
    // An animated WebP plays in place of a Lottie; once it has played its frames are let go.
    val webp = logo.art.webpFor(dark)
    val animation = logo.art.animationFor(dark)
    val motionAllowed = LocalCampaignMotionAllowed.current ?: rememberMotionAllowed()
    val animates = logo.drawsAnimation((webp != null || animation != null) && motionAllowed)
    when {
        animates && webp != null -> CampaignWebpAnimation(
            webp,
            playing = onScreen,
            contentScale = ContentScale.Fit,
            alignment = Alignment.Center,
            modifier = Modifier.fillMaxSize().testTag(CAMPAIGN_LOGO_ANIMATION_TAG),
            colorFilter = if (theme) ColorFilter.tint(tint) else null,
            // Ended, or left the screen after starting (a fold or a resize): the still from then on.
            onEnd = { logo.played = true },
        )
        animates && animation != null -> CampaignLogoAnimation(logo, animation, tint.takeIf { theme }, playing = onScreen)
        else -> Image(
            bitmap = still,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            colorFilter = if (theme) ColorFilter.tint(tint) else null,
            modifier = Modifier.fillMaxSize().testTag(CAMPAIGN_LOGO_STILL_TAG),
        )
    }
}

/**
 * Plays [composition] [ActiveCampaign.Logo.loops] times while [playing]. Once it ends, or if it leaves
 * the screen after starting (a fold or a resize swaps Home's layout), the logo is played and draws
 * its still from then on; an endless one ([CampaignLoops.FOREVER]) starts over instead.
 */
@Composable
private fun CampaignLogoAnimation(logo: HomeCampaignLogo, composition: LottieComposition, tint: Color?, playing: Boolean) {
    val state = animateLottieCompositionAsState(
        composition = composition,
        isPlaying = playing,
        restartOnPlay = false,
        iterations = logo.logo.loops,
    )
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(state) {
        snapshotFlow { state.progress > 0f }.first { it }
        started = true
        snapshotFlow { state.isAtEnd && !state.isPlaying }.first { it }
        logo.played = true
    }
    DisposableEffect(logo) {
        onDispose { if (started && !CampaignLoops.isEndless(logo.logo.loops)) logo.played = true }
    }
    val filter = PorterDuffColorFilter((tint ?: Color.Transparent).toArgb(), PorterDuff.Mode.SRC_ATOP)
    val properties = rememberLottieDynamicProperties(
        rememberLottieDynamicProperty(property = LottieProperty.COLOR_FILTER, value = filter, keyPath = arrayOf("**")),
    )
    LottieAnimation(
        composition = composition,
        progress = { state.progress },
        dynamicProperties = properties.takeIf { tint != null },
        contentScale = ContentScale.Fit,
        // A stamp or bounce may overshoot the art's frame for a moment; the still sits inside it at rest.
        clipToCompositionBounds = false,
        modifier = Modifier.fillMaxSize().testTag(CAMPAIGN_LOGO_ANIMATION_TAG),
    )
}

/** Measures [CampaignLogoGeometry.MeasuredHeight] tall and draws the art at its own size, centred on it. */
private fun Modifier.campaignLogoSize(aspectRatio: Double): Modifier = layout { measurable, _ ->
    val width = CampaignLogoGeometry.drawnWidth(aspectRatio).roundToPx()
    val height = CampaignLogoGeometry.drawnHeight(aspectRatio).roundToPx()
    val measured = CampaignLogoGeometry.MeasuredHeight.roundToPx()
    val placeable = measurable.measure(Constraints.fixed(width, height))
    layout(width, measured) { placeable.place(0, (measured - height) / 2) }
}

/** A solid tonal pill behind full-colour art over artwork, so its contrast never depends on the cover. */
private fun Modifier.tonalBacking(fill: Color?): Modifier {
    if (fill == null) return this
    return drawBehind {
        val pad = CampaignLogoGeometry.BackingPadding.toPx()
        val height = size.height + pad
        drawRoundRect(
            color = fill,
            topLeft = Offset(-pad, -pad / 2),
            size = Size(size.width + pad * 2, height),
            cornerRadius = CornerRadius(height / 2),
        )
    }
}
