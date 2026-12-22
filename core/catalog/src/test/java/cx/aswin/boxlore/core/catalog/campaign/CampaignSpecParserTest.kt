package cx.aswin.boxlore.core.catalog.campaign

import cx.aswin.boxlore.core.catalog.campaign.CampaignFixtures.read
import cx.aswin.boxlore.core.catalog.campaign.CampaignFixtures.section
import cx.aswin.boxlore.core.catalog.campaign.CampaignFixtures.spec
import cx.aswin.boxlore.core.catalog.campaign.CampaignFixtures.valid
import cx.aswin.boxlore.core.catalog.campaign.CampaignFixtures.withHeroAnimation
import cx.aswin.boxlore.core.catalog.campaign.CampaignFixtures.withPill
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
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
            assertEquals(CampaignSpec.MAX_SPREAD_HOURS, spreadHours, "absent spreadHours keeps the full spread")
        }
        assertEquals(listOf(0, 12), listOf(0.0, 12.0).map { hours -> valid(spec().apply { put("spreadHours", hours) }).spec.spreadHours })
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
                    section("page")["opensIn"] = "tab"
                    section("hero")["position"] = "middle"
                    section("logo")["tint"] = "sparkle"
                },
            ).spec

        assertEquals(setOf(CampaignEntry.LOGO, CampaignEntry.HERO), parsed.entries)
        assertEquals(CampaignPresentation.FULLSCREEN, parsed.page.presentation)
        assertEquals(CampaignOpensIn.APP, parsed.page.opensIn)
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
    fun theHeroDrawsEveryPartUnlessShowNamesThemAndStillNeedsItsWords() {
        fun parts(show: Any?) = valid(spec().apply { section("hero")["show"] = show }).spec.hero!!.show

        assertEquals(CampaignHeroPart.ALL, valid(spec()).spec.hero!!.show, "absent: today's card")
        assertEquals(CampaignHeroPart.ALL, parts(null), "null counts as absent")
        assertEquals(emptySet<CampaignHeroPart>(), parts(emptyList<String>()), "the art alone")
        assertEquals(setOf(CampaignHeroPart.TITLE, CampaignHeroPart.BUTTON), parts(listOf("title", "button", "button", "sparkles")), "unknown names are dropped")
        assertEquals(CampaignHeroPart.ALL, parts(listOf("label", "title", "body", "button", "scrim")))
        assertEquals(CampaignRejectReason.INVALID_PAYLOAD, rejectedWith { section("hero")["show"] = "title" })
        assertEquals(CampaignRejectReason.INVALID_PAYLOAD, rejectedWith { section("hero")["show"] = listOf(1.0) })
        // Words that aren't drawn are still read aloud, so a card without them still needs them.
        assertEquals(
            CampaignRejectReason.INVALID_PAYLOAD,
            rejectedWith {
                section("hero")["show"] = emptyList<String>()
                section("hero").remove("title")
            },
        )
    }

    @Test
    fun theHeroMayCarryWideArtUnderItsOwnFolderCountedWithTheOtherFiles() {
        val hero = valid(CampaignFixtures.withHeroParts()).spec
        assertEquals(CampaignFixtures.HERO_WIDE.sha256, hero.hero!!.wideArtwork!!.sha256)
        assertEquals(CampaignFocus(0.7, 0.4), hero.hero!!.wideFocus)
        assertTrue(hero.assets.any { it.sha256 == CampaignFixtures.HERO_WIDE.sha256 }, "downloaded with the rest")
        assertNull(valid(spec()).spec.hero!!.wideArtwork)
        assertEquals(CampaignFocus.CENTER, valid(CampaignFixtures.withHeroParts().apply { section("hero").section("wideArtwork").remove("focus") }).spec.hero!!.wideFocus)

        listOf<MutableMap<String, Any?>.() -> Unit>(
            { section("hero").section("wideArtwork")["url"] = "https://boxlore.in/c/${CampaignFixtures.OTHER_ID}/assets/hero-wide" },
            { section("hero").section("wideArtwork")["bytes"] = (CampaignSpecParser.MAX_HERO_ART_BYTES + 1).toDouble() },
            { section("hero").section("wideArtwork")["sha256"] = CampaignFixtures.HERO.sha256 },
            { section("hero").section("wideArtwork")["focus"] = mapOf("y" to 1.5) },
            { section("hero")["wideArtwork"] = "hero-wide.webp" },
        ).forEach { change -> assertEquals(CampaignRejectReason.INVALID_PAYLOAD, rejected(CampaignFixtures.withHeroParts().apply(change))) }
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
            { put("spreadHours", 13.0) },
            { put("spreadHours", -1.0) },
            { put("spreadHours", 1.5) },
            { put("spreadHours", "6") },
            { put("spreadHours", null) },
            { section("logo").remove("still") },
            { section("logo")["aspectRatio"] = 1.9 },
            { section("logo")["aspectRatio"] = 8.1 },
            { section("logo")["loops"] = (CampaignLoops.MAX + 1).toDouble() },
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

        // The logo's tap hint is optional, but one that is sent follows the same rules.
        assertNull(valid(spec().apply { section("logo").remove("tapHint") }).spec.logo!!.tapHint)
        assertEquals(CampaignRejectReason.INVALID_PAYLOAD, rejectedWith { section("logo")["tapHint"] = mapOf("en" to " ") })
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
    fun aPageThatOpensInTheBrowserMayBeAnyHttpsAddressWhileTheAppFrameStaysOnBoxlore() {
        fun page(url: String, opensIn: String?): MutableMap<String, Any?> =
            spec().apply {
                section("page")["url"] = url
                opensIn?.let { section("page")["opensIn"] = it }
            }

        assertEquals(CampaignOpensIn.APP, valid().spec.page.opensIn, "absent opens in the app")
        listOf(
            "https://www.example.com/season?utm_source=boxlore&utm_medium=hero#live",
            "https://play.google.com/store/apps/details?id=cx.aswin.boxlore",
            "https://example.com:8443/a%20b",
            "https://boxlore.in/yearinreview/",
        ).forEach { url ->
            val parsed = valid(page(url, "browser")).spec.page
            assertEquals(url, parsed.url)
            assertEquals(CampaignOpensIn.BROWSER, parsed.opensIn)
        }
        listOf(
            "http://example.com/season",
            "HTTPS://example.com/season",
            "https://user@example.com/season",
            "https://boxlore.in@evil.example/season",
            "https:/example.com/season",
            "https:example.com",
            "https:///season",
            "https://exa mple.com/season",
            "https://example.com/sea\\son",
            "https://example.com/\u0007",
            "intent://season#Intent;scheme=https;end",
            "javascript:alert(1)",
            "market://details?id=cx.aswin.boxlore",
            "https://example.com/" + "a".repeat(512),
        ).forEach { url ->
            assertEquals(CampaignRejectReason.INVALID_PAYLOAD, rejected(page(url, "browser")), url)
        }
        // Only the browser opens other addresses: absent, app and unknown values open in the app.
        listOf(null, "app", "tab").forEach { opensIn ->
            assertEquals(CampaignRejectReason.INVALID_PAYLOAD, rejected(page("https://example.com/season", opensIn)), "$opensIn")
        }
        assertEquals(CampaignRejectReason.INVALID_PAYLOAD, rejectedWith { section("page")["opensIn"] = 1.0 })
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
        // The hero's animation and both of the pill art's at their 500 KB, so the hero artwork tips the total; every file counts.
        fun withSizes(logoWebp: Int) = withHeroAnimation(withPill()).apply {
            section("hero").section("artwork")["bytes"] = CampaignSpecParser.MAX_HERO_ART_BYTES.toDouble()
            section("logo")["animatedWebp"] = CampaignFixtures.LOGO_WEBP.asset().apply { put("bytes", logoWebp.toDouble()) }
            section("hero").section("animation").section("lottie")["bytes"] = CampaignSpecParser.MAX_ART_LOTTIE_BYTES.toDouble()
            section("pill").section("art").section("lottie")["bytes"] = CampaignSpecParser.MAX_ART_LOTTIE_BYTES.toDouble()
            section("pill").section("art")["dark"] = mapOf(
                "still" to CampaignFixtures.file("pill-art-dark", "image/webp").asset(),
                "lottie" to CampaignFixtures.file("pill-motion-dark").asset().apply { put("bytes", CampaignSpecParser.MAX_ART_LOTTIE_BYTES.toDouble()) },
            )
        }
        val atCap = CampaignSpecParser.MAX_TOTAL_ASSET_BYTES - (valid(withSizes(logoWebp = 1)).spec.assets.sumOf { it.bytes } - 1)

        assertInstanceOf(CampaignFlagRead.Valid::class.java, read(withSizes(logoWebp = atCap)))
        assertEquals(CampaignRejectReason.INVALID_PAYLOAD, rejected(withSizes(logoWebp = atCap + 1)))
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
        for ((sent, plays) in listOf(CampaignLoops.MAX.toDouble() to CampaignLoops.MAX, "forever" to CampaignLoops.FOREVER)) {
            assertEquals(plays, valid(withHeroAnimation().apply { section("hero").section("animation")["loops"] = sent }).spec.hero!!.animation!!.loops)
            assertEquals(plays, valid(spec().apply { section("logo")["loops"] = sent }).spec.logo!!.loops)
            assertEquals(plays, valid(withPill().apply { section("pill")["loops"] = sent }).spec.pill!!.loops)
        }

        fun brokenAnimation(change: MutableMap<String, Any?>.() -> Unit) = rejected(withHeroAnimation().apply { section("hero").section("animation").change() })
        assertEquals(CampaignRejectReason.INVALID_PAYLOAD, brokenAnimation { put("loops", 0.0) })
        assertEquals(CampaignRejectReason.INVALID_PAYLOAD, brokenAnimation { put("loops", "always") })
        assertEquals(CampaignRejectReason.INVALID_PAYLOAD, brokenAnimation { remove("lottie") })
        assertEquals(CampaignRejectReason.INVALID_PAYLOAD, brokenAnimation { section("lottie")["bytes"] = (CampaignSpecParser.MAX_ART_LOTTIE_BYTES + 1).toDouble() })
        assertEquals(CampaignRejectReason.INVALID_PAYLOAD, brokenAnimation { section("lottie")["url"] = "https://boxlore.in/c/other-one/motion.json" })
        assertEquals(CampaignRejectReason.INVALID_PAYLOAD, brokenAnimation { section("lottie")["sha256"] = CampaignFixtures.HERO.sha256 })
        assertEquals(CampaignRejectReason.INVALID_PAYLOAD, rejected(spec().apply { section("hero")["animation"] = "yes" }))
    }

    @Test
    fun anAnimatedWebpTakesTheLottiesPlaceOnEverySurfaceAndOnlyItIsDownloaded() {
        fun CampaignFixtures.FixtureFile.asImage() = CampaignAsset(url, sha256, bytes.size, CampaignAssetKind.IMAGE)
        val darkWebp = CampaignFixtures.file("logo-dark-motion", "image/webp")
        val pillDarkWebp = CampaignFixtures.file("pill-dark-motion", "image/webp")
        val payload = CampaignFixtures.withWebp().apply {
            section("logo").apply {
                put("tint", "none")
                put("dark", mutableMapOf("still" to CampaignFixtures.DARK_STILL.asset(), "animatedWebp" to darkWebp.asset()))
            }
            // A payload for older builds keeps the hero's Lottie beside the WebP; this build skips it.
            section("hero").section("animation")["lottie"] = CampaignFixtures.HERO_LOTTIE.asset()
            section("pill").section("art")["dark"] = mutableMapOf("still" to CampaignFixtures.file("pill-art-dark", "image/webp").asset(), "animatedWebp" to pillDarkWebp.asset())
            section("pill").section("thumbnail")["animatedWebp"] = CampaignFixtures.file("thumb-motion", "image/webp").asset()
        }
        with(valid(payload).spec) {
            assertEquals(CampaignLogoArt(CampaignFixtures.STILL.asImage(), lottie = null, animatedWebp = CampaignFixtures.LOGO_WEBP.asImage()), logo!!.light)
            assertEquals(darkWebp.sha256, logo!!.dark!!.animatedWebp?.sha256)
            assertEquals(CampaignHeroAnimation(lottie = null, loops = 2, animatedWebp = CampaignFixtures.HERO_WEBP.asImage()), hero!!.animation)
            assertEquals(listOf(CampaignFixtures.PILL_WEBP, pillDarkWebp).map { it.sha256 }, pill!!.animatedWebps.map { it.sha256 })
            assertNull(pill!!.art!!.light.lottie, "the strip's Lottie gives way to its WebP")
            assertNull(pill!!.thumbnail!!.light.animatedWebp, "the thumbnail never has one")
            val downloads = assets.map { it.sha256 }
            assertTrue(downloads.containsAll(listOf(CampaignFixtures.LOGO_WEBP, darkWebp, CampaignFixtures.HERO_WEBP, CampaignFixtures.PILL_WEBP, pillDarkWebp).map { it.sha256 }))
            assertTrue(listOf(CampaignFixtures.LOTTIE, CampaignFixtures.HERO_LOTTIE, CampaignFixtures.PILL_LOTTIE).none { it.sha256 in downloads }, "no Lottie a WebP replaces is downloaded")
        }
        assertNull(valid(CampaignFixtures.withWebp().apply { section("logo")["tint"] = "sparkle" }).spec.logo!!.light.animatedWebp, "an unknown tint draws the still")

        // Each WebP may be 500 KB; one byte more refuses the spec.
        fun sized(bytes: Int, at: MutableMap<String, Any?>.() -> MutableMap<String, Any?>) = CampaignFixtures.withWebp().apply { at()["bytes"] = bytes.toDouble() }
        val surfaces = listOf<MutableMap<String, Any?>.() -> MutableMap<String, Any?>>(
            { section("logo").section("animatedWebp") },
            { section("hero").section("animation").section("animatedWebp") },
            { section("pill").section("art").section("animatedWebp") },
        )
        for (surface in surfaces) {
            assertInstanceOf(CampaignFlagRead.Valid::class.java, read(sized(CampaignSpecParser.MAX_ANIMATED_WEBP_BYTES, surface)))
            assertEquals(CampaignRejectReason.INVALID_PAYLOAD, rejected(sized(CampaignSpecParser.MAX_ANIMATED_WEBP_BYTES + 1, surface)))
        }
        assertEquals(CampaignRejectReason.INVALID_PAYLOAD, rejected(CampaignFixtures.withWebp().apply { section("hero").section("animation").remove("animatedWebp") }), "a hero animation needs a file")
        assertEquals(CampaignRejectReason.INVALID_PAYLOAD, rejected(CampaignFixtures.withWebp().apply { section("hero").section("animation").section("animatedWebp")["url"] = "https://boxlore.in/c/other-one/hero.webp" }))
    }

    @Test
    fun aLottieAWebpReplacesNeverCountsTowardTheTotalCap() {
        // The logo's, the hero's and the strip's WebPs at nearly a third of the total each; the hero artwork fills the rest.
        val webp = (CampaignSpecParser.MAX_TOTAL_ASSET_BYTES / 3 - 12 * 1024).toDouble()
        fun atCap(heroArt: Int) = CampaignFixtures.withWebp().apply {
            section("hero").section("artwork")["bytes"] = heroArt.toDouble()
            section("logo").section("animatedWebp")["bytes"] = webp
            section("hero").section("animation").section("animatedWebp")["bytes"] = webp
            section("pill").section("art").section("animatedWebp")["bytes"] = webp
        }
        val fill = CampaignSpecParser.MAX_TOTAL_ASSET_BYTES - (valid(atCap(heroArt = 1)).spec.assets.sumOf { it.bytes } - 1)
        assertInstanceOf(CampaignFlagRead.Valid::class.java, read(atCap(fill)))
        assertEquals(CampaignRejectReason.INVALID_PAYLOAD, rejected(atCap(fill + 1)))
        val withLotties = atCap(fill).apply {
            section("hero").section("animation")["lottie"] = CampaignFixtures.HERO_LOTTIE.asset().apply { put("bytes", CampaignSpecParser.MAX_ART_LOTTIE_BYTES.toDouble()) }
            section("pill").section("art").section("lottie")["bytes"] = CampaignSpecParser.MAX_ART_LOTTIE_BYTES.toDouble()
        }
        assertEquals(CampaignSpecParser.MAX_TOTAL_ASSET_BYTES.toLong(), valid(withLotties).spec.assets.sumOf { it.bytes.toLong() }, "only what is fetched counts")
    }

    @Test
    fun thePillAndTheHeroRulesReadWithTheirDefaultsAndThePillOnlyWhenSomethingShowsIt() {
        with(valid(withPill()).spec) {
            assertEquals(setOf(CampaignEntry.LOGO, CampaignEntry.HERO, CampaignEntry.PILL), entries)
            assertEquals(CampaignHeroRules(maxSessions = 5, afterOpen = CampaignHeroOutcome.END, afterCap = CampaignHeroOutcome.HIDE, onClose = CampaignHeroOutcome.HIDE), hero!!.rules)
            val pill = pill!!
            assertEquals(CampaignPillLayout.ART, pill.layout)
            assertEquals(0x120B18, pill.edgeColor)
            assertEquals(listOf(0.10, 0.90, 5.0), listOf(pill.art!!.safeStart, pill.art!!.safeEnd, pill.art!!.aspectRatio))
            assertEquals(1, pill.loops)
            assertTrue(assets.map { it.sha256 }.containsAll(listOf(CampaignFixtures.PILL_STILL, CampaignFixtures.PILL_LOTTIE, CampaignFixtures.PILL_THUMB).map { it.sha256 }))
        }
        val rules = mapOf("maxSessions" to 3.0, "afterOpen" to "pill", "afterCap" to "end", "onClose" to "pill")
        assertEquals(
            CampaignHeroRules(3, CampaignHeroOutcome.PILL, CampaignHeroOutcome.END, CampaignHeroOutcome.PILL),
            valid(withPill(listed = false, rules = rules)).spec.hero!!.rules,
        )
        assertTrue(valid(withPill(listed = false, rules = mapOf("onClose" to "pill"))).spec.pill != null, "a hero rule that turns into the pill reads it")
        with(valid(withPill(listed = false)).spec) {
            assertNull(pill, "a pill nothing shows is not read")
            assertTrue(assets.none { it.sha256 == CampaignFixtures.PILL_STILL.sha256 }, "nor downloaded")
        }
        val pillOnly = valid(
            withPill().apply {
            put("entries", listOf("pill"))
            remove("hero")
            remove("logo")
        }
        ).spec
        assertEquals(setOf(CampaignEntry.PILL), pillOnly.entries)
        val compact = valid(
            withPill().apply {
            section("pill").putAll(mapOf("layout" to "compact", "title" to mapOf("en" to "boxlore's year one"), "subtitle" to mapOf("en" to "A two-minute story")))
            section("pill").remove("art")
            section("pill").remove("edgeColor")
        }
        ).spec.pill!!
        assertEquals(CampaignPillLayout.COMPACT, compact.layout)
        assertNull(compact.art)
    }

    @Test
    fun everyBrokenPillOrHeroRuleRejectsTheWholeSpec() {
        fun pill(change: MutableMap<String, Any?>.() -> Unit): MutableMap<String, Any?>.() -> Unit = { section("pill").change() }
        listOf<MutableMap<String, Any?>.() -> Unit>(
            { section("hero")["maxSessions"] = 0.0 },
            { section("hero")["maxSessions"] = 21.0 },
            { section("hero")["maxSessions"] = 2.5 },
            { section("hero")["afterOpen"] = "first" },
            { section("hero")["afterCap"] = "hidden" },
            { section("hero")["onClose"] = 1.0 },
            pill { put("layout", "wide") },
            pill { remove("label") },
            pill { put("label", mapOf("en" to "x".repeat(81))) },
            pill { put("actionLabel", mapOf("en" to "x".repeat(25))) },
            pill { put("title", mapOf("en" to "boxlore's\nyear one")) },
            pill { put("subtitle", mapOf("en" to "x".repeat(49))) },
            pill { remove("edgeColor") },
            pill { put("edgeColor", "#FFF") },
            pill { put("textColor", "white") },
            pill { remove("art") },
            pill { section("art")["aspectRatio"] = 1.9 },
            pill { section("art")["safeStart"] = 0.04 },
            pill { section("art")["safeEnd"] = 0.05 },
            pill { section("art")["safeEnd"] = 1.1 },
            pill { section("art").section("still")["bytes"] = (40 * 1024 + 1).toDouble() },
            pill { section("art").section("lottie")["bytes"] = (500 * 1024 + 1).toDouble() },
            pill { section("thumbnail").section("still")["bytes"] = (20 * 1024 + 1).toDouble() },
            pill { section("thumbnail")["lottie"] = CampaignFixtures.file("thumb-motion").asset().apply { put("bytes", (60 * 1024 + 1).toDouble()) } },
            pill { put("loops", (CampaignLoops.MAX + 1).toDouble()) },
            pill {
                put("layout", "compact")
                remove("thumbnail")
                put("title", mapOf("en" to "boxlore's year one"))
            },
            pill { put("layout", "compact") },
        ).forEachIndexed { index, change ->
            assertInstanceOf(CampaignFlagRead.Invalid::class.java, read(withPill().apply(change)), "change $index")
        }
        assertInstanceOf(CampaignFlagRead.Valid::class.java, read(withPill().apply { section("pill").section("art")["safeStart"] = 0.05 }), "a safe area exactly 0.85 wide")
        assertEquals(CampaignRejectReason.INVALID_PAYLOAD, rejected(withPill(listed = false, rules = mapOf("afterCap" to "pill")).apply { remove("pill") }), "a pill rule needs a pill")
    }

    @Test
    fun pillStillsKeepTheirPixelRules() {
        assertTrue(CampaignPillStills.artFits(1080, 216, 5.0), "3x a 72dp pill")
        assertTrue(CampaignPillStills.artFits(1090, 216, 5.0), "within 1% of its shape")
        assertFalse(CampaignPillStills.artFits(1000, 200, 5.0), "too short")
        assertFalse(CampaignPillStills.artFits(2100, 420, 5.0), "too wide")
        assertFalse(CampaignPillStills.artFits(1200, 216, 5.0), "another shape")
        assertTrue(CampaignPillStills.thumbnailFits(168, 169))
        assertFalse(CampaignPillStills.thumbnailFits(160, 160), "too small")
        assertFalse(CampaignPillStills.thumbnailFits(200, 180), "not square")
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
