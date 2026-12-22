package cx.aswin.boxlore.feature.history.story

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.materialkolor.hct.Hct
import cx.aswin.boxlore.core.designsystem.echo.EchoAccents
import cx.aswin.boxlore.core.designsystem.theme.LocalEffectiveDarkTheme
import kotlin.math.abs

/**
 * The monthly story's colours. They were drawn for boxlore's own theme; on another
 * theme each keeps its tone and moves to the theme's hue, with its colourfulness scaled to the theme's
 * (the primary family follows the theme's primary, the green family its tertiary). On boxlore's own
 * colours they are exactly the boards'.
 */
@Immutable
data class StoryPalette(
    /** The opening card, and light text and shapes on dark cards. */
    val container: Color,
    val onContainer: Color,
    /** The deepest purple: What changed and episode length. */
    val dusk: Color,
    val vivid: Color,
    /** Text on light purple. */
    val deep: Color,
    /** The entry card and the share card's surroundings. */
    val primary: Color,
    val onPrimary: Color,
    /** The entry card's blob, and the button beside Share. */
    val podium: Color,
    /** The shares of the month before, behind the one a card is about: three steps, brightest first. */
    val bands: List<Color>,
    /** The night card, from the first episode to the last. */
    val ink: Color,
    val nightFrom: Color,
    val nightTo: Color,
    val paper: Color,
    val onInkQuiet: Color,
    /** The show that went quiet. */
    val pale: Color,
    val paleBar: Color,
    /** What you finish. */
    val green: Color,
    val onGreen: Color,
    val onGreenQuiet: Color,
    val greenTrack: Color,
    val greenInk: Color,
    /** Your week. */
    val slate: Color,
    val onSlate: Color,
    val slateBar: Color,
    val slateInk: Color,
    /** Echo's accents where its own indigo would clash: deep purple on the vivid card, seafoam on green. */
    val echoDeep: Color,
    val echoSea: Color,
    /** Whether the theme is boxlore's own hue, so Echo keeps its indigo. */
    val ownHue: Boolean,
) {
    /** Echo's own colours where its indigo suits the card; on another theme hue, the card's primary. */
    val echoOwn: EchoAccents get() = if (ownHue) EchoAccents.Original else EchoAccents.Custom(vivid.toArgb(), primary.toArgb())
    val echoOnVivid: EchoAccents get() = EchoAccents.Custom(echoDeep.toArgb(), primary.toArgb())
    val echoOnGreen: EchoAccents get() = EchoAccents.Custom(echoSea.toArgb(), echoSea.toArgb())

    companion object {
        /** The boards' colours, for boxlore's own theme in [dark] or light. */
        fun forTheme(primary: Int, tertiary: Int, dark: Boolean): StoryPalette {
            val primaryTurn = StoryTurn.of(if (dark) DarkPrimary else LightPrimary, primary)
            val tertiaryTurn = StoryTurn.of(if (dark) DarkTertiary else LightTertiary, tertiary)
            val p = primaryTurn::apply
            val t = tertiaryTurn::apply
            return StoryPalette(
                container = p(0xFF3F347B),
                onContainer = p(0xFFECE7FF),
                dusk = p(0xFF21184F),
                vivid = p(0xFF5145D8),
                deep = p(0xFF261D58),
                primary = p(0xFF9C8CFF),
                onPrimary = p(0xFF21164B),
                podium = p(0xFFB3A7FF),
                bands = listOf(p(0xFF7566EE), p(0xFF4A3FA8), p(0xFF392F7C)),
                ink = p(0xFF161A20),
                nightFrom = p(0xFF2B2362),
                nightTo = p(0xFFDDD6FF),
                paper = p(0xFFF5F4EF),
                onInkQuiet = p(0xFFC9C2EA),
                pale = p(0xFFE5E0FF),
                paleBar = p(0xFFB7ABF0),
                green = t(0xFF274C41),
                onGreen = t(0xFFD0EFE3),
                onGreenQuiet = t(0xFFB5DCCD),
                greenTrack = t(0xFF3D6456),
                greenInk = t(0xFF123C32),
                slate = p(0xFF354258),
                onSlate = p(0xFFE2E8F3),
                slateBar = p(0xFF76859F),
                slateInk = p(0xFF202D42),
                echoDeep = p(0xFF2E2490),
                echoSea = t(0xFF36B28F),
                ownHue = primaryTurn.isOwnHue,
            )
        }

        // boxlore's own primary and tertiary, as the boards use them.
        private const val DarkPrimary = 0xFF9C8CFF
        private const val LightPrimary = 0xFF5145D8
        private const val DarkTertiary = 0xFF89C6B5
        private const val LightTertiary = 0xFF397B6D
    }
}

@Composable
internal fun rememberStoryPalette(): StoryPalette {
    val scheme = MaterialTheme.colorScheme
    val dark = LocalEffectiveDarkTheme.current
    val primary = scheme.primary.toArgb()
    val tertiary = scheme.tertiary.toArgb()
    return remember(primary, tertiary, dark) { StoryPalette.forTheme(primary, tertiary, dark) }
}

/** Moves a board colour from boxlore's hue to a theme's: the hue turns, the colourfulness scales, the tone stays. */
internal class StoryTurn private constructor(private val hueShift: Double, private val chromaScale: Double) {
    /** Within a few degrees of boxlore's own hue, Echo keeps its indigo. */
    val isOwnHue: Boolean get() = abs(hueShift) < OWN_HUE_DEGREES

    private val unchanged = abs(hueShift) < SAME_DEGREES && abs(chromaScale - 1.0) < SAME_CHROMA

    fun apply(boardColor: Long): Color {
        if (unchanged) return Color(boardColor)
        val hct = Hct.fromInt(boardColor.toInt())
        return Color(Hct.from((hct.hue + hueShift).mod(FULL_TURN), hct.chroma * chromaScale, hct.tone).toInt())
    }

    companion object {
        private const val FULL_TURN = 360.0
        private const val SAME_DEGREES = 0.5
        private const val SAME_CHROMA = 0.02
        private const val OWN_HUE_DEGREES = 12.0
        private const val MAX_CHROMA_SCALE = 1.6

        fun of(boardColor: Long, themeColor: Int): StoryTurn {
            val board = Hct.fromInt(boardColor.toInt())
            val theme = Hct.fromInt(themeColor)
            val shift = ((theme.hue - board.hue + FULL_TURN * 1.5).mod(FULL_TURN)) - FULL_TURN / 2
            val scale = if (board.chroma <= 0.0) 1.0 else (theme.chroma / board.chroma).coerceIn(0.0, MAX_CHROMA_SCALE)
            return StoryTurn(shift, scale)
        }
    }
}
