package cx.aswin.boxlore.feature.home.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.feature.home.HeroType
import cx.aswin.boxlore.feature.home.R
import cx.aswin.boxlore.feature.home.SmartHeroItem
import cx.aswin.boxlore.feature.home.logic.HomePlaybackStateLogic

/** What a single hero card shows about playback: whether it offers Pause, says Resume, and its Resume progress. */
internal data class HeroCardState(val pause: Boolean, val resume: Boolean, val progress: HeroProgressState?, val imageUrl: String?)

internal fun heroCardState(item: SmartHeroItem, playingPodcastId: String?, playingEpisodeId: String?, isPlaying: Boolean): HeroCardState {
    val current = HomePlaybackStateLogic.isHeroItemCurrent(
        itemEpisodeId = item.podcast.latestEpisode?.id,
        itemPodcastId = item.podcast.id,
        currentPlayingEpisodeId = playingEpisodeId,
        currentPlayingPodcastId = playingPodcastId,
    )
    val pause = isPlaying && current
    val progress = HomeHeroStyle.progress(item.podcast)
    return HeroCardState(
        pause = pause,
        resume = item.type == HeroType.RESUME || current,
        progress = if (item.type == HeroType.RESUME && progress > 0f) HeroProgressState(progress, pause) else null,
        imageUrl = heroArtworkUrl(item.podcast, showFirst = item.type == HeroType.SPOTLIGHT),
    )
}

/** Why the card is here, for new episodes and chart or trending picks: "New episode", "#3 in India", "Trending in Comedy". */
@Composable
internal fun heroReason(item: SmartHeroItem): String? {
    if (item.type == HeroType.RESUME) return null
    if (item.type != HeroType.SPOTLIGHT) return heroStateLabel(item.label).takeIf { it.isNotBlank() }
    return when (val context = remember(item.label, item.podcast.genre) { heroSpotlightContext(item.label, item.podcast.genre) }) {
        is HeroSpotlightContext.Rank -> stringResource(R.string.home_hero_rank_number, context.number) + " " +
            stringResource(R.string.home_hero_rank_market, heroMarketName(context.market))
        is HeroSpotlightContext.Genre -> stringResource(R.string.home_hero_trending_in_genre, context.name)
        is HeroSpotlightContext.General -> heroStateLabel(context.label)
    }
}

/** "1h 10m left" on Resume cards, "1h 10m" on new episodes; null on Spotlight cards and when the length is unknown. */
@Composable
internal fun heroTime(item: SmartHeroItem): String? {
    if (item.type == HeroType.SPOTLIGHT) return null
    val resume = item.type == HeroType.RESUME
    val time = HomeHeroStyle.minutes(item.podcast, resume)?.let { heroDurationText(it) } ?: return null
    return if (resume) stringResource(R.string.home_hero_remaining, time) else time
}

/**
 * What a time may say, fullest first: "98h 39m left", "98h 39m", then whole hours once minutes hardly
 * matter ("99h"), so even a very long episode has a time that fits. Empty when the length is unknown.
 */
@Composable
internal fun heroTimeOptions(podcast: Podcast, resume: Boolean): List<String> {
    val minutes = HomeHeroStyle.minutes(podcast, resume) ?: return emptyList()
    val length = heroDurationText(minutes)
    val hours = if (minutes >= HeroLongMinutes) heroDurationText((minutes + 30) / 60 * 60) else null
    return listOfNotNull(if (resume) stringResource(R.string.home_hero_remaining, length) else null, length, hours).distinct()
}

/** From ten hours a time may drop its minutes. */
private const val HeroLongMinutes = 600

/** The card's one-line facts, fullest first, for a chip, badge or line that may be too narrow for all of them. */
@Composable
internal fun heroFacts(item: SmartHeroItem): List<String> {
    val reason = heroReason(item)
    val times = if (item.type == HeroType.SPOTLIGHT) emptyList() else heroTimeOptions(item.podcast, item.type == HeroType.RESUME)
    val rank = (remember(item.label, item.podcast.genre) { heroSpotlightContext(item.label, item.podcast.genre) } as? HeroSpotlightContext.Rank)
        ?.takeIf { item.type == HeroType.SPOTLIGHT }
    val number = rank?.let { stringResource(R.string.home_hero_rank_number, it.number) }
    // A genre's name can be any length; the word before it is enough where it doesn't fit.
    val trending = if (item.type == HeroType.SPOTLIGHT && rank == null && reason != null) stringResource(R.string.home_hero_trending) else null
    return (listOfNotNull(if (reason != null && times.isNotEmpty()) "$reason · ${times.first()}" else null) + times.ifEmpty { listOfNotNull(reason) } + listOfNotNull(number ?: trending)).distinct()
}

/** The show's (or publisher's) name, after why the card is here so a long name can't push that off the line. */
@Composable
internal fun heroSupportingLine(item: SmartHeroItem): String =
    listOfNotNull(heroReason(item), heroSupportingName(item).takeIf { it.isNotBlank() }).joinToString(" · ")

/**
 * What Play says, fullest first: with [withTime] "Resume · 1h 10m left", then only "1h 10m left" where
 * that is too long, then "Resume". A narrower button keeps the time over the verb, as its icon already says play.
 */
@Composable
internal fun heroActionOptions(item: SmartHeroItem, pause: Boolean, resume: Boolean, withTime: Boolean): List<String> {
    val label = heroActionLabel(item, pause, resume)
    if (pause || item.podcast.latestEpisode == null) return listOf(label)
    // "Play latest" is long in some languages; "Play" is enough where it doesn't fit.
    if (item.type == HeroType.SPOTLIGHT) return listOf(label, stringResource(if (resume) R.string.home_hero_resume else R.string.home_hero_play)).distinct()
    if (!withTime) return listOf(label)
    // A new episode paused part-way says Resume; its length is no longer what is left.
    val time = heroTime(item)?.takeIf { item.type == HeroType.RESUME || !resume } ?: return listOf(label)
    return if (item.type == HeroType.RESUME) listOf("$label · $time", time, label) else listOf("$label · $time", label)
}
