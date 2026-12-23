package cx.aswin.boxlore.feature.history.story

import cx.aswin.boxlore.feature.history.R
import java.io.File
import java.time.ZoneOffset
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Echo's lines: which situation each card is in, which line it says, and the line arrays themselves. */
class StoryEchoLinesTest {
    private val december = StoryLogic.build(StoryFixtures.december, StoryFixtures.input)!!

    @Test
    fun aSpecialSituationSpeaksOverTheRest() {
        // Nothing played before the month: the first on record, whatever the seed.
        val first = december.copy(isFirst = true)
        (0..40).forEach { seed -> assertEquals(R.array.history_echo_hello_first_big, StoryEchoLines.lines(StoryCard.OPENING, first, seed)) }
        assertEquals(R.array.history_echo_hello_gap, StoryEchoLines.lines(StoryCard.OPENING, december.copy(previousMonthMs = 0L)))
        // A night of listening that ran past bedtime.
        val start = StoryFixtures.night.atTime(1, 41).toInstant(ZoneOffset.UTC).toEpochMilli()
        val timed = StoryLogic.withPlays(december, StoryFixtures.nightPlays(start), ZoneOffset.UTC)
        assertEquals(R.array.history_echo_binge_night, StoryEchoLines.lines(StoryCard.BINGE, timed))
        assertEquals(R.array.history_echo_records_binge, StoryEchoLines.lines(StoryCard.BINGE, december))
    }

    @Test
    fun aGenreSwitchIsOnlyCalledOneWhenTheGenreOnTheCardLeadsNow() {
        val change = december.insight<StoryInsight.Changed>()!!
        fun lines(leading: String) = StoryEchoLines.lines(StoryCard.CHANGED, december.copy(echo = december.echo.copy(leadingGenre = leading, previousLeadingGenre = "Technology")))

        assertEquals(R.array.history_echo_top_genre_changed, lines(change.main.name!!))
        // Fiction grew, but technology still leads: no "took over" line.
        assertEquals(R.array.history_echo_change_usual, lines("Technology"))
    }

    @Test
    fun otherwiseTheSeedPicksAmongTheSituationsThatFit() {
        fun picks(story: MonthStory) = (0 until 120).map { StoryEchoLines.lines(StoryCard.WENT_QUIET, story, it) }.toSet()

        assertEquals(setOf(R.array.history_echo_quiet_usual, R.array.history_echo_top_resume), picks(december))
        // With no episode to go back to, nothing is "on pause".
        val done = december.copy(insights = december.insights.map { if (it is StoryInsight.WentQuiet) it.copy(resume = null) else it })
        assertEquals(setOf(R.array.history_echo_quiet_usual), picks(done))
    }

    @Test
    fun genreLinesNameOnlyTheGenreTheShowIs() {
        assertEquals(EchoOutfit.SCIENCE, StoryEchoLines.lineGenre("Science"))
        assertEquals(EchoOutfit.FICTION, StoryEchoLines.lineGenre("Drama"))
        // Echo dresses these for science and fiction, but the lines would claim what they aren't.
        assertNull(StoryEchoLines.lineGenre("Education"))
        assertNull(StoryEchoLines.lineGenre("Books"))
    }

    @Test
    fun aGenreOnlyLeadsInTheLinesWhenItLedTheMonth() {
        val fiction = StoryInsight.Compared(1f, ComparedKind.GENRE, 0.45f, 0.07f, listOf(StoryShow("sh", "sh", null, 1L)), "Fiction")
        fun lines(leading: String) = (0 until 120).map { StoryEchoLines.lines(StoryCard.GENRE, december.copy(insights = listOf(fiction), echo = december.echo.copy(leadingGenre = leading)), it) }.toSet()

        assertEquals(setOf(R.array.history_echo_top_genre_fiction, R.array.history_echo_genre), lines("Fiction"))
        // Far more fiction than most people, but still less than comedy.
        assertEquals(setOf(R.array.history_echo_genre), lines("Comedy"))
    }

    @Test
    fun aLineWhoseFactIsMissingOrThatRunsLongGivesWay() {
        val lines = listOf("{days} days.", "A {show} line.", "Plain line.")
        val usual = listOf("Usual line.")
        // No days: the next line that fills.
        assertEquals("A Short line.", StoryEchoLines.choose(lines, usual, start = 0, mapOf("show" to "Short")))
        // A show name long enough to overflow the bubble: on to the next.
        assertEquals("Plain line.", StoryEchoLines.choose(lines, usual, start = 1, mapOf("show" to "x".repeat(80))))
        // Nothing in the situation fills: the card's usual lines.
        assertEquals("Usual line.", StoryEchoLines.choose(listOf("{days} days."), usual, start = 0, emptyMap()))
    }

    @Test
    fun placeholderPatternEscapesEveryBraceSoAndroidCanCompileIt() {
        // Regression: Android's regex engine (ICU) threw on the bare "}" of """\{(\w+)}""" as the story
        // opened, crashing the app; the JVM these tests run on accepts it, so check the braces directly.
        val pattern = StoryEchoLines.PLACEHOLDER.pattern
        pattern.forEachIndexed { i, c ->
            if (c == '{' || c == '}') assertTrue(i > 0 && pattern[i - 1] == '\\', "Unescaped '$c' at $i in $pattern")
        }
        assertEquals("Waveform, 3 times", StoryEchoLines.fill("{show}, {count} times", mapOf("show" to "Waveform", "count" to "3")))
        assertEquals("{a b} {}", StoryEchoLines.fill("{a b} {}", mapOf("a" to "x")))
    }

    @Test
    fun placeholdersFillAndASeedLandsEachCardOnItsOwnLine() {
        assertEquals("10 days of listening. I took notes.", StoryEchoLines.fill("{days} days of listening. I took notes.", mapOf("days" to "10")))
        assertEquals("{unknown} stays", StoryEchoLines.fill("{unknown} stays", emptyMap()))
        // A month opening the line gets its capital; inside it stays as the language writes it.
        assertEquals("Novembro, novembro", StoryEchoLines.fill("{previous}, {previous}", mapOf("previous" to "novembro")))
        val picked = StoryCard.entries.map { StoryEchoLines.index(12, seed = 5, card = it) }
        assertTrue(picked.windowed(12).all { it.distinct().size == 12 })
        assertTrue(picked.all { it in 0 until 12 })
        assertEquals(0, StoryEchoLines.index(1, seed = -3, card = StoryCard.SHARE))
    }

    @Test
    fun everyLineArrayIsThereShortCalmAndUsesFactsItsCardHas() {
        val xml = File("src/main/res/values/story_echo_lines.xml").readText()
        val arrays = Regex("""<string-array name="(\w+)">(.*?)</string-array>""", RegexOption.DOT_MATCHES_ALL).findAll(xml).associate { match ->
            match.groupValues[1] to Regex("""<item>(.*?)</item>""").findAll(match.groupValues[2]).map { it.groupValues[1].replace("\\'", "'") }.toList()
        }
        // Every array the picker names exists, and every array is named (StoryEchoLines.kt names them all).
        val named = Regex("""R\.array\.(\w+)""").findAll(File("src/main/java/cx/aswin/boxlore/feature/history/story/StoryEchoLines.kt").readText()).map { it.groupValues[1] }.toSet()
        assertEquals(named, arrays.keys)
        val known = setOf("month", "previous", "days", "hours", "time", "diff", "show", "share", "finished", "episodes", "count", "genre", "previousGenre", "shows", "bigDay", "bigDayTime", "newShare")
        // The usual lines are the last resort, so they only name facts every month has.
        val always = setOf("month", "previous", "time")
        val lines = arrays.values.flatten()
        assertEquals(lines.size, lines.distinct().size, "a line repeats")
        arrays.forEach { (name, items) ->
            assertTrue(items.size in 6..12, name)
            items.forEach { line -> checkLine(name, line, if (name.endsWith("_usual")) always else known) }
        }
        // The other languages have the same arrays, each as long.
        listOf("de", "es", "fr", "pt-rBR").forEach { language ->
            val translated = File("src/main/res/values-$language/story_echo_lines.xml").readText()
            arrays.forEach { (name, items) ->
                val body = Regex("""<string-array name="$name">(.*?)</string-array>""", RegexOption.DOT_MATCHES_ALL).find(translated)?.groupValues?.get(1).orEmpty()
                assertEquals(items.size, Regex("<item>").findAll(body).count(), "$name in $language")
            }
        }
    }

    /** A line is short, calm, and names only [allowed] facts. */
    private fun checkLine(name: String, line: String, allowed: Set<String>) {
        assertTrue(line.length <= 60, "$name: $line")
        assertFalse('!' in line, "$name: $line")
        Regex("""\{(\w+)}""").findAll(line).forEach { assertTrue(it.groupValues[1] in allowed, "$name: ${it.value} isn't allowed") }
    }

    @Test
    fun `echo tells the same hours as the cards`() {
        val minute = 60_000L
        // 42 h 42 min is 43 hours on the opening card, so Echo doesn't say 42.
        assertEquals(43, StoryText.wholeHours((42 * 60 + 42) * minute))
        // A short month is told with its minutes, so a line naming whole hours gives way.
        assertNull(StoryText.wholeHours(220 * minute))
    }
}
