package cx.aswin.boxlore.updates

import android.app.Activity
import android.app.Application
import android.app.Dialog
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.activity.ComponentActivity
import androidx.activity.ComponentDialog
import androidx.annotation.StringRes
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.ScrollAxisRange
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.window.Dialog as ComposeDialog
import cx.aswin.boxlore.R
import cx.aswin.boxlore.connectivity.AndroidConnectivityObserver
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
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowNetworkCapabilities

/**
 * The update page and prompt keep one window and one owner while the window crosses the tablet
 * gates (600dp wide, 480dp tall) and the 840dp split width in both directions, turns, and folds:
 * window changes never close them, never record the prompt twice, and leave every action working.
 * The page always wins over messages and polls, and the prompt never follows a release message in
 * the same session.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1300dp-h1300dp-mdpi", application = Application::class)
class ServerUpdateAskHostTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val window = mutableStateOf(BoxloreTestWindows.PHONE)
    private val screen = mutableStateOf<UpdateAskScreen>(UpdateAskScreen.None)
    private val promptAllowed = mutableStateOf(true)
    private val usesPlay = mutableStateOf(false)
    private val check = mutableStateOf(UpdateCheckState(UpdateCheckStatus.AVAILABLE, UpdateOffer(36, "0.0.36")))
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var updates = 0
    private var checks = 0
    private var promptsShown = 0
    private var promptsClosed = 0
    private var pagesShown = 0
    private var continued = 0

    /** What the page offered at each choice, as `app_update_ask_action` names it. */
    private val choiceOffers = mutableListOf<String>()

    private val actions = object : UpdateAskActions {
        override fun promptShown() {
            promptsShown++
        }

        override fun promptUpdate() {
            updates++
            promptsClosed++
            screen.value = UpdateAskScreen.None
        }

        override fun promptNotNow() {
            promptsClosed++
            screen.value = UpdateAskScreen.None
        }

        override fun pageShown() {
            pagesShown++
        }

        override fun pageUpdate(check: UpdateCheckState) {
            updates++
            choiceOffers += check.askOffer()
        }

        override fun pageCheck(check: UpdateCheckState) {
            checks++
            choiceOffers += check.askOffer()
        }

        override fun continueWithoutUpdating(check: UpdateCheckState) {
            continued++
            choiceOffers += check.askOffer()
            screen.value = UpdateAskScreen.None
        }
    }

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

    @After
    fun tearDown() = scope.cancel()

    private fun text(@StringRes id: Int, vararg args: Any): String = compose.activity.getString(id, *args)

    private fun render() {
        compose.setContent {
            BoxLoreTheme(darkTheme = false, dynamicColor = false) {
                CompositionLocalProvider(LocalBoxloreWindowLayout provides window.value) {
                    ServerUpdateAskContent(screen.value, usesPlay = usesPlay.value, promptAllowed = promptAllowed.value, updaterOpen = false, check = check.value, actions = actions)
                }
            }
        }
        compose.waitForIdle()
    }

    private fun move(to: BoxloreWindowLayout) {
        compose.runOnIdle { window.value = to }
        compose.waitForIdle()
    }

    /** The required page's scroll, read from its scrollable column. */
    private fun pageScroll(): ScrollAxisRange =
        compose.onNode(hasScrollAction() and hasAnyDescendant(hasText(text(R.string.update_ask_required_title))))
            .fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]

    private fun pressBack() {
        compose.runOnUiThread { (ShadowDialog.getLatestDialog() as ComponentDialog).onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    private fun shownDialog(): Dialog = ShadowDialog.getLatestDialog().also { assertTrue("a dialog is up", it.isShowing) }

    /** The real updater, with an update found, as the app has it. */
    private fun appUpdates(onInstall: () -> Unit = {}): AppUpdates {
        val installer = object : ApkInstaller {
            override suspend fun prepare(manifest: UpdateManifest, onState: (ApkInstallState) -> Unit): File = File.createTempFile("update", ".apk")
            override suspend fun launch(activity: Activity, manifest: UpdateManifest, file: File): Boolean {
                onInstall()
                return true
            }
        }
        val checker = UpdateChecker(UpdateSource { UpdateLookup(UpdateOffer(36, "0.0.36", updateManifest(36))) }, MemoryUpdateStore(), 35, 34)
        runBlocking { checker.check() }
        return AppUpdates(checker, false, installer, scope)
    }

    @Test
    fun `the required page keeps its scroll through every window change`() {
        // A screen too short for the whole page, so it scrolls; the layout gates then move around it.
        RuntimeEnvironment.setQualifiers("w900dp-h300dp")
        screen.value = UpdateAskScreen.Required
        render()
        compose.onNodeWithText(text(R.string.update_ask_continue)).performScrollTo()
        val at = pageScroll().value()
        assertTrue("the page scrolled", at > 0f)
        // A window whose page is shorter can pull it up, but no window change sends it back to the top.
        transitions.forEach { next ->
            move(next)
            assertTrue("$next keeps the page scrolled", pageScroll().value() > 0f)
        }
    }

    @Test
    fun `the required page stays through every window change and Back, and keeps both actions`() {
        screen.value = UpdateAskScreen.Required
        render()
        val page = shownDialog()
        compose.onNodeWithText(text(R.string.update_ask_required_title)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.update_ask_required_body)).assertIsDisplayed()

        transitions.forEach { next ->
            move(next)
            assertSame("$next: the same page window", page, shownDialog())
            compose.onNodeWithText(text(R.string.update_ask_required_title)).assertIsDisplayed()
            compose.onNodeWithText(text(R.string.update_ask_continue)).performScrollTo().assertIsDisplayed()
            if (next == BoxloreTestWindows.FOLD_BOOK) {
                val title = compose.onNodeWithText(text(R.string.update_ask_required_title)).getUnclippedBoundsInRoot()
                assertTrue("$next: the title stays clear of the hinge", title.right.value <= 456f || title.left.value >= 477f)
            }
        }
        assertEquals("window changes never count as another showing", 1, pagesShown)
        pressBack()
        assertTrue("Back never closes the page", page.isShowing)
        assertEquals(0, continued)

        compose.onNodeWithText(text(R.string.updates_download)).performScrollTo().performClick()
        assertEquals(1, updates)
        compose.onNodeWithTag(UPDATE_REQUIRED_PAGE_TAG).assertIsDisplayed()

        compose.onNodeWithText(text(R.string.update_ask_continue)).performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(1, continued)
        compose.onNodeWithTag(UPDATE_REQUIRED_PAGE_TAG).assertDoesNotExist()
    }

    @Test
    fun `the prompt is recorded once, keeps its window through every change, and updates or closes once`() {
        screen.value = UpdateAskScreen.Prompt(LocalDate.of(2027, 1, 12))
        render()
        val prompt = shownDialog()
        compose.onNodeWithText(text(R.string.update_ask_prompt_body_until, "January 12, 2027")).assertIsDisplayed()

        transitions.forEach { next ->
            move(next)
            assertSame("$next: the same prompt window", prompt, shownDialog())
            compose.onNodeWithText(text(R.string.update_ask_not_now)).assertIsDisplayed()
        }
        assertEquals("window changes never count as another showing", 1, promptsShown)
        assertEquals(0, promptsClosed)

        compose.onNodeWithText(text(R.string.updates_download)).performClick()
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
        compose.onNodeWithText(text(R.string.update_ask_not_now)).assertIsDisplayed()
        assertEquals(1, promptsShown)

        compose.runOnIdle { screen.value = UpdateAskScreen.Required }
        compose.onNodeWithTag(UPDATE_PROMPT_TAG).assertDoesNotExist()
        compose.onNodeWithText(text(R.string.update_ask_required_title)).assertIsDisplayed()
    }

    @Test
    fun `with nothing to install, the page says why through window changes and checks again instead`() {
        check.value = UpdateCheckState(UpdateCheckStatus.CURRENT)
        screen.value = UpdateAskScreen.Required
        render()
        val page = shownDialog()
        listOf(BoxloreTestWindows.TABLET, BoxloreTestWindows.FOLD_BOOK, BoxloreTestWindows.PHONE).forEach { next ->
            move(next)
            assertSame("$next: the same page window", page, shownDialog())
            compose.onNodeWithText(text(R.string.update_ask_required_body_no_update)).assertIsDisplayed()
            compose.onNodeWithText(text(R.string.updates_download)).assertDoesNotExist()
        }
        compose.onNodeWithText(text(R.string.updates_check)).performScrollTo().performClick()
        assertEquals(1, checks)
        assertEquals(0, updates)

        // An update that needs a newer Android is never "not yet": the page says so instead.
        compose.runOnIdle { check.value = UpdateCheckState(UpdateCheckStatus.INCOMPATIBLE) }
        listOf(BoxloreTestWindows.W600_H900, BoxloreTestWindows.W599_H900, BoxloreTestWindows.FOLD_TABLETOP, BoxloreTestWindows.PHONE).forEach { next ->
            move(next)
            assertSame("$next: the same page window", page, shownDialog())
            compose.onNodeWithText(text(R.string.update_ask_required_body_incompatible)).assertIsDisplayed()
            compose.onNodeWithText(text(R.string.update_ask_required_body_no_update)).assertDoesNotExist()
        }
        compose.onNodeWithText(text(R.string.updates_check)).performScrollTo().performClick()
        assertEquals(2, checks)

        // On Google Play the same status means Play lists an update it won't install right now (low
        // storage, say), never a newer Android: the page says that, and its check leads to Google Play.
        compose.runOnIdle { usesPlay.value = true }
        listOf(BoxloreTestWindows.TABLET, BoxloreTestWindows.W839, BoxloreTestWindows.W841, BoxloreTestWindows.PHONE).forEach { next ->
            move(next)
            assertSame("$next: the same page window", page, shownDialog())
            compose.onNodeWithText(text(R.string.update_ask_required_body_play_blocked)).assertIsDisplayed()
            compose.onNodeWithText(text(R.string.update_ask_required_body_incompatible)).assertDoesNotExist()
        }
        compose.onNodeWithText(text(R.string.updates_check)).performScrollTo().performClick()
        assertEquals(3, checks)
        compose.runOnIdle { usesPlay.value = false }

        compose.runOnIdle { check.value = UpdateCheckState(UpdateCheckStatus.AVAILABLE, UpdateOffer(36, "0.0.36")) }
        compose.onNodeWithText(text(R.string.update_ask_required_body_incompatible)).assertDoesNotExist()
        compose.onNodeWithText(text(R.string.updates_download)).performScrollTo().performClick()
        assertEquals(1, updates)
        assertSame("one page window throughout", page, shownDialog())
        assertEquals(1, pagesShown)
        assertEquals("each choice carries what the page offered", listOf("current", "incompatible", "incompatible", "available"), choiceOffers)
    }

    /**
     * With the real updater: the required page never covers the open updater, whether the ask arrives
     * while it is open, the connection drops and returns, or the window changes; Install stays
     * reachable, and closing the updater brings the page back, sent as shown only once.
     */
    @Test
    fun `the updater stays above the required page, and closing it brings the page back`() {
        var installs = 0
        val appUpdates = appUpdates(onInstall = { installs++ })
        val ask = MutableStateFlow<AppUpdateAsk>(AppUpdateAsk.None)
        val online = MutableStateFlow(true)
        val events = mutableListOf<Pair<String, String>>()
        val offers = mutableListOf<String?>()
        val asks = ServerUpdateAsks(ask, online, MemoryUpdateAskStore(), 35, { LocalDate.of(2026, 12, 10) }, scope, track = { kind, action, offer ->
            events += kind to action
            offers += offer
        })
        compose.setContent {
            BoxLoreTheme(darkTheme = false, dynamicColor = false) {
                CompositionLocalProvider(LocalBoxloreWindowLayout provides window.value) {
                    AppUpdatesHost(appUpdates, compose.activity) { ServerUpdateAskHost(asks, appUpdates, promptAllowed = true, session = SESSION) }
                }
            }
        }
        compose.runOnIdle { appUpdates.openAndDownload() }
        compose.onNodeWithText(text(R.string.updates_install)).assertIsDisplayed()
        var panel = shownDialog()

        // The newest window is on top: no page window may open after the updater's.
        fun updaterOnTop(why: String) {
            compose.waitForIdle()
            compose.onNodeWithTag(UPDATE_REQUIRED_PAGE_TAG).assertDoesNotExist()
            compose.onNodeWithText(text(R.string.updates_install)).assertIsDisplayed()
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
        compose.onNodeWithText(text(R.string.updates_install)).performClick()
        compose.waitForIdle()
        assertEquals(1, installs)

        compose.onNodeWithContentDescription(text(R.string.updates_close)).performClick()
        compose.onNodeWithTag(UPDATE_REQUIRED_PAGE_TAG).assertIsDisplayed()
        val page = shownDialog()
        compose.onNodeWithText(text(R.string.updates_download)).performScrollTo().performClick()
        compose.waitForIdle()
        panel = shownDialog()
        assertTrue("the updater opens as a new window", panel !== page)
        updaterOnTop("the page's own update")
        compose.onNodeWithContentDescription(text(R.string.updates_close)).performClick()
        compose.onNodeWithTag(UPDATE_REQUIRED_PAGE_TAG).assertIsDisplayed()
        assertEquals("shown once, however often the updater covered it", listOf("required" to "shown", "required" to "update"), events)
        assertEquals("the update names the offer the page showed", listOf(null, "available"), offers)
    }

    /**
     * Offline, as the app's shared connection watch ([AndroidConnectivityObserver]) hears it: airplane
     * mode takes the last network while Android still names it as it tells the app. The page goes and
     * stays gone through window changes; when a network returns it comes back as the same showing, and
     * after a window change its buttons still work.
     */
    @Test
    fun `the required page goes while offline through window changes, and comes back with working buttons`() {
        val manager = compose.activity.getSystemService(ConnectivityManager::class.java)
        val network = manager.activeNetwork!!
        val internet = ShadowNetworkCapabilities.newInstance().also { shadowOf(it).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) }
        shadowOf(manager).setNetworkCapabilities(network, internet)
        val registered = shadowOf(manager).networkCallbacks.toSet()
        val connection = AndroidConnectivityObserver(compose.activity).also { it.start() }
        val callback = (shadowOf(manager).networkCallbacks - registered).single()
        val events = mutableListOf<Pair<String, String>>()
        val asks = ServerUpdateAsks(MutableStateFlow(AppUpdateAsk.Required), connection.isOnlineFlow, MemoryUpdateAskStore(), 35, { LocalDate.of(2026, 12, 10) }, scope, track = { kind, action, _ -> events += kind to action })
        val appUpdates = appUpdates()
        compose.setContent {
            BoxLoreTheme(darkTheme = false, dynamicColor = false) {
                CompositionLocalProvider(LocalBoxloreWindowLayout provides window.value) {
                    AppUpdatesHost(appUpdates, compose.activity) { ServerUpdateAskHost(asks, appUpdates, promptAllowed = true, session = SESSION) }
                }
            }
        }
        compose.runOnIdle { callback.onAvailable(network) }
        compose.onNodeWithTag(UPDATE_REQUIRED_PAGE_TAG).assertIsDisplayed()

        compose.runOnIdle { callback.onLost(network) }
        listOf(BoxloreTestWindows.TABLET, BoxloreTestWindows.FOLD_BOOK, BoxloreTestWindows.W599_H900, BoxloreTestWindows.PHONE_LAND).forEach { next ->
            move(next)
            compose.onNodeWithTag(UPDATE_REQUIRED_PAGE_TAG).assertDoesNotExist()
        }

        compose.runOnIdle { callback.onAvailable(network) }
        compose.onNodeWithTag(UPDATE_REQUIRED_PAGE_TAG).assertIsDisplayed()
        move(BoxloreTestWindows.TABLET)
        move(BoxloreTestWindows.PHONE)
        compose.onNodeWithText(text(R.string.update_ask_continue)).performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(UPDATE_REQUIRED_PAGE_TAG).assertDoesNotExist()
        assertEquals("one showing, however often the connection dropped", listOf("required" to "shown", "required" to "continue"), events)
        connection.stop()
    }

    /**
     * The message and poll host sits in [UpdatePageGate], as in BoxLoreAppRoot. A message or poll
     * queued before or while the page is up never covers it or counts a view behind it, through every
     * window change; once the listener continues without updating, it shows.
     */
    @Test
    fun `a queued message or poll waits behind the required page through every window change`() {
        val appUpdates = appUpdates()
        val ask = MutableStateFlow<AppUpdateAsk>(AppUpdateAsk.None)
        val asks = ServerUpdateAsks(ask, MutableStateFlow(true), MemoryUpdateAskStore(), 35, { LocalDate.of(2026, 12, 10) }, scope, track = { _, _, _ -> })
        val queued = mutableStateOf(false)
        var messageViews = 0
        compose.setContent {
            BoxLoreTheme(darkTheme = false, dynamicColor = false) {
                CompositionLocalProvider(LocalBoxloreWindowLayout provides window.value) {
                    AppUpdatesHost(appUpdates, compose.activity) {
                        UpdatePageGate(asks) {
                            if (queued.value) QueuedMessage(onViewed = { messageViews++ })
                        }
                        ServerUpdateAskHost(asks, appUpdates, promptAllowed = !queued.value, session = SESSION)
                    }
                }
            }
        }
        // The page comes first; a message arrives while it is up (a push in the foreground).
        compose.runOnIdle { ask.value = AppUpdateAsk.Required }
        compose.onNodeWithTag(UPDATE_REQUIRED_PAGE_TAG).assertIsDisplayed()
        val page = shownDialog()
        compose.runOnIdle { queued.value = true }
        transitions.forEach { next ->
            move(next)
            assertSame("$next: the page is the top window", page, shownDialog())
            compose.onNodeWithText(MESSAGE).assertDoesNotExist()
        }
        assertEquals("no view counted behind the page", 0, messageViews)

        compose.onNodeWithText(text(R.string.update_ask_continue)).performScrollTo().performClick()
        compose.onNodeWithText(MESSAGE).assertIsDisplayed()
        assertEquals(1, messageViews)
        assertTrue("the message is the top window", shownDialog() !== page)
    }

    @Test
    fun `the page takes the place of a message that was already up, and the message comes back after it`() {
        val appUpdates = appUpdates()
        val ask = MutableStateFlow<AppUpdateAsk>(AppUpdateAsk.None)
        val asks = ServerUpdateAsks(ask, MutableStateFlow(true), MemoryUpdateAskStore(), 35, { LocalDate.of(2026, 12, 10) }, scope, track = { _, _, _ -> })
        compose.setContent {
            BoxLoreTheme(darkTheme = false, dynamicColor = false) {
                CompositionLocalProvider(LocalBoxloreWindowLayout provides window.value) {
                    AppUpdatesHost(appUpdates, compose.activity) {
                        UpdatePageGate(asks) { QueuedMessage(onViewed = {}) }
                        ServerUpdateAskHost(asks, appUpdates, promptAllowed = false, session = SESSION)
                    }
                }
            }
        }
        // The queue is read on the device, so the message is up before the server's answer.
        compose.onNodeWithText(MESSAGE).assertIsDisplayed()
        val message = shownDialog()
        compose.runOnIdle { ask.value = AppUpdateAsk.Required }
        compose.waitForIdle()
        assertTrue("the message window closes", !message.isShowing)
        val page = shownDialog()
        listOf(BoxloreTestWindows.TABLET, BoxloreTestWindows.FOLD_BOOK, BoxloreTestWindows.W599_H900, BoxloreTestWindows.PHONE).forEach { next ->
            move(next)
            assertSame("$next: the page alone", page, shownDialog())
            compose.onNodeWithText(MESSAGE).assertDoesNotExist()
        }
        compose.onNodeWithText(text(R.string.update_ask_continue)).performScrollTo().performClick()
        compose.onNodeWithText(MESSAGE).assertIsDisplayed()
    }

    /**
     * A release message already asks for the update: once it closes, the prompt doesn't follow it in
     * that session (the one messages count), through window changes and a process Android ended and
     * restored with the screen's saved session; it comes back in the next session. An ordinary message
     * is followed by the prompt as before.
     */
    @Test
    fun `the prompt never follows a release message in the same session, even after a restored process`() {
        val appUpdates = appUpdates()
        val ask = MutableStateFlow<AppUpdateAsk>(AppUpdateAsk.Soft(null))
        val store = MemoryUpdateAskStore()
        fun process() = ServerUpdateAsks(ask, MutableStateFlow(true), store, 35, { LocalDate.of(2026, 12, 10) }, scope, track = { _, _, _ -> })
        val asks = mutableStateOf(process())
        val session = mutableStateOf("a")
        val message = mutableStateOf<String?>("release")
        compose.setContent {
            BoxLoreTheme(darkTheme = false, dynamicColor = false) {
                CompositionLocalProvider(LocalBoxloreWindowLayout provides window.value) {
                    AppUpdatesHost(appUpdates, compose.activity) {
                        if (message.value != null) QueuedMessage(onViewed = {})
                        ServerUpdateAskHost(asks.value, appUpdates, promptAllowed = message.value == null, session = session.value, releaseMessageUp = message.value == "release")
                    }
                }
            }
        }
        compose.onNodeWithText(MESSAGE).assertIsDisplayed()
        compose.onNodeWithTag(UPDATE_PROMPT_TAG).assertDoesNotExist()
        compose.runOnIdle { message.value = null }
        transitions.forEach { next ->
            move(next)
            compose.onNodeWithTag(UPDATE_PROMPT_TAG).assertDoesNotExist()
        }

        // Android ends the process in the background; the restored screen keeps session a.
        compose.runOnIdle { asks.value = process() }
        move(BoxloreTestWindows.FOLD_BOOK)
        move(BoxloreTestWindows.PHONE)
        compose.onNodeWithTag(UPDATE_PROMPT_TAG).assertDoesNotExist()

        compose.runOnIdle { session.value = "b" }
        compose.onNodeWithTag(UPDATE_PROMPT_TAG).assertIsDisplayed()

        // An ordinary message isn't an update ask: the prompt, put back behind it, returns when it closes.
        compose.runOnIdle { message.value = "news" }
        compose.onNodeWithTag(UPDATE_PROMPT_TAG).assertDoesNotExist()
        move(BoxloreTestWindows.TABLET)
        compose.runOnIdle { message.value = null }
        compose.onNodeWithTag(UPDATE_PROMPT_TAG).assertIsDisplayed()
    }

    /** A stand-in for the message or poll sheet: its own window, counting a view when it comes up. */
    @Composable
    private fun QueuedMessage(onViewed: () -> Unit) {
        ComposeDialog(onDismissRequest = {}) {
            LaunchedEffect(Unit) { onViewed() }
            Text(MESSAGE)
        }
    }

    private companion object {
        const val MESSAGE = "A queued message"
        const val SESSION = "session"
    }
}
