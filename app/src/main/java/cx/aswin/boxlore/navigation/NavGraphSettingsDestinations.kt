package cx.aswin.boxlore.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import cx.aswin.boxlore.R
import cx.aswin.boxlore.core.analytics.AnalyticsHelper
import cx.aswin.boxlore.core.model.ListeningPeriod
import cx.aswin.boxlore.core.playback.resumeSessions
import cx.aswin.boxlore.feature.home.components.HeroStylePreview
import cx.aswin.boxlore.feature.onboarding.markOnboardingCompletedSilent
import cx.aswin.boxlore.feature.settings.AppearanceSettings
import cx.aswin.boxlore.feature.settings.DownloadsNavigation
import cx.aswin.boxlore.feature.settings.LibraryBackupWriters
import cx.aswin.boxlore.feature.settings.PlaybackSettings
import cx.aswin.boxlore.feature.settings.RegionSettings
import cx.aswin.boxlore.feature.settings.SettingsRepositories
import cx.aswin.boxlore.feature.settings.SettingsScreen
import cx.aswin.boxlore.feature.settings.SettingsScreenConfig
import cx.aswin.boxlore.feature.settings.downloads.AutoDownloadSettingsScreen
import cx.aswin.boxlore.feature.settings.downloads.SmartDownloadsSettingsScreen
import cx.aswin.boxlore.feature.settings.pages.AddableWidget
import cx.aswin.boxlore.feature.settings.pages.AppearanceActions
import cx.aswin.boxlore.feature.settings.pages.AppearanceUiState
import cx.aswin.boxlore.feature.settings.pages.AppearanceWidgetPreview
import cx.aswin.boxlore.feature.settings.pages.PlaybackActions
import cx.aswin.boxlore.feature.settings.pages.PlaybackUiState
import cx.aswin.boxlore.feature.widgets.HomeScreenWidgets
import cx.aswin.boxlore.ui.libraryimport.OpmlImportState
import cx.aswin.boxlore.widgets.HomeScreenWidgetPreview
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

internal fun androidx.navigation.NavGraphBuilder.addSettingsDestination(w: NavGraphWiring) {
    addMainSettingsRoute(w)
    addDownloadSettingsRoutes(w)
    addFeedbackRoute(w)
}

private fun androidx.navigation.NavGraphBuilder.addMainSettingsRoute(w: NavGraphWiring) {
    val navController = w.navController
    val container = w.container
    val scope = w.scope
    val settingsState = w.settingsState
    val appInstanceId = w.session.appInstanceId

    composable(
        route = "settings?page={page}&fromOnboarding={fromOnboarding}&fromImport={fromImport}",
        arguments = settingsRouteArguments(),
        enterTransition = {
            if (targetState.arguments?.getBoolean("fromImport") == true && targetState.arguments?.getString("page") == "account") EnterTransition.None else null
        },
        popEnterTransition = { null },
    ) { backStackEntry ->
        val settingsPage = backStackEntry.arguments?.getString("page")
        val fromOnboardingArg = backStackEntry.arguments?.getBoolean("fromOnboarding") ?: false
        val isFromOnboarding = rememberSaveable { fromOnboardingArg || !w.session.onboardingCompleted }

        SettingsScreen(
            repositories = SettingsRepositories(
                rssPodcastRepository = container.rssPodcastRepository,
                rankingFeedbackRepository = container.rankingFeedbackRepository,
                authRepository = container.authRepository,
                syncStatusFlow = container.cloudSyncTriggerCoordinator.syncStatusFlow,
                emailLinkSignIn = container.emailLinkSignIn,
                onSyncNow = {
                    scope.launch {
                        container.cloudSyncTriggerCoordinator.triggerManualSync()
                    }
                },
                totalListeningHoursFlow = remember(container.playbackRepository) {
                    container.playbackRepository.observeInsights(
                        ListeningPeriod.ALL,
                    ).map { summary ->
                        val displayMs = if (summary.hasEnoughData) {
                            summary.totalConsumedMs
                        } else {
                            0L
                        }
                        displayMs / (3600 * 1000L)
                    }.distinctUntilChanged()
                },
            ),
            config = SettingsScreenConfig(
                onBack = {
                    val user = container.authRepository.currentUser.value
                    handleSettingsOnBack(
                        isFromOnboarding = isFromOnboarding,
                        isUserVerified = user?.isEmailVerified == true,
                        onOnboardingCompleted = w.session.onOnboardingCompleted,
                        markOnboardingCompletedSilent = { onDone ->
                            w.session.onboardingViewModel.markOnboardingCompletedSilent(onDone)
                        },
                        navigateToHome = {
                            navController.navigate("home") {
                                popUpTo("onboarding") { inclusive = true }
                            }
                        },
                        popBackStack = { navController.popBackStack() },
                    )
                },
                onResetAnalytics = ::resetSettingsAnalytics,
                appInstanceId = appInstanceId,
                initialPage = settingsPage,
                isOnboarding = isFromOnboarding,
                onSendFeedback = { navController.navigate("feedback") },
                onCheckForUpdates = { container.appUpdates.open(checkNow = true) },
                tvSignIn = container.tvSignIn,
                onSupportPageVisibilityChanged = w.actions.onSupportPageVisibilityChanged,
                onAccountPageVisibilityChanged = w.actions.onAccountPageVisibilityChanged,
                wearOs = cx.aswin.boxlore.wearlink.rememberWearOsSettings(container.phoneWearLink),
            ),
            regionSettings = RegionSettings(
                currentRegion = settingsState.currentRegion,
                contentLanguages = settingsState.contentLanguages,
                onSetRegion = { region -> scope.launch { w.userPrefs.setRegion(region) } },
                onSetContentLanguages = { languages -> scope.launch { w.userPrefs.setContentLanguages(languages) } },
                englishOff = settingsState.contentEnglishOff,
                onSetEnglishOff = { off -> scope.launch { w.userPrefs.setContentEnglishOff(off) } },
                savedShows = savedShowsControl(container),
                discoverySections = settingsState.discoverySections,
                onSetDiscoverySection = discoverySectionSetter(w),
                hiddenShows = rememberHiddenShowsControl(w),
            ),
            appearanceSettings = buildAppearanceSettings(w),
            playbackSettings = buildPlaybackSettings(w),
            libraryBackupWriters = buildLibraryBackupWriters(w, cx.aswin.boxlore.backup.AutoBackupControlFactory.rememberControl(w.application)),
            downloadsNavigation = DownloadsNavigation(
                onNavigateToSmartDownloads = { navController.navigate(NavRoutes.LIBRARY_DOWNLOADS_SETTINGS) },
                onNavigateToAutoDownloads = { navController.navigate("library/auto_downloads/settings") },
            ),
        )
    }
}

private fun settingsRouteArguments() = listOf(
    navArgument("page") {
        type = NavType.StringType
        nullable = true
        defaultValue = null
    },
    navArgument("fromOnboarding") {
        type = NavType.BoolType
        defaultValue = false
    },
    navArgument("fromImport") {
        type = NavType.BoolType
        defaultValue = false
    },
)

private fun resetSettingsAnalytics() {
    try {
        AnalyticsHelper.resetIdentity()
    } catch (e: Exception) {
        android.util.Log.e("Settings", "Failed to reset analytics", e)
    }
}

/** Every boxlore widget under its picker name, for Appearance › Widgets. Reads strings only. */
internal fun addableWidgets(context: android.content.Context): List<AddableWidget> = HomeScreenWidgets.all.map { widget ->
    AddableWidget(
        key = widget.key,
        name = context.getString(widget.label),
        description = context.getString(widget.description),
        previewWidthDp = widget.previewWidthDp,
        previewHeightDp = widget.previewHeightDp,
        usesShowsCoverStyle = widget.usesShowsCoverStyle,
    )
}

/** Appearance › Widgets draws the real widgets, again whenever a setting changes how they look. */
private fun widgetPreview(w: NavGraphWiring): AppearanceWidgetPreview = { widget, modifier ->
    val settings = w.settingsState
    val look =
        listOf(
            settings.widgetAppearance,
            settings.widgetShowsArtwork,
            settings.themeConfig,
            settings.themeBrand,
            settings.surfaceStyle,
            settings.useDynamicColor,
            settings.fontRoundness,
            settings.savedCustomTheme,
        )
    HomeScreenWidgetPreview(widget.key, DpSize(widget.previewWidthDp.dp, widget.previewHeightDp.dp), look, modifier)
}

/** Appearance's state and actions; Episode titles only is read here, beside the page that sets it. */
@Composable
private fun buildAppearanceSettings(w: NavGraphWiring): AppearanceSettings {
    val episodeTitlesOnly by w.userPrefs.episodeTitlesOnlyStream.collectAsState(initial = false)
    // Read again after every pick: a language change recreates the screen, picking the same one doesn't.
    val appLanguageController = w.container.appLanguage
    var appLanguage by remember { mutableStateOf(appLanguageController.current()) }
    val scope = w.scope
    val userPrefs = w.userPrefs
    val settingsState = w.settingsState

    return AppearanceSettings(
        state = AppearanceUiState(
            currentThemeConfig = settingsState.themeConfig,
            isDynamicColorEnabled = settingsState.useDynamicColor,
            currentThemeBrand = settingsState.themeBrand,
            currentSurfaceStyle = settingsState.surfaceStyle,
            currentFontRoundness = settingsState.fontRoundness,
            currentNavigationStyle = settingsState.navigationStyle,
            currentOpenAppTo = settingsState.openAppTo,
            homeShortcutsInLibrary = settingsState.homeShortcutsInLibrary,
            currentWidgetAppearance = settingsState.widgetAppearance,
            currentWidgetShowsArtwork = settingsState.widgetShowsArtwork,
            addableWidgets = addableWidgets(w.context),
            currentExploreDefaultTab = settingsState.exploreDefaultTab,
            currentSubscriptionsDefaultTab = settingsState.subscriptionsDefaultTab,
            currentSubscriptionsTabStyle = settingsState.subscriptionsTabStyle,
            miniPlayerSeekButtonsEnabled = settingsState.miniPlayerSeekButtonsEnabled,
            episodeTitlesOnly = episodeTitlesOnly,
            fullPlayerStyle = settingsState.fullPlayerStyle,
            artworkColorsEnabled = settingsState.artworkColorsEnabled,
            navigationBlurLevel = settingsState.navigationBlurLevel,
            heroCardStyle = settingsState.heroCardStyle,
            heroCoverShade = settingsState.heroCoverShade,
            heroTideProgress = settingsState.heroTideProgress,
            savedCustomTheme = settingsState.savedCustomTheme,
            discoverySections = settingsState.discoverySections,
            appLanguage = appLanguage,
        ),
        actions = AppearanceActions(
            onSetThemeConfig = { config -> scope.launch { userPrefs.setThemeConfig(config) } },
            onToggleDynamicColor = { enabled -> scope.launch { userPrefs.setUseDynamicColor(enabled) } },
            onSetThemeBrand = { brand -> scope.launch { userPrefs.setThemeBrand(brand) } },
            onSetSurfaceStyle = { style -> scope.launch { userPrefs.setSurfaceStyle(style) } },
            onSetThemePreset = { key -> scope.launch { userPrefs.setThemePreset(key) } },
            onApplyTheme = { selection, custom ->
                scope.launch { userPrefs.setThemeSelection(selection, custom) }
            },
            onSaveCustomTheme = { selection ->
                scope.launch {
                    userPrefs.setThemeSelection(selection, selection)
                    AnalyticsHelper.trackCustomThemeSaved(selection.surfaceStyle)
                }
            },
            onSetArtworkColorsEnabled = { enabled -> scope.launch { userPrefs.setArtworkColorsEnabled(enabled) } },
            onSetNavigationBlurLevel = { level -> scope.launch { userPrefs.setNavigationBlurLevel(level) } },
            onSetHeroCardStyle = { style -> scope.launch { userPrefs.setHeroCardStyle(style) } },
            onSetHeroCoverShade = { shade -> scope.launch { userPrefs.setHeroCoverShade(shade) } },
            onSetHeroTideProgress = { shape -> scope.launch { userPrefs.setHeroTideProgress(shape) } },
            onSetFontRoundness = { roundness -> scope.launch { userPrefs.setFontRoundness(roundness) } },
            onSetNavigationStyle = { style -> scope.launch { userPrefs.setNavigationStyle(style) } },
            onSetOpenAppTo = { openAppTo -> scope.launch { userPrefs.setOpenAppTo(openAppTo) } },
            onSetHomeShortcutsInLibrary = { enabled ->
                scope.launch { userPrefs.setHomeShortcutsInLibrary(enabled) }
            },
            onSetWidgetAppearance = { appearance ->
                scope.launch { userPrefs.setWidgetAppearance(appearance) }
            },
            onSetWidgetShowsArtwork = { style ->
                scope.launch { userPrefs.setWidgetShowsArtwork(style) }
            },
            canAddWidgets = { HomeScreenWidgets.canAdd(w.context) },
            onAddWidget = { key -> HomeScreenWidgets.requestAdd(w.context, key) },
            addedWidgets = HomeScreenWidgets.added,
            onSetExploreDefaultTab = { tab ->
                scope.launch { userPrefs.setExploreDefaultTab(tab) }
            },
            onSetSubscriptionsDefaultTab = { tab ->
                scope.launch { userPrefs.setSubscriptionsDefaultTab(tab) }
            },
            onSetSubscriptionsTabStyle = { style ->
                scope.launch { userPrefs.setSubscriptionsTabStyle(style) }
            },
            onSetMiniPlayerSeekButtonsEnabled = { enabled ->
                scope.launch { userPrefs.setMiniPlayerSeekButtonsEnabled(enabled) }
            },
            onSetFullPlayerStyle = { style ->
                scope.launch { userPrefs.setFullPlayerStyle(style) }
            },
            onSetEpisodeTitlesOnly = { enabled -> scope.launch { userPrefs.setEpisodeTitlesOnly(enabled) } },
            onSetAppLanguage = { language ->
                appLanguageController.set(language, recreate = { (w.context as? android.app.Activity)?.recreate() })
                appLanguage = appLanguageController.current()
            },
        ),
        // Appearance previews draw Home's real hero cards from the listener's recent episodes.
        heroPreview = { style, coverShade, collection, modifier ->
            val sessions by w.playbackRepository.resumeSessions.collectAsState(initial = emptyList())
            HeroStylePreview(style, coverShade, collection, sessions, modifier, tideProgress = settingsState.heroTideProgress)
        },
        widgetPreview = widgetPreview(w),
    )
}

@androidx.compose.runtime.Composable
private fun buildPlaybackSettings(w: NavGraphWiring): PlaybackSettings {
    val scope = w.scope
    val userPrefs = w.userPrefs
    val settingsState = w.settingsState
    val trimSilenceEnabled by userPrefs.trimSilenceEnabledStream.collectAsState(initial = false)
    val closePlayerAtQueueEnd by userPrefs.closePlayerAtQueueEndStream.collectAsState(initial = false)
    val markOldEpisodesPlayed by userPrefs.unfinishedTidyUp.markOldEpisodesPlayedStream.collectAsState(initial = false)
    val rewindOnResumeMs by userPrefs.rewindOnResumeMsStream.collectAsStateWithLifecycle(
        initialValue = cx.aswin.boxlore.core.prefs.PlaybackSkipBounds.DEFAULT_REWIND_ON_RESUME_MS,
    )

    // Reported only when the value changes, so re-picking the current length sends nothing.
    fun trackAndPersistPlaybackDuration(eventName: String, value: Long, previous: Long, persist: suspend (Long) -> Unit) {
        if (value != previous) {
            cx.aswin.boxlore.core.analytics.AnalyticsHelper
                .trackSettingsInteraction(eventName, value.toString())
        }
        scope.launch { persist(value) }
    }

    return PlaybackSettings(
        state = PlaybackUiState(
            skipBehavior = settingsState.skipBehavior,
            skipBeginningMs = settingsState.skipBeginningMs,
            skipEndingMs = settingsState.skipEndingMs,
            seekBackwardMs = settingsState.seekBackwardMs,
            seekForwardMs = settingsState.seekForwardMs,
            hideCompletedInHome = settingsState.hideCompletedInHome,
            hideCompletedInSubs = settingsState.hideCompletedInSubs,
            hideCompletedInShowDetails = settingsState.hideCompletedInShowDetails,
            restartForgottenEpisodes = settingsState.restartForgottenEpisodes,
            markOldEpisodesPlayed = markOldEpisodesPlayed,
            rewindOnResumeMs = rewindOnResumeMs,
            sameShowQueueOnly = settingsState.sameShowQueueOnly,
            trimSilenceEnabled = trimSilenceEnabled,
            closePlayerAtQueueEnd = closePlayerAtQueueEnd,
        ),
        actions = PlaybackActions(
            onSetSkipBehavior = { behavior -> scope.launch { userPrefs.setSkipBehavior(behavior) } },
            onSetSkipBeginningMs = { value ->
                trackAndPersistPlaybackDuration("skip_beginning_changed", value, settingsState.skipBeginningMs, userPrefs::setSkipBeginningMs)
            },
            onSetSkipEndingMs = { value ->
                trackAndPersistPlaybackDuration("skip_ending_changed", value, settingsState.skipEndingMs, userPrefs::setSkipEndingMs)
            },
            onSetSeekBackwardMs = { value ->
                trackAndPersistPlaybackDuration("seek_backward_changed", value, settingsState.seekBackwardMs, userPrefs::setSeekBackwardMs)
            },
            onSetSeekForwardMs = { value ->
                trackAndPersistPlaybackDuration("seek_forward_changed", value, settingsState.seekForwardMs, userPrefs::setSeekForwardMs)
            },
            onSetHideCompletedInHome = { hide -> scope.launch { userPrefs.setHideCompletedInHome(hide) } },
            onSetHideCompletedInSubs = { hide -> scope.launch { userPrefs.setHideCompletedInSubs(hide) } },
            onSetHideCompletedInShowDetails = { hide -> scope.launch { userPrefs.setHideCompletedInShowDetails(hide) } },
            onSetRestartForgottenEpisodes = { enabled ->
                scope.launch { userPrefs.setRestartForgottenEpisodes(enabled) }
            },
            onSetMarkOldEpisodesPlayed = { enabled ->
                if (enabled != markOldEpisodesPlayed) {
                    cx.aswin.boxlore.core.analytics.AnalyticsHelper
                        .trackSettingsInteraction("mark_old_episodes_played_toggled", enabled.toString())
                }
                scope.launch { userPrefs.unfinishedTidyUp.setMarkOldEpisodesPlayed(enabled) }
            },
            onSetRewindOnResumeMs = { value ->
                trackAndPersistPlaybackDuration("rewind_on_resume_changed", value, rewindOnResumeMs, userPrefs::setRewindOnResumeMs)
            },
            onSetSameShowQueueOnly = { enabled ->
                scope.launch { userPrefs.setSameShowQueueOnly(enabled) }
            },
            onSetTrimSilenceEnabled = { enabled ->
                if (enabled != trimSilenceEnabled) {
                    cx.aswin.boxlore.core.analytics.AnalyticsHelper
                        .trackSettingsInteraction("trim_silence_toggled", enabled.toString())
                }
                scope.launch { userPrefs.setTrimSilenceEnabled(enabled) }
            },
            onSetClosePlayerAtQueueEnd = { enabled ->
                if (enabled != closePlayerAtQueueEnd) {
                    cx.aswin.boxlore.core.analytics.AnalyticsHelper
                        .trackSettingsInteraction("close_player_at_queue_end_toggled", enabled.toString())
                }
                scope.launch { userPrefs.setClosePlayerAtQueueEnd(enabled) }
            },
        ),
    )
}

private fun buildLibraryBackupWriters(w: NavGraphWiring, autoBackup: cx.aswin.boxlore.feature.settings.pages.AutoBackupControl): LibraryBackupWriters {
    val scope = w.scope
    val application = w.application
    val podcastRepository = w.podcastRepository
    val playbackRepository = w.playbackRepository
    val subscriptionRepository = w.subscriptionRepository
    val userPrefs = w.userPrefs
    val opmlCallbacks = w.opmlCallbacks

    return LibraryBackupWriters(
        onExportJson = { uri ->
            scope.launch(Dispatchers.IO) {
                runLibraryExport(
                    application = application,
                    uri = uri,
                    format = "json",
                    successToast = R.string.app_library_export_json_success,
                    failureToast = R.string.app_library_export_json_failed,
                ) {
                    // The same file the automatic backup writes, settings included.
                    cx.aswin.boxlore.backup.LibraryJsonBackup.bytes(
                        cx.aswin.boxlore.backup.LibraryJsonBackup.manager(
                            subscriptionRepository,
                            playbackRepository,
                            podcastRepository,
                            userPrefs,
                            application,
                        ),
                    )
                }
            }
        },
        onExportOpml = { uri ->
            scope.launch(Dispatchers.IO) {
                runLibraryExport(
                    application = application,
                    uri = uri,
                    format = "opml",
                    successToast = R.string.app_library_export_opml_success,
                    failureToast = R.string.app_library_export_opml_failed,
                ) {
                    cx.aswin.boxlore.core.catalog.backup.LibraryBackupManager(
                        subscriptionRepository,
                        playbackRepository,
                        podcastRepository,
                        context = application,
                    ).exportLibraryAsOpml()
                        .toByteArray()
                }
            }
        },
        onImportJson = { uri -> opmlCallbacks.performJsonImport(uri) },
        onImportOpml = { uri ->
            opmlCallbacks.onImportStateChange(OpmlImportState.Parsing(uri))
            opmlCallbacks.onTriggerKeyChange(System.currentTimeMillis())
        },
        autoBackup = autoBackup,
    )
}

private fun androidx.navigation.NavGraphBuilder.addDownloadSettingsRoutes(w: NavGraphWiring) {
    val userPrefs = w.userPrefs
    val navController = w.navController

    composable(NavRoutes.LIBRARY_DOWNLOADS_SETTINGS) {
        SmartDownloadsSettingsScreen(
            userPrefs = userPrefs,
            onBack = { navController.popBackStack() },
        )
    }
    composable("smart_downloads_settings") {
        SmartDownloadsSettingsScreen(
            userPrefs = userPrefs,
            onBack = { navController.popBackStack() },
        )
    }
    composable("library/auto_downloads/settings") {
        AutoDownloadSettingsScreen(
            userPrefs = userPrefs,
            onBack = { navController.popBackStack() },
        )
    }
    composable("auto_download_settings") {
        AutoDownloadSettingsScreen(
            userPrefs = userPrefs,
            onBack = { navController.popBackStack() },
        )
    }
}

private fun androidx.navigation.NavGraphBuilder.addFeedbackRoute(w: NavGraphWiring) {
    val navController = w.navController
    val container = w.container

    // `feedback?thread=<id>` opens one conversation (a reply notification's tap); `category`, `prompt` and
    // `source` open a new message on a topic. Plain `feedback` still works.
    composable(
        route = FEEDBACK_ROUTE,
        arguments = FEEDBACK_ROUTE_ARGUMENTS.map { name ->
            navArgument(name) {
                type = NavType.StringType
                nullable = true
                defaultValue = null
            }
        },
    ) { entry ->
        val arguments = entry.arguments
        val topic = remember(entry) {
            cx.aswin.boxlore.feature.settings.feedback.FeedbackTopic.from(
                category = arguments?.getString("category"),
                prompt = arguments?.getString("prompt"),
                source = arguments?.getString("source"),
            )
        }
        cx.aswin.boxlore.feature.settings.feedback.FeedbackScreen(
            supportRepository = container.supportRepository,
            boxcastPrefs = container.boxcastPrefs,
            onBack = { navController.popBackStack() },
            bottomContentPadding = w.session.miniPlayerPadding,
            openThreadId = arguments?.getString("thread"),
            topic = topic,
        )
    }
}

/** Feedback's route: every argument is optional, so plain `feedback` and older links still match. */
internal const val FEEDBACK_ROUTE = "feedback?thread={thread}&category={category}&prompt={prompt}&source={source}"
private val FEEDBACK_ROUTE_ARGUMENTS = listOf("thread", "category", "prompt", "source")

private suspend fun runLibraryExport(
    application: android.app.Application,
    uri: android.net.Uri,
    format: String,
    @androidx.annotation.StringRes successToast: Int,
    @androidx.annotation.StringRes failureToast: Int,
    exportBytes: suspend () -> ByteArray,
) {
    try {
        val bytes = exportBytes()
        (
            application.contentResolver.openOutputStream(uri)
                ?: error("Unable to open export destination")
            ).use { it.write(bytes) }
        cx.aswin.boxlore.core.analytics.AnalyticsHelper.trackBackupRestoreResult(
            action = "export",
            success = true,
            format = format,
        )
        kotlinx.coroutines.withContext(Dispatchers.Main) {
            android.widget.Toast
                .makeText(application, successToast, android.widget.Toast.LENGTH_SHORT)
                .show()
        }
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        cx.aswin.boxlore.core.analytics.AnalyticsHelper.trackBackupRestoreResult(
            action = "export",
            success = false,
            format = format,
            errorMessage =
            cx.aswin.boxlore.ui.libraryimport.LibraryBackupAnalyticsErrors
                .fromThrowable(
                    e,
                    cx.aswin.boxlore.ui.libraryimport.LibraryBackupAnalyticsErrors.EXPORT_FAILED,
                ),
        )
        kotlinx.coroutines.withContext(Dispatchers.Main) {
            android.widget.Toast
                .makeText(
                    application,
                    application.getString(failureToast, e.message.toString()),
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
        }
    }
}

internal fun handleSettingsOnBack(
    isFromOnboarding: Boolean,
    isUserVerified: Boolean,
    onOnboardingCompleted: () -> Unit,
    markOnboardingCompletedSilent: ((() -> Unit) -> Unit)?,
    navigateToHome: () -> Unit,
    popBackStack: () -> Unit,
) {
    if (isFromOnboarding && isUserVerified) {
        onOnboardingCompleted()
        if (markOnboardingCompletedSilent != null) {
            markOnboardingCompletedSilent {
                navigateToHome()
            }
        } else {
            navigateToHome()
        }
    } else {
        popBackStack()
    }
}

/** Library settings › Storage › Clear saved shows, backed by the show-page copies (P4 PR 20). */
private fun savedShowsControl(container: cx.aswin.boxlore.AppContainer) = cx.aswin.boxlore.feature.settings.pages.SavedShowsControl(
    count = { container.localEpisodeCatalogRepository.showPages.unfollowedCount() },
    clear = { container.localEpisodeCatalogRepository.showPages.clearUnfollowed() },
)
