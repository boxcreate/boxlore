package cx.aswin.boxlore.feature.home.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.WavyProgressIndicatorDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import cx.aswin.boxlore.feature.home.R
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.isActive

/**
 * Where a Halo card puts its cover and ring on a [width] × [height] card, in dp: the ring whole and
 * centred in the card's upper part, the cookie inside it, and the words from [artBottom] down. The
 * ring is the cookie's edge pushed out until its lobe tips reach [ringRadius]. Progress starts at the
 * top and runs clockwise all the way round; angles are degrees clockwise from 3 o'clock.
 */
internal data class HaloGeometry(val cover: Float, val centerX: Float, val centerY: Float, val ringRadius: Float, val artBottom: Float) {
    val coverStart: Float get() = centerX - cover / 2f
    val coverTop: Float get() = centerY - cover / 2f
}

internal fun haloGeometry(width: Float, height: Float): HaloGeometry {
    val artBottom = minOf(height * HaloArtShare, HaloArtMost)
    val radius = minOf((artBottom - HaloArtTop - HaloArtFoot) / 2f, width / 2f - HaloArtTop).coerceAtLeast(0f)
    return HaloGeometry(cover = radius * 2f * HaloCoverScale, centerX = width / 2f, centerY = HaloArtTop + radius, ringRadius = radius, artBottom = artBottom)
}

/** The angle Resume progress has reached, clockwise from the ring's top. */
internal fun haloProgressAngle(progress: Float): Float = HaloRingTop + 360f * progress.coerceIn(0f, 1f)

/** A cookie's radius at [angle] (radians clockwise from 3 o'clock) for a cookie [size] across, turned by [rotation]. */
internal fun haloCookieRadius(size: Float, angle: Double, rotation: Float, lobes: Int = HaloLobes): Float {
    val base = size / 2f / (1f + HaloCookieDepth)
    return base * (1f + HaloCookieDepth * cos(lobes * (angle + PI / 2 + rotation)).toFloat())
}

/** A point on the ring, in dp before right-to-left mirroring: the cookie's edge pushed out to the ring. */
internal fun haloRingPoint(geometry: HaloGeometry, degrees: Float, rotation: Float): Offset {
    val angle = Math.toRadians(degrees.toDouble())
    val radius = haloCookieRadius(geometry.cover, angle, rotation) + geometry.ringRadius - geometry.cover / 2f
    return Offset(geometry.centerX + radius * cos(angle).toFloat(), geometry.centerY + radius * sin(angle).toFloat())
}

/** The cookie's outline in a box of [size]; mirrored for right-to-left layouts, like the ring. */
internal fun haloCookiePath(size: Size, rotation: Float, mirror: Boolean, lobes: Int = HaloLobes): Path = Path().apply {
    val direction = if (mirror) -1f else 1f
    for (step in 0 until HaloOutlineSteps) {
        val angle = 2 * PI * step / HaloOutlineSteps
        val radius = haloCookieRadius(size.minDimension, angle, rotation, lobes)
        val x = size.width / 2f + direction * radius * cos(angle).toFloat()
        val y = size.height / 2f + radius * sin(angle).toFloat()
        if (step == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

/** A still cookie, for collection covers and the loading card. */
internal object HaloCookie : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Generic(haloCookiePath(size, 0f, layoutDirection == LayoutDirection.Rtl))
}

/**
 * Clips to the cookie turned by [rotation], read while drawing so the lobes move without
 * recomposing or relaying out; the image itself stays upright, as on the compact player.
 */
internal fun Modifier.haloCookieClip(rotation: State<Float>): Modifier = drawWithContent {
    clipPath(haloCookiePath(size, rotation.value, layoutDirection == LayoutDirection.Rtl)) {
        this@drawWithContent.drawContent()
    }
}

/** The ring around the cover and, for Resume, its progress; both turn with the cover's [rotation]. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun HaloRing(geometry: HaloGeometry, progress: HeroProgressState?, rotation: State<Float>, track: Color, color: Color, modifier: Modifier, tag: String = "home_hero_progress") {
    val description = stringResource(R.string.home_hero_listening_progress)
    val animated by animateFloatAsState(progress?.value ?: 0f, WavyProgressIndicatorDefaults.ProgressAnimationSpec, label = "haloProgress")
    val semantics = if (progress != null) Modifier.testTag(tag).semantics { contentDescription = description } else Modifier
    Canvas(modifier.then(semantics)) {
        val turn = rotation.value
        drawHaloRing(geometry, track, turn)
        if (progress != null && animated > 0f) drawHaloProgress(geometry, animated, color, turn)
    }
}

/** The ring's whole track, mirrored for right-to-left layouts with the cover. Shared with the loading card. */
internal fun DrawScope.drawHaloRing(geometry: HaloGeometry, track: Color, rotation: Float = 0f) = mirrored {
    drawPath(ringPath(geometry, 0f, 360f, rotation, close = true), track, style = Stroke(HaloStrokeWidth.dp.toPx()))
}

private fun DrawScope.drawHaloProgress(geometry: HaloGeometry, progress: Float, color: Color, rotation: Float) = mirrored {
    val stroke = Stroke(HaloStrokeWidth.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    drawPath(ringPath(geometry, HaloRingTop, haloProgressAngle(progress), rotation, close = false), color, style = stroke)
}

private fun DrawScope.ringPath(geometry: HaloGeometry, from: Float, to: Float, rotation: Float, close: Boolean): Path = Path().apply {
    val steps = (abs(to - from) * 2).toInt().coerceAtLeast(2)
    for (step in 0..steps) {
        val point = haloRingPoint(geometry, from + (to - from) * step / steps, rotation)
        val x = point.x.dp.toPx()
        val y = point.y.dp.toPx()
        if (step == 0) moveTo(x, y) else lineTo(x, y)
    }
    if (close) close()
}

internal inline fun DrawScope.mirrored(crossinline block: DrawScope.() -> Unit) {
    if (layoutDirection == LayoutDirection.Rtl) scale(-1f, 1f) { block() } else block()
}

/**
 * Turns [rotation] on by [elapsedNanos] at [speed] (1 is one Halo lobe every 2.4 seconds, the compact
 * player's pace). It starts over only after a full circle, where any number of lobes looks the same.
 */
internal fun advanceHaloRotation(rotation: Float, elapsedNanos: Long, speed: Float = 1f): Float {
    val initial = rotation.takeIf { it.isFinite() } ?: 0f
    val advance = elapsedNanos.coerceAtLeast(0L).toDouble() / 1_000_000_000.0 * speed * HaloLobeTurn / HaloLobeSeconds
    return ((initial.toDouble() + advance) % (2 * PI)).toFloat()
}

/** Eases a turn's [speed] towards full or a stop, so shapes never jerk as playback starts or pauses. */
internal fun easeHaloSpeed(speed: Float, running: Boolean, elapsedNanos: Long): Float {
    val step = elapsedNanos.coerceAtLeast(0L) / HaloEaseNanos
    return if (running) (speed + step).coerceAtMost(1f) else (speed - step).coerceAtLeast(0f)
}

/**
 * The compact player's clock for a Halo cover: while [running], the cookie and its ring turn one lobe
 * every 2.4 seconds, easing in and out, paused while Home is not on screen and still when motion does
 * not suit the phone ([rememberMotionAllowed]). Up to 30fps, or every frame when [everyFrame], for
 * shapes so big that steps would show. Read it while drawing.
 */
@Composable
internal fun rememberHaloRotation(key: String, running: Boolean, everyFrame: Boolean = false): State<Float> {
    val rotation = remember(key) { mutableFloatStateOf(0f) }
    val speed = remember(key) { floatArrayOf(0f) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val allowed = rememberMotionAllowed()
    LaunchedEffect(rotation, running, allowed, lifecycle) {
        if (!allowed) speed[0] = 0f
        if (!allowed || (!running && speed[0] == 0f)) return@LaunchedEffect
        val least = if (everyFrame) 1L else HaloFrameNanos
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var last = 0L
            while (isActive && (running || speed[0] > 0f)) {
                withFrameNanos { now ->
                    if (last == 0L) {
                        last = now
                    } else if (now - last >= least) {
                        val elapsed = (now - last).coerceAtMost(100_000_000L)
                        speed[0] = easeHaloSpeed(speed[0], running, elapsed)
                        rotation.floatValue = advanceHaloRotation(rotation.floatValue, elapsed, speed[0])
                        last = now
                    }
                }
            }
        }
    }
    return rotation
}

internal const val HaloLobes = 9
internal const val HaloCookieDepth = 0.055f
private const val HaloOutlineSteps = 720
internal val HaloLobeTurn = (2 * PI / HaloLobes).toFloat()
private const val HaloLobeSeconds = 2.4
private const val HaloFrameNanos = 33_333_333L
private const val HaloEaseNanos = 700_000_000f
internal const val HaloStrokeWidth = 7f
private const val HaloRingTop = -90f
private const val HaloArtShare = 0.6f
private const val HaloArtMost = 248f
private const val HaloArtTop = 12f
private const val HaloArtFoot = 4f
private const val HaloCoverScale = 0.86f
