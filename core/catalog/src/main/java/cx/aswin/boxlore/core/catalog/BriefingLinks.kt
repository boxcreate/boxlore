package cx.aswin.boxlore.core.catalog

/**
 * The v2 discovery translator for code that runs outside [PodcastRepository]: [ChapterRepository]'s
 * briefing related episodes. The app installs it once at startup with the translator it gives
 * [PodcastRepository]; without that (tests, previews) it translates nothing.
 *
 * Added in P4 PR 12 of the own-episode-IDs plan (plan section 9, v2 discovery routes).
 */
object DiscoveryRouting {
    /** Translates recipe IDs in briefing chapters to the phone's stored IDs. */
    @Volatile
    var episodeIds: DiscoveryEpisodeIds = DiscoveryEpisodeIds.Unmapped
        private set

    /** Installs the app's translator. */
    fun install(episodeIds: DiscoveryEpisodeIds) {
        this.episodeIds = episodeIds
    }

    /** Restores the defaults (tests only). */
    internal fun resetForTests() {
        install(DiscoveryEpisodeIds.Unmapped)
    }
}

/**
 * Briefing links the app builds itself, when a briefing answer or a saved briefing episode carries
 * none (a briefing answer's own links are signed and always preferred).
 *
 * Chapters are on `/v2/briefings/chapters/<region>`, so their related episodes come back under
 * recipe IDs, as the `/v2` briefing answer links them. The transcript stays on
 * `/briefings/transcript/<region>`, as the `/v2` answer links it: it names no episodes. Briefing
 * episode IDs stay `briefing_*`.
 *
 * Added in P4 PR 12 of the own-episode-IDs plan (plan section 9, v2 discovery routes).
 */
object BriefingLinks {
    /** The chapters link of [region]'s briefing of [date] (audio [version], when known). */
    fun chaptersUrl(region: String, date: String, version: String?, baseUrl: String = BuildConfig.BOXLORE_API_BASE_URL,): String =
        "$baseUrl/v2/briefings/chapters/$region?d=$date${versionParam(version)}"

    /** The transcript link of [region]'s briefing of [date] (audio [version], when known). */
    fun transcriptUrl(region: String, date: String, version: String?, baseUrl: String = BuildConfig.BOXLORE_API_BASE_URL,): String =
        "$baseUrl/briefings/transcript/$region?d=$date${versionParam(version)}"

    private fun versionParam(version: String?): String = version?.let { "&v=$it" }.orEmpty()
}
