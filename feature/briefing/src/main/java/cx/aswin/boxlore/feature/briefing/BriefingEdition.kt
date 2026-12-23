package cx.aswin.boxlore.feature.briefing

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowOutward
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.analytics.AnalyticsHelper
import cx.aswin.boxlore.core.designsystem.R
import cx.aswin.boxlore.core.designsystem.briefing.BriefingControlsActions
import cx.aswin.boxlore.core.designsystem.briefing.BriefingControlsEnd
import cx.aswin.boxlore.core.designsystem.briefing.BriefingControlsLook
import cx.aswin.boxlore.core.designsystem.briefing.BriefingControlsState
import cx.aswin.boxlore.core.designsystem.briefing.BriefingHead
import cx.aswin.boxlore.core.designsystem.briefing.BriefingHeadSpec
import cx.aswin.boxlore.core.designsystem.briefing.BriefingPlayControls
import cx.aswin.boxlore.core.designsystem.briefing.BriefingPlayIntent
import cx.aswin.boxlore.core.designsystem.briefing.BriefingProgress
import cx.aswin.boxlore.core.designsystem.briefing.BriefingRingWidth
import cx.aswin.boxlore.core.designsystem.briefing.BriefingRoundButtonSize
import cx.aswin.boxlore.core.designsystem.briefing.BriefingTimeline
import cx.aswin.boxlore.core.designsystem.briefing.briefingHeadlineStyle
import cx.aswin.boxlore.core.designsystem.briefing.briefingTextStyle
import cx.aswin.boxlore.core.designsystem.briefing.rememberBriefingPlayIntent
import cx.aswin.boxlore.core.designsystem.layout.boxloreHorizontalSafePadding
import cx.aswin.boxlore.core.designsystem.layout.boxloreReadingColumn
import cx.aswin.boxlore.core.designsystem.servercards.ServerCardSlot
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.model.Briefing
import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.core.model.ServerCardPlace
import kotlinx.coroutines.launch

/** What the page's controls do. */
internal class BriefingPageActions(
    val onRegion: (String) -> Unit,
    /** Play, from a place in the Brief or from where the listener left it. */
    val onPlay: (Briefing, Long?) -> Unit,
    val onPause: () -> Unit,
    val onSeek: (Long) -> Unit,
    val onEpisode: (Episode) -> Unit,
    val onFeedback: () -> Unit,
    val onSources: () -> Unit,
)

/** The page's layout, and the scrolls it keeps while the window changes. */
internal class BriefingPageLayout(
    val mode: BriefingLayoutMode,
    val split: BriefingTwoPaneSplit?,
    /** A phone on its side, or half a tabletop: a smaller head. */
    val short: Boolean,
    /** The page is tall enough to keep the footer under the edition's buttons. */
    val footerAtStart: Boolean,
    /** The page's scroll, or the start pane's in two panes. */
    val pageScroll: ScrollState,
    val storyScroll: ScrollState,
    val padding: PaddingValues,
    /** The picture runs off the top and sides of a phone's screen; elsewhere it is framed. */
    val bleeds: Boolean,
    /** The head's height, for the band that covers the page's top once it has scrolled away. */
    val onHeadMeasured: (Int) -> Unit,
) {
    val top: Dp get() = padding.calculateTopPadding()
    val bottom: Dp get() = padding.calculateBottomPadding()

    val head: BriefingHeadSpec
        get() = when {
            short -> BriefingHeadSpec.ShortPage
            bleeds -> BriefingHeadSpec.Page
            else -> BriefingHeadSpec.FramedPage
        }

    /** Where the top buttons' row starts, on the picture. */
    val barTop: Dp get() = top + if (bleeds) 1.dp else FRAME_TOP + BUTTON_INSET

    /** The band that covers the buttons' row once the head has scrolled away. */
    val bandHeight: Dp get() = barTop + BriefingRoundButtonSize + BriefingRingWidth * 2 + BUTTON_INSET

    /** Lines the headline up with the logo. */
    val textMargin: Dp get() = if (bleeds) 20.dp else FRAME_MARGIN + 12.dp
}

/** A framed picture's space from the pane's sides and from the status bar. */
internal val FRAME_MARGIN = 16.dp
private val FRAME_TOP = 8.dp

/** The space between a framed picture's edges and the buttons on it. */
internal val BUTTON_INSET = 8.dp

/** What the listener is hearing, and what the page's buttons do about it. */
private class BriefingListening(val progress: BriefingProgress, val intent: BriefingPlayIntent, val play: (Long?) -> Unit, val seek: (Long) -> Unit)

@Composable
internal fun BriefingEditionContent(state: BriefingUiState.Success, stories: BriefingStoriesState, layout: BriefingPageLayout, actions: BriefingPageActions) {
    val briefing = state.briefing
    val listening = rememberListening(state, stories, actions)
    val texts = remember(briefing, state.chapters) { BriefingStoryTexts(briefing, state.chapters, briefingStoryParagraphs(briefing.script)) }
    val scroll = rememberStoryScroll(layout)
    StoriesFollowPlayback(stories, listening, scroll)
    KeepPlaceAcrossLayouts(stories, layout, scroll)
    val header: @Composable ColumnScope.() -> Unit = {
        BriefingHeadBlock(state.selectedRegion, briefing.date, layout)
        BriefingHeadline(briefing.title, layout)
        BriefingButtons(state, listening, actions)
        BriefingSeekBar(
            listening.progress,
            seekable = state.duration > 0,
            playing = listening.intent.showsPlaying,
            onSeek = listening.seek,
            modifier = Modifier.padding(start = 14.5.dp, top = 6.dp, end = 20.dp),
        )
        ServerCardSlot(ServerCardPlace.BRIEF, Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp))
    }
    val list: @Composable ColumnScope.() -> Unit = { BriefingStoriesBlock(state, texts, listening, stories, scroll, actions) }
    val footer: @Composable ColumnScope.() -> Unit = { BriefingFooter(briefing, actions) }
    if (layout.mode == BriefingLayoutMode.TwoPane) {
        TwoPanes(layout, stories, header, list, footer)
    } else {
        Column(Modifier.fillMaxSize().verticalScroll(layout.pageScroll).testTag("briefingArticle").onPlaced { stories.line.scroller = it }) {
            Column(Modifier.boxloreReadingColumn().boxloreHorizontalSafePadding()) {
                header()
                Spacer(Modifier.height(10.dp))
                Column(Modifier.padding(horizontal = 8.dp)) {
                    list()
                    footer()
                }
            }
            Spacer(Modifier.height(layout.bottom))
        }
    }
}

/** The edition at the start, its stories scrolling beside it. */
@Composable
private fun TwoPanes(layout: BriefingPageLayout, stories: BriefingStoriesState, header: @Composable ColumnScope.() -> Unit, list: @Composable ColumnScope.() -> Unit, footer: @Composable ColumnScope.() -> Unit) {
    val split = layout.split ?: BriefingTwoPaneSplit(BRIEFING_START_PANE_MIN_DP.dp, 24.dp)
    Row(Modifier.fillMaxSize().boxloreHorizontalSafePadding(), horizontalArrangement = Arrangement.spacedBy(split.gap)) {
        Column(Modifier.width(split.start).fillMaxHeight().verticalScroll(layout.pageScroll).testTag(BRIEFING_START_PANE_TAG)) {
            header()
            if (layout.footerAtStart) Column(Modifier.padding(start = 16.dp, top = 8.dp, end = 16.dp)) { footer() }
            Spacer(Modifier.height(layout.bottom))
        }
        Box(Modifier.weight(1f).fillMaxHeight()) {
            Column(
                Modifier.widthIn(max = BRIEFING_STORY_LIST_MAX_DP.dp).fillMaxHeight().verticalScroll(layout.storyScroll).testTag(BRIEFING_STORY_LIST_TAG)
                    .onPlaced { stories.line.scroller = it }.padding(end = BRIEFING_LIST_END_DP.dp),
            ) {
                Spacer(Modifier.height(layout.top + if (layout.short) 6.dp else 16.dp))
                list()
                if (!layout.footerAtStart) footer()
                Spacer(Modifier.height(layout.bottom))
            }
            // Stories pass under the status bar on a strip of page colour, never under its icons.
            Box(Modifier.fillMaxWidth().height(layout.top).background(MaterialTheme.colorScheme.surface))
        }
    }
}

@Composable
private fun rememberListening(state: BriefingUiState.Success, stories: BriefingStoriesState, actions: BriefingPageActions): BriefingListening {
    val briefing = state.briefing
    val timeline = remember(state.chapters, state.duration) { BriefingTimeline(state.chapters, state.duration) }
    val player by rememberUpdatedState(state.currentPosition)
    val intent = rememberBriefingPlayIntent(briefing.region to briefing.date, state.isPlaying, state.isBuffering) { player }
    val finished = !intent.showsPlaying && !intent.isMoving && (state.isCompleted || timeline.isOverAt(state.currentPosition))
    // A place asked for counts from the moment it is asked, so the seek bar never jumps back while the player gets there.
    val started = !finished && (intent.showsPlaying || intent.hasPlayed || intent.isMoving || state.currentPosition > 0)
    val progress = remember(timeline, started, finished, intent) { BriefingProgress(timeline, started, finished) { intent.placeMs(player) } }
    val latest by rememberUpdatedState(actions)
    return remember(progress, briefing) {
        BriefingListening(
            progress = progress,
            intent = intent,
            play = { place ->
                // A finished Brief starts over.
                val from = place ?: 0L.takeIf { progress.finished }
                intent.play(from)
                stories.follow(progress.timeline.storyAt(from ?: progress.placeMs))
                latest.onPlay(briefing, from)
            },
            seek = { place ->
                intent.seek(place)
                latest.onSeek(place)
            },
        )
    }
}

@Composable
private fun rememberStoryScroll(layout: BriefingPageLayout): BriefingStoryScroll {
    val density = LocalDensity.current
    val twoPane = layout.mode == BriefingLayoutMode.TwoPane
    return remember(layout.mode, layout.top, layout.bandHeight, layout.bottom, density) {
        with(density) {
            BriefingStoryScroll(
                state = if (twoPane) layout.storyScroll else layout.pageScroll,
                topInset = (if (twoPane) layout.top + 8.dp else layout.bandHeight + 4.dp).roundToPx(),
                bottomInset = layout.bottom.roundToPx(),
                minimumShown = MINIMUM_STORY_SHOWN.roundToPx(),
                storiesOnly = twoPane,
            )
        }
    }
}

@Composable
private fun StoriesFollowPlayback(stories: BriefingStoriesState, listening: BriefingListening, scroll: BriefingStoryScroll) {
    val current by remember(listening.progress) { derivedStateOf { listening.progress.currentStory } }
    FollowPlayingStory(stories, current, listening.intent.showsPlaying, scroll)
}

/** Where the listener was among the stories, for the next layout. */
private class StoryPlace {
    /** They had scrolled to the stories. */
    var among = false

    /** The first story showing. */
    var first = 0

    /** The open story was showing. */
    var openShown = false
}

/** Turning, folding or resizing into another layout keeps the listener at their story, or at the top if they were there. */
@Composable
private fun KeepPlaceAcrossLayouts(stories: BriefingStoriesState, layout: BriefingPageLayout, scroll: BriefingStoryScroll) {
    val lastMode = remember { arrayOf(layout.mode) }
    val place = remember { StoryPlace() }
    LaunchedEffect(scroll) {
        val changed = lastMode[0] != layout.mode
        lastMode[0] = layout.mode
        val target = when {
            !changed -> null
            place.openShown || stories.hold.following -> stories.open ?: place.first
            place.among -> place.first
            // The story they opened, though they hadn't scrolled.
            stories.follows -> null
            else -> stories.open
        }
        if (target != null) {
            // The new layout has to be placed before its stories have a position.
            withFrameNanos {}
            stories.restore(target, scroll)
        }
        snapshotFlow { scroll.state.value to stories.open }.collect { (value, open) ->
            val shown = stories.line.shownIn(scroll)
            place.among = !shown.isEmpty() && if (layout.mode == BriefingLayoutMode.TwoPane) value > 0 else stories.line.top()?.let(scroll::amongStories) == true
            place.openShown = place.among && open in shown
            if (place.among) place.first = shown.first
        }
    }
}

/** The edition's cover with the logo and the date, behind the page's top buttons. */
@Composable
internal fun BriefingHeadBlock(region: String, date: String, layout: BriefingPageLayout) {
    val frame = if (layout.bleeds) Modifier else Modifier.padding(start = FRAME_MARGIN, top = layout.top + FRAME_TOP, end = FRAME_MARGIN)
    BriefingHead(
        region = region,
        editionDate = date,
        spec = layout.head,
        modifier = Modifier.onSizeChanged { layout.onHeadMeasured(it.height) }.then(frame),
        coverModifier = Modifier.testTag("briefingPageCover"),
        topInset = if (layout.bleeds) layout.top else 0.dp,
    )
}

@Composable
private fun BriefingHeadline(title: String, layout: BriefingPageLayout) {
    Text(
        title,
        Modifier.padding(start = layout.textMargin, top = if (layout.short) 14.dp else 22.dp, end = layout.textMargin).testTag(BRIEFING_HEADLINE_TAG),
        style = if (layout.short) briefingHeadlineStyle(24, 29) else briefingHeadlineStyle(30, 36),
    )
}

@Composable
private fun BriefingButtons(state: BriefingUiState.Success, listening: BriefingListening, actions: BriefingPageActions) {
    val briefing = state.briefing
    val progress = listening.progress
    val hasNext by remember(progress) { derivedStateOf { progress.timeline.nextFrom(progress.placeMs) != null } }
    val hasSources = briefing.sources.isNotEmpty()
    BriefingPlayControls(
        state = BriefingControlsState(progress.started, listening.intent.showsPlaying, state.isBuffering, hasNext, if (hasSources) BriefingControlsEnd.Sources else BriefingControlsEnd.None),
        look = BriefingControlsLook(
            listen = stringResource(R.string.briefing_listen),
            pause = stringResource(R.string.briefing_card_pause),
            resume = stringResource(R.string.briefing_card_resume),
            height = 60.dp,
            textSize = 16,
        ),
        actions = BriefingControlsActions(
            onPlayPause = {
                if (listening.intent.showsPlaying) {
                    AnalyticsHelper.trackDailyBriefingPauseClicked(briefing.region, briefing.date, "briefing_detail")
                    listening.intent.pause()
                    actions.onPause()
                } else {
                    AnalyticsHelper.trackDailyBriefingPlayClicked(briefing.region, briefing.date, "briefing_detail")
                    listening.play(null)
                }
            },
            onPrevious = {
                briefing.track("previous_story_clicked")
                listening.play(progress.timeline.previousFrom(progress.placeMs))
            },
            onNext = {
                progress.timeline.nextFrom(progress.placeMs)?.let { place ->
                    briefing.track("next_story_clicked")
                    listening.play(place)
                }
            },
            onEnd = { openSources(briefing, actions) },
        ),
        modifier = Modifier.padding(start = 16.dp, top = 20.dp, end = 16.dp),
    )
}

@Composable
private fun BriefingStoriesBlock(state: BriefingUiState.Success, texts: BriefingStoryTexts, listening: BriefingListening, stories: BriefingStoriesState, scroll: BriefingStoryScroll, actions: BriefingPageActions) {
    if (state.chapters.isEmpty()) {
        BriefingStoriesPlaceholder(state.chaptersLoading)
        return
    }
    val briefing = state.briefing
    val progress = listening.progress
    val scope = rememberCoroutineScope()
    val playing = listening.intent.showsPlaying
    BriefingStoryLine(
        texts = texts,
        progress = progress,
        playing = playing,
        stories = stories,
        actions = BriefingStoryActions(
            onToggle = { story ->
                stories.toggle(story, progress.currentStory)
                if (stories.open == story) {
                    briefing.track("chapter_clicked", mapOf("chapter_index" to story, "chapter_title" to texts.chapters[story].title, "method" to "click"))
                    scope.launch { stories.reveal(story, scroll) }
                }
            },
            onPlay = { story ->
                val chapter = texts.chapters[story]
                val extra = mapOf("chapter_index" to story, "chapter_title" to chapter.title, "start_time_seconds" to chapter.startTime.toLong())
                if (playing && progress.started && progress.currentStory == story) {
                    briefing.track("story_pause_clicked", extra)
                    listening.intent.pause()
                    actions.onPause()
                } else {
                    briefing.track("story_play_clicked", extra)
                    listening.play(progress.timeline.startOf(story))
                }
            },
            onEpisode = { story, episode ->
                AnalyticsHelper.trackDailyBriefingRelatedEpisodeClicked(
                    region = briefing.region,
                    date = briefing.date,
                    chapterIndex = story,
                    episodeId = episode.id,
                    episodeTitle = episode.title,
                    podcastId = episode.podcastId.orEmpty(),
                    podcastTitle = episode.podcastTitle.orEmpty(),
                )
                actions.onEpisode(episode)
            },
        ),
    )
}

/** Original reporting, the AI note and Report an issue. */
@Composable
private fun BriefingFooter(briefing: Briefing, actions: BriefingPageActions) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.padding(top = 8.dp).fillMaxWidth().background(scheme.surfaceContainer, RoundedCornerShape(32.dp)).padding(6.dp)) {
        if (briefing.sources.isNotEmpty()) {
            Surface(
                onClick = { actions.onSources() },
                shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp, bottomStart = 10.dp, bottomEnd = 10.dp),
                color = scheme.surface,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.briefing_original_reporting), style = briefingTextStyle(16, 22))
                        Text(pluralStringResource(R.plurals.briefing_source_count, briefing.sources.size, briefing.sources.size), color = scheme.onSurfaceVariant, style = briefingTextStyle(13, 18, GoogleSansWeight.regular))
                    }
                    Icon(Icons.Rounded.ArrowOutward, stringResource(R.string.briefing_open_sources), Modifier.size(22.dp))
                }
            }
        }
        Text(stringResource(R.string.briefing_disclaimer), Modifier.padding(start = 16.dp, top = 14.dp, end = 16.dp), color = scheme.onSurfaceVariant, style = briefingTextStyle(13, 19, GoogleSansWeight.regular))
        TextButton(actions.onFeedback, Modifier.padding(horizontal = 4.dp), contentPadding = PaddingValues(horizontal = 12.dp)) {
            Text(stringResource(R.string.briefing_report_issue), color = scheme.onSurface, style = briefingTextStyle(14, 20).copy(textDecoration = TextDecoration.Underline))
        }
    }
}

private fun openSources(briefing: Briefing, actions: BriefingPageActions) {
    briefing.track("sources_sheet_opened", mapOf("sources_count" to briefing.sources.size))
    actions.onSources()
}

private fun Briefing.track(action: String, extra: Map<String, Any> = emptyMap()) = AnalyticsHelper.trackDailyBriefingInteraction(action, region, date, extra)

/** The edition headline's test tag. */
internal const val BRIEFING_HEADLINE_TAG = "briefing_headline"

/** How much of an opened story shows before the page scrolls to show more. */
private val MINIMUM_STORY_SHOWN = 220.dp
