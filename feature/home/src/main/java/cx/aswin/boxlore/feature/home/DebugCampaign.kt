package cx.aswin.boxlore.feature.home

// i18n-ignore-file: debug-only screen, not shown to listeners.

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.catalog.campaign.CampaignRecord
import cx.aswin.boxlore.core.catalog.campaign.CampaignSpot
import cx.aswin.boxlore.core.catalog.campaign.CampaignSpots
import cx.aswin.boxlore.core.catalog.campaign.CampaignState
import java.time.Instant

/**
 * The debug screen's way into the stored campaigns. [campaigns] is called off the main thread;
 * [canApplyNow] offers Apply now, which skips the download delay and applies a boundary at once.
 */
class CampaignDebugAccess(
    val campaigns: () -> CampaignSpots,
    val canApplyNow: Boolean,
) {
    /** What the Flags tab shows about the stored campaign right now. */
    internal suspend fun readout(nowMs: Long): CampaignDebugReadout = campaignDebugReadout(campaigns().snapshots(), nowMs)

    /** Apply now, then a fresh readout; null when this build doesn't offer it. */
    internal suspend fun applyNow(nowMs: Long): CampaignDebugReadout? {
        if (!canApplyNow) return null
        campaigns().applyNow()
        return readout(nowMs)
    }
}

/** What the Flags tab shows about the stored campaign. */
internal data class CampaignDebugReadout(
    /** One line per learned spec: id, rev, short digest, status, checks and holds. */
    val records: List<String>,
    /** Specs whose content changed while id and rev stayed the same. */
    val warnings: List<String>,
    val lastRejection: String?,
    /** One line per campaign id the listener acted on: sessions counted, opened, the hero's place, the pill's ×. */
    val listeners: List<String> = emptyList(),
)

private const val SHORT_DIGEST = 8

/** Every spot's readout as one; a line from a spot's own flag starts with its name. */
internal fun campaignDebugReadout(states: Map<CampaignSpot, CampaignState>, nowMs: Long): CampaignDebugReadout {
    val readouts = states.map { (spot, state) -> spot to campaignDebugReadout(state, nowMs) }
    fun lines(of: (CampaignDebugReadout) -> List<String>) =
        readouts.flatMap { (spot, readout) -> of(readout).map { if (spot == CampaignSpot.ALL) it else "${spot.flag}: $it" } }
    return CampaignDebugReadout(
        records = lines { it.records },
        warnings = lines { it.warnings },
        lastRejection = lines { listOfNotNull(it.lastRejection) }.joinToString("\n").ifEmpty { null },
        listeners = lines { it.listeners },
    )
}

internal fun campaignDebugReadout(state: CampaignState, nowMs: Long): CampaignDebugReadout =
    CampaignDebugReadout(
        records = state.records.map { it.debugLine(nowMs) },
        warnings =
        state.records
            .filter { it.changedWithoutRev }
            .map { "${it.key.id} rev ${it.key.rev} (${it.key.digest.take(SHORT_DIGEST)}): content changed without a rev bump" },
        lastRejection =
        state.lastRejection?.let { "${it.reason.wire} · ${it.digest.take(SHORT_DIGEST)} · ${Instant.ofEpochMilli(it.atMs)}" },
        listeners =
        state.listeners.map { (id, listener) ->
            listOfNotNull(
                "$id: hero ${listener.hero.wire}",
                "${listener.sessions} sessions",
                "opened".takeIf { listener.opened },
                "pill hidden".takeIf { listener.pillHidden },
            ).joinToString(" · ")
        },
    )

/** Marks an animation that is an animated WebP rather than a Lottie. */
private fun webp(isWebp: Boolean): String = if (isWebp) " (webp)" else ""

private fun CampaignRecord.debugLine(nowMs: Long): String =
    listOfNotNull(
        "${key.id} rev ${key.rev} · ${key.digest.take(SHORT_DIGEST)} · ${status.wire}",
        "art${webp(spec.logo?.let { it.light.animatedWebp != null || it.dark?.animatedWebp != null } == true)} ${art?.wire ?: "unchecked"}",
        spec.hero?.animation?.let { "hero animation${webp(it.animatedWebp != null)} ${heroArt?.wire ?: "unchecked"}" },
        spec.pill?.takeIf { it.animates }?.let { "pill animation${webp(it.animatedWebps.isNotEmpty())} ${pillArt?.wire ?: "unchecked"}" },
        "probe ${probe?.let { if (it.passed) "passed" else "failed" } ?: "not run"}",
        "attempts $attempts",
        missingUntilMs.takeIf { it > nowMs }?.let { "missing until ${Instant.ofEpochMilli(it)}" },
    ).joinToString(" · ")

/** The Flags tab's campaign tools: the stored records, warnings, the last refusal and Apply now. */
@Composable
internal fun CampaignDebugSection(
    readout: CampaignDebugReadout?,
    canApplyNow: Boolean,
    onApplyNow: () -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Campaign", style = MaterialTheme.typography.titleSmall)
        val lines =
            when {
                readout == null -> listOf("Checking…")
                readout.records.isEmpty() -> listOf("No campaign learned.")
                else -> readout.records
            }
        lines.forEach { line ->
            Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        readout?.listeners?.forEach { line ->
            Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        readout?.warnings?.forEach { warning ->
            Text(warning, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        readout?.lastRejection?.let { rejection ->
            Text("Last refusal: $rejection", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        if (canApplyNow) {
            OutlinedButton(onClick = onApplyNow, modifier = Modifier.fillMaxWidth()) {
                Text("Apply now")
            }
        }
    }
}
