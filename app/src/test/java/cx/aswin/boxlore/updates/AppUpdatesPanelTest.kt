package cx.aswin.boxlore.updates

import android.app.Activity
import android.app.Application
import android.os.Looper
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.core.app.ApplicationProvider
import cx.aswin.boxlore.R
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import cx.aswin.boxlore.core.testing.BoxloreTestWindows
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class AppUpdatesPanelTest {
    @get:Rule val composeRule = createComposeRule()

    private val window = mutableStateOf(BoxloreTestWindows.PHONE)

    private fun installer(onPrepare: suspend ((ApkInstallState) -> Unit) -> File = { error("This test never downloads") }) = object : ApkInstaller {
        override suspend fun prepare(manifest: UpdateManifest, onState: (ApkInstallState) -> Unit): File = onPrepare(onState)
        override suspend fun launch(activity: Activity, manifest: UpdateManifest, file: File): Boolean = error("This test never installs")
    }

    private fun text(@StringRes id: Int): String = ApplicationProvider.getApplicationContext<Application>().getString(id)

    private fun showPanel(updates: AppUpdates) {
        composeRule.setContent {
            BoxLoreTheme(darkTheme = false, dynamicColor = false) {
                CompositionLocalProvider(LocalBoxloreWindowLayout provides window.value) { AppUpdatesPanel(updates, {}, {}) }
            }
        }
    }

    @Test fun `a first check shows only the Check button's loader, and a re-check over an offer shows one bar`() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        try {
            composeRule.mainClock.autoAdvance = false // The loaders spin while the check runs.
            val first = UpdateChecker(UpdateSource { awaitCancellation() }, MemoryUpdateStore(), 28, 34)
            val firstCheck = AppUpdates(first, false, installer(), scope).apply { open() }
            val shown = mutableStateOf(firstCheck)
            composeRule.setContent {
                BoxLoreTheme(darkTheme = false, dynamicColor = false) {
                    CompositionLocalProvider(LocalBoxloreWindowLayout provides window.value) { AppUpdatesPanel(shown.value, {}, {}) }
                }
            }
            composeRule.mainClock.advanceTimeBy(100)
            composeRule.onNodeWithTag(UPDATES_CHECK_LOADER_TAG, useUnmergedTree = true).assertExists()
            composeRule.onNodeWithTag(UPDATES_TOP_PROGRESS_TAG).assertDoesNotExist()

            var lookups = 0
            val again = UpdateChecker(
                UpdateSource { if (lookups++ == 0) UpdateLookup(UpdateOffer(29, "0.0.29", updateManifest())) else awaitCancellation() },
                MemoryUpdateStore(),
                28,
                34,
            )
            runBlocking { again.check() }
            val recheck = AppUpdates(again, false, installer(), scope).apply { open() }
            composeRule.runOnIdle { shown.value = recheck }
            composeRule.mainClock.advanceTimeBy(100)
            assertEquals(UpdateCheckStatus.CHECKING, again.state.value.status)
            composeRule.onAllNodesWithTag(UPDATES_TOP_PROGRESS_TAG).assertCountEquals(1)
            composeRule.onNodeWithTag(UPDATES_CHECK_LOADER_TAG, useUnmergedTree = true).assertDoesNotExist()
        } finally {
            scope.cancel()
        }
    }

    @Test fun `a download reports its progress, and the main actions are full-width 56dp pills`() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        try {
            val checker = UpdateChecker(UpdateSource { UpdateLookup(UpdateOffer(29, "0.0.29", updateManifest())) }, MemoryUpdateStore(), 28, 34)
            runBlocking { checker.check() }
            val updates = AppUpdates(
                checker,
                false,
                installer { onState ->
                onState(ApkInstallState(ApkInstallStage.DOWNLOADING, 0.4f))
                awaitCancellation()
            },
                scope
            )
            updates.open(checkNow = false)
            showPanel(updates)
            val panel = composeRule.onNode(isDialog()).getUnclippedBoundsInRoot()
            val download = composeRule.onNodeWithText("Download update").getUnclippedBoundsInRoot()
            assertTrue("Download is ${download.height} tall", download.height >= 56.dp)
            assertTrue("Download spans the page", download.width >= panel.width - 48.dp - 1.dp)
            composeRule.mainClock.autoAdvance = false
            composeRule.onNodeWithText("Download update").performClick()
            composeRule.mainClock.advanceTimeBy(100)
            composeRule.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo(0.4f, 0f..1f))).assertExists()
        } finally {
            scope.cancel()
        }
    }

    @Test fun `upcoming changes open from their row, say so to TalkBack, and stay open across the tablet width`() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        try {
            val checker = UpdateChecker(UpdateSource { UpdateLookup(upcoming = "Smoother playback between shows") }, MemoryUpdateStore(), 28, 34)
            runBlocking { checker.check() }
            val updates = AppUpdates(checker, false, installer(), scope).apply { open(checkNow = false) }
            window.value = BoxloreTestWindows.W599_H900
            showPanel(updates)
            val row = composeRule.onNodeWithTag(UPDATES_UPCOMING_ROW_TAG)
            row.assert(SemanticsMatcher.keyIsDefined(SemanticsActions.Expand))
            composeRule.onNodeWithText("Smoother playback between shows").assertDoesNotExist()
            row.performClick()
            composeRule.onNodeWithText("Smoother playback between shows").performScrollTo().assertIsDisplayed()
            row.assert(SemanticsMatcher.keyIsDefined(SemanticsActions.Collapse))
            listOf(BoxloreTestWindows.W600_H900, BoxloreTestWindows.W599_H900).forEach { next ->
                composeRule.runOnIdle { window.value = next }
                composeRule.onNodeWithText("Smoother playback between shows").performScrollTo().assertIsDisplayed()
            }
            composeRule.onNodeWithTag(UPDATES_UPCOMING_ROW_TAG).performScrollTo().performClick()
            composeRule.onNodeWithText("Smoother playback between shows").assertDoesNotExist()
        } finally {
            scope.cancel()
        }
    }

    @Test fun `long notes scroll without hiding download or close actions`() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        try {
            val notes = (1..60).joinToString("\n\n") { "Sample section $it. Release-note layout content for checking scrolling and action visibility." }
            val checker = UpdateChecker(UpdateSource { UpdateLookup(UpdateOffer(29, "0.0.29", updateManifest().copy(notes = notes))) }, MemoryUpdateStore(), 28, 34)
            runBlocking { checker.check() }
            val installer = object : ApkInstaller {
                override suspend fun prepare(manifest: UpdateManifest, onState: (ApkInstallState) -> Unit): File = error("This test only checks layout")
                override suspend fun launch(activity: Activity, manifest: UpdateManifest, file: File): Boolean = error("This test never installs")
            }
            val updates = AppUpdates(checker, false, installer, scope)
            updates.open()
            composeRule.setContent { MaterialTheme { AppUpdatesPanel(updates, {}, {}) } }
            composeRule.onNodeWithText("Download update").assertIsDisplayed()
            composeRule.onNodeWithContentDescription("Close updates").assertIsDisplayed()
            composeRule.onNodeWithText(notes.substringAfterLast("\n\n")).performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithText("Check for updates").assertDoesNotExist()
            composeRule.onNodeWithText("Download update").assertIsDisplayed()
            composeRule.onNodeWithContentDescription("Close updates").assertIsDisplayed()
        } finally {
            scope.cancel()
        }
    }

    @Test fun `available screen shows reviewed notes and download before installation`() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        try {
            var downloads = 0
            var installClicks = 0
            val checker = UpdateChecker(UpdateSource { UpdateLookup(UpdateOffer(29, "0.0.29", updateManifest())) }, MemoryUpdateStore(), 28, 34)
            runBlocking { checker.check() }
            val installer = object : ApkInstaller {
                override suspend fun prepare(manifest: UpdateManifest, onState: (ApkInstallState) -> Unit): File {
                    downloads++
                    return File("fixture")
                }
                override suspend fun launch(activity: Activity, manifest: UpdateManifest, file: File): Boolean = true
            }
            val updates = AppUpdates(checker, false, installer, scope)
            updates.open()
            composeRule.setContent { MaterialTheme { AppUpdatesPanel(updates, { installClicks++ }, {}) } }
            composeRule.onNodeWithText("Version 0.0.29").assertIsDisplayed()
            composeRule.onNodeWithText("Improved playback").assertIsDisplayed()
            assertEquals(0, downloads)
            composeRule.onNodeWithText("Download update").performClick()
            composeRule.onNodeWithText("Install update").assertIsDisplayed().performClick()
            assertEquals(1, downloads)
            assertEquals(1, installClicks)
        } finally {
            scope.cancel()
        }
    }

    @Test fun `manual check failure has recovery and cannot claim up to date`() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        try {
            val checker = UpdateChecker(UpdateSource { error("offline fixture") }, MemoryUpdateStore(), 28, 34)
            runBlocking { checker.check() }
            val installer = object : ApkInstaller {
                override suspend fun prepare(manifest: UpdateManifest, onState: (ApkInstallState) -> Unit): File = error("No download during check")
                override suspend fun launch(activity: Activity, manifest: UpdateManifest, file: File): Boolean = error("No install during check")
            }
            val updates = AppUpdates(checker, false, installer, scope)
            updates.open()
            composeRule.setContent { MaterialTheme { AppUpdatesPanel(updates, {}, {}) } }
            composeRule.onNodeWithText("Couldn’t check for updates. Try again later.").assertIsDisplayed()
            composeRule.onNodeWithText("Check for updates").assertIsDisplayed()
            composeRule.onNodeWithText("You’re up to date").assertDoesNotExist()
        } finally {
            scope.cancel()
        }
    }

    @Test fun `a failed or blocked Play check leads to Google Play and can still try again, across window sizes`() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        try {
            var lookups = 0
            var blocked = false
            // Play refuses to answer for a Play build it didn't install (or is unavailable); later it
            // lists an update it won't install right now (low storage), which is never about Android.
            val checker = UpdateChecker(
                UpdateSource {
                lookups++
                if (!blocked) error("app not owned")
                UpdateLookup(incompatible = true)
            },
                MemoryUpdateStore(),
                28,
                34
            )
            runBlocking { checker.check() }
            val installer = object : ApkInstaller {
                override suspend fun prepare(manifest: UpdateManifest, onState: (ApkInstallState) -> Unit): File = error("Play builds never download")
                override suspend fun launch(activity: Activity, manifest: UpdateManifest, file: File): Boolean = error("Play builds never install")
            }
            val updates = AppUpdates(checker, true, installer, scope)
            updates.open()
            var opens = 0
            val window = mutableStateOf(DpSize(360.dp, 740.dp))
            composeRule.setContent {
                MaterialTheme {
                    Box(Modifier.size(window.value)) { AppUpdatesPanel(updates, {}, {}, onOpenPlay = { opens++ }) }
                }
            }
            for (size in listOf(DpSize(600.dp, 900.dp), DpSize(1280.dp, 800.dp), DpSize(840.dp, 479.dp), DpSize(360.dp, 740.dp))) {
                composeRule.runOnIdle { window.value = size }
                composeRule.onNodeWithText("Couldn’t check Google Play for updates").assertIsDisplayed()
                composeRule.onNodeWithText("Open Google Play").performScrollTo().assertIsDisplayed()
                composeRule.onNodeWithText("Couldn’t check for updates. Try again later.").assertDoesNotExist()
            }
            composeRule.onNodeWithText("Open Google Play").performClick()
            assertEquals(1, opens)
            val before = lookups
            blocked = true
            composeRule.onNodeWithText("Try again").performScrollTo().performClick()
            composeRule.waitForIdle()
            assertEquals(before + 1, lookups)

            for (size in listOf(DpSize(600.dp, 900.dp), DpSize(599.dp, 900.dp), DpSize(840.dp, 479.dp), DpSize(360.dp, 740.dp))) {
                composeRule.runOnIdle { window.value = size }
                composeRule.onNodeWithText(text(R.string.updates_play_blocked)).assertIsDisplayed()
                composeRule.onNodeWithText(text(R.string.updates_incompatible)).assertDoesNotExist()
                composeRule.onNodeWithText("Open Google Play").performScrollTo().assertIsDisplayed()
            }
            composeRule.onNodeWithText("Open Google Play").performClick()
            assertEquals(2, opens)
        } finally {
            scope.cancel()
        }
    }

    @Test fun `a failed direct check keeps its own message and no Google Play button`() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        try {
            val checker = UpdateChecker(UpdateSource { error("offline fixture") }, MemoryUpdateStore(), 28, 34)
            runBlocking { checker.check() }
            val installer = object : ApkInstaller {
                override suspend fun prepare(manifest: UpdateManifest, onState: (ApkInstallState) -> Unit): File = error("No download during check")
                override suspend fun launch(activity: Activity, manifest: UpdateManifest, file: File): Boolean = error("No install during check")
            }
            val updates = AppUpdates(checker, false, installer, scope)
            updates.open()
            composeRule.setContent { MaterialTheme { AppUpdatesPanel(updates, {}, {}, onOpenPlay = { error("direct builds never open Play") }) } }
            composeRule.onNodeWithText("Couldn’t check for updates. Try again later.").assertIsDisplayed()
            composeRule.onNodeWithText("Open Google Play").assertDoesNotExist()
        } finally {
            scope.cancel()
        }
    }

    @Test fun `interrupted installer verification stays ready and duplicate taps cannot launch twice`() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        try {
            var launches = 0
            val checker = UpdateChecker(UpdateSource { UpdateLookup(UpdateOffer(29, "0.0.29", updateManifest())) }, MemoryUpdateStore(), 28, 34)
            runBlocking { checker.check() }
            val installer = object : ApkInstaller {
                override suspend fun prepare(manifest: UpdateManifest, onState: (ApkInstallState) -> Unit): File = File("fixture")
                override suspend fun launch(activity: Activity, manifest: UpdateManifest, file: File): Boolean {
                    launches++
                    awaitCancellation()
                }
            }
            val updates = AppUpdates(checker, false, installer, scope)
            updates.download()
            shadowOf(Looper.getMainLooper()).idle()
            val activity = Robolectric.buildActivity(Activity::class.java).get()
            val install = scope.launch { updates.install(activity) }
            scope.launch { updates.install(activity) }
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(1, launches)
            assertEquals(ApkInstallStage.VERIFYING, updates.install.value.stage)
            install.cancel()
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(ApkInstallStage.READY, updates.install.value.stage)
        } finally {
            scope.cancel()
        }
    }

    @Test fun `unknown sources settings return keeps download and installation action`() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        try {
            var allowed = false
            var downloads = 0
            var launches = 0
            val checker = UpdateChecker(UpdateSource { UpdateLookup(UpdateOffer(29, "0.0.29", updateManifest())) }, MemoryUpdateStore(), 28, 34)
            runBlocking { checker.check() }
            val session = MemoryUpdateSessionStore()
            val installer = object : ApkInstaller {
                override suspend fun prepare(manifest: UpdateManifest, onState: (ApkInstallState) -> Unit): File {
                    downloads++
                    return File("verified-fixture")
                }
                override suspend fun launch(activity: Activity, manifest: UpdateManifest, file: File): Boolean {
                    launches++
                    return allowed
                }
            }
            val updates = AppUpdates(checker, false, installer, scope, session)
            val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
            updates.open()
            updates.download()
            shadowOf(Looper.getMainLooper()).idle()
            scope.launch { updates.install(activity) }
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(ApkInstallStage.PERMISSION, updates.install.value.stage)
            assertEquals(true, updates.visible.value)
            assertEquals(true, session.visible)
            allowed = true
            updates.foreground()
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(1, launches) // Returning from Settings never auto-starts the installer.
            scope.launch { updates.install(activity) }
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(ApkInstallStage.READY, updates.install.value.stage)
            assertEquals(1, downloads)
            assertEquals(2, launches)
            assertEquals(true, updates.visible.value)
        } finally {
            scope.cancel()
        }
    }
}
