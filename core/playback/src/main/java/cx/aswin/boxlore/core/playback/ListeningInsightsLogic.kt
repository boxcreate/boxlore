package cx.aswin.boxlore.core.playback

import cx.aswin.boxlore.core.analytics.AnalyticsGlossary
import cx.aswin.boxlore.core.database.ListeningInsightsMaintenance
import cx.aswin.boxlore.core.database.ListeningPlayTime
import cx.aswin.boxlore.core.database.ListeningRollupEntity
import cx.aswin.boxlore.core.database.ListeningSessionDao
import cx.aswin.boxlore.core.database.ListeningSessionEntity
import cx.aswin.boxlore.core.database.ListeningSessionValues
import cx.aswin.boxlore.core.model.ListeningInsightSummary
import cx.aswin.boxlore.core.model.ListeningPeriod
import cx.aswin.boxlore.core.model.ListeningTimeBucket
import cx.aswin.boxlore.core.model.ListeningTopShow
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToLong

object ListeningSessionRecordLogic {
    const val MIN_CONSUMED_MS = 5_000L

    /**
     * Sessions stay whole for 400 days (a calendar year and some), so a year in review still has each
     * play's times, output, source and release date; older ones fold into daily summaries.
     */
    const val RETENTION_DAYS = 400L

    data class BuildSessionInput(
        val sessionId: String,
        val episodeId: String,
        val podcastId: String,
        val startedAt: Long,
        val endedAt: Long,
        val consumedMs: Long,
        val completed: Boolean,
        val zoneId: ZoneId = ZoneId.systemDefault(),
        val wallMs: Long? = null,
        val source: String? = null,
        val output: String? = null,
        val episodePublishedAt: Long? = null,
        val deviceId: String? = null,
    )

    fun timeBucketForHour(hour: Int): Int = when (hour) {
        in 5..10 -> 0
        in 11..16 -> 1
        in 17..21 -> 2
        else -> 3
    }

    fun localDay(epochMs: Long, zoneId: ZoneId = ZoneId.systemDefault(),): Long = Instant
        .ofEpochMilli(epochMs)
        .atZone(zoneId)
        .toLocalDate()
        .toEpochDay()

    /** What was heard in each hour of the day: a play across several hours is shared between them by its time in each. */
    fun byHour(plays: List<ListeningPlayTime>, zoneId: ZoneId): List<Long> {
        val hours = DoubleArray(HOURS_IN_DAY)
        plays.forEach { play ->
            var at = play.startedAt
            val span = play.endedAt - play.startedAt
            if (span <= 0L) hours[Instant.ofEpochMilli(at).atZone(zoneId).hour] += play.consumedMs.toDouble()
            while (at < play.endedAt) {
                val next = minOf(nextHour(at, zoneId), play.endedAt)
                hours[Instant.ofEpochMilli(at).atZone(zoneId).hour] += play.consumedMs.toDouble() * (next - at) / span
                at = next
            }
        }
        return hours.map { it.roundToLong() }
    }

    /** When the clock next shows another hour, or is put forward or back: always later than [epochMs]. */
    private fun nextHour(epochMs: Long, zoneId: ZoneId): Long {
        val at = Instant.ofEpochMilli(epochMs)
        val hour = epochMs + HOUR_MS - at.atZone(zoneId).toLocalTime().toNanoOfDay() / NANOS_IN_MS % HOUR_MS
        val change = zoneId.rules.nextTransition(at)?.instant?.toEpochMilli() ?: return hour
        return minOf(hour, change)
    }

    private const val HOUR_MS = 3_600_000L
    private const val NANOS_IN_MS = 1_000_000L
    private const val HOURS_IN_DAY = 24

    fun shouldPersist(consumedMs: Long): Boolean = consumedMs >= MIN_CONSUMED_MS

    fun buildSession(input: BuildSessionInput): ListeningSessionEntity? {
        if (!shouldPersist(input.consumedMs)) return null
        val hour = Instant.ofEpochMilli(input.startedAt).atZone(input.zoneId).hour
        return ListeningSessionEntity(
            sessionId = input.sessionId,
            episodeId = input.episodeId,
            podcastId = input.podcastId,
            startedAt = input.startedAt,
            endedAt = input.endedAt,
            consumedMs = input.consumedMs,
            completed = input.completed,
            localDay = localDay(input.startedAt, input.zoneId),
            timeBucket = timeBucketForHour(hour),
            wallMs = input.wallMs?.takeIf { it > 0L },
            source = input.source,
            output = input.output,
            episodePublishedAt = input.episodePublishedAt,
            deviceId = input.deviceId,
        )
    }

    /**
     * Listening time an advance of [positionAdvanceMs] of audio took at [speed]: the audio played, at its
     * speed, so time spent buffering or paused between position samples never counts.
     */
    fun listenedWallMs(positionAdvanceMs: Long, speed: Float): Long = if (speed > 0f) (positionAdvanceMs / speed).toLong() else positionAdvanceMs

    /**
     * How a play started, as [ListeningSessionEntity.source] stores it: a Lore or Smart Queue play by
     * its queue context, else the analytics glossary's canonical entry point; null when unknown.
     */
    fun playSource(contextType: String?, entryPoint: String?): String? = when (contextType) {
        QueueMath.CONTEXT_TYPE_LORE -> ListeningSessionValues.SOURCE_LORE
        CONTEXT_TYPE_AUTO_FILL -> ListeningSessionValues.SOURCE_SMART_QUEUE
        else -> AnalyticsGlossary.normalizeEntryPoint(entryPoint).takeIf { it != UNKNOWN_ENTRY_POINT }
    }

    /**
     * Whether a play stored with [source] was the queue moving on. The Smart Queue marks its episodes the
     * same however they start, so a reader also checks that the play before ran to its end and that this one
     * followed at once.
     */
    fun startedByItself(source: String?): Boolean = source == ListeningSessionValues.SOURCE_SMART_QUEUE || source == ENTRY_POINT_AUTO_ADVANCE

    /** An episode release date as stored (epoch ms) from a catalog or queue date in seconds or ms; null when unknown. */
    fun releaseDateMs(stored: Long?): Long? = when {
        stored == null || stored <= 0L -> null
        stored < SECONDS_BEFORE_MS_RANGE -> stored * 1_000L
        else -> stored
    }

    fun retentionCutoffEndedAtExclusive(nowMs: Long, zoneId: ZoneId = ZoneId.systemDefault(),): Long {
        val today = Instant.ofEpochMilli(nowMs).atZone(zoneId).toLocalDate()
        val cutoffDay = today.minusDays(RETENTION_DAYS)
        return cutoffDay.atStartOfDay(zoneId).toInstant().toEpochMilli()
    }

    suspend fun persistSessionAndRollUp(
        sessions: ListeningSessionDao,
        maintenance: ListeningInsightsMaintenance,
        session: ListeningSessionEntity,
        nowMs: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ) {
        sessions.upsertSession(session)
        val today = Instant.ofEpochMilli(nowMs).atZone(zoneId).toLocalDate()
        maintenance.rollUpEligibleSessions(
            cutoffEndedAtExclusive = retentionCutoffEndedAtExclusive(nowMs, zoneId),
            todayLocalDay = today.toEpochDay(),
        )
    }

    private const val CONTEXT_TYPE_AUTO_FILL = "AUTO_FILL"
    private const val UNKNOWN_ENTRY_POINT = "unknown"
    private const val ENTRY_POINT_AUTO_ADVANCE = "queue_auto_advance"

    /** Below this a release date is in seconds (it would be 1973 in milliseconds, 5138 in seconds). */
    private const val SECONDS_BEFORE_MS_RANGE = 100_000_000_000L
}

object ListeningInsightsLogic {
    data class PodcastMeta(val name: String, val imageUrl: String?,)

    data class HistoryActivityRow(
        val podcastId: String,
        val podcastName: String,
        val podcastImageUrl: String?,
        val progressMs: Long,
        val durationMs: Long,
        val isCompletedFlag: Boolean,
        val lastPlayedAt: Long,
    )

    data class SummarizeInput(
        val period: ListeningPeriod,
        val sessions: List<ListeningSessionEntity>,
        val rollups: List<ListeningRollupEntity>,
        val historyRows: List<HistoryActivityRow>,
        val historyCompleted: Int,
        val historyInProgress: Int,
        val historyLiked: Int,
        val podcastMetaById: Map<String, PodcastMeta>,
        val today: LocalDate = LocalDate.now(),
        val trackingSinceEpochMs: Long?,
        val zoneId: ZoneId = ZoneId.systemDefault(),
    )

    fun periodStartDay(period: ListeningPeriod, today: LocalDate,): Long? = when (period) {
        ListeningPeriod.DAYS_7 -> today.minusDays(6).toEpochDay()
        ListeningPeriod.DAYS_30 -> today.minusDays(29).toEpochDay()
        ListeningPeriod.DAYS_180 -> today.minusDays(179).toEpochDay()
        ListeningPeriod.ALL -> null
    }

    fun previousPeriodBounds(period: ListeningPeriod, today: LocalDate,): Pair<Long, Long>? {
        val start = periodStartDay(period, today) ?: return null
        val lengthDays =
            when (period) {
                ListeningPeriod.DAYS_7 -> 7L
                ListeningPeriod.DAYS_30 -> 30L
                ListeningPeriod.DAYS_180 -> 180L
                ListeningPeriod.ALL -> return null
            }
        val prevEnd = start - 1
        val prevStart = prevEnd - (lengthDays - 1)
        return prevStart to prevEnd
    }

    fun estimatedMsFromHistoryRow(isCompletedFlag: Boolean, progressMs: Long, durationMs: Long,): Long {
        val completed =
            cx.aswin.boxlore.core.model.ListeningCompletionLogic.isCompleted(
                isCompletedFlag,
                progressMs,
                durationMs,
            )
        return if (completed && durationMs > 0) durationMs else progressMs.coerceAtLeast(0L)
    }

    @Suppress("LongMethod")
    fun summarize(input: SummarizeInput): ListeningInsightSummary {
        val startDay = periodStartDay(input.period, input.today)
        val filteredSessions =
            input.sessions.filter { startDay == null || it.localDay >= startDay }
        val filteredRollups =
            input.rollups.filter { startDay == null || it.localDay >= startDay }
        val filteredHistory =
            input.historyRows.filter { row ->
                val day =
                    Instant
                        .ofEpochMilli(row.lastPlayedAt)
                        .atZone(input.zoneId)
                        .toLocalDate()
                        .toEpochDay()
                startDay == null || day >= startDay
            }

        val totalConsumed =
            filteredSessions.sumOf { it.consumedMs } + filteredRollups.sumOf { it.consumedMs }
        val sessionCount =
            filteredSessions.size + filteredRollups.sumOf { it.sessionCount }

        val estimatedLibraryMs =
            filteredHistory.sumOf {
                estimatedMsFromHistoryRow(it.isCompletedFlag, it.progressMs, it.durationMs)
            }

        val morning =
            filteredSessions.filter { it.timeBucket == 0 }.sumOf { it.consumedMs } +
                filteredRollups.sumOf { it.morningMs }
        val afternoon =
            filteredSessions.filter { it.timeBucket == 1 }.sumOf { it.consumedMs } +
                filteredRollups.sumOf { it.afternoonMs }
        val evening =
            filteredSessions.filter { it.timeBucket == 2 }.sumOf { it.consumedMs } +
                filteredRollups.sumOf { it.eveningMs }
        val night =
            filteredSessions.filter { it.timeBucket == 3 }.sumOf { it.consumedMs } +
                filteredRollups.sumOf { it.nightMs }

        val peakBucket =
            listOf(
                ListeningTimeBucket.MORNING to morning,
                ListeningTimeBucket.AFTERNOON to afternoon,
                ListeningTimeBucket.EVENING to evening,
                ListeningTimeBucket.NIGHT to night,
            ).maxByOrNull { it.second }
                ?.takeIf { it.second > 0 }
                ?.first

        val previousConsumed =
            previousPeriodBounds(input.period, input.today)?.let { (prevStart, prevEnd) ->
                input.sessions.filter { it.localDay in prevStart..prevEnd }.sumOf { it.consumedMs } +
                    input.rollups.filter { it.localDay in prevStart..prevEnd }.sumOf { it.consumedMs }
            } ?: 0L

        val sessionActiveDays =
            (
                filteredSessions.map { it.localDay } +
                    filteredRollups.map { it.localDay }
                ).toSet()
        val historyActiveDays =
            filteredHistory
                .map {
                    Instant
                        .ofEpochMilli(it.lastPlayedAt)
                        .atZone(input.zoneId)
                        .toLocalDate()
                        .toEpochDay()
                }.toSet()
        val activeDays = if (sessionActiveDays.isNotEmpty()) sessionActiveDays else historyActiveDays
        val streak = computeStreak(activeDays, input.today.toEpochDay())

        val longestRaw = filteredSessions.maxOfOrNull { it.consumedMs } ?: 0L
        val average =
            if (sessionCount > 0) totalConsumed / sessionCount else 0L

        val preciseTop = topShowByConsumed(filteredSessions, filteredRollups, input.podcastMetaById)
        val topShow = preciseTop ?: topShowByHistoryPlays(filteredHistory)

        val hasEnoughData = sessionCount > 0 || totalConsumed > 0L

        val dailyActivity =
            buildDailyActivity(
                hasEnoughData = hasEnoughData,
                filteredSessions = filteredSessions,
                filteredRollups = filteredRollups,
                filteredHistory = filteredHistory,
                startDay = startDay,
                today = input.today,
                zoneId = input.zoneId,
            )

        return ListeningInsightSummary(
            period = input.period,
            trackingSinceEpochMs = input.trackingSinceEpochMs,
            totalConsumedMs = totalConsumed,
            previousPeriodConsumedMs = previousConsumed,
            estimatedLibraryMs = estimatedLibraryMs,
            completedCount = input.historyCompleted,
            inProgressCount = input.historyInProgress,
            likedCount = input.historyLiked,
            sessionCount = sessionCount,
            averageSessionMs = average,
            longestSessionMs = longestRaw,
            streakDays = streak,
            activeDaysInPeriod = activeDays.size,
            peakBucket = peakBucket,
            morningMs = morning,
            afternoonMs = afternoon,
            eveningMs = evening,
            nightMs = night,
            topShow = topShow,
            dailyActivity = dailyActivity,
            hasEnoughData = hasEnoughData,
        )
    }

    fun buildDailyActivity(
        hasEnoughData: Boolean,
        filteredSessions: List<ListeningSessionEntity>,
        filteredRollups: List<ListeningRollupEntity>,
        filteredHistory: List<HistoryActivityRow>,
        startDay: Long?,
        today: LocalDate,
        zoneId: ZoneId,
    ): List<cx.aswin.boxlore.core.model.ListeningDayActivity> {
        val totals = mutableMapOf<Long, Long>()
        if (hasEnoughData) {
            filteredSessions.forEach { row ->
                totals[row.localDay] = (totals[row.localDay] ?: 0L) + row.consumedMs
            }
            filteredRollups.forEach { row ->
                totals[row.localDay] = (totals[row.localDay] ?: 0L) + row.consumedMs
            }
        } else {
            filteredHistory.forEach { row ->
                val day =
                    Instant
                        .ofEpochMilli(row.lastPlayedAt)
                        .atZone(zoneId)
                        .toLocalDate()
                        .toEpochDay()
                totals[day] =
                    (totals[day] ?: 0L) +
                    estimatedMsFromHistoryRow(row.isCompletedFlag, row.progressMs, row.durationMs)
            }
        }
        val fromDay = startDay ?: (totals.keys.minOrNull() ?: today.toEpochDay())
        val toDay = today.toEpochDay()
        if (fromDay > toDay) return emptyList()
        return (fromDay..toDay).map { day ->
            cx.aswin.boxlore.core.model.ListeningDayActivity(
                localDay = day,
                consumedMs = totals[day] ?: 0L,
            )
        }
    }

    fun computeStreak(activeDays: Set<Long>, todayEpochDay: Long,): Int {
        if (activeDays.isEmpty()) return 0
        val yesterday = todayEpochDay - 1
        val start =
            when {
                todayEpochDay in activeDays -> todayEpochDay
                yesterday in activeDays -> yesterday
                else -> return 0
            }
        var streak = 1
        var cursor = start - 1
        while (cursor in activeDays) {
            streak++
            cursor--
        }
        return streak
    }

    private fun topShowByConsumed(
        sessions: List<ListeningSessionEntity>,
        rollups: List<ListeningRollupEntity>,
        podcastMetaById: Map<String, PodcastMeta>,
    ): ListeningTopShow? {
        data class Acc(var consumed: Long = 0, var sessions: Int = 0,)

        val byPodcast = mutableMapOf<String, Acc>()
        sessions.forEach {
            val acc = byPodcast.getOrPut(it.podcastId) { Acc() }
            acc.consumed += it.consumedMs
            acc.sessions += 1
        }
        rollups.forEach {
            val acc = byPodcast.getOrPut(it.podcastId) { Acc() }
            acc.consumed += it.consumedMs
            acc.sessions += it.sessionCount
        }
        val best = byPodcast.maxWithOrNull(compareBy({ it.value.consumed }, { it.key })) ?: return null
        if (best.value.consumed <= 0L) return null
        val meta = podcastMetaById[best.key]
        return ListeningTopShow(
            podcastId = best.key,
            podcastName = meta?.name ?: best.key,
            podcastImageUrl = meta?.imageUrl,
            consumedMs = best.value.consumed,
            sessionCount = best.value.sessions,
        )
    }

    private fun topShowByHistoryPlays(rows: List<HistoryActivityRow>): ListeningTopShow? {
        data class Acc(var plays: Int = 0, var name: String = "", var image: String? = null,)

        val byPodcast = mutableMapOf<String, Acc>()
        rows.forEach { row ->
            val acc = byPodcast.getOrPut(row.podcastId) { Acc() }
            acc.plays += 1
            acc.name = row.podcastName
            acc.image = row.podcastImageUrl ?: acc.image
        }
        val best = byPodcast.maxWithOrNull(compareBy({ it.value.plays }, { it.key })) ?: return null
        if (best.value.plays <= 0) return null
        return ListeningTopShow(
            podcastId = best.key,
            podcastName = best.value.name.ifBlank { best.key },
            podcastImageUrl = best.value.image,
            consumedMs = 0L,
            sessionCount = best.value.plays,
        )
    }
}
