package cx.aswin.boxlore.feature.explore

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.text.currentLocale
import cx.aswin.boxlore.core.designsystem.theme.LocalEffectiveDarkTheme
import cx.aswin.boxlore.core.designsystem.theme.expressiveClickable
import cx.aswin.boxlore.core.model.text.LocaleFormats
import cx.aswin.boxlore.feature.explore.lore.LoreFixedText
import cx.aswin.boxlore.feature.explore.lore.LoreLook
import cx.aswin.boxlore.feature.explore.lore.LorePalette
import cx.aswin.boxlore.feature.explore.lore.LoreScene
import cx.aswin.boxlore.feature.explore.lore.LoreSeat
import cx.aswin.boxlore.feature.explore.lore.LoreSlide
import cx.aswin.boxlore.feature.explore.lore.LoreType
import cx.aswin.boxlore.feature.explore.lore.drawInto
import cx.aswin.boxlore.feature.explore.lore.loreText
import cx.aswin.boxlore.feature.explore.lore.loreTextScale
import cx.aswin.boxlore.feature.explore.lore.rememberLorePalettes
import cx.aswin.boxlore.feature.explore.lore.rememberLoreType
import java.util.Calendar
import java.util.Locale

/** Which cards Lore history shows. Only the screen remembers it; history itself is unchanged. */
internal enum class LearnHistoryFilter { All, Queued, Skipped }

internal fun LearnHistoryFilter.keeps(entry: LearnHistoryEntry): Boolean = when (this) {
    LearnHistoryFilter.All -> true
    LearnHistoryFilter.Queued -> entry.action == LearnHistoryAction.QUEUE
    LearnHistoryFilter.Skipped -> entry.action == LearnHistoryAction.DISMISS
}

/** The page's own colours: the look Lore uses for everything that isn't one question. */
@Composable
internal fun learnHistoryPalette(): LorePalette = rememberLorePalettes()(LoreLook.Other)

/** The page's name set like a question's first word, and what the page holds. */
@Composable
internal fun LearnHistoryTitle(modifier: Modifier = Modifier) {
    val palette = learnHistoryPalette()
    val type = rememberLoreType()
    val word = stringResource(R.string.lore_history_title)
    Column(modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 16.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val fitted = remember(type, word, maxWidth) { type.words.onLine(word, maxWidth.value, TITLE_SIZE) }
            val ink = if (LocalEffectiveDarkTheme.current) palette.ink else palette.shape
            LoreFixedText(word, type.labelStyle(fitted).copy(color = ink), Modifier.semantics { heading() })
        }
        Text(stringResource(R.string.lore_history_subtitle), color = palette.ink, style = loreText(17, 24, 450), modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
internal fun LearnHistoryFilterRow(selected: LearnHistoryFilter, onSelect: (LearnHistoryFilter) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        LearnHistoryFilter.entries.forEach { filter ->
            LearnHistoryPill(
                label = stringResource(
                    when (filter) {
                        LearnHistoryFilter.All -> R.string.lore_history_filter_all
                        LearnHistoryFilter.Queued -> R.string.lore_history_queued
                        LearnHistoryFilter.Skipped -> R.string.lore_history_filter_skipped
                    },
                ),
                filled = filter == selected,
                showsCheck = filter == selected,
                press = Modifier.selectable(selected = filter == selected, role = Role.RadioButton, onClick = { onSelect(filter) }),
            )
        }
    }
}

/** A pill in the page's colours, filled for the filter in use and for a page's one action. */
@Composable
private fun LearnHistoryPill(label: String, filled: Boolean, showsCheck: Boolean, press: Modifier, modifier: Modifier = Modifier) {
    val palette = learnHistoryPalette()
    val container by animateColorAsState(if (filled) palette.ink else palette.soft, label = "LoreHistoryPill")
    val ink by animateColorAsState(if (filled) palette.ground else palette.ink, label = "LoreHistoryPillInk")
    Row(
        modifier.clip(CircleShape).background(container).then(press).heightIn(min = 48.dp).padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showsCheck) Icon(Icons.Rounded.Check, contentDescription = null, tint = ink, modifier = Modifier.size(18.dp))
        Text(label, color = ink, style = loreText(16, 22, 500))
    }
}

@Composable
internal fun LearnHistoryGroupHeader(period: LearnHistoryPeriod, modifier: Modifier = Modifier) {
    val locale = currentLocale()
    val label = when (period) {
        LearnHistoryPeriod.Today -> stringResource(R.string.lore_history_today)
        LearnHistoryPeriod.Yesterday -> stringResource(R.string.lore_history_yesterday)
        LearnHistoryPeriod.ThisWeek -> stringResource(R.string.lore_history_this_week)
        LearnHistoryPeriod.Earlier -> stringResource(R.string.lore_history_earlier)
        is LearnHistoryPeriod.Month -> remember(period, locale) {
            learnHistoryMonthLabel(period, Calendar.getInstance().get(Calendar.YEAR), locale)
        }
    }
    Text(
        text = label,
        style = loreText(16, 22, 600),
        color = learnHistoryPalette().ink,
        modifier = modifier.fillMaxWidth().padding(start = 8.dp, top = 12.dp).semantics { heading() },
    )
}

/**
 * A month group's heading: the month, with the year when it isn't this year. It starts with a
 * capital like the other headings, also where the language writes months in lower case
 * ("novembre" becomes "Novembre").
 */
internal fun learnHistoryMonthLabel(period: LearnHistoryPeriod.Month, thisYear: Int, locale: Locale): String {
    val style = if (period.year == thisYear) LocaleFormats.DateStyle.MONTH else LocaleFormats.DateStyle.MONTH_YEAR
    return LocaleFormats.date(period.anyMs, style, locale).replaceFirstChar { it.titlecase(locale) }
}

/**
 * One question in Lore history, wearing the look it had on its page: its first word in its shape,
 * the rest reading on from it, and a quiet "Queued · show" or "Skipped · show" line. The row opens
 * the episode; the button at its end puts the question back into Lore.
 */
@Composable
internal fun LearnHistoryRow(
    entry: LearnHistoryEntry,
    onClick: () -> Unit,
    onRestore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val slide = remember(entry) { LoreSlide.of(entry.episodeId, entry.question.ifBlank { entry.episodeTitle }) }
    val palette = rememberLorePalettes()(slide.look)
    val colors = learnHistoryRowColors(palette, learnHistoryPalette(), LocalEffectiveDarkTheme.current)
    val type = rememberLoreType()
    // The first word stays with its question, and leaves a "?" in the shape, when it can't be as large there as the rest.
    val smallest = QUESTION_SIZE * loreTextScale().smallest
    val leads = remember(type, slide, smallest) { slide.rest.isNotEmpty() && type.words.inBadge(slide, BADGE, smallest) != null }
    val queued = entry.action == LearnHistoryAction.QUEUE
    val actionLabel = stringResource(if (queued) R.string.lore_history_queued else R.string.lore_history_dismissed)
    val meta = listOfNotNull(actionLabel, entry.podcastTitle?.takeIf { it.isNotBlank() }).joinToString(" · ")
    Row(
        modifier = modifier.fillMaxWidth()
            .clip(RowShape)
            .expressiveClickable(shape = RowShape, onClick = onClick)
            .background(colors.container)
            .heightIn(min = 104.dp)
            .padding(start = 8.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LearnHistoryBadge(if (leads) slide else remember(slide) { LoreSlide.of(slide.key, "?", slide.look) }, palette, type, if (leads) smallest else QUESTION_SIZE)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(
                text = if (leads) slide.rest else slide.sentence,
                color = palette.ink,
                style = loreText(QUESTION_SIZE.toInt(), 22, 500),
                modifier = Modifier.clearAndSetSemantics { text = AnnotatedString(slide.sentence) },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Icon(
                    imageVector = if (queued) Icons.AutoMirrored.Rounded.PlaylistAdd else Icons.Rounded.Close,
                    contentDescription = null,
                    tint = palette.ink,
                    modifier = Modifier.padding(top = 1.dp).size(16.dp),
                )
                Text(meta, color = palette.ink, style = loreText(14, 18, 450))
            }
        }
        LoreRoundIconButton(
            icon = Icons.AutoMirrored.Rounded.Undo,
            label = stringResource(R.string.lore_history_restore),
            container = colors.button,
            ink = palette.ink,
            onClick = onRestore,
        )
    }
}

/** A question's shape with [slide]'s word in it, no smaller than [smallest]. */
@Composable
private fun LearnHistoryBadge(slide: LoreSlide, palette: LorePalette, type: LoreType, smallest: Float) {
    val density = LocalDensity.current
    val word = remember(slide, type, density, smallest) {
        type.words.inBadge(slide, BADGE, smallest)?.let { (word, top) -> LoreScene.placedWord(slide.word, word, top, type, density) }
    }
    val path = remember { Path() }
    Canvas(Modifier.size(BADGE.dp)) {
        slide.look.outline.drawInto(path, LoreSeat(center, size.minDimension / 2f))
        drawPath(path, palette.shape)
        word?.let { drawText(it.layout, palette.word, topLeft = center + it.at) }
    }
}

@Immutable
internal data class LearnHistoryRowColors(val container: Color, val button: Color)

/**
 * A row stands on its question's own page colour, or in the dark on its quieter tint. A question
 * whose colour is also this [page]'s takes the lighter tint, or its row would vanish.
 */
internal fun learnHistoryRowColors(palette: LorePalette, page: LorePalette, dark: Boolean): LearnHistoryRowColors = when {
    dark -> LearnHistoryRowColors(palette.soft, lerp(palette.soft, palette.ink, DARK_BUTTON))
    palette.ground == page.ground -> LearnHistoryRowColors(palette.soft, palette.ground)
    else -> LearnHistoryRowColors(palette.ground, palette.soft)
}

/** When a filter matches nothing: says so, with a way back to every card. */
@Composable
internal fun LearnHistoryFilterEmpty(filter: LearnHistoryFilter, onShowAll: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().padding(vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = stringResource(if (filter == LearnHistoryFilter.Queued) R.string.lore_history_none_queued else R.string.lore_history_none_skipped),
            style = loreText(18, 25, 500),
            color = learnHistoryPalette().ink,
            textAlign = TextAlign.Center,
        )
        LearnHistoryPill(stringResource(R.string.lore_history_show_all), filled = true, showsCheck = false, press = Modifier.clickable(role = Role.Button, onClick = onShowAll))
    }
}

/** Nothing skipped or queued yet: Lore's own shape, and what will gather here. */
@Composable
internal fun LearnHistoryEmptyState(modifier: Modifier = Modifier) {
    val palette = learnHistoryPalette()
    val path = remember { Path() }
    Column(
        modifier.verticalScroll(rememberScrollState()).padding(horizontal = 32.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier.size(184.dp).drawBehind {
                LoreLook.Other.outline.drawInto(path, LoreSeat(center, size.minDimension / 2f))
                drawPath(path, palette.shape)
            },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.History, contentDescription = null, tint = palette.word, modifier = Modifier.size(84.dp))
        }
        Text(
            text = stringResource(R.string.lore_history_empty_title),
            style = loreText(28, 33, 600),
            color = palette.ink,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 24.dp).semantics { heading() },
        )
        Text(
            text = stringResource(R.string.lore_history_empty_body),
            style = loreText(17, 25, 450),
            color = palette.ink,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 10.dp).widthIn(max = 420.dp),
        )
    }
}

private val RowShape = RoundedCornerShape(30.dp)
private const val BADGE = 88f
private const val QUESTION_SIZE = 18f
private const val TITLE_SIZE = 92f
private const val DARK_BUTTON = 0.14f
