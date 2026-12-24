package cx.aswin.boxlore.feature.home.components

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.core.model.artworkUrls
import cx.aswin.boxlore.feature.home.HeroType
import cx.aswin.boxlore.feature.home.R
import cx.aswin.boxlore.feature.home.SmartHeroItem
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/**
 * Marquee's Jump back in and New episodes cards: the single card's layout for the chosen episode, with
 * the collection's name and the episode's place in it over the title, and the other episodes' covers
 * beside Play to choose from. While the card is on screen it moves on every 5 seconds; after a tap on a
 * cover it waits 8 seconds, so the listener's choice stays put while they look at it.
 */
@Composable
@Suppress("LongParameterList")
internal fun MarqueeCollectionCard(
    items: List<Podcast>,
    title: String,
    mode: HeroGridMode,
    active: Boolean,
    onCellClick: (Podcast) -> Unit,
    onPlaybackClick: (Podcast) -> Unit,
    currentPlayingPodcastId: String?,
    currentPlayingEpisodeId: String?,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    val display = items.take(4)
    if (display.isEmpty()) return
    var selected by rememberSaveable(display.size) { mutableIntStateOf(0) }
    var touches by remember { mutableIntStateOf(0) }
    val index = selected.coerceIn(0, display.lastIndex)
    val podcast = display[index]
    val allowed = LocalMarqueeAutoAdvance.current && rememberMotionAllowed()
    MarqueeAutoAdvance(running = allowed && active && display.size > 1, touches = touches) { selected = (selected + 1) % display.size }
    val look = rememberMarqueeLook(podcast.imageUrl)
    val item = heroCollectionItem(podcast, mode)
    val state = heroCardState(item, currentPlayingPodcastId, currentPlayingEpisodeId, isPlaying)
    // Clipped: a neighbouring card must never draw over this one.
    Box(modifier.fillMaxSize().clipToBounds().background(look.shade.deep).testTag("home_hero_marquee_collection")) {
        Crossfade(targetState = podcast, label = "marqueeCollectionCover") { shown ->
            Box(Modifier.fillMaxSize()) { MarqueeBackdrop(shown.imageUrl, shown.artworkUrls(), rememberMarqueeLook(shown.imageUrl), coverTag = null) }
        }
        if (active) MarqueeReportTone(look.topContent)
        MarqueeWords(
            item = item,
            state = state,
            shade = look.shade,
            name = { HeroCollectionPlace(title, index, display.size, look.shade.softContent, Modifier.padding(bottom = 4.dp)) },
            onPlayClick = { onPlaybackClick(podcast) },
            onDetailsClick = { onCellClick(podcast) },
            upNext = heroOtherEpisodes(display, index),
            onUpNext = { picked ->
                selected = picked
                touches++
            },
            modifier = Modifier.align(Alignment.BottomStart),
            upNextTag = { "home_hero_collection_$it" },
        )
    }
}

/** A collection's [podcast] as the single card that shows it alone. */
internal fun heroCollectionItem(podcast: Podcast, mode: HeroGridMode): SmartHeroItem = SmartHeroItem(
    if (mode == HeroGridMode.Resume) HeroType.RESUME else HeroType.JUMP_BACK_IN,
    podcast,
    if (mode == HeroGridMode.Resume) "RESUME" else "NEW EPISODE", // hero state keys, worded by heroStateLabel
    description = podcast.latestEpisode?.title,
)

/** The collection's episodes after [index], wrapping round, by cover and title. */
internal fun heroOtherEpisodes(items: List<Podcast>, index: Int): List<MarqueeNext> = (1 until items.size).map { step ->
    val at = (index + step) % items.size
    MarqueeNext(at, items[at].imageUrl, items[at].latestEpisode?.title?.ifEmpty { items[at].title } ?: items[at].title)
}

/** "Jump back in · 1 of 4": the name gives way before the place does. */
@Composable
internal fun HeroCollectionPlace(title: String, index: Int, count: Int, color: Color, modifier: Modifier = Modifier) {
    val place = stringResource(R.string.home_hero_collection_position, index + 1, count)
    val style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = GoogleSansWeight.bold)
    HeroFitLine(listOf(stringResource(R.string.home_hero_collection_summary, title, place), title), style, color, "home_hero_collection_position", modifier)
}

/**
 * Calls [advance] every 5 seconds while [running] and Home is on screen. Once the listener has
 * touched a cover ([touches] above 0, and again each time it changes) it first waits 8 seconds.
 */
@Composable
private fun MarqueeAutoAdvance(running: Boolean, touches: Int, advance: () -> Unit) {
    val currentAdvance by rememberUpdatedState(advance)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(running, touches, lifecycle) {
        if (!running) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var wait = if (touches > 0) MarqueeResumeMillis else MarqueeStripStepMillis
            while (isActive) {
                delay(wait)
                currentAdvance()
                wait = MarqueeStripStepMillis
            }
        }
    }
}

private const val MarqueeResumeMillis = 8_000L
