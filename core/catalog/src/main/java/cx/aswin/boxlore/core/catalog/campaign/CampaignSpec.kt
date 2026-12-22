package cx.aswin.boxlore.core.catalog.campaign

/**
 * One campaign as the `campaign` flag's payload describes it (schema 1), after [CampaignSpecParser]
 * accepted every rule. Unknown keys are ignored and unknown enum values take their documented
 * fallback, so a newer payload still works in this build.
 */
data class CampaignSpec(
    /** The storage and analytics key, `^[a-z0-9][a-z0-9-]{2,39}$`. */
    val id: String,
    /** A number for people and charts; the digest, not this, decides whether content changed. */
    val rev: Int,
    /** The lowest `versionCode` that may use this spec; null for every build. */
    val minVersionCode: Int?,
    val startsAtMs: Long,
    val endsAtMs: Long,
    /** The known places this campaign appears; unknown entry names are dropped. */
    val entries: Set<CampaignEntry>,
    val logo: CampaignLogo?,
    val hero: CampaignHero?,
    val page: CampaignPage,
    /** The Home pill: read when [entries] lists it or a hero rule turns the hero into it. */
    val pill: CampaignPill? = null,
    /**
     * How many hours, 0 to [MAX_SPREAD_HOURS], phones spread the first download over: each phone's
     * drawn wait is scaled by this over 12, so 0 downloads at once and absent keeps the full spread.
     */
    val spreadHours: Int = MAX_SPREAD_HOURS,
) {
    /** Every file this spec needs on the phone, each once. */
    val assets: List<CampaignAsset>
        get() =
            buildList {
                logo?.let { logo ->
                    addAll(logo.light.files)
                    logo.dark?.let { addAll(it.files) }
                }
                hero?.let { hero ->
                    add(hero.artwork)
                    hero.animation?.let { add(it.file) }
                    hero.wideArtwork?.let { add(it) }
                }
                pill?.let { addAll(it.files) }
            }.distinctBy { it.sha256 }

    companion object {
        /** The widest spread and the default: each phone waits its whole drawn delay. */
        const val MAX_SPREAD_HOURS = 12
    }
}

/** Where a campaign appears. [wire] is the payload's name for it. */
enum class CampaignEntry(val wire: String) {
    LOGO("logo"),
    HERO("hero"),
    PILL("pill"),
    ;

    companion object {
        fun fromWire(value: String): CampaignEntry? = entries.firstOrNull { it.wire == value }
    }
}

/** One downloaded file: its address, content hash (lowercase hex) and exact size. */
data class CampaignAsset(
    val url: String,
    val sha256: String,
    val bytes: Int,
    val kind: CampaignAssetKind,
)

/** What a file may be; the server's content type must be one of [contentTypes]. */
enum class CampaignAssetKind(val contentTypes: Set<String>) {
    IMAGE(setOf("image/webp", "image/png")),
    LOTTIE(setOf("application/json")),
}

/**
 * A still image and an optional animation of the same mark: a Lottie, or an animated WebP
 * ([CampaignWebpRules]). When the payload gives both, the parser keeps only the WebP, so the Lottie is
 * never downloaded; builds older than the WebP's ignore `animatedWebp` and play the Lottie.
 */
data class CampaignLogoArt(val still: CampaignAsset, val lottie: CampaignAsset?, val animatedWebp: CampaignAsset? = null) {
    val files: List<CampaignAsset> get() = listOfNotNull(still, lottie, animatedWebp)
}

data class CampaignLogo(
    val light: CampaignLogoArt,
    /** Required when [tint] is [CampaignLogoTint.NONE]: the art drawn in a dark theme. */
    val dark: CampaignLogoArt?,
    val tint: CampaignLogoTint,
    /** Width over height, 2.0 to 8.0. */
    val aspectRatio: Double,
    /** How many times the animation plays, 1 to 3. */
    val loops: Int,
    /** The logo button's screen-reader name. */
    val label: CampaignText,
    /** The tooltip text and the accessibility action label; null shows no tooltip. */
    val tapHint: CampaignText?,
)

/**
 * How the logo is coloured. `theme` takes the wordmark's colour; `none` keeps the art's own colours
 * and needs dark art. An unknown value becomes [THEME] and the parser drops the animation, so the
 * still is drawn with the theme tint.
 */
enum class CampaignLogoTint(val wire: String) {
    THEME("theme"),
    NONE("none"),
}

data class CampaignHero(
    val artwork: CampaignAsset,
    /** The point of the artwork every crop keeps in view, 0 to 1 each way. */
    val focus: CampaignFocus,
    /** An optional colour seed, as `0xRRGGBB`. */
    val seed: Int?,
    val label: CampaignText,
    val title: CampaignText,
    val body: CampaignText?,
    val cta: CampaignText,
    val position: CampaignHeroPosition,
    /** Optional motion over [artwork]; the artwork stays the fallback and its first and last frame. */
    val animation: CampaignHeroAnimation? = null,
    /** How long the hero stays and where it goes after an open, the session cap or its ×. */
    val rules: CampaignHeroRules = CampaignHeroRules(),
    /** The parts drawn over the art; [label], [title] and [body] are read aloud whether drawn or not, and [cta] names the tap. */
    val show: Set<CampaignHeroPart> = CampaignHeroPart.ALL,
    /** Optional art for cards wider than tall, drawn when its shape is nearer the card's than [artwork]'s; a still only. */
    val wideArtwork: CampaignAsset? = null,
    /** The point of [wideArtwork] every crop keeps in view. */
    val wideFocus: CampaignFocus = CampaignFocus.CENTER,
)

/** A part the hero slide may draw over its art. [wire] is the payload's name in `show`. */
enum class CampaignHeroPart(val wire: String) {
    LABEL("label"),
    TITLE("title"),

    /** Drawn only when the payload has a body. */
    BODY("body"),

    /** The call-to-action pill; without it the whole card still opens the page. */
    BUTTON("button"),

    /** The shade behind the words and the button at the card's foot. */
    SCRIM("scrim"),
    ;

    companion object {
        /** Every part: what a payload without `show` draws. */
        val ALL: Set<CampaignHeroPart> = entries.toSet()

        fun fromWire(value: String): CampaignHeroPart? = entries.firstOrNull { it.wire == value }
    }
}

/**
 * The hero's limits. A session counts toward [maxSessions] only when the hero was the main card on
 * screen in it. [afterOpen] and [afterCap] apply from the next presentation boundary; [onClose] (the
 * hero's ×) applies at once.
 */
data class CampaignHeroRules(
    /** 1 to 20. */
    val maxSessions: Int = DEFAULT_MAX_SESSIONS,
    val afterOpen: CampaignHeroOutcome = CampaignHeroOutcome.END,
    val afterCap: CampaignHeroOutcome = CampaignHeroOutcome.HIDE,
    val onClose: CampaignHeroOutcome = CampaignHeroOutcome.HIDE,
) {
    /** Whether a rule turns the hero into the pill, so the spec needs one. */
    val usesPill: Boolean get() = CampaignHeroOutcome.PILL in setOf(afterOpen, afterCap, onClose)

    companion object {
        const val DEFAULT_MAX_SESSIONS = 5
    }
}

/**
 * Where the hero is for a listener, in order: a later value never gives way to an earlier one, so a
 * new rev never brings a moved or hidden hero back. [wire] is the payload's and the stored name.
 */
enum class CampaignHeroOutcome(val wire: String) {
    /** At its payload position. Never a rule's value. */
    FIRST("first"),

    /** The last card of the hero, still there to open. */
    END("end"),

    /** Gone from the hero; the pill shows in its place. */
    PILL("pill"),

    /** Gone for this campaign. */
    HIDE("hide"),
    ;

    /** The hero is still one of the hero's cards. */
    val inHero: Boolean get() = this == FIRST || this == END

    companion object {
        fun fromWire(value: String?): CampaignHeroOutcome? = entries.firstOrNull { it.wire == value }
    }
}

/**
 * An animation that plays over the hero artwork [loops] times ([CampaignLoops]), then rests on the artwork:
 * exactly one of a [lottie] or an [animatedWebp]. When the payload gives both, the parser keeps only
 * the WebP. Older builds need `lottie` in the payload (or a `minVersionCode` that skips them).
 */
data class CampaignHeroAnimation(val lottie: CampaignAsset?, val loops: Int, val animatedWebp: CampaignAsset? = null) {
    init {
        require((lottie == null) != (animatedWebp == null)) { "one animation file" }
    }

    /** The one file this build downloads and plays. */
    val file: CampaignAsset get() = animatedWebp ?: requireNotNull(lottie)
}

data class CampaignFocus(val x: Double, val y: Double) {
    companion object {
        val CENTER = CampaignFocus(0.5, 0.5)
    }
}

/** Where the promo card sits in the hero; an unknown value means [FIRST]. */
enum class CampaignHeroPosition(val wire: String) {
    FIRST("first"),
    AFTER_RESUME("after_resume"),
}

data class CampaignPage(
    /**
     * In the app, any page on `https://boxlore.in`, and only one under `/c/<id>/` gets the app bridge;
     * in the browser, any `https` address ([CampaignUrlRules.isBrowserUrl]).
     */
    val url: String,
    /** What the payload asked for; this build opens every value full screen ([opensAs]). */
    val presentation: CampaignPresentation,
    val title: CampaignText,
    /** Where the page opens. */
    val opensIn: CampaignOpensIn = CampaignOpensIn.APP,
) {
    /** This build opens every page full screen. */
    val opensAs: CampaignPresentation get() = CampaignPresentation.FULLSCREEN
}

/**
 * Where the page opens; an unknown value means [APP]. The address rules follow it: boxlore's page
 * frame opens only boxlore.in pages, the browser any `https` address.
 */
enum class CampaignOpensIn(val wire: String) {
    /** boxlore's own full-window page frame. */
    APP("app"),

    /** The phone's browser, outside boxlore. */
    BROWSER("browser"),
}

/** How the page opens; an unknown value means [FULLSCREEN]. */
enum class CampaignPresentation(val wire: String) {
    FULLSCREEN("fullscreen"),
    SHEET("sheet"),
}
