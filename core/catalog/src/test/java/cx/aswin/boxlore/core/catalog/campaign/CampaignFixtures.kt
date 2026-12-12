package cx.aswin.boxlore.core.catalog.campaign

import java.security.MessageDigest

/** A valid schema 1 payload as PostHog's maps carry it, with real file bytes behind every hash. */
internal object CampaignFixtures {
    const val ID = "ipl-2027"
    const val OTHER_ID = "wpl-2027"
    const val VERSION_CODE = 40

    /** 2027-03-14T00:00:00+05:30 and 2027-06-01T00:00:00+05:30. */
    const val STARTS_AT_MS = 1_804_962_600_000L
    const val ENDS_AT_MS = 1_811_788_200_000L

    val STILL = file("still-light", "image/webp")
    val LOTTIE = file("lottie-light", "application/json")
    val DARK_STILL = file("still-dark", "image/png")
    val HERO = file("hero-art", "image/webp")
    val HERO_WIDE = file("hero-wide", "image/webp")

    /** A 16:9 Lottie that keeps every rule: one shape moving across the canvas for 2 s. */
    const val HERO_LOTTIE_JSON =
        """{"v":"5.7.4","fr":30,"ip":0,"op":60,"w":1920,"h":1080,"ddd":0,"assets":[],"layers":[""" +
            """{"ddd":0,"ind":1,"ty":4,"nm":"ball","ip":0,"op":60,"st":0,"ks":{"o":{"a":0,"k":100},""" +
            """"p":{"a":1,"k":[{"t":0,"s":[100,540,0],"i":{"x":[0.5],"y":[1]},"o":{"x":[0.5],"y":[0]}},{"t":60,"s":[1820,540,0]}]}},""" +
            """"shapes":[{"ty":"el","p":{"a":0,"k":[0,0]},"s":{"a":0,"k":[80,80]}},{"ty":"fl","c":{"a":0,"k":[1,0.8,0,1]},"o":{"a":0,"k":100}}]}]}"""

    val HERO_LOTTIE = FixtureFile("hero-motion", HERO_LOTTIE_JSON.toByteArray(), "application/json")

    data class FixtureFile(val name: String, val bytes: ByteArray, val contentType: String) {
        val sha256: String get() = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        val url: String get() = "https://boxlore.in/c/$ID/assets/$name"

        fun asset(): MutableMap<String, Any?> = mutableMapOf("url" to url, "sha256" to sha256, "bytes" to bytes.size.toDouble())
    }

    fun file(name: String, contentType: String = "application/json") = FixtureFile(name, "$name:${"x".repeat(64)}".toByteArray(), contentType)

    /** A 5:1 pill Lottie that keeps every rule: one shape crossing the canvas, its last keyframe held. */
    const val PILL_LOTTIE_JSON =
        """{"v":"5.7.4","fr":30,"ip":0,"op":60,"w":1500,"h":300,"ddd":0,"assets":[],"layers":[""" +
            """{"ddd":0,"ind":1,"ty":4,"nm":"ball","ip":0,"op":60,"st":0,"ks":{"o":{"a":0,"k":100},""" +
            """"p":{"a":1,"k":[{"t":0,"s":[100,150,0],"i":{"x":[0.5],"y":[1]},"o":{"x":[0.5],"y":[0]}},{"t":60,"s":[1400,150,0],"h":1}]}},""" +
            """"shapes":[{"ty":"el","p":{"a":0,"k":[0,0]},"s":{"a":0,"k":[80,80]}},{"ty":"fl","c":{"a":0,"k":[1,0.2,0.6,1]},"o":{"a":0,"k":100}}]}]}"""

    val PILL_STILL = file("pill-art", "image/webp")
    val PILL_LOTTIE = FixtureFile("pill-motion", PILL_LOTTIE_JSON.toByteArray(), "application/json")
    val PILL_THUMB = file("pill-thumb", "image/png")

    /** Real animated WebPs, scaled down from approved campaign files: a 20:3 logo, a 5:1 strip and a 16:9 hero. */
    val LOGO_WEBP = resource("logo.anim.webp")
    val PILL_WEBP = resource("strip.anim.webp")
    val HERO_WEBP = resource("hero.anim.webp")

    val ALL_FILES = listOf(STILL, LOTTIE, DARK_STILL, HERO, HERO_WIDE, HERO_LOTTIE, PILL_STILL, PILL_LOTTIE, PILL_THUMB, LOGO_WEBP, PILL_WEBP, HERO_WEBP)

    private fun resource(name: String) =
        FixtureFile(name, requireNotNull(CampaignFixtures::class.java.classLoader?.getResource("campaign/$name")) { name }.readBytes(), "image/webp")

    /** A fresh, mutable spec; numbers are doubles, the way PostHog's maps carry them. */
    fun spec(rev: Int = 1, title: String = "Best podcasts for this IPL"): MutableMap<String, Any?> =
        mutableMapOf(
            "schema" to 1.0,
            "id" to ID,
            "rev" to rev.toDouble(),
            "startsAt" to "2027-03-14T00:00:00+05:30",
            "endsAt" to "2027-06-01T00:00:00+05:30",
            "entries" to mutableListOf("logo", "hero"),
            "logo" to
                mutableMapOf(
                    "still" to STILL.asset(),
                    "lottie" to LOTTIE.asset(),
                    "tint" to "theme",
                    "aspectRatio" to 7.58,
                    "loops" to 2.0,
                    "label" to mutableMapOf("en" to "boxlore, cricket season", "pt" to "boxlore, temporada de críquete"),
                    "tapHint" to mutableMapOf("en" to "See cricket picks"),
                ),
            "hero" to
                mutableMapOf(
                    "artwork" to HERO.asset().apply { put("focus", mutableMapOf("x" to 0.5, "y" to 0.45)) },
                    "seed" to "#1E6B3A",
                    "label" to mutableMapOf("en" to "Cricket season"),
                    "title" to mutableMapOf("en" to "Podcasts for cricket season"),
                    "body" to mutableMapOf("en" to "Shows to keep you company between overs."),
                    "cta" to mutableMapOf("en" to "See the picks"),
                ),
            "page" to
                mutableMapOf(
                    "url" to "https://boxlore.in/c/$ID/",
                    "presentation" to "fullscreen",
                    "title" to mutableMapOf("en" to title),
                ),
        )

    /** [spec] whose hero plays [lottie] [loops] times over its artwork. */
    /** [spec] whose hero draws only [show] (part names) over its art, with wide art focused at 0.7, 0.4. */
    fun withHeroParts(spec: MutableMap<String, Any?> = spec(), show: List<String>? = listOf("title", "button")): MutableMap<String, Any?> =
        spec.apply {
            section("hero")["show"] = show
            section("hero")["wideArtwork"] = HERO_WIDE.asset().apply { put("focus", mutableMapOf("x" to 0.7, "y" to 0.4)) }
        }

    fun withHeroAnimation(spec: MutableMap<String, Any?> = spec(), lottie: FixtureFile = HERO_LOTTIE, loops: Double = 2.0): MutableMap<String, Any?> =
        spec.apply { section("hero")["animation"] = mutableMapOf("lottie" to lottie.asset(), "loops" to loops) }

    /**
     * [spec] with an animated ART pill (with a thumbnail) and the hero [rules]; [listed] also puts
     * `pill` in its entries, so it shows from the start.
     */
    fun withPill(
        spec: MutableMap<String, Any?> = spec(),
        listed: Boolean = true,
        rules: Map<String, Any?> = emptyMap(),
    ): MutableMap<String, Any?> = spec.apply {
        if (listed) put("entries", (getValue("entries") as List<*>) + "pill")
        section("hero").putAll(rules)
        put(
            "pill",
            mutableMapOf(
                "layout" to "art",
                "label" to mutableMapOf("en" to "boxlore's year one, as a story"),
                "edgeColor" to "#120B18",
                "art" to mutableMapOf("still" to PILL_STILL.asset(), "lottie" to PILL_LOTTIE.asset(), "aspectRatio" to 5.0),
                "thumbnail" to mutableMapOf("still" to PILL_THUMB.asset()),
            ),
        )
    }

    /**
     * [spec] with animated WebPs beside the logo's Lottie, as the hero's animation and beside the pill
     * art's Lottie; the logo and the strip take the WebPs' shapes. [logo], [hero] and [pill] replace them.
     */
    fun withWebp(
        spec: MutableMap<String, Any?> = withPill(),
        logo: FixtureFile = LOGO_WEBP,
        hero: FixtureFile = HERO_WEBP,
        pill: FixtureFile = PILL_WEBP,
    ): MutableMap<String, Any?> = spec.apply {
        section("logo").apply {
            put("animatedWebp", logo.asset())
            put("aspectRatio", 20.0 / 3)
        }
        section("hero")["animation"] = mutableMapOf("animatedWebp" to hero.asset(), "loops" to 2.0)
        section("pill").section("art")["animatedWebp"] = pill.asset()
    }

    /** [payload] as another campaign: [OTHER_ID], and its files under that id. */
    @Suppress("UNCHECKED_CAST")
    fun otherCampaign(payload: MutableMap<String, Any?>): MutableMap<String, Any?> = renamed(payload) as MutableMap<String, Any?>

    private fun renamed(value: Any?): Any? = when (value) {
        is String -> value.replace(ID, OTHER_ID)
        is Map<*, *> -> value.entries.associateTo(mutableMapOf<String, Any?>()) { (key, item) -> key as String to renamed(item) }
        is List<*> -> value.map(::renamed).toMutableList()
        else -> value
    }

    @Suppress("UNCHECKED_CAST")
    fun MutableMap<String, Any?>.section(key: String): MutableMap<String, Any?> = getValue(key) as MutableMap<String, Any?>

    /** [payload] read as a variant of the flag by this build. */
    fun read(payload: Any?, versionCode: Int = VERSION_CODE): CampaignFlagRead = CampaignFlagRead.interpret("ipl_2027_in", payload, versionCode)

    fun valid(payload: Any? = spec()): CampaignFlagRead.Valid = read(payload) as CampaignFlagRead.Valid
}
