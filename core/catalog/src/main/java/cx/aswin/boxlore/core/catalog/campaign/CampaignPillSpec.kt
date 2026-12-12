package cx.aswin.boxlore.core.catalog.campaign

/**
 * The Home pill: a 72dp bar below Your shows that opens the campaign's page. [CampaignSpecParser]
 * has checked every rule its [layout] needs: [art] and [edgeColor] for [CampaignPillLayout.ART] and
 * [CampaignPillLayout.ART_TEXT], [thumbnail] and [title] for [CampaignPillLayout.COMPACT].
 */
data class CampaignPill(
    val layout: CampaignPillLayout,
    /** The screen-reader name, required in every layout (art carries its words in the picture). */
    val label: CampaignText,
    /** The screen reader's click label; null uses the app's own. */
    val actionLabel: CampaignText?,
    /** One line; for [CampaignPillLayout.ART_TEXT], none draws the pill as art. */
    val title: CampaignText?,
    val subtitle: CampaignText?,
    /** `0xRRGGBB` behind and around the art. */
    val edgeColor: Int?,
    /** `0xRRGGBB` in a dark theme; null keeps [edgeColor]. */
    val edgeColorDark: Int?,
    /** `0xRRGGBB` for [CampaignPillLayout.ART_TEXT]'s words, used only when it holds 4.5:1 on the edge colour. */
    val textColor: Int?,
    val art: CampaignPillArt?,
    val thumbnail: CampaignPillThumbnail?,
    /** How many times the animation plays, 1 to 3. */
    val loops: Int,
) {
    /** Every file the pill draws. */
    val files: List<CampaignAsset>
        get() = buildList {
            art?.let { art -> addAll(art.light.files + art.dark?.files.orEmpty()) }
            thumbnail?.let { thumb -> addAll(thumb.light.files + thumb.dark?.files.orEmpty()) }
        }

    /** The pill's Lottie files: the art's may carry pictures, the thumbnail's stay shapes only. */
    val animations: List<CampaignPillAnimation>
        get() = buildList {
            art?.let { art -> listOfNotNull(art.light.lottie, art.dark?.lottie).forEach { add(CampaignPillAnimation(it, art.aspectRatio, pictures = true)) } }
            thumbnail?.let { thumb -> listOfNotNull(thumb.light.lottie, thumb.dark?.lottie).forEach { add(CampaignPillAnimation(it, 1.0, pictures = false)) } }
        }

    /** The art's animated WebPs ([CampaignWebpRules.checkPill]); the thumbnail never has one. */
    val animatedWebps: List<CampaignAsset>
        get() = art?.let { listOfNotNull(it.light.animatedWebp, it.dark?.animatedWebp) }.orEmpty()

    /** Whether the pill has an animation of either kind. */
    val animates: Boolean get() = animations.isNotEmpty() || animatedWebps.isNotEmpty()
}

/** One of the pill's Lottie files, the width over height its canvas must have, and whether it may carry embedded pictures. */
data class CampaignPillAnimation(val asset: CampaignAsset, val aspectRatio: Double, val pictures: Boolean)

/** The pill's three looks. [wire] is the payload's name. */
enum class CampaignPillLayout(val wire: String) {
    /** The art fills the pill and carries the words; no app text. */
    ART("art"),

    /** Accent art at the end, the title and subtitle in app text before it. */
    ART_TEXT("art_text"),

    /** A round thumbnail and the title and subtitle on a plain surface. */
    COMPACT("compact"),
    ;

    companion object {
        fun fromWire(value: String?): CampaignPillLayout? = entries.firstOrNull { it.wire == value }
    }
}

/**
 * The pill's wide art: [light] and an optional [dark] version, each a still and an optional Lottie or
 * animated WebP. Words sit between [safeStart] and [safeEnd] of its width (fractions, at most 0.85 apart).
 */
data class CampaignPillArt(
    val light: CampaignLogoArt,
    val dark: CampaignLogoArt?,
    /** Width over height, 2.0 to 8.0. */
    val aspectRatio: Double,
    val safeStart: Double,
    val safeEnd: Double,
)

/** The pill's square thumbnail ([CampaignPillLayout.COMPACT], and the others' small-window fallback). */
data class CampaignPillThumbnail(val light: CampaignLogoArt, val dark: CampaignLogoArt?)

/**
 * The pixel rules for the pill's stills, checked by the art decoder from each file's header once it
 * is on the phone; a still that breaks one refuses the whole spec.
 */
object CampaignPillStills {
    /** At least 3× the pill's 72dp height. */
    const val MIN_ART_HEIGHT_PX = 216
    const val MAX_ART_WIDTH_PX = 2048
    const val MIN_THUMBNAIL_PX = 168
    private const val SHAPE_TOLERANCE = 0.01

    /** An art still: tall enough, not too wide, and within 1% of [aspectRatio]. */
    fun artFits(width: Int, height: Int, aspectRatio: Double): Boolean =
        height >= MIN_ART_HEIGHT_PX && width in 1..MAX_ART_WIDTH_PX && sameShape(width, height, aspectRatio)

    /** A thumbnail still: square within 1%, at least [MIN_THUMBNAIL_PX] a side. */
    fun thumbnailFits(width: Int, height: Int): Boolean = minOf(width, height) >= MIN_THUMBNAIL_PX && sameShape(width, height, 1.0)

    private fun sameShape(width: Int, height: Int, aspectRatio: Double): Boolean =
        height > 0 && kotlin.math.abs(width.toDouble() / height - aspectRatio) <= aspectRatio * SHAPE_TOLERANCE
}
