package cx.aswin.boxlore.core.catalog.campaign

import java.util.concurrent.TimeUnit

/**
 * The pure rules behind [CampaignRepository]: what a flag read changes, which spec a boundary shows,
 * page signals and clean-up. Nothing here reads files, the network or the clock.
 */
internal object CampaignLifecycle {
    /** A `missing` page hides that digest's entries this long. */
    val MISSING_HOLD_MS: Long = TimeUnit.HOURS.toMillis(24)

    /** Files and records are kept at most this long after a spec's end. */
    val AFTER_END_KEEP_MS: Long = TimeUnit.DAYS.toMillis(7)

    /** The per-install download delay is drawn from 0 to this. */
    val MAX_DOWNLOAD_DELAY_MS: Long = TimeUnit.HOURS.toMillis(CampaignSpec.MAX_SPREAD_HOURS.toLong())

    const val MAX_ATTEMPTS_PER_DAY = 3
    private const val MAX_RECORDS = 6
    private const val MAX_REPORTED = 16

    /** A changed state and, when it is the first refusal of its digest, the refusal to report. */
    data class Change(val state: CampaignState, val report: CampaignRejection? = null, val reportFor: CampaignSpecKey? = null)

    /**
     * Applies one flag [read]. Unknown keeps everything. Off, invalid and not-for-this-build withdraw
     * pending and armed specs; invalid also reports once per digest. A valid read names the only spec
     * that may arm next, so any other pending spec is dropped or withdrawn. A new triple becomes
     * pending (an armed older one keeps showing until it arms); the same triple as a withdrawn spec
     * re-arms at once when [canRearm] says its files and checks are still good.
     */
    fun learn(state: CampaignState, read: CampaignFlagRead, nowMs: Long, canRearm: (CampaignRecord) -> Boolean): Change =
        when (read) {
            CampaignFlagRead.Unknown -> Change(state)
            CampaignFlagRead.Off, CampaignFlagRead.NotForThisBuild -> Change(withdraw(state))
            is CampaignFlagRead.Invalid -> reject(withdraw(state), read.digest, read.reason, nowMs, null)
            is CampaignFlagRead.Valid -> Change(learnValid(state, read, nowMs, canRearm))
        }

    private fun learnValid(state: CampaignState, read: CampaignFlagRead.Valid, nowMs: Long, canRearm: (CampaignRecord) -> Boolean): CampaignState {
        val key = CampaignSpecKey(read.spec.id, read.spec.rev, read.digest)
        val known = state.records.firstOrNull { it.key == key }
        if (known != null) {
            val only = withdrawPendingExcept(state, key)
            if (known.status != CampaignStatus.WITHDRAWN) return only
            return if (canRearm(known)) arm(only, key, known.art, known.probe) else replace(only, known.copy(status = CampaignStatus.PENDING))
        }
        val record =
            CampaignRecord(
                key = key,
                json = read.json,
                spec = read.spec,
                status = CampaignStatus.PENDING,
                learnedAtMs = nowMs,
                changedWithoutRev = state.records.any { it.key.id == key.id && it.key.rev == key.rev },
            )
        // A newer spec replaces older ones that never armed; an armed one stays until the new one arms.
        val kept = state.records.filterNot { it.status == CampaignStatus.PENDING }
        return state.copy(records = kept + record)
    }

    /** Pending specs other than [key] become withdrawn: the flag no longer offers them. */
    private fun withdrawPendingExcept(state: CampaignState, key: CampaignSpecKey): CampaignState =
        state.copy(
            records =
            state.records.map { record ->
                if (record.status == CampaignStatus.PENDING && record.key != key) record.copy(status = CampaignStatus.WITHDRAWN) else record
            },
        )

    /** Pending and armed specs become withdrawn. */
    fun withdraw(state: CampaignState): CampaignState =
        state.copy(
            records =
            state.records.map { record ->
                val live = record.status == CampaignStatus.PENDING || record.status == CampaignStatus.ARMED
                if (live) record.copy(status = CampaignStatus.WITHDRAWN) else record
            },
        )

    /** Records the refusal of [digest]; [Change.report] is set only the first time. */
    fun reject(state: CampaignState, digest: String, reason: CampaignRejectReason, nowMs: Long, key: CampaignSpecKey?): Change {
        val rejection = CampaignRejection(digest, reason, nowMs)
        val first = digest !in state.reportedRejections
        val next =
            state.copy(
                lastRejection = rejection,
                reportedRejections = if (first) (state.reportedRejections + digest).takeLast(MAX_REPORTED) else state.reportedRejections,
                records = state.records.map { if (it.key.digest == digest) it.copy(status = CampaignStatus.REJECTED) else it },
            )
        return Change(next, rejection.takeIf { first }, key)
    }

    /** Arms [key] with its checks; any other armed spec is superseded and dropped. */
    fun arm(state: CampaignState, key: CampaignSpecKey, art: CampaignArtCheck?, probe: CampaignProbe?): CampaignState =
        state.copy(
            records =
            state.records.mapNotNull { record ->
                when {
                    record.key == key -> record.copy(status = CampaignStatus.ARMED, art = art, probe = probe)
                    record.status == CampaignStatus.ARMED -> null
                    else -> record
                }
            },
        )

    fun replace(state: CampaignState, record: CampaignRecord): CampaignState =
        state.copy(records = state.records.map { if (it.key == record.key) record else it })

    /**
     * Whether [record] may show from a boundary at [nowMs]: armed, inside its dates, made for this
     * build, not held by a `missing` page, with art checked and a page that can open ([CampaignRecord.pageCanOpen]).
     */
    fun showable(record: CampaignRecord, nowMs: Long, versionCode: Int): Boolean =
        record.status == CampaignStatus.ARMED &&
            nowMs >= record.spec.startsAtMs &&
            nowMs < record.spec.endsAtMs &&
            (record.spec.minVersionCode ?: 0) <= versionCode &&
            record.missingUntilMs <= nowMs &&
            record.art != null &&
            record.art != CampaignArtCheck.BROKEN &&
            record.pageCanOpen

    /** `missing` holds [digest]'s entries for [MISSING_HOLD_MS]; `ended` withdraws that digest. */
    fun pageSignal(state: CampaignState, digest: String, signal: CampaignPageSignal, nowMs: Long): CampaignState =
        state.copy(
            records =
            state.records.map { record ->
                when {
                    record.key.digest != digest -> record
                    signal == CampaignPageSignal.MISSING -> record.copy(missingUntilMs = nowMs + MISSING_HOLD_MS)
                    else -> record.copy(status = CampaignStatus.ENDED)
                }
            },
        )

    /**
     * Drops records [AFTER_END_KEEP_MS] past their end, keeps the newest few, and the marks and listener
     * state of the rest. The listener state of [presentedId], the campaign on screen, stays until it
     * leaves the screen, even when its record is gone (a newer campaign armed meanwhile).
     */
    fun prune(state: CampaignState, nowMs: Long, presentedId: String? = null): CampaignState {
        val current = state.records.filter { nowMs < it.spec.endsAtMs + AFTER_END_KEEP_MS }
        val armed = current.filter { it.status == CampaignStatus.ARMED }
        val kept = (armed + (current - armed.toSet()).sortedBy { it.learnedAtMs }.takeLast(MAX_RECORDS - armed.size))
            .sortedBy { it.learnedAtMs }
        val ids = kept.map { it.key.id }.toSet()
        val digests = kept.map { it.key.digest }.toSet()
        return state.copy(
            records = kept,
            shown = state.shown.filterTo(mutableSetOf()) { it.substringBefore('|') in ids },
            hintsShown = state.hintsShown.filterKeys { it in digests },
            listeners = state.listeners.filterKeys { it in ids || it == presentedId },
        )
    }

    /** Hashes of files still needed: those of pending, armed and withdrawn specs (a withdrawal can be undone). */
    fun keptHashes(state: CampaignState): Set<String> =
        state.records
            .filter { it.status == CampaignStatus.PENDING || it.status == CampaignStatus.ARMED || it.status == CampaignStatus.WITHDRAWN }
            .flatMap { record -> record.spec.assets.map { it.sha256 } }
            .toSet()

    /** [record] with one more download attempt counted on [day]. */
    fun countAttempt(record: CampaignRecord, day: Long): CampaignRecord =
        if (record.attemptDay == day) record.copy(attempts = record.attempts + 1) else record.copy(attemptDay = day, attempts = 1)

    fun attemptsLeft(record: CampaignRecord, day: Long): Boolean = record.attemptDay != day || record.attempts < MAX_ATTEMPTS_PER_DAY

    /**
     * The wait before a spec's first download: this install's [drawnMs] scaled by the spec's
     * [spreadHours] over [CampaignSpec.MAX_SPREAD_HOURS], so every phone keeps its place in the order.
     * Divided before multiplying, so no stored wait overflows.
     */
    fun downloadDelayMs(drawnMs: Long, spreadHours: Int): Long {
        val full = CampaignSpec.MAX_SPREAD_HOURS
        return drawnMs / full * spreadHours + drawnMs % full * spreadHours / full
    }
}
