package cx.aswin.boxlore.campaign

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.MutableContextWrapper
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import android.webkit.GeolocationPermissions
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.graphics.createBitmap
import androidx.webkit.ScriptHandler
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import cx.aswin.boxlore.BuildConfig
import java.io.InputStream
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive

/**
 * Builds the real campaign page: a locked-down [CampaignWebView] ([CampaignWebViewSettings]) inside a
 * [CampaignActivationContainer]. A bridged page (under `/c/<id>/`) also gets the bridge as a web
 * message listener that only `https://boxlore.in` can post to (never `addJavascriptInterface`), and
 * the bundled shell (`assets/campaign/shell.js`) registered as a document-start script for that
 * origin, again before every load with the current environment. That needs
 * [WebViewFeature.WEB_MESSAGE_LISTENER] and [WebViewFeature.DOCUMENT_START_SCRIPT]; without them it
 * throws and the page shows its error state. A plain page gets neither.
 */
@SuppressLint("RequiresFeature") // create() checks both features before anything uses them.
internal object CampaignWebViewPage : CampaignPageFactory {
    private const val SHELL_ASSET = "campaign/shell.js"

    override fun create(context: Context, listener: CampaignPageListener, bridged: Boolean): CampaignPage {
        if (bridged) {
            check(CampaignWebViewSettings.supports(WebViewFeature.WEB_MESSAGE_LISTENER)) { "web message listener" }
            check(CampaignWebViewSettings.supports(WebViewFeature.DOCUMENT_START_SCRIPT)) { "document start script" }
        }
        val wrapper = MutableContextWrapper(context)
        val webView = CampaignWebView(wrapper, listener::onActivation)
        CampaignWebViewSettings.apply(webView, context)
        if (BuildConfig.DEBUG) WebView.setWebContentsDebuggingEnabled(true)
        // The client outlives this Activity's context: capture the application context, not the Activity.
        val appContext = context.applicationContext
        val fonts = CampaignFontResponder { openAppFont(appContext) }
        webView.webViewClient = CampaignWebViewClient(listener, fonts)
        webView.webChromeClient = CampaignChromeClient
        if (bridged) {
            WebViewCompat.addWebMessageListener(webView, CampaignBridgeProtocol.BRIDGE_NAME, setOf(CampaignBridgeProtocol.ORIGIN)) { _, message, origin, isMainFrame, reply ->
                // Only text messages: reading data from a binary one throws, and the bridge speaks JSON text.
                if (message.type != WebMessageCompat.TYPE_STRING) return@addWebMessageListener
                listener.onMessage(message.data, origin.toString(), isMainFrame) { reply.postMessage(it) }
            }
        }
        val container = CampaignActivationContainer(wrapper, listener::onActivation)
        container.addView(webView, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val shell = if (bridged) context.applicationContext.assets.open(SHELL_ASSET).bufferedReader().use { it.readText() } else null
        return WebViewCampaignPage(container, webView, wrapper, shell)
    }

    private class CampaignWebViewClient(private val listener: CampaignPageListener, private val fonts: CampaignFontResponder) : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
            listener.shouldCancelNavigation(request.url.toString(), request.isForMainFrame)

        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
            fonts.respond(request.method, request.url.toString(), request.isForMainFrame)

        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) = listener.onMainFrameStarted()

        override fun onPageFinished(view: WebView, url: String?) = listener.onMainFrameFinished()

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (request.isForMainFrame) listener.onMainFrameFailed(failureFor(error.errorCode, view.settings.cacheMode))
        }

        override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, errorResponse: WebResourceResponse) {
            if (request.isForMainFrame) listener.onMainFrameFailed(CampaignFailure.HTTP_ERROR)
        }

        /** The renderer crashed or was killed: the page shows its error state and the app keeps running. */
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            listener.onMainFrameFailed(CampaignFailure.RENDERER_GONE)
            return true
        }
    }

    /** No dialogs, permissions, location, file pickers or new windows. */
    private object CampaignChromeClient : WebChromeClient() {
        override fun onJsAlert(view: WebView, url: String?, message: String?, result: JsResult): Boolean = true.also { result.cancel() }

        override fun onJsConfirm(view: WebView, url: String?, message: String?, result: JsResult): Boolean = true.also { result.cancel() }

        override fun onJsPrompt(view: WebView, url: String?, message: String?, defaultValue: String?, result: JsPromptResult): Boolean =
            true.also { result.cancel() }

        override fun onPermissionRequest(request: PermissionRequest) = request.deny()

        override fun onGeolocationPermissionsShowPrompt(origin: String?, callback: GeolocationPermissions.Callback) = callback.invoke(origin, false, false)
    }
}

/** boxlore's Google Sans Flex, as stored in the APK; a font resource is a plain file, read like a raw one. */
@SuppressLint("ResourceType")
private fun openAppFont(context: Context): InputStream =
    context.resources.openRawResource(cx.aswin.boxlore.core.designsystem.R.font.google_sans_flex_variable)

/** Reads the address the document names as its own: `og:url`, else `<link rel="canonical">`. */
private const val DECLARED_URL_SCRIPT =
    "(function(){var m=document.querySelector('meta[property=\"og:url\"]');" +
        "var l=document.querySelector('link[rel=\"canonical\"]');" +
        "return (m&&m.getAttribute('content'))||(l&&l.href)||null;})()"

/**
 * Reads the document's own colour candidates, in order: the computed background of body, then of
 * html (what actually meets the strips, at every window size), then the `theme-color` meta whose
 * media matches, for a page that paints neither.
 */
private const val PAGE_COLOR_SCRIPT =
    "(function(){var t=null,m=document.querySelectorAll('meta[name=\"theme-color\"]');" +
        "for(var i=0;i<m.length&&t===null;i++){var q=m[i].getAttribute('media');" +
        "if(!q||window.matchMedia(q).matches)t=m[i].getAttribute('content');}" +
        "function bg(e){return e?getComputedStyle(e).backgroundColor:null;}" +
        // A named or other CSS colour is turned into rgb() by the browser itself; inline !important keeps page styles off it.
        "function norm(c){if(!c)return null;var d=document.createElement('i');d.style.setProperty('color',c,'important');" +
        "if(!d.style.color)return null;" +
        "(document.body||document.documentElement).appendChild(d);var r=getComputedStyle(d).color;d.remove();return r;}" +
        "return [bg(document.body),bg(document.documentElement),norm(t)];})()"

/** The page's colour from an `evaluateJavascript` [result] (a JSON array): the first candidate that is an opaque colour. */
internal fun pageColorFrom(result: String?): Int? {
    val candidates = runCatching { Json.parseToJsonElement(result.orEmpty()) as? JsonArray }.getOrNull() ?: return null
    return candidates.firstNotNullOfOrNull { value -> (value as? JsonPrimitive)?.takeIf { it.isString }?.content?.let(::cssColor) }
}

/**
 * Opaque ARGB for a CSS `#rgb`, `#rgba`, `#rrggbb`, `#rrggbbaa`, `rgb()` or `rgba()` value (commas or
 * spaces, alpha as a number or a percentage); null when it is transparent or anything else.
 */
internal fun cssColor(css: String): Int? {
    val value = css.trim().lowercase(Locale.ROOT)
    val rgba =
        when {
            value.startsWith("#") -> hexColor(value.substring(1))
            value.startsWith("rgb") -> functionalColor(value)
            else -> null
        }
    return rgba?.takeIf { it.alpha > 0f }?.let { OPAQUE or (it.red shl 16) or (it.green shl 8) or it.blue }
}

private class CssRgba(val red: Int, val green: Int, val blue: Int, val alpha: Float)

private fun hexColor(hex: String): CssRgba? {
    if (hex.any { Character.digit(it, 16) < 0 }) return null
    val full =
        when (hex.length) {
            3, 4 -> hex.map { "$it$it" }.joinToString("")
            6, 8 -> hex
            else -> return null
        }
    val bytes = full.chunked(2).map { it.toInt(16) }
    return CssRgba(bytes[0], bytes[1], bytes[2], bytes.getOrNull(3)?.let { it / 255f } ?: 1f)
}

private val FUNCTIONAL_COLOR = Regex("^rgba?\\((.*)\\)$")

private fun functionalColor(value: String): CssRgba? {
    val parts = FUNCTIONAL_COLOR.matchEntire(value)?.groupValues?.get(1)?.split(',', '/', ' ')?.filter { it.isNotBlank() } ?: return null
    if (parts.size !in 3..4) return null
    val channels = parts.take(3).map { cssNumber(it, percentOf = 255f)?.roundToInt()?.coerceIn(0, 255) ?: return null }
    val alpha = if (parts.size == 4) cssNumber(parts[3], percentOf = 1f)?.coerceIn(0f, 1f) ?: return null else 1f
    return CssRgba(channels[0], channels[1], channels[2], alpha)
}

/** A CSS number, or a percentage of [percentOf]; null when it isn't a finite number. */
private fun cssNumber(text: String, percentOf: Float): Float? {
    val number = if (text.endsWith("%")) text.dropLast(1).toFloatOrNull()?.let { it / 100f * percentOf } else text.toFloatOrNull()
    return number?.takeIf { it.isFinite() }
}

private const val OPAQUE = 0xFF shl 24

/** The address in an `evaluateJavascript` [result] (a JSON value); null for anything but a string. */
internal fun declaredUrlFrom(result: String?): String? =
    runCatching { (Json.parseToJsonElement(result.orEmpty()) as? JsonPrimitive)?.takeIf { it.isString }?.content }.getOrNull()

/** The document-start script: the environment as a JSON literal, then the shell that reads it. */
internal fun shellScript(environment: String, shell: String): String = "window.__boxloreCampaignEnvironment=$environment;\n$shell"

/** A cache-only load that misses is offline; so are lookups and connections that fail. */
internal fun failureFor(errorCode: Int, cacheMode: Int): CampaignFailure =
    when {
        cacheMode == WebSettings.LOAD_CACHE_ONLY -> CampaignFailure.OFFLINE
        errorCode == WebViewClient.ERROR_TIMEOUT -> CampaignFailure.TIMEOUT
        errorCode == WebViewClient.ERROR_HOST_LOOKUP || errorCode == WebViewClient.ERROR_CONNECT -> CampaignFailure.OFFLINE
        else -> CampaignFailure.HTTP_ERROR
    }

/**
 * The real page: [webView] inside its activation [view], moved between Activities through [wrapper].
 * [shell] is the bridged page's document-start script; a plain page has none.
 */
@SuppressLint("RequiresFeature") // Built only by CampaignWebViewPage.create(), after its feature checks.
internal class WebViewCampaignPage(
    override val view: View,
    private val webView: WebView,
    private val wrapper: MutableContextWrapper,
    private val shell: String?,
) : CampaignPage {
    private var script: ScriptHandler? = null

    override fun load(url: String, environment: String, cacheOnly: Boolean) {
        script?.remove()
        script = shell?.let { WebViewCompat.addDocumentStartJavaScript(webView, shellScript(environment, it), setOf(CampaignBridgeProtocol.ORIGIN)) }
        webView.settings.cacheMode = if (cacheOnly) WebSettings.LOAD_CACHE_ONLY else WebSettings.LOAD_DEFAULT
        webView.stopLoading()
        // No extra headers: the page never gets a session, a token or an id.
        webView.loadUrl(url)
    }

    override fun currentUrl(): String? = webView.url

    override fun readDeclaredUrl(onResult: (String?) -> Unit) {
        webView.evaluateJavascript(DECLARED_URL_SCRIPT) { onResult(declaredUrlFrom(it)) }
    }

    override fun readPageColor(onResult: (Int?) -> Unit) {
        webView.evaluateJavascript(PAGE_COLOR_SCRIPT) { onResult(pageColorFrom(it)) }
    }

    override fun canScrollUp(): Boolean = webView.canScrollVertically(-1)

    /** Copies the page's part of the window, as last shown; a web view draws itself into a bitmap only slowly. */
    override fun takePicture(onResult: (Bitmap?) -> Unit) {
        val window = generateSequence(wrapper.baseContext) { (it as? ContextWrapper)?.baseContext }.filterIsInstance<Activity>().firstOrNull()?.window
        val onScreen = view.isAttachedToWindow && view.width > 0 && view.height > 0
        if (window == null || !onScreen) return onResult(null)
        val corner = IntArray(2).also(view::getLocationInWindow)
        val area = Rect(corner[0], corner[1], corner[0] + view.width, corner[1] + view.height)
        // No room for the picture, or a window that isn't drawn right now, must not stop the page from opening the other screen.
        runCatching {
            val picture = createBitmap(view.width, view.height)
            PixelCopy.request(window, area, picture, { result -> onResult(picture.takeIf { result == PixelCopy.SUCCESS }) }, Handler(Looper.getMainLooper()))
        }.onFailure { onResult(null) }
    }

    override fun whenReadyToDraw(onReady: () -> Unit) =
        webView.postVisualStateCallback(
            0L,
            object : WebView.VisualStateCallback() {
                override fun onComplete(requestId: Long) = onReady()
            },
        )

    override fun allowImages() {
        webView.settings.blockNetworkImage = false
    }

    override fun rebind(context: Context) {
        wrapper.baseContext = context
        webView.settings.textZoom = CampaignWebViewSettings.textZoomFor(context)
    }

    override fun destroy() {
        script?.remove()
        script = null
        (view.parent as? ViewGroup)?.removeView(view)
        webView.stopLoading()
        webView.destroy()
    }
}
