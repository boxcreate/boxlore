package cx.aswin.boxlore.ui.announcement

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withStarted
import cx.aswin.boxlore.BuildConfig
import cx.aswin.boxlore.R
import cx.aswin.boxlore.core.analytics.AnalyticsHelper
import cx.aswin.boxlore.core.analytics.AnnouncementRef
import cx.aswin.boxlore.core.designsystem.analytics.TrackScreenView
import cx.aswin.boxlore.core.prefs.AnnouncementQueue
import cx.aswin.boxlore.core.prefs.UserPreferencesRepository.Announcement
import cx.aswin.boxlore.util.isInstalledFromPlayStore

/**
 * Native Material 3 presentation.
 * A custom button shows only when [canOpen] accepts its link; the buttons are worked out again when
 * [canOpenKey], the state [canOpen] reads, changes. The card waits for [linksReady], so it is first seen,
 * and counted as viewed, with the buttons it keeps.
 * [recordView] counts the view and says whether it is the first in this session; only then is
 * `viewed` sent, so a window change or a recreated screen never sends it twice. A new [viewSession]
 * with the card still up counts it again, once, so the card counts in every session it is seen in.
 * The close icon and Got it go through [onDismiss]; Not now, Back and a swipe through [onSetAside].
 */
@Composable
@Suppress("LongParameterList", "kotlin:S107") // The message, its callbacks and link checks, and how its view counts.
fun InAppAnnouncementDialog(
    announcement: Announcement,
    onDismiss: () -> Unit,
    onAction: (route: String) -> Unit,
    canOpen: (route: String) -> Boolean,
    canOpenKey: Any? = null,
    linksReady: Boolean = true,
    recordView: suspend () -> Boolean = { true },
    viewSession: Any? = null,
    onSetAside: () -> Unit = onDismiss,
) {
    if (!linksReady) return
    TrackScreenView("in_app_announcement", send = {}) // feature_announcement_action viewed is its view
    val actions = remember(announcement, canOpenKey) { announcementActions(announcement, canOpen) }
    val fullscreen = announcement.presentation == "fullscreen"
    val colors = announcementColors(MaterialTheme.colorScheme, announcement.tone)
    val ref = remember(announcement) {
        AnnouncementRef(announcement.timestamp.toString(), announcement.title, announcement.presentation, announcement.schedule?.messageId)
    }
    val hasImage = !announcement.imageUrl.isNullOrBlank()
    // Whether the alert shows a button that does something, from the buttons it actually draws.
    val hasAction = actions.isNotEmpty()
    // Closing hides the message at once and counts once, however many close taps land before the
    // caller takes it away.
    var closed by remember(announcement) { mutableStateOf(false) }
    // Not now, Back or a swipe set it aside; the close icon and Got it end it. Both count as dismissed,
    // with [closedBy] saying which the listener chose.
    val close = { then: () -> Unit, closedBy: String ->
        if (!closed) {
            closed = true
            AnalyticsHelper.trackInAppAnnouncementDismissed(announcement.category, hasImage, hasAction, ref, closedBy)
            then()
        }
    }
    val act: (String) -> Unit = { route ->
        val kind = actions.firstOrNull { it.route == route }?.kind ?: AnnouncementActionKind.CUSTOM
        AnalyticsHelper.trackInAppAnnouncementAction(announcement.category, hasImage, kind.name.lowercase(), ref)
        onAction(route)
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(AnnouncementQueue.key(announcement), viewSession) {
        // A card composed while boxlore is in the background counts as seen only once it can be.
        lifecycle.withStarted {}
        if (recordView()) AnalyticsHelper.trackInAppAnnouncementViewed(announcement.category, hasImage, hasAction, ref)
    }
    // Hoisted so the body keeps its scroll when the window crosses into or out of the tablet layout.
    val bodyScroll = rememberScrollState()
    // A sheet, or the whole screen for `fullscreen` ones ([AnnouncementHost]).
    if (closed) return
    MaterialTheme(colorScheme = colors) {
        AnnouncementHost(announcement, fullscreen, actions, bodyScroll, { close(onDismiss, CLOSED_BY_ENDED) }, { close(onSetAside, CLOSED_BY_SET_ASIDE) }, act)
    }
}

internal const val ANNOUNCEMENT_PANEL_TAG = "announcement_panel"

/** `closed_by` of a dismissed message: the close icon or Got it ended it. */
internal const val CLOSED_BY_ENDED = "ended"

/** `closed_by` of a dismissed message: Not now, Back or a swipe put it aside, whether or not it can come back. */
internal const val CLOSED_BY_SET_ASIDE = "set_aside"

/** One of a message's action buttons; a label too long for one line wraps onto centred lines. */
@Composable
internal fun AnnouncementActionButton(item: AnnouncementAction, modifier: Modifier, onAction: (String) -> Unit) {
    val play = !BuildConfig.BOXLORE_DIRECT_UPDATES || LocalContext.current.isInstalledFromPlayStore()
    val label = when (item.kind) {
        AnnouncementActionKind.UPDATE -> stringResource(if (play) R.string.announcement_play else R.string.announcement_download)
        AnnouncementActionKind.GITHUB -> stringResource(R.string.announcement_github)
        AnnouncementActionKind.CUSTOM -> item.label ?: stringResource(R.string.announcement_open)
    }
    if (item.kind == AnnouncementActionKind.GITHUB) {
        FilledTonalButton(onClick = { onAction(item.route) }, modifier = modifier.heightIn(min = 48.dp)) { Text(label, textAlign = TextAlign.Center) }
    } else {
        Button(onClick = { onAction(item.route) }, modifier = modifier.heightIn(min = 48.dp)) { Text(label, textAlign = TextAlign.Center) }
    }
}

internal fun announcementColors(colors: ColorScheme, tone: String): ColorScheme = when (tone) {
    "secondary" -> colors.copy(primary = colors.secondary, onPrimary = colors.onSecondary, primaryContainer = colors.secondaryContainer, onPrimaryContainer = colors.onSecondaryContainer)
    "tertiary" -> colors.copy(primary = colors.tertiary, onPrimary = colors.onTertiary, primaryContainer = colors.tertiaryContainer, onPrimaryContainer = colors.onTertiaryContainer)
    "error" -> colors.copy(primary = colors.error, onPrimary = colors.onError, primaryContainer = colors.errorContainer, onPrimaryContainer = colors.onErrorContainer)
    else -> colors
}
