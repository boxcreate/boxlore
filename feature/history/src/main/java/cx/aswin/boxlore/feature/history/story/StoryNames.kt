package cx.aswin.boxlore.feature.history.story

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString

/**
 * Show names inside the story's sentences (and the genre on the share card), which cards give a colour of their own. A name is marked when it
 * is filled into a translated sentence, so it is found wherever the language puts it and whatever it says.
 */
internal object StoryNames {
    /** A private-use character: no show name or translation holds one. */
    private const val MARK = '\uE000'
    private const val SHOW = "show"

    /** [name], to fill into a sentence that [read] then reads. */
    fun mark(name: String): String = "$MARK$name$MARK"

    /** How many letters of [sentence] are read, without its marks. */
    fun length(sentence: String): Int = sentence.count { it != MARK }

    /** [sentence] without its marks, knowing where its show names are. */
    fun read(sentence: String): AnnotatedString = buildAnnotatedString {
        sentence.split(MARK).forEachIndexed { index, part ->
            // Every other part stood between two marks.
            if (index % 2 == 1) addStringAnnotation(SHOW, part, length, length + part.length)
            append(part)
        }
    }

    /** [sentence] from the resources, where square brackets mark the words to colour: "You’re a [midnight] listener". */
    fun readBrackets(sentence: String): AnnotatedString = read(sentence.replace('[', MARK).replace(']', MARK))

    /** [sentence] with its show names in [color]. */
    fun colored(sentence: AnnotatedString, color: Color): AnnotatedString = buildAnnotatedString {
        append(sentence)
        sentence.getStringAnnotations(SHOW, 0, sentence.length).forEach { addStyle(SpanStyle(color = color), it.start, it.end) }
    }
}

/** The group's name inside a sentence: a show's is marked, a genre's is not. */
@Composable
internal fun ChangeGroup.nameInSentence(): String = if (name != null && !isGenre) StoryNames.mark(name) else label()

/** The colour of the show names in the card's sentences: mint on dark cards, violet on light ones and on the green one. */
internal fun StoryCard.nameColor(palette: StoryPalette): Color = when (this) {
    StoryCard.FINISHES -> palette.paleBar
    StoryCard.WENT_QUIET -> palette.vivid
    else -> palette.onGreen
}
