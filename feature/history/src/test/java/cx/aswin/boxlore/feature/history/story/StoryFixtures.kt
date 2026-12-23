package cx.aswin.boxlore.feature.history.story

import cx.aswin.boxlore.core.model.ListeningDayEpisode
import cx.aswin.boxlore.core.model.ListeningHistoryItem
import cx.aswin.boxlore.core.model.ListeningPlay
import cx.aswin.boxlore.core.model.ListeningPlayedShow
import java.time.LocalDate
import java.time.YearMonth

/**
 * A listener's November and December: technology gives way to fiction, two shows are finished every
 * time, one night holds ten parts of one show, and a show heard all November stops.
 */
internal object StoryFixtures {
    const val MINUTE = 60_000L
    val december: YearMonth = YearMonth.of(2026, 12)
    val today: LocalDate = LocalDate.of(2027, 1, 2)
    val night: LocalDate = december.atDay(4)

    val played = listOf(
        show("vc", "The Vergecast", "Technology"),
        show("wf", "Waveform", "Technology"),
        show("ct", "Conspiracy Theories", "True Crime,Society"),
        show("dc", "Desi Crime", "True Crime"),
        show("sh", "Sherlock Holmes Short Stories", "Fiction"),
        show("rh", "The Rest Is History", "History"),
    )

    private val november = days(11, 1..15, "vc", 80) + days(11, 1..11, "wf", 60) + days(11, 1..15, "ct", 45) +
        listOf(day(11, 3, "sh", 37)) + days(11, 10..12, "rh", 100) + listOf(day(11, 20, "rh", 29))

    private val decembers = days(12, 6..14, "vc", 70) + days(12, 6..8, "wf", 145) + days(12, 6..10, "ct", 90) + days(12, 11..14, "dc", 55) +
        (0 until 10).map { part -> day(12, 4, "sh", 28, episode = "sh-night-$part").copy(lastListenedAt = part.toLong()) } + days(12, 15..21, "sh", 95)

    val listening = november + decembers

    val history = listening.distinctBy { it.episodeId }.map { row ->
        when (row.episodeId) {
            "vc-12-9" -> item(row, finished = false, progress = 5, duration = 70)
            "rh-11-20" -> item(row, finished = false, progress = 29, duration = 48)
            else -> item(row, finished = row.podcastId != "wf" && row.podcastId != "sh", progress = 40, duration = 60)
        }
    }

    val input = StoryInput(history, listening, played, java.time.ZoneOffset.UTC)

    fun input(listening: List<ListeningDayEpisode>, history: List<ListeningHistoryItem> = emptyList()) = StoryInput(history, listening, played, java.time.ZoneOffset.UTC)

    fun show(id: String, name: String, genre: String?) = ListeningPlayedShow(id, name, "https://art.example/$id.jpg", genre, 0L, 0L)

    fun days(month: Int, range: IntRange, podcastId: String, minutes: Long) = range.map { day(month, it, podcastId, minutes) }

    fun day(month: Int, dayOfMonth: Int, podcastId: String, minutes: Long, episode: String = "$podcastId-$month-$dayOfMonth") = ListeningDayEpisode(
        localDay = LocalDate.of(2026, month, dayOfMonth).toEpochDay(),
        episodeId = episode,
        podcastId = podcastId,
        consumedMs = minutes * MINUTE,
        sessionCount = 1,
        lastListenedAt = 0L,
    )

    fun item(row: ListeningDayEpisode, finished: Boolean, progress: Long, duration: Long) = ListeningHistoryItem(
        episodeId = row.episodeId,
        podcastId = row.podcastId,
        episodeTitle = "Episode ${row.episodeId}",
        episodeImageUrl = null,
        podcastImageUrl = null,
        episodeAudioUrl = null,
        podcastName = played.first { it.podcastId == row.podcastId }.podcastName,
        progressMs = progress * MINUTE,
        durationMs = duration * MINUTE,
        isCompleted = finished,
        isLiked = false,
        lastPlayedAt = row.localDay * 24 * 60 * MINUTE,
    )

    /** The night's plays from [startMs], 28 minutes each with a second between, each started by the queue but the first. */
    fun nightPlays(startMs: Long): List<ListeningPlay> = (0 until 10).map { part ->
        val start = startMs + part * (28 * MINUTE + 1_000L)
        ListeningPlay("sh-night-$part", "sh", start, start + 28 * MINUTE, 28 * MINUTE, completed = true, startedByItself = part > 0)
    }
}
