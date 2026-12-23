package cx.aswin.boxlore.feature.player.v2.logic

import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sqrt

/** Which part of an expressive player to draw: all of it, or one half beside the other. */
internal enum class PlayerStyleSection { Full, Heading, Transport }

/** The space an expressive player has, in dp; [height] is infinite where the player decides it. */
internal data class PlayerStyleSpace(val width: Float, val height: Float, val fontScale: Float = 1f, val showsUpNext: Boolean = true) {
    /** Room for text grows with the text size, up to the point where controls would no longer fit. */
    val textScale: Float get() = fontScale.coerceIn(1f, 1.5f)
}

/** One part of a player's page: it always gets [min] and grows to [max] as the window gets taller. */
internal data class FlexPart(val min: Float, val max: Float)

internal data class FlexColumn(val sizes: List<Float>, val gap: Float) {
    val total: Float get() = sizes.sum() + gap * (sizes.size - 1).coerceAtLeast(0)
}

/**
 * Shares [available] between [parts]: each gets its minimum, then all grow together to their maximum,
 * then the gaps widen. With less than the minimums the column is taller than [available] and the page
 * scrolls, so nothing is ever squeezed or cut. An infinite [available] gives comfortable sizes.
 */
internal fun flexColumn(available: Float, parts: List<FlexPart>, minGap: Float = 8f, maxGap: Float = 18f): FlexColumn {
    val gaps = (parts.size - 1).coerceAtLeast(0)
    val least = parts.sumOf { it.min.toDouble() }.toFloat() + gaps * minGap
    val room = parts.sumOf { (it.max - it.min).toDouble() }.toFloat()
    val growth = when {
        !available.isFinite() -> COMFORTABLE_GROWTH
        room <= 0f -> 0f
        else -> ((available - least) / room).coerceIn(0f, 1f)
    }
    val sizes = parts.map { it.min + (it.max - it.min) * growth }
    val spare = if (available.isFinite()) (available - sizes.sum() - gaps * minGap).coerceAtLeast(0f) else 0f
    return FlexColumn(sizes, if (gaps == 0) minGap else min(maxGap, minGap + spare / gaps))
}

private const val COMFORTABLE_GROWTH = 0.55f

/** Players never spread wider than a big phone; wider panes keep them centred. */
internal const val PLAYER_STYLE_MAX_WIDTH = 480f

/** Material's smallest comfortable touch target. */
internal const val MIN_TOUCH = 48f

/** A cover beside a title in a row of [height]: never so wide that the title has no room for its words. */
private fun besideCover(height: Float, width: Float): Float = min(height, width * 0.31f)

/** What [parts] need at the least, with [minGap] between them. */
private fun leastHeight(parts: List<FlexPart?>, minGap: Float): Float {
    val shown = parts.filterNotNull()
    return shown.sumOf { it.min.toDouble() }.toFloat() + (shown.size - 1).coerceAtLeast(0) * minGap
}

// ---- Shape board

internal data class ShapeBoardMetrics(
    val coverRow: Float,
    val title: Float,
    val progress: Float,
    val cluster: Float,
    val upNext: Float,
    val tools: Float,
    val gap: Float,
    val total: Float,
    /** The time left above the speed, beside the cover; on short windows they sit side by side instead. */
    val sideStacked: Boolean,
    /** The Play button's size; Forward and Back share the rest of the row. */
    val play: Float,
)

internal fun shapeBoardMetrics(space: PlayerStyleSpace, section: PlayerStyleSection): ShapeBoardMetrics {
    val heading = section != PlayerStyleSection.Transport
    val transport = section != PlayerStyleSection.Heading
    // Sideways, Up next sits under the title, where there is room for it.
    val upNextHere = space.showsUpNext && section != PlayerStyleSection.Transport
    val cover = FlexPart(92f, min(space.width * 0.63f, space.width - SIDE_SHAPE_MIN - 8f).coerceAtLeast(92f)).takeIf { heading }
    val title = FlexPart(74f * space.textScale, 108f * space.textScale).takeIf { heading }
    val progress = FlexPart(52f, 64f).takeIf { transport }
    val cluster = FlexPart(124f, min(236f, space.width * 0.58f).coerceAtLeast(124f)).takeIf { transport }
    val upNext = FlexPart(56f * upNextText(space), 64f * upNextText(space)).takeIf { upNextHere }
    val tools = FlexPart(52f, 60f).takeIf { transport }
    val usual = listOf(cover, title, progress, cluster, upNext, tools)
    // In split screen everything above the big buttons draws in, so Play stays on screen.
    val tight = listOf(cover?.copy(min = 68f), title?.copy(min = 64f * space.textScale), progress?.copy(min = MIN_TOUCH), cluster?.copy(min = 110f), upNext, tools)
    val parts = if (section == PlayerStyleSection.Full && space.height < leastHeight(usual, 8f)) tight else usual
    val column = flexColumn(space.height, parts.filterNotNull())
    val sizes = spread(parts, column)
    val row = sizes[3]
    return ShapeBoardMetrics(
        coverRow = sizes[0], title = sizes[1], progress = sizes[2], cluster = row, upNext = sizes[4], tools = sizes[5],
        gap = column.gap, total = column.total,
        sideStacked = sizes[0] >= SIDE_STACK_FROM,
        play = min(row, space.width - MIN_TOUCH * 2 - 8f),
    )
}

private const val SIDE_SHAPE_MIN = 112f
private const val SIDE_STACK_FROM = 164f

// ---- Stage

internal data class StageMetrics(
    val stage: Float,
    val title: Float,
    val progress: Float,
    val transport: Float,
    val tools: Float,
    val upNext: Float,
    val gap: Float,
    val total: Float,
    /** In split screen the stage stands beside the title, in one row of [title]'s height. */
    val compact: Boolean,
)

internal fun stageMetrics(space: PlayerStyleSpace, section: PlayerStyleSection): StageMetrics {
    val heading = section != PlayerStyleSection.Transport
    val transport = section != PlayerStyleSection.Heading
    val stage = FlexPart(132f, min(380f, space.width).coerceAtLeast(132f)).takeIf { heading }
    val title = FlexPart(68f * space.textScale, 94f * space.textScale).takeIf { heading }
    val progress = progressPart(space).takeIf { transport }
    val buttons = FlexPart(64f, 92f).takeIf { transport }
    val tools = FlexPart(50f, 56f).takeIf { transport }
    val upNext = FlexPart(56f * upNextText(space), 62f * upNextText(space)).takeIf { transport && space.showsUpNext }
    val usual = listOf(stage, title, progress, buttons, tools, upNext)
    val compact = section == PlayerStyleSection.Full && space.height < leastHeight(usual, 6f)
    val parts = if (compact) listOf(FlexPart(92f * space.textScale, 132f * space.textScale), null, progress, buttons, tools, upNext) else usual
    val column = flexColumn(space.height, parts.filterNotNull(), minGap = 6f)
    val sizes = spread(parts, column)
    return StageMetrics(
        stage = if (compact) besideCover(sizes[0], space.width) else sizes[0], title = if (compact) sizes[0] else sizes[1],
        progress = sizes[2], transport = sizes[3], tools = sizes[4], upNext = sizes[5],
        gap = column.gap, total = column.total, compact = compact,
    )
}

/** A wavy bar with its times and chapter below it. */
private fun progressPart(space: PlayerStyleSpace) = FlexPart(44f + 32f * space.textScale, 44f + 38f * space.textScale)

/** Rows with two lines of small text grow a little less than the text itself. */
private fun upNextText(space: PlayerStyleSpace): Float = 1f + (space.textScale - 1f) * 0.6f

// ---- Headline

internal data class HeadlineMetrics(val header: Float, val title: Float, val progress: Float, val cluster: Float, val gap: Float, val total: Float) {
    /** The cover, the show and the title together, or the transcript under its header. */
    val poster: Float get() = header + gap + title

    /** Too short for a cover of its own size over the title. */
    val compact: Boolean get() = poster < POSTER_LEAST
}

private const val POSTER_LEAST = 270f

internal fun headlineMetrics(space: PlayerStyleSpace, section: PlayerStyleSection): HeadlineMetrics {
    val heading = section != PlayerStyleSection.Transport
    val transport = section != PlayerStyleSection.Heading
    val header = 60f * (1f + (space.textScale - 1f) * 0.5f)
    val progress = 56f + 28f * space.textScale
    val leastTitle = 124f * space.textScale
    val gap = 12f
    if (!heading) {
        val cluster = (space.height - progress - gap).takeIf { it.isFinite() } ?: HEADLINE_CLUSTER
        return HeadlineMetrics(0f, 0f, progress, cluster.coerceIn(120f, 180f), gap, progress + gap + cluster.coerceIn(120f, 180f))
    }
    if (!transport) {
        val title = (space.height - header - gap).takeIf { it.isFinite() } ?: (leastTitle * 1.6f)
        return HeadlineMetrics(header, title.coerceAtLeast(leastTitle), 0f, 0f, gap, header + gap + title.coerceAtLeast(leastTitle))
    }
    if (space.height < header + leastTitle + progress + 120f + gap * 3) return tightHeadline(space, progress)
    val free = if (space.height.isFinite()) space.height - header - progress - gap * 3 else leastTitle * 1.6f + HEADLINE_CLUSTER
    // The buttons take a third of what is left; the words get the rest.
    val cluster = (free * 0.34f).coerceIn(120f, 176f)
    val title = (free - cluster).coerceAtLeast(leastTitle)
    return HeadlineMetrics(header, title, progress, cluster, gap, header + title + progress + cluster + gap * 3)
}

/** In split screen the show and the title draw in, so the buttons stay on screen. */
private fun tightHeadline(space: PlayerStyleSpace, progress: Float): HeadlineMetrics {
    val header = 44f * (1f + (space.textScale - 1f) * 0.5f)
    val cluster = 104f
    val gap = 7f
    val title = (space.height - header - progress - cluster - gap * 3).coerceAtLeast(58f * space.textScale)
    return HeadlineMetrics(header, title, progress, cluster, gap, header + title + progress + cluster + gap * 3)
}

private const val HEADLINE_CLUSTER = 156f

// ---- Wheel

internal data class WheelMetrics(
    val cover: Float,
    val title: Float,
    /** The cover stands beside the title, in one row. */
    val compact: Boolean,
    /** The times and the chapter, in one row. */
    val times: Float,
    val wheelRegion: Float,
    val gap: Float,
    val total: Float,
)

internal fun wheelMetrics(space: PlayerStyleSpace, section: PlayerStyleSection): WheelMetrics {
    val heading = section != PlayerStyleSection.Transport
    val transport = section != PlayerStyleSection.Heading
    // Beside each other, the times go with the cover and title, and the wheel has its half to itself.
    val times = FlexPart(36f * space.textScale, 42f * space.textScale).takeIf { heading }
    val wheel = FlexPart(min(space.width, 256f), min(space.width, 400f)).takeIf { transport }
    val title = FlexPart(66f * space.textScale, 90f * space.textScale)
    val tall = listOf(FlexPart(104f, 228f).takeIf { heading }, title.takeIf { heading }, times, wheel)
    val compact = heading && space.height < leastHeight(tall, 6f)
    val parts = if (compact) listOf(null, FlexPart(72f * space.textScale, 104f * space.textScale), times, wheel?.copy(min = min(space.width, 192f))) else tall
    val column = flexColumn(space.height, parts.filterNotNull(), minGap = 6f)
    val sizes = spread(parts, column)
    return WheelMetrics(if (compact) besideCover(sizes[1], space.width) else sizes[0], sizes[1], compact, sizes[2], sizes[3], column.gap, column.total)
}

/** A wheel in the middle of a [width] by [height] board, with a button in each corner that curves round it. */
internal data class WheelGeometry(val width: Float, val height: Float, val diameter: Float) {
    /** The radius of the round the corners leave for the wheel. */
    val hollow: Float get() = diameter / 2f + CORNER_GAP

    /** The biggest circle that fits in a corner, where its icon goes. */
    val target: Float get() {
        val sum = width / 2f + height / 2f + hollow
        return 2f * (sum - sqrt(sum * sum - (width * width + height * height) / 4f + hollow * hollow))
    }

    /** How far a corner reaches along both its edges: until the first of its two arms would be too thin. */
    val cornerSide: Float get() = min(armLength(width / 2f, height / 2f), armLength(height / 2f, width / 2f))

    private fun armLength(along: Float, across: Float): Float {
        val thin = across - ARM_LEAST
        val reach = if (thin < hollow) along - sqrt(hollow * hollow - thin * thin) else along
        return min(reach, along - CORNER_GAP / 2f)
    }
}

private const val ARM_LEAST = 15f

/**
 * The biggest wheel that leaves room for a round target of comfortable size in each corner, on a
 * board no larger than those corners need, so they hug the wheel in every window.
 */
internal fun wheelGeometry(width: Float, height: Float): WheelGeometry {
    val corner = if (min(width, height) >= 360f) 64f else 54f
    val reach = hypot(width / 2f - corner / 2f, height / 2f - corner / 2f)
    val diameter = minOf(width, height, 2f * (reach - corner / 2f - CORNER_GAP))
    val apart = diameter / 2f + CORNER_GAP + corner / 2f
    fun board(side: Float, other: Float): Float {
        val near = other / 2f - corner / 2f
        return min(side, maxOf(diameter, corner + 2f * sqrt((apart * apart - near * near).coerceAtLeast(0f))))
    }
    return WheelGeometry(board(width, height), board(height, width), diameter)
}

private const val CORNER_GAP = 6f

/** Puts [column]'s sizes back at the places of [parts], with zero for the parts that are not shown. */
private fun spread(parts: List<FlexPart?>, column: FlexColumn): List<Float> {
    var next = 0
    return parts.map { if (it == null) 0f else column.sizes[next++] }
}

/** The largest whole size from [least] to [most] that [fits], or null when even [least] does not. */
internal fun largestFittingSize(least: Float, most: Float, fits: (Float) -> Boolean): Float? {
    if (!fits(least)) return null
    var low = least.toInt()
    var high = most.toInt()
    while (low < high) {
        val middle = (low + high + 1) / 2
        if (fits(middle.toFloat())) low = middle else high = middle - 1
    }
    return low.toFloat()
}
