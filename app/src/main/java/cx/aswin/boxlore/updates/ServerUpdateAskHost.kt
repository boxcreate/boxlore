package cx.aswin.boxlore.updates

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cx.aswin.boxlore.R
import cx.aswin.boxlore.core.designsystem.analytics.TrackScreenView
import cx.aswin.boxlore.core.designsystem.components.BoxloreAlertDialog
import cx.aswin.boxlore.core.designsystem.layout.boxloreFoldSafeViewport
import cx.aswin.boxlore.core.designsystem.text.currentLocale
import cx.aswin.boxlore.core.model.text.LocaleFormats
import cx.aswin.boxlore.ui.NativeDialogSystemBars
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.TimeZone

/** What the listener can do with the prompt and the page; [ServerUpdateAskHost] records each and opens the updater. */
internal interface UpdateAskActions {
    fun promptShown()

    fun promptUpdate()

    /** Not now, Back or a tap outside the prompt. */
    fun promptNotNow()

    fun pageShown()

    /** The page's choices carry the [check] it showed when tapped. */
    fun pageUpdate(check: UpdateCheckState)

    fun pageCheck(check: UpdateCheckState)

    fun continueWithoutUpdating(check: UpdateCheckState)
}

/**
 * Shows what boxlore's server asks of this version ([ServerUpdateAsks]): the page whenever it is
 * required, the prompt only when [promptAllowed] (after onboarding, with no other message open) and
 * the updater has found an update. [session] is the screen's session as messages count it; while
 * [releaseMessageUp] (a message about a newer release is showing) the prompt is put off to the next
 * one, so the two never ask back to back. Both update the way announcements do: the updater opens,
 * and a direct install starts downloading. While the updater is open it covers the page, so its
 * progress and Install stay on top; closing it returns to the page.
 */
@Composable
fun ServerUpdateAskHost(asks: ServerUpdateAsks, updates: AppUpdates, promptAllowed: Boolean, session: String, releaseMessageUp: Boolean = false) {
    val screen by asks.screen.collectAsStateWithLifecycle()
    val updaterOpen by updates.visible.collectAsStateWithLifecycle()
    val check by updates.checker.state.collectAsStateWithLifecycle()
    LaunchedEffect(asks, session, releaseMessageUp) {
        // The hold first, so the new session never opens the prompt behind the message.
        if (releaseMessageUp) asks.releaseMessageUp(session)
        asks.inSession(session)
    }
    val actions = remember(asks, updates) {
        val openUpdater = { if (updates.usesPlay) updates.open(checkNow = true) else updates.openAndDownload() }
        object : UpdateAskActions {
            override fun promptShown() = asks.promptShown()

            override fun promptUpdate() {
                asks.promptUpdate()
                openUpdater()
            }

            override fun promptNotNow() = asks.promptNotNow()

            override fun pageShown() = asks.pageShown()

            override fun pageUpdate(check: UpdateCheckState) {
                asks.pageUpdate(check)
                openUpdater()
            }

            override fun pageCheck(check: UpdateCheckState) {
                asks.pageCheck(check)
                updates.open(checkNow = true)
            }

            override fun continueWithoutUpdating(check: UpdateCheckState) = asks.continueWithoutUpdating(check)
        }
    }
    ServerUpdateAskContent(screen, updates.usesPlay, promptAllowed, updaterOpen, check, actions)
}

/**
 * boxlore's message and poll sheets ([content]), composed only while the update page isn't up: the
 * page always wins. A message that waits stays queued, uncounted, and comes up once the listener
 * continues without updating.
 */
@Composable
fun UpdatePageGate(asks: ServerUpdateAsks, content: @Composable () -> Unit) {
    val pageUp by asks.messagesWait.collectAsStateWithLifecycle()
    if (!pageUp) content()
}

@Composable
internal fun ServerUpdateAskContent(
    screen: UpdateAskScreen,
    usesPlay: Boolean,
    promptAllowed: Boolean,
    updaterOpen: Boolean,
    check: UpdateCheckState,
    actions: UpdateAskActions,
) {
    // Above the page's window, so the page keeps its place when the window resizes or folds.
    val pageScroll = rememberScrollState()
    // The updater is full screen; a page or prompt above it would hide its progress and Install.
    if (updaterOpen) return
    when (screen) {
        UpdateAskScreen.Required -> {
            LaunchedEffect(Unit) { actions.pageShown() }
            UpdateRequiredPage(usesPlay, check, pageScroll, actions)
        }
        is UpdateAskScreen.Prompt -> if (promptAllowed && check.updateAvailable) {
            LaunchedEffect(Unit) { actions.promptShown() }
            UpdatePrompt(until = screen.until, usesPlay = usesPlay, onUpdate = actions::promptUpdate, onDismiss = actions::promptNotNow)
        }
        UpdateAskScreen.None -> Unit
    }
}

@Composable
private fun UpdatePrompt(until: LocalDate?, usesPlay: Boolean, onUpdate: () -> Unit, onDismiss: () -> Unit) {
    TrackScreenView("app_update_prompt", send = {}) // app_update_ask_action shown is its view
    val locale = currentLocale()
    val body = if (until != null) {
        val day = LocaleFormats.date(until.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(), LocaleFormats.DateStyle.LONG_DAY_MONTH_YEAR, locale, UTC)
        stringResource(R.string.update_ask_prompt_body_until, day)
    } else {
        stringResource(R.string.update_ask_prompt_body)
    }
    BoxloreAlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { Button(onClick = onUpdate) { Text(stringResource(updateLabel(usesPlay))) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.update_ask_not_now)) } },
        title = { Text(stringResource(R.string.updates_available)) },
        text = { Text(body) },
        modifier = Modifier.testTag(UPDATE_PROMPT_TAG),
    )
}

/**
 * Full screen at every size, with its content in one fold-safe region; Back and outside taps never close it.
 * When the updater found nothing to install ([noUpdateToInstall]), it says why and offers a new check instead.
 */
@Composable
private fun UpdateRequiredPage(usesPlay: Boolean, check: UpdateCheckState, scroll: ScrollState, actions: UpdateAskActions) {
    TrackScreenView("app_update_required", send = {}) // app_update_ask_action shown is its view
    val noUpdate = check.noUpdateToInstall()
    val body = when {
        !noUpdate -> R.string.update_ask_required_body
        // Google Play never offers a version the device can't run: it lists one it won't install right now.
        check.status == UpdateCheckStatus.INCOMPATIBLE -> if (usesPlay) R.string.update_ask_required_body_play_blocked else R.string.update_ask_required_body_incompatible
        else -> R.string.update_ask_required_body_no_update
    }
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false, usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        NativeDialogSystemBars(MaterialTheme.colorScheme.surface)
        Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxSize().testTag(UPDATE_REQUIRED_PAGE_TAG)) {
            Box(Modifier.fillMaxSize().boxloreFoldSafeViewport().safeDrawingPadding(), contentAlignment = Alignment.Center) {
                Column(
                    modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth().verticalScroll(scroll).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(24.dp),
                ) {
                    Icon(
                        painterResource(R.drawable.ic_boxlore_wordmark_mic),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.height(32.dp).aspectRatio(6213f / 820f),
                    )
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            stringResource(R.string.update_ask_required_title),
                            style = MaterialTheme.typography.headlineMedium,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.semantics { heading() },
                        )
                        Text(
                            stringResource(body),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            stringResource(R.string.updates_version, cx.aswin.boxlore.BuildConfig.VERSION_NAME),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { if (noUpdate) actions.pageCheck(check) else actions.pageUpdate(check) }, shape = CircleShape, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                            Text(stringResource(if (noUpdate) R.string.updates_check else updateLabel(usesPlay)), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                        }
                        TextButton(onClick = { actions.continueWithoutUpdating(check) }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text(stringResource(R.string.update_ask_continue), textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
    }
}

/**
 * What the update button does: on Google Play installs it opens boxlore's updater, which then offers
 * Google Play's update; a direct install starts downloading.
 */
private fun updateLabel(usesPlay: Boolean): Int = if (usesPlay) R.string.update_ask_update else R.string.updates_download

private val UTC: TimeZone = TimeZone.getTimeZone("UTC")

internal const val UPDATE_PROMPT_TAG = "update_ask_prompt"
internal const val UPDATE_REQUIRED_PAGE_TAG = "update_ask_required_page"
