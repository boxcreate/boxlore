package cx.aswin.boxlore

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import com.posthog.PostHog
import cx.aswin.boxlore.core.analytics.AnalyticsHelper
import cx.aswin.boxlore.core.playback.PlaybackRepository
import cx.aswin.boxlore.navigation.launchFirstOpenOnCreate
import cx.aswin.boxlore.navigation.pendingLinkWasWarm
import cx.aswin.boxlore.navigation.putPendingLaunchLink
import cx.aswin.boxlore.ui.BoxLoreAppRoot
import cx.aswin.boxlore.updates.PlayAppUpdateHelper
import kotlinx.coroutines.launch

/**
 * Activity shell: splash, edge-to-edge, Play updates, NPS triggers,
 * and [setContent] → [BoxLoreAppRoot] (theme + nav host + overlays).
 *
 * No repository construction — deps come from [BoxLoreApplication.container].
 */
class MainActivity : ComponentActivity() {
    internal val windowLayoutState = mutableStateOf(cx.aswin.boxlore.core.designsystem.layout.BoxloreWindowLayout.Unspecified)
    private val intentState = mutableStateOf<android.content.Intent?>(null)
    private val warmStartIntent = mutableStateOf<android.content.Intent?>(null)

    /** The link this screen was created with, and whether that creation was the install's first launch. */
    internal var launchLink: android.content.Intent? = null
        private set
    internal var launchFirstOpen = false
        private set

    private var expandPlayerTrigger by mutableLongStateOf(0L)

    /** Analytics: deduplicate cold vs warm starts (retained for parity). */
    @Suppress("unused")
    private var isFirstResumeAfterLaunch = true

    @Volatile
    private var playbackRepositoryRef: PlaybackRepository? = null

    private val updateLauncher =
        registerForActivityResult(
            ActivityResultContracts.StartIntentSenderForResult(),
        ) { result ->
            if (result.resultCode != RESULT_OK) {
                android.util.Log.e(
                    "AppUpdate",
                    "Update flow failed or cancelled. Result code: ${result.resultCode}",
                )
            }
        }

    private val playAppUpdateHelper by lazy {
        PlayAppUpdateHelper(this, updateLauncher)
    }
    private val appUpdates get() = (application as BoxLoreApplication).container.appUpdates

    @Volatile private var consumedAuthLink: String? = null
    private var pendingCrossDeviceAuthLink by mutableStateOf<String?>(null)
    private val tabletAlphaPrefs by lazy { cx.aswin.boxlore.core.prefs.BoxcastPrefs(this) }
    internal var tabletAlphaNoticePending by mutableStateOf(false)
        private set
    private var resumePromptsAfterTabletNotice = false

    /** Covers Home from a cold start until the splash has faded ([LaunchCover]). */
    private var launchCover = LaunchCover(coldStart = false)

    private fun restoreTabletAlphaNotice(savedInstanceState: Bundle?, displayShortSideDp: Float) {
        val bounds = windowManager.currentWindowMetrics.bounds
        val density = resources.displayMetrics.density
        tabletAlphaNoticePending = cx.aswin.boxlore.ui.shouldShowTabletAlphaNotice(
            cx.aswin.boxlore.core.designsystem.layout.BoxloreWindowLayout(bounds.width() / density, bounds.height() / density),
            displayShortSideDp,
            tabletAlphaPrefs::hasAcknowledgedTabletAlphaNotice,
            savedInstanceState?.takeIf { it.containsKey(KEY_TABLET_ALPHA_NOTICE_PENDING) }?.getBoolean(KEY_TABLET_ALPHA_NOTICE_PENDING),
        )
    }

    private fun acknowledgeTabletAlphaNotice() {
        tabletAlphaPrefs.acknowledgeTabletAlphaNotice()
        tabletAlphaNoticePending = false
        resumePromptsAfterTabletNotice = true
    }

    /** Android 12/12L show the stored App language here; Android 13+ apply it themselves. */
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(newBase)
        cx.aswin.boxlore.language.AppLanguageController.localeOverride(newBase)?.let(::applyOverrideConfiguration)
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        val link = cx.aswin.boxlore.navigation.takeLaunchIntent(intent) {
            setIntent(it)
            handlePlayerIntent(it)
            handleAuthIntent(it)
        }
        intentState.value = intent
        if (link != null) warmStartIntent.value = link
    }

    private fun handleAuthIntent(intent: android.content.Intent?) {
        val uri = intent?.data ?: return
        val linkString = uri.toString()
        val emailLinkSignIn = (application as BoxLoreApplication).container.emailLinkSignIn
        if (emailLinkSignIn.isSignInLink(linkString)) {
            // Nullify intent data immediately so the one-time link is not routed as a podcast deep link.
            intent.data = null
            setIntent(intent)
            if (consumedAuthLink == linkString || lastConsumedAuthLink == linkString) {
                return
            }

            // The Account page shows the sign-in and the first sync instead of the app changing silently.
            emailLinkSignIn.requestAccountPage()
            val prefs = cx.aswin.boxlore.core.prefs.BoxcastPrefs(this)
            val pendingEmail = prefs.getPendingAuthEmail()
            if (!pendingEmail.isNullOrBlank()) {
                completeSignInWithEmailLink(pendingEmail, linkString)
            } else {
                pendingCrossDeviceAuthLink = linkString
            }
        }
    }

    private fun completeSignInWithEmailLink(email: String, linkString: String) {
        pendingCrossDeviceAuthLink = null
        (application as BoxLoreApplication).container.emailLinkSignIn.signIn(email, linkString) {
            consumedAuthLink = linkString
            lastConsumedAuthLink = linkString
        }
    }

    /** Opens the full player once, as a notification's open-player flag does, and saves that request. */
    internal fun requestPlayerOpen() {
        expandPlayerTrigger = nextPlayerOpenRequest(expandPlayerTrigger, System.currentTimeMillis())
    }

    private fun handlePlayerIntent(intent: android.content.Intent, restored: Boolean = false) {
        takePlayerOpenRequest(intent, restored, System.currentTimeMillis())?.let { expandPlayerTrigger = it }
        if (intent.getBooleanExtra("from_push", false)) {
            intent.removeExtra("from_push")
            AnalyticsHelper.trackNotificationTapped(
                notificationType = intent.getStringExtra("notification_type") ?: "unknown",
                podcastId = intent.getStringExtra("podcast_id"),
                episodeId = intent.getStringExtra("episode_id"),
                targetRoute =
                intent.getStringExtra("target_route")
                    ?: intent.data?.toString(),
                messageId = intent.getStringExtra("message_id"),
            )
        }
    }

    override fun onResume() {
        super.onResume()
        isFirstResumeAfterLaunch = false
        val hourOfDay = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        cx.aswin.boxlore.core.analytics.PostHogStartup.runWhenReady {
            PostHog.register("local_time_of_day", hourOfDay)
        }
        if (!tabletAlphaNoticePending) resumeForegroundPrompts()
    }

    private fun resumeForegroundPrompts() {
        appUpdates.foreground()
        (application as BoxLoreApplication).container.serverUpdateAsks.foreground()
        if (appUpdates.usesPlay) playAppUpdateHelper.resumeInProgressUpdate()
    }

    override fun onStart() {
        super.onStart()
        playbackRepositoryRef?.setUiForeground(true)
        // Opened on the phone during a drive: an install Android Auto hides gets its tip now.
        val androidAutoTip = (application as BoxLoreApplication).container.androidAutoTip
        lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            androidAutoTip.maybeShow(cx.aswin.boxlore.ui.announcement.AndroidAutoTip.Trigger.APP_OPENED)
        }
    }

    override fun onStop() {
        if (!isChangingConfigurations) {
            (application as BoxLoreApplication).startupWorkGate.onUiStopped()
        }
        playbackRepositoryRef?.setUiForeground(false)
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_CONSUMED_AUTH_LINK, consumedAuthLink)
        outState.putString(KEY_PENDING_CROSS_DEVICE_AUTH_LINK, pendingCrossDeviceAuthLink)
        outState.putBoolean(KEY_TABLET_ALPHA_NOTICE_PENDING, tabletAlphaNoticePending)
        outState.putPlayerOpenRequest(expandPlayerTrigger)
        // A link still waiting for the router, behind the tablet notice say, opens after recreation.
        val pending = warmStartIntent.value
        outState.putPendingLaunchLink(pending, warm = pending != null && pending !== launchLink, firstOpen = launchFirstOpen)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        (application as BoxLoreApplication).startupWorkGate.onUiCreated()
        launchCover = installSplashScreen().holdBriefly(coldStart = savedInstanceState == null)
        super.onCreate(savedInstanceState)
        // A presentation boundary: the campaign shown changes only here and after a long time away.
        (application as BoxLoreApplication).campaignStartup.onActivityCreated(restoredState = savedInstanceState != null)
        val displayShortSide = displayShortSideDp()
        (application as BoxLoreApplication).clientIdentity.onDisplayMeasured(displayShortSide)
        restoreTabletAlphaNotice(savedInstanceState, displayShortSide)
        consumedAuthLink = savedInstanceState?.getString(KEY_CONSUMED_AUTH_LINK) ?: consumedAuthLink
        pendingCrossDeviceAuthLink = savedInstanceState?.getString(KEY_PENDING_CROSS_DEVICE_AUTH_LINK)
        expandPlayerTrigger = savedInstanceState.savedPlayerOpenRequest()
        // Before the primary NavController reads the launch Intent on its own. A recreated activity, after
        // process death say, gets its original launch Intent again, and its link already opened unless it
        // was still waiting for the router.
        val link = cx.aswin.boxlore.navigation.launchLinkOnCreate(intent, savedInstanceState) {
            handlePlayerIntent(it, restored = savedInstanceState != null)
            handleAuthIntent(it)
        }
        intentState.value = intent

        // Cold-start deep links / push routes must use the same handleDeepLink path as warm starts.
        if (link != null) warmStartIntent.value = link
        // Known here, before any later link can reach the pending slot (one through onNewIntent while the
        // tablet notice holds the first frame, say), and claimed once per process for the first open.
        launchLink = link.takeUnless { savedInstanceState.pendingLinkWasWarm() }

        try {
            enableEdgeToEdge()
        } catch (e: NoClassDefFoundError) {
            android.util.Log.w(
                "MainActivity",
                "enableEdgeToEdge() failed due to missing framework class, skipping",
                e,
            )
        }

        AnalyticsHelper.trackFirstLaunchIfNecessary(this)
        // After the first launch is recorded, so this screen can claim it (once per process) for its link;
        // a recreated one keeps what it saved with its waiting cold link instead.
        launchFirstOpen = launchFirstOpenOnCreate(savedInstanceState, cx.aswin.boxlore.core.analytics.FirstLaunch::claim)

        setContent {
            val windowLayout = cx.aswin.boxlore.ui.rememberBoxloreWindowLayout()
            androidx.compose.runtime.SideEffect { windowLayoutState.value = windowLayout }
            LaunchedEffect(tabletAlphaNoticePending) {
                withFrameNanos {}
                withFrameNanos {}
                if (tabletAlphaNoticePending) {
                    (application as BoxLoreApplication).startupWorkGate.markReady()
                } else {
                    appUpdates.foreground()
                    if (resumePromptsAfterTabletNotice && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                        resumePromptsAfterTabletNotice = false
                        resumeForegroundPrompts()
                    }
                }
            }
            androidx.compose.runtime.CompositionLocalProvider(
                cx.aswin.boxlore.updates.LocalPlayUpdateAction provides { playAppUpdateHelper.startUpdate() },
                cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout provides windowLayout,
                // The launch screen covers Home until its fade ends: campaign motion waits for it.
                cx.aswin.boxlore.feature.home.campaign.LocalHomeCovered provides launchCover.covered,
                // Every openUri in the app: no app to open a link shows a note instead of crashing.
                androidx.compose.ui.platform.LocalUriHandler provides androidx.compose.runtime.remember { cx.aswin.boxlore.core.designsystem.links.SafeUriHandler(this@MainActivity) },
            ) {
            cx.aswin.boxlore.ui.TabletAlphaStartupGate(
                pending = tabletAlphaNoticePending,
                onAcknowledge = ::acknowledgeTabletAlphaNotice,
                noticeTheme = { notice ->
                    val preferences = (application as BoxLoreApplication).userPreferencesRepository
                    cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme(
                        darkTheme = cx.aswin.boxlore.core.designsystem.theme.darkThemeFromConfig(this@MainActivity, preferences.cachedThemeConfig),
                        dynamicColor = preferences.cachedUseDynamicColor,
                        themeBrand = preferences.cachedThemeBrand,
                        surfaceStyle = preferences.cachedSurfaceStyle,
                        fontRoundness = cx.aswin.boxlore.core.designsystem.theme.FontRoundness.axisValue(preferences.cachedFontRoundness),
                        content = notice,
                    )
                },
            ) {
            // The players offer the watch only while one with boxlore is in reach of this phone.
            val watchPlayOffer = cx.aswin.boxlore.wearlink.rememberWatchPlayOffer((application as BoxLoreApplication).container.phoneWearLink)
            val watchEpisodeActions = cx.aswin.boxlore.wearlink.rememberWatchEpisodeActions((application as BoxLoreApplication).container.phoneWearLink)
            androidx.compose.runtime.CompositionLocalProvider(
                cx.aswin.boxlore.core.designsystem.components.LocalWatchPlayOffer provides watchPlayOffer,
                cx.aswin.boxlore.core.designsystem.components.LocalWatchEpisodeActions provides watchEpisodeActions,
            ) {
            BoxLoreAppRoot(
                activity = this@MainActivity,
                application = application as BoxLoreApplication,
                expandPlayerTrigger = expandPlayerTrigger,
                intentState = intentState,
                warmStartIntent = warmStartIntent,
                onPlaybackRepositoryReady = {
                    playbackRepositoryRef = it
                    it.setUiForeground(lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
                },
            )
            }

            pendingCrossDeviceAuthLink?.let { linkString ->
                cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme {
                    cx.aswin.boxlore.ui.CrossDeviceEmailDialog(
                        onDismiss = { pendingCrossDeviceAuthLink = null },
                        onConfirm = { email ->
                            completeSignInWithEmailLink(email, linkString)
                        },
                    )
                }
            }
            }
            }
        }
    }

    companion object {
        private const val KEY_CONSUMED_AUTH_LINK = "cx.aswin.boxlore.consumed_auth_link"
        private const val KEY_PENDING_CROSS_DEVICE_AUTH_LINK = "cx.aswin.boxlore.pending_cross_device_auth_link"
        private const val KEY_TABLET_ALPHA_NOTICE_PENDING = "cx.aswin.boxlore.tablet_alpha_notice_pending"

        @Volatile private var lastConsumedAuthLink: String? = null
    }
}

/** The display's short side in dp, whatever this window's size: the phone-or-tablet measure (see [cx.aswin.boxlore.session.ClientFormFactor]). */
private fun android.app.Activity.displayShortSideDp(): Float {
    val display = windowManager.maximumWindowMetrics.bounds
    return minOf(display.width(), display.height()) / resources.displayMetrics.density
}

/**
 * Keeps the splash up for [SplashHoldPolicy.MIN_VISIBLE_MILLIS] on a cold launch, then fades it out.
 * Returns the [LaunchCover] that ends when the fade does, or after [SplashHoldPolicy.COVER_FALLBACK_MILLIS].
 */
private fun androidx.core.splashscreen.SplashScreen.holdBriefly(coldStart: Boolean): LaunchCover {
    val cover = LaunchCover(coldStart)
    if (coldStart) android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(cover::gone, SplashHoldPolicy.COVER_FALLBACK_MILLIS)
    val createdAt = android.os.SystemClock.uptimeMillis()
    setKeepOnScreenCondition {
        SplashHoldPolicy.keepOnScreen(createdAt, android.os.SystemClock.uptimeMillis(), coldStart)
    }
    setOnExitAnimationListener { provider ->
        provider.iconView.animate()
            .scaleX(SplashHoldPolicy.EXIT_ICON_SCALE)
            .scaleY(SplashHoldPolicy.EXIT_ICON_SCALE)
            .setDuration(SplashHoldPolicy.EXIT_FADE_MILLIS)
            .start()
        provider.view.animate()
            .alpha(0f)
            .setDuration(SplashHoldPolicy.EXIT_FADE_MILLIS)
            .setInterpolator(android.view.animation.AccelerateInterpolator())
            .withEndAction {
                provider.remove()
                cover.gone()
            }
            .start()
    }
    return cover
}

/**
 * Takes a notification's open-player flag off [intent] and returns the open request it makes, or null.
 * A restored activity's launch intent still carries that tap, so it makes none: the restored activity
 * keeps the request it saved instead ([savedPlayerOpenRequest]).
 */
internal fun takePlayerOpenRequest(intent: android.content.Intent, restored: Boolean, now: Long): Long? {
    if (!intent.getBooleanExtra("EXTRA_OPEN_PLAYER", false)) return null
    intent.removeExtra("EXTRA_OPEN_PLAYER")
    return now.takeUnless { restored }
}

/**
 * Saves the open-player request so a recreated activity keeps it. One the player had not acted on yet
 * still opens it; the app root remembers which it already handled and ignores those.
 */
internal fun Bundle.putPlayerOpenRequest(request: Long) = putLong(KEY_PLAYER_OPEN_REQUEST, request)

/** The open-player request [putPlayerOpenRequest] saved, or 0 for none. */
internal fun Bundle?.savedPlayerOpenRequest(): Long = this?.getLong(KEY_PLAYER_OPEN_REQUEST, 0L) ?: 0L

/**
 * A new open-player request after [previous]: the time [now], or just after [previous] when two come in
 * the same millisecond, so a second request never matches one the player already handled.
 */
internal fun nextPlayerOpenRequest(previous: Long, now: Long): Long = maxOf(now, previous + 1)

/** The open-player request a player should act on: [request] until it is [handled], then 0 for none. */
internal fun pendingPlayerOpenRequest(request: Long, handled: Long): Long = request.takeIf { it != handled } ?: 0L

private const val KEY_PLAYER_OPEN_REQUEST = "cx.aswin.boxlore.player_open_request"
