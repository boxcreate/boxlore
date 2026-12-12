package cx.aswin.boxlore.core.catalog.campaign

import kotlinx.serialization.json.JsonObject

/**
 * The strict reader for the hero's rules and the pill, part of [CampaignSpecParser]. Any broken rule
 * throws, which rejects the whole spec: a value outside its range, a rule name this build doesn't know
 * (`afterOpen`, `afterCap`, `onClose`, `layout`), or a part the pill's layout needs that is missing.
 * Pixel sizes and Lottie content are checked once the files are on the phone.
 */
internal object CampaignPillParser {
    const val MAX_ART_STILL_BYTES = 40 * 1024
    const val MAX_THUMBNAIL_STILL_BYTES = 20 * 1024
    const val MAX_THUMBNAIL_LOTTIE_BYTES = 60 * 1024

    private const val MAX_SESSIONS = 20
    private const val MIN_ASPECT_RATIO = 2.0
    private const val MAX_ASPECT_RATIO = 8.0
    private const val DEFAULT_SAFE_START = 0.10
    private const val DEFAULT_SAFE_END = 0.90
    private const val MAX_SAFE_SPAN = 0.85
    private const val MAX_LOOPS = 3
    private const val LABEL_LENGTH = 80
    private const val ACTION_LABEL_LENGTH = 24
    private const val TITLE_LENGTH = 40
    private const val SUBTITLE_LENGTH = 48

    /** The hero's `maxSessions`, `afterOpen`, `afterCap` and `onClose`, each with its default when absent. */
    fun heroRules(source: JsonObject): CampaignHeroRules {
        val defaults = CampaignHeroRules()
        val maxSessions = source.optInt("maxSessions") ?: defaults.maxSessions
        require(maxSessions in 1..MAX_SESSIONS) { "maxSessions out of range" }
        return CampaignHeroRules(
            maxSessions = maxSessions,
            afterOpen = outcome(source, "afterOpen") ?: defaults.afterOpen,
            afterCap = outcome(source, "afterCap") ?: defaults.afterCap,
            onClose = outcome(source, "onClose") ?: defaults.onClose,
        )
    }

    /** `end`, `pill` or `hide`; `first` is where every hero starts, never a rule. */
    private fun outcome(source: JsonObject, key: String): CampaignHeroOutcome? {
        val raw = source.optString(key) ?: return null
        val outcome = CampaignHeroOutcome.fromWire(raw)
        require(outcome != null && outcome != CampaignHeroOutcome.FIRST) { "$key must be end, pill or hide" }
        return outcome
    }

    fun pill(source: JsonObject, id: String): CampaignPill {
        val layout = requireNotNull(CampaignPillLayout.fromWire(source.string("layout"))) { "pill layout unknown" }
        val usesArt = layout != CampaignPillLayout.COMPACT
        val art = source.optObj("art")?.let { art(it, id) }
        val thumbnail = source.optObj("thumbnail")?.let { thumbnail(it, id) }
        val title = CampaignSpecParts.optText(source, "title", TITLE_LENGTH, singleLine = true)
        val edgeColor = CampaignSpecParts.color(source, "edgeColor")
        require(!usesArt || (art != null && edgeColor != null)) { "pill art and edgeColor are required for its layout" }
        require(usesArt || (thumbnail != null && title != null)) { "compact pill needs a thumbnail and a title" }
        val loops = source.optInt("loops") ?: 1
        require(loops in 1..MAX_LOOPS) { "pill loops out of range" }
        return CampaignPill(
            layout = layout,
            label = CampaignSpecParts.text(source, "label", LABEL_LENGTH),
            actionLabel = CampaignSpecParts.optText(source, "actionLabel", ACTION_LABEL_LENGTH),
            title = title,
            subtitle = CampaignSpecParts.optText(source, "subtitle", SUBTITLE_LENGTH, singleLine = true),
            edgeColor = edgeColor,
            edgeColorDark = CampaignSpecParts.color(source, "edgeColorDark"),
            textColor = CampaignSpecParts.color(source, "textColor"),
            art = art,
            thumbnail = thumbnail,
            loops = loops,
        )
    }

    private fun art(source: JsonObject, id: String): CampaignPillArt {
        val aspectRatio = source.double("aspectRatio")
        require(aspectRatio in MIN_ASPECT_RATIO..MAX_ASPECT_RATIO) { "pill aspectRatio out of range" }
        val safeStart = source.optDouble("safeStart") ?: DEFAULT_SAFE_START
        val safeEnd = source.optDouble("safeEnd") ?: DEFAULT_SAFE_END
        require(safeStart in 0.0..1.0 && safeEnd in 0.0..1.0) { "pill safe area out of range" }
        val span = safeEnd - safeStart
        require(span > 0.0 && span <= MAX_SAFE_SPAN + SPAN_TOLERANCE) { "pill safe area must be wider than 0 and at most 0.85" }
        return CampaignPillArt(
            light = files(source, id, MAX_ART_STILL_BYTES, CampaignSpecParser.MAX_ART_LOTTIE_BYTES, webp = true),
            dark = source.optObj("dark")?.let { files(it, id, MAX_ART_STILL_BYTES, CampaignSpecParser.MAX_ART_LOTTIE_BYTES, webp = true) },
            aspectRatio = aspectRatio,
            safeStart = safeStart,
            safeEnd = safeEnd,
        )
    }

    private fun thumbnail(source: JsonObject, id: String): CampaignPillThumbnail =
        CampaignPillThumbnail(
            light = files(source, id, MAX_THUMBNAIL_STILL_BYTES, MAX_THUMBNAIL_LOTTIE_BYTES),
            dark = source.optObj("dark")?.let { files(it, id, MAX_THUMBNAIL_STILL_BYTES, MAX_THUMBNAIL_LOTTIE_BYTES) },
        )

    /** A still and its optional Lottie; with [webp] (the art, not the thumbnail) an `animatedWebp` too, which replaces the Lottie. */
    private fun files(source: JsonObject, id: String, maxStill: Int, maxLottie: Int, webp: Boolean = false): CampaignLogoArt {
        val lottie = source.optObj("lottie")?.let { CampaignSpecParts.asset(it, id, CampaignAssetKind.LOTTIE, maxLottie) }
        val animatedWebp = if (webp) CampaignSpecParser.animatedWebp(source, id) else null
        return CampaignLogoArt(
            still = CampaignSpecParts.asset(source.obj("still"), id, CampaignAssetKind.IMAGE, maxStill),
            lottie = lottie.takeIf { animatedWebp == null },
            animatedWebp = animatedWebp,
        )
    }

    /** `0.9 - 0.05` is 0.8500000000000001 in doubles; a hair over 0.85 still counts as 0.85. */
    private const val SPAN_TOLERANCE = 1e-9
}
