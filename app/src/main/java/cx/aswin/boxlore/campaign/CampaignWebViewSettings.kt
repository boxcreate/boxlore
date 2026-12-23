package cx.aswin.boxlore.campaign

import android.annotation.SuppressLint
import android.content.Context
import android.view.View
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import kotlin.math.roundToInt

/**
 * The campaign web view's settings, stricter than the Turnstile page's: JavaScript only (no DOM
 * storage, file or content access, new windows, geolocation, zoom, mixed content or third-party
 * cookies), images blocked until the page is opened, no long-press callouts or overscroll, and no
 * algorithmic darkening.
 */
internal object CampaignWebViewSettings {
    // Campaign pages are boxlore's own, on boxlore.in only; the optional feature is checked through supports().
    @SuppressLint("SetJavaScriptEnabled", "RequiresFeature")
    fun apply(webView: WebView, context: Context) {
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = false
            allowFileAccess = false
            allowContentAccess = false
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            safeBrowsingEnabled = true
            setGeolocationEnabled(false)
            mediaPlaybackRequiresUserGesture = true
            setSupportZoom(false)
            builtInZoomControls = false
            displayZoomControls = false
            blockNetworkImage = true
            // The page slides on and off screen: the part outside the window stays drawn, so none of it arrives blank.
            offscreenPreRaster = true
            textZoom = textZoomFor(context)
        }
        @Suppress("DEPRECATION") // Off by default since API 30; set anyway so it never depends on the default.
        webView.settings.allowFileAccessFromFileURLs = false
        @Suppress("DEPRECATION")
        webView.settings.allowUniversalAccessFromFileURLs = false
        webView.overScrollMode = View.OVER_SCROLL_NEVER
        // The listener consumes any long press; set before isLongClickable, which setting it turns back on.
        webView.setOnLongClickListener { true }
        webView.isLongClickable = false
        webView.isHapticFeedbackEnabled = false
        // This web view only; the process-wide setting belongs to the Turnstile page.
        android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(webView, false)
        // The page draws its own dark theme. A web view can claim a feature its build then refuses.
        if (supports(WebViewFeature.ALGORITHMIC_DARKENING)) {
            runCatching { WebSettingsCompat.setAlgorithmicDarkeningAllowed(webView.settings, false) }
        }
    }

    /** The app's text size as the page's text zoom, so the page never scales text again. */
    fun textZoomFor(context: Context): Int = (context.resources.configuration.fontScale * PERCENT).roundToInt()

    /** A web view without the support library's glue (tests, a broken install) supports nothing extra. */
    fun supports(feature: String): Boolean = runCatching { WebViewFeature.isFeatureSupported(feature) }.getOrDefault(false)

    private const val PERCENT = 100f
}
