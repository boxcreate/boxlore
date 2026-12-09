package cx.aswin.boxlore.ui.announcement

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import cx.aswin.boxlore.BuildConfig
import cx.aswin.boxlore.R
import cx.aswin.boxlore.core.analytics.AnalyticsHelper
import cx.aswin.boxlore.core.analytics.AnnouncementRef
import cx.aswin.boxlore.core.designsystem.analytics.TrackScreenView
import cx.aswin.boxlore.core.designsystem.components.BoxloreDialog as Dialog
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.prefs.UserPreferencesRepository.Announcement
import cx.aswin.boxlore.ui.NativeDialogSystemBars
import cx.aswin.boxlore.updates.ReleaseNotesMarkdown
import cx.aswin.boxlore.util.isInstalledFromPlayStore

/**
 * Native Material 3 presentation; the admin's browser preview follows the same visual specification.
 * A custom button shows only when [canOpen] accepts its link; the buttons are worked out again when
 * [canOpenKey], the state [canOpen] reads, changes. The card waits for [linksReady], so it is first seen,
 * and counted as viewed, with the buttons it keeps.
 */
@Composable
fun InAppAnnouncementDialog(
    announcement: Announcement,
    onDismiss: () -> Unit,
    onAction: (route: String) -> Unit,
    canOpen: (route: String) -> Boolean,
    canOpenKey: Any? = null,
    linksReady: Boolean = true,
) {
    if (!linksReady) return
    TrackScreenView("in_app_announcement", send = {}) // feature_announcement_action viewed is its view
    val actions = remember(announcement, canOpenKey) { announcementActions(announcement, canOpen) }
    val fullscreen = announcement.presentation == "fullscreen"
    val colors = announcementColors(MaterialTheme.colorScheme, announcement.tone)
    val ref = remember(announcement) { AnnouncementRef(announcement.timestamp.toString(), announcement.title, announcement.presentation) }
    val hasImage = !announcement.imageUrl.isNullOrBlank()
    // Whether the alert shows a button that does something, from the buttons it actually draws.
    val hasAction = actions.isNotEmpty()
    val dismiss = {
        AnalyticsHelper.trackInAppAnnouncementDismissed(announcement.category, hasImage, hasAction, ref)
        onDismiss()
    }
    val act: (String) -> Unit = { route ->
        val kind = actions.firstOrNull { it.route == route }?.kind ?: AnnouncementActionKind.CUSTOM
        AnalyticsHelper.trackInAppAnnouncementAction(announcement.category, hasImage, kind.name.lowercase(), ref)
        onAction(route)
    }
    LaunchedEffect(announcement.timestamp) {
        AnalyticsHelper.trackInAppAnnouncementViewed(announcement.category, hasImage, hasAction, ref)
    }
    // Hoisted so the body keeps its scroll when the window crosses into or out of the tablet layout.
    val bodyScroll = rememberScrollState()
    // Tablets host the card in boxlore's own panel over one dim layer; phones and the full-screen
    // presentation draw their own backdrop.
    val tabletCard = LocalBoxloreWindowLayout.current.usesTabletLayout && !fullscreen
    MaterialTheme(colorScheme = colors) {
        Dialog(
            onDismissRequest = dismiss,
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
            maxWidth = if (tabletCard) 560.dp else 640.dp,
            scrimColor = colors.scrim.copy(alpha = if (tabletCard) 0.38f else 0.32f),
        ) {
            NativeDialogSystemBars(colors.surface, dimmed = !fullscreen)
            if (tabletCard) {
                AnnouncementPanel(announcement, actions, fullscreen = false, bodyScroll, dismiss, act, Modifier.fillMaxWidth().testTag(ANNOUNCEMENT_PANEL_TAG))
                return@Dialog
            }
            BoxWithConstraints(
                Modifier.fillMaxSize()
                    .background(if (fullscreen) colors.surface else colors.scrim.copy(alpha = 0.38f))
                    .safeDrawingPadding()
                    .padding(horizontal = if (fullscreen) 0.dp else 20.dp),
                contentAlignment = Alignment.Center,
            ) {
                val panel = if (fullscreen) Modifier.fillMaxSize() else Modifier.widthIn(max = 560.dp).fillMaxWidth().heightIn(max = maxHeight * 0.9f)
                AnnouncementPanel(announcement, actions, fullscreen, bodyScroll, dismiss, act, panel.testTag(ANNOUNCEMENT_PANEL_TAG))
            }
        }
    }
}

@Composable
@Suppress("LongParameterList") // The announcement, its actions and the presentation it is drawn in.
private fun AnnouncementPanel(
    announcement: Announcement,
    actions: List<AnnouncementAction>,
    fullscreen: Boolean,
    bodyScroll: ScrollState,
    dismiss: () -> Unit,
    act: (String) -> Unit,
    modifier: Modifier,
) {
    Surface(
        modifier = modifier,
        shape = if (fullscreen) RoundedCornerShape(0.dp) else MaterialTheme.shapes.extraLarge,
        color = if (fullscreen) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceContainer,
        shadowElevation = if (fullscreen) 0.dp else 3.dp,
    ) {
        Column {
            AnnouncementHeader(announcement.category, dismiss)
            Column(
                Modifier.weight(1f, fill = fullscreen).verticalScroll(bodyScroll).padding(horizontal = 24.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                AnnouncementImage(announcement)
                Text(announcement.title, style = if (fullscreen) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.headlineSmall)
                ReleaseNotesMarkdown(announcement.body, stripPrLinks = false)
            }
            AnnouncementFooter(actions, dismiss, act)
        }
    }
}

internal const val ANNOUNCEMENT_PANEL_TAG = "announcement_panel"

@Composable
private fun AnnouncementHeader(category: String, onDismiss: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 16.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer) {
                Text(category, Modifier.padding(horizontal = 12.dp, vertical = 8.dp), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.announcement_close)) }
    }
}

@Composable
private fun AnnouncementImage(announcement: Announcement) {
    val url = announcementImageUrl(announcement.imageUrl) ?: return
    var failed by remember(url) { mutableStateOf(false) }
    if (failed) return
    val cover = announcement.imageStyle == "cover"
    AsyncImage(
        model = url,
        contentDescription = null,
        contentScale = if (cover) ContentScale.Fit else ContentScale.Crop,
        modifier = Modifier.fillMaxWidth().heightIn(max = if (cover) 260.dp else 200.dp).aspectRatio(if (cover) 1f else 16f / 9f).clip(RoundedCornerShape(20.dp)),
        onError = { failed = true },
    )
}

@Composable
private fun AnnouncementFooter(actions: List<AnnouncementAction>, onDismiss: () -> Unit, onAction: (String) -> Unit) {
    if (actions.firstOrNull()?.kind == AnnouncementActionKind.UPDATE) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            actions.forEach { item -> AnnouncementActionButton(item, Modifier.fillMaxWidth(), onAction) }
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.announcement_dismiss)) }
        }
    } else {
        FlowRow(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.announcement_dismiss)) }
            actions.forEach { item -> AnnouncementActionButton(item, Modifier, onAction) }
        }
    }
}

@Composable
private fun AnnouncementActionButton(item: AnnouncementAction, modifier: Modifier, onAction: (String) -> Unit) {
    val play = !BuildConfig.BOXLORE_DIRECT_UPDATES || LocalContext.current.isInstalledFromPlayStore()
    val label = when (item.kind) {
        AnnouncementActionKind.UPDATE -> stringResource(if (play) R.string.announcement_play else R.string.announcement_download)
        AnnouncementActionKind.GITHUB -> stringResource(R.string.announcement_github)
        AnnouncementActionKind.CUSTOM -> item.label ?: stringResource(R.string.announcement_open)
    }
    if (item.kind == AnnouncementActionKind.GITHUB) {
        FilledTonalButton(onClick = { onAction(item.route) }, modifier = modifier.heightIn(min = 48.dp)) { Text(label) }
    } else {
        Button(onClick = { onAction(item.route) }, modifier = modifier.heightIn(min = 48.dp)) { Text(label) }
    }
}

internal fun announcementColors(colors: ColorScheme, tone: String): ColorScheme = when (tone) {
    "secondary" -> colors.copy(primary = colors.secondary, onPrimary = colors.onSecondary, primaryContainer = colors.secondaryContainer, onPrimaryContainer = colors.onSecondaryContainer)
    "tertiary" -> colors.copy(primary = colors.tertiary, onPrimary = colors.onTertiary, primaryContainer = colors.tertiaryContainer, onPrimaryContainer = colors.onTertiaryContainer)
    "error" -> colors.copy(primary = colors.error, onPrimary = colors.onError, primaryContainer = colors.errorContainer, onPrimaryContainer = colors.onErrorContainer)
    else -> colors
}
