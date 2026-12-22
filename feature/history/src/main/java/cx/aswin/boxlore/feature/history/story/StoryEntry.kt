package cx.aswin.boxlore.feature.history.story

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cx.aswin.boxlore.core.designsystem.echo.EchoAccents
import cx.aswin.boxlore.core.designsystem.echo.EchoCharacter
import cx.aswin.boxlore.core.designsystem.echo.rememberEchoCharacterSpec
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.designsystem.theme.expressiveClickable
import cx.aswin.boxlore.feature.history.R
import cx.aswin.boxlore.feature.history.insights.SectionHeadline
import cx.aswin.boxlore.feature.history.timeline.TimelineTime
import cx.aswin.boxlore.feature.history.timeline.clockTime
import cx.aswin.boxlore.feature.history.timeline.currentLocale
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
    BoxWithConstraints(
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
        val covers = if (maxWidth < NARROW_CARD) 1 else ENTRY_COVERS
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
                month.lead.teaserShows.filter { it.imageUrl != null }.take(covers).forEach { StoryArt(it, 52f, 13f) }
            }
        }
        // Its feet are below the card's edge.
        StoryEchoStill(month.outfit, ENTRY_ECHO_HEIGHT, palette.echoOwn, Modifier.align(Alignment.BottomEnd).padding(end = 88.dp).offset(y = 34.dp))
        Box(Modifier.align(Alignment.BottomEnd).padding(end = 20.dp, bottom = 20.dp).size(60.dp).clip(CircleShape).background(palette.onPrimary), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
        }
    }
}

/** The story card's usual height, and how wide its words run on a wide card. */
private val ENTRY_HEIGHT = 236.dp
private val TEASER_MAX = 440.dp

/** A narrower card has room for one cover beside Echo. */
private val NARROW_CARD = 320.dp
private const val ENTRY_COVERS = 2

/** The test tags of a story's month and of the story card's teaser. */
internal const val STORY_MONTH_TAG = "story_month"
internal const val STORY_TEASER_TAG = "story_teaser"

/** Echo at rest in [outfit], [height] tall. A still, so it draws once. */
@Composable
internal fun StoryEchoStill(outfit: EchoOutfit, height: Float, accents: EchoAccents, modifier: Modifier = Modifier) {
    val spec = rememberEchoCharacterSpec()
    val reach = spec?.reaches?.get(outfit.asset + "-rest") ?: spec?.reaches?.get(ENTRY_POSE) ?: return
    val square = StoryEchoStage.pose(reach, StoryEchoBox(0f, 0f, height))
    val width = (reach.right - reach.left) * square.side + height * 0.06f
    Box(modifier.size(width.dp, height.dp)) {
        EchoCharacter(
            StoryLogic.tileSequence(outfit),
            Modifier.offset(square.left.dp, square.top.dp).wrapContentSize(Alignment.TopStart, unbounded = true).size(square.side.dp),
            accents = accents,
        )
    }
}

private const val ENTRY_ECHO_HEIGHT = 118f

/**
 * The earlier months' stories: a colourful tile a month with what the month was about and Echo in its
 * outfit. Two rows show until [expanded]; a button under them shows the rest or folds them away again.
 */
@Composable
internal fun EarlierStoriesSection(months: List<StoryMonth>, today: LocalDate, expanded: Boolean, tilesPerRow: Int, onExpand: (Boolean) -> Unit, onOpen: (StoryMonth) -> Unit) {
    Column {
        SectionHeadline(stringResource(R.string.history_story_earlier))
        BoxWithConstraints {
            val tileWidth = (maxWidth - TILE_GAP * (tilesPerRow - 1)) / tilesPerRow
            Column(verticalArrangement = Arrangement.spacedBy(TILE_GAP)) {
                EarlierStories.shown(months, expanded, tilesPerRow).chunked(tilesPerRow).forEachIndexed { index, row ->
                    // A row's tiles end together, whichever has the longer teaser.
                    Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(TILE_GAP)) {
                        row.forEachIndexed { place, month -> StoryTile(month, today, index * tilesPerRow + place, Modifier.width(tileWidth).fillMaxHeight(), tileWidth) { onOpen(month) } }
                    }
                }
            }
        }
        if (EarlierStories.folds(months, tilesPerRow)) {
            TextButton(onClick = { onExpand(!expanded) }, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp)) {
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

/**
 * How many earlier stories show: two rows until the listener asks for the rest. Rows hold two
 * tiles, or as many as fit a wider column (up to four).
 */
internal object EarlierStories {
    const val TILES_PER_ROW = 2
    private const val ROWS_FOLDED = 2
    private const val MOST_TILES = 4
    private const val TILE_MIN_DP = 180f
    const val TILE_GAP_DP = 8f

    /** Tiles a row of [widthDp] fits: two, or more in wide columns. */
    fun tilesPerRow(widthDp: Float): Int = kotlin.math.floor((widthDp + TILE_GAP_DP) / (TILE_MIN_DP + TILE_GAP_DP)).toInt().coerceIn(TILES_PER_ROW, MOST_TILES)

    /** Whether there are more than two rows, so they fold and get their button. */
    fun folds(months: List<StoryMonth>, perRow: Int = TILES_PER_ROW): Boolean = months.size > perRow * ROWS_FOLDED

    fun shown(months: List<StoryMonth>, expanded: Boolean, perRow: Int = TILES_PER_ROW): List<StoryMonth> = if (expanded) months else months.take(perRow * ROWS_FOLDED)
}

private const val ENTRY_POSE = "t1-rest"

/** The [index]th earlier story, in one of three colours. */
@Composable
private fun StoryTile(month: StoryMonth, today: LocalDate, index: Int, modifier: Modifier, width: Dp, onOpen: () -> Unit) {
    val palette = rememberStoryPalette()
    val (background, color) = when (index % 3) {
        0 -> palette.onContainer to palette.deep
        1 -> palette.onGreen to palette.greenInk
        else -> palette.primary to palette.onPrimary
    }
    // A month from another year carries its year, so two Novembers never look the same.
    val name = TimelineTime.monthTitle(month.month, today, currentLocale())
    val teaser = month.lead.teaser(month.month) { clockTime(it) }
    val label = stringResource(R.string.history_story_watch, name)
    val shape = RoundedCornerShape(36.dp)
    Box(
        modifier
            .heightIn(min = 196.dp)
            .clip(shape)
            .background(background)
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
        // Its feet are below the tile's edge; the words keep clear of it.
        StoryEchoStill(month.outfit, TILE_ECHO_HEIGHT, palette.echoOwn, Modifier.align(Alignment.BottomEnd).padding(end = 14.dp).offset(y = 30.dp))
        Column(Modifier.padding(start = TILE_START, end = TILE_END, top = 16.dp, bottom = 88.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            TileMonth(month.month, today, color, width - TILE_START - TILE_END)
            Text(teaser, style = StoryType.headline().sized(wholeWordSize(teaser, width - TILE_START - TILE_END)), color = color, modifier = Modifier.testTag(STORY_TEASER_TAG))
        }
    }
}

/** The size a tile's teaser takes: smaller where its longest word would break at the full one. */
@Composable
private fun wholeWordSize(text: String, width: Dp): Float {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val style = StoryType.headline()
    return remember(text, style, density, width) {
        val room = with(density) { width.toPx() }
        val smallest = TILE_TEASER_MIN / density.fontScale.coerceAtLeast(1f)
        generateSequence(TILE_TEASER) { it - 1f }.takeWhile { it > smallest }.firstOrNull { measurer.measure(text, style.sized(it)).multiParagraph.intrinsics.minIntrinsicWidth <= room } ?: smallest
    }
}

/**
 * A tile's month on one line, in full where any month of its year would fit and short ("Sep 2025") where
 * one wouldn't, so the tiles of a row read alike. Large text gives way before a month is cut.
 */
@Composable
private fun TileMonth(month: YearMonth, today: LocalDate, color: Color, width: Dp) {
    val locale = currentLocale()
    val style = StoryType.of(14f, 18f, GoogleSansWeight.semiBold)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val shown = remember(month, today, locale, style, density, width) {
        val smallest = style.copy(fontSize = TILE_MONTH_MIN.sp)
        val room = with(density) { width.roundToPx() }
        val allFit = (1..12).all { number -> measurer.measure(TimelineTime.monthTitle(month.withMonth(number), today, locale), smallest, softWrap = false, maxLines = 1).size.width <= room }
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

private const val TILE_MONTH_MIN = 12f
private const val TILE_ECHO_HEIGHT = 112f
private const val TILE_TEASER = 21f
private const val TILE_TEASER_MIN = 13f
private val TILE_GAP = EarlierStories.TILE_GAP_DP.dp
private val TILE_START = 18.dp
private val TILE_END = 16.dp
