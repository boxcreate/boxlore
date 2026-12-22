package cx.aswin.boxlore.feature.history.story

import android.app.Application
import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A story's month and teaser are never cut off, on the card or on the earlier months' tiles, however small the phone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w900dp-h2000dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StoryMonthFitTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private data class Phone(val widthDp: Int, val fontScale: Float, val language: String)

    private var phone by mutableStateOf(Phone(360, 1f, "en"))
    private var month by mutableStateOf(YearMonth.of(2026, 9))

    @Test
    fun `the card shows the whole month and its whole teaser`() {
        show { StoryEntryCard(storyMonth(month), isNew = true, onOpen = {}) }
        assertNoneCut()
        assertNoneCut(months = listOf(12), tag = STORY_TEASER_TAG)
    }

    @Test
    fun `an earlier month's tile shows the whole month, with last year's year, and its whole teaser`() {
        show { EarlierStoriesSection(List(2) { storyMonth(month) }, LocalDate.of(2027, 1, 5), expanded = false, tilesPerRow = 2, onExpand = {}, onOpen = {}) }
        assertNoneCut(months = listOf(5, 9, 12))
        assertNoneCut(months = listOf(12), tag = STORY_TEASER_TAG)
    }

    private fun storyMonth(month: YearMonth) = StoryMonth(month, totalMs = 45_240_000L, EchoOutfit.TROPHY, lead)

    /** The longest teaser there is: a genre's hours went to another. */
    private val lead = run {
        val shows = listOf(StoryShow("a", "The Daily", "a", 1L), StoryShow("b", "Serial", "b", 1L))
        val lost = ChangeGroup("Technology", 60 * HOUR, 12 * HOUR, shows)
        val main = ChangeGroup("Fiction", 0L, 40 * HOUR, shows)
        StoryInsight.Changed(1f, ChangeKind.TOOK_OVER, 60 * HOUR, 52 * HOUR, listOf(lost, main), main, lost)
    }

    private fun show(content: @Composable () -> Unit) = compose.setContent {
        val base = LocalContext.current
        val local = base.createConfigurationContext(Configuration(LocalConfiguration.current).apply { setLocale(Locale.forLanguageTag(phone.language)) })
        CompositionLocalProvider(
            LocalContext provides local,
            LocalConfiguration provides local.resources.configuration,
            LocalResources provides local.resources,
            LocalDensity provides Density(LocalDensity.current.density, phone.fontScale),
        ) {
            BoxLoreTheme(dynamicColor = false) { Box(Modifier.requiredWidth((phone.widthDp - 32).dp)) { content() } }
        }
    }

    private fun assertNoneCut(months: List<Int> = (1..12).toList(), tag: String = STORY_MONTH_TAG) {
        val sizes = listOf(320 to 1f, 320 to 1.3f, 360 to 1f, 360 to 1.3f, 393 to 1f, 412 to 2f)
        val phones = listOf("en", "de", "es", "fr", "pt-BR").flatMap { language -> sizes.map { (width, scale) -> Phone(width, scale, language) } }
        val cut = phones.flatMap { next -> months.mapNotNull { number -> cutMonth(next, number, tag) } }
        assertEquals(emptyList<String>(), cut)
    }

    /** What is cut off on [next] in month [number], or null. */
    private fun cutMonth(next: Phone, number: Int, tag: String): String? {
        compose.runOnIdle {
            phone = next
            month = YearMonth.of(2026, number)
        }
        compose.waitForIdle()
        val shown = compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().map { node ->
            mutableListOf<TextLayoutResult>().also { node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(it) }.single()
        }
        if (shown.isEmpty()) return "$next: nothing shown"
        return shown.firstOrNull { it.isCut() || it.breaksAWord() }?.let { "$next: ${it.layoutInput.text}" }
    }

    private fun TextLayoutResult.isCut(): Boolean =
        multiParagraph.didExceedMaxLines || (0 until lineCount).any { isLineEllipsized(it) || getLineRight(it) > size.width + 1f }

    /** Whether a line ends inside a word, as when a word is wider than its room. */
    private fun TextLayoutResult.breaksAWord(): Boolean {
        val text = layoutInput.text.text
        return (0 until lineCount - 1).any { line ->
            val end = getLineEnd(line)
            end in 1 until text.length && text[end - 1].isLetterOrDigit() && text[end].isLetterOrDigit()
        }
    }

    private companion object {
        const val HOUR = 3_600_000L
    }
}
