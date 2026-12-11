package cx.aswin.boxlore.feature.settings.pages

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import cx.aswin.boxlore.core.testing.BoxloreTestWindows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Privacy's panels are solid and the same at every size; the page keeps its place and its policy link through resizes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w1400dp-h1400dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PrivacySettingsPageTest {
    @get:Rule val compose = createComposeRule()

    @Test fun `promise pills look the same on phones and tablets, and the page keeps its scroll both ways`() {
        val window = mutableStateOf(BoxloreTestWindows.PHONE)
        var surface = 0
        var destructive: AnalyticsCardColors? = null
        var errorContainer = 0
        compose.setContent {
            val size = window.value
            CompositionLocalProvider(LocalBoxloreWindowLayout provides size) {
                Box(Modifier.width(size.widthDp.dp).height(size.heightDp.dp)) {
                    BoxLoreTheme(dynamicColor = false) {
                        surface = MaterialTheme.colorScheme.surfaceContainerHigh.toArgb()
                        errorContainer = MaterialTheme.colorScheme.errorContainer.toArgb()
                        destructive = analyticsCardColors(destructive = true)
                        PrivacySettingsPage("test-deletion-id", false, PrivacySettingsActions({}, {}, {}, {}, {}), {})
                    }
                }
            }
        }
        compose.waitForIdle()
        assertEquals(errorContainer, destructive?.container?.toArgb())
        val pill = { compose.onAllNodesWithTag(PRIVACY_PROMISE_PILL_TAG).onFirst().captureToImage().asAndroidBitmap().getPixel(2, 10) }
        val phonePill = pill()
        assertEquals(surface, phonePill)
        val scrollable = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
        compose.onNodeWithText("Reset recommendations", substring = true).performScrollTo()
        val offset = { compose.onNode(scrollable).fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value() }
        val scrolled = offset()
        assertTrue(scrolled > 0f)
        for (size in listOf(BoxloreTestWindows.TABLET, BoxloreTestWindows.PHONE)) {
            compose.runOnIdle { window.value = size }
            compose.waitForIdle()
            assertTrue("$size keeps the page's place", offset() > 0f)
        }
        compose.runOnIdle { window.value = BoxloreTestWindows.TABLET }
        compose.onAllNodesWithTag(PRIVACY_PROMISE_PILL_TAG).onFirst().performScrollTo()
        assertEquals(phonePill, pill())
    }

    @Test fun `the full privacy policy link opens boxlore's policy before and after resizes`() {
        val window = mutableStateOf(BoxloreTestWindows.PHONE)
        val opened = mutableListOf<String>()
        val links = object : UriHandler {
            override fun openUri(uri: String) {
                opened += uri
            }
        }
        compose.setContent {
            val size = window.value
            CompositionLocalProvider(LocalBoxloreWindowLayout provides size, LocalUriHandler provides links) {
                Box(Modifier.width(size.widthDp.dp).height(size.heightDp.dp)) {
                    BoxLoreTheme(dynamicColor = false) {
                        PrivacySettingsPage("test-deletion-id", false, PrivacySettingsActions({}, {}, {}, {}, {}), {})
                    }
                }
            }
        }
        val sizes = listOf(BoxloreTestWindows.PHONE, BoxloreTestWindows.TABLET, BoxloreTestWindows.PHONE)
        for (size in sizes) {
            compose.runOnIdle { window.value = size }
            compose.onNodeWithTag(PRIVACY_FULL_POLICY_TAG).performScrollTo().performClick()
        }
        compose.runOnIdle { assertEquals(sizes.map { "https://boxlore.in/privacy/" }, opened) }
    }
}
