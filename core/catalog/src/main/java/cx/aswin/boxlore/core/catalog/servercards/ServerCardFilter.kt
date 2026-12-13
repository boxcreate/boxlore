package cx.aswin.boxlore.core.catalog.servercards

import cx.aswin.boxlore.core.catalog.campaign.CampaignText
import cx.aswin.boxlore.core.model.ServerCard
import cx.aswin.boxlore.core.model.ServerCardButton
import cx.aswin.boxlore.core.model.ServerCardPlace
import java.util.Locale

/**
 * What the phone knows about itself to pick cards; none of it leaves the phone.
 *
 * @property versionCode the app's `versionCode`.
 * @property region the content region (any case).
 * @property languageTag the app's language tag (`pt-BR`, `de`); null is English.
 */
data class ServerCardContext(val nowMs: Long, val versionCode: Int, val region: String, val languageTag: String?) {
    /** The bare app language, lowercase (`pt` for `pt-BR`). */
    val language: String get() = languageTag?.trim()?.lowercase(Locale.ROOT)?.substringBefore('-')?.takeIf { it.isNotEmpty() } ?: CampaignText.ENGLISH
}

/** The cards each place shows now, and when that can next change on its own (a start or an end). */
data class ServerCardSelection(val byPlace: Map<ServerCardPlace, List<ServerCard>>, val nextChangeAtMs: Long?) {
    companion object {
        val EMPTY = ServerCardSelection(emptyMap(), null)
    }
}

/**
 * The phone's own filter over the document's cards, in document order: shown between `startsAt`
 * (inclusive) and `endsAt` (exclusive) on the device clock, for builds in range, in the listed
 * countries and app languages, and never once hidden. At most [MAX_PER_PLACE] per place. Words come
 * in the app's language ([CampaignText.resolve]); a button whose link [canOpen] refuses is dropped.
 */
object ServerCardFilter {
    const val MAX_PER_PLACE = 2

    fun select(cards: List<ServerCardSpec>, context: ServerCardContext, dismissed: Set<String>, canOpen: (String) -> Boolean): ServerCardSelection {
        val eligible = cards.filter { it.id !in dismissed && it.fitsPhone(context) }
        val now = context.nowMs
        val live = eligible.filter { now >= it.startsAtMs && now < it.endsAtMs }
        val byPlace = live.groupBy { it.place }.mapValues { (_, placed) -> placed.take(MAX_PER_PLACE).map { it.toCard(context.languageTag, canOpen) } }
        val nextChange = eligible.flatMap { listOf(it.startsAtMs, it.endsAtMs) }.filter { it > now }.minOrNull()
        return ServerCardSelection(byPlace, nextChange)
    }

    private fun ServerCardSpec.fitsPhone(context: ServerCardContext): Boolean {
        val build = context.versionCode
        val inBuilds = (minBuild == null || build >= minBuild) && (maxBuild == null || build <= maxBuild)
        val inCountry = countries == null || context.region.trim().lowercase(Locale.ROOT) in countries
        val inLanguage = languages == null || context.language in languages
        return inBuilds && inCountry && inLanguage
    }

    private fun ServerCardSpec.toCard(languageTag: String?, canOpen: (String) -> Boolean) = ServerCard(
        id = id,
        rev = rev,
        place = place,
        color = color,
        title = title.resolve(languageTag),
        body = body?.resolve(languageTag),
        image = image,
        buttons = buttons.filter { canOpen(it.link) }.map { ServerCardButton(it.label.resolve(languageTag), it.link) },
        dismissible = dismissible,
    )
}
