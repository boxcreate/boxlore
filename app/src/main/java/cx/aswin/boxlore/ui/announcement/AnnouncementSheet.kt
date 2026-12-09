package cx.aswin.boxlore.ui.announcement

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import cx.aswin.boxlore.core.designsystem.components.BoxloreDialog
import cx.aswin.boxlore.core.designsystem.components.BoxloreModalBottomSheet
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.prefs.UserPreferencesRepository.Announcement
import cx.aswin.boxlore.ui.NativeDialogSystemBars

/**
 * Draws an announcement: a bottom sheet on phones (a bounded centred panel on wide tablets and
 * half-open foldables, through the shared sheet host), or the whole screen for `fullscreen` ones.
 * Both use the same parts: a coloured header with the type's shape or Echo, a label on its edge,
 * centred words, steps, and full-width buttons. Swiping the sheet away, Back, a tap outside and the
 * dismiss button all go through [dismiss]; [bodyScroll] is the caller's, so the words keep their
 * place when the window changes size.
 */
@Composable
internal fun AnnouncementHost(
    announcement: Announcement,
    actions: List<AnnouncementAction>,
    bodyScroll: ScrollState,
    dismiss: () -> Unit,
    act: (String) -> Unit,
) {
    val parts = remember(announcement) { AnnouncementParts.of(announcement) }
    if (announcement.presentation == "fullscreen") {
        AnnouncementFullScreenHost(parts, actions, bodyScroll, dismiss, act)
    } else {
        AnnouncementSheetHost(parts, actions, bodyScroll, dismiss, act)
    }
}

/** What the sheet draws for one announcement, worked out once. */
internal data class AnnouncementParts(
    val announcement: Announcement,
    val kind: AnnouncementKind,
    val label: String?,
    val sections: List<AnnouncementBodySection>,
    val longBody: Boolean,
) {
    companion object {
        fun of(announcement: Announcement) = AnnouncementParts(
            announcement = announcement,
            kind = announcementKind(announcement.style, announcement.category),
            label = announcementLabel(announcement.category),
            sections = announcementBodySections(announcement.body),
            longBody = announcementBodyIsLong(announcement.body),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AnnouncementSheetHost(
    parts: AnnouncementParts,
    actions: List<AnnouncementAction>,
    bodyScroll: ScrollState,
    dismiss: () -> Unit,
    act: (String) -> Unit,
) {
    val sheetColor = MaterialTheme.colorScheme.surfaceContainerLow
    val metrics = announcementSheetHeader(parts.kind, parts.announcement, LocalBoxloreWindowLayout.current.heightDp)
    BoxloreModalBottomSheet(
        onDismissRequest = dismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        sheetMaxWidth = ANNOUNCEMENT_SHEET_MAX_WIDTH,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        containerColor = sheetColor,
        dragHandle = { AnnouncementDragHandle() },
    ) {
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 28.dp).testTag(ANNOUNCEMENT_PANEL_TAG)) {
            // The buttons stay in reach; the header and words scroll above them when they run long.
            Column(Modifier.weight(1f, fill = false).verticalScroll(bodyScroll)) {
                AnnouncementHeader(parts, metrics, ringColor = sheetColor)
                AnnouncementWords(parts)
            }
            AnnouncementButtons(actions, dismiss, act, Modifier.padding(top = 20.dp))
        }
    }
}

@Composable
private fun AnnouncementFullScreenHost(
    parts: AnnouncementParts,
    actions: List<AnnouncementAction>,
    bodyScroll: ScrollState,
    dismiss: () -> Unit,
    act: (String) -> Unit,
) {
    val surface = MaterialTheme.colorScheme.surface
    BoxloreDialog(
        onDismissRequest = dismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        maxWidth = 640.dp,
        scrimColor = MaterialTheme.colorScheme.scrim.copy(alpha = 0.32f),
    ) {
        NativeDialogSystemBars(surface, dimmed = false)
        BoxWithConstraints(Modifier.fillMaxSize().background(surface).testTag(ANNOUNCEMENT_PANEL_TAG)) {
            // The header runs up under the status bar; its art and everything else stay clear of the bars.
            val topInset = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding()
            val metrics = announcementFullScreenHeader(parts.kind, maxHeight, topInset)
            Column(Modifier.fillMaxSize()) {
                Column(Modifier.weight(1f).verticalScroll(bodyScroll)) {
                    AnnouncementHeader(parts, metrics, ringColor = surface)
                    AnnouncementWords(parts, Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)).padding(horizontal = 8.dp))
                }
                AnnouncementButtons(
                    actions,
                    dismiss,
                    act,
                    Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                        .padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 28.dp),
                )
            }
        }
    }
}

/** The sheet's width cap: the bounded panel on tablets, and the sheet on medium windows. */
internal val ANNOUNCEMENT_SHEET_MAX_WIDTH = 560.dp

/** Below this window height (dp) the header shrinks so the words and buttons keep their room. */
internal const val ANNOUNCEMENT_SHORT_WINDOW_DP = 480f

/** How the header is sized and shaped in one presentation. */
internal data class AnnouncementHeaderMetrics(
    val height: Dp,
    val topInset: Dp = 0.dp,
    val scale: Float = 1f,
    val bottomCornersOnly: Boolean = false,
)

/**
 * The sheet's header: taller for Echo or a picture, 80% on short windows (landscape phones,
 * split-screen halves) so the words still show above the buttons.
 */
internal fun announcementSheetHeader(kind: AnnouncementKind, announcement: Announcement, windowHeightDp: Float): AnnouncementHeaderMetrics {
    val scale = if (windowHeightDp < ANNOUNCEMENT_SHORT_WINDOW_DP) 0.8f else 1f
    val base = when {
        announcementImageUrl(announcement.imageUrl) != null -> if (announcement.imageStyle == "cover") 220.dp else 180.dp
        kind == AnnouncementKind.QUESTION -> 196.dp
        else -> 140.dp
    }
    return AnnouncementHeaderMetrics(height = base * scale, scale = scale)
}

/** The full-screen header: about two fifths of the window, plus the status bar it runs under. */
internal fun announcementFullScreenHeader(kind: AnnouncementKind, windowHeight: Dp, topInset: Dp): AnnouncementHeaderMetrics {
    val height = (windowHeight * 0.42f).coerceIn(220.dp, 460.dp)
    val scale = if (kind == AnnouncementKind.QUESTION) (height / 196.dp).coerceAtMost(1.5f) else (height / 140.dp).coerceAtMost(1.6f)
    return AnnouncementHeaderMetrics(height = height + topInset, topInset = topInset, scale = scale, bottomCornersOnly = true)
}
