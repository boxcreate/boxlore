package cx.aswin.boxlore.core.catalog.campaign

import java.io.File

/**
 * The campaign shown from one presentation boundary to the next: stored files, text in the App
 * language, and the page to open. It never changes between boundaries.
 */
data class ActiveCampaign(
    val key: CampaignSpecKey,
    val logo: Logo?,
    val hero: Hero?,
    val pageUrl: String,
    /** How the page opens in this build (always full screen for now). */
    val presentation: CampaignPresentation,
    val pageTitle: String,
) {
    /** Every stored file this campaign draws. */
    val files: List<File>
        get() = listOfNotNull(logo?.still, logo?.lottie, logo?.darkStill, logo?.darkLottie, hero?.artwork, hero?.animation)

    data class Logo(
        val still: File,
        /** Null when the art check kept only the still. */
        val lottie: File?,
        val darkStill: File?,
        val darkLottie: File?,
        val tint: CampaignLogoTint,
        val aspectRatio: Double,
        val loops: Int,
        val label: String,
        val tapHint: String,
    )

    data class Hero(
        val artwork: File,
        val focus: CampaignFocus,
        val seed: Int?,
        val label: String,
        val title: String,
        val body: String?,
        val cta: String,
        val position: CampaignHeroPosition,
        /** The Lottie to play over [artwork]; null when there is none or its check kept only the still. */
        val animation: File? = null,
        /** How many times [animation] plays, 1 to 3. */
        val loops: Int = 1,
    )

    companion object {
        /**
         * [record] as shown with [languageTag], or null when a file it needs is missing. [fileFor]
         * gives an asset's stored file.
         */
        internal fun from(record: CampaignRecord, languageTag: String?, fileFor: (CampaignAsset) -> File?): ActiveCampaign? {
            val spec = record.spec
            val animate = record.art == CampaignArtCheck.FULL
            val logo =
                spec.logo?.let { logo ->
                    Logo(
                        still = fileFor(logo.light.still) ?: return null,
                        lottie = logo.light.lottie?.takeIf { animate }?.let { fileFor(it) ?: return null },
                        darkStill = logo.dark?.let { fileFor(it.still) ?: return null },
                        darkLottie = logo.dark?.lottie?.takeIf { animate }?.let { fileFor(it) ?: return null },
                        tint = logo.tint,
                        aspectRatio = logo.aspectRatio,
                        loops = logo.loops,
                        label = logo.label.resolve(languageTag),
                        tapHint = logo.tapHint.resolve(languageTag),
                    )
                }
            val hero =
                spec.hero?.let { hero ->
                    Hero(
                        artwork = fileFor(hero.artwork) ?: return null,
                        focus = hero.focus,
                        seed = hero.seed,
                        label = hero.label.resolve(languageTag),
                        title = hero.title.resolve(languageTag),
                        body = hero.body?.resolve(languageTag),
                        cta = hero.cta.resolve(languageTag),
                        position = hero.position,
                        // A missing or unchecked animation draws the still; it never hides the hero.
                        animation = hero.animation?.takeIf { record.heroArt == CampaignArtCheck.FULL }?.let { fileFor(it.lottie) },
                        loops = hero.animation?.loops ?: 1,
                    )
                }
            return ActiveCampaign(
                key = record.key,
                logo = logo,
                hero = hero,
                pageUrl = spec.page.url,
                presentation = spec.page.opensAs,
                pageTitle = spec.page.title.resolve(languageTag),
            )
        }
    }
}
