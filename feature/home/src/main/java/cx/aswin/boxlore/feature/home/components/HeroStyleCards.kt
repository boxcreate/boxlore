package cx.aswin.boxlore.feature.home.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.core.prefs.HeroCardStyle
import cx.aswin.boxlore.feature.home.R
import cx.aswin.boxlore.feature.home.SmartHeroItem

/** The single-episode card of a carousel [style]; styles with their own hero (Marquee, Lineup) are not among them. */
@Composable
@Suppress("LongParameterList")
internal fun HeroStyleCard(
    style: String,
    item: SmartHeroItem,
    onClick: () -> Unit,
    onArrowClick: () -> Unit,
    playing: HeroPlayingState,
    modifier: Modifier = Modifier,
) {
    val (podcastId, episodeId, isPlaying) = playing
    when (style) {
        HeroCardStyle.BLOCK -> BlockHeroColors(item.podcast.imageUrl) { HeroCard(item, onClick, onArrowClick, podcastId, episodeId, isPlaying, modifier) }
        HeroCardStyle.DUOTONE -> DuotoneHeroCard(item, onClick, onArrowClick, podcastId, episodeId, isPlaying, modifier)
        HeroCardStyle.HALO -> HaloHeroCard(item, onClick, onArrowClick, podcastId, episodeId, isPlaying, modifier)
        HeroCardStyle.TIDE -> TideHeroCard(item, onClick, onArrowClick, podcastId, episodeId, isPlaying, modifier)
        HeroCardStyle.HEADLINE -> HeadlineHeroCard(item, onClick, onArrowClick, podcastId, episodeId, isPlaying, modifier)
        HeroCardStyle.BIG_PLAY -> BigPlayHeroCard(item, onClick, onArrowClick, podcastId, episodeId, isPlaying, modifier)
        HeroCardStyle.SHAPES -> ShapesHeroCard(item, onClick, onArrowClick, podcastId, episodeId, isPlaying, modifier)
        else -> CoverHeroCard(item, onClick, onArrowClick, podcastId, episodeId, isPlaying, modifier)
    }
}

/** The Jump back in or New episodes card of a carousel [style]; Block's own needs the carousel, so its callers draw it. */
@Composable
@Suppress("LongParameterList")
internal fun HeroStyleCollection(
    style: String,
    items: List<Podcast>,
    mode: HeroGridMode,
    onCellClick: (Podcast) -> Unit,
    onPlaybackClick: (Podcast) -> Unit,
    playing: HeroPlayingState,
    modifier: Modifier = Modifier,
) {
    val title = heroCollectionTitle(mode)
    val (podcastId, episodeId, isPlaying) = playing
    when (style) {
        HeroCardStyle.DUOTONE -> DuotoneHeroGridCard(items, title, mode, onCellClick, onPlaybackClick, podcastId, episodeId, isPlaying, modifier)
        HeroCardStyle.HALO -> HaloHeroGridCard(items, title, mode, onCellClick, onPlaybackClick, podcastId, episodeId, isPlaying, modifier)
        HeroCardStyle.TIDE -> TideHeroGridCard(items, title, mode, onCellClick, onPlaybackClick, podcastId, episodeId, isPlaying, modifier)
        HeroCardStyle.HEADLINE -> HeadlineHeroGridCard(items, title, mode, onCellClick, onPlaybackClick, podcastId, episodeId, isPlaying, modifier)
        HeroCardStyle.BIG_PLAY -> BigPlayHeroGridCard(items, title, mode, onCellClick, onPlaybackClick, podcastId, episodeId, isPlaying, modifier)
        HeroCardStyle.SHAPES -> ShapesHeroGridCard(items, title, mode, onCellClick, onPlaybackClick, podcastId, episodeId, isPlaying, modifier)
        else -> CoverHeroGridCard(items, title, mode, onCellClick, onPlaybackClick, podcastId, episodeId, isPlaying, modifier)
    }
}

@Composable
internal fun heroCollectionTitle(mode: HeroGridMode): String =
    stringResource(if (mode == HeroGridMode.Resume) R.string.home_hero_resume_collection else R.string.home_hero_new_collection)
