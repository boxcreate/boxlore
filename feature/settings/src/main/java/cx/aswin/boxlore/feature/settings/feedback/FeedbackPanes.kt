package cx.aswin.boxlore.feature.settings.feedback

import android.icu.text.BreakIterator
import androidx.compose.runtime.saveable.Saver
import cx.aswin.boxlore.core.designsystem.layout.BoxloreWindowLayout
import cx.aswin.boxlore.core.model.text.LocaleFormats
import cx.aswin.boxlore.core.model.text.UiText
import cx.aswin.boxlore.core.support.isValidSupportCategoryId
import cx.aswin.boxlore.feature.settings.R
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import java.util.TimeZone

/** What Feedback shows: the conversation list, a new message, or one conversation. */
sealed interface FeedbackPane {
    data object List : FeedbackPane

    data object Compose : FeedbackPane

    data class Thread(val id: String) : FeedbackPane
}

internal val FeedbackPaneSaver = Saver<FeedbackPane, String>(
    save = { pane ->
        when (pane) {
            FeedbackPane.List -> "list"
            FeedbackPane.Compose -> "compose"
            is FeedbackPane.Thread -> "thread:${pane.id}"
        }
    },
    restore = { saved ->
        when {
            saved == "list" -> FeedbackPane.List
            saved.startsWith("thread:") -> FeedbackPane.Thread(saved.removePrefix("thread:"))
            else -> FeedbackPane.Compose
        }
    },
)

private val THREAD_ID = Regex("[0-9a-f]{24}")

/**
 * What a link asks a new message to be about: a [category] to pick, a short [prompt] shown above the
 * form as plain text, and the [source] message the link came from, sent with the message. Each part is
 * checked on its own, and a part that fails is dropped.
 */
data class FeedbackTopic(val category: String?, val prompt: String?, val source: String?) {
    /** Whether the link picks a category for the form. */
    val picksCategory: Boolean get() = category != null

    companion object {
        /** The usable parts of a link's values; null when none is usable. */
        fun from(category: String?, prompt: String?, source: String?): FeedbackTopic? {
            val topic = FeedbackTopic(
                category = category?.trim()?.takeIf(::isValidSupportCategoryId),
                prompt = prompt?.let(::cleanFeedbackPrompt),
                source = source?.trim()?.takeIf(FEEDBACK_SOURCE::matches),
            )
            return topic.takeUnless { it.category == null && it.prompt == null && it.source == null }
        }
    }
}

internal const val FEEDBACK_PROMPT_MAX = 120
private val FEEDBACK_SOURCE = Regex("[A-Za-z0-9._:-]{1,64}")

/**
 * Line breaks, tabs, other control characters and every kind of space, named explicitly so the JVM
 * and Android match the same characters.
 */
private val PROMPT_BREAKS = Regex("[\\p{Cc}\\p{Z}]+")

/**
 * Direction marks and overrides, which could make the text read differently from what it says, and
 * invisible zero-width characters. The joiners emoji and some scripts need are kept.
 */
private val PROMPT_HIDDEN_MARKS = Regex("[\\u061C\\u200B\\u200E\\u200F\\u202A-\\u202E\\u2060\\u2066-\\u2069\\uFEFF]")

/** One line of at most [FEEDBACK_PROMPT_MAX] characters, ending with "…" when cut; null when nothing is left. */
internal fun cleanFeedbackPrompt(raw: String): String? {
    val line = raw.replace(PROMPT_HIDDEN_MARKS, "").replace(PROMPT_BREAKS, " ").trim()
    if (line.isEmpty()) return null
    if (line.length <= FEEDBACK_PROMPT_MAX) return line
    // Cut between whole characters as the reader sees them, so a flag or a joined emoji is never split.
    val characters = BreakIterator.getCharacterInstance().apply { setText(line) }
    val cut = characters.preceding(FEEDBACK_PROMPT_MAX).coerceAtLeast(0)
    return line.substring(0, cut).trimEnd() + "…"
}

/**
 * A notification's conversation first; then the form when a link gave a topic ([hasTopic]); otherwise
 * the list once there are conversations, else straight to writing.
 */
internal fun initialFeedbackPane(openThreadId: String?, hasConversations: Boolean, hasTopic: Boolean = false): FeedbackPane = when {
    openThreadId != null && THREAD_ID.matches(openThreadId) -> FeedbackPane.Thread(openThreadId)
    hasTopic -> FeedbackPane.Compose
    hasConversations -> FeedbackPane.List
    else -> FeedbackPane.Compose
}

/**
 * Where Back goes from [pane]; null leaves Feedback. One pane at a time: a conversation goes back
 * to the list, and a new message too when there is a list to go back to. Side by side, Back leaves.
 */
internal fun feedbackBack(pane: FeedbackPane, hasConversations: Boolean, split: Boolean): FeedbackPane? = when {
    split -> null
    pane is FeedbackPane.Thread -> FeedbackPane.List
    pane == FeedbackPane.Compose && hasConversations -> FeedbackPane.List
    else -> null
}

/** List and conversation side by side: a landscape tablet with at least 840dp for Feedback. */
internal fun feedbackUsesSplit(paneWidthDp: Float, layout: BoxloreWindowLayout): Boolean {
    val width = if (paneWidthDp > 0f) paneWidthDp else layout.widthDp
    return layout.usesTabletLayout && width >= 840f && layout.widthDp > layout.heightDp
}

private fun clock(at: Instant, zone: ZoneId, locale: Locale, is24Hour: Boolean): String =
    LocaleFormats.time(at.toEpochMilli(), locale, use24Hour = is24Hour, timeZone = TimeZone.getTimeZone(zone))

private fun day(at: Instant, date: LocalDate, today: LocalDate, zone: ZoneId, locale: Locale): String =
    LocaleFormats.date(
        at.toEpochMilli(),
        if (date.year == today.year) LocaleFormats.DateStyle.DAY_MONTH else LocaleFormats.DateStyle.DAY_MONTH_YEAR,
        locale,
        TimeZone.getTimeZone(zone),
    )

/** The list's time: the clock today, "Yesterday", then the date. */
internal fun feedbackListTime(atMs: Long, nowMs: Long, zone: ZoneId, locale: Locale, is24Hour: Boolean): UiText {
    val at = Instant.ofEpochMilli(atMs)
    val date = at.atZone(zone).toLocalDate()
    val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
    return when (date) {
        today -> UiText.raw(clock(at, zone, locale, is24Hour))
        today.minusDays(1) -> UiText.res(R.string.feedback_time_yesterday)
        else -> UiText.raw(day(at, date, today, zone, locale))
    }
}

/** A message's time: "Today, 11:02", "Yesterday, 18:20" or "2 Nov, 09:41". */
internal fun feedbackMessageTime(atMs: Long, nowMs: Long, zone: ZoneId, locale: Locale, is24Hour: Boolean): UiText {
    val at = Instant.ofEpochMilli(atMs)
    val date = at.atZone(zone).toLocalDate()
    val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
    val time = clock(at, zone, locale, is24Hour)
    return when (date) {
        today -> UiText.res(R.string.feedback_time_today_at, time)
        today.minusDays(1) -> UiText.res(R.string.feedback_time_yesterday_at, time)
        else -> UiText.res(R.string.feedback_time_date_at, day(at, date, today, zone, locale), time)
    }
}

/** A status line: the server's label, and the time when the server says it matters. */
internal fun feedbackStatusLine(label: String, showTime: Boolean, time: String): String = if (showTime && time.isNotBlank()) "$label · $time" else label
