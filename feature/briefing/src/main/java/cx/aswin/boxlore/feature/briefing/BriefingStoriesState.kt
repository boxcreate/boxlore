package cx.aswin.boxlore.feature.briefing

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import kotlinx.coroutines.delay

/**
 * Which story is open, kept above the page's layouts so it survives turning, folding and resizing.
 * One is open at a time. It follows playback until the listener opens or closes another; Listen,
 * Previous, Next and Play story go back to following.
 */
@Stable
internal class BriefingStoriesState(choice: Int = FOLLOW, followed: Int = 0) {
    private var choice by mutableIntStateOf(choice)

    /** The story playback last opened. */
    var followed by mutableIntStateOf(followed)
        private set

    val hold = StoryFollowHold()

    /** The story line and the scroller it stands in, for working out where a story will be. */
    val line = BriefingLineLayout()

    val follows: Boolean get() = choice == FOLLOW

    /** The open story, or null when the listener closed it. */
    val open: Int? get() = when (choice) {
        FOLLOW -> followed
        CLOSED -> null
        else -> choice
    }

    /** The listener tapped [story] while [current] is the one playback is on. */
    fun toggle(story: Int, current: Int) {
        choice = when {
            open == story -> CLOSED
            story == current -> FOLLOW
            else -> story
        }
        if (story == current) followed = current
    }

    /** Playback is on [story], and the open story follows it from here. */
    fun follow(story: Int) {
        choice = FOLLOW
        followed = story
    }

    /** Playback moved to [story] by itself. */
    fun onPlaybackAt(story: Int) {
        followed = story
    }

    companion object {
        private const val FOLLOW = -1
        private const val CLOSED = -2

        val Saver = listSaver<BriefingStoriesState, Int>(save = { listOf(it.choice, it.followed) }, restore = { BriefingStoriesState(it[0], it[1]) })
    }
}

/** Where the stories stand in their scroller, measured as they are laid out. */
internal class BriefingLineLayout {
    var scroller: LayoutCoordinates? = null
    var line: LayoutCoordinates? = null
    var headerHeights: IntArray = IntArray(0)
    var gap: Int = 0

    /** The stories' top in the scrolled content, or null before they are placed. */
    fun top(): Float? {
        val from = scroller?.takeIf { it.isAttached } ?: return null
        val to = line?.takeIf { it.isAttached } ?: return null
        return from.localPositionOf(to, Offset.Zero).y
    }

    /** Where [story]'s title ends up once every story above it has closed. */
    fun titleTop(story: Int): Float? = top()?.let { top -> top + (0 until minOf(story, headerHeights.size)).sumOf { headerHeights[it] + gap } }
}

/** A scroller of stories: what covers its top and bottom, in pixels. */
internal class BriefingStoryScroll(val state: ScrollState, val topInset: Int, val bottomInset: Int, val minimumShown: Int) {
    /** Where to scroll so [titleTop] is clear of the top buttons with some of its text showing, or null when it is already. */
    fun targetFor(titleTop: Float): Int? {
        val first = state.value + topInset
        val last = state.value + state.viewportSize - bottomInset - minimumShown
        if (titleTop >= first && titleTop <= maxOf(last, first)) return null
        return (titleTop - topInset).toInt().coerceAtLeast(0)
    }

    /** The listener has scrolled as far as the stories, which start at [lineTop]. */
    fun amongStories(lineTop: Float): Boolean = state.value > 0 && lineTop < state.value + state.viewportSize / 2f
}

/** Brings [story] into view in [scroll], or leaves it alone when it is. */
internal suspend fun BriefingStoriesState.reveal(story: Int, scroll: BriefingStoryScroll, animate: Boolean = true) {
    val target = line.titleTop(story)?.let(scroll::targetFor) ?: return
    hold.following = true
    try {
        if (animate) scroll.state.animateScrollTo(target, RevealSpring) else scroll.state.scrollTo(target)
    } finally {
        hold.following = false
    }
}

/**
 * Keeps the open story in step with playback. When it moves on, the next story opens, and comes into
 * view if the listener is among the stories rather than at the buttons above them. Someone reading or
 * scrolling is left alone until they pause.
 */
@Composable
internal fun FollowPlayingStory(stories: BriefingStoriesState, current: Int, playing: Boolean, scroll: BriefingStoryScroll) {
    LaunchedEffect(scroll.state, stories) {
        snapshotFlow { scroll.state.isScrollInProgress }.collect { stories.hold.onScrolling(it, System.currentTimeMillis()) }
    }
    LaunchedEffect(current, playing) {
        if (stories.followed == current) return@LaunchedEffect
        while (playing && !stories.hold.mayFollow(System.currentTimeMillis())) delay(HOLD_CHECK_MS)
        val among = stories.line.top()?.let(scroll::amongStories) == true
        stories.onPlaybackAt(current)
        if (playing && among && stories.follows) stories.reveal(current, scroll)
    }
}

/**
 * When the listener last scrolled the stories. Playback leaves them alone while the listener scrolls
 * and for [LISTENER_SCROLL_HOLD_MS] after; the page's own moves to the playing story don't count.
 */
internal class StoryFollowHold {
    /** True while the page moves to a story by itself. */
    var following = false
    private var listenerScrolling = false
    private var listenerScrollEnded = Long.MIN_VALUE / 2

    /** The stories started ([scrolling]) or stopped scrolling at [nowMs]. */
    fun onScrolling(scrolling: Boolean, nowMs: Long) {
        when {
            scrolling && !following -> listenerScrolling = true
            !scrolling && listenerScrolling -> {
                listenerScrolling = false
                listenerScrollEnded = nowMs
            }
        }
    }

    /** Whether playback may bring its story into view at [nowMs]. */
    fun mayFollow(nowMs: Long): Boolean = !listenerScrolling && nowMs - listenerScrollEnded >= LISTENER_SCROLL_HOLD_MS
}

private val RevealSpring = spring<Float>(Spring.DampingRatioNoBouncy, 400f)
private const val HOLD_CHECK_MS = 250L

/** After the listener scrolls the stories, playback leaves them alone this long. */
internal const val LISTENER_SCROLL_HOLD_MS = 4_000L
