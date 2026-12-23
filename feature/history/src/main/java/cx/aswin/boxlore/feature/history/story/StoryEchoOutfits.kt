package cx.aswin.boxlore.feature.history.story

/** What Echo wears on each card: dressed for what it is about. */
internal object StoryEchoOutfits {
    @Suppress("CyclomaticComplexMethod") // One line for each kind of insight.
    fun of(card: StoryCard, story: MonthStory): EchoOutfit {
        val insight = story.insights.firstOrNull { it.card == card } ?: return if (card == StoryCard.SHARE) EchoOutfit.CELEBRATE else EchoOutfit.HELLO
        val genre = StoryLogic.genreOutfit(story.echo.genreOf[insight.shows.firstOrNull()?.podcastId])
        return when (insight) {
            is StoryInsight.Changed -> StoryLogic.genreOutfit(insight.main.name).or(genre).or(EchoOutfit.HOURGLASS)
            is StoryInsight.ShowIs -> of(insight, genre)
            is StoryInsight.Compared -> of(insight, genre)
            is StoryInsight.Binge -> if (insight.times?.lateNight == true) EchoOutfit.NIGHT else genre.or(EchoOutfit.HOURGLASS)
            is StoryInsight.DayParts -> StoryLogic.partOutfit(insight.second.part)
            is StoryInsight.DayClock -> StoryLogic.partOutfit(insight.part)
            is StoryInsight.Week -> if (insight.weekend || insight.day != null) EchoOutfit.DAYTIME else EchoOutfit.BUSINESS
            is StoryInsight.Length -> EchoOutfit.HOURGLASS
            is StoryInsight.Milestone -> EchoOutfit.TROPHY
            is StoryInsight.Tried -> EchoOutfit.CELEBRATE
            is StoryInsight.OneShow, is StoryInsight.Holds, is StoryInsight.BigDay -> genre.or(EchoOutfit.TROPHY)
            is StoryInsight.WentQuiet, is StoryInsight.Nearly -> genre
        }
    }

    private fun of(insight: StoryInsight.ShowIs, genre: EchoOutfit): EchoOutfit = when (insight.role) {
        ShowRole.CLOCK -> insight.month.part?.let(StoryLogic::partOutfit) ?: genre
        ShowRole.TO_THE_END -> genre.or(EchoOutfit.TROPHY)
        ShowRole.FOUND -> genre.or(EchoOutfit.CELEBRATE)
        else -> genre
    }

    private fun of(insight: StoryInsight.Compared, genre: EchoOutfit): EchoOutfit = when (insight.kind) {
        ComparedKind.GENRE -> StoryLogic.genreOutfit(insight.genre).or(genre)
        ComparedKind.FINISH_RATE -> if (insight.more) EchoOutfit.TROPHY else EchoOutfit.HELLO
        ComparedKind.SHOW_COUNT -> if (insight.more) EchoOutfit.CELEBRATE else genre
        ComparedKind.EPISODE_LENGTH, ComparedKind.FRESH, ComparedKind.USUAL -> EchoOutfit.HOURGLASS
    }

    /** This outfit, or [otherwise] when a genre has none of its own. */
    private fun EchoOutfit.or(otherwise: EchoOutfit): EchoOutfit = if (this == EchoOutfit.HELLO) otherwise else this
}
