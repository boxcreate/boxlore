package cx.aswin.boxlore.core.catalog.campaign

import java.security.MessageDigest

/** A valid schema 1 payload as PostHog's maps carry it, with real file bytes behind every hash. */
internal object CampaignFixtures {
    const val ID = "ipl-2027"
    const val VERSION_CODE = 40

    /** 2027-03-14T00:00:00+05:30 and 2027-06-01T00:00:00+05:30. */
    const val STARTS_AT_MS = 1_804_962_600_000L
    const val ENDS_AT_MS = 1_811_788_200_000L

    val STILL = file("still-light", "image/webp")
    val LOTTIE = file("lottie-light", "application/json")
    val DARK_STILL = file("still-dark", "image/png")
    val HERO = file("hero-art", "image/webp")

    data class FixtureFile(val name: String, val bytes: ByteArray, val contentType: String) {
        val sha256: String get() = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        val url: String get() = "https://boxlore.in/c/$ID/assets/$name"

        fun asset(): MutableMap<String, Any?> = mutableMapOf("url" to url, "sha256" to sha256, "bytes" to bytes.size.toDouble())
    }

    fun file(name: String, contentType: String = "application/json") = FixtureFile(name, "$name:${"x".repeat(64)}".toByteArray(), contentType)

    val ALL_FILES = listOf(STILL, LOTTIE, DARK_STILL, HERO)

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

    @Suppress("UNCHECKED_CAST")
    fun MutableMap<String, Any?>.section(key: String): MutableMap<String, Any?> = getValue(key) as MutableMap<String, Any?>

    /** [payload] read as a variant of the flag by this build. */
    fun read(payload: Any?, versionCode: Int = VERSION_CODE): CampaignFlagRead = CampaignFlagRead.interpret("ipl_2027_in", payload, versionCode)

    fun valid(payload: Any? = spec()): CampaignFlagRead.Valid = read(payload) as CampaignFlagRead.Valid
}
