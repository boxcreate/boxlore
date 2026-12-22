package cx.aswin.boxlore.feature.briefing

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberUpdatedState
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

    /** Each story's top among the stories as they stand, then the end of the last one. */
    var tops: IntArray = IntArray(1)
    var gap: Int = 0

    /** The stories' top in the scrolled content, or null before they are placed. */
    fun top(): Float? {
        val from = scroller?.takeIf { it.isAttached } ?: return null
        val to = line?.takeIf { it.isAttached } ?: return null
        return from.localPositionOf(to, Offset.Zero).y
    }

    /** Where [story]'s title stands now. */
    fun placedTop(story: Int): Float? = top()?.let { it + tops[story.coerceIn(0, tops.lastIndex)] }

    /** The stories with something showing in [scroll]. */
    fun shownIn(scroll: BriefingStoryScroll): IntRange {
        val top = top() ?: return IntRange.EMPTY
        val from = scroll.state.value + scroll.topInset
        val to = scroll.state.value + scroll.state.viewportSize - scroll.bottomInset
        val first = (0 until tops.lastIndex).firstOrNull { top + tops[it + 1] > from } ?: return IntRange.EMPTY
        return first..((first until tops.lastIndex).lastOrNull { top + tops[it] < to } ?: first)
    }

    /** Where [story]'s title ends up once every story above it has closed. */
    fun titleTop(story: Int): Float? = top()?.let { top -> top + (0 until minOf(story, headerHeights.size)).sumOf { headerHeights[it] + gap } }
}

/** A scroller of stories: what covers its top and bottom, in pixels, and whether it holds the [storiesOnly], with the buttons beside it. */
internal class BriefingStoryScroll(val state: ScrollState, val topInset: Int, val bottomInset: Int, val minimumShown: Int, private val storiesOnly: Boolean = false) {
    /** Where to scroll so [titleTop] is clear of the top buttons with some of its text showing, or null when it is already. */
    fun targetFor(titleTop: Float): Int? {
        val first = state.value + topInset
        val last = state.value + state.viewportSize - bottomInset - minimumShown
        if (titleTop >= first && titleTop <= maxOf(last, first)) return null
        return (titleTop - topInset).toInt().coerceAtLeast(0)
    }

    /** The listener has scrolled as far as the stories, which start at [lineTop]; always so when nothing else is in the scroller. */
    fun amongStories(lineTop: Float): Boolean = storiesOnly || state.value > 0 && lineTop < state.value + state.viewportSize / 2f
}

/** Brings [story], which is opening, into view in [scroll], or leaves it alone when it is. */
internal suspend fun BriefingStoriesState.reveal(story: Int, scroll: BriefingStoryScroll) {
    val target = line.titleTop(story)?.let(scroll::targetFor) ?: return
    hold.whileFollowing { scroll.state.animateScrollTo(target, RevealSpring) }
}

/** Puts [story] in view in [scroll] at once, as the stories stand after a change of layout. */
internal suspend fun BriefingStoriesState.restore(story: Int, scroll: BriefingStoryScroll) {
    val target = line.placedTop(story)?.let(scroll::targetFor) ?: return
    hold.whileFollowing { scroll.state.scrollTo(target) }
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
    // The layout can change while this waits, so it asks for the scroller it needs at the end.
    val latest by rememberUpdatedState(scroll)
    LaunchedEffect(stories, current, playing) {
        if (stories.followed == current) return@LaunchedEffect
        while (playing && !stories.hold.mayFollow(System.currentTimeMillis())) delay(HOLD_CHECK_MS)
        val shown = latest
        val among = stories.line.top()?.let(shown::amongStories) == true
        stories.onPlaybackAt(current)
        if (playing && among && stories.follows) stories.reveal(current, shown)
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

    /** Runs one of the page's own moves. */
    suspend fun whileFollowing(move: suspend () -> Unit) {
        following = true
        try {
            move()
        } finally {
            following = false
        }
    }

    /** Whether playback may bring its story into view at [nowMs]. */
    fun mayFollow(nowMs: Long): Boolean = !listenerScrolling && nowMs - listenerScrollEnded >= LISTENER_SCROLL_HOLD_MS
}

private val RevealSpring = spring<Float>(Spring.DampingRatioNoBouncy, 400f)
private const val HOLD_CHECK_MS = 250L

/** After the listener scrolls the stories, playback leaves them alone this long. */
internal const val LISTENER_SCROLL_HOLD_MS = 4_000L
