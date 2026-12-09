package cx.aswin.boxlore.ui.announcement

import android.content.Context
import cx.aswin.boxlore.util.isInstalledFromPlayStore

/**
 * Visual layout for the in-app announcement dialog, resolved from the FCM `category` badge.
 * Wire format is unchanged — only known badge strings map to specialized layouts.
 */
enum class AnnouncementLayout {
    WhatsNew,
    NewFeature,
    Tip,
    Important,
    General,
}

fun resolveAnnouncementLayout(category: String): AnnouncementLayout {
    val c = category.trim().uppercase(java.util.Locale.ROOT).replace('’', '\'')
    return when {
        c == "WHAT'S NEW" || c == "WHATS NEW" || c == "NEW RELEASE" -> AnnouncementLayout.WhatsNew
        c == "NEW FEATURE" -> AnnouncementLayout.NewFeature
        c == "TIP" -> AnnouncementLayout.Tip
        c == "IMPORTANT" || c == "ALERT" -> AnnouncementLayout.Important
        else -> AnnouncementLayout.General
    }
}

/**
 * GitHub APK "What's New" / release download CTAs are meaningless on Play installs.
 * Tip / Important / other categories are not gated.
 */
fun Context.shouldSuppressWhatsNewOnPlay(category: String): Boolean = isInstalledFromPlayStore() && resolveAnnouncementLayout(category) == AnnouncementLayout.WhatsNew
