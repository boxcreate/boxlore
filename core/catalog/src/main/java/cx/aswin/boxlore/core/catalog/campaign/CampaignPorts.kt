package cx.aswin.boxlore.core.catalog.campaign

import java.io.File

/**
 * Checks a spec's art once its files are verified, before it arms. Implemented where the art is
 * drawn; until a build supplies one, specs are learned but never downloaded or armed.
 */
fun interface CampaignArtDecoder {
    /** [files] maps each asset's hash to its stored file. Runs off the main thread, after startup. */
    suspend fun validate(spec: CampaignSpec, files: Map<String, File>): CampaignArtCheck
}

/** Whether the web view can host campaign pages; implemented in `:app`. */
interface CampaignWebViewProbe {
    /** The installed web view package's version, read without loading the web view; null if unknown. */
    fun currentVersion(): Long?

    /** Checks the features campaign pages need, with the version it checked. */
    fun probe(): CampaignProbe
}

/** Campaign analytics, sent by `:app` through `:core:analytics` (catalog never depends on it). */
fun interface CampaignEvents {
    /** A payload or its files were refused; sent once per digest. [id] and [rev] are null when unknown. */
    fun rejected(id: String?, rev: Int?, reason: CampaignRejectReason)
}
