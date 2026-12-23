package cx.aswin.boxlore.feature.history.story

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import cx.aswin.boxlore.core.designsystem.echo.EchoAccents

/** The colours one card is drawn in. */
@Immutable
internal data class StoryColors(
    val background: Color,
    val text: Color,
    /** The show names in its headline. */
    val names: Color,
    /** What the card is about: its number, the days or episodes that count, the listener's own bar. */
    val accent: Color,
    val onAccent: Color,
    /** Everything the accent stands out from. */
    val track: Color,
    val onTrack: Color,
    val bubble: StoryBubbleColors,
    val echo: EchoAccents,
)

/** The colours a card can come in: some cards have their own, the others take one that neither neighbour has. */
internal enum class StoryTone {
    CONTAINER,
    DUSK,
    VIVID,
    GREEN,
    INK,
    SLATE,
    PALE,
    PRIMARY,
    ;

    fun of(palette: StoryPalette): StoryColors {
        val onDark = StoryBubbleColors(palette.onContainer, palette.deep, palette.vivid)
        val onLight = StoryBubbleColors(palette.onPrimary, palette.onContainer, palette.onGreen)
        return when (this) {
            CONTAINER -> StoryColors(palette.container, palette.onContainer, palette.onGreen, palette.primary, palette.onPrimary, palette.dusk, palette.onContainer, onDark, palette.echoOwn)
            DUSK -> StoryColors(palette.dusk, palette.onContainer, palette.onGreen, palette.primary, palette.onPrimary, palette.container, palette.onContainer, onDark, palette.echoOwn)
            VIVID -> StoryColors(palette.vivid, Color.White, palette.onGreen, palette.onGreen, palette.greenInk, palette.bands[2], Color.White, onDark, palette.echoOnVivid)
            GREEN -> StoryColors(palette.green, palette.onGreen, palette.paleBar, palette.onGreen, palette.greenInk, palette.greenTrack, palette.onGreen, StoryBubbleColors(palette.onGreen, palette.greenInk, palette.vivid), palette.echoOnGreen)
            INK -> StoryColors(palette.ink, palette.onContainer, palette.onGreen, palette.primary, palette.onPrimary, palette.nightFrom, palette.onContainer, onDark, palette.echoOwn)
            SLATE -> StoryColors(palette.slate, palette.onSlate, palette.onGreen, palette.onGreen, palette.greenInk, palette.slateInk, palette.onSlate, StoryBubbleColors(palette.onSlate, palette.slateInk, palette.vivid), palette.echoOwn)
            PALE -> StoryColors(palette.pale, palette.deep, palette.vivid, palette.vivid, Color.White, palette.paleBar, palette.deep, onLight, palette.echoOwn)
            PRIMARY -> StoryColors(palette.primary, palette.onPrimary, palette.onGreen, palette.onPrimary, Color.White, palette.podium, palette.onPrimary, onLight, palette.echoOwn)
        }
    }

    internal companion object {
        /** The cards drawn for one colour; the others take whichever their neighbours leave. */
        private fun fixed(card: StoryCard): StoryTone? = when (card) {
            StoryCard.OPENING -> CONTAINER
            StoryCard.CHANGED, StoryCard.LENGTH, StoryCard.DAY_PARTS -> DUSK
            StoryCard.ONE_SHOW -> VIVID
            StoryCard.BINGE -> INK
            StoryCard.WEEK -> SLATE
            StoryCard.WENT_QUIET, StoryCard.NEARLY -> PALE
            StoryCard.SHARE -> PRIMARY
            else -> null
        }

        private val FREE = listOf(GREEN, PALE, DUSK, VIVID, SLATE, INK)

        /** A colour for each of [cards], in their order: the least used so far that neither neighbour has. */
        fun of(cards: List<StoryCard>): List<StoryTone> {
            val tones = cards.map(::fixed).toMutableList()
            for (index in tones.indices) {
                if (tones[index] != null) continue
                val beside = setOf(tones.getOrNull(index - 1), tones.getOrNull(index + 1))
                tones[index] = FREE.filterNot { it in beside }.minBy { tone -> tones.count { it == tone } }
            }
            return tones.filterNotNull()
        }
    }
}
