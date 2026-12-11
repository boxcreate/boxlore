package cx.aswin.boxlore.fcm

import android.content.Context
import cx.aswin.boxlore.BuildConfig
import cx.aswin.boxlore.core.prefs.AnnouncementSchedule
import cx.aswin.boxlore.core.prefs.UserPreferencesRepository.Announcement
import cx.aswin.boxlore.ui.announcement.AnnouncementLayout
import cx.aswin.boxlore.ui.announcement.resolveAnnouncementLayout
import cx.aswin.boxlore.util.isInstalledFromPlayStore
import java.net.URI

/** The longest a message with an id may wait to show: 30 days from its start, else from when it arrived. */
internal const val MAX_MESSAGE_WINDOW_MS = 30L * 24 * 60 * 60 * 1000

/**
 * The stored in-app message; one with a `message_id` gets its window and show limit. Its end is at most
 * [MAX_MESSAGE_WINDOW_MS] after its start, and a message without `ends_at` ends there.
 */
internal fun ParsedFcmNotification.toAnnouncement(nowMs: Long = System.currentTimeMillis()) = Announcement(
    title, body, route, imageUrl, actionLabel, showActionInApp, nowMs, category,
    presentation, tone, imageStyle, releaseAlert, includePlay, testOnly, releaseVersionCode, releaseUrl, style,
    schedule = messageId?.let { id -> messageSchedule(id, startsAtMs, endsAtMs, maxShows, nowMs) },
)

/** An announcement of type `in-app` or `both` joins the in-app queue. */
internal val ParsedFcmNotification.showsInApp: Boolean get() = type == "in-app" || type == "both"

/** An announcement of type `push` or `both` posts a system notification. */
internal val ParsedFcmNotification.showsAsPush: Boolean get() = type == "push" || type == "both"

/** The schedule of message [id] that arrived at [nowMs]: its end is at most [MAX_MESSAGE_WINDOW_MS] after its start. */
internal fun messageSchedule(id: String, startsAtMs: Long?, endsAtMs: Long?, maxShows: Int, nowMs: Long): AnnouncementSchedule {
    val cap = (startsAtMs ?: nowMs) + MAX_MESSAGE_WINDOW_MS
    return AnnouncementSchedule(id, startsAtMs, (endsAtMs ?: cap).coerceAtMost(cap), maxShows)
}

internal fun isReleaseAnnouncement(announcement: Announcement): Boolean = announcement.releaseAlert ?: (resolveAnnouncementLayout(announcement.category) == AnnouncementLayout.WhatsNew)

/** Only the repository's public release pages can be presented as View on GitHub. */
internal fun releaseAnnouncementUrl(announcement: Announcement): String {
    val explicit = announcement.releaseUrl?.takeIf { value ->
        runCatching {
            val uri = URI(value)
            uri.scheme == "https" &&
                uri.host == "github.com" &&
                uri.port == -1 &&
                uri.userInfo == null &&
                uri.query == null &&
                uri.fragment == null &&
                (uri.path == "/boxcreate/boxlore/releases/latest" || uri.path.startsWith("/boxcreate/boxlore/releases/tag/"))
        }.getOrDefault(false)
    }
    if (explicit != null) return explicit
    val tag = Regex("https://github\\.com/boxcreate/boxlore/releases/download/([^/?#]+)/[^?#]+\\.apk").matchEntire(announcement.route.orEmpty())?.groupValues?.get(1)
    return if (tag != null) "https://github.com/boxcreate/boxlore/releases/tag/$tag" else "https://github.com/boxcreate/boxlore/releases/latest"
}

/** Only release announcements are channel-filtered. Episode and ordinary alerts remain independent. */
internal fun announcementAllowed(announcement: Announcement, play: Boolean, testBuild: Boolean, installedVersion: Long, isolated: Boolean = false): Boolean {
    if (isolated && !announcement.testOnly) return false
    if (announcement.testOnly && !testBuild) return false
    val release = isReleaseAnnouncement(announcement)
    if (!release) return true
    if (play && !announcement.includePlay) return false
    return announcement.releaseVersionCode == 0L || announcement.releaseVersionCode > installedVersion
}

fun Context.shouldSuppressAnnouncement(announcement: Announcement): Boolean = !announcementAllowed(
    announcement,
    play = !BuildConfig.BOXLORE_DIRECT_UPDATES || isInstalledFromPlayStore(),
    testBuild = BuildConfig.DEBUG || BuildConfig.BOXLORE_ISOLATED_TESTS,
    installedVersion = BuildConfig.VERSION_CODE.toLong(),
    isolated = BuildConfig.BOXLORE_ISOLATED_TESTS,
)

internal fun isUpdaterAnnouncementAction(announcement: Announcement, route: String): Boolean {
    if (route == "boxlore://updates" || route == "boxlore://updates/download") return true
    if (!isReleaseAnnouncement(announcement)) return false
    return isBoxloreReleaseApk(route)
}

internal fun isBoxloreReleaseApk(route: String): Boolean = runCatching {
    val uri = URI(route)
    val trustedHost = uri.scheme == "https" && uri.host == "github.com"
    val trustedAuthority = uri.port == -1 && uri.userInfo == null
    trustedHost && trustedAuthority && uri.path.startsWith("/boxcreate/boxlore/releases/download/") && uri.path.endsWith(".apk")
}.getOrDefault(false)

internal fun pushAnnouncementTarget(notification: ParsedFcmNotification): String? {
    val route = notification.route ?: return null
    return if (isReleaseAnnouncement(notification.toAnnouncement()) && isBoxloreReleaseApk(route)) {
        "boxlore://updates/download"
    } else {
        route
    }
}

internal fun shouldDismissAnnouncementForAction(announcement: Announcement, route: String): Boolean = !isReleaseAnnouncement(announcement) || isUpdaterAnnouncementAction(announcement, route)

/** Clears a card after its button only when the button opened something and the dismissal rules agree. */
internal fun clearsAnnouncementAfterAction(announcement: Announcement, route: String, opened: Boolean): Boolean =
    opened && shouldDismissAnnouncementForAction(announcement, route)
