@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package cx.aswin.boxlore.feature.player.v2.styles

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.graphics.shapes.CornerRounding
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.rectangle
import kotlin.math.roundToInt
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive

/** Material's own shapes, as the expressive players use them. */
internal object PlayerShapes {
    val Circle: RoundedPolygon = MaterialShapes.Circle.normalized()
    val Cookie4: RoundedPolygon = MaterialShapes.Cookie4Sided.normalized()
    val Cookie7: RoundedPolygon = MaterialShapes.Cookie7Sided.normalized()
    val Cookie9: RoundedPolygon = MaterialShapes.Cookie9Sided.normalized()
    val Cookie12: RoundedPolygon = MaterialShapes.Cookie12Sided.normalized()

    /** A rounded square that morphs with the others. */
    val Block: RoundedPolygon = RoundedPolygon.rectangle(width = 1f, height = 1f, rounding = CornerRounding(0.28f)).normalized()

    /** Stage's shapes, one per chapter in turn: only ones wide enough all round to carry a square cover. */
    val StageCycle: List<RoundedPolygon> = listOf(
        MaterialShapes.Cookie12Sided,
        MaterialShapes.Cookie7Sided,
        MaterialShapes.Sunny,
        MaterialShapes.Cookie9Sided,
        MaterialShapes.Clover8Leaf,
        MaterialShapes.Cookie6Sided,
    ).map { it.normalized() }
}

/** False draws a player as a still picture: nothing turns or waves (Settings' small previews). */
internal val LocalPlayerStyleMotion = staticCompositionLocalOf { true }

internal val PlayerMorphSpring: AnimationSpec<Float> = spring(dampingRatio = 0.72f, stiffness = 320f)

/** [from] becoming [to] while [active]. */
@Composable
internal fun rememberMorphShape(from: RoundedPolygon, to: RoundedPolygon, active: Boolean, spec: AnimationSpec<Float> = PlayerMorphSpring): Shape {
    val morph = remember(from, to) { Morph(from, to) }
    val progress by animateFloatAsState(if (active) 1f else 0f, spec, label = "playerShape")
    return remember(morph, progress) { MorphShape(morph, progress, middle(from, to, progress)) }
}

/** The current [target] shape, melting from the one before it whenever it changes. */
@Composable
internal fun rememberMeltingShape(target: RoundedPolygon): Shape {
    var from by remember { mutableStateOf(target) }
    var to by remember { mutableStateOf(target) }
    val progress = remember { Animatable(1f) }
    LaunchedEffect(target) {
        if (target === to) return@LaunchedEffect
        from = to
        to = target
        progress.snapTo(0f)
        progress.animateTo(1f, spring(dampingRatio = 0.75f, stiffness = 140f))
    }
    val morph = remember(from, to) { Morph(from, to) }
    val value = progress.value
    return remember(morph, value) { MorphShape(morph, value, middle(from, to, value)) }
}

/** Where the lobes balance, which is not always the middle of the shape's box: shapes turn about it without a wobble. */
private fun middle(from: RoundedPolygon, to: RoundedPolygon, progress: Float): Offset =
    lerp(Offset(from.centerX, from.centerY), Offset(to.centerX, to.centerY), progress.coerceIn(0f, 1f))

/** A point on [morph], filling whatever size it is drawn at, with its [middle] in the middle. */
private class MorphShape(morph: Morph, progress: Float, private val middle: Offset) : Shape {
    // Springs may overshoot; the shapes themselves stay between the two outlines.
    private val source = morph.toPath(progress.coerceIn(0f, 1f))
    private var cachedSize: Size? = null
    private var cachedOutline: Outline? = null

    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        cachedOutline?.takeIf { cachedSize == size }?.let { return it }
        val path = Path().apply {
            addPath(source)
            transform(Matrix().apply { scale(size.width, size.height) })
            translate(Offset(size.width * (0.5f - middle.x), size.height * (0.5f - middle.y)))
        }
        return Outline.Generic(path).also {
            cachedSize = size
            cachedOutline = it
        }
    }
}

/**
 * An angle that grows by one turn every [periodMillis] while [running], and holds where it is
 * otherwise, or with [settles] eases to the nearest quarter turn so square shapes rest level. Read it
 * while drawing. It stays still when the system's animations are off and in still pictures.
 */
@Composable
internal fun rememberTurn(running: Boolean, periodMillis: Int, settles: Boolean = false): FloatState {
    val angle = remember { mutableFloatStateOf(0f) }
    val turning = running && LocalPlayerStyleMotion.current
    LaunchedEffect(turning, periodMillis) {
        if (!turning && settles) {
            val level = (angle.floatValue / QUARTER_TURN).roundToInt() * QUARTER_TURN
            animate(angle.floatValue, level, animationSpec = spring(dampingRatio = 0.8f, stiffness = 160f)) { value, _ -> angle.floatValue = value }
        }
        if (!turning) return@LaunchedEffect
        val scale = currentCoroutineContext()[MotionDurationScale]
        // The system's animations can be switched off and on again while this turns.
        snapshotFlow { scale?.scaleFactor != 0f }.collectLatest { animated ->
            if (!animated) return@collectLatest
            var last = withInfiniteAnimationFrameNanos { it }
            while (currentCoroutineContext().isActive) {
                withInfiniteAnimationFrameNanos { now ->
                    angle.floatValue = (angle.floatValue + (now - last) / 1_000_000f * 360f / periodMillis) % 360f
                    last = now
                }
            }
        }
    }
    return angle
}

private const val QUARTER_TURN = 90f
