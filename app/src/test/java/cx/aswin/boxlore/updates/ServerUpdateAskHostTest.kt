package cx.aswin.boxlore.updates

import android.app.Activity
import android.app.Application
import android.app.Dialog
import androidx.activity.ComponentActivity
import androidx.activity.ComponentDialog
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import cx.aswin.boxlore.core.designsystem.layout.BoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import cx.aswin.boxlore.core.network.AppUpdateAsk
import cx.aswin.boxlore.core.testing.BoxloreTestWindows
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

/**
 * The update page and prompt keep one window and one owner while the window crosses the tablet
 * gates (600dp wide, 480dp tall) and the 840dp split width in both directions, turns, and folds:
 * window changes never close them, never record the prompt twice, and leave every action working.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1300dp-h1300dp-mdpi", application = Application::class)
class ServerUpdateAskHostTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val window = mutableStateOf(BoxloreTestWindows.PHONE)
    private val screen = mutableStateOf<UpdateAskScreen>(UpdateAskScreen.None)
    private val promptAllowed = mutableStateOf(true)
    private val check = mutableStateOf(UpdateCheckState(UpdateCheckStatus.AVAILABLE, UpdateOffer(36, "0.0.36")))
    private var updates = 0
    private var checks = 0
    private var promptsShown = 0
    private var promptsClosed = 0
    private var keptListening = 0

    /** Both ways across each gate, turned, folded both ways, and back to the phone. */
    private val transitions = listOf(
        BoxloreTestWindows.W599_H900,
        BoxloreTestWindows.W600_H900,
        BoxloreTestWindows.W599_H900,
        BoxloreTestWindows.W839,
        BoxloreTestWindows.W841,
        BoxloreTestWindows.W839,
        BoxloreTestWindows.W900_H480,
        BoxloreTestWindows.W900_H479,
        BoxloreTestWindows.W900_H480,
        BoxloreTestWindows.TABLET,
        BoxloreTestWindows.TABLET_PORTRAIT,
        BoxloreTestWindows.FOLD_BOOK,
        BoxloreTestWindows.FOLD_TABLETOP,
        BoxloreTestWindows.FOLD_FLAT,
        BoxloreTestWindows.PHONE_LAND,
        BoxloreTestWindows.PHONE,
    )

    private fun render() {
        compose.setContent {
            BoxLoreTheme(darkTheme = false, dynamicColor = false) {
                CompositionLocalProvider(LocalBoxloreWindowLayout provides window.value) {
                    ServerUpdateAskContent(
                        screen = screen.value,
                        usesPlay = false,
                        promptAllowed = promptAllowed.value,
                        updaterOpen = false,
                        check = check.value,
                        onUpdate = { updates++ },
                        onCheck = { checks++ },
                        onPromptShown = { promptsShown++ },
                        onClosePrompt = {
                            promptsClosed++
                            screen.value = UpdateAskScreen.None
                        },
                        onKeepListening = {
                            keptListening++
                            screen.value = UpdateAskScreen.None
                        },
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    private fun move(to: BoxloreWindowLayout) {
        compose.runOnIdle { window.value = to }
        compose.waitForIdle()
    }

    private fun pressBack() {
        compose.runOnUiThread { (ShadowDialog.getLatestDialog() as ComponentDialog).onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    private fun shownDialog(): Dialog = ShadowDialog.getLatestDialog().also { assertTrue("a dialog is up", it.isShowing) }

    @Test
    fun `the required page stays through every window change and Back, and keeps both actions`() {
        screen.value = UpdateAskScreen.Required
        render()
        val page = shownDialog()
        compose.onNodeWithText(REQUIRED_TITLE).assertIsDisplayed()

        transitions.forEach { next ->
            move(next)
            assertSame("$next: the same page window", page, shownDialog())
            compose.onNodeWithText(REQUIRED_TITLE).assertIsDisplayed()
            compose.onNodeWithText(KEEP_LISTENING).performScrollTo().assertIsDisplayed()
            if (next == BoxloreTestWindows.FOLD_BOOK) {
                val title = compose.onNodeWithText(REQUIRED_TITLE).getUnclippedBoundsInRoot()
                assertTrue("$next: the title stays clear of the hinge", title.right.value <= 456f || title.left.value >= 477f)
            }
        }
        pressBack()
        assertTrue("Back never closes the page", page.isShowing)
        assertEquals(0, keptListening)

        compose.onNodeWithText(DOWNLOAD).performScrollTo().performClick()
        assertEquals(1, updates)
        compose.onNodeWithTag(UPDATE_REQUIRED_PAGE_TAG).assertIsDisplayed()

        compose.onNodeWithText(KEEP_LISTENING).performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(1, keptListening)
        compose.onNodeWithTag(UPDATE_REQUIRED_PAGE_TAG).assertDoesNotExist()
    }

    @Test
    fun `the prompt is recorded once, keeps its window through every change, and updates or closes once`() {
        screen.value = UpdateAskScreen.Prompt(LocalDate.of(2027, 1, 12))
        render()
        val prompt = shownDialog()
        compose.onNodeWithText("Update before January 12, 2027", substring = true).assertIsDisplayed()

        transitions.forEach { next ->
            move(next)
            assertSame("$next: the same prompt window", prompt, shownDialog())
            compose.onNodeWithText(NOT_NOW).assertIsDisplayed()
        }
        assertEquals("window changes never count as another showing", 1, promptsShown)
        assertEquals(0, promptsClosed)

        compose.onNodeWithText(DOWNLOAD).performClick()
        compose.waitForIdle()
        assertEquals(1, updates)
        assertEquals(1, promptsClosed)
        compose.onNodeWithTag(UPDATE_PROMPT_TAG).assertDoesNotExist()

        screen.value = UpdateAskScreen.Prompt(null)
        compose.waitForIdle()
        move(BoxloreTestWindows.TABLET)
        pressBack()
        assertEquals("Back puts it off", 2, promptsClosed)
        assertEquals(1, updates)
    }

    @Test
    fun `the prompt waits while it is not allowed or no update is found, and gives way to the required page`() {
        promptAllowed.value = false
        check.value = UpdateCheckState(UpdateCheckStatus.CHECKING)
        screen.value = UpdateAskScreen.Prompt(null)
        render()
        compose.onNodeWithTag(UPDATE_PROMPT_TAG).assertDoesNotExist()

        compose.runOnIdle { promptAllowed.value = true }
        compose.onNodeWithTag(UPDATE_PROMPT_TAG).assertDoesNotExist()
        compose.runOnIdle { check.value = UpdateCheckState(UpdateCheckStatus.CURRENT) }
        compose.onNodeWithTag(UPDATE_PROMPT_TAG).assertDoesNotExist()
        assertEquals("never counted while it can't show", 0, promptsShown)

        compose.runOnIdle { check.value = UpdateCheckState(UpdateCheckStatus.AVAILABLE, UpdateOffer(36, "0.0.36")) }
        compose.onNodeWithText(NOT_NOW).assertIsDisplayed()
        assertEquals(1, promptsShown)

        compose.runOnIdle { screen.value = UpdateAskScreen.Required }
        compose.onNodeWithTag(UPDATE_PROMPT_TAG).assertDoesNotExist()
        compose.onNodeWithText(REQUIRED_TITLE).assertIsDisplayed()
    }

    @Test
    fun `with nothing to install, the page says so through window changes and checks again instead`() {
        check.value = UpdateCheckState(UpdateCheckStatus.CURRENT)
        screen.value = UpdateAskScreen.Required
        render()
        val page = shownDialog()
        listOf(BoxloreTestWindows.TABLET, BoxloreTestWindows.FOLD_BOOK, BoxloreTestWindows.PHONE).forEach { next ->
            move(next)
            assertSame("$next: the same page window", page, shownDialog())
            compose.onNodeWithText(NO_UPDATE, substring = true).assertIsDisplayed()
            compose.onNodeWithText(DOWNLOAD).assertDoesNotExist()
        }
        compose.onNodeWithText(CHECK).performScrollTo().performClick()
        assertEquals(1, checks)
        assertEquals(0, updates)

        compose.runOnIdle { check.value = UpdateCheckState(UpdateCheckStatus.AVAILABLE, UpdateOffer(36, "0.0.36")) }
        compose.onNodeWithText(NO_UPDATE, substring = true).assertDoesNotExist()
        compose.onNodeWithText(DOWNLOAD).performScrollTo().performClick()
        assertEquals(1, updates)
        assertSame("one page window throughout", page, shownDialog())
    }

    /**
     * With the real updater: the required page never covers the open updater, whether the ask arrives
     * while it is open, the connection drops and returns, or the window changes; Install stays
     * reachable, and closing the updater brings the page back.
     */
    @Test
    fun `the updater stays above the required page, and closing it brings the page back`() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        try {
            var installs = 0
            val installer = object : ApkInstaller {
                override suspend fun prepare(manifest: UpdateManifest, onState: (ApkInstallState) -> Unit): File = File.createTempFile("update", ".apk")
                override suspend fun launch(activity: Activity, manifest: UpdateManifest, file: File): Boolean {
                    installs++
                    return true
                }
            }
            val checker = UpdateChecker(UpdateSource { UpdateLookup(UpdateOffer(36, "0.0.36", updateManifest(36))) }, MemoryUpdateStore(), 35, 34)
            runBlocking { checker.check() }
            val appUpdates = AppUpdates(checker, false, installer, scope)
            val ask = MutableStateFlow<AppUpdateAsk>(AppUpdateAsk.None)
            val online = MutableStateFlow(true)
            val asks = ServerUpdateAsks(ask, online, MemoryUpdateAskStore(), 35, { LocalDate.of(2026, 12, 10) }, scope)
            compose.setContent {
                BoxLoreTheme(darkTheme = false, dynamicColor = false) {
                    CompositionLocalProvider(LocalBoxloreWindowLayout provides window.value) {
                        AppUpdatesHost(appUpdates, compose.activity) { ServerUpdateAskHost(asks, appUpdates, promptAllowed = true) }
                    }
                }
            }
            compose.runOnIdle { appUpdates.openAndDownload() }
            compose.onNodeWithText(INSTALL).assertIsDisplayed()
            var panel = shownDialog()

            // The newest window is on top: no page window may open after the updater's.
            fun updaterOnTop(why: String) {
                compose.waitForIdle()
                compose.onNodeWithTag(UPDATE_REQUIRED_PAGE_TAG).assertDoesNotExist()
                compose.onNodeWithText(INSTALL).assertIsDisplayed()
                assertSame("$why: the updater is the top window", panel, shownDialog())
            }
            compose.runOnIdle { ask.value = AppUpdateAsk.Required }
            updaterOnTop("the ask arrives")
            compose.runOnIdle { online.value = false }
            compose.runOnIdle { online.value = true }
            updaterOnTop("the connection drops and returns")
            listOf(BoxloreTestWindows.TABLET, BoxloreTestWindows.FOLD_FLAT, BoxloreTestWindows.PHONE).forEach { next ->
                move(next)
                updaterOnTop("$next")
            }
            compose.onNodeWithText(INSTALL).performClick()
            compose.waitForIdle()
            assertEquals(1, installs)

            compose.onNodeWithContentDescription(CLOSE_UPDATES).performClick()
            compose.onNodeWithTag(UPDATE_REQUIRED_PAGE_TAG).assertIsDisplayed()
            val page = shownDialog()
            compose.onNodeWithText(DOWNLOAD).performScrollTo().performClick()
            compose.waitForIdle()
            panel = shownDialog()
            assertTrue("the updater opens as a new window", panel !== page)
            updaterOnTop("the page's own update")
        } finally {
            scope.cancel()
        }
    }

    private companion object {
        const val REQUIRED_TITLE = "Update boxlore to keep listening"
        const val KEEP_LISTENING = "Keep listening to downloads"
        const val DOWNLOAD = "Download update"
        const val NOT_NOW = "Not now"
        const val NO_UPDATE = "no update you can install yet"
        const val CHECK = "Check for updates"
        const val INSTALL = "Install update"
        const val CLOSE_UPDATES = "Close updates"
    }
}
