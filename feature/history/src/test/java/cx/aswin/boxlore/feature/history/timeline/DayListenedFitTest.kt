package cx.aswin.boxlore.feature.history.timeline

import android.app.Application
import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A day's listening is never cut off under its date, however short the day was. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w400dp-h890dp-xhdpi", application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DayListenedFitTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private data class Shown(val locale: Locale, val rail: RailSize, val fontScale: Float, val ms: Long)

    @Test
    fun `a day's listening fits under its date in every language`() {
        var shown by mutableStateOf(Shown(Locale.ENGLISH, RailSize.Usual, 1f, SECONDS))
        compose.setContent {
            val local = LocalContext.current.createConfigurationContext(Configuration(LocalConfiguration.current).apply { setLocale(shown.locale) })
            CompositionLocalProvider(
                LocalContext provides local,
                LocalConfiguration provides local.resources.configuration,
                LocalResources provides local.resources,
                LocalDensity provides Density(LocalDensity.current.density, shown.fontScale),
            ) {
                BoxLoreTheme(darkTheme = true, dynamicColor = false) { Box(Modifier.width(shown.rail.width)) { DayListened(shown.ms) } }
            }
        }
        val cut = LANGUAGES.flatMap { locale -> RailSize.entries.flatMap { rail -> listOf(1f, 1.3f, 2f).flatMap { scale -> listOf(SECONDS, WITH_MINUTES, LONG_DAY).map { Shown(locale, rail, scale, it) } } } }.filter {
            compose.runOnIdle { shown = it }
            compose.waitForIdle()
            layout().hasVisualOverflow
        }
        assertEquals(emptyList<Shown>(), cut)
    }

    private fun layout(): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        val node = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)).fetchSemanticsNode()
        compose.runOnIdle { node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results) }
        return results.single()
    }

    private companion object {
        const val SECONDS = 40_000L
        const val WITH_MINUTES = (9 * 60 + 59) * 60_000L
        const val LONG_DAY = (12 * 60 + 34) * 60_000L
        val LANGUAGES = listOf("en", "de", "es", "fr", "pt-BR").map(Locale::forLanguageTag)
    }
}
