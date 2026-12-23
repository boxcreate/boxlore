package cx.aswin.boxlore.ui

import android.net.Uri
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.posthog.PostHog
import cx.aswin.boxlore.BoxLoreApplication
import cx.aswin.boxlore.BuildConfig
import cx.aswin.boxlore.core.analytics.AnalyticsHelper
import cx.aswin.boxlore.core.designsystem.component.AppLoreNavigationActionSize
import cx.aswin.boxlore.core.designsystem.component.AppNavigationBarHorizontalInset
import cx.aswin.boxlore.core.designsystem.component.LocalAdaptivePlayerCompactProgress
import cx.aswin.boxlore.core.designsystem.component.LocalNavigationStyle
import cx.aswin.boxlore.core.designsystem.component.NavigationStyle
import cx.aswin.boxlore.core.designsystem.component.PredictiveBackWrapper
import cx.aswin.boxlore.core.designsystem.component.appBottomChromeContentPadding
import cx.aswin.boxlore.core.designsystem.component.appMiniPlayerTopOffset
import cx.aswin.boxlore.core.designsystem.component.navigationChromeMetrics
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.layout.dockedPlayerCoversPane
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import cx.aswin.boxlore.core.designsystem.theme.FontRoundness
import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.core.model.PlaybackEntryPoint
import cx.aswin.boxlore.core.playback.PlaybackRepository
import cx.aswin.boxlore.core.playback.skipBackward
import cx.aswin.boxlore.core.playback.skipForward
import cx.aswin.boxlore.core.playback.stopAndClearQueue
import cx.aswin.boxlore.core.playback.togglePlayPause
import cx.aswin.boxlore.core.prefs.PrefsFileMigrator
import cx.aswin.boxlore.fcm.FcmTopicHelper
import cx.aswin.boxlore.fcm.shouldSuppressAnnouncement
import cx.aswin.boxlore.feature.home.ModeSwitchState
import cx.aswin.boxlore.feature.onboarding.generateRecommendationsFromOpml
import cx.aswin.boxlore.feature.onboarding.markOnboardingCompletedSilent
import cx.aswin.boxlore.feature.player.v2.PlayerSheetLayout
import cx.aswin.boxlore.feature.player.v2.PlayerSheetScaffold
import cx.aswin.boxlore.lifecycle.DownloadBandwidthEffect
import cx.aswin.boxlore.navigation.BoxLoreNavHost
import cx.aswin.boxlore.navigation.LaunchSubscriptionsBackAction
import cx.aswin.boxlore.navigation.NavHostActions
import cx.aswin.boxlore.navigation.NavHostSession
import cx.aswin.boxlore.navigation.NavOpmlCallbacks
import cx.aswin.boxlore.navigation.NavSettingsState
import cx.aswin.boxlore.navigation.isFullWindowRoute
import cx.aswin.boxlore.navigation.isLaunchLandingBackRoute
import cx.aswin.boxlore.navigation.navigateHomeFromLaunchSubscriptions
import cx.aswin.boxlore.navigation.resolveBottomNavTab
import cx.aswin.boxlore.navigation.resolveIsFromOnboarding
import cx.aswin.boxlore.navigation.resolveLaunchSubscriptionsBack
import cx.aswin.boxlore.navigation.selectBottomNavTab
import cx.aswin.boxlore.navigation.shouldShowBottomNav
import cx.aswin.boxlore.navigation.shouldShowPlayerChrome
import cx.aswin.boxlore.navigation.snapshotNavBackStack
import cx.aswin.boxlore.ui.announcement.FeatureAnnouncementOverlay
import cx.aswin.boxlore.ui.announcement.canOpenAnnouncementAction
import cx.aswin.boxlore.ui.announcement.inAppMessageStore
import cx.aswin.boxlore.ui.announcement.openAnnouncementAction
import cx.aswin.boxlore.ui.libraryimport.LibraryImportViewModel
import cx.aswin.boxlore.ui.libraryimport.OpmlImportDialog
import cx.aswin.boxlore.ui.libraryimport.OpmlImportDialogActions
import cx.aswin.boxlore.ui.libraryimport.OpmlImportState
import cx.aswin.boxlore.ui.libraryimport.libraryImportPhase
import cx.aswin.boxlore.ui.libraryimport.performJsonLibraryImport
import cx.aswin.boxlore.ui.libraryimport.runOpmlImportStep
import cx.aswin.boxlore.ui.logic.SubscriptionResumeRefreshLogic
import cx.aswin.boxlore.ui.logic.canUseAdaptivePlayer
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * Application UI root hosted by [cx.aswin.boxlore.MainActivity]: theme, nav host,
 * player overlay, bottom nav, and activity-scoped dialogs.
 *
 * Repositories come from [BoxLoreApplication.container] — never constructed here.
 */
@Composable
fun BoxLoreAppRoot(
    activity: ComponentActivity,
    application: BoxLoreApplication,
    expandPlayerTrigger: Long,
    intentState: MutableState<android.content.Intent?>,
    warmStartIntent: MutableState<android.content.Intent?>,
    onPlaybackRepositoryReady: (PlaybackRepository) -> Unit,
) {
    val navController = rememberNavController()
    val tabletNavigation = cx.aswin.boxlore.navigation.rememberTabletDetailNavigation(navController)

    // A sign-in link opens Account & sync, which shows the sign-in and the first sync.
    val accountPageRequest by application.container.emailLinkSignIn.accountPageRequests.collectAsState()
    var handledAccountPageRequest by rememberSaveable { mutableLongStateOf(0L) }
    LaunchedEffect(accountPageRequest) {
        val entry = navController.currentBackStackEntry
        val action = cx.aswin.boxlore.navigation.accountPageRequestAction(
            request = accountPageRequest,
            handled = handledAccountPageRequest,
            route = entry?.destination?.route,
            page = entry?.arguments?.getString("page"),
        )
        if (action == cx.aswin.boxlore.navigation.AccountPageRequestAction.Ignore) return@LaunchedEffect
        handledAccountPageRequest = accountPageRequest
        if (action == cx.aswin.boxlore.navigation.AccountPageRequestAction.Open) {
            tabletNavigation.navigate(navController, cx.aswin.boxlore.navigation.ACCOUNT_PAGE_ROUTE)
        }
    }

    // A notification's open-player request reaches the players until one acts on it, so a player
    // composed again after a rotation or window change never replays it.
    var handledPlayerOpenRequest by rememberSaveable { mutableLongStateOf(0L) }
    val playerOpenRequest = cx.aswin.boxlore.pendingPlayerOpenRequest(expandPlayerTrigger, handledPlayerOpenRequest)
    val onPlayerOpenRequestHandled: (Long) -> Unit = { handledPlayerOpenRequest = it }

    val navBackStackEntry = navController.currentBackStackEntryAsState().value
    val currentRoute = navBackStackEntry?.destination?.route ?: "home"
    val startupWorkGate = application.startupWorkGate
    LaunchedEffect(currentRoute) {
        if (currentRoute != "home") {
            withFrameNanos {}
            withFrameNanos {}
            startupWorkGate.markReady()
        }
    }

    val container = application.container
    val podcastRepository = container.podcastRepository
    val playbackRepository = container.playbackRepository
    val downloadRepository = container.downloadRepository
    val subscriptionRepository = container.subscriptionRepository
    val consentManager = container.consentManager
    val userPrefs = container.userPreferencesRepository
    val queueManager = container.queueManager
    val smartDownloadManager = container.smartDownloadManager
    val installReferrerManager = container.installReferrerManager

    val onSubmitFeedback: suspend (String, String, String, String) -> Boolean =
        remember(podcastRepository) {
            { category, message, version, email ->
                podcastRepository.submitFeedback(category, message, version, email.ifBlank { null })
            }
        }

    LaunchedEffect(Unit) {
        val prefs =
            PrefsFileMigrator.open(
                activity,
                newName = PrefsFileMigrator.Files.API_CONFIG,
                oldName = PrefsFileMigrator.LegacyFiles.API_CONFIG,
            )
        prefs
            .edit()
            .putString("base_url", BuildConfig.BOXLORE_API_BASE_URL)
            .putString("public_key", BuildConfig.BOXLORE_PUBLIC_KEY)
            .apply()
    }

    val openedToLandingOnLaunch = remember { mutableStateOf(false) }
    val canGoBack =
        navController.previousBackStackEntry != null ||
            (
                openedToLandingOnLaunch.value &&
                    isLaunchLandingBackRoute(currentRoute)
                )

    SideEffect { onPlaybackRepositoryReady(playbackRepository) }

    LaunchedEffect(Unit) {
        FcmTopicHelper.reconcileAfterRestoreIfNeeded(activity, subscriptionRepository)
    }

    // One instance for every onboarding flow, held by the activity so it is cleared when the activity finishes.
    val onboardingViewModel =
        rememberOnboardingViewModel(owner = activity) {
            cx.aswin.boxlore.feature.onboarding.OnboardingViewModel(
                application,
                podcastRepository,
                subscriptionRepository,
                userPrefs,
                // Asked only while onboarding is unfinished: a suggested translation opens with the language question.
                appLanguageSuggestion = { application.container.appLanguage.onboardingSuggestion() },
                // Read per request, so Echo follows a language picked during onboarding.
                echoLanguageTag = { application.container.appLanguage.shownTranslationTag() },
            )
        }

    // Push taps, outside links and in-app announcement buttons share one router above both tablet panes.
    // A player link on a cold start waits for the last session to come back ([sessionRestored]).
    // It opens only while a player is on screen ([playerShownNow], set once the page's chrome is known).
    val sessionRestored = remember { kotlinx.coroutines.CompletableDeferred<Unit>() }
    val playerShownNow = remember { mutableStateOf(false) }
    val playerLink = remember(playbackRepository, sessionRestored, activity) {
        cx.aswin.boxlore.navigation.PlayerLinkState(
            hasEpisode = { playbackRepository.playerState.value.currentEpisode != null },
            playerShown = { playerShownNow.value },
            sessionRestored = sessionRestored,
            requestOpen = { (activity as? cx.aswin.boxlore.MainActivity)?.requestPlayerOpen() },
        )
    }
    val appLinks = cx.aswin.boxlore.navigation.rememberAppLinkTargets(activity, tabletNavigation, application.container.appUpdates, playerLink, onboardingViewModel)
    val currentWarmIntent = warmStartIntent.value
    // MainActivity knows which link the screen was created with; a link that reached the pending slot
    // later (while the tablet notice held the first frame, say) is a warm one.
    val linkOpener = remember { cx.aswin.boxlore.navigation.IntentLinkOpener.forLaunch(activity as? cx.aswin.boxlore.MainActivity) }
    LaunchedEffect(currentWarmIntent) {
        val intent = currentWarmIntent ?: return@LaunchedEffect
        runCatching { linkOpener.open(intent, appLinks) }
            .onFailure { Log.w("BoxLoreAppRoot", "Unable to open notification target", it) }
        intent.removeExtra(cx.aswin.boxlore.navigation.TARGET_ROUTE_EXTRA)
        warmStartIntent.value = null
    }

    val currentIntent = intentState.value
    val hasDeepLink = currentIntent?.data != null
    val currentUser by container.authRepository.currentUser.collectAsStateWithLifecycle()
    var onboardingCompleted by remember {
        mutableStateOf(
            onboardingViewModel.isOnboardingCompleted() ||
                hasDeepLink ||
                (currentUser != null && currentUser?.isEmailVerified == true),
        )
    }
    val isFromOnboardingRoute =
        navBackStackEntry?.arguments?.getBoolean("fromOnboarding") == true ||
            (!onboardingCompleted && currentRoute.startsWith("settings"))
    var isSupportPageActive by remember { mutableStateOf(false) }
    var isAccountPageActive by remember { mutableStateOf(false) }
    val isSupportActive = isSupportPageActive && currentRoute.startsWith("settings")
    val isAccountActive = currentRoute.startsWith("settings") &&
        (isAccountPageActive || navBackStackEntry?.arguments?.getString("page") == "account")
    val showBottomNav =
        shouldShowBottomNav(
            onboardingCompleted = onboardingCompleted,
            currentRoute = currentRoute,
            isFromOnboarding = isFromOnboardingRoute,
        ) &&
            !isSupportActive

    LaunchedEffect(hasDeepLink) {
        if (hasDeepLink) {
            onboardingViewModel.markOnboardingCompletedSilent {
                onboardingCompleted = true
            }
        }
    }

    LaunchedEffect(currentUser) {
        val isVerified = currentUser?.isEmailVerified == true
        if (isVerified && !onboardingCompleted && currentRoute == "onboarding") {
            onboardingViewModel.markOnboardingCompletedSilent {
                onboardingCompleted = true
                navController.navigate("home") {
                    popUpTo("onboarding") { inclusive = true }
                }
            }
        }
    }

    LaunchedEffect(Unit) { installReferrerManager.checkInstallReferrer() }
    LaunchedEffect(installReferrerManager) {
        installReferrerManager.referralFlow.collect { referral ->
            Log.d("MainActivityReferrer", "Received referral: $referral")
            val path = installReferralRoute(referral)
            if (path != null) {
                onboardingViewModel.markOnboardingCompletedSilent { onboardingCompleted = true }
                tabletNavigation.navigate(navController, path) { launchSingleTop = true }
            }
        }
    }

    // Held in the activity's view model store, so the question stays open when the activity is recreated.
    val shellDialogs = rememberShellPendingDialogs(activity)
    var loreQueueConflictEpisode by shellDialogs::loreQueueConflictEpisode
    val loreShowFallback = rememberLoreShowFallback()
    val queueLoreEpisode: (Episode) -> Unit = { episode ->
        queueManager.addToQueue(episode, loreQueuePodcast(episode, loreShowFallback), PlaybackEntryPoint.LEARN)
    }

    val isOnline by container.connectivityObserver.isOnlineFlow.collectAsStateWithLifecycle()
    val artworkRecoveryGeneration = cx.aswin.boxlore.core.designsystem.components.rememberArtworkRecoveryGeneration(isOnline)

    LaunchedEffect(onboardingCompleted) {
        if (onboardingCompleted) {
            startupWorkGate.runWhenReady {
                withContext(Dispatchers.IO) { container.subscriptionForegroundSync.ensureStarted() }
            }
        }
    }

    LaunchedEffect(onboardingCompleted, isOnline) {
        if (onboardingCompleted) {
            startupWorkGate.runWhenReady {
                withContext(Dispatchers.IO) { container.legacyRssRepair.ensureStarted() }
            }
        }
    }

    LaunchedEffect(smartDownloadManager) {
        startupWorkGate.runWhenReady {
            try {
                val lastSyncTime = userPrefs.smartDownloadsLastSyncTimeStream.first()
                val isEnabled = userPrefs.smartDownloadsEnabledStream.first()
                if (isEnabled && System.currentTimeMillis() - lastSyncTime > 24 * 3600 * 1000L) {
                    Log.d("MainActivity", "Last smart sync > 24h ago. Triggering graceful catch-up sync.")
                    withContext(Dispatchers.IO) {
                        smartDownloadManager.performSync(isForeground = true)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("MainActivity", "Failed to check catch-up sync status", e)
            }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    if (onboardingCompleted) {
        DisposableEffect(lifecycleOwner) {
            var skipFirstStart = true
            val observer =
                LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_START) {
                        container.checkSupportReplies()
                        if (SubscriptionResumeRefreshLogic.shouldRequestRefreshOnStart(skipFirstStart)) {
                            container.subscriptionForegroundSync.requestRefresh()
                        }
                        skipFirstStart = false
                    }
                }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }
    }

    @Suppress("UNUSED_VARIABLE")
    val hasUserSetConsent by consentManager.hasUserSetConsent.collectAsState(initial = true)

    @Suppress("UNUSED_VARIABLE")
    val crashlyticsConsent by consentManager.isCrashReportingConsented.collectAsState(initial = false)
    val currentRegion by userPrefs.regionStream.collectAsState(initial = "us")
    val contentLanguages by userPrefs.contentLanguagesStream.collectAsState(initial = listOf("en"))
    val contentEnglishOff by userPrefs.contentEnglishOffStream.collectAsState(initial = false)

    val themeConfig by userPrefs.themeConfigStream.collectAsState(
        initial = remember { userPrefs.cachedThemeConfig },
    )
    val skipBehavior by userPrefs.skipBehaviorStream.collectAsState(initial = "just_skip")
    val skipBeginningMs by userPrefs.skipBeginningMsStream.collectAsState(initial = 0L)
    val skipEndingMs by userPrefs.skipEndingMsStream.collectAsState(initial = 0L)
    val seekBackwardMs by userPrefs.seekBackwardMsStream.collectAsState(initial = 10_000L)
    val seekForwardMs by userPrefs.seekForwardMsStream.collectAsState(initial = 30_000L)
    val miniPlayerSeekButtonsEnabled by userPrefs.miniPlayerSeekButtonsEnabledStream.collectAsStateWithLifecycle(initialValue = false)
    val fullPlayerStyle by userPrefs.fullPlayerStyleStream.collectAsStateWithLifecycle(initialValue = userPrefs.cachedFullPlayerStyle)
    val hideCompletedInHome by userPrefs.hideCompletedInHomeStream.collectAsState(initial = true)
    val hideCompletedInSubs by userPrefs.hideCompletedInSubsStream.collectAsState(initial = true)
    val hideCompletedInShowDetails by userPrefs.hideCompletedInShowDetailsStream.collectAsState(initial = false)
    val restartForgottenEpisodes by userPrefs.restartForgottenEpisodesStream.collectAsState(initial = true)
    val sameShowQueueOnly by userPrefs.sameShowQueueOnlyStream.collectAsState(initial = false)
    val homeShortcutsInLibrary by userPrefs.homeShortcutsInLibraryStream.collectAsState(initial = false)
    val discoverySections by userPrefs.discoverySectionsStream.collectAsState(initial = cx.aswin.boxlore.core.prefs.DiscoverySections())
    val useDynamicColor by userPrefs.useDynamicColorStream.collectAsState(
        initial = remember { userPrefs.cachedUseDynamicColor },
    )
    val themeBrand by userPrefs.themeBrandStream.collectAsState(
        initial = remember { userPrefs.cachedThemeBrand },
    )
    val artworkColorsEnabled by userPrefs.artworkColorsEnabledStream.collectAsState(initial = remember { userPrefs.cachedArtworkColorsEnabled })
    val navigationBlurLevel by userPrefs.navigationBlurLevelStream.collectAsState(initial = remember { userPrefs.cachedNavigationBlurLevel })
    val heroCardStyle by userPrefs.heroCardStyleStream.collectAsState(initial = remember { userPrefs.cachedHeroCardStyle })
    val heroCoverShade by userPrefs.heroCoverShadeStream.collectAsState(initial = remember { userPrefs.cachedHeroCoverShade })
    val heroTideProgress by userPrefs.heroTideProgressStream.collectAsState(initial = remember { userPrefs.cachedHeroTideProgress })
    // Person properties follow the hero look, default included, so dashboards can count every listener's pick.
    LaunchedEffect(heroCardStyle, heroCoverShade) { AnalyticsHelper.syncHomeHeroStylePersonProperties(heroCardStyle, heroCoverShade) }
    val savedCustomTheme by userPrefs.customThemeStream.collectAsState(initial = remember { userPrefs.cachedCustomTheme })
    val surfaceStyle by userPrefs.surfaceStyleStream.collectAsState(
        initial = remember { userPrefs.cachedSurfaceStyle },
    )
    val fontRoundnessKey by userPrefs.fontRoundnessStream.collectAsStateWithLifecycle(
        initialValue = remember { userPrefs.cachedFontRoundness },
    )
    val navigationStyleKey by userPrefs.navigationStyleStream.collectAsState(
        initial = remember { userPrefs.cachedNavigationStyle },
    )
    val openAppToKey by userPrefs.openAppToStream.collectAsState(
        initial = remember { userPrefs.cachedOpenAppTo },
    )
    val widgetAppearance by userPrefs.widgetAppearanceStream.collectAsState(
        initial = remember { userPrefs.cachedWidgetAppearance },
    )
    val widgetShowsArtwork by userPrefs.widgetShowsArtworkStream.collectAsState(
        initial = remember { userPrefs.cachedWidgetShowsArtwork },
    )
    val exploreDefaultTab by userPrefs.exploreDefaultTabStream.collectAsState(
        initial = remember { userPrefs.cachedExploreDefaultTab },
    )
    val subscriptionsDefaultTab by userPrefs.subscriptionsDefaultTabStream.collectAsState(
        initial = remember { userPrefs.cachedSubscriptionsDefaultTab },
    )
    val subscriptionsTabStyle by userPrefs.subscriptionsTabStyleStream.collectAsState(
        initial = remember { userPrefs.cachedSubscriptionsTabStyle },
    )
    val navigationStyle = remember(navigationStyleKey) { NavigationStyle.fromKey(navigationStyleKey) }
    val fontRoundness =
        remember(fontRoundnessKey) {
            FontRoundness.axisValue(fontRoundnessKey)
        }
    val hasSeenMarkPlayedTip by userPrefs.hasSeenMarkPlayedTip.collectAsState(initial = true)
    val announcementSession = cx.aswin.boxlore.ui.announcement.rememberAnnouncementSession()
    val announcementQueue by userPrefs.announcementQueueStream.collectAsState(initial = null)
    var unsavedEndings by cx.aswin.boxlore.ui.announcement.rememberUnsavedEndings(announcementSession)
    // Home's survey and review prompt and the message sheet take turns: neither opens over the other.
    val promptSheets = remember { cx.aswin.boxlore.core.designsystem.components.PromptSheetGate() }
    // The updater covers the screen, so the next message waits while it is open.
    val updaterOpen by application.container.appUpdates.visible.collectAsState()
    // A message's button that opened something leaves it on screen: the next message waits for the next session.
    var messageActedInSession by rememberSaveable { mutableStateOf<String?>(null) }
    val activeAnnouncement = cx.aswin.boxlore.ui.announcement.rememberUpAnnouncement(
        queue = announcementQueue,
        session = announcementSession,
        unsavedEndings = unsavedEndings,
        held = updaterOpen || promptSheets.promptUp || messageActedInSession == announcementSession,
        // The Android Auto tip matters while the phone is in the car, so it goes ahead of other messages.
        goesFirst = cx.aswin.boxlore.ui.announcement.AndroidAutoTip::isAlert,
    )
    LaunchedEffect(announcementSession) {
        cx.aswin.boxlore.ui.announcement.announcementWrite(Unit) { userPrefs.pruneAnnouncements(System.currentTimeMillis(), announcementSession) }
    }
    val dismissedFeatureVersion by userPrefs.dismissedFeatureVersion.collectAsState(initial = "")
    val legacyRssRepairInProgress by container.legacyRssRepair.inProgress.collectAsStateWithLifecycle()
    // The update page always wins: nothing else of boxlore's opens over it.
    val updatePageUp by container.serverUpdateAsks.messagesWait.collectAsStateWithLifecycle()

    val isPlaying by remember(playbackRepository) {
        playbackRepository.playerState.map { it.isPlaying }.distinctUntilChanged()
    }.collectAsState(initial = false)
    val showLateNightNudge by remember(playbackRepository) {
        playbackRepository.playerState.map { it.showLateNightNudge }.distinctUntilChanged()
    }.collectAsState(initial = false)
    val currentEpisode by remember(playbackRepository) {
        playbackRepository.playerState.map { it.currentEpisode }.distinctUntilChanged()
    }.collectAsState(initial = null)
    val isModeSwitching by ModeSwitchState.isSwitching.collectAsState()

    DownloadBandwidthEffect(isPlaying = isPlaying)

    val miniPlayerPadding =
        remember(currentEpisode, navigationStyle, isAccountActive) {
            appBottomChromeContentPadding(
                style = navigationStyle,
                isMiniPlayerVisible = currentEpisode != null && !isAccountActive,
            )
        }

    val darkTheme =
        when (themeConfig) {
            "light" -> false
            "dark" -> true
            else -> isSystemInDarkTheme()
        }

    var appInstanceId by remember { mutableStateOf<String?>(null) }
    var isInitialHomeContentReady by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        FcmTopicHelper.subscribeDefaultTopics(activity)
    }

    // The import page, its progress and a running import live in the activity's view model store, so
    // they carry on when the activity is recreated (text or display size, a foldable's screens).
    val importViewModel = rememberLibraryImportViewModel(activity) {
        val appContext = activity.applicationContext
        LibraryImportViewModel(
            runJson = { uri, onStateChange ->
                performJsonLibraryImport(uri, appContext, subscriptionRepository, playbackRepository, podcastRepository, userPrefs, onStateChange)
            },
            runOpmlStep = { state, onStateChange ->
                runOpmlImportStep(state, onStateChange, appContext, subscriptionRepository, playbackRepository, podcastRepository)
            },
        )
    }
    var opmlImportState by importViewModel::state
    var opmlImportSource by importViewModel::source
    // Home's review prompt waits a couple of days after an import: marked when it starts (a backup's
    // listening history lands before it ends) and again when it succeeds.
    val importPhase = libraryImportPhase(opmlImportState)
    LaunchedEffect(importPhase) {
        importViewModel.markPhase(importPhase) { userPrefs.markLibraryImported() }
    }

    fun performJsonImport(uri: android.net.Uri) = importViewModel.importJson(uri)

    LaunchedEffect(Unit) {
        try {
            if (playbackRepository.restoreLastSession()) {
                val state = playbackRepository.playerState.value
                AnalyticsHelper.trackSessionRestorePrompt(
                    action = "restored",
                    episodeId = state.currentEpisode?.id,
                    podcastId = state.currentPodcast?.id,
                    positionSeconds = state.position / 1000f,
                )
            }
        } finally {
            sessionRestored.complete(Unit)
        }
    }

    val featureAnnouncementId = "android_auto_1_3_6"
    var activeFeatureFlag by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(dismissedFeatureVersion) {
        if (dismissedFeatureVersion != featureAnnouncementId && dismissedFeatureVersion != "android_auto_1.3.6") {
            cx.aswin.boxlore.core.analytics.PostHogStartup.runWhenReady {
                activeFeatureFlag = PostHog.getFeatureFlag("active_feature_announcement") as? String
                cx.aswin.boxlore.core.analytics.AnalyticsHelper.reloadFeatureFlags {
                    activeFeatureFlag = PostHog.getFeatureFlag("active_feature_announcement") as? String
                }
            }
        }
    }
    val showFeatureDialog =
        currentRoute == "home" &&
            activeFeatureFlag == featureAnnouncementId &&
            dismissedFeatureVersion != featureAnnouncementId &&
            dismissedFeatureVersion != "android_auto_1.3.6" &&
            activeAnnouncement == null

    val artworkNavigation = remember { cx.aswin.boxlore.core.designsystem.theme.ArtworkNavigationColors() }
    val windowLayout = LocalBoxloreWindowLayout.current
    // A full-window route (setup or a campaign page) keeps the mini player and player pane off it, like account and support.
    val playerChromeAllowed = shouldShowPlayerChrome(isAccountActive, isFromOnboardingRoute, isSupportActive, isModeSwitching) && !isFullWindowRoute(currentRoute)
    val playerShown = playerHostShown(windowLayout, showBottomNav, playerChromeAllowed, tabletNavigation.hasDetail)
    playerShownNow.value = playerShown // Kept current in composition, as rememberUpdatedState does.
    BoxLoreTheme(
        darkTheme = darkTheme,
        dynamicColor = useDynamicColor,
        artworkColorsEnabled = artworkColorsEnabled,
        themeBrand = themeBrand,
        surfaceStyle = surfaceStyle,
        fontRoundness = fontRoundness,
    ) {
        cx.aswin.boxlore.updates.AppUpdatesHost(application.container.appUpdates, activity) {
        val feedbackReplyWaiting by application.container.supportRepository.replyWaiting.collectAsState()
        CompositionLocalProvider(
            cx.aswin.boxlore.core.designsystem.servercards.LocalServerCardHost provides cx.aswin.boxlore.servercards.rememberServerCardHost(container.serverCards, appLinks),
            cx.aswin.boxlore.core.designsystem.components.LocalPromptSheetGate provides promptSheets,
            // Until the queue loads a recreated screen's card may be on its way back, so Home's prompts wait too,
            // as they do behind the update page.
            cx.aswin.boxlore.core.designsystem.components.LocalMessageSheetUp provides
                (updatePageUp || onboardingCompleted && cx.aswin.boxlore.ui.announcement.messageSheetMayBeUp(announcementQueue, activeAnnouncement)),
        ) {
        CompositionLocalProvider(cx.aswin.boxlore.core.designsystem.components.LocalFeedbackReplyWaiting provides feedbackReplyWaiting, LocalBoxloreWindowLayout provides windowLayout, cx.aswin.boxlore.core.designsystem.components.LocalArtworkRecoveryGeneration provides artworkRecoveryGeneration, LocalNavigationStyle provides navigationStyle, cx.aswin.boxlore.core.designsystem.theme.LocalArtworkNavigationColors provides artworkNavigation) {
            // The API session's Turnstile check runs here (sign-in and step-ups), on any screen; invisible unless Turnstile asks for a tap.
            application.apiSessions?.let { sessions ->
                cx.aswin.boxlore.session.turnstile.TurnstileStepUpHost(sessions.turnstile, sessions.apiBaseUrl)
            }
            LoreQueueConflictHost(shellDialogs) { episode ->
                playbackRepository.stopAndClearQueue()
                queueLoreEpisode(episode)
            }

            // The update page always wins: messages and polls wait behind it.
            cx.aswin.boxlore.updates.UpdatePageGate(application.container.serverUpdateAsks) {
            if (onboardingCompleted && activeAnnouncement != null) {
                cx.aswin.boxlore.ui.announcement.InAppMessageHost(
                    announcement = activeAnnouncement,
                    session = announcementSession,
                    store = remember(userPrefs) { userPrefs.inAppMessageStore() },
                    isSuppressed = activity::shouldSuppressAnnouncement,
                    onUnsavedEnding = { unsavedEndings = unsavedEndings + cx.aswin.boxlore.core.prefs.AnnouncementQueue.key(it) },
                    // The card stays up when its button opened nothing.
                    onAction = { announcement, route -> openAnnouncementAction(announcement, route, appLinks) },
                    canOpen = { canOpenAnnouncementAction(it, appLinks) },
                    // A player button needs an episode and a player on screen, an Echo button needs Echo closed.
                    canOpenKey = (currentEpisode != null && playerShown) to (currentRoute == cx.aswin.boxlore.navigation.ECHO_ROUTE),
                    // Links resolve once the primary graph is set; the card waits until then.
                    linksReady = navBackStackEntry != null,
                    onActionEnded = { messageActedInSession = announcementSession },
                )
            }
            }

            // A release message asks for the update itself; the prompt then waits for the next session.
            val releaseMessage = remember(activeAnnouncement) { activeAnnouncement?.let { cx.aswin.boxlore.updates.showsReleaseMessage(activity, it) } == true }
            cx.aswin.boxlore.updates.ServerUpdateAskHost(
                asks = application.container.serverUpdateAsks,
                updates = application.container.appUpdates,
                promptAllowed = onboardingCompleted && activeAnnouncement == null && !showFeatureDialog,
                session = announcementSession,
                releaseMessageUp = onboardingCompleted && !updatePageUp && releaseMessage,
            )

            if (showFeatureDialog && !updatePageUp) {
                FeatureAnnouncementOverlay(
                    featureAnnouncementId = featureAnnouncementId,
                    userPrefs = userPrefs,
                )
            }

            val navigationContent: @Composable (androidx.navigation.NavHostController, Boolean) -> Unit = { controller, detailOnly ->
            BoxLoreNavHost(
                navController = controller,
                application = application,
                session =
                NavHostSession(
                    onboardingCompleted = onboardingCompleted,
                    onOnboardingCompleted = { onboardingCompleted = true },
                    onInitialHomeContentReady = {
                        isInitialHomeContentReady = true
                        startupWorkGate.markReady()
                    },
                    onboardingViewModel = onboardingViewModel,
                    hasDeepLink = hasDeepLink,
                    openedToLandingOnLaunch = openedToLandingOnLaunch,
                    currentEpisode = currentEpisode,
                    miniPlayerPadding = if (windowLayout.usesTabletLayout) {
                        appBottomChromeContentPadding(
                            style = navigationStyle,
                            isMiniPlayerVisible = currentEpisode != null &&
                                playerChromeAllowed &&
                                !cx.aswin.boxlore.core.designsystem.layout.LocalBoxlorePlayerPaneVisible.current &&
                                dockedPlayerCoversPane(
                                    cx.aswin.boxlore.core.designsystem.layout.LocalBoxlorePaneBounds.current,
                                    cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreDockedPlayerBounds.current,
                                ),
                            navigationRailVisible = true,
                        )
                    } else {
                        miniPlayerPadding
                    },
                    hasSeenMarkPlayedTip = hasSeenMarkPlayedTip,
                    appInstanceId = appInstanceId,
                ),
                opmlCallbacks =
                NavOpmlCallbacks(
                    importState = opmlImportState,
                    onImportStateChange = { opmlImportState = it },
                    triggerKey = importViewModel.triggerKey,
                    onTriggerKeyChange = { importViewModel.runStep(it) },
                    onSourceChange = { opmlImportSource = it },
                    performJsonImport = ::performJsonImport,
                ),
                actions =
                NavHostActions(
                    onLoreQueueConflictEpisode = { loreQueueConflictEpisode = it },
                    queueLoreEpisode = queueLoreEpisode,
                    onShowFeedbackSheet = { navController.navigate("feedback") },
                    onSubmitFeedback = onSubmitFeedback,
                    onSupportPageVisibilityChanged = { isSupportPageActive = it },
                    onAccountPageVisibilityChanged = { isAccountPageActive = it },
                ),
                settingsState =
                NavSettingsState(
                    currentRegion = currentRegion,
                    contentLanguages = contentLanguages,
                    contentEnglishOff = contentEnglishOff,
                    themeConfig = themeConfig,
                    useDynamicColor = useDynamicColor,
                    themeBrand = themeBrand,
                    surfaceStyle = surfaceStyle,
                    artworkColorsEnabled = artworkColorsEnabled,
                    navigationBlurLevel = navigationBlurLevel,
                    heroCardStyle = heroCardStyle,
                    heroCoverShade = heroCoverShade,
                    heroTideProgress = heroTideProgress,
                    savedCustomTheme = savedCustomTheme,
                    fontRoundness = fontRoundnessKey,
                    navigationStyle = navigationStyleKey,
                    openAppTo = openAppToKey,
                    skipBehavior = skipBehavior,
                    skipBeginningMs = skipBeginningMs,
                    skipEndingMs = skipEndingMs,
                    seekBackwardMs = seekBackwardMs,
                    seekForwardMs = seekForwardMs,
                    miniPlayerSeekButtonsEnabled = miniPlayerSeekButtonsEnabled,
                    fullPlayerStyle = fullPlayerStyle,
                    hideCompletedInHome = hideCompletedInHome,
                    hideCompletedInSubs = hideCompletedInSubs,
                    hideCompletedInShowDetails = hideCompletedInShowDetails,
                    restartForgottenEpisodes = restartForgottenEpisodes,
                    sameShowQueueOnly = sameShowQueueOnly,
                    homeShortcutsInLibrary = homeShortcutsInLibrary,
                    discoverySections = discoverySections,
                    widgetAppearance = widgetAppearance,
                    widgetShowsArtwork = widgetShowsArtwork,
                    exploreDefaultTab = exploreDefaultTab,
                    subscriptionsDefaultTab = subscriptionsDefaultTab,
                    subscriptionsTabStyle = subscriptionsTabStyle,
                ),
                detailsOnly = detailOnly,
            )
            }
            val activeTab = resolveBottomNavTab(currentRoute, remember(navBackStackEntry) { snapshotNavBackStack(navController) })
            cx.aswin.boxlore.feature.player.v2.RetainedPlayerPresentation(windowLayout.usesTabletLayout) {
            // Lore lends the bar or rail its colours, except while Back shows the page under it.
            val movingColors = artworkNavigation.movingColorsFor(navBackStackEntry?.id).takeIf { artworkNavigation.appThemePreviewEntryId == null }
            TabletAppShell(
                navigation = tabletNavigation,
                navigationVisible = showBottomNav,
                playerAllowed = playerChromeAllowed,
                hasEpisode = currentEpisode != null,
                activeTab = activeTab,
                onNavigateTab = { tab, revealedPrimary -> navController.selectBottomNavTab(tab, activeTab, revealedPrimary) },
                overlayOverPrimary = showFeatureDialog,
                railColors = movingColors,
                content = TabletShellContent(
                    keyboardActions = PlaybackKeyboardActions(playbackRepository::togglePlayPause, playbackRepository::skipBackward, playbackRepository::skipForward),
                    details = { navigationContent(tabletNavigation.detail, true) },
                    player = { contextPane ->
                        TabletAppPlayer(
                            cx.aswin.boxlore.feature.player.v2.FullPlayerDependencies(playbackRepository, downloadRepository, userPrefs),
                            tabletNavigation,
                            contextPane,
                            playerSheetActions(navController, playbackRepository, {}, onPlayerOpenRequestHandled, navigate = { tabletNavigation.navigate(navController, it) { launchSingleTop = true } }),
                            TabletPlayerOptions(navigationStyle, miniPlayerSeekButtonsEnabled, playerOpenRequest, windowLayout.usesTabletLayout),
                        )
                    },
                    primary = {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val density = LocalDensity.current
                val adaptivePlayer = rememberAdaptivePlayerChrome(
                    enabled = !windowLayout.usesTabletLayout &&
                        canUseAdaptivePlayer(
                        style = navigationStyle,
                        navigationVisible = showBottomNav,
                        hasEpisode = currentEpisode != null,
                        suppressed = !playerChromeAllowed,
                        widthDp = maxWidth.value,
                    ),
                    episodeId = currentEpisode?.id,
                    route = currentRoute,
                )
                val navigationColors = if (artworkNavigation.appThemePreviewEntryId == null && cx.aswin.boxlore.navigation.tintsNavigationBar(currentRoute, artworkColorsEnabled)) {
                    artworkNavigation.colorsFor(navBackStackEntry?.id)
                } else {
                    null
                }
                val navigationPageColors = movingColors.takeIf { !windowLayout.usesTabletLayout }
                val navigationBackground = navigationColors?.background ?: MaterialTheme.colorScheme.surface
                val showNavigationBlur = showsFloatingNavigationBlur(navigationStyle, showBottomNav, navigationBlurLevel, windowLayout.usesTabletLayout, maxWidth)
                val navigationBlur = remember { HazeState() }
                Scaffold(
                    containerColor = navigationBackground,
                    contentColor = navigationColors?.onBackground ?: MaterialTheme.colorScheme.onSurface,
                    // Screens own their system-bar insets; keep Scaffold padding at zero.
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                ) { innerPadding ->
                    // Consume Scaffold padding for lint; with zeroed insets this is a no-op.
                    Box(
                        modifier = Modifier.padding(innerPadding).fillMaxSize()
                            .nestedScroll(adaptivePlayer.scrollConnection)
                            // The page is what blurs behind the floating bar.
                            .then(if (showNavigationBlur) Modifier.hazeSource(navigationBlur) else Modifier),
                    ) {
                        PredictiveBackWrapper(
                            enabled = canGoBack && !tabletNavigation.detailActive,
                            backgroundColor = navigationBackground,
                            onBack = {
                                when (
                                    resolveLaunchSubscriptionsBack(
                                        openedToLandingOnLaunch.value &&
                                            isLaunchLandingBackRoute(currentRoute),
                                    )
                                ) {
                                    LaunchSubscriptionsBackAction.NavigateHome -> {
                                        openedToLandingOnLaunch.value = false
                                        navController.navigateHomeFromLaunchSubscriptions()
                                    }
                                    LaunchSubscriptionsBackAction.PopBackStack -> navController.popBackStack()
                                }
                            },
                        ) {
                            CompositionLocalProvider(LocalAdaptivePlayerCompactProgress provides adaptivePlayer.progress) {
                                navigationContent(navController, false)
                            }
                        }
                    }
                }

                val screenHeightDp = maxHeight
                // Side system buttons, the camera cutout and the 560dp cap on wide, short windows.
                val (chromeLeftInset, chromeRightInset) = phoneChromeSideOffsets(navigationStyle, maxWidth)
                val systemNavBarHeight = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                val chromeMetrics = navigationChromeMetrics(navigationStyle)
                val bottomChromeClearance = chromeMetrics.bottomNavigationClearance
                val containerHeight = screenHeightDp + systemNavBarHeight + 50.dp
                val collapsedTargetY =
                    with(density) {
                        appMiniPlayerTopOffset(navigationStyle, screenHeightDp, systemNavBarHeight).toPx()
                    }

                if (showNavigationBlur) {
                    FloatingNavigationBlurStrip(
                        state = navigationBlur,
                        level = navigationBlurLevel,
                        bottomChrome = FloatingNavigationBlur.barChrome(navigationStyle, systemNavigationInset = systemNavBarHeight),
                        pageColor = { navigationPageColors?.invoke()?.background ?: navigationBackground },
                        modifier = Modifier.align(Alignment.BottomCenter).absolutePadding(left = chromeLeftInset, right = chromeRightInset),
                    )
                }

                if (showBottomNav && !windowLayout.usesTabletLayout) {
                    val activeTab = resolveBottomNavTab(currentRoute, remember(navBackStackEntry) { snapshotNavBackStack(navController) })
                    PhoneBottomNavigation(
                        navController,
                        tabletNavigation,
                        activeTab,
                        navigationStyle,
                        navigationColors,
                        isInitialHomeContentReady,
                        adaptivePlayer.progress,
                        chromeLeftInset to chromeRightInset,
                        navigationPageColors,
                    )
                }

                AppPlaybackNotices(
                    repairVisible = legacyRssRepairInProgress,
                    nudgeVisible = showLateNightNudge &&
                        currentEpisode != null &&
                        !isModeSwitching &&
                        !isSupportActive &&
                        !isAccountActive &&
                        !legacyRssRepairInProgress,
                    playbackRepository = playbackRepository,
                    watchTakeover = cx.aswin.boxlore.wearlink.rememberWatchTakeover(container.phoneWearLink),
                )

                if (!windowLayout.usesTabletLayout && !tabletNavigation.hasDetail && playerChromeAllowed) {
                    PlayerSheetScaffold(
                        playbackRepository = playbackRepository,
                        downloadRepository = downloadRepository,
                        userPrefs = userPrefs,
                        layout =
                        PlayerSheetLayout(
                            collapsedTargetY = collapsedTargetY,
                            containerHeight = containerHeight,
                            collapsedHorizontalPadding =
                            if (navigationStyle == NavigationStyle.Floating) {
                                AppNavigationBarHorizontalInset
                            } else {
                                12.dp
                            },
                            collapsedLeftInset = chromeLeftInset,
                            collapsedRightInset = chromeRightInset,
                            navigationStyle = navigationStyle,
                            miniPlayerSeekButtonsEnabled = miniPlayerSeekButtonsEnabled,
                            expandTrigger = playerOpenRequest,
                            compactProgress = adaptivePlayer.progress,
                            compactTargetY = with(density) {
                                (
                                    screenHeightDp - bottomChromeClearance - systemNavBarHeight +
                                        (chromeMetrics.navigationBarHeight - AppLoreNavigationActionSize) / 2
                                    ).toPx()
                            },
                        ),
                        actions =
                        playerSheetActions(navController, playbackRepository, adaptivePlayer.onSheetInteractionChanged, onPlayerOpenRequestHandled),
                        modifier = Modifier.align(Alignment.TopStart),
                    )
                }
            }
                    },
                ),
            )
            }

            OpmlImportDialog(
                state = opmlImportState,
                actions = OpmlImportDialogActions(
                    onDismissRequest = {
                        val currentState = opmlImportState
                        if (currentState is OpmlImportState.Success) {
                            if (currentState.isJson) {
                                if (currentRoute == "onboarding") {
                                    onboardingCompleted = true
                                    navController.navigate("home") {
                                        popUpTo("onboarding") { inclusive = true }
                                    }
                                }
                                onboardingViewModel.markOnboardingCompletedSilent {
                                    activity.recreate()
                                }
                            } else {
                                if (currentRoute == "onboarding") {
                                    AnalyticsHelper.trackOnboardingImportCompleted(
                                        importType = "opml",
                                        importedPodcastCount = currentState.importedCount,
                                        importedPodcastsList = currentState.importedPodcasts.map { it.title },
                                        totalOnboardingTimeSeconds = onboardingViewModel.getTotalOnboardingTime(),
                                        entryPoint = opmlImportSource,
                                    )
                                    onboardingViewModel.generateRecommendationsFromOpml(currentState.importedPodcasts)
                                } else if (opmlImportSource == "home_import_banner") {
                                    AnalyticsHelper.trackOnboardingImportCompleted(
                                        importType = "opml",
                                        importedPodcastCount = currentState.importedCount,
                                        importedPodcastsList = currentState.importedPodcasts.map { it.title },
                                        totalOnboardingTimeSeconds = 0f,
                                        entryPoint = "home_import_banner",
                                    )
                                }
                            }
                        }
                        opmlImportState = OpmlImportState.Idle
                    },
                    onSelectionChanged = { newSelection ->
                        val currentState = opmlImportState
                        if (currentState is OpmlImportState.AskCompleted) {
                            opmlImportState = currentState.copy(selectedIds = newSelection)
                        }
                    },
                    onConfirmCompleted = {
                        val currentState = opmlImportState
                        if (currentState is OpmlImportState.AskCompleted) {
                            val selectedIds = currentState.selectedIds
                            val podcastsToMark = currentState.importedPodcasts.filter { it.id in selectedIds }
                            if (podcastsToMark.isEmpty()) {
                                opmlImportState =
                                    OpmlImportState.Success(
                                        importedCount = currentState.importedPodcasts.size,
                                        completedCount = 0,
                                        isJson = false,
                                        importedPodcasts = currentState.importedPodcasts,
                                        pendingCount = currentState.pendingCount,
                                    )
                            } else {
                                opmlImportState =
                                    OpmlImportState.Completing(
                                        progress = 0f,
                                        currentShowTitle = podcastsToMark.first().title,
                                        podcastsToMark = podcastsToMark,
                                        totalImportedCount = currentState.importedPodcasts.size,
                                        importedPodcasts = currentState.importedPodcasts,
                                        pendingCount = currentState.pendingCount,
                                    )
                                importViewModel.runStep()
                            }
                        }
                    },
                    onSkipCompleted = {
                        val currentState = opmlImportState
                        if (currentState is OpmlImportState.AskCompleted) {
                            opmlImportState =
                                OpmlImportState.Success(
                                    importedCount = currentState.importedPodcasts.size,
                                    completedCount = 0,
                                    isJson = false,
                                    importedPodcasts = currentState.importedPodcasts,
                                    pendingCount = currentState.pendingCount,
                                )
                        }
                    },
                    onImportJsonSelected = { uri -> performJsonImport(uri) },
                    onImportOpmlSelected = { uri ->
                        opmlImportState = OpmlImportState.Parsing(uri)
                        importViewModel.runStep()
                    },
                    onSyncAccountSelected = {
                        opmlImportState = OpmlImportState.Idle
                        val fromOnboarding = resolveIsFromOnboarding(onboardingCompleted, opmlImportSource)
                        navController.navigate("settings?page=account&fromOnboarding=$fromOnboarding&fromImport=true")
                    },
                    onChooseAnotherFile = { opmlImportState = OpmlImportState.ShowSelector },
                ),
            )
        }
        }
        }
    }
}
