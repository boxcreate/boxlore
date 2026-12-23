package cx.aswin.boxlore.feature.history.story

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Show names inside the story's sentences have their own colour. */
class StoryNamesTest {
    private val mint = Color(0xFFD0EFE3)

    @Test
    fun `only the show's name is coloured, wherever it stands`() {
        // "It" is also a word of the sentence: only the name itself counts.
        val sentence = StoryNames.read("It ended, and ${StoryNames.mark("It")} did the rest.")

        assertEquals("It ended, and It did the rest.", sentence.text)
        val span = StoryNames.colored(sentence, mint).spanStyles.single()
        assertEquals(mint, span.item.color)
        assertEquals("It did", sentence.text.substring(span.start, span.end + 4))
    }

    @Test
    fun `a sentence without a show keeps one colour`() {
        val sentence = StoryNames.read("Tech lost 14 hours.")

        assertEquals("Tech lost 14 hours.", sentence.text)
        assertTrue(StoryNames.colored(sentence, mint).spanStyles.isEmpty())
    }

    @Test
    fun `brackets in a sentence from the resources mark the words to colour`() {
        val sentence = StoryNames.readBrackets("You’re a [midnight] listener")

        assertEquals("You’re a midnight listener", sentence.text)
        val span = StoryNames.colored(sentence, mint).spanStyles.single()
        assertEquals("midnight", sentence.text.substring(span.start, span.end))
        assertTrue(StoryNames.colored(StoryNames.readBrackets("You listen all day"), mint).spanStyles.isEmpty())
    }

    @Test
    fun `marking a name doesn't make echo's line too long`() {
        val name = "x".repeat(66)
        assertEquals(StoryNames.mark(name) + " ok.", StoryEchoLines.choose(listOf("{show} ok."), listOf("Usual."), 0, mapOf("show" to StoryNames.mark(name))))
    }

    @Test
    fun `names read on their card in every theme colour`() {
        val themes = listOf(0xFF5145D8 to 0xFF397B6D, 0xFFB3261E to 0xFF7D5260, 0xFF386A20 to 0xFF386667, 0xFF8B5000 to 0xFF55633A, 0xFF006493 to 0xFF65587B)
        for ((primary, tertiary) in themes) {
            val palette = StoryPalette.forTheme(primary.toInt(), tertiary.toInt(), dark = false)
            for (tone in StoryTone.entries) {
                // Headlines and big numbers are large and bold: 3 to 1. Echo's bubble and the small words are not: 4.5 to 1.
                val colors = tone.of(palette)
                val background = if (tone == StoryTone.PRIMARY) palette.ink else colors.background
                assertTrue("$tone headline", contrast(colors.names, background) >= 3f)
                assertTrue("$tone number", contrast(colors.onAccent, colors.accent) >= 3f)
                assertTrue("$tone words", contrast(colors.text, colors.background) >= 4.5f)
                assertTrue("$tone bubble", contrast(colors.bubble.names, colors.bubble.background) >= 4.5f)
                // What counts stands out from what doesn't.
                assertTrue("$tone accent", contrast(colors.accent, colors.track) >= 1.8f)
            }
        }
    }

    private fun contrast(a: Color, b: Color): Float {
        val (light, dark) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (light + 0.05f) / (dark + 0.05f)
    }
}
