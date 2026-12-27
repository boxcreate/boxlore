package cx.aswin.boxlore.feature.home.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.core.prefs.HeroCardStyle
import cx.aswin.boxlore.core.testing.TestFixtures
import cx.aswin.boxlore.feature.home.HeroType
import cx.aswin.boxlore.feature.home.SmartHeroItem
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Every hero style with the words that break layouts: titles and show names far longer than the card, one
 * unbroken word, times past 100 hours or unknown, longer translations, large text, right to left and narrow
 * cards. Whatever the words, the title, show and time stay on the card and clear of Play, Play stays a
 * full target, and a time is shown whole or not at all, never cut mid-number.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w900dp-h1500dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HeroTextEdgeCasesTest {
    @get:Rule val composeRule = createComposeRule()

    private data class Case(
        val style: String,
        val words: Words,
        val width: Int = 320,
        val scale: Float = 1f,
        val locale: Locale = Locale.ENGLISH,
        val rtl: Boolean = false,
        val collection: Boolean = false,
        val type: HeroType = HeroType.RESUME,
    )

    private data class Words(val title: String, val show: String, val minutes: Int, val progress: Float = 0.02f)

    private val case = mutableStateOf(Case(HeroCardStyle.COVER, LONG))

    @Test
    fun `single cards hold any words`() = check(
        HeroCardStyle.entries.flatMap { style ->
            listOf(LONG, UNBROKEN, TINY, SPACELESS).map { Case(style, it) } +
                listOf(1.3f, 2f).map { Case(style, LONG, width = 288, scale = it) } +
                listOf(Locale.GERMAN, Locale.FRENCH, Locale("es"), Locale("pt", "BR")).map { Case(style, LONG, width = 288, scale = 1.3f, locale = it) } +
                Case(style, LONG, rtl = true) +
                listOf(HeroType.JUMP_BACK_IN, HeroType.SPOTLIGHT).map { Case(style, LONG, scale = 1.3f, locale = Locale.GERMAN, type = it) }
        },
    )

    @Test
    fun `collection cards hold any words`() = check(
        HeroCardStyle.entries.flatMap { style ->
            listOf(LONG, UNBROKEN).map { Case(style, it, collection = true) } +
                Case(style, LONG, width = 288, scale = 1.3f, locale = Locale.GERMAN, collection = true) +
                Case(style, LONG, rtl = true, collection = true)
        },
    )

    @Test
    fun `Play says as much as fits and screen readers always hear it all`() {
        render()
        val expected = mapOf(
            Case(HeroCardStyle.COVER, Words("Title", "Show", 30, 0.5f)) to "Resume · 15m left",
            // Too long for the button: the time alone, then the verb alone.
            Case(HeroCardStyle.COVER, LONG) to "98h 39m left",
            Case(HeroCardStyle.COVER, LONG, width = 288, scale = 2f) to "Resume",
            // Unknown lengths never show an empty or zero time.
            Case(HeroCardStyle.COVER, TINY) to "Resume",
            Case(HeroCardStyle.COVER, Words("Title", "Show", 30), type = HeroType.JUMP_BACK_IN) to "Play · 30m",
        )
        expected.forEach { (next, label) ->
            show(next)
            assertEquals("$next", label, layout("home_hero_play_label").layoutInput.text.text)
        }
        show(Case(HeroCardStyle.COVER, LONG, width = 288, scale = 2f))
        // The card a 320dp phone shows still fits the whole verb at twice the text size.
        show(Case(HeroCardStyle.COVER, LONG, width = 232, scale = 2f))
        assertFalse("Resume is cut", cutsShort(composeRule.onNodeWithTag("home_hero_play_label", useUnmergedTree = true).fetchSemanticsNode()))
        val spoken = composeRule.onNodeWithTag("home_hero_play").fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)
        assertEquals(listOf("Resume · 98h 39m left"), spoken)
    }

    private fun check(cases: List<Case>) {
        render()
        val failures = cases.flatMap { next ->
            show(next)
            (if (next.collection && next.style != HeroCardStyle.MARQUEE) collectionFailures() else singleFailures()).map { "$next: $it" }
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    private fun singleFailures(): List<String> {
        val card = bounds("edge_card")
        val play = bounds("home_hero_play")
        val words = nodes("home_hero_title", "home_hero_supporting_name", "home_hero_context", "home_hero_play_label", "home_hero_duration", "home_hero_collection_position")
        return buildList {
            if (play.width < 48f || play.height < 48f) add("Play is $play")
            if (case.value.style != HeroCardStyle.BIG_PLAY && !card.holds(play)) add("Play $play leaves the card $card")
            if (nodes("home_hero_title").isEmpty()) add("no title")
            if (case.value.collection) addAll(pickerFailures(card))
            words.forEach { addAll(wordFailures(it, card, play)) }
        }
    }

    /** A collection that shows one episode at a time always offers another, however narrow the card or large the text. */
    private fun pickerFailures(card: Rect): List<String> {
        val covers = (1 until 4).filter { nodes("home_hero_collection_$it").isNotEmpty() }.map { bounds("home_hero_collection_$it") }
        return if (covers.isEmpty()) listOf("no other episode to pick") else covers.filter { !card.holds(it) || it.width < 48f || it.height < 48f }.map { "a waiting cover is $it" }
    }

    /** A line of words stays on the card and clear of Play, and never cuts a time short. */
    private fun wordFailures(node: SemanticsNode, card: Rect, play: Rect): List<String> {
        val tag = node.config[SemanticsProperties.TestTag]
        val box = Rect(node.positionInRoot, node.size.toSize())
        val onPlay = tag == "home_hero_play_label"
        // A round Play sits beside the context line, inside its box.
        val besidePlay = tag == "home_hero_context" && case.value.style in ROUND_PLAY
        val saysTime = onPlay || textOf(node).any(Char::isDigit)
        return buildList {
            if (!card.holds(box)) add("$tag $box leaves the card $card")
            if (!onPlay && !besidePlay && box.overlaps(play)) add("$tag $box is under Play $play")
            if (tag in TIMES && saysTime && cutsShort(node)) add("$tag is cut: ${textOf(node)}")
        }
    }

    private fun collectionFailures(): List<String> {
        val card = bounds("edge_card")
        return (0 until 4).flatMap { index ->
            val tag = "home_hero_collection_$index"
            val tile = bounds(tag)
            val play = bounds("${tag}_play")
            buildList {
                if (!card.holds(tile)) add("tile $index $tile leaves the card $card")
                if (play.width < 48f || play.height < 48f || !card.overlaps(play)) add("Play $index is $play")
                nodes("${tag}_title", "${tag}_time").forEach { node ->
                    val box = Rect(node.positionInRoot, node.size.toSize())
                    val name = node.config[SemanticsProperties.TestTag]
                    if (!card.holds(box)) add("$name $box leaves the card $card")
                    if (box.height < 8f) add("$name has no room: $box")
                    // Headline's line ends with the show's name, which may be cut; its time leads.
                    if (name.endsWith("_time") && case.value.style != HeroCardStyle.HEADLINE && cutsShort(node)) add("$name is cut: ${textOf(node)}")
                }
            }
        }
    }

    private fun show(next: Case) {
        case.value = next
        composeRule.waitForIdle()
    }

    private fun render() = composeRule.setContent {
        val current = case.value
        val base = LocalContext.current
        val configuration = Configuration(LocalConfiguration.current).apply { setLocale(current.locale) }
        val localized = remember(current.locale) { base.createConfigurationContext(configuration) }
        CompositionLocalProvider(
            LocalDensity provides Density(1f, current.scale),
            LocalConfiguration provides configuration,
            LocalContext provides localized,
            LocalLayoutDirection provides if (current.rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
        ) {
            BoxLoreTheme(dynamicColor = false) {
                val height = if (current.style == HeroCardStyle.MARQUEE) marqueeHeroHeight() else homeHeroHeight()
                Box(Modifier.width(current.width.dp).height(height).testTag("edge_card")) { Card(current) }
            }
        }
    }

    @Composable
    private fun Card(current: Case) {
        val idle = HeroPlayingState(null, null, isPlaying = false)
        if (current.collection) {
            val items = List(4) { podcast(current.words, it) }
            val title = heroCollectionTitle(HeroGridMode.Resume)
            when (current.style) {
                HeroCardStyle.MARQUEE -> MarqueeCollectionCard(items, title, HeroGridMode.Resume, false, {}, {}, null, null, false)
                HeroCardStyle.BLOCK -> HeroGridCard(items, title, HeroGridMode.Resume, {})
                else -> HeroStyleCollection(current.style, items, HeroGridMode.Resume, {}, {}, idle)
            }
            return
        }
        val label = if (current.type == HeroType.SPOTLIGHT) "Trending in a genre with a remarkably long name" else "NEW EPISODE"
        val show = podcast(current.words, 0)
        val item = SmartHeroItem(current.type, if (current.type == HeroType.SPOTLIGHT) show.copy(title = current.words.title) else show, label, show.latestEpisode?.title)
        val next = List(3) { MarqueeNext(it + 1, null, "Next $it") }
        when (current.style) {
            HeroCardStyle.MARQUEE -> MarqueeHeroCard(item, {}, {}, null, null, false, next, {})
            else -> HeroStyleCard(current.style, item, {}, {}, idle)
        }
    }

    private fun podcast(words: Words, index: Int): Podcast = TestFixtures.podcast(id = "show-$index", title = words.show, artist = words.show, imageUrl = "").copy(
        latestEpisode = TestFixtures.episode(id = "e$index", title = words.title, podcastId = "show-$index").copy(duration = words.minutes * 60),
        resumeProgress = words.progress,
        genre = "Society & Culture, Documentary",
    )

    private fun nodes(vararg tags: String): List<SemanticsNode> = tags.flatMap { composeRule.onAllNodesWithTag(it, useUnmergedTree = true).fetchSemanticsNodes() }

    private fun bounds(tag: String): Rect = composeRule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().let { Rect(it.positionInRoot, it.size.toSize()) }

    private fun layout(tag: String): TextLayoutResult = layoutOf(composeRule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode())

    private fun layoutOf(node: SemanticsNode): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        composeRule.runOnIdle { node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results) }
        return results.first()
    }

    private fun textOf(node: SemanticsNode) = layoutOf(node).layoutInput.text.text

    /** Whether the text ends in "…" or runs past its own box. */
    private fun cutsShort(node: SemanticsNode): Boolean = layoutOf(node).let { it.isLineEllipsized(it.lineCount - 1) || it.hasVisualOverflow }

    private fun Rect.holds(other: Rect): Boolean = other.left >= left - 1f && other.top >= top - 1f && other.right <= right + 1f && other.bottom <= bottom + 1f

    private companion object {
        val LONG = Words(
            "Episode 1,204: Everything you always wanted to know about the deep ocean, the people who map it, the machines that go there and what it all means for the rest of us, part three of four (extended cut)",
            "The Extraordinarily Long Podcast Name That Never Seems To End, With Two Hosts And A Guest",
            minutes = 6039,
        )
        val UNBROKEN = Words("Rindfleischetikettierungsüberwachungsaufgabenübertragungsgesetz", "Donaudampfschifffahrtsgesellschaftskapitän", minutes = 634, progress = 0.97f)
        val TINY = Words("Hi", "X", minutes = 0, progress = 0.4f)
        val SPACELESS = Words("深海について知りたかったことのすべてと地図を作る人々そして私たちにとっての意味第三部", "日本語の番組", minutes = 125, progress = 0.5f)

        /** Styles whose Play is a disc: a text box beside it may touch the disc's square corner. */
        val ROUND_PLAY = setOf(HeroCardStyle.TIDE)

        /** What must never be cut: Play's label, and any time or rank, as a wrong number is worse than none. */
        val TIMES = setOf("home_hero_context", "home_hero_play_label", "home_hero_duration")
    }
}
