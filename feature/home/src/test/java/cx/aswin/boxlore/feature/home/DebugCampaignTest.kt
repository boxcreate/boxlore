package cx.aswin.boxlore.feature.home

import cx.aswin.boxlore.core.catalog.campaign.CampaignArtCheck
import cx.aswin.boxlore.core.catalog.campaign.CampaignAssetStore
import cx.aswin.boxlore.core.catalog.campaign.CampaignFetchResult
import cx.aswin.boxlore.core.catalog.campaign.CampaignFlagRead
import cx.aswin.boxlore.core.catalog.campaign.CampaignHeroAnimation
import cx.aswin.boxlore.core.catalog.campaign.CampaignHeroOutcome
import cx.aswin.boxlore.core.catalog.campaign.CampaignListener
import cx.aswin.boxlore.core.catalog.campaign.CampaignProbe
import cx.aswin.boxlore.core.catalog.campaign.CampaignRecord
import cx.aswin.boxlore.core.catalog.campaign.CampaignRejectReason
import cx.aswin.boxlore.core.catalog.campaign.CampaignRejection
import cx.aswin.boxlore.core.catalog.campaign.CampaignRepository
import cx.aswin.boxlore.core.catalog.campaign.CampaignSpecKey
import cx.aswin.boxlore.core.catalog.campaign.CampaignSpot
import cx.aswin.boxlore.core.catalog.campaign.CampaignSpots
import cx.aswin.boxlore.core.catalog.campaign.CampaignState
import cx.aswin.boxlore.core.catalog.campaign.CampaignStatus
import cx.aswin.boxlore.core.catalog.campaign.CampaignStore
import cx.aswin.boxlore.core.catalog.campaign.CampaignWebViewProbe
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/** The Flags tab shows each stored campaign record, warns about content changed without a rev bump and names the last refusal. */
class DebugCampaignTest {
    private val valid =
        CampaignFlagRead.interpret(
            flag = "variant",
            payload =
            """
            {"schema":1,"id":"ipl-2027","rev":1,"startsAt":"2027-03-14T00:00:00+05:30","endsAt":"2027-06-01T00:00:00+05:30",
            "entries":["hero"],"hero":{"artwork":{"url":"https://boxlore.in/c/ipl-2027/hero.webp","sha256":"${"a".repeat(64)}","bytes":10},
            "label":{"en":"Cricket season"},"title":{"en":"Podcasts for cricket season"},"cta":{"en":"See the picks"}},
            "page":{"url":"https://boxlore.in/c/ipl-2027/","title":{"en":"Best podcasts for this IPL"}}}
            """.trimIndent(),
            versionCode = 1_000,
        ) as CampaignFlagRead.Valid

    private fun record(digest: String, status: CampaignStatus, changedWithoutRev: Boolean = false, missingUntilMs: Long = 0L) =
        CampaignRecord(
            key = CampaignSpecKey(valid.spec.id, valid.spec.rev, digest),
            json = valid.json,
            spec = valid.spec,
            status = status,
            learnedAtMs = 0L,
            missingUntilMs = missingUntilMs,
            changedWithoutRev = changedWithoutRev,
        )

    @Test
    fun `each record is listed with its status and only edited content warns`() {
        val armed = "1".repeat(64)
        val edited = "2".repeat(64)
        val readout =
            campaignDebugReadout(
                CampaignState(
                    records =
                    listOf(
                        record(armed, CampaignStatus.ARMED, missingUntilMs = NOW_MS + 1),
                        record(edited, CampaignStatus.PENDING, changedWithoutRev = true),
                    ),
                ),
                nowMs = NOW_MS,
            )

        assertEquals(2, readout.records.size)
        assertTrue(readout.records[0].contains(armed.take(8)) && readout.records[0].contains(CampaignStatus.ARMED.wire))
        assertTrue(readout.records[0].contains("missing until"), "an active missing hold is shown")
        assertTrue(readout.records[1].contains(CampaignStatus.PENDING.wire) && !readout.records[1].contains("missing until"))
        assertEquals(1, readout.warnings.size)
        assertTrue(readout.warnings.single().contains(edited.take(8)))
        assertNull(readout.lastRejection)
        assertTrue(readout.listeners.isEmpty())

        // An animated WebP's check shows on its surface's line, marked as a WebP.
        val webpHero = valid.spec.hero!!.let { it.copy(animation = CampaignHeroAnimation(lottie = null, loops = 1, animatedWebp = it.artwork)) }
        val webpRecord = record(armed, CampaignStatus.ARMED).copy(spec = valid.spec.copy(hero = webpHero), heroArt = CampaignArtCheck.STILL_ONLY)
        val line = campaignDebugReadout(CampaignState(records = listOf(webpRecord)), nowMs = NOW_MS).records.single()
        assertTrue(line.contains("hero animation (webp) still_only"), line)
    }

    @Test
    fun `each campaign the listener acted on shows its sessions, open, hero place and pill`() {
        val readout = campaignDebugReadout(
            CampaignState(listeners = mapOf("ipl-2027" to CampaignListener(sessions = 2, opened = true, hero = CampaignHeroOutcome.END, pillHidden = true))),
            nowMs = NOW_MS,
        )
        assertEquals(listOf("ipl-2027: hero end · 2 sessions · opened · pill hidden"), readout.listeners)
    }

    @Test
    fun `the last refusal names its reason and digest`() {
        val digest = "3".repeat(64)
        val readout =
            campaignDebugReadout(
                CampaignState(lastRejection = CampaignRejection(digest, CampaignRejectReason.ASSET_HASH, NOW_MS)),
                nowMs = NOW_MS,
            )

        val rejection = requireNotNull(readout.lastRejection)
        assertTrue(rejection.contains(CampaignRejectReason.ASSET_HASH.wire) && rejection.contains(digest.take(8)))
        assertTrue(readout.records.isEmpty())
    }

    @Test
    fun `the readout follows what the repository learns later, and only an allowed Apply now runs`(@TempDir dir: File) = runBlocking {
        val repository =
            CampaignRepository(
                store = CampaignStore(File(dir, CampaignStore.FILE_NAME)),
                files = CampaignAssetStore(File(dir, "assets")),
                source = { _, _ -> CampaignFetchResult.Failed("offline") },
                artDecoder = null,
                webViewProbe =
                object : CampaignWebViewProbe {
                    override fun currentVersion(): Long = 1L

                    override fun probe(): CampaignProbe = CampaignProbe(true, 1L)
                },
                events = { _, _, _ -> },
                versionCode = 1_000,
                languageTag = { null },
                clock = { NOW_MS },
            )
        val spots = CampaignSpots(mapOf(CampaignSpot.ALL to repository))
        var opened = 0
        val denied = CampaignDebugAccess({ spots.also { opened++ } }, canApplyNow = false)
        val allowed = CampaignDebugAccess({ spots }, canApplyNow = true)

        assertTrue(allowed.readout(NOW_MS).records.isEmpty())
        repository.onFlagsLoaded(valid)
        assertEquals(1, allowed.readout(NOW_MS).records.size, "a later read shows the newly learned spec")

        assertNull(denied.applyNow(NOW_MS))
        assertEquals(0, opened, "a build without Apply now never touches the repository")
        assertEquals(1, requireNotNull(allowed.applyNow(NOW_MS)).records.size)
    }

    private companion object {
        const val NOW_MS = 1_805_000_000_000L
    }
}
