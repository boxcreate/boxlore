package cx.aswin.boxlore.feature.settings.pages

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import cx.aswin.boxlore.core.prefs.FullPlayerStyle
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h780dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayerStyleSectionTest {
    @get:Rule val compose = createComposeRule()
    private val selected = mutableStateOf(FullPlayerStyle.STANDARD)
    private val choices = mutableListOf<String>()
    private val links = mutableListOf<String>()

    private fun render(large: Boolean = false, preview: AppearancePlayerPreview? = null) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalUriHandler provides object : UriHandler {
                    override fun openUri(uri: String) {
                        links.add(uri)
                    }
                },
                LocalDensity provides Density(density.density, if (large) 2f else 1f),
                LocalLayoutDirection provides if (large) LayoutDirection.Rtl else LayoutDirection.Ltr,
            ) {
                BoxLoreTheme(darkTheme = large) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        val pick = { style: String ->
                            choices.add(style)
                            selected.value = style
                        }
                        PlayerStyleSection(selected.value, pick, preview)
                    }
                }
            }
        }
    }

    @Test
    fun `selection changes only the player style and credit opens the design source`() {
        render()
        compose.onNodeWithText("Standard").assertIsSelected()
        compose.onNodeWithText(CREDIT, substring = true).assertDoesNotExist()
        compose.onNodeWithText("bunpod").performScrollTo().assertIsNotSelected().performTouchInput { click(center) }
        compose.mainClock.advanceTimeBy(64)
        assertEquals("Selection callback", listOf(FullPlayerStyle.BUNPOD), choices)
        assertEquals("Selected model", FullPlayerStyle.BUNPOD, selected.value)
        compose.onNodeWithText("bunpod").assertIsSelected()
        compose.onNodeWithText(CREDIT, substring = true).performClick()
        compose.onNodeWithText("Standard").performScrollTo().performClick()
        compose.mainClock.advanceTimeBy(64)
        compose.onNodeWithText("Standard").assertIsSelected()
        compose.onNodeWithText(CREDIT, substring = true).assertDoesNotExist()
        assertEquals(listOf(FullPlayerStyle.BUNPOD, FullPlayerStyle.STANDARD), choices)
        assertEquals(listOf("https://github.com/kamranbekirovyz/bunpod"), links)
    }

    @Test
    fun `every style has a tile that picks it, drawn by its own player`() {
        val drawn = mutableSetOf<String>()
        render { style, _, _, _ -> drawn += style }
        val names = listOf("Shape board", "Stack", "Headline", "Stage", "Wheel", "bunpod", "Standard")
        names.forEach { compose.onNode(hasText(it) and isSelectable()).performScrollTo().performClick().assertIsSelected() }
        val keys = with(FullPlayerStyle) { listOf(SHAPES, STACK, HEADLINE, STAGE, WHEEL, BUNPOD, STANDARD) }
        assertEquals(keys, choices)
        assertEquals(keys.toSet(), drawn)
    }

    @Test
    fun `large RTL text keeps every choice and design credit reachable`() {
        render(large = true)
        compose.onNodeWithText("Standard").assertIsDisplayed()
        compose.onNodeWithText("bunpod").performScrollTo().assertIsDisplayed().performTouchInput { click(center) }
        compose.mainClock.advanceTimeBy(64)
        assertEquals("Selection callback", listOf(FullPlayerStyle.BUNPOD), choices)
        compose.onNodeWithText("bunpod").assertIsSelected()
        compose.onNodeWithText(CREDIT, substring = true).performScrollTo().assertIsDisplayed().performClick()
        assertEquals(1, links.size)
    }

    private companion object {
        const val CREDIT = "Design inspired by BunPod"
    }
}
