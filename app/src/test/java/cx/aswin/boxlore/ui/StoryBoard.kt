package cx.aswin.boxlore.ui

import cx.aswin.boxlore.core.model.ListeningHistoryItem
import cx.aswin.boxlore.feature.history.insights.DayPart
import cx.aswin.boxlore.feature.history.story.BingeEpisode
import cx.aswin.boxlore.feature.history.story.BingeTimes
import cx.aswin.boxlore.feature.history.story.ChangeGroup
import cx.aswin.boxlore.feature.history.story.ChangeKind
import cx.aswin.boxlore.feature.history.story.ComparedKind
import cx.aswin.boxlore.feature.history.story.FinishedShow
import cx.aswin.boxlore.feature.history.story.LengthEpisode
import cx.aswin.boxlore.feature.history.story.MonthStory
import cx.aswin.boxlore.feature.history.story.PartLead
import cx.aswin.boxlore.feature.history.story.ShowMonth
import cx.aswin.boxlore.feature.history.story.ShowRole
import cx.aswin.boxlore.feature.history.story.StoryEchoFacts
import cx.aswin.boxlore.feature.history.story.StoryInsight
import cx.aswin.boxlore.feature.history.story.StoryShow
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** A December story with every card there is, so tests can open any of them. */
internal object StoryBoard {
    private const val MINUTE = 60_000L
    private const val HOUR = 60 * MINUTE
    private val night = LocalDate.of(2026, 12, 4)

    private fun show(id: String, name: String, hours: Double) = StoryShow(id, name, "https://images.example.invalid/$id.png", (hours * HOUR).toLong())

    private val vergecast = show("vc", "The Vergecast", 10.0)
    private val waveform = show("wf", "Waveform: The MKBHD Podcast", 7.4)
    private val conspiracy = show("ct", "Conspiracy Theories", 7.4)
    private val desiCrime = show("dc", "The Desi Crime Podcast", 3.9)
    private val sherlock = show("sh", "Sherlock Holmes Short Stories", 15.9)
    private val history = show("rh", "The Rest Is History", 5.0)

    private val tech = ChangeGroup("Technology", (31.1 * HOUR).toLong(), (17.4 * HOUR).toLong(), listOf(vergecast, waveform))
    private val crime = ChangeGroup("True Crime", (11.3 * HOUR).toLong(), (11.3 * HOUR).toLong(), listOf(conspiracy, desiCrime))
    private val rest = ChangeGroup(null, (6.5 * HOUR).toLong(), (2.1 * HOUR).toLong(), emptyList())
    private val fiction = ChangeGroup("Fiction", 37 * MINUTE, (15.9 * HOUR).toLong(), listOf(sherlock))

    private val parts = listOf(
        "The Adventure of the Speckled Band", "A Scandal in Bohemia", "The Red-Headed League", "The Naval Treaty: Part One", "The Naval Treaty: Part Two",
        "The Greek Interpreter: Part One", "The Greek Interpreter: Part Two", "The Naval Treaty: Part Three", "Silver Blaze", "The Final Problem",
    ).zip(listOf(27, 24, 26, 34, 27, 26, 20, 32, 34, 32)) { title, minutes -> BingeEpisode(title, title, minutes * MINUTE) }

    private val left = ListeningHistoryItem(
        episodeId = "pompeii",
        podcastId = "rh",
        episodeTitle = "Pompeii: The Last Days of a Roman City, and the People Who Never Left It",
        episodeImageUrl = null,
        podcastImageUrl = null,
        episodeAudioUrl = null,
        podcastName = "The Rest Is History",
        progressMs = 29 * MINUTE,
        durationMs = 48 * MINUTE,
        isCompleted = false,
        isLiked = false,
        lastPlayedAt = 0L,
    )

    private fun at(hour: Int, minute: Int): Long = night.atTime(hour, minute).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun lengths(minutes: List<Int>, played: List<Float>) = minutes.zip(played) { length, share -> LengthEpisode(length * MINUTE, share, share >= 0.9f) }

    private val firstWeeks = (1..18).filter { it % 5 != 0 }.map { LocalDate.of(2026, 12, it) }

    private val roles = ShowRole.entries.map { role ->
        val month = ShowMonth(
            show = if (role == ShowRole.CLOCK) desiCrime else sherlock,
            count = 20,
            episodes = List(20) { if (role == ShowRole.TO_THE_END || it % 6 == 0) 1f else 0.1f + it % 5 * 0.15f },
            days = firstWeeks,
            listenedDays = 20,
            parts = listOf(0.02f, 0.05f, 0.05f, 0.88f),
            otherParts = listOf(0.1f, 0.12f, 0.12f, 0.66f),
            fresh = List(20) { (it > 1) == (role == ShowRole.DAY_ONE) },
            away = LocalDate.of(2026, 10, 14),
        )
        StoryInsight.ShowIs(0.6f, role, month)
    }

    private val compared = mapOf(
        ComparedKind.FINISH_RATE to (0.82f to 0.62f),
        ComparedKind.GENRE to (0.55f to 0.09f),
        ComparedKind.EPISODE_LENGTH to (71f to 46f),
        ComparedKind.FRESH to (0.31f to 0.78f),
        ComparedKind.SHOW_COUNT to (16f to 5f),
        ComparedKind.USUAL to (47f * HOUR to 61f * HOUR),
    ).map { (kind, numbers) -> StoryInsight.Compared(0.5f, kind, numbers.first, numbers.second, listOf(vergecast, waveform, sherlock, conspiracy, desiCrime, history), "Technology".takeIf { kind == ComparedKind.GENRE }) }

    private val insights = listOf(
        StoryInsight.Changed(0.9f, ChangeKind.TOOK_OVER, tech.previousMs + crime.previousMs + rest.previousMs + fiction.previousMs, tech.ms + crime.ms + rest.ms + fiction.ms, listOf(tech, crime, rest, fiction), fiction, tech),
        StoryInsight.OneShow(0.7f, sherlock, listOf(vergecast, conspiracy, waveform, desiCrime), 6, 26 * HOUR),
        StoryInsight.Holds(0.6f, FinishedShow(vergecast, List(8) { 1f } + 0.06f, 8), FinishedShow(waveform, listOf(0.3f, 1f, 0.5f, 0.2f), 1)),
        StoryInsight.Binge(0.8f, sherlock, night, parts, times = BingeTimes(at(1, 41), at(6, 24), inOneGo = true, oneTap = true, lateNight = true)),
        StoryInsight.DayParts(0.7f, PartLead(DayPart.MORNING, vergecast, 14 * HOUR), PartLead(DayPart.NIGHT, sherlock, 20 * HOUR)),
        StoryInsight.Week(0.6f, weekend = true, listOf(40, 25, 30, 20, 55, 290, 260).map { it * MINUTE }, listOf(vergecast)),
        StoryInsight.Length(0.6f, lengths(listOf(12, 18, 22, 25, 28), listOf(1f, 1f, 1f, 1f, 0.4f)), lengths(listOf(90, 75, 66, 58), listOf(1f, 0.3f, 0.2f, 0.1f)), listOf(vergecast)),
        StoryInsight.WentQuiet(0.6f, history, LocalDate.of(2026, 11, 20), left, backSince = false),
        StoryInsight.Nearly(0.35f, history, left),
        StoryInsight.Milestone(0.55f, 100, "The Red-Headed League", sherlock),
        StoryInsight.Tried(0.5f, listOf(sherlock, desiCrime), listOf(conspiracy, history, waveform)),
        StoryInsight.DayClock(0.9f, DayPart.NIGHT, listOf(0.04f, 0.06f, 0.08f, 0.82f), 39 * HOUR, 47 * HOUR, vergecast),
        StoryInsight.BigDay(0.7f, night, List(31) { day -> if (day == 3) 5 * HOUR else (day * 37 % 150) * MINUTE }, sherlock, 11),
    ) + roles + compared

    val story = MonthStory(
        month = YearMonth.of(2026, 12),
        totalMs = 47 * HOUR,
        listenedDays = 20,
        episodes = 47,
        shows = 6,
        previousMonthMs = 50 * HOUR,
        insights = insights,
        echo = StoryEchoFacts("Technology", "Technology", mapOf("vc" to "Technology", "wf" to "Technology", "ct" to "True Crime", "dc" to "True Crime", "sh" to "Fiction", "rh" to "History"), 0.8f),
    )
}
