package cx.aswin.boxlore.feature.explore.lore

import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp as mix
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.util.lerp
import androidx.graphics.shapes.Morph
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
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
    /** Where the hint goes when the question is turned over, null when it has none. */
    val answer: LoreAnswerFit?,
    private val hint: Placed?,
) {
    /** Text and where its top left corner goes, from the shape's middle. */
    class Placed(val layout: TextLayoutResult, val at: Offset)

    val look: LoreLook get() = slide.look

    /** How far [scroll] moves the question. One inside its shape never scrolls, though its place on the page is kept. */
    fun scrolledBy(scroll: ScrollState): Float = if (fit is LoreFit.OnPage) scroll.value.toFloat() else 0f

    /** Draws one side's words around [centre], [scale] times their size and as tilted as the shape. */
    fun DrawScope.drawWords(centre: Offset, scale: Float, shift: Float = 0f, tilt: Float = 1f, back: Boolean = false) {
        withTransform({
            translate(centre.x, centre.y + shift)
            scale(scale, scale * tilt, pivot = Offset.Zero)
        }) {
            if (back) {
                hint?.let { drawText(it.layout, palette.onAnswer, topLeft = it.at) }
            } else {
                word?.let { drawText(it.layout, palette.word, topLeft = it.at) }
                question?.let { drawText(it.layout, palette.onShape, topLeft = it.at) }
            }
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
            val answer = if (frame.opens) type.answers.fit(slide, scale, frame::room) else null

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
                    answer = answer,
                    hint = (answer as? LoreAnswerFit.Inside)?.let {
                        val layout = type.questionLayout(slide.answer.orEmpty(), it.lines.size, it.width, TextAlign.Center, it.lines.leading)
                        Placed(layout, Offset(-layout.size.width / 2f, it.top * this.density))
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
                    answer = answer,
                    hint = null,
                )
            }
        }

        /** [word] with the top of its letters at [top]. */
        fun placedWord(text: String, word: LoreWord, top: Float, type: LoreType, density: Density): Placed = with(density) {
            val layout = type.wordLayout(text, word.size, word.stretch)
            val baseline = top + inkOf(text).above * word.size
            Placed(layout, Offset(-word.width / 2f * this.density, baseline * this.density - layout.firstBaseline))
        }
    }
}

/** Everything one frame of the stage depends on, so it can be read while drawing. */
internal class LoreFrameState(
    /** -1 to 1, past the ends while it settles. */
    val turn: Float,
    /** 0 on the question's side to 1 on its hint's. */
    val over: Float,
    /** 0 to 1 as the shape draws in to make room for the playback ring. */
    val ring: Float,
    /** How far the question on screen is scrolled, and the top of the space it scrolls in. */
    val scrolled: Float,
    val scrollTop: Float = 0f,
)

/** Whether a shape [over] of the way round shows its other side. */
internal fun loreShowsBack(over: Float): Boolean = over > 0.5f

/** How tall a shape [over] of the way round looks: flat, edge-on, in the middle. */
internal fun loreTilt(over: Float): Float = abs(cos(PI.toFloat() * over))

/** Draws the shape and its words, stretching with the finger and melting into the next question's. */
internal fun DrawScope.drawLoreStage(current: LoreScene, target: LoreScene?, state: LoreFrameState, path: Path) {
    if (state.scrolled > 0f && state.turn == 0f && state.over == 0f) {
        clipRect(top = state.scrollTop) { drawLoreShape(current, target, state, path) }
    } else {
        drawLoreShape(current, target, state, path)
    }
}

private fun DrawScope.drawLoreShape(current: LoreScene, target: LoreScene?, state: LoreFrameState, path: Path) {
    val amount = abs(state.turn).coerceIn(0f, 1f)
    val way = if (state.turn < 0f) -1f else 1f
    val settled = loreEase(amount)
    val own = current.sideAt(state)
    val side = lerp(own, target?.side ?: own, settled)
    if (side <= 0f) return

    val from = current.centre.copy(y = current.centre.y - state.scrolled)
    val stretch = sin(PI.toFloat() * amount)
    val landing = max(0f, abs(state.turn) - 1f) * LANDING
    val centre = lerp(from, target?.centre ?: from, settled).let { it.copy(y = it.y - way * stretch * LIFT * density) }
    val tilt = lerp(loreTilt(state.over), 1f, settled)
    // It comes towards the listener as it turns over, and its edge catches less light.
    val nearer = 1f + NEARER * (1f - tilt)
    val seat = LoreSeat(
        centre = centre,
        reachX = side / 2f * (1f - STRETCH_X * stretch + landing) * nearer,
        reachY = side / 2f * (1f + STRETCH_Y * stretch - landing) * nearer * tilt,
    )
    val next = target ?: current
    LoreMorphs.draw(current.look, next.look, settled, seat, path)
    val face = if (own <= 0f) next.palette.shape else current.palette.faceAt(state.over)
    drawPath(path, mix(mix(face, Color.Black, SHADE * (1f - tilt)), next.palette.shape, settled))

    if (amount == 0f && state.over == 0f) {
        current.run { drawWords(centre, scaleIn(side)) }
        return
    }
    clipPath(path) {
        current.run { drawWords(centre, scaleIn(side), -state.turn * side, tilt, loreShowsBack(state.over)) }
        if (amount > 0f) target?.run { drawWords(centre, scaleIn(side), (way - state.turn) * side) }
    }
}

/**
 * The size of this question's shape now, drawn in while its ring is up. A hint set on the page has
 * no shape behind it, so the next question's grows from nothing.
 */
private fun LoreScene.sideAt(state: LoreFrameState): Float =
    if (loreShowsBack(state.over) && answer !is LoreAnswerFit.Inside) 0f else side * lerp(1f, PLAYING_SCALE, state.ring)

private fun LorePalette.faceAt(over: Float): Color = if (loreShowsBack(over)) answer else shape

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
private const val NEARER = 0.04f
private const val SHADE = 0.14f
