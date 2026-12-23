package cx.aswin.boxlore.campaign

import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import cx.aswin.boxlore.BuildConfig
import cx.aswin.boxlore.core.designsystem.layout.BoxloreLayoutBounds
import cx.aswin.boxlore.core.designsystem.layout.BoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxlorePaneBounds
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.layout.boxlorePaneTopInset
import cx.aswin.boxlore.core.designsystem.theme.LocalEffectiveDarkTheme
import cx.aswin.boxlore.core.designsystem.theme.LocalFontRoundness
import cx.aswin.boxlore.core.designsystem.theme.LocalSurfaceStyle
import cx.aswin.boxlore.core.designsystem.theme.SurfaceStyles
import java.util.Locale

/**
 * Shows one campaign page in its route: the native placeholder until the page says hello and
 * ready (a plain page: until it has loaded), then the page; or a native offline, error, ended or
 * unavailable state. The page view
 * comes from [session], so this host can be recomposed, resized, folded, moved between panes or
 * recreated with the Activity and the page keeps its state.
 *
 * - The web view is created only once the route's entry is resumed (after the enter transition)
 *   and loaded once; a page that already exists (a preload, or a return from a show) attaches at once.
 * - Page actions reach [host] only while the entry is resumed.
 * - The environment (theme, insets, window, fold) is pushed to the page whenever it changes.
 * - A bridged page has the whole window and its own Close; a plain page sits in [CampaignPageFrame],
 *   in its own colour once shown, and closes with a swipe down. [isCovered] says another screen
 *   sits on top of the page's entry.
 */
@Composable
internal fun CampaignPageHost(
    session: CampaignPageSession,
    host: CampaignHost,
    isOnline: () -> Boolean,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    isCovered: () -> Boolean = { false },
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycleState by lifecycle.currentStateFlow.collectAsState()
    val resumed = lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    var opened by remember(session) { mutableStateOf(session.hasPage) }
    val pageBounds = remember { RestingBounds() }
    LaunchedEffect(session, resumed) {
        if (resumed) {
            opened = true
            pageBounds.settle()
        }
    }
    val status by session.state.collectAsState()
    val generation by session.pageGeneration.collectAsState()
    val environment = rememberCampaignEnvironment(pageBounds.value)
    val currentHost by rememberUpdatedState(host)
    val currentOnline by rememberUpdatedState(isOnline)
    val context = LocalContext.current
    val density = LocalDensity.current
    val surface = MaterialTheme.colorScheme.surface

    val showing = CampaignPageShowing(environment.look(), LocalBoxlorePaneBounds.current)
    SideEffect { if (resumed) session.showing = showing }

    LaunchedEffect(session, environment) { session.updateEnvironment(environment.toJson()) }
    DisposableEffect(session, resumed) {
        session.bindHost(if (resumed) currentHost else null)
        onDispose { session.bindHost(null) }
    }

    // A plain page can't read boxlore's insets or offer Close: it sits inside the safe area, framed in its own colour.
    val plain = session.isPlainPage
    val pageColor by session.pageColor.collectAsState()
    val stateScroll = rememberScrollState()
    val content: @Composable BoxScope.() -> Unit = {
        if (opened) {
            key(generation) {
                // Painting a web view redraws it, so it is painted only when the theme's surface changes, never per layout.
                val painted = remember { PaintedSurface() }
                val ground = rememberPageGround(session, surface)
                AndroidView(
                    factory = { viewContext -> session.attach(viewContext) ?: View(viewContext) },
                    update = { view ->
                        if (painted.color != ground) {
                            view.paint(ground)
                            painted.color = ground
                        }
                        // Until the page is revealed, accessibility services skip it like the eye does.
                        view.importantForAccessibility =
                            if (status == CampaignPageStatus.READY) View.IMPORTANT_FOR_ACCESSIBILITY_AUTO else View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .onGloballyPositioned { coordinates ->
                            val bounds = coordinates.boundsInWindow()
                            val placed = with(density) {
                                BoxloreLayoutBounds(bounds.left.toDp().value, bounds.top.toDp().value, bounds.right.toDp().value, bounds.bottom.toDp().value)
                            }
                            pageBounds.place(placed, atRest = resumed)
                        }
                        .testTag(CAMPAIGN_PAGE_TAG),
                )
                CampaignPageAsLeft(session, showing, atRest = resumed)
            }
            LaunchedEffect(session) { session.start(currentOnline()) }
        }
        // The plain overload: inside a scoped content lambda, a scoped one could be picked otherwise.
        androidx.compose.animation.AnimatedVisibility(visible = status == CampaignPageStatus.LOADING, enter = EnterTransition.None, exit = fadeOut()) {
            // A plain page's grabber and swipe close it; its placeholder needs neither title nor Close.
            CampaignPagePlaceholder(title = session.campaign.pageTitle.takeUnless { plain }, onClose = onClose.takeUnless { plain })
        }
        if (status != CampaignPageStatus.LOADING && status != CampaignPageStatus.READY) {
            CampaignPageState(
                status = status,
                onRetry = { session.retry(context, currentOnline()) },
                onClose = onClose,
                bottomPadding = if (plain) 0f else environment.insets.bottom,
                showCloseIcon = !plain,
                scroll = stateScroll,
            )
        }
    }
    if (plain) {
        CampaignPageFrame(
            color = plainFrameColor(status, pageColor, surface),
            canScrollUp = { plainCanScrollUp(status, session.canScrollUp, stateScroll.canScrollBackward) },
            onClose = onClose,
            modifier = modifier,
            isCovered = isCovered,
            content = content,
        )
    } else {
        Box(modifier.fillMaxSize().background(surface), content = content)
    }
}

/** What can still scroll up under a swipe: the shown page, nothing while it loads, or a native state's column. */
private fun plainCanScrollUp(status: CampaignPageStatus, page: Boolean, state: Boolean): Boolean =
    when (status) {
        CampaignPageStatus.READY -> page
        CampaignPageStatus.LOADING -> false
        else -> state
    }

/** A shown plain page's own colour; boxlore's [surface] while it loads, shows a native state, or names no colour. */
internal fun plainFrameColor(status: CampaignPageStatus, pageColor: Int?, surface: Color): Color =
    if (status == CampaignPageStatus.READY && pageColor != null) Color(pageColor) else surface

/**
 * Where the page is while it rests. A slide moves it on every frame, and following that would rebuild
 * the page's environment each time.
 */
private class RestingBounds {
    private var latest: BoxloreLayoutBounds? = null
    var value by mutableStateOf<BoxloreLayoutBounds?>(null)
        private set

    fun place(bounds: BoxloreLayoutBounds, atRest: Boolean) {
        latest = bounds
        if (atRest) settle()
    }

    fun settle() {
        latest?.let { value = it }
    }
}

/** What shows until the page's view draws: boxlore's [surface] while it first loads, the page's own colour when it comes back. */
@Composable
private fun rememberPageGround(session: CampaignPageSession, surface: Color): Color {
    val status = remember { session.state.value }
    return remember(surface) { plainFrameColor(status, session.pageColor.value, surface) }
}

/** The surface last painted onto the page's view. */
private class PaintedSurface(var color: Color? = null)

/** The page and its web view take the page surface, so even an empty frame matches. */
private fun View.paint(color: Color) {
    setBackgroundColor(color.toArgb())
    (this as? ViewGroup)?.let { group -> (0 until group.childCount).forEach { group.getChildAt(it).setBackgroundColor(color.toArgb()) } }
}

/** What the page may know about boxlore's look right now, measured for the page's own [page] bounds. */
@Composable
internal fun rememberCampaignEnvironment(page: BoxloreLayoutBounds?): CampaignEnvironment {
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val layout = LocalBoxloreWindowLayout.current
    val container = LocalWindowInfo.current.containerSize
    val window = if (layout.isSpecified) layout else with(density) { BoxloreWindowLayout(container.width.toDp().value, container.height.toDp().value) }
    val bounds = page ?: BoxloreLayoutBounds(0f, 0f, window.widthDp, window.heightDp)
    val safe = WindowInsets.safeDrawing
    val safeLeft = with(density) { safe.getLeft(this, direction).toDp().value }
    val safeRight = with(density) { safe.getRight(this, direction).toDp().value }
    val safeBottom = with(density) { safe.getBottom(this).toDp().value }
    val insets =
        CampaignInsets(
            top = (boxlorePaneTopInset().value - bounds.top).coerceAtLeast(0f),
            right = (safeRight - (window.widthDp - bounds.right)).coerceAtLeast(0f),
            // The page has the whole window: only the system's gesture or navigation bar is below it.
            bottom = (safeBottom - (window.heightDp - bounds.bottom)).coerceAtLeast(0f),
            left = (safeLeft - bounds.left).coerceAtLeast(0f),
        )
    val dark = LocalEffectiveDarkTheme.current
    val style = LocalSurfaceStyle.current
    val context = LocalContext.current
    // Read again on every resume: the listener may have turned animations off while away.
    val resumed = LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState().value.isAtLeast(Lifecycle.State.RESUMED)
    val reducedMotion = remember(context, resumed) { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    return CampaignEnvironment(
        versionName = BuildConfig.VERSION_NAME,
        dark = dark,
        pure = (style == SurfaceStyles.AMOLED && dark) || (style == SurfaceStyles.PURE_WHITE && !dark),
        colors = campaignColorRoles(MaterialTheme.colorScheme),
        roundness = LocalFontRoundness.current,
        fontScale = configuration.fontScale,
        languageTag = configuration.locales[0].toLanguageTag(),
        rtl = direction == LayoutDirection.Rtl,
        insets = insets,
        window = window,
        page = page,
        reducedMotion = reducedMotion,
    )
}

/** Every Material role by the site's token name (`on-surface-variant`), as `#RRGGBB`. */
internal fun campaignColorRoles(scheme: ColorScheme): Map<String, String> =
    linkedMapOf(
        "primary" to scheme.primary,
        "on-primary" to scheme.onPrimary,
        "primary-container" to scheme.primaryContainer,
        "on-primary-container" to scheme.onPrimaryContainer,
        "inverse-primary" to scheme.inversePrimary,
        "secondary" to scheme.secondary,
        "on-secondary" to scheme.onSecondary,
        "secondary-container" to scheme.secondaryContainer,
        "on-secondary-container" to scheme.onSecondaryContainer,
        "tertiary" to scheme.tertiary,
        "on-tertiary" to scheme.onTertiary,
        "tertiary-container" to scheme.tertiaryContainer,
        "on-tertiary-container" to scheme.onTertiaryContainer,
        "error" to scheme.error,
        "on-error" to scheme.onError,
        "error-container" to scheme.errorContainer,
        "on-error-container" to scheme.onErrorContainer,
        "background" to scheme.background,
        "on-background" to scheme.onBackground,
        "surface" to scheme.surface,
        "on-surface" to scheme.onSurface,
        "surface-variant" to scheme.surfaceVariant,
        "on-surface-variant" to scheme.onSurfaceVariant,
        "surface-tint" to scheme.surfaceTint,
        "inverse-surface" to scheme.inverseSurface,
        "inverse-on-surface" to scheme.inverseOnSurface,
        "outline" to scheme.outline,
        "outline-variant" to scheme.outlineVariant,
        "scrim" to scheme.scrim,
        "surface-dim" to scheme.surfaceDim,
        "surface-bright" to scheme.surfaceBright,
        "surface-container-lowest" to scheme.surfaceContainerLowest,
        "surface-container-low" to scheme.surfaceContainerLow,
        "surface-container" to scheme.surfaceContainer,
        "surface-container-high" to scheme.surfaceContainerHigh,
        "surface-container-highest" to scheme.surfaceContainerHighest,
        "primary-fixed" to scheme.primaryFixed,
        "primary-fixed-dim" to scheme.primaryFixedDim,
        "on-primary-fixed" to scheme.onPrimaryFixed,
        "on-primary-fixed-variant" to scheme.onPrimaryFixedVariant,
        "secondary-fixed" to scheme.secondaryFixed,
        "secondary-fixed-dim" to scheme.secondaryFixedDim,
        "on-secondary-fixed" to scheme.onSecondaryFixed,
        "on-secondary-fixed-variant" to scheme.onSecondaryFixedVariant,
        "tertiary-fixed" to scheme.tertiaryFixed,
        "tertiary-fixed-dim" to scheme.tertiaryFixedDim,
        "on-tertiary-fixed" to scheme.onTertiaryFixed,
        "on-tertiary-fixed-variant" to scheme.onTertiaryFixedVariant,
    ).mapValues { (_, color) -> "#%06X".format(Locale.ROOT, color.toArgb() and RGB_MASK) }

private const val RGB_MASK = 0xFFFFFF

internal const val CAMPAIGN_PAGE_TAG = "campaign_page"
