package cx.aswin.boxlore.core.prefs

import java.util.Locale

/**
 * Home hero card presentation:
 * - [BLOCK]: solid colour tiles that lock together around the cover.
 * - [COVER]: the whole cover, fading into a shade behind the words; the [DEFAULT].
 * - [TIDE]: the cover above a panel whose edge waves as far as the listener has got.
 * - [DUOTONE]: the cover redrawn in a pale and a deep tone of one colour.
 * - [HALO]: a cookie-shaped cover inside a progress ring.
 * - [MARQUEE]: a full-width hero under the top bar, with the next cards' covers beside Play.
 * - [HEADLINE]: the title fills the card, with the cover set among its words.
 * - [LINEUP]: the current cover stands wide, with the next ones narrow beside it.
 * - [BIG_PLAY]: a giant Play button in the card's corner.
 * - [SHAPES]: each show's cover cut into a Material shape of its own.
 *
 * Every style takes its colours from [HeroCoverShade]. Presentation only; hero ordering, playback and
 * details actions are the same.
 *
 * The stored values predate the current names: Block was "standard" and Cover replaced the
 * "classic" cards, so saved choices carry over unchanged.
 */
object HeroCardStyle {
    const val BLOCK = "standard"
    const val COVER = "classic"
    const val TIDE = "tide"
    const val DUOTONE = "duotone"
    const val HALO = "halo"
    const val MARQUEE = "marquee"
    const val HEADLINE = "headline"
    const val LINEUP = "lineup"
    const val BIG_PLAY = "big_play"
    const val SHAPES = "shapes"
    const val PREF_KEY = "home_hero_card_style"

    /** What listeners who never picked a style see: the full cover, on the Artwork shade ([HeroCoverShade.DEFAULT]). */
    const val DEFAULT = COVER

    val entries = listOf(BLOCK, COVER, TIDE, DUOTONE, HALO, MARQUEE, HEADLINE, LINEUP, BIG_PLAY, SHAPES)

    fun sanitize(value: String?): String = value?.trim()?.lowercase(Locale.ROOT)?.takeIf { it in entries } ?: DEFAULT

    /** Every style but Block draws its card from the artwork; Block is a solid card in [HeroCoverShade] colours. */
    fun usesArtworkColors(style: String?): Boolean = sanitize(style) != BLOCK
}
