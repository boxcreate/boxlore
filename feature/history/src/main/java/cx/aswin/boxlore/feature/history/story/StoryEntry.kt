package cx.aswin.boxlore.feature.history.story

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cx.aswin.boxlore.core.designsystem.echo.EchoAccents
import cx.aswin.boxlore.core.designsystem.echo.EchoCharacter
import cx.aswin.boxlore.core.designsystem.echo.rememberEchoCharacterSpec
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.designsystem.theme.expressiveClickable
import cx.aswin.boxlore.feature.history.R
import cx.aswin.boxlore.feature.history.timeline.TimelineTime
import cx.aswin.boxlore.feature.history.timeline.TimelineType
import cx.aswin.boxlore.feature.history.timeline.clockTime
import cx.aswin.boxlore.feature.history.timeline.currentLocale
import cx.aswin.boxlore.feature.history.timeline.durationText
import java.time.LocalDate
import java.time.YearMonth

/**
 * The Insights tab's story card, in the story's primary: "Your December story" with a New badge until it
 * is opened, the month's strongest pattern as a teaser, the shows behind it and a small Echo dressed for them.
 */
@Composable
internal fun StoryEntryCard(month: StoryMonth, isNew: Boolean, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val palette = rememberStoryPalette()
    val name = StoryText.monthName(month.month, currentLocale())
    val label = stringResource(R.string.history_story_watch, name)
    val teaser = month.lead.teaser(month.month) { clockTime(it) }
    val shape = RoundedCornerShape(36.dp)
    Box(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.primary)
            .expressiveClickable(shape = shape, onClick = onOpen)
            .clearAndSetSemantics {
                role = Role.Button
                contentDescription = "$label. $teaser"
                onClick(label) {
                    onOpen()
                    true
                }
            },
    ) {
        // The words at the top and the shows at the bottom; long words or large text make the card taller.
        Column(Modifier.fillMaxWidth().heightIn(min = ENTRY_HEIGHT).padding(start = 22.dp, top = 18.dp, end = 22.dp, bottom = 20.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.widthIn(max = TEASER_MAX), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (isNew) {
                        Box(Modifier.clip(CircleShape).background(palette.onPrimary).padding(horizontal = 11.dp, vertical = 4.dp)) {
                            Text(stringResource(R.string.history_story_new), style = StoryType.of(14f, 18f, GoogleSansWeight.semiBold), color = Color.White, maxLines = 1)
                        }
                    }
                    Text(stringResource(R.string.history_story_entry_title, name), style = StoryType.of(15f, 20f, GoogleSansWeight.semiBold), color = palette.onPrimary, modifier = Modifier.testTag(STORY_MONTH_TAG))
                }
                Text(teaser, style = StoryType.headline().sized(28f), color = palette.onPrimary, modifier = Modifier.testTag(STORY_TEASER_TAG))
            }
            Row(Modifier.padding(top = 20.dp).heightIn(min = 60.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                month.lead.teaserShows.filter { it.imageUrl != null }.take(ENTRY_COVERS).forEach { StoryArt(it, 52f, 13f) }
            }
        }
        EntryEcho(month.outfit, palette, Modifier.align(Alignment.BottomEnd).padding(end = 88.dp).offset(y = 34.dp))
        Box(Modifier.align(Alignment.BottomEnd).padding(end = 20.dp, bottom = 20.dp).size(60.dp).clip(CircleShape).background(palette.onPrimary), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
        }
    }
}

/** The story card's usual height, and how wide its words run on a wide card. */
private val ENTRY_HEIGHT = 236.dp
private val TEASER_MAX = 440.dp
private const val ENTRY_COVERS = 2

/** The test tags of a story's month and of the story card's teaser. */
internal const val STORY_MONTH_TAG = "story_month"
internal const val STORY_TEASER_TAG = "story_teaser"

/** Echo at rest in the story's outfit, its feet below the card's edge. A still, so it draws once. */
@Composable
private fun EntryEcho(outfit: EchoOutfit, palette: StoryPalette, modifier: Modifier) {
    val spec = rememberEchoCharacterSpec()
    val reach = spec?.reaches?.get(outfit.asset + "-rest") ?: spec?.reaches?.get(ENTRY_POSE) ?: return
    val square = StoryEchoStage.pose(reach, StoryEchoBox(0f, 0f, ENTRY_ECHO_HEIGHT))
    val width = (reach.right - reach.left) * square.side + ENTRY_ECHO_HEIGHT * 0.06f
    Box(modifier.size(width.dp, ENTRY_ECHO_HEIGHT.dp)) {
        EchoCharacter(
            StoryLogic.tileSequence(outfit),
            Modifier.offset(square.left.dp, square.top.dp).wrapContentSize(Alignment.TopStart, unbounded = true).size(square.side.dp),
            accents = palette.echoOwn,
        )
    }
}

private const val ENTRY_ECHO_HEIGHT = 118f

/**
 * "Earlier stories": a tile a month, three across, 10dp apart: surfaceContainer, 22dp corners,
 * 168dp tall, with a primaryContainer blob and Echo in the month's outfit above the month and its time.
 * Two rows show until [expanded]; a button under them shows the rest or folds them away again.
 * Each row is its own list item, so only rows on screen are composed.
 */
internal fun LazyListScope.earlierStories(months: List<StoryMonth>, today: LocalDate, expanded: Boolean, tilesPerRow: Int, onExpand: (Boolean) -> Unit, onOpen: (StoryMonth) -> Unit) {
    if (months.isEmpty()) return
    item(key = "earlier-stories") {
        Text(stringResource(R.string.history_story_earlier), style = TimelineType.header, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 8.dp))
    }
    EarlierStories.shown(months, expanded, tilesPerRow).chunked(tilesPerRow).forEach { row ->
        item(key = "earlier-stories-${row.first().month}") {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { month -> StoryTile(month, today, Modifier.weight(1f)) { onOpen(month) } }
                repeat(tilesPerRow - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
    if (EarlierStories.folds(months, tilesPerRow)) {
        item(key = "earlier-stories-more") {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                TextButton(onClick = { onExpand(!expanded) }) {
                    Text(
                        if (expanded) {
                            stringResource(R.string.history_story_earlier_fewer)
                        } else {
                            pluralStringResource(R.plurals.history_story_earlier_all, months.size, months.size)
                        },
                    )
                    Icon(if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown, contentDescription = null, modifier = Modifier.padding(start = 4.dp).size(18.dp))
                }
            }
        }
    }
}

/**
 * How many earlier stories show: two rows until the listener asks for the rest. Rows hold three
 * tiles, or on large tablets as many as fit (up to five).
 */
internal object EarlierStories {
    const val TILES_PER_ROW = 3
    private const val ROWS_FOLDED = 2
    private const val MOST_TILES = 5
    private const val TILE_MIN_DP = 180f
    private const val TILE_GAP_DP = 10f

    /** Tiles a row of [widthDp] fits: three, or more on wide grids. */
    fun tilesPerRow(widthDp: Float): Int = kotlin.math.floor((widthDp + TILE_GAP_DP) / (TILE_MIN_DP + TILE_GAP_DP)).toInt().coerceIn(TILES_PER_ROW, MOST_TILES)

    /** Whether there are more than two rows, so the list folds and gets its button. */
    fun folds(months: List<StoryMonth>, perRow: Int = TILES_PER_ROW): Boolean = months.size > perRow * ROWS_FOLDED

    fun shown(months: List<StoryMonth>, expanded: Boolean, perRow: Int = TILES_PER_ROW): List<StoryMonth> = if (expanded) months else months.take(perRow * ROWS_FOLDED)
}

private const val ENTRY_POSE = "t1-rest"

@Composable
private fun StoryTile(month: StoryMonth, today: LocalDate, modifier: Modifier, onOpen: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val palette = rememberStoryPalette()
    // A month from another year carries its year, so two Novembers never look the same.
    val name = TimelineTime.monthTitle(month.month, today, currentLocale())
    val label = stringResource(R.string.history_story_watch, name)
    val shape = RoundedCornerShape(22.dp)
    val spec = rememberEchoCharacterSpec()
    val sequence = StoryLogic.tileSequence(month.outfit)
    Box(
        modifier
            .height(168.dp)
            .clip(shape)
            .background(colors.surfaceContainer)
            .expressiveClickable(shape = shape, onClick = onOpen)
            .clearAndSetSemantics {
                role = Role.Button
                contentDescription = label
                onClick(label) {
                    onOpen()
                    true
                }
            },
    ) {
        Box(Modifier.align(Alignment.TopCenter).padding(top = 14.dp).size(84.dp).clip(StoryBlobShape.Entry).background(colors.primaryContainer))
        // The boards' tile picture: Echo's outline plus a 3% margin, 100dp tall from 8dp down, centred.
        val reach = spec?.reaches?.get(month.outfit.asset + "-rest") ?: spec?.reaches?.get(ENTRY_POSE)
        if (reach != null) {
            val square = StoryEchoStage.pose(reach, StoryEchoBox(0f, TILE_ECHO_TOP, TILE_ECHO_HEIGHT, centerX = 0f))
            CenteredEcho(sequence, square.side, square.top, square.left, palette.echoOwn)
        }
        Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 12.dp, vertical = 10.dp)) {
            TileMonth(month.month, today, colors.onSurface)
            Text(durationText(month.totalMs), style = TimelineType.meta, color = colors.onSurfaceVariant, maxLines = 1)
        }
    }
}

/**
 * A tile's month on one line, in full where any month of its year would fit and short ("Sep 2025") where
 * one wouldn't, so the tiles of a row read alike. Large text gives way before a month is cut.
 */
@Composable
private fun TileMonth(month: YearMonth, today: LocalDate, color: Color) {
    val locale = currentLocale()
    val style = StoryType.of(14f, 18f, GoogleSansWeight.semiBold)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints {
        val shown = remember(month, today, locale, style, density, constraints.maxWidth) {
            val smallest = style.copy(fontSize = TILE_MONTH_MIN.sp)
            val allFit = (1..12).all { number ->
                measurer.measure(TimelineTime.monthTitle(month.withMonth(number), today, locale), smallest, softWrap = false, maxLines = 1).size.width <= constraints.maxWidth
            }
            if (allFit) TimelineTime.monthTitle(month, today, locale) else TimelineTime.shortMonthTitle(month, today, locale)
        }
        Text(
            shown,
            style = style,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            autoSize = TextAutoSize.StepBased(minFontSize = (TILE_MONTH_MIN / density.fontScale.coerceAtLeast(1f)).sp, maxFontSize = 14.sp),
            modifier = Modifier.testTag(STORY_MONTH_TAG),
        )
    }
}

private const val TILE_MONTH_MIN = 12f
private const val TILE_ECHO_HEIGHT = 100f
private const val TILE_ECHO_TOP = 8f

/** Echo's [side]-square frame at [top], its left edge [shift] from the tile's centre (so its outline is centred). */
@Composable
private fun CenteredEcho(sequence: String, side: Float, top: Float, shift: Float, accents: EchoAccents) {
    Layout(content = { EchoCharacter(sequence, Modifier.size(side.dp), accents = accents) }) { measurables, constraints ->
        val placeable = measurables.first().measure(constraints.copy(minWidth = 0, minHeight = 0))
        layout(constraints.maxWidth, constraints.maxHeight) {
            placeable.place((constraints.maxWidth / 2f + shift.dp.toPx()).toInt(), top.dp.roundToPx())
        }
    }
}
