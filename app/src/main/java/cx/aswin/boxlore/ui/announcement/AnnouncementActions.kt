package cx.aswin.boxlore.ui.announcement

import cx.aswin.boxlore.core.prefs.UserPreferencesRepository.Announcement
import cx.aswin.boxlore.fcm.clearsAnnouncementAfterAction
import cx.aswin.boxlore.fcm.isReleaseAnnouncement
import cx.aswin.boxlore.fcm.releaseAnnouncementUrl
import cx.aswin.boxlore.navigation.AppLinkTargets
import cx.aswin.boxlore.navigation.LinkOrigin
import cx.aswin.boxlore.navigation.canOpenAppLink
import cx.aswin.boxlore.navigation.openAppLink

internal enum class AnnouncementActionKind { UPDATE, GITHUB, CUSTOM }
internal data class AnnouncementAction(val kind: AnnouncementActionKind, val route: String, val label: String? = null)

/**
 * Release buttons always use the native updater and a validated GitHub page. Any other button shows only
 * when [canOpen] says boxlore can open its link, so a card never offers a button that does nothing.
 */
internal fun announcementActions(value: Announcement, canOpen: (String) -> Boolean): List<AnnouncementAction> {
    if (isReleaseAnnouncement(value)) {
        return listOf(
            AnnouncementAction(AnnouncementActionKind.UPDATE, "boxlore://updates/download"),
            AnnouncementAction(AnnouncementActionKind.GITHUB, releaseAnnouncementUrl(value)),
        )
    }
    val route = value.route?.takeIf { value.showActionInApp && it.isNotBlank() && canOpen(it) } ?: return emptyList()
    return listOf(AnnouncementAction(AnnouncementActionKind.CUSTOM, route, value.actionLabel?.takeIf { it.isNotBlank() }))
}

/** Whether a card button's [route] opens through the shared link router now. */
internal fun canOpenAnnouncementAction(route: String, targets: AppLinkTargets): Boolean = canOpenAppLink(route, LinkOrigin.Trusted, targets)

/** Opens a card button's [route] through the shared link router; true when the card should then close. */
internal fun openAnnouncementAction(announcement: Announcement, route: String, targets: AppLinkTargets): Boolean {
    val opened = openAppLink(feedbackRouteFromMessage(route, announcement.schedule?.messageId), LinkOrigin.Trusted, targets)
    return clearsAnnouncementAfterAction(announcement, route, opened)
}

/**
 * A message button that opens Feedback names that message as the form's source, so `feedback_sent`
 * says which message it came from; a route that already names a source keeps it, and any other route
 * or an id the form wouldn't accept is left as it is.
 */
internal fun feedbackRouteFromMessage(route: String, messageId: String?): String {
    val path = route.substringBefore('?')
    if (messageId == null || !MESSAGE_SOURCE.matches(messageId) || path.removePrefix("boxlore://") != "feedback") return route
    val query = route.substringAfter('?', "")
    if (query.split('&').any { it.substringBefore('=') == "source" }) return route
    return if (query.isEmpty()) "$path?source=$messageId" else "$route&source=$messageId"
}

/** The ids the Feedback form takes as a source (FeedbackTopic): plain, short, nothing to escape. */
private val MESSAGE_SOURCE = Regex("[A-Za-z0-9._:-]{1,64}")

/** Retain the previous HTTPS-only image policy without accepting file/content URLs. */
internal fun announcementImageUrl(value: String?): String? {
    val uri = value?.let { runCatching { java.net.URI(it) }.getOrNull() } ?: return null
    return value.takeIf { uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank() && uri.userInfo == null }
}
