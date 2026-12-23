package cx.aswin.boxlore.core.designsystem.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.luminance

/**
 * Gives the app's navigation bar or rail this page's own colours while it is open: [settled] at rest
 * and [now] while they move with the page. They come in with the page, from the colours of the page
 * before it, and fade the same way when the page shows something else, a new [content]. Only the bar
 * reads [now], so a swipe that changes it redraws nothing else.
 */
@Composable
fun PageNavigationColors(settled: ColorScheme, content: Any? = null, now: () -> ColorScheme = { settled }) {
    val bars = LocalArtworkNavigationColors.current ?: return
    val entryId = LocalArtworkNavigationEntryId.current ?: return
    val dark = LocalEffectiveDarkTheme.current
    val visit = bars.handoffKeyFor(entryId)
    val lastVisit = remember(entryId) { arrayOf<Any?>(NotVisited) }
    val from = remember(entryId, visit, dark, content) {
        val stayed = lastVisit[0] == visit
        lastVisit[0] = visit
        val shown = if (stayed) Snapshot.withoutReadObservation { bars.movingColorsFor(entryId)?.invoke() } else bars.initialColorsFor(entryId)
        // Colours of the other brightness would pass through some nobody can read.
        shown?.takeIf { (it.background.luminance() < 0.5f) == dark }
    }
    // Only now, so the colours above are those of the content before this one.
    val latest by rememberUpdatedState(now)
    val arrived = remember(entryId, visit, dark, content) { Animatable(if (from == null) 1f else 0f) }
    LaunchedEffect(arrived) { arrived.animateTo(1f, tween(ArtworkColorTransitionMillis, easing = FastOutSlowInEasing)) }
    SideEffect { bars.update(entryId, settled) }
    DisposableEffect(bars, entryId, from, arrived) {
        bars.follow(entryId) { if (from == null) latest() else interpolateArtworkColors(from, latest(), arrived.value) }
        onDispose { bars.follow(entryId, null) }
    }
    DisposableEffect(bars, entryId) {
        onDispose { bars.update(entryId, null) }
    }
}

private object NotVisited
