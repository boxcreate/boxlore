package cx.aswin.boxlore.core.catalog.campaign

import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The strict schema 1 reader. Any broken rule rejects the whole spec, never part of it: text over its
 * limit is refused, never shortened. Unknown keys are ignored and unknown enum values take their
 * fallback (presentation: full screen; opensIn: the app; tint: the still with the theme tint; hero
 * position: first; entries and hero `show` parts: dropped); the hero's rules and the pill's layout have
 * none ([CampaignPillParser]).
 * Sections for entries the spec doesn't list are not read; the pill is also read when a hero rule
 * turns the hero into it. An `animatedWebp` beside a `lottie` (logo, hero animation, pill art) is the
 * one this build keeps; older builds ignore it, so a payload for them needs the `lottie` or a
 * `minVersionCode`.
 */
object CampaignSpecParser {
    const val SCHEMA = 1

    /** The longest a campaign may run. */
    val MAX_SPAN_MS: Long = TimeUnit.DAYS.toMillis(120)

    const val MAX_STILL_BYTES = 24 * 1024

    /** The logo's animation. */
    const val MAX_LOTTIE_BYTES = 100 * 1024

    /** The hero's animation and each of the pill art's, which may carry pictures ([CampaignLottieRules]). */
    const val MAX_ART_LOTTIE_BYTES = 500 * 1024

    /** Each animated WebP ([CampaignWebpRules]): the logo's, the hero's and the pill art's. */
    const val MAX_ANIMATED_WEBP_BYTES = 500 * 1024
    const val MAX_HERO_ART_BYTES = 160 * 1024
    const val MAX_TOTAL_ASSET_BYTES = 1536 * 1024

    private const val MIN_ASPECT_RATIO = 2.0
    private const val MAX_ASPECT_RATIO = 8.0
    private const val MAX_LOOPS = 3
    private const val LOGO_LABEL_LENGTH = 40
    private const val TAP_HINT_LENGTH = 24
    private const val HERO_LABEL_LENGTH = 24
    private const val HERO_TITLE_LENGTH = 48
    private const val HERO_BODY_LENGTH = 90
    private const val HERO_CTA_LENGTH = 20
    private const val PAGE_TITLE_LENGTH = 60

    private val ID = Regex("^[a-z0-9][a-z0-9-]{2,39}$")

    /** [source] as a spec, or the first broken rule as an [IllegalArgumentException]. */
    fun parse(source: JsonObject): Result<CampaignSpec> =
        try {
            Result.success(read(source))
        } catch (broken: IllegalArgumentException) {
            Result.failure(broken)
        }

    private fun read(source: JsonObject): CampaignSpec {
        require(source.int("schema") == SCHEMA) { "unknown schema" }
        val id = source.string("id")
        require(ID.matches(id)) { "bad id" }
        val rev = source.int("rev")
        require(rev >= 1) { "rev must be at least 1" }
        val minVersionCode = source.optInt("minVersionCode")
        require(minVersionCode == null || minVersionCode >= 1) { "bad minVersionCode" }
        // Absent means the full spread; unlike the other optional fields, an explicit null is broken.
        require(source["spreadHours"] !is JsonNull) { "spreadHours must be a whole number" }
        val spreadHours = source.optInt("spreadHours") ?: CampaignSpec.MAX_SPREAD_HOURS
        require(spreadHours in 0..CampaignSpec.MAX_SPREAD_HOURS) { "spreadHours out of range" }
        val startsAt = instant(source.string("startsAt"))
        val endsAt = instant(source.string("endsAt"))
        val span = runCatching { Math.subtractExact(endsAt, startsAt) }.getOrNull()
        require(span != null && span in 1..MAX_SPAN_MS) { "bad dates" }
        val entries = entries(source)
        val hero = if (CampaignEntry.HERO in entries) hero(source.obj("hero"), id) else null
        // The pill is read when it shows from the start or a hero rule turns the hero into it.
        val needsPill = CampaignEntry.PILL in entries || hero?.rules?.usesPill == true
        val spec =
            CampaignSpec(
                id = id,
                rev = rev,
                minVersionCode = minVersionCode,
                startsAtMs = startsAt,
                endsAtMs = endsAt,
                entries = entries,
                logo = if (CampaignEntry.LOGO in entries) logo(source.obj("logo"), id) else null,
                hero = hero,
                page = page(source.obj("page")),
                pill = if (needsPill) CampaignPillParser.pill(source.obj("pill"), id) else null,
                spreadHours = spreadHours,
            )
        checkFiles(spec)
        return spec
    }

    /** ISO-8601 with an explicit offset (`Z` or `+05:30`), within epoch-millisecond range. */
    private fun instant(raw: String): Long {
        val parsed = runCatching { OffsetDateTime.parse(raw, DateTimeFormatter.ISO_OFFSET_DATE_TIME).toInstant().toEpochMilli() }.getOrNull()
        return requireNotNull(parsed) { "dates need an explicit offset and a reachable year" }
    }

    /** A non-empty array of strings; names this build doesn't know are dropped. */
    private fun entries(source: JsonObject): Set<CampaignEntry> {
        val raw = source.array("entries")
        require(raw.isNotEmpty()) { "entries must not be empty" }
        return raw.mapNotNull { item ->
            require(item is JsonPrimitive && item.isString) { "entries must be strings" }
            CampaignEntry.fromWire(item.content)
        }.toSet()
    }

    private fun logo(source: JsonObject, id: String): CampaignLogo {
        val tintRaw = source.optString("tint")
        val tint = CampaignLogoTint.entries.firstOrNull { it.wire == tintRaw } ?: CampaignLogoTint.THEME
        // An unknown tint draws the still with the theme tint, so the animation is left out.
        val keepAnimation = tintRaw == null || tint.wire == tintRaw
        val light = logoArt(source, id, keepAnimation)
        val dark = source.optObj("dark")?.let { logoArt(it, id, keepAnimation) }
        require(tint != CampaignLogoTint.NONE || dark != null) { "tint none needs dark art" }
        val aspectRatio = source.double("aspectRatio")
        require(aspectRatio in MIN_ASPECT_RATIO..MAX_ASPECT_RATIO) { "aspectRatio out of range" }
        val loops = source.optInt("loops") ?: 1
        require(loops in 1..MAX_LOOPS) { "loops out of range" }
        return CampaignLogo(
            light = light,
            dark = dark.takeIf { tint == CampaignLogoTint.NONE },
            tint = tint,
            aspectRatio = aspectRatio,
            loops = loops,
            label = CampaignSpecParts.text(source, "label", LOGO_LABEL_LENGTH),
            tapHint = CampaignSpecParts.optText(source, "tapHint", TAP_HINT_LENGTH),
        )
    }

    private fun logoArt(source: JsonObject, id: String, keepAnimation: Boolean): CampaignLogoArt {
        val still = CampaignSpecParts.asset(source.obj("still"), id, CampaignAssetKind.IMAGE, MAX_STILL_BYTES)
        val lottie = source.optObj("lottie")?.let { CampaignSpecParts.asset(it, id, CampaignAssetKind.LOTTIE, MAX_LOTTIE_BYTES) }
        val webp = animatedWebp(source, id)
        return CampaignLogoArt(still = still, lottie = lottie.takeIf { keepAnimation && webp == null }, animatedWebp = webp.takeIf { keepAnimation })
    }

    /**
     * The optional `animatedWebp` in [source]: an image of at most [MAX_ANIMATED_WEBP_BYTES]. Where it
     * sits beside a `lottie`, this build plays it and never downloads the Lottie, which older builds
     * (that ignore this key) play instead.
     */
    internal fun animatedWebp(source: JsonObject, id: String): CampaignAsset? =
        source.optObj("animatedWebp")?.let { CampaignSpecParts.asset(it, id, CampaignAssetKind.IMAGE, MAX_ANIMATED_WEBP_BYTES) }

    private fun hero(source: JsonObject, id: String): CampaignHero {
        val artworkSource = source.obj("artwork")
        val wideSource = source.optObj("wideArtwork")
        val positionRaw = source.optString("position")
        return CampaignHero(
            artwork = CampaignSpecParts.asset(artworkSource, id, CampaignAssetKind.IMAGE, MAX_HERO_ART_BYTES),
            focus = CampaignSpecParts.focus(artworkSource.optObj("focus")),
            seed = CampaignSpecParts.seed(source),
            label = CampaignSpecParts.text(source, "label", HERO_LABEL_LENGTH),
            title = CampaignSpecParts.text(source, "title", HERO_TITLE_LENGTH),
            body = CampaignSpecParts.optText(source, "body", HERO_BODY_LENGTH),
            cta = CampaignSpecParts.text(source, "cta", HERO_CTA_LENGTH),
            position = CampaignHeroPosition.entries.firstOrNull { it.wire == positionRaw } ?: CampaignHeroPosition.FIRST,
            animation = source.optObj("animation")?.let { heroAnimation(it, id) },
            rules = CampaignPillParser.heroRules(source),
            show = heroParts(source),
            wideArtwork = wideSource?.let { CampaignSpecParts.asset(it, id, CampaignAssetKind.IMAGE, MAX_HERO_ART_BYTES) },
            wideFocus = CampaignSpecParts.focus(wideSource?.optObj("focus")),
        )
    }

    /** The parts named in `show` (names this build doesn't know are dropped), or every part when it is absent. */
    private fun heroParts(source: JsonObject): Set<CampaignHeroPart> {
        if (source.present("show") == null) return CampaignHeroPart.ALL
        return source.array("show").mapNotNull { item ->
            require(item is JsonPrimitive && item.isString) { "show must be part names" }
            CampaignHeroPart.fromWire(item.content)
        }.toSet()
    }

    /** `lottie`, `animatedWebp` or both (the WebP plays), and `loops` for either. */
    private fun heroAnimation(source: JsonObject, id: String): CampaignHeroAnimation {
        val loops = source.optInt("loops") ?: 1
        require(loops in 1..MAX_LOOPS) { "loops out of range" }
        val lottie = source.optObj("lottie")?.let { CampaignSpecParts.asset(it, id, CampaignAssetKind.LOTTIE, MAX_ART_LOTTIE_BYTES) }
        val webp = animatedWebp(source, id)
        require(lottie != null || webp != null) { "hero animation needs lottie or animatedWebp" }
        return CampaignHeroAnimation(lottie = lottie.takeIf { webp == null }, loops = loops, animatedWebp = webp)
    }

    private fun page(source: JsonObject): CampaignPage {
        val url = source.string("url")
        val opensInRaw = source.optString("opensIn")
        val opensIn = CampaignOpensIn.entries.firstOrNull { it.wire == opensInRaw } ?: CampaignOpensIn.APP
        // The page frame opens only boxlore.in pages; the browser, any https address.
        val allowed = if (opensIn == CampaignOpensIn.BROWSER) CampaignUrlRules.isBrowserUrl(url) else CampaignUrlRules.isPageUrl(url)
        require(allowed) { "page url not allowed" }
        val presentationRaw = source.optString("presentation")
        return CampaignPage(
            url = url,
            presentation = CampaignPresentation.entries.firstOrNull { it.wire == presentationRaw } ?: CampaignPresentation.FULLSCREEN,
            title = CampaignSpecParts.text(source, "title", PAGE_TITLE_LENGTH),
            opensIn = opensIn,
        )
    }

    /**
     * One size per hash, and all files together within [MAX_TOTAL_ASSET_BYTES]. Both count only the
     * files this build downloads: a Lottie left out for its animated WebP is neither fetched nor counted.
     */
    private fun checkFiles(spec: CampaignSpec) {
        val all = listOfNotNull(spec.logo?.light, spec.logo?.dark).flatMap { it.files } + listOfNotNull(spec.hero?.artwork, spec.hero?.animation?.file, spec.hero?.wideArtwork) +
            spec.pill?.files.orEmpty()
        val bySha = all.groupBy { it.sha256 }
        require(bySha.values.all { same -> same.map { it.bytes to it.kind }.toSet().size == 1 }) { "one hash, two files" }
        require(spec.assets.sumOf { it.bytes.toLong() } <= MAX_TOTAL_ASSET_BYTES) { "files too big together" }
    }
}
