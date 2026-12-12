package cx.aswin.boxlore.core.catalog.campaign

/** One campaign's content: the same triple means the same thing to show. */
data class CampaignSpecKey(val id: String, val rev: Int, val digest: String)

/** Where a learned spec stands. [wire] is the stored name; never rename. */
enum class CampaignStatus(val wire: String) {
    /** Learned; its files and checks are not done yet. */
    PENDING("pending"),

    /** Files verified, art checked, web view able: shown from the next presentation boundary. */
    ARMED("armed"),

    /** The flag answered `false` or an invalid payload; the same triple again re-arms it. */
    WITHDRAWN("withdrawn"),

    /** The page said `ended`; only a new digest lifts it. */
    ENDED("ended"),

    /** Its files or art broke a rule; reported once. */
    REJECTED("rejected"),
    ;

    companion object {
        fun fromWire(value: String?): CampaignStatus? = entries.firstOrNull { it.wire == value }
    }
}

/** The arm-time art check from [CampaignArtDecoder.validate]. */
enum class CampaignArtCheck(val wire: String) {
    /** The animation and the still are both usable. */
    FULL("full"),

    /** Only the still is usable (the animation broke a limit or failed to load). */
    STILL_ONLY("still_only"),

    /** Not even the still decodes: the spec is rejected. */
    BROKEN("broken"),
    ;

    companion object {
        fun fromWire(value: String?): CampaignArtCheck? = entries.firstOrNull { it.wire == value }
    }
}

/** Whether the web view supports what campaign pages need, and the web view package it was checked on. */
data class CampaignProbe(val passed: Boolean, val webViewVersion: Long?)

/** A refusal, for the Debug tab. */
data class CampaignRejection(val digest: String, val reason: CampaignRejectReason, val atMs: Long)

/** A page-side signal: `missing` holds the entries for a day, `ended` withdraws that digest. */
enum class CampaignPageSignal { MISSING, ENDED }

/** One spec this phone learned from the flag, with its progress. */
data class CampaignRecord(
    val key: CampaignSpecKey,
    /** The spec in canonical JSON, read again with [CampaignSpecParser] when the state loads. */
    val json: String,
    val spec: CampaignSpec,
    val status: CampaignStatus,
    val learnedAtMs: Long,
    /** Entries stay hidden until then after a `missing` page. */
    val missingUntilMs: Long = 0L,
    /** The UTC day ([java.time.LocalDate.toEpochDay]) the [attempts] count belongs to. */
    val attemptDay: Long = -1L,
    val attempts: Int = 0,
    /** The stills' and the logo animation's check ([CampaignArtDecoder], with [CampaignWebpRules] for an animated WebP). */
    val art: CampaignArtCheck? = null,
    /**
     * The hero animation's own check ([CampaignLottieRules] or [CampaignWebpRules]): [CampaignArtCheck.FULL]
     * plays it, anything else draws the hero's still. Null when the hero has no animation or it is not checked yet.
     */
    val heroArt: CampaignArtCheck? = null,
    /**
     * The pill animations' own check ([CampaignLottieRules.checkPill] and [CampaignWebpRules.checkPill]):
     * [CampaignArtCheck.FULL] plays them, anything else draws the pill's stills. Null when the pill has no
     * animation or it is not checked yet.
     */
    val pillArt: CampaignArtCheck? = null,
    val probe: CampaignProbe? = null,
    /** The digest changed while id and rev stayed the same (the Debug tab warns). */
    val changedWithoutRev: Boolean = false,
) {
    /** A page that opens in the browser needs no web view; any other needs one that passed the probe. */
    val pageCanOpen: Boolean get() = spec.page.opensIn == CampaignOpensIn.BROWSER || probe?.passed == true
}

/**
 * Everything the phone keeps about campaigns, in `noBackupFilesDir/campaign/state.json`.
 * At most one record is [CampaignStatus.ARMED] at a time.
 */
data class CampaignState(
    val records: List<CampaignRecord> = emptyList(),
    /**
     * This install's wait before a new spec's first download, drawn once from 0 to 12 hours; the
     * spec's [CampaignSpec.spreadHours] scales it ([CampaignLifecycle.downloadDelayMs]).
     */
    val downloadDelayMs: Long? = null,
    /** Digests already reported as rejected, newest last. */
    val reportedRejections: List<String> = emptyList(),
    val lastRejection: CampaignRejection? = null,
    /** `id|rev|entry` marks whose `shown` event went out. */
    val shown: Set<String> = emptySet(),
    /** Tap-hint showings per digest. */
    val hintsShown: Map<String, Int> = emptyMap(),
    /** What each listener did with a campaign, by campaign id (not rev); pruned with its records. */
    val listeners: Map<String, CampaignListener> = emptyMap(),
) {
    val armed: CampaignRecord? get() = records.firstOrNull { it.status == CampaignStatus.ARMED }
}
