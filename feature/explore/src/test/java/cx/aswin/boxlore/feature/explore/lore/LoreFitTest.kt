package cx.aswin.boxlore.feature.explore.lore

import android.app.Application
import androidx.compose.foundation.ScrollState
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The rule that no question is ever cut off, run on awkward questions in the app's own font. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LoreFitTest {
    private val context = RuntimeEnvironment.getApplication()
    private val type = LoreType.create(
        TextMeasurer(createFontFamilyResolver(context), Density(DENSITY, 1f), LayoutDirection.Ltr, cacheSize = 0),
        DENSITY,
        context,
        roundness = 100f,
    )

    private fun fit(question: String, frame: LoreFrame, scale: Float): LoreFit =
        type.fitter.fit(LoreSlide.of("q", question), LoreTextScale(scale, scale), frame::room)

    @Test
    fun `every question clears its shape, whole, on every window and text size`() {
        val problems = Questions.flatMap { question -> Frames.flatMap { (name, frame) -> Scales.flatMap { problems(question, name, frame, it) } } }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    private fun problems(question: String, name: String, frame: LoreFrame, scale: Float): List<String> {
        val slide = LoreSlide.of("q", question)
        val found = when (val fit = fit(question, frame, scale)) {
            is LoreFit.Inside -> insideProblems(slide, fit, scale)
            is LoreFit.OnPage -> onPageProblems(slide, fit, frame, scale)
        }
        return found.map { "$name x$scale '$question': $it" }
    }

    private fun insideProblems(slide: LoreSlide, fit: LoreFit.Inside, scale: Float): List<String> = buildList {
        val reach = fit.side / 2f
        val ink = inkOf(slide.word)
        val wordHeight = fit.word.size * (ink.above + ink.below)
        fun clears(width: Float, top: Float, height: Float) = slide.look.outline.holds((width / 2 + CLEAR) / reach, top / reach, (top + height) / reach)
        if (!clears(fit.word.width, fit.wordTop, wordHeight)) add("word touches the edge")
        if (fit.wordTop + wordHeight > fit.questionTop && slide.rest.isNotEmpty()) add("word overlaps the question")
        fit.lines.widths.forEachIndexed { row, width ->
            if (!clears(width, fit.questionTop + row * fit.lines.lineHeight, fit.lines.lineHeight)) add("line $row touches the edge")
        }
        if (fit.lines.splitsWord) add("a word is split")
        if (fit.questionSize < SMALLEST * scale - 0.01f) add("question is only ${fit.questionSize}")
    }

    private fun onPageProblems(slide: LoreSlide, fit: LoreFit.OnPage, frame: LoreFrame, scale: Float): List<String> = buildList {
        if (fit.word == null && fit.text != slide.sentence) add("the first word is missing")
        if (fit.word != null && fit.text != slide.rest) add("the question is not whole")
        if (fit.lines.widths.any { it > frame.pageWidth + 1f }) add("a line runs off the page")
        if (fit.questionSize < SMALLEST * scale - 0.01f) add("question is only ${fit.questionSize}")
        val room = frame.room(scale)
        val shape = if (fit.word == null) 0f else fit.side + PAGE_GAP
        val source = if (room.sourceHeight > 0f) PAGE_SOURCE_ABOVE + room.sourceHeight + PAGE_SOURCE_BELOW else 0f
        if (!fit.scrolls && shape + fit.lines.height + source > room.pageHeight) add("runs over the buttons without scrolling")
    }

    @Test
    fun `ordinary questions sit inside the shape on phones and tablets`() {
        for (question in Questions.take(REAL)) {
            for (name in listOf("phone", "small phone", "tablet", "upright tablet", "fold")) {
                assertTrue("$name '$question'", fit(question, Frames.getValue(name), 1f) is LoreFit.Inside)
            }
        }
    }

    @Test
    fun `larger phone text never makes a question smaller`() {
        for (question in Questions) {
            for ((name, frame) in Frames) {
                val sizes = Scales.map { fit(question, frame, it).questionSize }
                assertEquals("$name '$question'", sizes.sorted(), sizes)
            }
        }
    }

    private fun answer(look: LoreLook, hint: String, frame: LoreFrame, scale: Float): LoreAnswerFit =
        requireNotNull(type.answers.fit(LoreSlide("q", look.name, "happens next?", look, hint), LoreTextScale(scale, scale), frame::room))

    @Test
    fun `every hint clears its shape and the way back, on every window and text size`() {
        val problems = LoreLook.entries.flatMap { look ->
            Hints.flatMap { hint ->
                Frames.filterValues { it.opens }.flatMap { (name, frame) ->
                    Scales.flatMap { scale -> hintProblems(look, answer(look, hint, frame, scale), frame, scale).map { "$name x$scale $look '${hint.take(20)}': $it" } }
                }
            }
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    private fun hintProblems(look: LoreLook, fit: LoreAnswerFit, frame: LoreFrame, scale: Float): List<String> = buildList {
        val smallest = (if (fit is LoreAnswerFit.Inside) SMALLEST_HINT else SMALLEST_HINT_ON_PAGE) * scale
        if (fit.lines.size < smallest - 0.01f) add("hint is only ${fit.lines.size}")
        if (fit.lines.splitsWord && fit.lines.size > smallest + 0.01f) add("a word is split")
        val room = frame.room(scale)
        when (fit) {
            is LoreAnswerFit.Inside -> {
                val reach = fit.side / 2f
                fit.lines.widths.forEachIndexed { row, width ->
                    val top = fit.top + row * fit.lines.lineHeight
                    if (!look.outline.holds((width / 2 + CLEAR) / reach, top / reach, (top + fit.lines.lineHeight) / reach)) add("line $row touches the edge")
                }
                if (fit.top + fit.lines.height > reach - room.backHeight) add("runs under the way back")
            }
            is LoreAnswerFit.OnPage -> {
                val source = if (fit.showsSource) PAGE_SOURCE_ABOVE + room.answerSource + PAGE_SOURCE_BELOW else 0f
                if (!fit.scrolls && room.backHeight + PAGE_GAP + fit.lines.height + source > room.pageHeight) add("runs over the buttons without scrolling")
            }
        }
    }

    @Test
    fun `the longest hint Lore writes never has to scroll, and sits in the shape on phones`() {
        for (look in LoreLook.entries) {
            for ((name, frame) in Frames.filterValues { it.opens }) {
                for (scale in Scales) {
                    val fit = answer(look, LONGEST_HINT, frame, scale)
                    assertFalse("$name x$scale $look", fit is LoreAnswerFit.OnPage && fit.scrolls)
                }
            }
            assertTrue("$look", answer(look, LONGEST_HINT, Frames.getValue("phone"), 1f) is LoreAnswerFit.Inside)
        }
        assertNull(type.answers.fit(LoreSlide.of("q", "Why?", answer = " "), LoreTextScale(1f, 1f), Frames.getValue("phone")::room))
    }

    @Test
    fun `a first word leads its row in history only while it is as large as the rest of its question`() {
        val leading = { word: String, textSize: Float -> type.words.inBadge(LoreSlide.of("id", "$word is it?", LoreLook.Why), 88f, textSize) }
        for (word in listOf("Why", "How", "What", "Throughout", "Otorhinolaryngologists")) {
            for (textSize in listOf(18f, 23.4f, 27f, 36f, 54f)) {
                leading(word, textSize)?.let { (fit, _) -> assertTrue("$word at $textSize is ${fit.size}", fit.size >= textSize) }
            }
        }
        assertTrue("short words lead at normal text", listOf("Why", "How", "What").all { leading(it, 18f) != null })
        assertNull("too long for the shape", leading("Otorhinolaryngologists", 18f))
    }

    @Test
    fun `only a question set on the page moves with its scroll`() {
        val scroll = ScrollState(40)
        fun scene(frame: String, scale: Float): LoreScene {
            val slide = LoreSlide.of("q", Questions.first())
            return LoreScene.of(slide, slide.look.palette(dark = false), Frames.getValue(frame), LoreTextScale(scale, scale), type, Density(DENSITY, 1f), mirrored = false)
        }
        val onPage = scene("split screen", 2f)
        val inside = scene("phone", 1f)
        assertTrue(onPage.fit is LoreFit.OnPage && inside.fit is LoreFit.Inside)
        assertEquals(40f, onPage.scrolledBy(scroll), 0f)
        assertEquals(0f, inside.scrolledBy(scroll), 0f)
    }

    private companion object {
        const val DENSITY = 2f

        /** The least space kept between a letter and the shape's edge. */
        const val CLEAR = 6f
        const val SMALLEST = 20f
        const val SMALLEST_HINT = 18f
        const val SMALLEST_HINT_ON_PAGE = 16f

        /** Lore's hints are one sentence of at most 24 words. */
        const val LONGEST_HINT = "Follow the engineers who spent thirteen years untangling one faulty relay, and discover how a single forgotten switch left fifty million people without any electricity."
        val Hints = listOf(
            LONGEST_HINT,
            "Uncover the shocking 1960s experiment where identical twins were separated at birth.",
            "Discover how memory and attention shape the places we call home.",
            "Counterintuitive psychopharmacological misunderstandings fundamentally transformed twentieth-century institutions.",
            "Listen.",
        )
        const val REAL = 7
        val Scales = listOf(1f, 1.15f, 1.3f, 1.5f, 2f)
        val Frames = mapOf(
            "phone" to LoreFrame(412f, 768f, 54f),
            "small phone" to LoreFrame(360f, 620f, 54f),
            "split screen" to LoreFrame(412f, 330f, 54f),
            "sideways phone" to LoreFrame(860f, 320f, 54f),
            "fold" to LoreFrame(840f, 660f, 54f),
            "upright tablet" to LoreFrame(720f, 1_230f, 54f),
            "tablet" to LoreFrame(1_190f, 760f, 54f),
        )

        /** Seven live questions, then made-up ones chosen to be awkward. */
        val Questions = listOf(
            "Can killing babies save the world?",
            "Who survived a metal rod being blown through their brain?",
            "Why were twins secretly separated at birth?",
            "How did Krakatoa’s eruption affect the entire planet?",
            "Is reality just an illusion created by our brains?",
            "What kind of bizarre experiments have scientists conducted in the name of science?",
            "Did human consciousness really only emerge 3,000 years ago?",
            "Why did counterintuitive neuroscientific discoveries fundamentally transform twentieth-century psychotherapeutic institutions?",
            "What mysterious extraterrestrial circumstances convinced distinguished astrophysicists that civilizations communicate electromagnetically?",
            "How do otorhinolaryngologists distinguish temporomandibular abnormalities?",
            "Where did unidentified archaeologists accidentally rediscover Mesopotamian administrative correspondence?",
            "When will semiconductors be thermodynamically unsustainable?",
            "Does overwhelming responsibility psychologically strengthen counterproductive perfectionism among schoolteachers?",
            "Are we alone?",
            "Is it?",
            "Whatever happened to Amelia Earhart?",
            "Shouldn’t governments regulate cryptocurrencies internationally?",
            "Throughout history, which civilizations disappeared overnight?",
            "1,000 years from now, will anyone remember us?",
            "Warum verschwanden Donaudampfschifffahrtsgesellschaftskapitäne ausgerechnet während der Weltwirtschaftskrise?",
            "Why?",
        )
    }
}
