package cx.aswin.boxlore.feature.player.v2.logic

import kotlin.math.floor
import kotlin.math.min

/** A place on the Stack player's card, in dp from its top left. */
internal data class CardSpot(val left: Float, val top: Float, val width: Float, val height: Float)

/** The Stack player's card: how tall it is and where its parts sit. A null [progress] hides the bar. */
internal data class StackCard(
    val height: Float,
    val cover: CardSpot,
    val title: CardSpot,
    val progress: CardSpot?,
    val transport: CardSpot,
    /** The title stands beside the cover instead of under it. */
    val titleBeside: Boolean,
)

internal data class StackPlan(
    /** The player with the queue peeking below it. */
    val closed: StackCard,
    /** The player once the queue is open. */
    val open: StackCard,
    /** How many queue cards peek below the closed player. */
    val peeks: Int,
    /** Too short for both: the player and the first queue cards become one scrolling page. */
    val scrolls: Boolean,
)

internal data class StackFrame(val width: Float, val height: Float, val topInset: Float, val bottomInset: Float, val fontScale: Float) {
    val textScale: Float get() = fontScale.coerceIn(1f, 1.5f)

    /** One queue card. */
    val row: Float get() = 72f * (1f + (textScale - 1f) * 0.7f)
}

/**
 * Splits an upright window between the player and the queue under it, which holds [queueSize] episodes
 * and takes [queueHeight] once it is open.
 */
internal fun stackPlan(frame: StackFrame, queueSize: Int, queueHeight: Float): StackPlan {
    val parts = stackCardParts(frame.width, frame.textScale)
    val chrome = frame.topInset + STACK_TOP_BAR + STACK_HANDLE
    val least = parts.sumOf { it.min.toDouble() }.toFloat() + (parts.size - 1) * STACK_GAP + chrome
    val fits = floor((frame.height - frame.bottomInset - least) / frame.row).toInt()
    val most = fits.coerceIn(1, queueSize.coerceIn(1, STACK_MAX_PEEKS))
    fun closed(peeks: Int) = stackTallCard(frame.width, frame.height - frame.bottomInset - peeks * frame.row, chrome, parts)
    // On a short phone one card fewer keeps the cover big enough to recognise.
    val peeks = (most downTo 1).firstOrNull { closed(it).cover.height >= STACK_COVER_GOOD } ?: 1
    if (fits < 1) {
        val card = stackBesideCard(frame.width, frame.topInset + STACK_TOP_BAR, frame.textScale, withProgress = true, foot = STACK_HANDLE)
        return StackPlan(card, card, queueSize.coerceIn(1, STACK_MAX_PEEKS), scrolls = true)
    }
    val room = (frame.height - frame.bottomInset - queueHeight).coerceAtMost(closed(peeks).height)
    return StackPlan(closed(peeks), stackOpenCard(frame, room, stackTallCard(frame.width, room, chrome, parts).takeIf { room >= least }), peeks, scrolls = false)
}

/**
 * The player over an open queue that leaves it [room]: at its smallest over a long one, and only as
 * much smaller as a short one needs, so the two always fill the window. [tall] is the card with the title under the cover, where that fits.
 */
private fun stackOpenCard(frame: StackFrame, room: Float, tall: StackCard?): StackCard {
    if (tall != null && tall.cover.height >= STACK_COVER_GOOD) return tall
    val top = frame.topInset + STACK_TOP_BAR
    val most = min(frame.width, PLAYER_STYLE_MAX_WIDTH) * STACK_BESIDE_COVER
    fun beside(withProgress: Boolean, height: Float?) = stackBesideCard(frame.width, top, frame.textScale, withProgress, STACK_HANDLE, height, most)
    val withBar = beside(withProgress = true, height = null).height <= room
    return beside(withBar, height = maxOf(room, beside(withBar, height = null).height))
}

/** The player's card alone in [width] by [height], as on a tablet or beside the queue: tall when it fits, otherwise side by side. */
internal fun stackLoneCard(width: Float, height: Float, top: Float, textScale: Float): StackCard {
    val parts = stackCardParts(width, textScale)
    val chrome = top + STACK_FOOT
    val least = parts.sumOf { it.min.toDouble() }.toFloat() + (parts.size - 1) * STACK_GAP + chrome
    if (height >= least) return stackTallCard(width, height, chrome, parts, STACK_FOOT)
    return stackBesideCard(width, top, textScale, withProgress = true, foot = STACK_FOOT, height = height)
}

private fun stackCardParts(width: Float, textScale: Float): List<FlexPart> = listOf(
    FlexPart(88f, min(320f, width * 0.76f).coerceAtLeast(88f)),
    FlexPart(66f * textScale, 92f * textScale),
    FlexPart(44f + 32f * textScale, 44f + 38f * textScale),
    FlexPart(68f, 92f),
)

private fun stackTallCard(width: Float, height: Float, chrome: Float, parts: List<FlexPart>, foot: Float = STACK_HANDLE): StackCard {
    val content = min(width, PLAYER_STYLE_MAX_WIDTH)
    val side = (width - content) / 2f + STACK_EDGE
    val inner = content - STACK_EDGE * 2f
    val column = flexColumn(height - chrome, parts, minGap = STACK_GAP)
    val cover = column.sizes[0]
    val title = column.sizes[1]
    val progress = column.sizes[2]
    val transport = column.sizes[3]
    // Room the parts cannot use goes above and below them, never into one big hole.
    var top = chrome - foot + ((height - chrome - column.total) / 2f).coerceAtLeast(0f)
    fun next(size: Float): Float = top.also { top += size + column.gap }
    return StackCard(
        height = height,
        cover = CardSpot((width - cover) / 2f, next(cover), cover, cover),
        title = CardSpot(side, next(title), inner, title),
        progress = CardSpot(side + 4f, next(progress), inner - 8f, progress),
        transport = CardSpot(side, next(transport), inner, transport),
        titleBeside = false,
    )
}

private fun stackBesideCard(width: Float, top: Float, textScale: Float, withProgress: Boolean, foot: Float, height: Float? = null, coverMost: Float = 0f): StackCard {
    val content = min(width, PLAYER_STYLE_MAX_WIDTH)
    val side = (width - content) / 2f + STACK_EDGE
    val inner = content - STACK_EDGE * 2f
    val progress = if (withProgress) 44f + 32f * textScale else 0f
    val rest = top + STACK_GAP + (if (withProgress) progress + STACK_GAP else 0f) + STACK_OPEN_TRANSPORT + foot
    val best = 92f * (1f + (textScale - 1f) * 0.6f)
    // In a very low window the cover gives way first, so the buttons stay on screen.
    val cover = if (height == null) best else (height - rest).coerceIn(min(best, 66f * textScale), maxOf(best, coverMost))
    val natural = rest + cover
    val total = maxOf(natural, height ?: 0f)
    // Room to spare goes evenly between the parts, and above and below them.
    val gap = STACK_GAP + (total - natural) / (if (withProgress) 4f else 3f)
    val coverTop = top + gap - STACK_GAP
    val progressTop = coverTop + cover + gap
    val transportTop = if (withProgress) progressTop + progress + gap else progressTop
    return StackCard(
        height = total,
        cover = CardSpot(side, coverTop, cover, cover),
        title = CardSpot(side + cover + 14f, coverTop, inner - cover - 14f, cover),
        progress = CardSpot(side + 4f, progressTop, inner - 8f, progress).takeIf { withProgress },
        transport = CardSpot(side, transportTop, inner, STACK_OPEN_TRANSPORT),
        titleBeside = true,
    )
}

internal data class StackHalfMetrics(val first: Float, val second: Float, val gap: Float)

/** Cover and title, or bar and buttons, for one side of a fold. */
internal fun stackHalfMetrics(space: PlayerStyleSpace, section: PlayerStyleSection): StackHalfMetrics {
    val all = stackCardParts(space.width, space.textScale)
    val parts = if (section == PlayerStyleSection.Heading) all.take(2) else all.drop(2)
    val column = flexColumn(space.height - STACK_HALF_PADDING * 2f, parts)
    return StackHalfMetrics(column.sizes[0], column.sizes[1], column.gap)
}

internal const val STACK_HALF_PADDING = 20f
internal const val STACK_TOP_BAR = 60f
internal const val STACK_HANDLE = 42f
internal const val STACK_OPEN_TRANSPORT = 64f
private const val STACK_FOOT = 20f
private const val STACK_EDGE = 20f
private const val STACK_GAP = 6f
private const val STACK_MAX_PEEKS = 3
private const val STACK_COVER_GOOD = 132f

/** The most of the width a cover beside the title may take. */
private const val STACK_BESIDE_COVER = 0.36f
