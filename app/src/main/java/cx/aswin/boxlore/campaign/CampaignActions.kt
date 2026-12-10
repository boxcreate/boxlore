package cx.aswin.boxlore.campaign

import cx.aswin.boxlore.core.analytics.CampaignAnalyticsTracks
import cx.aswin.boxlore.navigation.PushTargetRouteAllowlist
import cx.aswin.boxlore.navigation.exploreRoute
import kotlinx.serialization.json.JsonObject

/** What a campaign page may share; the page never supplies the link or the text. */
internal sealed interface CampaignShare {
    /** The page itself, with its title. */
    data object Page : CampaignShare

    /** A show's boxlore.in share link. */
    data class Podcast(val podcastId: String) : CampaignShare
}

/** What the page kind in a `hello` says. */
internal enum class CampaignPageKind(val wire: String) {
    PAGE("page"),
    ENDED("ended"),
    MISSING("missing"),
    ;

    companion object {
        fun fromWire(value: String?): CampaignPageKind? = entries.firstOrNull { it.wire == value }
    }
}

/** What the app does for a page message or a page navigation. */
internal sealed interface CampaignEffect {
    data class Hello(val kind: CampaignPageKind) : CampaignEffect

    data object Ready : CampaignEffect

    /** Pops the campaign route once. */
    data object Close : CampaignEffect

    /** Opens an allowlisted boxlore screen on top of the page; Back returns to it. */
    data class Navigate(val route: String) : CampaignEffect

    /** Closes the page and switches to a bottom-bar tab ([route] is that tab's route). */
    data class SwitchTab(val route: String) : CampaignEffect

    data class Share(val share: CampaignShare) : CampaignEffect

    /** Opens an https link outside boxlore. */
    data class OpenExternal(val url: String) : CampaignEffect
}

/**
 * Turns the page's action arguments into boxlore routes. Ids are plain digits, values are never
 * passed through as routes, and every route passes [PushTargetRouteAllowlist] like a push target.
 * Podcast, episode and briefing open on top of the page; Explore, Library and Learn are tabs, so
 * the page closes and the tab shows.
 */
internal object CampaignActions {
    private const val ENTRY_POINT = CampaignAnalyticsTracks.ENTRY_POINT
    private val NUMERIC_ID = Regex("^[0-9]{1,12}$")

    /** `openScreen({screen, id?, podcastId?})`, or null when the arguments are not usable. */
    fun openScreen(args: JsonObject): CampaignEffect? {
        val id = args.string("id")
        val podcastId = args.string("podcastId")
        return when (args.string("screen")) {
            "podcast" -> id?.let(::podcastRoute)?.let(::navigate)
            "episode" -> id?.let { episodeRoute(it, podcastId, autoplay = false) }?.let(::navigate)
            "briefing" -> navigate("briefing")
            "explore" -> CampaignEffect.SwitchTab(exploreRoute(category = null, entryPoint = ENTRY_POINT, tab = null))
            "library" -> CampaignEffect.SwitchTab("library")
            "learn" -> CampaignEffect.SwitchTab("learn")
            else -> null
        }
    }

    /** `playEpisode({episodeId, podcastId?})`: the episode page, which starts playing (Back returns to the page). */
    fun playEpisode(args: JsonObject): CampaignEffect? {
        val episodeId = args.string("episodeId") ?: return null
        return episodeRoute(episodeId, args.string("podcastId"), autoplay = true)?.let(::navigate)
    }

    /** `share({kind:'page'})` or `share({kind:'podcast', id})`. */
    fun share(args: JsonObject): CampaignShare? =
        when (args.string("kind")) {
            "page" -> CampaignShare.Page
            "podcast" -> args.string("id")?.takeIf(NUMERIC_ID::matches)?.let(CampaignShare::Podcast)
            else -> null
        }

    fun podcastRoute(podcastId: String): String? = podcastId.takeIf(NUMERIC_ID::matches)?.let { "podcast/$it?entryPoint=$ENTRY_POINT" }

    /** The episode page; [podcastId], when given, must be plain digits too. */
    fun episodeRoute(episodeId: String, podcastId: String?, autoplay: Boolean): String? {
        if (!NUMERIC_ID.matches(episodeId)) return null
        if (podcastId != null && !NUMERIC_ID.matches(podcastId)) return null
        val show = podcastId?.let { "&podcastId=$it" }.orEmpty()
        return "episode/$episodeId?entryPoint=$ENTRY_POINT&autoplay=$autoplay$show"
    }

    private fun navigate(route: String): CampaignEffect? = PushTargetRouteAllowlist.sanitize(route)?.let(CampaignEffect::Navigate)
}
