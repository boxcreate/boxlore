package cx.aswin.boxlore.feature.history.story

/** Echo on the card, dressed for what it is about. */
internal fun StoryCard.echo(story: MonthStory, palette: StoryPalette): StoryEchoCast =
    story.insights.firstOrNull { it.card == this }?.echo(story, palette)
        ?: StoryEchoStage.cast(if (this == StoryCard.SHARE) EchoOutfit.CELEBRATE else EchoOutfit.HELLO, onRight = false, palette.echoOwn)

private fun StoryInsight.echo(story: MonthStory, palette: StoryPalette): StoryEchoCast {
    val genre = StoryLogic.genreOutfit(story.echo.genreOf[shows.firstOrNull()?.podcastId])
    return when (this) {
        is StoryInsight.Changed -> StoryEchoStage.cast(StoryLogic.genreOutfit(main.name).or(genre).or(EchoOutfit.HOURGLASS), onRight = true, palette.echoOwn)
        is StoryInsight.OneShow -> StoryEchoStage.cast(genre.or(EchoOutfit.TROPHY), onRight = true, palette.echoOnVivid)
        is StoryInsight.Finishes -> StoryEchoStage.cast(genre.or(EchoOutfit.TROPHY), onRight = false, palette.echoOnGreen)
        is StoryInsight.Binge -> StoryEchoStage.cast(if (times?.lateNight == true) EchoOutfit.NIGHT else genre.or(EchoOutfit.HOURGLASS), onRight = true, palette.echoOwn)
        is StoryInsight.DayParts -> StoryEchoStage.cast(StoryLogic.partOutfit(second.part), onRight = false, palette.echoOwn)
        is StoryInsight.Week -> StoryEchoStage.cast(if (weekend) EchoOutfit.DAYTIME else EchoOutfit.BUSINESS, onRight = true, palette.echoOwn)
        is StoryInsight.Length -> StoryEchoStage.cast(EchoOutfit.HOURGLASS, onRight = false, palette.echoOwn)
        is StoryInsight.WentQuiet -> StoryEchoStage.cast(genre, onRight = false, palette.echoOwn)
    }
}

/** This outfit, or [otherwise] when a genre has none of its own. */
private fun EchoOutfit.or(otherwise: EchoOutfit): EchoOutfit = if (this == EchoOutfit.HELLO) otherwise else this
