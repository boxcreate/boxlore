package cx.aswin.boxlore.feature.history.story

import androidx.compose.runtime.Immutable

/** One card of a story as it is staged: its colours, and Echo at its foot. */
@Immutable
internal class StoryScene(val card: StoryCard, val colors: StoryColors, val echo: StoryEchoCast) {
    companion object {
        /** Every card of [story] in order. Colours change from card to card, and Echo hops from side to side, clear of the change chart's lowest label. */
        fun of(story: MonthStory, palette: StoryPalette): List<StoryScene> {
            val cards = StoryLogic.cards(story)
            val tones = StoryTone.of(cards)
            var onRight = true
            return cards.mapIndexed { index, card ->
                val colors = tones[index].of(palette)
                onRight = sideFor(card, story) ?: !onRight
                StoryScene(card, colors, StoryEchoStage.cast(StoryEchoOutfits.of(card, story), onRight, colors.echo))
            }
        }

        /** The change chart labels its last band under its thin end: Echo stands under the other. */
        private fun sideFor(card: StoryCard, story: MonthStory): Boolean? {
            val change = story.insight<StoryInsight.Changed>()?.takeIf { card == StoryCard.CHANGED } ?: return null
            return change.main.previousMs <= change.main.ms
        }
    }
}
