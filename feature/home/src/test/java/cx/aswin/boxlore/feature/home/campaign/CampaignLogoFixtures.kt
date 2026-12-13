package cx.aswin.boxlore.feature.home.campaign

import cx.aswin.boxlore.core.catalog.campaign.ActiveCampaign
import cx.aswin.boxlore.core.catalog.campaign.CampaignBoundary
import cx.aswin.boxlore.core.catalog.campaign.CampaignEntry
import cx.aswin.boxlore.core.catalog.campaign.CampaignHeroOutcome
import cx.aswin.boxlore.core.catalog.campaign.CampaignHint
import cx.aswin.boxlore.core.catalog.campaign.CampaignLogoTint
import cx.aswin.boxlore.core.catalog.campaign.CampaignPresence
import cx.aswin.boxlore.core.catalog.campaign.CampaignPresentation
import cx.aswin.boxlore.core.catalog.campaign.CampaignRepository
import cx.aswin.boxlore.core.catalog.campaign.CampaignSpecKey
import cx.aswin.boxlore.core.catalog.campaign.CampaignSurface
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow

/** Campaigns and a fake repository for Home's campaign logo tests. */
internal object CampaignLogoFixtures {
    const val LABEL = "boxlore, cricket season"
    const val TAP_HINT = "See cricket picks"

    fun campaign(
        rev: Int = 1,
        tint: CampaignLogoTint = CampaignLogoTint.THEME,
        aspectRatio: Double = 7.58,
        loops: Int = 1,
        withLogo: Boolean = true,
        tapHint: String? = TAP_HINT,
    ) = ActiveCampaign(
        key = CampaignSpecKey("ipl-2027", rev, rev.toString().repeat(64).take(64)),
        logo = ActiveCampaign.Logo(
            still = File("still.webp"),
            lottie = File("logo.json"),
            darkStill = File("still-dark.webp").takeIf { tint == CampaignLogoTint.NONE },
            darkLottie = null,
            tint = tint,
            aspectRatio = aspectRatio,
            loops = loops,
            label = LABEL,
            tapHint = tapHint,
        ).takeIf { withLogo },
        hero = null,
        pageUrl = "https://boxlore.in/c/ipl-2027/",
        presentation = CampaignPresentation.FULLSCREEN,
        pageTitle = "Best podcasts for this IPL",
    )

    /**
     * A one-second, 30 fps Lottie mark on a 200 x 40 canvas: one filled black rectangle. [extra] adds
     * top-level keys (fonts, say); [frames] sets its length; [litFrom] hides the rectangle before that
     * frame, like a neon sign switching on.
     */
    fun lottieJson(frames: Int = 30, extra: String = "", litFrom: Int? = null): String {
        val opacity = litFrom?.let { """{"a":1,"k":[{"t":0,"s":[0],"h":1},{"t":$it,"s":[100],"h":1}]}""" } ?: """{"a":0,"k":100}"""
        return """
        {"v":"5.7.4","fr":30,"ip":0,"op":$frames,"w":200,"h":40,"nm":"mark","ddd":0,"assets":[]$extra,
        "layers":[{"ddd":0,"ind":1,"ty":4,"nm":"shape","sr":1,
        "ks":{"o":$opacity,"r":{"a":0,"k":0},"p":{"a":0,"k":[100,20,0]},"a":{"a":0,"k":[0,0,0]},"s":{"a":0,"k":[100,100,100]}},
        "ao":0,"shapes":[{"ty":"rc","d":1,"s":{"a":0,"k":[180,30]},"p":{"a":0,"k":[0,0]},"r":{"a":0,"k":4},"nm":"r"},
        {"ty":"fl","c":{"a":0,"k":[0,0,0,1]},"o":{"a":0,"k":100},"r":1,"nm":"f"}],
        "ip":0,"op":$frames,"st":0,"bm":0}],"markers":[]}
        """.trimIndent()
    }
}

/** The repository's side of Home's campaigns, with the hint limit and tap rule it keeps. */
internal class FakeHomeCampaigns : HomeCampaigns {
    override val boundaries = MutableStateFlow(CampaignBoundary(0, null))
    override val presence = MutableStateFlow<CampaignPresence?>(null)
    var heroSeen = 0
    val closes = mutableListOf<CampaignSurface>()
    val undos = mutableListOf<CampaignSurface>()

    /** The campaign id and boundary number each count and × carried, as `seen|id|boundary` or `close|surface|id|boundary`. */
    val carried = mutableListOf<String>()

    override suspend fun noteHeroSeen(key: CampaignSpecKey, boundary: Int) {
        heroSeen++
        carried += "seen|${key.id}|$boundary"
    }

    override suspend fun close(surface: CampaignSurface, key: CampaignSpecKey, boundary: Int): CampaignHeroOutcome? {
        closes += surface
        carried += "close|${surface.wire}|${key.id}|$boundary"
        val shown = presence.value ?: return null
        val outcome = if (surface == CampaignSurface.HERO) shown.heroOnClose else CampaignHeroOutcome.HIDE
        presence.value = if (surface == CampaignSurface.HERO) shown.copy(hero = outcome, pill = shown.pill || outcome == CampaignHeroOutcome.PILL) else shown.copy(pill = false)
        return outcome
    }

    override suspend fun undoClose(surface: CampaignSurface): Boolean {
        undos += surface
        return true
    }
    val shownMarks = mutableListOf<String>()
    val hintEvents = mutableListOf<CampaignHint>()
    private val hints = mutableMapOf<String, Int>()
    private val active: ActiveCampaign? get() = boundaries.value.campaign

    /** A presentation boundary showing [campaign]: a new value even when the campaign is the same. */
    fun present(campaign: ActiveCampaign?) {
        boundaries.value = CampaignBoundary(boundaries.value.number + 1, campaign)
    }

    override suspend fun markShown(entry: CampaignEntry): Boolean {
        val key = active?.key ?: return false
        val mark = "${key.id}|${key.rev}|${entry.wire}"
        if (mark in shownMarks) return false
        shownMarks += mark
        return true
    }

    override suspend fun noteHint(event: CampaignHint): Boolean {
        hintEvents += event
        val digest = active?.key?.digest ?: return false
        val count = hints[digest] ?: 0
        if (count >= CampaignRepository.HINT_LIMIT) return false
        hints[digest] = if (event == CampaignHint.TAPPED) CampaignRepository.HINT_LIMIT else count + 1
        return event == CampaignHint.SHOWING
    }
}
