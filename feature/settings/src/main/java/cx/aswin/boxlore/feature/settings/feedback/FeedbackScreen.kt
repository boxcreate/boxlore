package cx.aswin.boxlore.feature.settings.feedback

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cx.aswin.boxlore.core.analytics.AnalyticsHelper
import cx.aswin.boxlore.core.designsystem.analytics.TrackScreenView
import cx.aswin.boxlore.core.designsystem.components.BoxloreDropdownMenu
import cx.aswin.boxlore.core.designsystem.components.rememberBoxloreMenuState
import cx.aswin.boxlore.core.designsystem.layout.BoxloreCardFamily
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxlorePaneWidth
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.layout.boxloreCardWidth
import cx.aswin.boxlore.core.designsystem.layout.boxloreHorizontalSafePadding
import cx.aswin.boxlore.core.designsystem.layout.boxloreReadingColumn
import cx.aswin.boxlore.core.designsystem.text.asString
import cx.aswin.boxlore.core.prefs.BoxcastPrefs
import cx.aswin.boxlore.core.support.SupportRepository
import cx.aswin.boxlore.feature.settings.R
import kotlinx.coroutines.launch

/** Below this height the full layout scrolls instead of stretching the message card. */
internal val FEEDBACK_TALL_ENOUGH = 600.dp
private val FEEDBACK_SHORT_MESSAGE_HEIGHT = 220.dp

/**
 * Feedback: the conversation list once there are conversations, otherwise straight to "Share
 * your thoughts"; one conversation from the list or a reply notification ([openThreadId]). A link's
 * [topic] opens the form on it, unless the link also names a conversation. On a landscape tablet the
 * list and the conversation sit side by side.
 */
@Composable
fun FeedbackScreen(
    supportRepository: SupportRepository,
    boxcastPrefs: BoxcastPrefs,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    bottomContentPadding: Dp = 0.dp,
    openThreadId: String? = null,
    topic: FeedbackTopic? = null,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    var pane by rememberSaveable(stateSaver = FeedbackPaneSaver) { mutableStateOf(initialFeedbackPane(openThreadId, supportRepository.hasConversations, topic != null)) }
    var composeSession by rememberSaveable { mutableIntStateOf(0) }
    var loadFailed by remember { mutableStateOf(false) }
    // Kept here, so the list's scroll position survives it being hidden behind a conversation on phones.
    val listState = rememberLazyListState()
    val threads by supportRepository.threads.collectAsStateWithLifecycle()
    val refresh: () -> Unit = {
        scope.launch { loadFailed = supportRepository.refresh() == null && supportRepository.threads.value == null }
    }
    // The list is fresh each time it shows: replies read or sent elsewhere change its statuses.
    LaunchedEffect(pane == FeedbackPane.List) { if (pane == FeedbackPane.List || supportRepository.threads.value == null) refresh() }
    val split = feedbackUsesSplit(LocalBoxlorePaneWidth.current, LocalBoxloreWindowLayout.current)
    // Side by side, the conversation shown for the list becomes the selection, so narrowing the window keeps it open.
    val newestId = threads?.firstOrNull()?.id
    LaunchedEffect(split, newestId, threads != null) {
        if (split && pane == FeedbackPane.List && threads != null) pane = newestId?.let { FeedbackPane.Thread(it) } ?: FeedbackPane.Compose
    }
    // A reply push brings the list's statuses up to date while Feedback is open.
    LaunchedEffect(supportRepository) { supportRepository.pushedReplies.collect { refresh() } }
    val goBack: () -> Unit = { feedbackBack(pane, supportRepository.hasConversations, split)?.let { pane = it } ?: onBack() }
    val openCompose: () -> Unit = {
        composeSession += 1
        pane = FeedbackPane.Compose
    }
    val listActions = FeedbackListActions(
        onOpen = { pane = FeedbackPane.Thread(it) },
        onNew = openCompose,
        onRetry = refresh,
        onRate = {
            AnalyticsHelper.trackStoreReviewOpened(method = "store_page", source = "feedback_list")
            openPlayStorePage(context)
        },
        onGitHub = { uriHandler.openUri(FEEDBACK_GITHUB_NEW_ISSUE_URL) },
        onBack = onBack,
    )
    val callbacks = FeedbackDetailCallbacks(
        back = goBack,
        leave = onBack,
        newFeedback = openCompose,
        // A message that became a conversation goes to the list; one through the old form leaves.
        sent = { repliesInApp -> if (repliesInApp) pane = FeedbackPane.List else onBack() },
    )
    FeedbackPanesLayout(
        split = split,
        pane = pane,
        threads = threads,
        // Back to the list slides here; Back that leaves Feedback is the app's, like any other page.
        backToList = goBack.takeIf { feedbackBack(pane, supportRepository.hasConversations, split) != null },
        list = { listModifier, selectedId -> FeedbackListScreen(threads, loadFailed, selectedId, bottomContentPadding, listActions, listModifier, listState) },
        detail = { detail, showBack ->
            // Only the first form is the link's: a later "New" starts blank.
            val session = FeedbackComposeSession(composeSession, topic.takeIf { composeSession == 0 })
            FeedbackDetailPane(supportRepository, boxcastPrefs, detail, session, bottomContentPadding, callbacks, showBack)
        },
        modifier = modifier,
    )
}

internal class FeedbackComposeActions(
    val onBack: () -> Unit,
    val onCategorySelected: (String) -> Unit,
    val onMessageChanged: (String) -> Unit,
    val onAttachDiagnosticsChanged: (Boolean) -> Unit,
    val onPhotosPicked: (List<Uri>) -> Unit,
    val onRemovePhoto: (PickedPhoto) -> Unit,
    val onSubmit: () -> Unit,
    val onPreviewDiagnostics: () -> Unit,
    val onDiscardDraft: () -> Unit,
)

/**
 * The compose screen until the message is sent, then [FeedbackSentScreen], whose Done calls [onDone].
 * [imeBottom] is the keyboard's height (tests pass their own).
 */
@Composable
internal fun FeedbackContent(
    state: FeedbackUiState,
    actions: FeedbackComposeActions,
    boxcastPrefs: BoxcastPrefs,
    bottomContentPadding: Dp,
    modifier: Modifier = Modifier,
    imeBottom: Dp = WindowInsets.ime.asPaddingValues().calculateBottomPadding(),
    onDone: () -> Unit = actions.onBack,
) {
    if (state.isSuccess) {
        FeedbackSentScreen(
            boxcastPrefs = boxcastPrefs,
            repliesInApp = state.repliesInApp,
            photosDropped = state.photosDropped,
            onDone = onDone,
            bottomContentPadding = bottomContentPadding,
            modifier = modifier,
        )
    } else {
        FeedbackComposeScreen(state = state, actions = actions, bottomContentPadding = bottomContentPadding, imeBottom = imeBottom, modifier = modifier)
    }
}

/** True while the listener is writing: the message has focus and the keyboard is up. */
internal fun isTypingLayout(messageFocused: Boolean, imeBottom: Dp): Boolean = messageFocused && imeBottom > 0.dp

/** Space under the content: the keyboard while it's up, otherwise the app's bottom chrome and the system bar. */
internal fun feedbackBottomPadding(imeBottom: Dp, chrome: Dp, systemBar: Dp): Dp = if (imeBottom > 0.dp) imeBottom else chrome + systemBar

/**
 * One layout for every state, so the message field is never replaced: the keyboard coming up
 * (the typing layout) or the window getting short (scrolling) only changes what sits around it,
 * and the field keeps its focus, cursor and the text being composed.
 */
@Composable
internal fun FeedbackComposeScreen(
    state: FeedbackUiState,
    actions: FeedbackComposeActions,
    bottomContentPadding: Dp,
    imeBottom: Dp,
    modifier: Modifier = Modifier,
) {
    TrackScreenView("feedback")
    var messageFocused by rememberSaveable { mutableStateOf(false) }
    val systemBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val typing = isTypingLayout(messageFocused, imeBottom)
    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = state.meta.maxPhotos.coerceAtLeast(2)),
    ) { uris -> actions.onPhotosPicked(uris) }
    val pickPhotos = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    val scroll = rememberScrollState()

    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .boxloreHorizontalSafePadding()
                .feedbackBottomSpace(chrome = bottomContentPadding, extra = systemBar, imeBottom = imeBottom),
            contentAlignment = Alignment.TopCenter,
        ) {
            // Sideways phones keep the form in the same centred reading column as the rest of Settings.
            Column(Modifier.fillMaxSize().boxloreCardWidth(BoxloreCardFamily.Utility).boxloreReadingColumn()) {
                if (typing) TypingHeader(state, actions) else TopRow(state, actions)
                ComposeFields(state, actions, typing, scroll, onMessageFocused = { messageFocused = it }, onAddPhoto = pickPhotos)
                if (typing) {
                    FeedbackTypingBar(
                        state = state,
                        onAddPhoto = pickPhotos,
                        onToggleDiagnostics = { actions.onAttachDiagnosticsChanged(!state.attachDiagnostics) },
                        onSend = actions.onSubmit,
                    )
                }
            }
        }
    }
}

/** Everything between the header and the typing bar. While typing the field takes the room the keyboard leaves; a short window otherwise scrolls. */
@Composable
private fun ColumnScope.ComposeFields(
    state: FeedbackUiState,
    actions: FeedbackComposeActions,
    typing: Boolean,
    scroll: ScrollState,
    onMessageFocused: (Boolean) -> Unit,
    onAddPhoto: () -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    val editable = !state.isSubmitting
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        val stretch = typing || maxHeight >= FEEDBACK_TALL_ENOUGH
        Column(Modifier.fillMaxSize().then(if (stretch) Modifier else Modifier.verticalScroll(scroll))) {
            if (!typing) {
                Intro(state)
                FeedbackTypePills(
                    choices = state.choices,
                    selected = state.choice,
                    enabled = editable,
                    onSelect = actions.onCategorySelected,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp),
                )
            }
            FeedbackMessageCard(
                value = state.message,
                onValueChange = actions.onMessageChanged,
                placeholder = state.choice.placeholder.asString(),
                maxChars = state.meta.maxBody,
                readOnly = !editable,
                onFocusChanged = onMessageFocused,
                modifier = Modifier
                    .padding(start = 16.dp, end = 16.dp, top = if (typing) 8.dp else 16.dp)
                    .fillMaxWidth()
                    .then(if (stretch) Modifier.weight(1f) else Modifier.height(FEEDBACK_SHORT_MESSAGE_HEIGHT)),
            )
            if (!typing) AttachRows(state, onAddPhoto = onAddPhoto, actions = actions)
            (state.errorMessage ?: state.limitMessage)?.let { error -> ErrorLine(error.asString(), small = typing) }
            if (!typing) SendFooter(state, onSubmit = actions.onSubmit, onPrivacy = { uriHandler.openUri(FEEDBACK_PRIVACY_URL) })
        }
    }
}

/** Photos (while the server allows them) and the diagnostics switch, under the message. */
@Composable
private fun AttachRows(state: FeedbackUiState, onAddPhoto: () -> Unit, actions: FeedbackComposeActions) {
    if (state.meta.photosEnabled) {
        FeedbackPhotoRow(
            photos = state.photos,
            canAdd = state.canAddPhotos,
            canRemove = !state.isSubmitting,
            maxPhotos = state.meta.maxPhotos,
            onAdd = onAddPhoto,
            onRemove = actions.onRemovePhoto,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp),
        )
    }
    FeedbackDiagnosticsRow(
        checked = state.attachDiagnostics,
        enabled = !state.isSubmitting,
        onCheckedChange = actions.onAttachDiagnosticsChanged,
        modifier = Modifier.padding(start = 20.dp, end = 16.dp, top = 8.dp),
    )
}

@Composable
private fun ErrorLine(text: String, small: Boolean) {
    Text(
        text,
        style = if (small) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
    )
}

@Composable
private fun ColumnScope.SendFooter(state: FeedbackUiState, onSubmit: () -> Unit, onPrivacy: () -> Unit) {
    FeedbackSendButton(
        enabled = state.canSend,
        sending = state.isSubmitting,
        onClick = onSubmit,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp).fillMaxWidth().height(64.dp),
    )
    FeedbackPrivacyLink(onOpen = onPrivacy, modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 4.dp))
}

@Composable
private fun Intro(state: FeedbackUiState) {
    Column(Modifier.padding(horizontal = 20.dp)) {
        Text(stringResource(R.string.feedback_form_title), style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(R.string.feedback_form_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // The link's own words, as plain text under the translated subtitle, never in place of it.
        state.prompt?.let { prompt ->
            Spacer(Modifier.height(12.dp))
            Text(prompt, style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag(FEEDBACK_PROMPT_TAG))
        }
        state.shownNotice?.let { notice ->
            Spacer(Modifier.height(12.dp))
            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                Text(
                    notice.asString(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
        }
    }
}

@Composable
internal fun TypingHeader(state: FeedbackUiState, actions: FeedbackComposeActions) {
    // One row above the keyboard: the title shortens with "…"; only on a row narrower than
    // FEEDBACK_TYPING_TITLE_ROOM, where it would be cut, it gives way and the type pill takes its room.
    BoxWithConstraints(Modifier.fillMaxWidth().testTag(FEEDBACK_TYPING_HEADER_TAG)) {
        val rowWidth = maxWidth
        val title = stringResource(R.string.feedback_form_title)
        val style = MaterialTheme.typography.titleLarge
        val measurer = rememberTextMeasurer()
        val density = LocalDensity.current
        val pillMax = FEEDBACK_TYPE_PILL_MAX_WIDTH
        val titleRoom = rowWidth - FEEDBACK_TYPING_ROW_CHROME - pillMax
        val titleFits = remember(title, style, titleRoom) {
            measurer.measure(title, style, maxLines = 1, softWrap = false).size.width <= with(density) { titleRoom.toPx() }
        }
        val showTitle = titleFits || rowWidth >= FEEDBACK_TYPING_TITLE_ROOM
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FeedbackIconButton(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.settings_navigate_back), actions.onBack)
            if (showTitle) {
                // Steps down a little before it shortens, so regular phones keep the whole title.
                Text(
                    title,
                    style = style,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    autoSize = TextAutoSize.StepBased(minFontSize = FEEDBACK_TYPING_TITLE_MIN_SIZE, maxFontSize = style.fontSize),
                    modifier = Modifier.weight(1f),
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
            Box(Modifier.padding(end = 8.dp)) {
                FeedbackTypeMenuPill(
                    choices = state.choices,
                    selected = state.choice,
                    enabled = !state.isSubmitting,
                    onSelect = actions.onCategorySelected,
                    maxWidth = if (showTitle) pillMax else (rowWidth - FEEDBACK_TYPING_ROW_CHROME).coerceAtLeast(pillMax),
                )
            }
        }
    }
}

@Composable
private fun TopRow(state: FeedbackUiState, actions: FeedbackComposeActions) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val menu = rememberBoxloreMenuState()
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        FeedbackIconButton(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.settings_navigate_back), actions.onBack)
        Box {
            FeedbackIconButton(Icons.Rounded.MoreVert, stringResource(R.string.feedback_more_options), menu::open)
            val preview = stringResource(R.string.feedback_preview_diagnostics)
            val rate = stringResource(R.string.feedback_rate_on_play)
            val github = stringResource(R.string.feedback_report_on_github)
            val discard = stringResource(R.string.feedback_discard_draft)
            BoxloreDropdownMenu(menu) {
                group {
                    item(preview, onClick = actions.onPreviewDiagnostics, leadingIcon = Icons.AutoMirrored.Rounded.Notes)
                    item(rate, onClick = {
                        AnalyticsHelper.trackStoreReviewOpened(method = "store_page", source = "feedback_screen")
                        openPlayStorePage(context)
                    }, leadingIcon = Icons.Rounded.Star)
                    item(github, onClick = { uriHandler.openUri(buildFeedbackGitHubIssueUrl(state)) }, leadingIcon = Icons.AutoMirrored.Rounded.OpenInNew)
                }
                if (state.message.isNotBlank()) item(discard, onClick = actions.onDiscardDraft, leadingIcon = Icons.Rounded.Delete, destructive = true)
            }
        }
    }
}

internal const val FEEDBACK_TYPING_HEADER_TAG = "feedback_typing_header"
internal const val FEEDBACK_PROMPT_TAG = "feedback_prompt"

/** Below this header width a title that would be cut is left out; the type pill and the page already say what it is. */
private val FEEDBACK_TYPING_TITLE_ROOM = 400.dp

/** The typing header's title steps down to this size before it shortens with "…". */
private val FEEDBACK_TYPING_TITLE_MIN_SIZE = 18.sp

/** The typing header's fixed parts: the row's side padding, Back and the pill's end padding. */
private val FEEDBACK_TYPING_ROW_CHROME = 68.dp

/** The app's Play listing: the store app when there is one, else the web page. */
internal fun openPlayStorePage(context: android.content.Context) {
    val pkg = context.packageName
    val tries = listOf(Uri.parse("market://details?id=$pkg"), Uri.parse("https://play.google.com/store/apps/details?id=$pkg"))
    for (uri in tries) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        } catch (_: android.content.ActivityNotFoundException) {
            // Try the next way, or do nothing when neither store nor browser exists.
        }
    }
}
