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
    /** The Home pill; whether it shows now is [CampaignPresence.pill]. */
    val pill: Pill? = null,
    /** Where [pageUrl] opens: boxlore's page frame, or the phone's browser. */
    val opensIn: CampaignOpensIn = CampaignOpensIn.APP,
) {
    /** Every stored file this campaign draws. */
    val files: List<File>
        get() = logo?.files.orEmpty() + listOfNotNull(hero?.artwork, hero?.animation, hero?.animatedWebp, hero?.wideArtwork) + pill?.files.orEmpty()

    /**
     * A still and, when the art check kept it, its animation (a Lottie or an animated WebP); a dark
     * version of both when the payload has one.
     */
    data class PillFiles(
        val still: File,
        val lottie: File?,
        val darkStill: File?,
        val darkLottie: File?,
        val animatedWebp: File? = null,
        val darkAnimatedWebp: File? = null,
    ) {
        val files: List<File> get() = listOfNotNull(still, lottie, darkStill, darkLottie, animatedWebp, darkAnimatedWebp)
    }

    /** The pill in the App language; colours are `0xRRGGBB`. See [CampaignPill]. */
    data class Pill(
        val layout: CampaignPillLayout,
        val label: String,
        /** Null uses the app's own click label. */
        val actionLabel: String?,
        val title: String?,
        val subtitle: String?,
        val edgeColor: Int?,
        val edgeColorDark: Int?,
        val textColor: Int?,
        val art: PillFiles?,
        val aspectRatio: Double,
        val safeStart: Double,
        val safeEnd: Double,
        val thumbnail: PillFiles?,
        val loops: Int,
    ) {
        val files: List<File> get() = art?.files.orEmpty() + thumbnail?.files.orEmpty()
    }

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
        /** Null when the campaign sends no hint: no tooltip, and the button keeps its default action label. */
        val tapHint: String?,
        /** The animated WebP that plays in place of a Lottie; null when there is none or the art check kept only the still. */
        val animatedWebp: File? = null,
        val darkAnimatedWebp: File? = null,
    ) {
        val files: List<File> get() = listOfNotNull(still, lottie, darkStill, darkLottie, animatedWebp, darkAnimatedWebp)
    }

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
        /** How many times the animation plays, 1 to 3. */
        val loops: Int = 1,
        /** The animated WebP to play over [artwork] in place of a Lottie; null as [animation] is. */
        val animatedWebp: File? = null,
        /** The parts drawn over the art; the words are read aloud whether drawn or not. */
        val show: Set<CampaignHeroPart> = CampaignHeroPart.ALL,
        /** Art for wide cards, when the payload has one and it is stored. */
        val wideArtwork: File? = null,
        val wideFocus: CampaignFocus = CampaignFocus.CENTER,
    )

    companion object {
        /**
         * [record] as shown with [languageTag], or null when a file it needs is missing. [fileFor]
         * gives an asset's stored file.
         */
        internal fun from(record: CampaignRecord, languageTag: String?, fileFor: (CampaignAsset) -> File?): ActiveCampaign? {
            val spec = record.spec
            val animate = record.art == CampaignArtCheck.FULL
            val logo = spec.logo?.let { logo -> logo(logo, languageTag, animate, fileFor) ?: return null }
            val hero =
                spec.hero?.let { hero ->
                    val heroAnimation = hero.animation?.takeIf { record.heroArt == CampaignArtCheck.FULL }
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
                        animation = heroAnimation?.lottie?.let(fileFor),
                        loops = hero.animation?.loops ?: 1,
                        animatedWebp = heroAnimation?.animatedWebp?.let(fileFor),
                        show = hero.show,
                        // Wide art is optional: a missing file leaves the main artwork in every card.
                        wideArtwork = hero.wideArtwork?.let(fileFor),
                        wideFocus = hero.wideFocus,
                    )
                }
            return ActiveCampaign(
                key = record.key,
                logo = logo,
                hero = hero,
                pageUrl = spec.page.url,
                presentation = spec.page.opensAs,
                pageTitle = spec.page.title.resolve(languageTag),
                pill = spec.pill?.let { pill -> pill(pill, languageTag, record.pillArt == CampaignArtCheck.FULL, fileFor) ?: return null },
                opensIn = spec.page.opensIn,
            )
        }

        private fun logo(logo: CampaignLogo, languageTag: String?, animate: Boolean, fileFor: (CampaignAsset) -> File?): Logo? =
            Logo(
                still = fileFor(logo.light.still) ?: return null,
                lottie = logo.light.lottie?.takeIf { animate }?.let { fileFor(it) ?: return null },
                darkStill = logo.dark?.let { fileFor(it.still) ?: return null },
                darkLottie = logo.dark?.lottie?.takeIf { animate }?.let { fileFor(it) ?: return null },
                animatedWebp = logo.light.animatedWebp?.takeIf { animate }?.let { fileFor(it) ?: return null },
                darkAnimatedWebp = logo.dark?.animatedWebp?.takeIf { animate }?.let { fileFor(it) ?: return null },
                tint = logo.tint,
                aspectRatio = logo.aspectRatio,
                loops = logo.loops,
                label = logo.label.resolve(languageTag),
                tapHint = logo.tapHint?.resolve(languageTag),
            )

        /** [light] and [dark] as stored files, the animations only when [animate]; null when one is missing. */
        private fun pillFiles(light: CampaignLogoArt, dark: CampaignLogoArt?, animate: Boolean, fileFor: (CampaignAsset) -> File?): PillFiles? =
            PillFiles(
                still = fileFor(light.still) ?: return null,
                lottie = light.lottie?.takeIf { animate }?.let { fileFor(it) ?: return null },
                darkStill = dark?.let { fileFor(it.still) ?: return null },
                darkLottie = dark?.lottie?.takeIf { animate }?.let { fileFor(it) ?: return null },
                animatedWebp = light.animatedWebp?.takeIf { animate }?.let { fileFor(it) ?: return null },
                darkAnimatedWebp = dark?.animatedWebp?.takeIf { animate }?.let { fileFor(it) ?: return null },
            )

        private fun pill(pill: CampaignPill, languageTag: String?, animate: Boolean, fileFor: (CampaignAsset) -> File?): Pill? {
            val art = pill.art
            return Pill(
                layout = pill.layout,
                label = pill.label.resolve(languageTag),
                actionLabel = pill.actionLabel?.resolve(languageTag),
                title = pill.title?.resolve(languageTag),
                subtitle = pill.subtitle?.resolve(languageTag),
                edgeColor = pill.edgeColor,
                edgeColorDark = pill.edgeColorDark,
                textColor = pill.textColor,
                art = art?.let { pillFiles(it.light, it.dark, animate, fileFor) ?: return null },
                aspectRatio = art?.aspectRatio ?: 1.0,
                safeStart = art?.safeStart ?: 0.0,
                safeEnd = art?.safeEnd ?: 1.0,
                thumbnail = pill.thumbnail?.let { pillFiles(it.light, it.dark, animate, fileFor) ?: return null },
                loops = pill.loops,
            )
        }
    }
}
