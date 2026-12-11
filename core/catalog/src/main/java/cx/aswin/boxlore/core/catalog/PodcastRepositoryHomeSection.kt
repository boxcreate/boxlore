package cx.aswin.boxlore.core.catalog

import cx.aswin.boxlore.core.catalog.homesection.HomeSection
import cx.aswin.boxlore.core.catalog.homesection.HomeSectionAnswer
import cx.aswin.boxlore.core.catalog.homesection.HomeSectionHeader
import cx.aswin.boxlore.core.catalog.homesection.HomeSectionIcon
import cx.aswin.boxlore.core.catalog.homesection.HomeSectionKey
import cx.aswin.boxlore.core.catalog.homesection.HomeSectionRow
import cx.aswin.boxlore.core.catalog.homesection.HomeSectionWire
import cx.aswin.boxlore.core.model.withoutHiddenShows
import cx.aswin.boxlore.core.network.model.HomeSectionIconDto
import cx.aswin.boxlore.core.network.model.HomeSectionResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/*
 * Home's time-of-day section from `GET /v2/home/section` ([HomeSectionClient]): the server picks
 * the section for the phone's time zone and sends its shows in the same answer. Each row's shows
 * are mapped like a curated collection's (`/v2` recipe IDs to the phone's own IDs), and the
 * listener's hidden shows are left out on every read, so a show hidden since the answer came stays
 * out too.
 */

/**
 * Home's section answer for [key]. The stored answer is used while it holds; otherwise, with
 * [allowNetwork], the server is asked and the answer stored. Null when nothing holds and the
 * network isn't allowed. Cancellation propagates.
 */
suspend fun PodcastRepository.homeSection(key: HomeSectionKey, allowNetwork: Boolean, nowMs: Long = System.currentTimeMillis(),): HomeSectionAnswer? =
    withContext(Dispatchers.IO) {
        val wire = homeSectionClient.local(key, nowMs) ?: if (allowNetwork) homeSectionClient.fetch(key, nowMs) else null
        wire?.let { toHomeSectionAnswer(it) }
    }

/** The stored section for [key] while it holds, read without the network (Explore's For you chips). */
suspend fun PodcastRepository.cachedHomeSection(key: HomeSectionKey): HomeSection? =
    (homeSection(key, allowNetwork = false) as? HomeSectionAnswer.Section)?.section

private suspend fun PodcastRepository.toHomeSectionAnswer(wire: HomeSectionWire): HomeSectionAnswer = when (wire) {
    is HomeSectionWire.Other -> wire.answer
    is HomeSectionWire.Stored ->
        if (wire.response.status == HomeSectionResponse.STATUS_OK) {
            HomeSectionAnswer.Section(toHomeSection(wire.response), wire.expiresAtMs, wire.endsAtMs)
        } else {
            HomeSectionAnswer.UseBuiltIn(wire.response.reason ?: HomeSectionResponse.STATUS_USE_BUILT_IN, wire.expiresAtMs)
        }
}

private suspend fun PodcastRepository.toHomeSection(response: HomeSectionResponse): HomeSection {
    val hidden = hiddenShowIds()
    val outlines = response.outlines
    fun HomeSectionIconDto.toIcon() = HomeSectionIcon(name = name, outlinePath = outline?.let(outlines::get))
    return HomeSection(
        sectionId = response.sectionId.orEmpty(),
        header =
        HomeSectionHeader(
            titleKey = response.header?.titleKey,
            titleFallback = response.header?.titleFallback.orEmpty(),
            mark = response.header?.mark,
            icon = response.header?.icon?.toIcon(),
        ),
        maxRows = response.maxRows,
        rows =
        response.rows.map { row ->
            HomeSectionRow(
                id = row.id,
                vibe = row.vibe,
                titleKey = row.titleKey,
                titleFallback = row.titleFallback,
                icon = row.icon?.toIcon(),
                layout = row.layout,
                minItems = row.minItems,
                reserve = row.reserve,
                podcasts = discoveryEpisodeIds.latestToLocalOwners(mapFeedsToPodcasts(row.feeds)).withoutHiddenShows(hidden),
            )
        },
    )
}
