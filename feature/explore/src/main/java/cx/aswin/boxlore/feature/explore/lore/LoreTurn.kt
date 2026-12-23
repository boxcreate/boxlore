package cx.aswin.boxlore.feature.explore.lore

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal enum class LoreWay(val sign: Int) { Next(1), Back(-1) }

/** What the turn needs to know about the page on screen, refreshed with every composition. */
internal data class LoreTurnPage(
    val key: String,
    /** How far a finger travels for a whole turn, and how far it must go to commit to one, in pixels. */
    val span: Float,
    val commit: Float,
    val hasBack: Boolean,
)

/**
 * Turning from one question to another: up for the next, down to go back. One number drives the
 * shape, its words, the colours and the buttons, from 0 at rest to 1 on the next question or -1 on
 * the one before.
 *
 * The end of a turn stays on screen until the deck shows the new question ([progressOf] is 0 for
 * any other page), so nothing flashes in between. Touching the page mid-turn finishes it at once.
 *
 * [onTurned] says whether the question changes. One that stays on screen goes back to rest.
 */
@Stable
internal class LoreTurn(
    private val scope: CoroutineScope,
    private val onCommitPoint: () -> Unit = {},
    private val onTurned: (LoreWay, LoreTurnPage) -> Boolean,
) : FlingBehavior {
    private var page = LoreTurnPage("", 1f, 1f, hasBack = false)
    private var key by mutableStateOf<String?>(null)
    private var progress by mutableFloatStateOf(0f)
    private var going: LoreWay? = null
    private var done = false

    /** Where the next question's shape grows from when its button was pressed, null for a swipe. */
    var growsFrom by mutableStateOf<Offset?>(null)
        private set

    val dragState = ScrollableState(::drag)

    fun update(next: LoreTurnPage) {
        page = next
    }

    /**
     * The deck now shows question [key]. A finished turn has nothing left to do then, whether it led
     * here or a new deck kept or brought back the question it was leaving.
     */
    fun onShown(key: String) {
        if (this.key != null && (done || this.key != key)) rest()
    }

    fun progressOf(page: String): Float = if (key == page) progress else 0f

    /** Turns the page from a button or a screen reader action. */
    fun turn(way: LoreWay, from: Offset? = null) {
        if (way == LoreWay.Back && !page.hasBack) return
        val finishing = key == page.key && going != null
        scope.launch {
            // Taking the page over stops the turn in progress, which finishes it.
            dragState.scroll(MutatePriority.UserInput) {
                if (finishing) return@scroll
                begin()
                growsFrom = from
                settle(way, velocity = 0f)
            }
        }
    }

    /** Puts the page back at rest without turning. */
    private fun rest() {
        key = null
        progress = 0f
        going = null
        done = false
        growsFrom = null
    }

    override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
        if (key != page.key || done || progress == 0f) return initialVelocity
        val velocity = -initialVelocity
        settle(loreWayFor(progress * page.span, velocity, page), velocity / page.span)
        return 0f
    }

    private fun begin() {
        key = page.key
        progress = 0f
        going = null
        done = false
        growsFrom = null
    }

    /**
     * Follows the finger. Only pulling down on the first question is left for pull to refresh: any
     * other drag is the turn's to its end, or a long pull would turn the page and refresh the deck.
     */
    private fun drag(delta: Float): Float {
        if (key != page.key) begin()
        if (done) return delta
        val before = progress
        val after = (before - delta / page.span).coerceIn(if (page.hasBack) -DRAG_LIMIT else 0f, DRAG_LIMIT)
        val commit = page.commit / page.span
        if (abs(before) < commit && abs(after) >= commit) onCommitPoint()
        progress = after
        return if (page.hasBack || before > 0f) delta else (before - after) * page.span
    }

    private suspend fun settle(way: LoreWay?, velocity: Float) {
        going = way
        val motion: AnimationSpec<Float> = if (growsFrom != null) Grow else Settle
        try {
            animate(progress, (way?.sign ?: 0).toFloat(), velocity, motion) { value, _ -> progress = value }
        } finally {
            if (way != null && !done) {
                done = true
                progress = way.sign.toFloat()
                // A deck that arrived mid-turn replaced the question this turn was leaving.
                if (key != page.key || !onTurned(way, page)) rest()
            }
        }
    }

    private companion object {
        const val DRAG_LIMIT = 0.92f
        val Settle = spring(dampingRatio = 0.8f, stiffness = 330f, visibilityThreshold = 0.002f)
        val Grow = tween<Float>(durationMillis = 520, easing = FastOutSlowInEasing)
    }
}

/**
 * Where a released drag goes: on once it has travelled far enough or was flicked, unless the finger
 * was already on its way back. [travel] and [velocity] are positive towards the next question.
 */
internal fun loreWayFor(travel: Float, velocity: Float, page: LoreTurnPage): LoreWay? {
    if (!travel.isFinite() || travel == 0f) return null
    val flicked = abs(velocity) >= page.commit * FLICKS_PER_SECOND
    val returning = flicked && sign(velocity) != sign(travel)
    val turns = !returning && (flicked || abs(travel) >= page.commit)
    return when {
        !turns -> null
        travel > 0f -> LoreWay.Next
        else -> LoreWay.Back.takeIf { page.hasBack }
    }
}

/** A flick covers the commit distance this many times in a second. */
private const val FLICKS_PER_SECOND = 7f
