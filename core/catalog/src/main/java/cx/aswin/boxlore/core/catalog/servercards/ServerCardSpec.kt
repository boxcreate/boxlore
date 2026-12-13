package cx.aswin.boxlore.core.catalog.servercards

import cx.aswin.boxlore.core.catalog.campaign.CampaignText
import cx.aswin.boxlore.core.model.ServerCardColor
import cx.aswin.boxlore.core.model.ServerCardImage
import cx.aswin.boxlore.core.model.ServerCardPlace

/**
 * One card of the server's document as this build read it ([ServerCardsParser]): every field
 * checked, words still in all their languages, times as epoch ms. The phone decides from these
 * whether and how it shows ([ServerCardFilter]).
 */
data class ServerCardSpec(
    val id: String,
    val rev: Int,
    val place: ServerCardPlace,
    val color: ServerCardColor,
    val title: CampaignText,
    val body: CampaignText?,
    val image: ServerCardImage?,
    val buttons: List<ServerCardSpecButton>,
    val startsAtMs: Long,
    val endsAtMs: Long,
    /** Inclusive `versionCode` bounds; null is open. */
    val minBuild: Int?,
    val maxBuild: Int?,
    val dismissible: Boolean,
    /** Lowercase ISO-3166 alpha-2 codes matched against the content region; null is everywhere. */
    val countries: Set<String>?,
    /** Lowercase bare languages matched against the app's language; null is every language. */
    val languages: Set<String>?,
)

/** A button before the app's router has checked its [link]. */
data class ServerCardSpecButton(val label: CampaignText, val link: String)

/** The document: its cards in order and when the server said to ask again ([validUntilMs], epoch ms). */
data class ServerCardsDocument(val cards: List<ServerCardSpec>, val validUntilMs: Long?, val degraded: Boolean = false)
