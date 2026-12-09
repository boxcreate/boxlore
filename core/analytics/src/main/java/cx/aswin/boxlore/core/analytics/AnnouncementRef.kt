package cx.aswin.boxlore.core.analytics

/**
 * Which in-app announcement an event is about: [id] (its arrival time), [title] (cut to 80 characters),
 * [presentation] (`compact` or `fullscreen`) and the sender's [messageId] when it has one, so
 * announcements can be told apart in PostHog.
 */
data class AnnouncementRef(val id: String, val title: String, val presentation: String, val messageId: String? = null,)
