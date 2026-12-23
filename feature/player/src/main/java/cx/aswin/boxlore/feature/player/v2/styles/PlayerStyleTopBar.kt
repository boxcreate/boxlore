package cx.aswin.boxlore.feature.player.v2.styles

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.components.LocalWatchPlayOffer
import cx.aswin.boxlore.core.designsystem.components.PlayingOnPill
import cx.aswin.boxlore.core.designsystem.text.asString
import cx.aswin.boxlore.core.designsystem.theme.ExpressivePressFeedback
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.designsystem.theme.expressiveClickable
import cx.aswin.boxlore.core.playback.PlaybackRouteState
import cx.aswin.boxlore.feature.player.R
import cx.aswin.boxlore.feature.player.v2.BoxLoreCastRouteButton
import kotlinx.coroutines.delay

/** What the row above an expressive player shows and does. */
internal data class PlayerStyleTop(
    val route: PlaybackRouteState = PlaybackRouteState(),
    val canCast: Boolean = true,
    val showSwipeTip: Boolean = false,
    val isExpanded: Boolean = true,
    val onSwipeTipSeen: () -> Unit = {},
    val onCollapse: () -> Unit = {},
    val onShare: () -> Unit = {},
    val onCastControls: () -> Unit = {},
)

internal val PLAYER_STYLE_TOP_BAR = 60.dp

/**
 * Minimize on one side, Cast and Share joined on the other. Between them, only when there is
 * something to say: the one-time swipe tip, the Cast device playing, or where a watch could take over.
 */
@Composable
internal fun PlayerStyleTopBar(top: PlayerStyleTop, colors: ColorScheme, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().height(PLAYER_STYLE_TOP_BAR).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        RoundIconButton(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.minimal_collapse), colors.plainButton(), top.onCollapse, Modifier.size(48.dp))
        TopBarMessage(top, colors)
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            val castShape = RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp, topEnd = 10.dp, bottomEnd = 10.dp)
            val castSize = Modifier.width(54.dp).height(48.dp)
            BoxLoreCastRouteButton(top.canCast || top.route.isRemote, top.route.isRemote, castSize.clip(castShape).background(colors.surfaceContainerHigh), colors.onSurface, colors.primary)
            val shareShape = RoundedCornerShape(topStart = 10.dp, bottomStart = 10.dp, topEnd = 24.dp, bottomEnd = 24.dp)
            RoundIconButton(Icons.Rounded.Share, stringResource(R.string.player_share), colors.plainButton(22.dp), top.onShare, castSize, shareShape)
        }
    }
}

private enum class TopMessage { None, Tip, Cast, Watch }

@Composable
private fun RowScope.TopBarMessage(top: PlayerStyleTop, colors: ColorScheme) {
    val watch = LocalWatchPlayOffer.current
    val tip = rememberSwipeTip(top)
    val message = when {
        tip -> TopMessage.Tip
        top.route.isRemote -> TopMessage.Cast
        watch != null -> TopMessage.Watch
        else -> TopMessage.None
    }
    AnimatedContent(message, Modifier.weight(1f).fillMaxHeight(), transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(200)) }, contentAlignment = Alignment.Center, label = "playerTopMessage") { shown ->
        Box(Modifier.fillMaxWidth().fillMaxHeight(), contentAlignment = Alignment.Center) {
            when (shown) {
                TopMessage.Tip -> Text(stringResource(R.string.player_swipe_down_tip), color = colors.onSurface, style = MaterialTheme.typography.labelLarge, fontWeight = GoogleSansWeight.semiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                TopMessage.Cast -> CastingPill(top, colors)
                TopMessage.Watch -> watch?.let { PlayingOnPill(it, colors) }
                TopMessage.None -> Unit
            }
        }
    }
}

/** The one-time "Swipe down to minimize" tip, shown for a few seconds the first time the player opens. */
@Composable
private fun rememberSwipeTip(top: PlayerStyleTop): Boolean {
    var visible by remember { mutableStateOf(false) }
    val seen by rememberUpdatedState(top.onSwipeTipSeen)
    LaunchedEffect(top.showSwipeTip, top.isExpanded) {
        visible = top.showSwipeTip && top.isExpanded
        if (visible) {
            delay(3_500)
            visible = false
            seen()
        }
    }
    return visible
}

/** The Cast device's name; a tap opens its volume, device and stop controls. */
@Composable
internal fun CastingPill(top: PlayerStyleTop, colors: ColorScheme, modifier: Modifier = Modifier) {
    val name = top.route.displayNameText.asString()
    val description = stringResource(R.string.player_casting_to, name)
    Row(
        modifier.expressiveClickable(shape = CircleShape, feedback = ExpressivePressFeedback.Control, onClick = top.onCastControls)
            .background(colors.tertiaryContainer, CircleShape)
            .heightIn(min = 40.dp)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = description
            }.padding(start = 12.dp, end = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.CastConnected, null, Modifier.size(20.dp), tint = colors.onTertiaryContainer)
        Text(name, Modifier.weight(1f, fill = false), color = colors.onTertiaryContainer, style = MaterialTheme.typography.labelLarge, fontWeight = GoogleSansWeight.semiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
