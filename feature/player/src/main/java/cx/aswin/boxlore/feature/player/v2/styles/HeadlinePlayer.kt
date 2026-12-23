package cx.aswin.boxlore.feature.player.v2.styles

import androidx.compose.animation.AnimatedContent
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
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
import cx.aswin.boxlore.feature.player.v2.logic.largestFittingSize

/**
 * Headline: the episode's title as big as the page allows, on the cover's own colour. One tap swaps
 * it for the words being spoken. [model] carries the strong-ground colours; [edge] is the page's side
 * margin, which only the progress wave runs through.
 */
@Composable
internal fun HeadlinePlayer(model: PlayerStyleModel, actions: PlayerStyleActions, scrub: PlayerScrub, space: PlayerStyleSpace, section: PlayerStyleSection, edge: Int) {
    val metrics = remember(space, section) { headlineMetrics(space, section) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(metrics.gap.dp)) {
        if (section != PlayerStyleSection.Transport) {
            ShowRow(model, actions, scrub, Modifier.height(metrics.header.dp).padding(horizontal = edge.dp), minOf(metrics.header, 60f).dp)
            TitleOrTranscript(model, actions, Modifier.height(metrics.title.dp), edge)
        }
        if (section != PlayerStyleSection.Heading) {
            Column(Modifier.height(metrics.progress.dp)) {
                // On a phone the wave comes in from the screen's own edge; the episode still starts under its title.
                val lead = if (section == PlayerStyleSection.Full && !model.hasSupportPanel) edge.dp else 0.dp
                WaveProgress(model, scrub, actions.onSeek, Modifier.padding(start = edge.dp - lead, end = edge.dp), WaveSpec.Bold, lead = lead)
                ProgressTimes(model, scrub, Modifier.weight(1f).padding(horizontal = edge.dp), MaterialTheme.typography.titleMedium, model.colors.onSurface) {
                    if (model.hasChapters || model.chaptersLoading) ChapterChip(model, scrub, actions.onChapters)
                }
            }
            HeadlineButtons(model, actions, metrics, Modifier.padding(horizontal = edge.dp))
        }
    }
}

@Composable
private fun ShowRow(model: PlayerStyleModel, actions: PlayerStyleActions, scrub: PlayerScrub, modifier: Modifier, cover: Dp) {
    val colors = model.colors
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        PlayerCover(model, scrub, Modifier.size(cover), coverShape(cover), proxyWidth = 240)
        Column(Modifier.weight(1f).clickable(remember { MutableInteractionSource() }, indication = null, onClick = actions.onShow)) {
            // With the transcript in its place, the title waits here in one line.
            if (model.showsTranscript) {
                Text(model.title, color = colors.onSurface, style = MaterialTheme.typography.titleMedium, fontWeight = GoogleSansWeight.semiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(
                model.show,
                color = if (model.showsTranscript) colors.onSurfaceVariant else colors.onSurface,
                style = if (model.showsTranscript) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleMedium,
                fontWeight = GoogleSansWeight.medium,
                maxLines = if (model.showsTranscript) 1 else 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (model.showsTranscript) {
            RoundIconButton(Icons.Rounded.Fullscreen, stringResource(R.string.player_inline_open_fullscreen_transcript), colors.plainButton(), actions.onFullscreenTranscript, Modifier.size(48.dp))
        }
    }
}

@Composable
private fun TitleOrTranscript(model: PlayerStyleModel, actions: PlayerStyleActions, modifier: Modifier, edge: Int) {
    AnimatedContent(
        model.showsTranscript,
        modifier.fillMaxWidth().clipToBounds(),
        transitionSpec = {
            val up = if (targetState) 1 else -1
            (fadeIn(tween(260, 80)) + slideInVertically(spring(0.85f, 320f)) { up * it / 6 }) togetherWith (fadeOut(tween(160)) + slideOutVertically(tween(220)) { -up * it / 6 })
        },
        label = "headlineTranscript",
    ) { transcript ->
        if (transcript) {
            // The line being spoken grows a little; the wider end keeps it inside the page's margin.
            val look = LocalTranscriptLook.current.copy(
                lineStyle = MaterialTheme.typography.headlineMedium.copy(fontWeight = GoogleSansWeight.semiBold, lineHeight = 1.2.em, letterSpacing = (-0.015).em),
                contentPadding = PaddingValues(start = edge.dp, end = (edge + 16).dp, top = 32.dp, bottom = 32.dp),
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
        } else {
            GiantTitle(model, actions, Modifier.fillMaxSize().padding(horizontal = edge.dp))
        }
    }
}

/** The title at the largest size at which it fits whole, with no word broken across lines. */
@Composable
private fun GiantTitle(model: PlayerStyleModel, actions: PlayerStyleActions, modifier: Modifier) {
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val density = LocalDensity.current
    val base = MaterialTheme.typography.displayLarge.copy(
        fontWeight = GoogleSansWeight.bold,
        letterSpacing = (-0.04).em,
        lineHeight = 1.04.em,
        lineBreak = LineBreak.Heading,
        textDirection = TextDirection.Content,
        textAlign = TextAlign.Start,
    )
    BoxWithConstraints(modifier, contentAlignment = Alignment.CenterStart) {
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val title = model.title
        val style = remember(title, width, height, density, base) {
            // Measured in dp, so a larger text setting never makes the biggest letters outgrow the page.
            val size = largestFittingSize(TITLE_LEAST, TITLE_MOST) { with(density) { measurer.fits(title, base.copy(fontSize = it.dp.toSp()), width, height) } }
            if (size != null) return@remember base.copy(fontSize = with(density) { size.dp.toSp() })
            // Only a word too wide for the page, or a title too long for it, may hyphenate, and in the end shorten.
            val broken = base.copy(hyphens = Hyphens.Auto, lineBreak = LineBreak.Paragraph, lineHeight = 1.14.em)
            val largest = largestFittingSize(TITLE_LEAST, BROKEN_TITLE_MOST) { with(density) { measurer.fits(title, broken.copy(fontSize = it.dp.toSp()), width, height, wholeWords = false) } }
            broken.copy(fontSize = with(density) { (largest ?: TITLE_LEAST).dp.toSp() })
        }
        Text(
            title,
            Modifier.fillMaxWidth().clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = stringResource(R.string.player_episode_details), onClick = actions.onEpisode),
            color = model.colors.onSurface,
            style = style,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private const val TITLE_LEAST = 24f
private const val TITLE_MOST = 84f
private const val BROKEN_TITLE_MOST = 44f

private fun TextMeasurer.fits(text: String, style: TextStyle, width: Int, height: Int, wholeWords: Boolean = true): Boolean {
    // Asked with the page's own limits: Android wraps a text that may end in "…" differently from one that may not.
    val result = measure(text, style, TextOverflow.Ellipsis, constraints = Constraints(maxWidth = width, maxHeight = height))
    if (result.hasVisualOverflow || result.isLineEllipsized(result.lineCount - 1)) return false
    if (!wholeWords) return true
    // A line that ends in the middle of a word means the word was too wide for the page. Scripts that
    // break anywhere (Chinese, Japanese, Thai) have no such words.
    return (0 until result.lineCount - 1).none { line ->
        val end = result.getLineEnd(line)
        end in 1 until text.length && text[end - 1].joinsWords() && text[end].joinsWords()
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
