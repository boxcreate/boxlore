package cx.aswin.boxlore.core.prefs

import java.util.Locale

/**
 * The full player's look: [STANDARD] (the default), [BUNPOD] (title and controls, no artwork),
 * [SHAPES] (every control its own shape), [STACK] (the queue as cards under the player), [HEADLINE]
 * (the episode title fills the page), [STAGE] (the cover on turning shapes) or [WHEEL] (a big wheel
 * to move through the episode). Presentation only: playback, the queue and the mini player are the
 * same, and video always plays in [STANDARD].
 */
object FullPlayerStyle {
    const val STANDARD = "standard"
    const val BUNPOD = "bunpod"
    const val SHAPES = "shapes"
    const val STACK = "stack"
    const val HEADLINE = "headline"
    const val STAGE = "stage"
    const val WHEEL = "wheel"
    const val PREF_KEY = "full_player_style"

    val entries = listOf(STANDARD, SHAPES, STACK, HEADLINE, STAGE, WHEEL, BUNPOD)

    fun sanitize(value: String?): String = value?.trim()?.lowercase(Locale.ROOT)?.takeIf { it in entries } ?: STANDARD
}
