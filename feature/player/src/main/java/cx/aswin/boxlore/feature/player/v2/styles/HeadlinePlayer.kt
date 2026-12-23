package cx.aswin.boxlore.feature.player.v2.styles

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.feature.player.LocalTranscriptLook
import cx.aswin.boxlore.feature.player.R
import cx.aswin.boxlore.feature.player.TranscriptView
import cx.aswin.boxlore.feature.player.v2.logic.HeadlineMetrics
import cx.aswin.boxlore.feature.player.v2.logic.PlayerStyleSection
import cx.aswin.boxlore.feature.player.v2.logic.PlayerStyleSpace
import cx.aswin.boxlore.feature.player.v2.logic.headlineMetrics
import cx.aswin.boxlore.feature.player.v2.logic.headlineWords
import cx.aswin.boxlore.feature.player.v2.logic.largestFittingSize

/**
 * Headline: the episode's title as a poster, on the cover's own colour. The title takes the size its
 * words ask for, and the cover grows into the room it leaves. One tap swaps them for the words being
 * spoken. [model] carries the strong-ground colours; [edge] is the page's side margin.
 */
@Composable
internal fun HeadlinePlayer(model: PlayerStyleModel, actions: PlayerStyleActions, scrub: PlayerScrub, space: PlayerStyleSpace, section: PlayerStyleSection, edge: Int) {
    val metrics = remember(space, section) { headlineMetrics(space, section) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(metrics.gap.dp)) {
        if (section != PlayerStyleSection.Transport) Poster(model, actions, scrub, metrics, edge)
        if (section != PlayerStyleSection.Heading) {
            Column(Modifier.height(metrics.progress.dp).padding(horizontal = edge.dp)) {
                WaveProgress(model, scrub, actions.onSeek, spec = WaveSpec.Bold)
                ProgressTimes(model, scrub, Modifier.weight(1f), MaterialTheme.typography.titleMedium, model.colors.onSurface) {
                    if (model.hasChapters || model.chaptersLoading) ChapterChip(model, scrub, actions.onChapters)
                }
            }
            HeadlineButtons(model, actions, metrics, Modifier.padding(horizontal = edge.dp))
        }
    }
}

/** The cover over the show's name and the title, or, small, over the transcript. */
@Composable
private fun Poster(model: PlayerStyleModel, actions: PlayerStyleActions, scrub: PlayerScrub, metrics: HeadlineMetrics, edge: Int) {
    BoxWithConstraints(Modifier.fillMaxWidth().height(metrics.poster.dp).padding(top = if (metrics.compact) 0.dp else POSTER_TOP)) {
        val header = minOf(metrics.header, SMALL_COVER).dp
        val showLine = with(LocalDensity.current) { MaterialTheme.typography.titleMedium.lineHeight.toDp() } + SHOW_GAP
        // Too short for a cover of its own: the show stands beside a small one, over the title.
        val above = if (metrics.compact) header + SHOW_GAP else header + COVER_GAP + showLine
        val title = rememberHeadlineTitle(model.title, maxWidth - edge.dp * 2, maxHeight - above, model.colors.onSurfaceVariant)
        val big = (maxHeight - title.height - showLine - COVER_GAP).coerceIn(header, maxOf(header, maxWidth * BIG_COVER))
        val cover by animateDpAsState(if (metrics.compact || model.showsTranscript) header else big, spring(0.86f, 320f), label = "headlineCover")
        AnimatedContent(
            model.showsTranscript,
            Modifier.fillMaxSize().clipToBounds(),
            transitionSpec = {
                val up = if (targetState) 1 else -1
                (fadeIn(tween(260, 80)) + slideInVertically(spring(0.85f, 320f)) { up * it / 6 }) togetherWith (fadeOut(tween(160)) + slideOutVertically(tween(220)) { -up * it / 6 })
            },
            label = "headlineTranscript",
        ) { transcript ->
            Column(Modifier.fillMaxSize(), if (transcript) Arrangement.Top else Arrangement.Bottom) {
                val beside = Modifier.height(header).padding(start = edge.dp + header + 14.dp, end = edge.dp)
                if (transcript) {
                    TranscriptHeader(model, actions, beside)
                    Spacer(Modifier.height(SHOW_GAP))
                    HeadlineTranscript(model, actions, edge)
                } else {
                    if (metrics.compact) {
                        Row(beside, verticalAlignment = Alignment.CenterVertically) { ShowName(model, actions, 2) }
                        Spacer(Modifier.weight(1f))
                    } else {
                        ShowName(model, actions, 1, Modifier.padding(horizontal = edge.dp).padding(bottom = SHOW_GAP))
                    }
                    Text(
                        title.text,
                        Modifier.fillMaxWidth().padding(horizontal = edge.dp).semantics { contentDescription = model.title }
                            .clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = stringResource(R.string.player_episode_details), onClick = actions.onEpisode),
                        color = model.colors.onSurface,
                        style = title.style,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        // One cover all along, so it shrinks to its corner and grows back instead of blinking.
        PlayerCover(model, scrub, Modifier.padding(start = edge.dp).size(cover), coverShape(cover))
    }
}

/** Air between the cover and the button above it. */
private val POSTER_TOP = 8.dp
private const val SMALL_COVER = 60f
private const val BIG_COVER = 0.74f
private val COVER_GAP = 16.dp
private val SHOW_GAP = 6.dp

@Composable
private fun ShowName(model: PlayerStyleModel, actions: PlayerStyleActions, lines: Int, modifier: Modifier = Modifier) {
    Text(
        model.show,
        modifier.clickable(remember { MutableInteractionSource() }, indication = null, onClick = actions.onShow),
        color = model.colors.primary,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = GoogleSansWeight.semiBold,
        maxLines = lines,
        overflow = TextOverflow.Ellipsis,
    )
}

/** With the transcript in its place, the title waits here in one line. */
@Composable
private fun TranscriptHeader(model: PlayerStyleModel, actions: PlayerStyleActions, modifier: Modifier) {
    val colors = model.colors
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).clickable(remember { MutableInteractionSource() }, indication = null, onClick = actions.onShow)) {
            Text(model.title, color = colors.onSurface, style = MaterialTheme.typography.titleMedium, fontWeight = GoogleSansWeight.semiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(model.show, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, fontWeight = GoogleSansWeight.medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        RoundIconButton(Icons.Rounded.Fullscreen, stringResource(R.string.player_inline_open_fullscreen_transcript), colors.plainButton(), actions.onFullscreenTranscript, Modifier.size(48.dp))
    }
}

@Composable
private fun HeadlineTranscript(model: PlayerStyleModel, actions: PlayerStyleActions, edge: Int) {
    // The line being spoken grows a little; the wider end keeps it inside the page's margin.
    val look = LocalTranscriptLook.current.copy(
        lineStyle = MaterialTheme.typography.headlineMedium.copy(fontWeight = GoogleSansWeight.semiBold, lineHeight = 1.2.em, letterSpacing = (-0.015).em),
        contentPadding = PaddingValues(start = edge.dp, end = (edge + 24).dp, top = 32.dp, bottom = 32.dp),
    )
    CompositionLocalProvider(LocalTranscriptLook provides look) {
        TranscriptView(
            transcript = model.state.currentTranscript,
            positionFlow = model.flows.position,
            colorScheme = model.colors,
            onSeek = actions.onTranscriptSeek,
            isSyncEnabled = model.followsTranscript,
            onSyncEnabledChange = actions.onFollowTranscript,
            transcriptUrl = model.episode.transcriptUrl,
        )
    }
}

/** The title ready to draw, and the [height] it takes. */
private class HeadlineTitle(val text: AnnotatedString, val style: TextStyle, val height: Dp)

/**
 * The title at the largest size that keeps it whole, unbroken and a few lines long; the part after a
 * colon or a dash follows smaller and [quiet]. Measured in dp, so a larger text setting never makes it outgrow the page.
 */
@Composable
private fun rememberHeadlineTitle(title: String, width: Dp, room: Dp, quiet: Color): HeadlineTitle {
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val density = LocalDensity.current
    val base = MaterialTheme.typography.displayLarge.copy(
        fontWeight = GoogleSansWeight.bold,
        letterSpacing = (-0.03).em,
        lineHeight = 1.06.em,
        lineBreak = LineBreak(LineBreak.Strategy.Balanced, LineBreak.Strictness.Default, LineBreak.WordBreak.Default),
        textDirection = TextDirection.Content,
        textAlign = TextAlign.Start,
    )
    return remember(title, width, room, density, base, quiet) {
        with(density) {
            val page = Constraints(maxWidth = width.roundToPx().coerceAtLeast(1), maxHeight = room.roundToPx().coerceAtLeast(1))
            val words = headlineWords(title)
            fun parted(size: Float) = buildAnnotatedString {
                append(words.lead)
                words.rest?.let {
                    val small = (size * REST_SHARE).coerceIn(REST_LEAST, REST_MOST).coerceAtMost(size * REST_CLOSEST)
                    // As a share of the big letters: large text settings do not scale all sizes alike.
                    withStyle(ParagraphStyle(lineHeight = (small * REST_LEADING / size).em)) {
                        withStyle(SpanStyle(quiet, fontSize = small.dp.toSp(), fontWeight = GoogleSansWeight.semiBold, letterSpacing = (-0.01).em)) { append(it) }
                    }
                }
            }
            val size = largestFittingSize(TITLE_LEAST, TITLE_MOST) { measurer.fits(parted(it), base.copy(fontSize = it.dp.toSp()), page, words.lead.length) }
            if (size != null) {
                val style = base.copy(fontSize = size.dp.toSp())
                return@remember HeadlineTitle(parted(size), style, measurer.measure(parted(size), style, TextOverflow.Ellipsis, constraints = page).size.height.toDp())
            }
            // Only a word too wide for the page, or a title too long for it, may hyphenate, and in the end shorten.
            val whole = AnnotatedString(title)
            val broken = base.copy(hyphens = Hyphens.Auto, lineBreak = LineBreak.Paragraph, lineHeight = 1.14.em)
            val largest = largestFittingSize(TITLE_LEAST, BROKEN_TITLE_MOST) { measurer.fits(whole, broken.copy(fontSize = it.dp.toSp()), page, wholeWords = false) }
            val style = broken.copy(fontSize = (largest ?: TITLE_LEAST).dp.toSp())
            HeadlineTitle(whole, style, measurer.measure(whole, style, TextOverflow.Ellipsis, constraints = page).size.height.toDp())
        }
    }
}

private const val TITLE_LEAST = 16f
private const val TITLE_MOST = 60f
private const val BROKEN_TITLE_MOST = 44f

/** Past this many lines big letters stop reading as a headline and look like a wall. */
private const val HEADLINE_LINES = 5

/** The second line's letters against the headline's, within sizes that read well. */
private const val REST_SHARE = 0.5f
private const val REST_LEAST = 20f
private const val REST_MOST = 28f
private const val REST_LEADING = 1.24f
private const val REST_CLOSEST = 0.8f

private fun TextMeasurer.fits(text: AnnotatedString, style: TextStyle, page: Constraints, lead: Int = text.length, wholeWords: Boolean = true): Boolean {
    // Asked with the page's own limits: Android wraps a text that may end in "…" differently from one that may not.
    val result = measure(text, style, TextOverflow.Ellipsis, constraints = page)
    if (result.hasVisualOverflow || result.isLineEllipsized(result.lineCount - 1)) return false
    if (!wholeWords) return true
    if (result.getLineForOffset((lead - 1).coerceAtLeast(0)) >= HEADLINE_LINES) return false
    // A line that ends in the middle of a word, other than where the [lead] stops, means the word was too wide for the page. Scripts that
    // break anywhere (Chinese, Japanese, Thai) have no such words.
    return (0 until result.lineCount - 1).none { line ->
        val end = result.getLineEnd(line)
        end != lead && end in 1 until text.length && text[end - 1].joinsWords() && text[end].joinsWords()
    }
}

private fun Char.joinsWords(): Boolean = isLetterOrDigit() && Character.UnicodeScript.of(code) in SPACED_SCRIPTS

private val SPACED_SCRIPTS = setOf(
    Character.UnicodeScript.LATIN, Character.UnicodeScript.CYRILLIC, Character.UnicodeScript.GREEK, Character.UnicodeScript.ARABIC,
    Character.UnicodeScript.HEBREW, Character.UnicodeScript.DEVANAGARI, Character.UnicodeScript.TAMIL, Character.UnicodeScript.HANGUL, Character.UnicodeScript.COMMON,
)

@Composable
private fun HeadlineButtons(model: PlayerStyleModel, actions: PlayerStyleActions, metrics: HeadlineMetrics, modifier: Modifier) {
    val colors = model.colors
    MediaDirection {
        Row(modifier.fillMaxWidth().height(metrics.cluster.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.weight(1.3f), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    SeekButton(model, forward = false, connectedShape(first = true, last = false, active = false, outer = 42.dp, inner = 12.dp), actions.onBack, Modifier.weight(1f).fillMaxHeight())
                    SeekButton(model, forward = true, connectedShape(first = false, last = true, active = false, outer = 42.dp, inner = 12.dp), actions.onForward, Modifier.weight(1f).fillMaxHeight())
                }
                val tools = buildList {
                    if (model.hasSupportPanel) {
                        add(speedTool(model, actions.onSpeed))
                    } else {
                        if (model.hasTranscript || model.transcriptLoading) add(transcriptTool(model, actions.onTranscript))
                        add(PlayerTool(Icons.AutoMirrored.Rounded.QueueMusic, stringResource(R.string.player_queue), actions.onQueue))
                    }
                    add(moreTool(actions.onMore))
                }
                ToolRow(tools, colors.copy(primary = colors.primaryContainer, onPrimary = colors.onPrimaryContainer), Modifier.weight(1f))
            }
            PlayShapeButton(model, PlayLook(PlayerShapes.Cookie9, PlayerShapes.Cookie4, colors.primary, colors.onPrimary), actions.onPlayPause, Modifier.size(metrics.cluster.dp))
        }
    }
}

@Composable
private fun transcriptTool(model: PlayerStyleModel, onClick: () -> Unit): PlayerTool {
    val ready = model.state.currentTranscript.isNotEmpty()
    return PlayerTool(Icons.Rounded.Subtitles, stringResource(R.string.player_transcript), onClick, active = model.showsTranscript, loading = model.transcriptLoading, enabled = ready)
}
