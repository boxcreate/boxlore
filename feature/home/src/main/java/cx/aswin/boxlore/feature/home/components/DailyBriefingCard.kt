package cx.aswin.boxlore.feature.home.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.analytics.AnalyticsHelper
import cx.aswin.boxlore.core.designsystem.R
import cx.aswin.boxlore.core.designsystem.briefing.BriefingControlsActions
import cx.aswin.boxlore.core.designsystem.briefing.BriefingControlsEnd
import cx.aswin.boxlore.core.designsystem.briefing.BriefingControlsLook
import cx.aswin.boxlore.core.designsystem.briefing.BriefingControlsState
import cx.aswin.boxlore.core.designsystem.briefing.BriefingEditorialTheme
import cx.aswin.boxlore.core.designsystem.briefing.BriefingHead
import cx.aswin.boxlore.core.designsystem.briefing.BriefingHeadSpec
import cx.aswin.boxlore.core.designsystem.briefing.BriefingPlayControls
import cx.aswin.boxlore.core.designsystem.briefing.BriefingPlayIntent
import cx.aswin.boxlore.core.designsystem.briefing.BriefingProgress
import cx.aswin.boxlore.core.designsystem.briefing.BriefingRoundButton
import cx.aswin.boxlore.core.designsystem.briefing.BriefingTimeline
import cx.aswin.boxlore.core.designsystem.briefing.briefingHeadlineStyle
import cx.aswin.boxlore.core.designsystem.briefing.briefingRegionLabel
import cx.aswin.boxlore.core.designsystem.briefing.briefingTextStyle
import cx.aswin.boxlore.core.designsystem.briefing.rememberBriefingPlayIntent
import cx.aswin.boxlore.core.designsystem.layout.BoxloreCardFamily
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.layout.boxloreCardWidth
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.model.Briefing
import cx.aswin.boxlore.core.model.Chapter
import cx.aswin.boxlore.core.model.EpisodeStatus
import cx.aswin.boxlore.feature.home.BriefPlace
import cx.aswin.boxlore.feature.home.HomeSectionsUiState
import cx.aswin.boxlore.feature.home.LocalHomeSectionsUiState
import kotlin.math.roundToInt

// Kept as a public state name for callers and existing Home contracts.
enum class DailyBriefingCardState { NORMAL, CONFIRM_DISMISS, CONFIRM_FOREVER }

/** What the player and the listener's history say about the card's Brief. */
class DailyBriefingPlayback(
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    /** The player has the Brief loaded, playing or not. */
    val isCurrent: Boolean = false,
    val status: EpisodeStatus? = null,
    /** The saved share heard, used until [place] is known. */
    val progress: Float? = null,
    /** The live place, which moves while the Brief plays; the card reads it only where it is drawn. */
    val place: () -> BriefPlace? = { null },
)

/** What the card's buttons do. */
class DailyBriefingActions(
    /** Listen or Resume: from where the listener left it, or from the place given (a finished Brief starts over). */
    val onPlay: (Long?) -> Unit,
    val onPause: () -> Unit,
    /** Play from a place in the Brief, in milliseconds. */
    val onPlayFrom: (Long) -> Unit,
    val onOpen: () -> Unit,
    val onDismiss: () -> Unit,
    val onDismissForever: () -> Unit = {},
    val onFeedback: () -> Unit = {},
)

/**
 * Today's Brief on Home: the edition's cover with the logo in its cut-out corner, the headline, its
 * buttons and its stories on a line. The whole card opens the Brief page, which continues in the same colours.
 */
@Composable
fun DailyBriefingCard(
    briefing: Briefing,
    chapters: List<Chapter>,
    playback: DailyBriefingPlayback,
    actions: DailyBriefingActions,
    modifier: Modifier = Modifier,
) {
    val card = rememberBriefCardState(briefing)
    // Kept above the card's two layouts and its hide question, so a tap the player hasn't answered yet survives them.
    val listening = rememberBriefListening(briefing, chapters, playback)
    val tablet = LocalBoxloreWindowLayout.current.usesTabletLayout
    BriefingEditorialTheme(briefing.region) {
        Surface(
            onClick = { if (card.step == DailyBriefingCardState.NORMAL) actions.onOpen() },
            shape = RoundedCornerShape(40.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = modifier.boxloreCardWidth(if (tablet) BoxloreCardFamily.Reading else BoxloreCardFamily.Hero).fillMaxWidth(),
        ) {
            BoxWithConstraints {
                val body: @Composable (Dp) -> Unit = { titleRight -> BriefingCardBody(briefing, chapters, listening, actions, card, titleRight) }
                val hide: @Composable (Modifier, Boolean) -> Unit = { hideModifier, ringed -> BriefingHideButton(briefing, card, hideModifier, ringed) }
                if (maxWidth >= SIDE_BY_SIDE_WIDTH) SideBySideCard(briefing, hide, body) else StackedCard(briefing, hide, body)
            }
        }
    }
}

/** Phones and narrow panes: the cover across the card, everything else below it. */
@Composable
private fun StackedCard(briefing: Briefing, hide: @Composable (Modifier, Boolean) -> Unit, body: @Composable (Dp) -> Unit) {
    Column(Modifier.padding(8.dp)) {
        Box {
            BriefingCardHead(briefing, BriefingHeadSpec.Card)
            // Inside the picture like the date below it, on its right in every layout direction.
            hide(Modifier.align(AbsoluteAlignment.TopRight).padding(BriefingHeadSpec.Card.badgeInset), true)
        }
        Box(Modifier.padding(top = 20.dp)) { body(12.dp) }
    }
}

/** Tablets and other wide cards: the cover as tall as the card, everything else beside it. */
@Composable
private fun SideBySideCard(briefing: Briefing, hide: @Composable (Modifier, Boolean) -> Unit, body: @Composable (Dp) -> Unit) {
    Layout(
        modifier = Modifier.padding(12.dp),
        content = {
            BriefingCardHead(briefing, BriefingHeadSpec.WideCard)
            // The headline and the hide question's title end before the hide button.
            Box(Modifier.padding(top = 8.dp)) { body(60.dp) }
            hide(Modifier, false)
        },
    ) { measurables, constraints ->
        val cover = (constraints.maxWidth * 0.45f).roundToInt().coerceIn(232.dp.roundToPx(), 320.dp.roundToPx())
        val gap = 16.dp.roundToPx()
        val details = measurables[1].measure(Constraints.fixedWidth(constraints.maxWidth - cover - gap))
        val height = maxOf(details.height, BriefingHeadSpec.WideCard.height.roundToPx())
        val picture = measurables[0].measure(Constraints.fixed(cover, height))
        val hideButton = measurables[2].measure(Constraints())
        layout(constraints.maxWidth, height) {
            // Not mirrored: like the picture itself, Hide keeps its side in every layout direction.
            details.place(cover + gap, (height - details.height) / 2)
            picture.place(0, 0)
            hideButton.place(constraints.maxWidth - hideButton.width, 0)
        }
    }
}

/** The card shows its edition by picture and colour; TalkBack hears its name. */
@Composable
private fun BriefingCardHead(briefing: Briefing, spec: BriefingHeadSpec) {
    BriefingHead(
        region = briefing.region,
        editionDate = briefing.date,
        spec = spec,
        coverModifier = Modifier.testTag("home_brief_cover"),
        coverDescription = stringResource(R.string.briefing_region_edition, stringResource(briefingRegionLabel(briefing.region))),
    )
}

@Composable
private fun BriefingHideButton(briefing: Briefing, card: BriefCardState, modifier: Modifier, ringed: Boolean) {
    val normal = card.step == DailyBriefingCardState.NORMAL
    Box(modifier) {
        BriefingRoundButton(
            icon = Icons.Rounded.Close,
            description = stringResource(if (normal) R.string.briefing_hide else R.string.briefing_cancel_hide),
            onClick = {
                briefing.track(if (normal) "dismiss_initiated" else "dismiss_cancelled")
                card.setStep(if (normal) DailyBriefingCardState.CONFIRM_DISMISS else DailyBriefingCardState.NORMAL)
            },
            modifier = Modifier.testTag("home_brief_hide"),
            ringed = ringed,
            iconSize = 20.dp,
        )
    }
}

/** Under or beside the head: the headline, buttons and stories, or the question a hide asks. The title keeps [titleRight] free for Hide. */
@Composable
private fun BriefingCardBody(briefing: Briefing, chapters: List<Chapter>, listening: BriefListening, actions: DailyBriefingActions, card: BriefCardState, titleRight: Dp) {
    AnimatedContent(card.step, label = "briefHomeState") { step ->
        when (step) {
            DailyBriefingCardState.NORMAL -> BriefingCardStory(briefing, chapters, listening, actions, card, titleRight)
            DailyBriefingCardState.CONFIRM_DISMISS -> HideQuestion(
                titleRight = titleRight,
                title = stringResource(R.string.briefing_hide_today_title),
                description = stringResource(R.string.briefing_hide_today_description),
            ) {
                BriefingButtonPair(
                    primary = stringResource(R.string.briefing_hide_today),
                    onPrimary = {
                        briefing.track("dismissed_today")
                        card.confirmHide()
                        actions.onDismiss()
                    },
                    primaryModifier = Modifier.testTag("home_brief_hide_today"),
                    secondary = stringResource(R.string.briefing_always_hide),
                    onSecondary = {
                        briefing.track("dismiss_forever_initiated")
                        card.setStep(DailyBriefingCardState.CONFIRM_FOREVER)
                    },
                    secondaryModifier = Modifier.testTag("home_brief_always_hide"),
                )
            }
            DailyBriefingCardState.CONFIRM_FOREVER -> HideQuestion(
                titleRight = titleRight,
                title = stringResource(R.string.briefing_always_hide_title),
                description = stringResource(R.string.briefing_always_hide_description),
            ) {
                BriefingButtonPair(
                    primary = stringResource(R.string.briefing_confirm_always_hide),
                    onPrimary = {
                        briefing.track("dismissed_forever")
                        card.confirmHide()
                        actions.onDismissForever()
                    },
                    primaryModifier = Modifier.testTag("home_brief_confirm_always_hide"),
                    secondary = stringResource(R.string.briefing_send_feedback),
                    onSecondary = {
                        briefing.track("feedback_clicked")
                        actions.onFeedback()
                    },
                )
            }
        }
    }
}

/** Where the listener is in the card's Brief, and what its buttons show. */
private class BriefListening(val progress: BriefingProgress, val intent: BriefingPlayIntent, val isBuffering: Boolean)

@Composable
private fun rememberBriefListening(briefing: Briefing, chapters: List<Chapter>, playback: DailyBriefingPlayback): BriefListening {
    val live by rememberUpdatedState(playback)
    // The length alone, so the place moving while it plays never recomposes the card.
    val durationMs by remember { derivedStateOf { live.place()?.durationMs ?: 0L } }
    val timeline = remember(chapters, durationMs) { BriefingTimeline(chapters, durationMs) }
    // Without a saved place the share heard still says where the listener is.
    val playerMs = remember(timeline) { { live.place()?.positionMs ?: ((live.progress?.takeIf { it.isFinite() } ?: 0f) * timeline.totalMs).toLong() } }
    val edition = HomeSectionsUiState.briefKey(briefing.region, briefing.date)
    val intent = rememberBriefingPlayIntent(edition, playback.isPlaying, playback.isBuffering, playerMs)
    val over by remember(playerMs) { derivedStateOf { timeline.isOverAt(playerMs()) } }
    val begun by remember(playerMs) { derivedStateOf { playerMs() > 0 } }
    // While the player has the Brief its place decides, so pausing a replay never shows it as heard to the end.
    val finished = !intent.showsPlaying && !intent.isMoving && (over || (playback.status == EpisodeStatus.COMPLETED && !playback.isCurrent))
    val started = !finished && (intent.showsPlaying || intent.hasPlayed || playback.status == EpisodeStatus.IN_PROGRESS || (playback.isCurrent && begun))
    val progress = remember(timeline, started, finished, intent) { BriefingProgress(timeline, started, finished) { intent.placeMs(playerMs()) } }
    return BriefListening(progress, intent, playback.isBuffering)
}

@Composable
private fun BriefingCardStory(briefing: Briefing, chapters: List<Chapter>, listening: BriefListening, actions: DailyBriefingActions, card: BriefCardState, titleRight: Dp) {
    val (progress, intent) = listening.progress to listening.intent
    val timeline = progress.timeline
    val playFrom = { action: String, placeMs: Long ->
        briefing.track(action, mapOf("chapter_index" to timeline.storyAt(placeMs), "source" to "home_banner"))
        intent.play(placeMs)
        actions.onPlayFrom(placeMs)
    }
    Column {
        Text(
            briefing.title,
            Modifier.absolutePadding(left = 12.dp, right = titleRight),
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
            style = briefingHeadlineStyle(25, 30),
        )
        BriefingCardButtons(progress, intent, listening.isBuffering, actions, playFrom, Modifier.padding(top = 18.dp))
        AnimatedVisibility(chapters.isNotEmpty(), label = "briefStories") {
            BriefingCardStories(
                chapters = chapters,
                progress = progress,
                expanded = card.expanded,
                onExpandedChange = { expanded ->
                    card.setExpanded(expanded)
                    briefing.track("card_chapters_toggled", mapOf("expanded" to expanded))
                },
                onPlayStory = { story -> playFrom("story_play_clicked", timeline.startOf(story)) },
                modifier = Modifier.padding(top = 12.dp),
            )
        }
    }
}

@Composable
private fun BriefingCardButtons(progress: BriefingProgress, intent: BriefingPlayIntent, buffering: Boolean, actions: DailyBriefingActions, playFrom: (String, Long) -> Unit, modifier: Modifier) {
    val timeline = progress.timeline
    val hasNext by remember(progress) { derivedStateOf { timeline.nextFrom(progress.placeMs) != null } }
    BriefingPlayControls(
        state = BriefingControlsState(progress.started, intent.showsPlaying, buffering, hasNext, BriefingControlsEnd.Open),
        look = BriefingControlsLook(
            listen = stringResource(R.string.briefing_card_listen),
            pause = stringResource(R.string.briefing_card_pause),
            resume = stringResource(R.string.briefing_card_resume),
        ),
        actions = BriefingControlsActions(
            onPlayPause = {
                if (intent.showsPlaying) {
                    intent.pause()
                    actions.onPause()
                } else {
                    val placeMs = 0L.takeIf { progress.finished }
                    intent.play(placeMs)
                    actions.onPlay(placeMs)
                }
            },
            onPrevious = { playFrom("previous_story_clicked", timeline.previousFrom(progress.placeMs)) },
            onNext = { timeline.nextFrom(progress.placeMs)?.let { playFrom("next_story_clicked", it) } },
            onEnd = actions.onOpen,
        ),
        modifier = modifier,
    )
}

private fun Briefing.track(action: String, extra: Map<String, Any> = emptyMap()) = AnalyticsHelper.trackDailyBriefingInteraction(action, region, date, extra)

@Composable
private fun HideQuestion(titleRight: Dp, title: String, description: String, choices: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, Modifier.absolutePadding(left = 12.dp, right = titleRight), style = briefingTextStyle(22, 28))
        Text(
            description,
            Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = briefingTextStyle(15, 21, GoogleSansWeight.regular),
        )
        choices()
    }
}

/** The card's width from which the cover stands beside the text instead of above it. */
private val SIDE_BY_SIDE_WIDTH = 560.dp

/** The Brief's paired buttons: rounded at the outer ends, square-ish where they meet. */
private val BriefingLeadingShape = RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp, topEnd = 8.dp, bottomEnd = 8.dp)
private val BriefingTrailingShape = RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp, topEnd = 28.dp, bottomEnd = 28.dp)

/** Both buttons of a pair squash to this while pressed, as boxlore's other paired buttons do. */
private val BriefingPressedShape = RoundedCornerShape(18.dp)

/**
 * A hide step's two choices laid out like the card's Listen / Open pair: the confirm action filled,
 * the other tonal, side by side across the card and growing together with the text.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
@Suppress("LongParameterList") // Two buttons' labels, actions and test hooks.
private fun BriefingButtonPair(
    primary: String,
    onPrimary: () -> Unit,
    secondary: String,
    onSecondary: () -> Unit,
    primaryModifier: Modifier = Modifier,
    secondaryModifier: Modifier = Modifier,
) {
    Row(
        modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min).testTag("home_brief_confirm_pair"),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Button(
            onClick = onPrimary,
            shapes = ButtonDefaults.shapes(shape = BriefingLeadingShape, pressedShape = BriefingPressedShape),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
            modifier = primaryModifier.weight(1f).fillMaxHeight().heightIn(min = 56.dp),
        ) { Text(primary, textAlign = TextAlign.Center, style = briefingTextStyle(15, 20)) }
        FilledTonalButton(
            onClick = onSecondary,
            shapes = ButtonDefaults.shapes(shape = BriefingTrailingShape, pressedShape = BriefingPressedShape),
            colors = ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
            modifier = secondaryModifier.weight(1f).fillMaxHeight().heightIn(min = 56.dp),
        ) { Text(secondary, textAlign = TextAlign.Center, style = briefingTextStyle(15, 20)) }
    }
}

/** The Brief card's hide step and story list, with their setters. */
private class BriefCardState(
    val step: DailyBriefingCardState,
    val expanded: Boolean,
    val setStep: (DailyBriefingCardState) -> Unit,
    val setExpanded: (Boolean) -> Unit,
    /** The listener confirmed a hide: the saved step resets once the card leaves. */
    val confirmHide: () -> Unit,
)

/**
 * Home keeps the hide step and the story list above its grid ([LocalHomeSectionsUiState]), so they
 * survive window changes; elsewhere (a single card in a test or preview) the card keeps its own.
 */
@Composable
private fun rememberBriefCardState(briefing: Briefing): BriefCardState {
    val sections = LocalHomeSectionsUiState.current
    val edition = HomeSectionsUiState.briefKey(briefing.region, briefing.date)
    var localExpanded by remember(briefing.region, briefing.date) { mutableStateOf(false) }
    var localStep by remember(briefing.region, briefing.date) { mutableStateOf(DailyBriefingCardState.NORMAL) }
    val setStep: (DailyBriefingCardState) -> Unit = if (sections != null) { value -> sections.setBriefStep(edition, value) } else { value -> localStep = value }
    val setExpanded: (Boolean) -> Unit = if (sections != null) { value -> sections.setBriefExpanded(edition, value) } else { value -> localExpanded = value }
    // A confirmed hide resets the saved step once the card leaves, so the Brief comes back (turned on
    // again in Settings) as its normal card, not on the question it was hidden from.
    // Read straight from the state in onDispose: the card can leave before it recomposes after a hide.
    val hideConfirmed = remember(briefing.region, briefing.date) { mutableStateOf(false) }
    val currentSetStep by rememberUpdatedState(setStep)
    val currentSetExpanded by rememberUpdatedState(setExpanded)
    DisposableEffect(briefing.region, briefing.date) {
        onDispose {
            if (hideConfirmed.value) {
                currentSetStep(DailyBriefingCardState.NORMAL)
                currentSetExpanded(false)
            }
        }
    }
    return BriefCardState(
        step = sections?.briefStep(edition) ?: localStep,
        expanded = sections?.briefExpanded(edition) ?: localExpanded,
        setStep = setStep,
        setExpanded = setExpanded,
        confirmHide = { hideConfirmed.value = true },
    )
}
