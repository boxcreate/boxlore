package cx.aswin.boxlore.feature.explore.lore

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.graphics.shapes.RoundedPolygon

/**
 * The colours of one Lore question. [ground] fills the page and [ink] is its text; [shape] carries
 * the question in [onShape], with the big [word] on top. [soft] backs the quieter buttons and
 * [track] is the unplayed part of the ring around the shape. Turned over, the shape is [answer] with
 * [onAnswer] on it: light in every theme, so the two sides are never mistaken for each other.
 */
@Immutable
internal data class LorePalette(
    val ground: Color,
    val ink: Color,
    val shape: Color,
    val onShape: Color,
    val soft: Color,
    val word: Color,
    val track: Color,
    val answer: Color,
    val onAnswer: Color,
)

@Immutable
internal data class LoreButtonColors(val container: Color, val ink: Color)

internal fun lerp(from: LorePalette, to: LorePalette, amount: Float): LorePalette = when (amount) {
    0f -> from
    1f -> to
    else -> LorePalette(
        ground = lerp(from.ground, to.ground, amount),
        ink = lerp(from.ink, to.ink, amount),
        shape = lerp(from.shape, to.shape, amount),
        onShape = lerp(from.onShape, to.onShape, amount),
        soft = lerp(from.soft, to.soft, amount),
        word = lerp(from.word, to.word, amount),
        track = lerp(from.track, to.track, amount),
        answer = lerp(from.answer, to.answer, amount),
        onAnswer = lerp(from.onAnswer, to.onAnswer, amount),
    )
}

/**
 * How a question looks, picked by its first word: each word keeps one Material shape and one set of
 * colours, so a listener learns them. [Other] is for every other opening and for Lore's own pages;
 * [Trouble] is the page for a deck that couldn't load.
 */
internal enum class LoreLook(
    private val ground: Long,
    private val ink: Long,
    private val shape: Long,
    private val onShape: Long,
    private val soft: Long,
    private val darkGround: Long,
    private val darkSoft: Long,
) {
    Why(0xFFAFC8FF, 0xFF0B1B57, 0xFF2346C4, 0xFFDCE6FF, 0xFFCFDDFF, 0xFF0A1030, 0xFF1B2656),
    How(0xFF7FDDCB, 0xFF00302A, 0xFF0B6257, 0xFFC9F7EC, 0xFFA9EBDD, 0xFF081F1C, 0xFF194D46),
    Who(0xFFFFC857, 0xFF1B1F5E, 0xFF2B2F86, 0xFFFFE3A3, 0xFFFFDD96, 0xFF090A1D, 0xFF191C4D),
    What(0xFFFF7A45, 0xFF2B0B00, 0xFF2018C8, 0xFFFFF2A0, 0xFFFF9D74, 0xFF09081F, 0xFF1C194D),
    Is(0xFFFFB1A8, 0xFF4A0607, 0xFFBE2A26, 0xFFFFE1DD, 0xFFFFCBC5, 0xFF1F0808, 0xFF4D1B19),
    Did(0xFFE7B8F0, 0xFF35083F, 0xFF7A2A8C, 0xFFFBE3FF, 0xFFF1D0F7, 0xFF1A091D, 0xFF43194D),
    Where(0xFFFFD3E2, 0xFF4A0A26, 0xFF8C1D4B, 0xFFFFE6EF, 0xFFFFE4ED, 0xFF1F0811, 0xFF4D192F),
    When(0xFFD9E88A, 0xFF1F2700, 0xFF3F4E00, 0xFFF0F8C4, 0xFFE6F1AF, 0xFF1A1F08, 0xFF434D19),
    Can(0xFFBFE9FF, 0xFF002C42, 0xFF00496B, 0xFFDDF3FF, 0xFFD6F1FF, 0xFF08171F, 0xFF193C4D),
    Are(0xFFFFE08A, 0xFF332300, 0xFF6B4A00, 0xFFFFEFC2, 0xFFFFE9AE, 0xFF1F1808, 0xFF4D3D19),
    Does(0xFFC9F2D0, 0xFF06301B, 0xFF0F5230, 0xFFDDF8E2, 0xFFDBF7E0, 0xFF081F13, 0xFF194D33),
    Other(0xFFE5E0FF, 0xFF261D58, 0xFF5145D8, 0xFFFFFFFF, 0xFFF1EEFF, 0xFF0A081F, 0xFF1E194D),
    Trouble(0xFFE5E0FF, 0xFF261D58, 0xFF5145D8, 0xFFFFFFFF, 0xFFF1EEFF, 0xFF0A081F, 0xFF1E194D),
    ;

    /** The shape's outline, worked out once: every question with this word shares it. */
    val outline: LoreOutline by lazy { LoreOutline(material()) }

    /** The colours for the theme; [pureBlack] keeps a true black page for people who chose one. */
    fun palette(dark: Boolean, pureBlack: Boolean = false): LorePalette = if (dark) {
        val page = if (pureBlack) Color.Black else Color(darkGround)
        LorePalette(
            ground = page,
            ink = Color(onShape),
            shape = Color(shape),
            onShape = Color(onShape),
            soft = Color(darkSoft),
            word = Color(onShape),
            track = lerp(page, Color(onShape), DARK_TRACK),
            answer = answer,
            onAnswer = Color(ink),
        )
    } else {
        LorePalette(
            ground = Color(ground),
            ink = Color(ink),
            shape = Color(shape),
            onShape = Color(onShape),
            soft = Color(soft),
            word = Color(ground),
            track = Color(onShape),
            answer = answer,
            onAnswer = Color(ink),
        )
    }

    private val answer: Color get() = lerp(Color(soft), Color.White, ANSWER_TINT)

    /**
     * The colours of the button that leads to this look from a page that looks like [from]. Always
     * the bright ones, so it stands out in the dark theme too; the page's own colours swap places
     * when both questions start with the same word, or the button would vanish into the page.
     */
    fun button(from: LoreLook): LoreButtonColors = if (this == from || Color(ground) == Color(from.ground)) {
        LoreButtonColors(Color(shape), Color(onShape))
    } else {
        LoreButtonColors(Color(ground), Color(ink))
    }

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    private fun material(): RoundedPolygon = when (this) {
        Why -> MaterialShapes.Cookie4Sided
        How -> MaterialShapes.Sunny
        Who -> MaterialShapes.Ghostish
        What -> MaterialShapes.Gem
        Is -> MaterialShapes.Pill
        Did -> MaterialShapes.Clover4Leaf
        Where -> MaterialShapes.Arch
        When -> MaterialShapes.Cookie12Sided
        Can, Trouble -> MaterialShapes.Slanted
        Are -> MaterialShapes.Pentagon
        Does -> MaterialShapes.Clover8Leaf
        Other -> MaterialShapes.Cookie9Sided
    }

    companion object {
        private const val DARK_TRACK = 0.3f
        private const val ANSWER_TINT = 0.72f

        fun of(word: String): LoreLook {
            val letters = word.trim { !it.isLetter() }
            return entries.firstOrNull { it < Other && it.name.equals(letters, ignoreCase = true) } ?: Other
        }
    }
}

/**
 * One question split for the page: its first [word] big, the [rest] of the sentence under it. The
 * [answer] is the hint on the shape's other side, null when there is none to turn over to.
 */
@Immutable
internal data class LoreSlide(val key: String, val word: String, val rest: String, val look: LoreLook, val answer: String? = null) {
    val sentence: String get() = if (rest.isEmpty()) word else "$word $rest"

    companion object {
        private val Space = Regex("\\s+")

        fun of(key: String, sentence: String, look: LoreLook? = null, answer: String? = null): LoreSlide {
            val words = sentence.trim().split(Space, limit = 2)
            val word = words.first()
            return LoreSlide(key, word, words.getOrElse(1) { "" }.replace(Space, " "), look ?: LoreLook.of(word), answer?.trim()?.ifEmpty { null })
        }
    }
}
