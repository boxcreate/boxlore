package cx.aswin.boxlore.core.designsystem.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Keeps boxlore's message sheet and a screen's own prompts (Home's survey and review prompt) from
 * stacking. A prompt waits while [LocalMessageSheetUp] is true, and shows [PromptSheetShowing] while
 * it is on screen; the app holds its next message while [promptUp].
 */
@Stable
class PromptSheetGate {
    private var showing by mutableIntStateOf(0)

    /** Whether a prompt is on screen. */
    val promptUp: Boolean get() = showing > 0

    internal fun opened() {
        showing++
    }

    internal fun closed() {
        showing = (showing - 1).coerceAtLeast(0)
    }
}

/** The app's [PromptSheetGate]; null where nothing hosts messages, such as previews and tests. */
val LocalPromptSheetGate = staticCompositionLocalOf<PromptSheetGate?> { null }

/**
 * Whether boxlore's message or poll sheet is up, or may be (the app's messages are still loading); a
 * prompt that isn't on screen yet waits while it is.
 */
val LocalMessageSheetUp = compositionLocalOf { false }

/** Marks a prompt as on screen for as long as this is composed, so the next message waits for it. */
@Composable
fun PromptSheetShowing() {
    val gate = LocalPromptSheetGate.current ?: return
    DisposableEffect(gate) {
        gate.opened()
        onDispose { gate.closed() }
    }
}
