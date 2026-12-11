package cx.aswin.boxlore.ui

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import cx.aswin.boxlore.R
import cx.aswin.boxlore.core.designsystem.component.AppLoreNavigationActionSize
import cx.aswin.boxlore.core.designsystem.component.AppNavigationBarHorizontalInset
import cx.aswin.boxlore.core.designsystem.component.NavigationStyle
import cx.aswin.boxlore.core.designsystem.component.appMiniPlayerTopOffset
import cx.aswin.boxlore.core.designsystem.component.navigationChromeMetrics
import cx.aswin.boxlore.core.designsystem.echo.LocalEchoMotion
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.core.playback.PlaybackRepository
import cx.aswin.boxlore.core.prefs.UserPreferencesRepository.Announcement
import cx.aswin.boxlore.core.testing.PhoneGoldenConfiguration
import cx.aswin.boxlore.core.testing.PhoneGoldenRule
import cx.aswin.boxlore.core.testing.TestFixtures
import cx.aswin.boxlore.feature.home.HeroType
import cx.aswin.boxlore.feature.home.HomeFeedCallbacks
import cx.aswin.boxlore.feature.home.HomePlaybackUi
import cx.aswin.boxlore.feature.home.HomeScreen
import cx.aswin.boxlore.feature.home.HomeScreenCallbacks
import cx.aswin.boxlore.feature.home.HomeSheetUi
import cx.aswin.boxlore.feature.home.HomeUiState
import cx.aswin.boxlore.feature.home.SmartHeroItem
import cx.aswin.boxlore.feature.player.v2.PlayerSheetLayout
import cx.aswin.boxlore.feature.player.v2.PlayerSheetScaffold
import cx.aswin.boxlore.navigation.rememberTabletDetailNavigation
import cx.aswin.boxlore.session.turnstile.CHALLENGE_CARD_TAG
import cx.aswin.boxlore.session.turnstile.TurnstileStepUpSheet
import cx.aswin.boxlore.ui.announcement.AndroidAutoTip
import cx.aswin.boxlore.ui.announcement.InAppAnnouncementDialog
import cx.aswin.boxlore.ui.libraryimport.OpmlImportDialog
import cx.aswin.boxlore.ui.libraryimport.OpmlImportDialogActions
import cx.aswin.boxlore.ui.libraryimport.OpmlImportState
import cx.aswin.boxlore.updates.ApkInstallStage
import cx.aswin.boxlore.updates.ApkInstallState
import cx.aswin.boxlore.updates.ApkInstaller
import cx.aswin.boxlore.updates.AppUpdates
import cx.aswin.boxlore.updates.AppUpdatesPanel
import cx.aswin.boxlore.updates.MemoryUpdateStore
import cx.aswin.boxlore.updates.UPDATES_UPCOMING_ROW_TAG
import cx.aswin.boxlore.updates.UpdateChecker
import cx.aswin.boxlore.updates.UpdateLookup
import cx.aswin.boxlore.updates.UpdateManifest
import cx.aswin.boxlore.updates.UpdateOffer
import cx.aswin.boxlore.updates.UpdateSource
import cx.aswin.boxlore.updates.updateManifest
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Review captures of the app's chrome as it is today (run with `-PtabletCaptures=audit`; skipped
 * otherwise): the phone's floating bar and mini player, the rail's labels in long languages, the
 * shell on a half-open fold with and without playback, snackbars over the chrome, and the playback
 * notices. Phones use the real bottom bar and player sheet with the root's placement; tablet sizes
 * use the real shell.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ShellChromeAuditCaptureTest(configuration: PhoneGoldenConfiguration) {
    @get:Rule val golden = PhoneGoldenRule(configuration)
    private val episode = TestFixtures.episode(title = "How we find our way", description = "A conversation about curiosity and the places it takes us.", imageUrl = PhoneGoldenRule.ARTWORK_URL)
    private val podcasts = List(8) { index ->
        TestFixtures.podcast(id = "${index + 1}", title = "Curious world ${index + 1}", artist = "A listening studio", imageUrl = PhoneGoldenRule.ARTWORK_URL)
            .copy(latestEpisode = episode.copy(id = "episode-$index", podcastId = "${index + 1}"))
    }
    private val size get() = golden.configuration
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val isRailOnlySize get() = size in RAIL_SIZES
    private val isTablet get() = size.width >= 600 && size.height >= 480
    private val isFold get() = size.posture.startsWith("tabletop") || size.posture == "book"

    /** The floating bar and mini player over Home on compact windows (tablets dock the player). */
    @Test fun shellPhoneChrome() = render("shell-phone-chrome", include = !isTablet && !isRailOnlySize) { Shell(playing = true) { Home() } }

    /** Rail labels in long languages and large text, beside English at the same size. */
    @Test fun shellRailLabels() = render("shell-rail-labels", include = isRailOnlySize || size in RAIL_REFERENCE_SIZES) {
        Shell(playing = false) { Home() }
    }

    @Test fun shellIdleFold() = render("shell-idle-fold", include = isFold) { Shell(playing = false) { Home() } }

    @Test fun shellPlayingFold() = render("shell-playing-fold", include = isFold) { Shell(playing = true) { Home() } }

    @Test fun snackbar() = render("snackbar", include = !isRailOnlySize) { Shell(playing = false) { PageWithSnackbar() } }

    @Test fun snackbarMiniPlayer() = render("snackbar-mini-player", include = !isRailOnlySize) { Shell(playing = true) { PageWithSnackbar() } }

    @Test fun noticesSleep() = render("notices-sleep", include = !isRailOnlySize) {
        Box(Modifier.fillMaxSize()) {
            Shell(playing = true) { Home() }
            AppPlaybackNotices(repairVisible = false, nudgeVisible = true, playbackRepository = mock(PlaybackRepository::class.java))
        }
    }

    @Test fun noticesRepair() = render("notices-repair", include = !isRailOnlySize) {
        Box(Modifier.fillMaxSize()) {
            Shell(playing = true) { Home() }
            AppPlaybackNotices(repairVisible = true, nudgeVisible = false, playbackRepository = mock(PlaybackRepository::class.java))
        }
    }

    /** The import options over Home: on wide windows Home shows beside the import column today. */
    @Test fun importSelector() = render("import-selector", include = !isRailOnlySize, rootTag = "import_page") {
        Box(Modifier.fillMaxSize()) {
            Home()
            OpmlImportDialog(OpmlImportState.ShowSelector, OpmlImportDialogActions(onDismissRequest = {}))
        }
    }

    /** A finished backup restore with the notifications card, over Home. */
    @Test fun importDone() = render("import-done", include = !isRailOnlySize, rootTag = "import_notifications") {
        Box(Modifier.fillMaxSize()) {
            Home()
            OpmlImportDialog(
                OpmlImportState.Success(importedCount = 12, completedCount = 0, isJson = true, hasNotificationsEnabled = true),
                OpmlImportDialogActions(onDismissRequest = {}),
            )
        }
    }

    /** A first update check with no offer yet. */
    @Test fun appUpdatesChecking() = renderUpdates("app-updates-checking", UpdateSource { awaitCancellation() })

    /** A direct build with an update to download. */
    @Test fun appUpdatesOffer() = renderUpdates("app-updates-offer", UpdateSource { UpdateLookup(UpdateOffer(29, "0.0.29", updateManifest().copy(notes = UPDATE_NOTES))) })

    /** Up to date, with the upcoming changes row collapsed. */
    @Test fun appUpdatesCurrent() = renderUpdates("app-updates-current", UpdateSource { UpdateLookup(upcoming = UPDATE_NOTES) })

    /** A download 40% of the way through. */
    @Test fun appUpdatesDownloading() = renderUpdates(
        "app-updates-downloading",
        UpdateSource { UpdateLookup(UpdateOffer(29, "0.0.29", updateManifest().copy(notes = UPDATE_NOTES))) },
        download = true,
    )

    /** The upcoming changes row opening, frame by frame and with reduced motion, then open at every size. */
    @Test fun appUpdatesUpcomingOpen() {
        renderUpdates("app-updates-upcoming-open", UpdateSource { UpdateLookup(upcoming = UPDATE_NOTES) }, capture = false)
        val row = golden.compose.onNodeWithTag(UPDATES_UPCOMING_ROW_TAG).fetchSemanticsNode()
        val toggle = { row.config[SemanticsActions.OnClick].action?.invoke() }
        if (size in SEQUENCE_SIZES) {
            golden.captureSequence("app-updates-upcoming-open", frames = 8, stepMs = 60, allWindows = true) { toggle() }
            golden.compose.runOnUiThread { toggle() }
            golden.captureSequence("app-updates-upcoming-open", frames = 3, stepMs = 60, reducedMotion = true, allWindows = true) { toggle() }
            golden.compose.mainClock.autoAdvance = true
        } else {
            golden.compose.runOnUiThread { toggle() }
        }
        golden.capture("app-updates-upcoming-open", allWindows = true)
    }

    /** The announcement card with a long German title and body. */
    @Test fun announcementCard() = render("announcement-card", include = !isRailOnlySize, dialog = true) {
        Home()
        InAppAnnouncementDialog(germanAnnouncement(), onDismiss = {}, onAction = {}, canOpen = { true })
    }

    @Test fun announcementFullscreen() = render("announcement-fullscreen", include = !isRailOnlySize, dialog = true) {
        InAppAnnouncementDialog(germanAnnouncement().copy(presentation = "fullscreen"), onDismiss = {}, onAction = {}, canOpen = { true })
    }

    /** A question: Echo stands in the header with its feet on the label. */
    @Test fun announcementQuestion() = render("announcement-question", include = !isRailOnlySize, dialog = true) {
        Home()
        CompositionLocalProvider(LocalEchoMotion provides false) {
            InAppAnnouncementDialog(questionAnnouncement(), onDismiss = {}, onAction = {}, canOpen = { true })
        }
    }

    /** The Android Auto tip: its list lines as numbered steps, and its guide button. */
    @Test fun announcementTip() = render("announcement-tip", include = !isRailOnlySize, dialog = true) {
        Home()
        InAppAnnouncementDialog(tipAnnouncement(), onDismiss = {}, onAction = {}, canOpen = { true })
    }

    /** The connection check with Cloudflare's box still blank, as it is while the page loads. */
    @Test fun connectionCheck() = render("connection-check", include = !isRailOnlySize, rootTag = CHALLENGE_CARD_TAG) {
        Home()
        TurnstileStepUpSheet(onSkip = {}, loading = true) { Box(Modifier.fillMaxWidth().height(72.dp)) }
    }

    /** The connection check's loader fading out once the page has drawn, with and without motion. */
    @Test fun connectionCheckDrawn() {
        val loading = mutableStateOf(true)
        render("connection-check-drawn", include = size in SEQUENCE_SIZES, rootTag = CHALLENGE_CARD_TAG, capture = false) {
            Home()
            TurnstileStepUpSheet(onSkip = {}, loading = loading.value) { Box(Modifier.fillMaxWidth().height(72.dp)) }
        }
        golden.captureSequence("connection-check-drawn", frames = 6, stepMs = 100, allWindows = true) { loading.value = false }
        golden.compose.runOnIdle { loading.value = true }
        golden.captureSequence("connection-check-drawn", frames = 3, stepMs = 100, reducedMotion = true, allWindows = true) { loading.value = false }
    }

    /**
     * The platform dialog that phones use never settles under Robolectric with a text field inside
     * (it keeps relaying out), so this one is captured on tablet-sized windows only.
     */
    @Test fun crossDeviceEmail() = render("cross-device-email", include = !isRailOnlySize && isTablet, dialog = true) {
        CrossDeviceEmailDialog(onDismiss = {}, onConfirm = {})
    }

    @Test fun loreConflict() = render("lore-conflict", include = !isRailOnlySize, dialog = true) {
        Home()
        LoreQueueConflictDialog(episode, onDismiss = {}, onConfirmStart = {})
    }

    /**
     * The mini player appearing with a 90-character title: a still once it has settled, and on
     * 360x800 and 412x915 a frame every second from the moment it appears.
     */
    @Test fun miniPlayerLongTitle() {
        golden.assumeAuditCapture()
        assumeTrue("mini-player-long-title isn't captured at $size", !isRailOnlySize && !size.dark)
        golden.prepare()
        val longEpisode = episode.copy(id = "long-title", title = LONG_TITLE)
        val playing = mutableStateOf(false)
        golden.setContent {
            BoxLoreTheme(darkTheme = golden.configuration.dark, dynamicColor = false) {
                Surface(Modifier.fillMaxSize().testTag(SHELL_TAG)) { Shell(playing = playing.value, playingEpisode = longEpisode) {} }
            }
        }
        golden.compose.onNodeWithTag(SHELL_TAG).assertExists()
        val plainPhone = size.posture.isEmpty() && size.fontScale == 1f && size.locale == PhoneGoldenConfiguration(1, 1, false).locale
        if (plainPhone && size.width <= 412 && size.height >= 800) {
            golden.captureSequence("mini-player-long-title", frames = 24, stepMs = 1_000) { playing.value = true }
            golden.compose.runOnIdle { playing.value = false }
            golden.captureSequence("mini-player-long-title", frames = 6, stepMs = 1_000, reducedMotion = true) { playing.value = true }
        } else {
            golden.compose.runOnIdle { playing.value = true }
        }
        golden.compose.mainClock.autoAdvance = true
        golden.compose.mainClock.advanceTimeBy(30_000)
        golden.capture("mini-player-long-title", allWindows = true)
    }

    private fun renderUpdates(name: String, source: UpdateSource, download: Boolean = false, capture: Boolean = !download) {
        golden.assumeAuditCapture()
        assumeTrue("$name isn't captured at $size", !isRailOnlySize)
        val checker = UpdateChecker(source, MemoryUpdateStore(), 28, 34)
        val installer = object : ApkInstaller {
            override suspend fun prepare(manifest: UpdateManifest, onState: (ApkInstallState) -> Unit): File {
                onState(ApkInstallState(ApkInstallStage.DOWNLOADING, 0.4f))
                awaitCancellation()
            }
            override suspend fun launch(activity: android.app.Activity, manifest: UpdateManifest, file: File): Boolean = false
        }
        val updates = AppUpdates(checker, false, installer, scope)
        updates.open()
        render(name, include = true, dialog = true, capture = capture) { AppUpdatesPanel(updates, {}, {}) }
        if (download) {
            golden.compose.onNodeWithText(golden.compose.activity.getString(cx.aswin.boxlore.R.string.updates_download)).performClick()
            golden.capture(name, allWindows = true)
        }
    }

    private fun render(name: String, include: Boolean, rootTag: String? = null, dialog: Boolean = false, capture: Boolean = true, content: @Composable () -> Unit) {
        golden.assumeAuditCapture()
        assumeTrue("$name isn't captured at $size", include && (!size.dark || DARK_SCREENS.any { name.startsWith(it) }))
        golden.prepare()
        golden.setContent {
            BoxLoreTheme(darkTheme = golden.configuration.dark, dynamicColor = false) {
                Surface(Modifier.fillMaxSize().testTag(SHELL_TAG)) { content() }
            }
        }
        golden.compose.onNodeWithTag(SHELL_TAG).assertExists()
        rootTag?.let { golden.compose.onNodeWithTag(it, useUnmergedTree = true).assertExists() }
        if (dialog) golden.compose.onNode(isDialog()).assertExists()
        if (capture) golden.capture(name, allWindows = true)
    }

    @After fun cancelScope() = scope.cancel()

    private fun questionAnnouncement() = germanAnnouncement().copy(
        title = "How did your chat with Echo go?",
        body = "You set up boxlore with Echo. Tell us what worked and what felt off.",
        category = "Quick question",
        style = "question",
        route = "boxlore://feedback",
        actionLabel = "Tell us",
        showActionInApp = true,
    )

    private fun tipAnnouncement() = with(ApplicationProvider.getApplicationContext<Application>()) {
        germanAnnouncement().copy(
            title = getString(R.string.android_auto_tip_title),
            body = getString(R.string.android_auto_tip_body),
            category = AndroidAutoTip.CATEGORY,
            route = AndroidAutoTip.GUIDE_URL,
            actionLabel = getString(R.string.android_auto_tip_action),
            showActionInApp = true,
            presentation = "fullscreen",
        )
    }

    private fun germanAnnouncement() = Announcement(
        title = "Neu in boxlore: Wiedergabelisten, Schlaf-Timer und eine überarbeitete Bibliothek für alle Geräte",
        body = "Wir haben die Bibliothek von Grund auf überarbeitet, damit deine Sendungen, Downloads und Wiedergabelisten auf Telefon, Tablet und faltbaren Geräten gleich gut aussehen.\n\n" +
            "Außerdem merkt sich der Schlaf-Timer jetzt deine letzte Einstellung, und neue Folgen erscheinen schneller in deiner Warteschlange. Danke, dass du boxlore nutzt!",
        route = null,
        imageUrl = null,
        actionLabel = null,
        showActionInApp = false,
        timestamp = 1L,
        category = "Neuigkeiten",
    )

    /** The phone root's bar and player sheet, or the tablet shell, around [content]. */
    @Composable
    private fun Shell(playing: Boolean, playingEpisode: Episode = episode, content: @Composable () -> Unit) {
        if (LocalBoxloreWindowLayout.current.usesTabletLayout) {
            TabletShellCapture("home", playingEpisode, podcasts.first(), playing, content)
            return
        }
        val dependencies = remember { tabletCapturePlayer(playingEpisode, podcasts.first()) }
        val compactProgress = remember { mutableFloatStateOf(0f) }
        val navigation = rememberTabletDetailNavigation(rememberNavController())
        val primary = rememberNavController()
        val density = LocalDensity.current
        BoxWithConstraints(Modifier.fillMaxSize()) {
            content()
            val (leftInset, rightInset) = phoneChromeSideOffsets(NavigationStyle.Floating, maxWidth)
            PhoneBottomNavigation(primary, navigation, "home", NavigationStyle.Floating, null, true, compactProgress, leftInset to rightInset)
            if (playing) {
                // The placement BoxLoreAppRoot gives the phone player sheet.
                val systemNavigation = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                val metrics = navigationChromeMetrics(NavigationStyle.Floating)
                PlayerSheetScaffold(
                    playbackRepository = dependencies.playbackRepository,
                    downloadRepository = dependencies.downloadRepository,
                    userPrefs = dependencies.userPrefs,
                    layout = PlayerSheetLayout(
                        collapsedTargetY = with(density) { appMiniPlayerTopOffset(NavigationStyle.Floating, maxHeight, systemNavigation).toPx() },
                        containerHeight = maxHeight + systemNavigation + 50.dp,
                        collapsedHorizontalPadding = AppNavigationBarHorizontalInset,
                        collapsedLeftInset = leftInset,
                        collapsedRightInset = rightInset,
                        navigationStyle = NavigationStyle.Floating,
                        compactProgress = compactProgress,
                        compactTargetY = with(density) {
                            (maxHeight - metrics.bottomNavigationClearance - systemNavigation + (metrics.navigationBarHeight - AppLoreNavigationActionSize) / 2).toPx()
                        },
                    ),
                    modifier = Modifier.align(Alignment.TopStart),
                )
            }
        }
    }

    /** A page that hosts its own snackbar, as feature pages do today. */
    @Composable
    private fun PageWithSnackbar() {
        val state = remember { SnackbarHostState() }
        val message = stringResource(cx.aswin.boxlore.core.designsystem.R.string.share_instagram_link_copied)
        LaunchedEffect(state) { state.showSnackbar(message, duration = SnackbarDuration.Indefinite) }
        Scaffold(snackbarHost = { SnackbarHost(state) }) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) { Home() }
        }
    }

    @Composable
    private fun Home() {
        HomeScreen(
            uiState = HomeUiState(
                heroItems = podcasts.take(3).map { SmartHeroItem(HeroType.RESUME, it, "Continue listening") },
                discoverPodcasts = podcasts,
                recommendations = List(9) { episode.copy(id = "recommendation-$it") },
                subscribedPodcasts = podcasts,
                isLoading = false,
                isRecommendationsLoading = false,
                isEditorialRowsLoading = false,
            ),
            playback = HomePlaybackUi(null, null, false),
            sheets = HomeSheetUi(),
            callbacks = HomeScreenCallbacks(
                feed = HomeFeedCallbacks(
                    onPodcastClick = { _, _, _, _ -> }, onHeroArrowClick = { _, _ -> }, onEpisodeClick = null,
                    onPlayClick = null, onNavigateToLibrary = null, onNavigateToDownloads = null, onNavigateToExplore = null,
                    onToggleSubscription = {}, onTogglePlayback = {}, onSelectCategory = {}, onPodcastSelected = {},
                    onPlayMix = {}, onMixModeChanged = {}, onPlayEpisode = { _, _, _ -> }, onImportClick = {},
                    onAiOnboardingClick = {}, onDismissImportBanner = {}, onBriefingClick = {}, onDismissBriefing = {},
                    onDismissBriefingForever = {}, onFeedbackClick = {},
                ),
            ),
        )
    }

    companion object {
        private const val SHELL_TAG = "audit-shell"

        /** The rail's long-text set: German, French and en-XA at 100% and 130% on a portrait tablet. */
        private val RAIL_SIZES = listOf("de", "fr", "en-rXA").flatMap { locale ->
            listOf(1f, 1.3f).map { scale -> PhoneGoldenConfiguration(800, 1_280, false, fontScale = scale, locale = locale) }
        }

        /** Small phones some shell fixtures add: 360x800 in English and in German with 130% text. */
        private val PHONE_EXTRA_SIZES = listOf(
            PhoneGoldenConfiguration(360, 800, false),
            PhoneGoldenConfiguration(360, 800, false, fontScale = 1.3f, locale = "de"),
        )

        /** Dark captures of the screens whose colours changed, on a phone and a tablet. */
        private val DARK_SIZES = listOf(PhoneGoldenConfiguration(412, 915, true), PhoneGoldenConfiguration(1_280, 800, true))
        private val DARK_SCREENS = listOf("announcement-card", "app-updates", "cross-device-email", "import-done", "connection-check")

        /** Where motion sequences are captured: a phone and a tabletop half. */
        private val SEQUENCE_SIZES = listOf(PhoneGoldenConfiguration(412, 915, false), PhoneGoldenConfiguration(932, 650, false, posture = "tabletop"))
        private const val LONG_TITLE = "The long way round: how curiosity, patience and a few wrong turns led us to the best stories"
        private const val UPDATE_NOTES = "## Improved\n\n- Smoother playback when you switch between shows.\n- The library keeps your place when you rotate the screen.\n\n## Fixed\n\n- Downloads no longer stall on slow networks."
        private val RAIL_REFERENCE_SIZES = listOf(PhoneGoldenConfiguration(800, 1_280, false), PhoneGoldenConfiguration(932, 650, false, locale = "de"))

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun configurations(): List<Array<Any>> = PhoneGoldenConfiguration.auditMatrix(extra = RAIL_SIZES + PHONE_EXTRA_SIZES + DARK_SIZES)
    }
}
