package cx.aswin.boxlore.feature.explore.lore

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import kotlin.math.abs

/**
 * How one question's own part of the page moves while the page turns: the question leaves before the
 * next arrives, while its episode's cover keeps its place and its words roll the way the finger goes.
 * [way] leads to this question from the one on screen, null for the one on screen itself; [stays]
 * says whether the question a turn leads to has its episode in the same place.
 */
@Stable
internal class LoreMotion(
    private val stage: LoreDeckStage,
    private val way: LoreWay?,
    /** How far this question is turned over to its hint, 0 to 1. */
    val over: () -> Float,
    private val stays: (LoreWay) -> Boolean,
) {
    /** How much of the question, and of a hint on its other side, shows. */
    fun question(): Float = if (way == null) stage.leaving() else stage.arriving(way)

    /** Whether the page has turned towards this question at all. */
    fun isInView(): Boolean = way == null || stage.turn() * way.sign > 0f

    /** The cover: the next one fades in over this one, which stays whole under it. */
    val cover: Modifier = Modifier.graphicsLayer { alpha = coverShown() }

    /** Words beside the cover. They fill their place, so one question's never touch another's on the way through. */
    val words: Modifier = Modifier.clipToBounds().graphicsLayer {
        alpha = wordsShown()
        translationY = wordsShift() * size.height
    }

    /** Words under the cover, which all move by the [travel] of the column below it; these start [above] pixels into it. */
    fun wordsBelow(travel: Dp, above: () -> Int = { 0 }): Modifier = Modifier
        .drawWithContent { clipRect(top = -above().toFloat(), bottom = size.height + travel.toPx()) { this@drawWithContent.drawContent() } }
        .graphicsLayer {
            alpha = wordsShown()
            translationY = wordsShift() * travel.toPx()
        }

    /** What is behind this question's text now: the turning page, or its own in a page that grows. */
    fun ground(own: LorePalette): Color = if (way != null && stage.growsFrom() != null) own.ground else stage.ground()

    private fun coverShown(): Float = when {
        grows() -> if (way == null) 1f else stage.revealed()
        !stays() -> question()
        way == null -> 1f
        else -> loreEase(turned())
    }

    /** The two share the middle of the turn, so there are always words to read. */
    private fun wordsShown(): Float = when {
        grows() -> if (way == null) 1f else stage.revealed()
        !stays() -> question()
        way == null -> 1f - turned() * turned()
        else -> 1f - (1f - turned()) * (1f - turned())
    }

    /** In heights of their place: 0 in it, 1 just under it, -1 just over it. */
    private fun wordsShift(): Float = if (grows() || !stays()) 0f else (way?.sign ?: 0) - stage.swiped().coerceIn(-1f, 1f)

    private fun turned(): Float = abs(stage.swiped()).coerceAtMost(1f)

    /** Whether the next page grows out of its button, over this one. */
    private fun grows(): Boolean = stage.growsFrom() != null

    private fun stays(): Boolean = when {
        way != null -> stays(way)
        stage.turn() == 0f -> true
        else -> stays(if (stage.turn() > 0f) LoreWay.Next else LoreWay.Back)
    }
}

/** The questions the buttons can belong to: the one on screen and those a swipe away. */
@Immutable
internal class LoreButtonTurn(private val stage: LoreDeckStage, val before: LoreCardLook?, val current: LoreCardLook, val after: LoreCardLook?) {
    /** 0 on the question on screen, 1 on the next, -1 on the one before. */
    fun turn(): Float = stage.turn().coerceIn(-1f, 1f)

    /** How far the buttons are on their way to the next question's colours and shapes. */
    fun amount(): Float = loreEase(abs(turn()))

    /** The question the page is turning to, null at the end of the deck. */
    fun target(): LoreCardLook? = if (turn() < 0f) before else after

    fun colour(of: (LorePalette) -> Color): Color = stage.colour(of)

    /** The page after the last question has buttons of its own, so these make way for them. */
    fun shown(): Float = if (turn() != 0f && target() == null) stage.fading() else 1f
}
