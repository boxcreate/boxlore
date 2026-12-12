package cx.aswin.boxlore.core.catalog.campaign

import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * Gets a pending spec ready for [CampaignRepository.runPendingWork]: waits out this install's
 * download delay, fetches missing files one at a time (at most
 * [CampaignLifecycle.MAX_ATTEMPTS_PER_DAY] attempts a UTC day), runs the art check and the web view
 * probe (skipped for a page that opens in the browser), then arms it. A file or art that breaks a rule rejects the spec and reports it once. Each
 * step's state goes through [save] before the next one starts, so process death keeps it.
 */
@Suppress("LongParameterList") // The repository hands over each of its seams.
internal class CampaignPreparer(
    private val files: CampaignAssetStore,
    private val source: CampaignAssetSource,
    private val webViewProbe: CampaignWebViewProbe,
    private val events: CampaignEvents,
    private val random: Random,
    private val clock: () -> Long,
    private val save: (CampaignState) -> Boolean,
) {
    /** Returns how long to wait before trying again in this process, or null when done or waiting for a later day. */
    suspend fun prepare(start: CampaignState, pending: CampaignRecord, decoder: CampaignArtDecoder, nowMs: Long, skipDelay: Boolean): Long? {
        var state = start
        var record = pending
        val missing = record.spec.assets.filterNot(files::has)
        if (missing.isNotEmpty()) {
            val drawnMs = state.downloadDelayMs ?: random.nextLong(CampaignLifecycle.MAX_DOWNLOAD_DELAY_MS + 1)
            if (state.downloadDelayMs == null) state = state.copy(downloadDelayMs = drawnMs).also { save(it) }
            val readyAt = record.learnedAtMs + CampaignLifecycle.downloadDelayMs(drawnMs, record.spec.spreadHours)
            if (!skipDelay && nowMs < readyAt) return readyAt - nowMs
            val day = Instant.ofEpochMilli(nowMs).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay()
            if (!CampaignLifecycle.attemptsLeft(record, day)) return null
            record = CampaignLifecycle.countAttempt(record, day)
            state = CampaignLifecycle.replace(state, record).also { save(it) }
            when (val failure = download(missing, record.spec.id)) {
                null -> Unit
                is CampaignFetchResult.Rejected -> return reject(state, record, failure.reason)
                else -> return RETRY_MS.takeIf { CampaignLifecycle.attemptsLeft(record, day) }
            }
        }
        return arm(state, record, decoder)
    }

    /** Fetches [missing] one at a time; the first failure, or null when all are stored. */
    private suspend fun download(missing: List<CampaignAsset>, campaignId: String): CampaignFetchResult? {
        for (asset in missing) {
            val result = source.fetch(asset, campaignId)
            if (result !is CampaignFetchResult.Stored) return result
        }
        return null
    }

    /**
     * Runs the art check and the web view probe; arms [record] when both pass. A page that opens in
     * the browser never needs the web view, so it arms without the probe. The hero and pill
     * animations have checks of their own: breaking them draws the stills and never refuses the spec.
     * Animated WebPs keep [CampaignWebpRules], folded into the same checks: the logo's into its art check.
     */
    private suspend fun arm(start: CampaignState, pending: CampaignRecord, decoder: CampaignArtDecoder): Long? {
        val spec = pending.spec
        val stored = storedFiles(spec)
        val decoded = decoder.validate(spec, stored)
        val art = if (decoded == CampaignArtCheck.FULL) spec.logo?.let { CampaignWebpRules.checkLogo(it, stored) } ?: decoded else decoded
        if (art == CampaignArtCheck.BROKEN) return reject(start, pending, CampaignRejectReason.ART_LIMITS)
        val heroArt = spec.hero?.animation?.let { animation ->
            val file = stored[animation.file.sha256]
            if (animation.animatedWebp != null) CampaignWebpRules.checkHero(file) else CampaignLottieRules.checkHero(file)
        }
        val pillArt = spec.pill?.let { both(CampaignLottieRules.checkPill(it, stored), CampaignWebpRules.checkPill(it, stored)) }
        val record = pending.copy(heroArt = heroArt, pillArt = pillArt)
        val probe = probeFor(record)
        val state =
            if (probe == null || probe.passed) {
                CampaignLifecycle.arm(CampaignLifecycle.replace(start, record), record.key, art, probe)
            } else {
                CampaignLifecycle.replace(start, record.copy(art = art, probe = probe))
            }
        save(state)
        return null
    }

    /**
     * The web view probe [record] arms with: none for a page that opens in the browser, the known failed
     * one while the web view package is unchanged, else a fresh probe.
     */
    private fun probeFor(record: CampaignRecord): CampaignProbe? {
        val known = record.probe
        return when {
            record.spec.page.opensIn == CampaignOpensIn.BROWSER -> null
            known != null && !known.passed && known.webViewVersion == webViewProbe.currentVersion() -> known
            else -> webViewProbe.probe()
        }
    }

    /**
     * The armed spec re-probed when the web view package changed since its probe; null when nothing
     * changed or its page opens in the browser.
     */
    fun reprobeArmed(state: CampaignState): CampaignState? {
        val armed = state.armed?.takeIf { it.spec.page.opensIn != CampaignOpensIn.BROWSER } ?: return null
        if (armed.probe?.webViewVersion == webViewProbe.currentVersion()) return null
        return CampaignLifecycle.replace(state, armed.copy(probe = webViewProbe.probe())).also { save(it) }
    }

    private fun reject(state: CampaignState, record: CampaignRecord, reason: CampaignRejectReason): Long? {
        val change = CampaignLifecycle.reject(state, record.key.digest, reason, clock(), record.key)
        if (save(change.state)) change.report?.let { events.rejected(record.key.id, record.key.rev, it.reason) }
        return null
    }

    private fun storedFiles(spec: CampaignSpec): Map<String, File> =
        spec.assets.mapNotNull { asset -> files.fileFor(asset)?.let { asset.sha256 to it } }.toMap()

    /** The pill's Lottie and WebP checks together: [CampaignArtCheck.FULL] only when each that ran passed; null when neither had anything to check. */
    private fun both(lottie: CampaignArtCheck?, webp: CampaignArtCheck?): CampaignArtCheck? {
        val ran = listOfNotNull(lottie, webp)
        return ran.firstOrNull { it != CampaignArtCheck.FULL } ?: ran.firstOrNull()
    }

    companion object {
        /** The wait before trying a failed download again in the same process. */
        val RETRY_MS: Long = TimeUnit.MINUTES.toMillis(15)
    }
}
