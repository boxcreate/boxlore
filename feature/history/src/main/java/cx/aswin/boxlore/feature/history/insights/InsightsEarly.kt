package cx.aswin.boxlore.feature.history.insights

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.feature.history.R
import cx.aswin.boxlore.feature.history.story.EchoOutfit
import cx.aswin.boxlore.feature.history.story.StoryEchoStill
import cx.aswin.boxlore.feature.history.story.StoryPalette
import cx.aswin.boxlore.feature.history.story.StoryType
import cx.aswin.boxlore.feature.history.timeline.TimelineTime
import cx.aswin.boxlore.feature.history.timeline.currentLocale
import java.time.LocalDate

/** The cards while listening time fills in: what the history alone can say. */
internal fun earlyItems(early: EarlyInsights, look: InsightsLook): List<InsightsItem> = buildList {
    add(InsightsItem("early_hero") { EarlyHero(early, look) })
    if (early.historyBeforeTiming) add(InsightsItem("early_timing") { TimingNotice(early.timingSince, look.palette) })
    add(InsightsItem("early_clock") { DaysToGo(early, look.palette) })
    if (early.showsByEpisodes.isNotEmpty()) add(InsightsItem("early_shows") { ShowsByEpisodes(early.showsByEpisodes, look.palette) })
}

/** Your listening so far: the episodes finished, with Echo saying hello. */
@Composable
private fun EarlyHero(early: EarlyInsights, look: InsightsLook) {
    val palette = look.palette
    HeaderBlock(look.header, palette.dusk, Modifier.testTag(INSIGHTS_HERO_TAG)) {
        if (look.header.immersive) HeaderTitle(palette.onContainer)
        Box(Modifier.fillMaxWidth()) {
            StoryEchoStill(EchoOutfit.HELLO, ECHO_HEIGHT, palette.echoOwn, Modifier.align(Alignment.BottomEnd).padding(end = 20.dp).offset(y = 26.dp))
            Column(Modifier.heightIn(min = 220.dp).padding(start = 20.dp, end = 20.dp, top = if (look.header.immersive) 24.dp else 4.dp, bottom = 26.dp)) {
                Text(stringResource(R.string.history_early_title), style = StoryType.of(16f, 22f, GoogleSansWeight.semiBold), color = palette.nightTo)
                Column(Modifier.widthIn(max = 220.dp).semantics(mergeDescendants = true) { }) {
                    BigNumber(early.finished.toString(), 88f, 48f, palette.onGreen)
                    Text(pluralStringResource(R.plurals.history_early_finished, early.finished), style = StoryType.of(18f, 24f, GoogleSansWeight.medium), color = palette.onContainer)
                }
                FlowRow(Modifier.padding(top = 18.dp, end = 110.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (early.inProgress > 0) EarlyPill(stringResource(R.string.history_early_in_progress, early.inProgress), palette)
                    if (early.playedDaysThisMonth > 0) EarlyPill(pluralStringResource(R.plurals.history_early_played_days, early.playedDaysThisMonth, early.playedDaysThisMonth), palette)
                }
            }
        }
    }
}

private const val ECHO_HEIGHT = 150f

@Composable
private fun EarlyPill(text: String, palette: StoryPalette) {
    Text(text, style = StoryType.of(14f, 18f, GoogleSansWeight.semiBold), color = palette.onContainer, modifier = Modifier.clip(CircleShape).background(palette.bands.last()).padding(horizontal = 14.dp, vertical = 8.dp))
}

/**
 * Limited insights for now, shown only when the episode history goes back before the listening time
 * does: boxlore started saving listening time on that day.
 */
@Composable
private fun TimingNotice(since: LocalDate?, palette: StoryPalette) {
    // The date never breaks across lines.
    val date = since?.let { TimelineTime.shortDate(it, currentLocale()).replace(' ', '\u00A0') }
    ColorCard(palette.onContainer) {
        CardHeadline(AnnotatedString(stringResource(R.string.history_early_timing_title)), palette.deep, palette.vivid, size = 26f)
        Text(
            if (date != null) stringResource(R.string.history_early_timing_body, date) else stringResource(R.string.history_early_timing_body_new),
            style = StoryType.of(16f, 22f),
            color = palette.deep,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

/** The shows played most, by episodes. */
@Composable
private fun ShowsByEpisodes(shows: List<ShowByEpisodes>, palette: StoryPalette) {
    val most = shows.maxOf { it.episodes }.coerceAtLeast(1)
    ShowBarsCard(palette) {
        CardHeadline(AnnotatedString(stringResource(R.string.history_early_most_played)), palette.onContainer, palette.onGreen, Modifier.padding(horizontal = 4.dp), size = 30f)
        Column(Modifier.padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            shows.forEachIndexed { index, show ->
                val count = pluralStringResource(if (show.isBrief) R.plurals.history_brief_count else R.plurals.history_episode_count, show.episodes, show.episodes)
                // Long enough for its words, however few the episodes.
                ShowBar(Bar(show.name, show.imageUrl, count, maxOf(show.episodes.toFloat() / most, LEAST_BAR)), index, palette)
            }
        }
    }
}

private const val LEAST_BAR = 0.62f

/** The days until there is enough to tell: a chain with a link per timed day. */
@Composable
private fun DaysToGo(early: EarlyInsights, palette: StoryPalette) {
    val needed = InsightsLogic.TIMED_DAYS_FOR_INSIGHTS
    val description = pluralStringResource(R.plurals.history_early_clock_progress, needed, early.timedDays, needed)
    ColorCard(palette.greenInk) {
        CardHeadline(AnnotatedString(stringResource(R.string.history_early_clock)), palette.onGreen, palette.onGreen, size = 26f)
        Text(pluralStringResource(R.plurals.history_early_clock_more_days, early.timedDaysNeeded, early.timedDaysNeeded), style = StoryType.of(16f, 22f), color = palette.onGreen, modifier = Modifier.padding(top = 8.dp))
        Row(Modifier.fillMaxWidth().padding(top = 18.dp).clearAndSetSemantics { contentDescription = description }) {
            repeat(needed) { index ->
                val done = index < early.timedDays
                Box(Modifier.weight(1f)) { ChainLink(Link(done, joinsBefore = done && index > 0, joinsAfter = index + 1 < early.timedDays, last = index == needed - 1), palette) }
            }
        }
    }
}
