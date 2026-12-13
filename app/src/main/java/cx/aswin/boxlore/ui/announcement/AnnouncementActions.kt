package cx.aswin.boxlore.ui.announcement

import cx.aswin.boxlore.core.prefs.UserPreferencesRepository.Announcement
import cx.aswin.boxlore.fcm.clearsAnnouncementAfterAction
import cx.aswin.boxlore.fcm.isReleaseAnnouncement
import cx.aswin.boxlore.fcm.releaseAnnouncementUrl
import cx.aswin.boxlore.navigation.AppLinkTargets
import cx.aswin.boxlore.navigation.LinkOrigin
import cx.aswin.boxlore.navigation.appRouteOf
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
 * A message button that opens Feedback (in any form the router opens it: [appRouteOf]) names that
 * message as the form's source, in the query before any fragment, so `feedback_sent` says which message
 * it came from; a route that already names a source keeps it, and any other route or an id the form
 * wouldn't accept is left as it is.
 */
internal fun feedbackRouteFromMessage(route: String, messageId: String?): String {
    // A fragment is never part of the route: neither its words nor a `source=` inside it count.
    val appRoute = appRouteOf(route)?.substringBefore('#')
    if (messageId == null || !MESSAGE_SOURCE.matches(messageId) || appRoute?.substringBefore('?') != "feedback") return route
    if (appRoute.substringAfter('?', "").split('&').any { it.substringBefore('=') == "source" }) return route
    val trimmed = route.trim()
    val link = trimmed.substringBefore('#')
    val fragment = trimmed.removePrefix(link)
    val query = link.substringAfter('?', "")
    return (if (query.isEmpty()) "${link.substringBefore('?')}?source=$messageId" else "$link&source=$messageId") + fragment
}

/** The ids the Feedback form takes as a source (FeedbackTopic): plain, short, nothing to escape. */
private val MESSAGE_SOURCE = Regex("[A-Za-z0-9._:-]{1,64}")

/** Retain the previous HTTPS-only image policy without accepting file/content URLs. */
internal fun announcementImageUrl(value: String?): String? {
    val uri = value?.let { runCatching { java.net.URI(it) }.getOrNull() } ?: return null
    return value.takeIf { uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank() && uri.userInfo == null }
}
