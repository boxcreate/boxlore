package cx.aswin.boxlore.feature.explore.lore

import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.util.lerp
import androidx.graphics.shapes.Morph
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin

/** One question ready to draw: its colours, where its shape sits and its text, all in pixels. */
@Immutable
internal class LoreScene(
    val slide: LoreSlide,
    val palette: LorePalette,
    val fit: LoreFit,
    val centre: Offset,
    /** The shape's size; 0 when the question is set on the page without one. */
    val side: Float,
    private val word: Placed?,
    private val question: Placed?,
) {
    /** Text and where its top left corner goes, from the shape's middle. */
    class Placed(val layout: TextLayoutResult, val at: Offset)

    val look: LoreLook get() = slide.look

    /** How far [scroll] moves the question. One inside its shape never scrolls, though its place on the page is kept. */
    fun scrolledBy(scroll: ScrollState): Float = if (fit is LoreFit.OnPage) scroll.value.toFloat() else 0f

    /** Draws the words around [centre], [scale] times their size. */
    fun DrawScope.drawWords(centre: Offset, scale: Float, shift: Float, alpha: Float = 1f) {
        if (alpha <= 0f) return
        withTransform({
            translate(centre.x, centre.y + shift)
            scale(scale, scale, pivot = Offset.Zero)
        }) {
            word?.let { drawText(it.layout, palette.word, topLeft = it.at, alpha = alpha) }
            question?.let { drawText(it.layout, palette.onShape, topLeft = it.at, alpha = alpha) }
        }
    }

    companion object {
        /** Lays [slide] out in [frame]; [mirrored] for right-to-left pages. */
        fun of(
            slide: LoreSlide,
            palette: LorePalette,
            frame: LoreFrame,
            scale: LoreTextScale,
            type: LoreType,
            density: Density,
            mirrored: Boolean,
        ): LoreScene = with(density) {
            val fit = type.fitter.fit(slide, scale, frame::room)

            fun x(value: Float) = (if (mirrored) frame.width - value else value) * this.density
            when (fit) {
                is LoreFit.Inside -> LoreScene(
                    slide = slide,
                    palette = palette,
                    fit = fit,
                    centre = Offset(x(frame.centreX()), frame.centreY(scale.smallest) * this.density),
                    side = fit.side * this.density,
                    word = placedWord(slide.word, fit.word, fit.wordTop, type, this),
                    question = if (slide.rest.isEmpty()) {
                        null
                    } else {
                        val layout = type.questionLayout(slide.rest, fit.lines.size, fit.side * LINE_SHARE, TextAlign.Center)
                        Placed(layout, Offset(-layout.size.width / 2f, fit.questionTop * this.density))
                    },
                )
                is LoreFit.OnPage -> LoreScene(
                    slide = slide,
                    palette = palette,
                    fit = fit,
                    centre = Offset(x(frame.pageStart + fit.side / 2f), (frame.pageTop + fit.side / 2f) * this.density),
                    side = fit.side * this.density,
                    word = fit.word?.let { placedWord(slide.word, it, fit.wordTop, type, this) },
                    question = null,
                )
            }
        }

        private fun placedWord(text: String, word: LoreWord, top: Float, type: LoreType, density: Density): Placed = with(density) {
            val layout = type.wordLayout(text, word.size, word.stretch)
            val baseline = top + inkOf(text).above * word.size
            Placed(layout, Offset(-word.width / 2f * this.density, baseline * this.density - layout.firstBaseline))
        }
    }
}

/** The tapped-open page: the shape grows into the page's coloured top, down to just under the cover. */
@Immutable
internal data class LoreOpenSeat(val centre: Offset, val side: Float)

/** Everything one frame of the stage depends on, so it can be read while drawing. */
internal class LoreFrameState(
    /** -1 to 1, past the ends while it settles. */
    val turn: Float,
    val open: Float,
    val openSeat: LoreOpenSeat?,
    /** 0 to 1 as the shape draws in to make room for the playback ring. */
    val ring: Float,
    /** How far the question on screen is scrolled, and the top of the space it scrolls in. */
    val scrolled: Float,
    val scrollTop: Float = 0f,
)

/** Draws the shape and its words, stretching with the finger and melting into the next question's. */
internal fun DrawScope.drawLoreStage(current: LoreScene, target: LoreScene?, state: LoreFrameState, path: Path) {
    if (state.scrolled > 0f && state.turn == 0f && state.open == 0f) {
        clipRect(top = state.scrollTop) { drawLoreShape(current, target, state, path) }
    } else {
        drawLoreShape(current, target, state, path)
    }
}

private fun DrawScope.drawLoreShape(current: LoreScene, target: LoreScene?, state: LoreFrameState, path: Path) {
    val amount = abs(state.turn).coerceIn(0f, 1f)
    val way = if (state.turn < 0f) -1f else 1f
    val settled = loreEase(amount)
    val from = current.centre.copy(y = current.centre.y - state.scrolled)
    val to = target?.centre ?: from
    var centre = lerp(from, to, settled)
    var side = lerp(current.side * lerp(1f, PLAYING_SCALE, state.ring), target?.side ?: current.side, settled)
    val open = state.open * (1f - settled)
    if (open > 0f && state.openSeat != null) {
        centre = lerp(centre, state.openSeat.centre, open)
        side = lerp(side, state.openSeat.side, open)
    }
    if (side <= 0f) return

    val stretch = sin(PI.toFloat() * amount) * (1f - open)
    val landing = max(0f, abs(state.turn) - 1f) * LANDING
    centre = centre.copy(y = centre.y - way * stretch * LIFT * density)
    val seat = LoreSeat(
        centre = centre,
        reachX = side / 2f * (1f - STRETCH_X * stretch + landing),
        reachY = side / 2f * (1f + STRETCH_Y * stretch - landing),
    )
    val next = target ?: current
    LoreMorphs.draw(current.look, next.look, settled, seat, path)
    drawPath(path, androidx.compose.ui.graphics.lerp(current.palette.shape, next.palette.shape, settled))

    val words = (1f - open * WORDS_FADE).coerceIn(0f, 1f)
    if (amount == 0f && open == 0f) {
        current.run { drawWords(centre, scaleIn(side), 0f) }
    } else {
        clipPath(path) {
            current.run { drawWords(centre, scaleIn(side), -state.turn * side, words) }
            target?.run { drawWords(centre, scaleIn(side), (way - state.turn) * side) }
        }
    }
}

/** Words shrink with a shape smaller than their own, and never grow past their size. */
private fun LoreScene.scaleIn(side: Float): Float = if (this.side <= 0f) 1f else (side / this.side).coerceAtMost(1f)

/** Slow at both ends, so shapes and colours hold still while the finger only starts to move. */
internal fun loreEase(amount: Float): Float = amount * amount * (3f - 2f * amount)

/** Morphs between looks, kept once worked out: there are few pairs and each takes a moment. */
internal object LoreMorphs {
    private val known = HashMap<Pair<LoreLook, LoreLook>, Morph>()

    fun draw(from: LoreLook, to: LoreLook, amount: Float, seat: LoreSeat, path: Path) {
        when {
            amount <= 0f || from.outline === to.outline -> from.outline.drawInto(path, seat)
            amount >= 1f -> to.outline.drawInto(path, seat)
            else -> between(from, to).drawInto(path, amount, seat)
        }
    }

    fun between(from: LoreLook, to: LoreLook): Morph = known.getOrPut(from to to) { Morph(from.outline.polygon, to.outline.polygon) }
}

/** The shape's size next to its ring while its episode plays. */
private const val PLAYING_SCALE = 0.87f
private const val LIFT = 34f
private const val STRETCH_X = 0.05f
private const val STRETCH_Y = 0.085f
private const val LANDING = 1.2f
private const val WORDS_FADE = 2.5f
