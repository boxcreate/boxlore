package cx.aswin.boxlore.core.catalog.campaign

import cx.aswin.boxlore.core.catalog.campaign.CampaignFixtures.read
import cx.aswin.boxlore.core.catalog.campaign.CampaignFixtures.section
import cx.aswin.boxlore.core.catalog.campaign.CampaignFixtures.spec
import cx.aswin.boxlore.core.catalog.campaign.CampaignFixtures.valid
import cx.aswin.boxlore.core.catalog.campaign.CampaignFixtures.withHeroAnimation
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Schema 1: the envelope, every rule that rejects a whole spec, every fallback, and the digest. */
class CampaignSpecParserTest {
    private fun rejected(payload: Any?): CampaignRejectReason = (read(payload) as CampaignFlagRead.Invalid).reason

    private fun rejectedWith(change: MutableMap<String, Any?>.() -> Unit): CampaignRejectReason = rejected(spec().apply(change))

    private fun asJsonString(value: Any?): String = toJson(value).toString()

    private fun toJson(value: Any?): JsonElement = CampaignJson.toElement(value)!!

    @Test
    fun aValidPayloadReadsTheSameAsAMapAndAsAJsonString() {
        val fromMap = valid(spec())
        val fromString = valid(asJsonString(spec()))

        assertEquals(fromMap.digest, fromString.digest)
        assertEquals(fromMap.spec, fromString.spec)
        with(fromMap.spec) {
            assertEquals(CampaignFixtures.ID, id)
            assertEquals(1, rev)
            assertEquals(CampaignFixtures.STARTS_AT_MS, startsAtMs)
            assertEquals(CampaignFixtures.ENDS_AT_MS, endsAtMs)
            assertEquals(setOf(CampaignEntry.LOGO, CampaignEntry.HERO), entries)
            assertEquals(listOf(CampaignFixtures.STILL, CampaignFixtures.LOTTIE, CampaignFixtures.HERO).map { it.sha256 }, assets.map { it.sha256 })
            assertEquals(0x1E6B3A, hero!!.seed)
            assertEquals(CampaignFocus(0.5, 0.45), hero!!.focus)
            assertEquals(CampaignHeroPosition.FIRST, hero!!.position)
        }
    }

    @Test
    fun theDigestIgnoresKeyOrderWhitespaceAndNumberSpelling() {
        val compact = asJsonString(spec())
        val reordered = Json.parseToJsonElement(compact).let { element ->
            JsonObject((element as JsonObject).entries.reversed().associate { it.key to it.value })
        }
        val spaced = Json { prettyPrint = true }.encodeToString(JsonElement.serializer(), reordered)
            .replace("\"rev\": 1", "\"rev\": 1.0")

        assertEquals(valid(compact).digest, valid(spaced).digest)
        assertNotEquals(valid(spec()).digest, valid(spec(title = "Another title")).digest)
    }

    @Test
    fun alternatesUseTheFirstSpecThisBuildCanUse() {
        val future = spec().apply {
            put("schema", 2.0)
            put("id", "future-shape")
        }
        val newerBuild = spec(rev = 3).apply { put("minVersionCode", 99.0) }

        val chosen = valid(mapOf("alternates" to listOf(future, newerBuild, spec())))

        assertEquals(1, chosen.spec.rev)
        assertEquals(valid(spec()).digest, chosen.digest)
    }

    @Test
    fun aBrokenChosenAlternateRejectsWithoutFallingBackToAnOlderOne() {
        val broken = spec().apply { remove("page") }

        assertEquals(CampaignRejectReason.INVALID_PAYLOAD, rejected(mapOf("alternates" to listOf(broken, spec()))))
    }

    @Test
    fun aMalformedEnvelopeIsRejected() {
        assertEquals(CampaignRejectReason.INVALID_PAYLOAD, rejected(mapOf("alternates" to emptyList<Any>())))
        assertEquals(CampaignRejectReason.INVALID_PAYLOAD, rejected(mapOf("alternates" to List(4) { spec() })))
        assertEquals(CampaignRejectReason.INVALID_PAYLOAD, rejected(mapOf("alternates" to listOf("not a spec"))))
        assertEquals(CampaignRejectReason.INVALID_PAYLOAD, rejected("not json"))
        assertEquals(CampaignRejectReason.INVALID_PAYLOAD, rejected(listOf(spec())))
    }

    @Test
    fun anUnknownSchemaOrAnUnmetMinVersionCodeIsOffForThisBuildWithoutARejection() {
        assertEquals(CampaignFlagRead.NotForThisBuild, read(spec().apply { put("schema", 2.0) }))
        assertEquals(CampaignFlagRead.NotForThisBuild, read(spec().apply { remove("schema") }))
        assertEquals(CampaignFlagRead.NotForThisBuild, read(spec().apply { put("minVersionCode", 41.0) }))
        assertEquals(CampaignFlagRead.NotForThisBuild, read(asJsonString(spec()).replace("\"id\"", "\"minVersionCode\":41.0,\"id\"")))
        assertEquals(40, valid(spec().apply { put("minVersionCode", 40.0) }).spec.minVersionCode)
        // A minimum that isn't a whole number never skips: it is checked, and rejected.
        assertEquals(CampaignRejectReason.INVALID_PAYLOAD, rejectedWith { put("minVersionCode", 40.5) })
    }

    @Test
    fun unknownEnumValuesTakeTheirFallback() {
        val parsed =
            valid(
                spec().apply {
                    put("entries", listOf("logo", "hero", "banner"))
                    section("page")["presentation"] = "drawer"
                    section("hero")["position"] = "middle"
                    section("logo")["tint"] = "sparkle"
                },
            ).spec

        assertEquals(setOf(CampaignEntry.LOGO, CampaignEntry.HERO), parsed.entries)
        assertEquals(CampaignPresentation.FULLSCREEN, parsed.page.presentation)
        assertEquals(CampaignHeroPosition.FIRST, parsed.hero!!.position)
        assertEquals(CampaignLogoTint.THEME, parsed.logo!!.tint)
        assertNull(parsed.logo!!.light.lottie, "an unknown tint draws the still with the theme tint")
    }

    @Test
    fun knownEnumValuesAreKeptAndEveryPresentationOpensFullScreen() {
        val parsed =
            valid(
                spec().apply {
                    section("page")["presentation"] = "sheet"
                    section("hero")["position"] = "after_resume"
                    section("logo").apply {
                        put("tint", "none")
                        put("dark", mutableMapOf("still" to CampaignFixtures.DARK_STILL.asset()))
                    }
                },
            ).spec

        assertEquals(CampaignPresentation.SHEET, parsed.page.presentation)
        assertEquals(CampaignPresentation.FULLSCREEN, parsed.page.opensAs)
        assertEquals(CampaignHeroPosition.AFTER_RESUME, parsed.hero!!.position)
        assertEquals(CampaignFixtures.DARK_STILL.sha256, parsed.logo!!.dark!!.still.sha256)
    }

    @Test
    fun onlyTheListedEntriesAreReadAndASpecWithNoKnownEntryIsNotForThisBuild() {
        val heroOnly = valid(
            spec().apply {
            put("entries", listOf("hero"))
            section("logo").clear()
        }
        ).spec

        assertNull(heroOnly.logo)
        assertEquals(CampaignFlagRead.NotForThisBuild, read(spec().apply { put("entries", listOf("banner")) }))
        assertEquals(CampaignRejectReason.INVALID_PAYLOAD, rejectedWith { put("entries", emptyList<String>()) })
        assertEquals(CampaignRejectReason.INVALID_PAYLOAD, rejectedWith { remove("hero") })
    }

    @Test
    fun requiredFieldsAndShapesRejectTheWholeSpec() {
        listOf<MutableMap<String, Any?>.() -> Unit>(
            { remove("id") },
            { put("id", "No Caps") },
            { put("id", "ab") },
            { put("rev", 0.0) },
            { put("rev", 1.5) },
            { put("rev", "1") },
            { put("minVersionCode", 0.0) },
            { section("logo").remove("still") },
            { section("logo")["aspectRatio"] = 1.9 },
            { section("logo")["aspectRatio"] = 8.1 },
            { section("logo")["loops"] = 4.0 },
            { section("logo")["tint"] = "none" },
            { section("hero")["seed"] = "green" },
            { section("hero").section("artwork")["focus"] = mapOf("x" to 1.2) },
            { section("hero").remove("cta") },
        ).forEach { change -> assertEquals(CampaignRejectReason.INVALID_PAYLOAD, rejectedWith(change)) }
    }

    @Test
    fun textNeedsEnglishAValidLanguageAndStaysWithinItsLimitWithoutTruncation() {
        assertEquals(CampaignRejectReason.INVALID_PAYLOAD, rejectedWith { section("hero")["cta"] = mapOf("pt" to "Ver") })
        assertEquals(CampaignRejectReason.INVALID_PAYLOAD, rejectedWith { section("hero")["cta"] = mapOf("en" to "x".repeat(21)) })
        assertEquals(CampaignRejectReason.INVALID_PAYLOAD, rejectedWith { section("hero")["cta"] = mapOf("en" to " ") })
        assertEquals(CampaignRejectReason.INVALID_PAYLOAD, rejectedWith { section("hero")["cta"] = mapOf("en" to "Go", "not a tag" to "Go") })
        assertEquals(CampaignRejectReason.INVALID_PAYLOAD, rejectedWith { section("hero")["cta"] = mapOf("en" to "Go", "pt-BR" to "Ir", "pt-br" to "Vai") })
        assertEquals(CampaignRejectReason.INVALID_PAYLOAD, rejectedWith { section("hero")["cta"] = mapOf("en" to 3.0) })

        val atLimit = valid(spec().apply { section("hero")["cta"] = mapOf("en" to "x".repeat(20)) })
        assertEquals("x".repeat(20), atLimit.spec.hero!!.cta.resolve(null))
    }

    @Test
    fun controlAndBidiCharactersAreStrippedBeforeTheLimitIsChecked() {
        val sneaky = "\u202ESee\u0000 the\u2066 picks\u200F\n"
        val parsed = valid(spec().apply { section("hero")["cta"] = mapOf("en" to sneaky) }).spec

        assertEquals("See the picks", parsed.hero!!.cta.resolve(null))
    }

    @Test
    fun textFollowsTheAppLanguageThenItsBareLanguageThenEnglish() {
        val label = valid().spec.logo!!.label

        assertEquals("boxlore, temporada de críquete", label.resolve("pt-BR"))
        assertEquals("boxlore, temporada de críquete", label.resolve("PT"))
        assertEquals("boxlore, cricket season", label.resolve("de"))
        assertEquals("boxlore, cricket season", label.resolve(null))
    }

    @Test
    fun pageAddressesMayBeAnyPlainPageOnBoxlore() {
        listOf(
            "https://boxlore.in/c/ipl-2027/",
            "https://boxlore.in/yearinreview/",
            "https://boxlore.in/c/other-one/inner/page.html",
            "https://boxlore.in/",
        ).forEach { url ->
            assertEquals(url, valid(spec().apply { section("page")["url"] = url }).spec.page.url)
        }
        listOf(
            "http://boxlore.in/yearinreview/",
            "https://evil.example/yearinreview/",
            "https://assets.boxlore.in/c/ipl-2027/",
            "https://www.boxlore.in/yearinreview/",
            "https://boxlore.in:443/yearinreview/",
            "https://user@boxlore.in/yearinreview/",
            "https://boxlore.in/yearinreview/?utm=x",
            "https://boxlore.in/yearinreview/#top",
            "https://boxlore.in",
            "https://boxlore.in/../yearinreview/",
            "https://boxlore.in//yearinreview/",
            "https://boxlore.in/year%2Finreview/",
            "https://boxlore.in/" + "a".repeat(512),
        ).forEach { url ->
            assertEquals(CampaignRejectReason.INVALID_PAYLOAD, rejectedWith { section("page")["url"] = url }, url)
        }
    }

    @Test
    fun assetAddressesStayUnderTheCampaignOnAnAllowedHost() {
        val onAssetHost = "https://assets.boxlore.in/c/ipl-2027/assets/still-light"
        assertEquals(onAssetHost, valid(spec().apply { section("logo").section("still")["url"] = onAssetHost }).spec.logo!!.light.still.url)

        listOf(
            "https://cdn.example/c/ipl-2027/assets/still.webp",
            "http://boxlore.in/c/ipl-2027/assets/still.webp",
            "https://boxlore.in/c/other-one/still.webp",
            "https://boxlore.in/c/ipl-2027/../other/still.webp",
            "https://boxlore.in/c/ipl-2027/assets/still%2Ewebp",
            "https://boxlore.in/c/ipl-2027/assets/still.webp?v=2",
            "https://boxlore.in/c/ipl-2027/" + "a".repeat(512),
        ).forEach { url ->
            assertEquals(CampaignRejectReason.INVALID_PAYLOAD, rejectedWith { section("logo").section("still")["url"] = url }, url)
        }
    }

    @Test
    fun datesNeedAnOffsetAnEndAfterTheStartAndAtMost120Days() {
        assertEquals(CampaignRejectReason.INVALID_PAYLOAD, rejectedWith { put("startsAt", "2027-03-14T00:00:00") })
        assertEquals(CampaignRejectReason.INVALID_PAYLOAD, rejectedWith { put("endsAt", "2027-03-14T00:00:00+05:30") })
        assertEquals(CampaignRejectReason.INVALID_PAYLOAD, rejectedWith { put("endsAt", "2027-07-12T00:00:01+05:30") })
        // Years past epoch milliseconds, or a span that would overflow, are refused, not thrown or wrapped.
        assertEquals(CampaignRejectReason.INVALID_PAYLOAD, rejectedWith { put("startsAt", "+999999999-01-01T00:00:00Z") })
        assertEquals(
            CampaignRejectReason.INVALID_PAYLOAD,
            rejectedWith {
                put("startsAt", "-292000000-01-01T00:00:00Z")
                put("endsAt", "+292000000-01-01T00:00:00Z")
            },
        )
        assertEquals(
            CampaignFixtures.STARTS_AT_MS + CampaignSpecParser.MAX_SPAN_MS,
            valid(spec().apply { put("endsAt", "2027-07-12T00:00:00+05:30") }).spec.endsAtMs,
        )
    }

    @Test
    fun hashesAndSizesFollowTheRules() {
        assertEquals(CampaignRejectReason.INVALID_PAYLOAD, rejectedWith { section("logo").section("still")["sha256"] = "ABC" })
        assertEquals(CampaignRejectReason.INVALID_PAYLOAD, rejectedWith { section("logo").section("still")["sha256"] = "F".repeat(64) })
        assertEquals(CampaignRejectReason.INVALID_PAYLOAD, rejectedWith { section("logo").section("still")["bytes"] = 0.0 })
        assertEquals(
            CampaignRejectReason.INVALID_PAYLOAD,
            rejectedWith { section("logo").section("still")["bytes"] = (CampaignSpecParser.MAX_STILL_BYTES + 1).toDouble() },
        )
        assertEquals(
            CampaignRejectReason.INVALID_PAYLOAD,
            rejectedWith { section("logo").section("lottie")["sha256"] = CampaignFixtures.STILL.sha256 },
        )
    }

    @Test
    fun allFilesTogetherStayWithinTheTotalCap() {
        fun withSizes(lottie: Int, hero: Int) = withHeroAnimation().apply {
            section("logo").section("lottie")["bytes"] = lottie.toDouble()
            section("hero").section("animation").section("lottie")["bytes"] = CampaignSpecParser.MAX_LOTTIE_BYTES.toDouble()
            section("hero").section("artwork")["bytes"] = hero.toDouble()
            section("logo").section("still")["bytes"] = CampaignSpecParser.MAX_STILL_BYTES.toDouble()
            section("logo")["tint"] = "none"
            section("logo")["dark"] = mapOf(
                "still" to CampaignFixtures.DARK_STILL.asset().apply { put("bytes", CampaignSpecParser.MAX_STILL_BYTES.toDouble()) },
                "lottie" to CampaignFixtures.file("lottie-dark").asset().apply { put("bytes", CampaignSpecParser.MAX_LOTTIE_BYTES.toDouble()) },
            )
        }
        // The hero animation counts too: two logo stills, the dark logo animation and the hero's.
        val atCap = CampaignSpecParser.MAX_TOTAL_ASSET_BYTES - 2 * CampaignSpecParser.MAX_STILL_BYTES - 2 * CampaignSpecParser.MAX_LOTTIE_BYTES

        assertInstanceOf(CampaignFlagRead.Valid::class.java, read(withSizes(lottie = CampaignSpecParser.MAX_LOTTIE_BYTES, hero = atCap - CampaignSpecParser.MAX_LOTTIE_BYTES)))
        assertEquals(CampaignRejectReason.INVALID_PAYLOAD, rejected(withSizes(lottie = CampaignSpecParser.MAX_LOTTIE_BYTES, hero = atCap - CampaignSpecParser.MAX_LOTTIE_BYTES + 1)))
    }

    @Test
    fun theHeroAnimationIsOptionalAndAnyBrokenRuleInItRejectsTheWholeSpec() {
        assertNull(valid().spec.hero!!.animation, "without one, the hero draws its still")
        with(valid(withHeroAnimation()).spec) {
            val lottie = CampaignFixtures.HERO_LOTTIE
            assertEquals(
                CampaignHeroAnimation(CampaignAsset(lottie.url, lottie.sha256, lottie.bytes.size, CampaignAssetKind.LOTTIE), loops = 2),
                hero!!.animation,
            )
            assertEquals(listOf(CampaignFixtures.STILL, CampaignFixtures.LOTTIE, CampaignFixtures.HERO, lottie).map { it.sha256 }, assets.map { it.sha256 })
        }
        assertEquals(1, valid(withHeroAnimation().apply { section("hero").section("animation").remove("loops") }).spec.hero!!.animation!!.loops)

        fun brokenAnimation(change: MutableMap<String, Any?>.() -> Unit) = rejected(withHeroAnimation().apply { section("hero").section("animation").change() })
        assertEquals(CampaignRejectReason.INVALID_PAYLOAD, brokenAnimation { put("loops", 0.0) })
        assertEquals(CampaignRejectReason.INVALID_PAYLOAD, brokenAnimation { put("loops", 4.0) })
        assertEquals(CampaignRejectReason.INVALID_PAYLOAD, brokenAnimation { remove("lottie") })
        assertEquals(CampaignRejectReason.INVALID_PAYLOAD, brokenAnimation { section("lottie")["bytes"] = (CampaignSpecParser.MAX_LOTTIE_BYTES + 1).toDouble() })
        assertEquals(CampaignRejectReason.INVALID_PAYLOAD, brokenAnimation { section("lottie")["url"] = "https://boxlore.in/c/other-one/motion.json" })
        assertEquals(CampaignRejectReason.INVALID_PAYLOAD, brokenAnimation { section("lottie")["sha256"] = CampaignFixtures.HERO.sha256 })
        assertEquals(CampaignRejectReason.INVALID_PAYLOAD, rejected(spec().apply { section("hero")["animation"] = "yes" }))
    }

    @Test
    fun aPayloadOver8KbIsTooBig() {
        val padded = spec().apply { put("notes", "x".repeat(CampaignFlagRead.MAX_PAYLOAD_BYTES)) }

        assertEquals(CampaignRejectReason.TOO_BIG, rejected(padded))
        assertEquals(CampaignRejectReason.TOO_BIG, rejected(asJsonString(padded)))
    }

    @Test
    fun unknownKeysAreIgnoredButCountTowardTheDigest() {
        val withExtra = valid(
            spec().apply {
            put("theme", "green")
            section("page")["subtitle"] = "Later"
        }
        )

        assertEquals(valid().spec, withExtra.spec)
        assertNotEquals(valid().digest, withExtra.digest)
        assertTrue(JsonPrimitive("green").toString() in withExtra.json)
    }
}
