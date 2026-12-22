package cx.aswin.boxlore.feature.history.insights

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButtonColors
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import cx.aswin.boxlore.core.designsystem.components.ConnectedOptionSelector
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.model.ListeningPeriod
import cx.aswin.boxlore.feature.history.R
import cx.aswin.boxlore.feature.history.story.EchoOutfit
import cx.aswin.boxlore.feature.history.story.StoryArt
import cx.aswin.boxlore.feature.history.story.StoryEchoStill
import cx.aswin.boxlore.feature.history.story.StoryPalette
import cx.aswin.boxlore.feature.history.story.StoryType

/**
 * How a tab's header sits in the window.
 *
 * @property immersive it fills the top of the window behind the bar and holds the page's title; else
 *   the bar shows the title and the header is a card below it
 * @property barHeight the bar over the list, the status bar included
 * @property periodInBar the bar has room for the period selector
 */
internal data class HistoryHeader(val immersive: Boolean, val barHeight: Dp, val periodInBar: Boolean = false)

/** The header's block of colour: behind the bar and rounded at its foot, or a card. */
@Composable
internal fun HeaderBlock(header: HistoryHeader, color: Color, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val shape = if (header.immersive) RoundedCornerShape(bottomStart = CardCorner, bottomEnd = CardCorner) else RoundedCornerShape(CardCorner)
    Column(modifier.fillMaxWidth().clip(shape).background(color).padding(top = if (header.immersive) header.barHeight else 24.dp), content = content)
}

/** The page's title inside an immersive header. */
@Composable
internal fun HeaderTitle(color: Color, modifier: Modifier = Modifier) {
    Text(
        stringResource(R.string.history_title),
        style = StoryType.of(30f, 36f, GoogleSansWeight.semiBold),
        color = color,
        modifier = modifier.padding(horizontal = 20.dp).semantics { heading() },
    )
}

/** 7 days | 30 days | 6 months | All: boxlore's connected selector in the header's [colors]. */
@Composable
internal fun PeriodSelector(selected: ListeningPeriod, onSelect: (ListeningPeriod) -> Unit, colors: ToggleButtonColors, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.history_period_group)
    val names = mapOf(
        ListeningPeriod.DAYS_7 to stringResource(R.string.history_period_7),
        ListeningPeriod.DAYS_30 to stringResource(R.string.history_period_30),
        ListeningPeriod.DAYS_180 to stringResource(R.string.history_period_180),
        ListeningPeriod.ALL to stringResource(R.string.history_period_all),
    )
    ConnectedOptionSelector(
        options = ListeningPeriod.entries.map { it to names.getValue(it) },
        selected = selected,
        onSelect = onSelect,
        labelStyle = StoryType.of(15f, 18f, GoogleSansWeight.semiBold),
        contentPadding = PaddingValues(horizontal = 6.dp),
        colors = colors,
        modifier = modifier.testTag(PERIOD_SELECTOR_TAG).height(48.dp).semantics { contentDescription = label },
    )
}

internal const val PERIOD_SELECTOR_TAG = "history_period"

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun StoryPalette.selectorColors(): ToggleButtonColors =
    ToggleButtonDefaults.colors(containerColor = bands.last(), contentColor = nightTo, checkedContainerColor = primary, checkedContentColor = onPrimary)

/** The page's opening: the kind of listener you are, over your day drawn as one wave with your busiest hour in the middle. */
@Composable
internal fun InsightsHero(clock: ListeningClock?, totalMs: Long, period: ListeningPeriod, onPeriodChange: (ListeningPeriod) -> Unit, header: HistoryHeader, palette: StoryPalette) {
    HeaderBlock(header, palette.dusk, Modifier.testTag(INSIGHTS_HERO_TAG)) {
        if (header.immersive) HeaderTitle(palette.onContainer)
        if (!header.periodInBar) PeriodSelector(period, onPeriodChange, palette.selectorColors(), Modifier.padding(start = 16.dp, end = 16.dp, top = if (header.immersive) 18.dp else 0.dp))
        val top = if (header.periodInBar && !header.immersive) 8.dp else 28.dp
        if (clock == null) {
            // A period without any listening: nothing to draw, but the way back to a longer one stays.
            CardHeadline(AnnotatedString(stringResource(R.string.history_ins_nothing)), palette.onContainer, palette.onGreen, Modifier.padding(start = 20.dp, end = 16.dp, top = top, bottom = 32.dp), size = 40f)
            return@HeaderBlock
        }
        CardHeadline(clock.headline(), palette.onContainer, palette.onGreen, Modifier.padding(start = 20.dp, end = 16.dp, top = top), size = 40f)
        Text(clock.fact(totalMs), style = StoryType.of(16f, 22f), color = palette.nightTo, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp))
        DayWave(clock, palette, Modifier.padding(top = 32.dp))
    }
}

const val INSIGHTS_HERO_TAG = "insights_hero"

private val WAVE_HEIGHT = 284.dp

/** The hill's foot; the wave's colour is solid from there down. */
private const val WAVE_BASE = 164f
private const val COVER = 88f
private const val COVER_TOP = 58f

/** Hours marked under the wave, counted from the busiest one. */
private val MARKED = listOf(-8, -4, 4, 8)

@Composable
private fun DayWave(clock: ListeningClock, palette: StoryPalette, modifier: Modifier) {
    // The busiest hour in the middle, noon to midnight and back around it.
    val turned = remember(clock) { List(clock.curve.size) { clock.curve[(it + clock.centerHour + HALF_DAY) % clock.curve.size] } }
    val drawn = remember { WaveMorph(turned) }
    LaunchedEffect(turned) { drawn.moveTo(turned) }
    BoxWithConstraints(modifier.fillMaxWidth().height(WAVE_HEIGHT)) {
        val hour = maxWidth / turned.size
        Canvas(Modifier.fillMaxSize()) { drawPath(wavePath(size.width, size.height, WAVE_BASE.dp.toPx(), drawn::at), palette.onGreen) }
        // Echo stands on the wave's early slope.
        val slope = turned.take(ECHO_HOURS).average().toFloat()
        StoryEchoStill(clock.kind.outfit, ECHO_HEIGHT, palette.echoOwn, Modifier.offset(x = 12.dp, y = (WAVE_BASE * (1f - slope * SLOPE_SEEN) - ECHO_HEIGHT + ECHO_SINKS).dp))
        val center = hour * (HALF_DAY + 0.5f)
        clock.top?.let { StoryArt(it, COVER, 21f, Modifier.offset(x = center - (COVER / 2).dp, y = COVER_TOP.dp)) }
        Column(
            Modifier.offset(x = center - PEAK_WIDTH / 2, y = (COVER_TOP + COVER + 6f).dp).width(PEAK_WIDTH).semantics(mergeDescendants = true) { },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BigNumber(clock.peakText(), 30f, 18f, palette.greenInk)
            Text(stringResource(R.string.history_ins_clock_peak), style = StoryType.of(15f, 19f, GoogleSansWeight.medium), color = palette.greenInk, maxLines = 1)
        }
        MARKED.forEach { from ->
            val text = hourText((clock.centerHour + from).mod(turned.size))
            Text(
                text,
                style = StoryType.of(14f, 18f, GoogleSansWeight.medium),
                color = palette.greenInk,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.align(Alignment.BottomStart).padding(bottom = 18.dp).offset(x = center + hour * from - MARK_WIDTH / 2).width(MARK_WIDTH),
            )
        }
    }
}

private val PEAK_WIDTH = 130.dp
private val MARK_WIDTH = 64.dp
private const val HALF_DAY = 12
private const val ECHO_HEIGHT = 130f
private const val ECHO_SINKS = 10f
private const val ECHO_HOURS = 6
private const val SLOPE_SEEN = 0.5f

/** Echo dressed for the hours most listening falls in. */
private val ClockKind.outfit: EchoOutfit get() = when (this) {
    ClockKind.MIDNIGHT, ClockKind.NIGHT, ClockKind.EVENING -> EchoOutfit.NIGHT
    ClockKind.MORNING -> EchoOutfit.MORNING
    ClockKind.AFTERNOON -> EchoOutfit.DAYTIME
    ClockKind.ALL_DAY -> EchoOutfit.HELLO
}

/** The wave's heights: another period's wave moves into place instead of jumping. */
private class WaveMorph(first: List<Float>) {
    private var from by mutableStateOf(first)
    private var to by mutableStateOf(first)
    private val moved = Animatable(1f)

    fun at(index: Int): Float = lerp(from[index], to[index], moved.value)

    suspend fun moveTo(next: List<Float>) {
        if (next == to) return
        from = to.indices.map(::at)
        to = next
        moved.snapTo(0f)
        moved.animateTo(1f, spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessLow))
    }
}

/** A smooth curve through the 24 heights, closed below to fill. */
private fun wavePath(width: Float, height: Float, base: Float, at: (Int) -> Float): Path {
    val step = width / HOURS
    val y = { index: Int -> base * (1f - at(index.coerceIn(0, HOURS - 1)).coerceIn(0f, 1f)) }
    val x = { index: Int -> (index + 0.5f) * step }
    return Path().apply {
        moveTo(0f, y(0))
        lineTo(x(0), y(0))
        for (index in 0 until HOURS - 1) {
            val tilt = (y(index + 1) - y(index - 1)) / 6
            val nextTilt = (y(index + 2) - y(index)) / 6
            cubicTo(x(index) + step / 3, (y(index) + tilt).coerceIn(0f, base), x(index + 1) - step / 3, (y(index + 1) - nextTilt).coerceIn(0f, base), x(index + 1), y(index + 1))
        }
        lineTo(width, y(HOURS - 1))
        lineTo(width, height)
        lineTo(0f, height)
        close()
    }
}

private const val HOURS = 24
