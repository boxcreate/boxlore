package cx.aswin.boxlore.campaign

import android.app.Application
import android.content.MutableContextWrapper
import android.content.res.Configuration
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.test.core.app.ApplicationProvider
import java.io.ByteArrayInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The campaign web view's settings and its native helpers. Robolectric's web view records settings
 * but runs no Chromium: the `X-Requested-With` allowlist and algorithmic darkening are only set where
 * the installed web view supports them, which Robolectric's doesn't, and font rendering and the
 * TalkBack activation path need a real phone.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class CampaignWebViewSettingsTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()

    private fun webView(): WebView = WebView(context).also { CampaignWebViewSettings.apply(it, context) }

    @Test
    fun `JavaScript only - no storage, files, content, windows, zoom, mixed content or location`() {
        val settings = webView().settings
        assertTrue(settings.javaScriptEnabled)
        assertFalse(settings.domStorageEnabled)
        assertFalse(settings.allowFileAccess)
        assertFalse(settings.allowContentAccess)
        assertFalse(settings.javaScriptCanOpenWindowsAutomatically)
        assertFalse(settings.supportMultipleWindows())
        assertEquals(WebSettings.MIXED_CONTENT_NEVER_ALLOW, settings.mixedContentMode)
        assertFalse(settings.supportZoom())
        assertFalse(settings.builtInZoomControls)
        assertTrue(settings.mediaPlaybackRequiresUserGesture)
        assertEquals(100, settings.textZoom)
    }

    @Test
    fun `no overscroll, long-press or haptics, and third-party cookies off without touching the process-wide cookie setting`() {
        // The Turnstile page turns cookies on for the whole process; this page must leave that alone.
        CookieManager.getInstance().setAcceptCookie(true)
        val view = webView()
        assertEquals(View.OVER_SCROLL_NEVER, view.overScrollMode)
        assertFalse(view.isLongClickable)
        assertFalse(view.isHapticFeedbackEnabled)
        // Robolectric keeps one third-party flag for every web view; a real one keeps it per web view.
        assertFalse(CookieManager.getInstance().acceptThirdPartyCookies(view))
        assertTrue(CookieManager.getInstance().acceptCookie())
    }

    @Test
    fun `images stay blocked while preloaded and load once the page is opened, text follows the app's size`() {
        val wrapper = MutableContextWrapper(context)
        val view = WebView(wrapper).also { CampaignWebViewSettings.apply(it, context) }
        val page = WebViewCampaignPage(view, view, wrapper, shell = "")
        assertTrue(view.settings.blockNetworkImage)

        page.allowImages()
        val larger = context.createConfigurationContext(Configuration(context.resources.configuration).apply { fontScale = 1.3f })
        page.rebind(larger)

        assertFalse(view.settings.blockNetworkImage)
        assertEquals(130, view.settings.textZoom)
        assertEquals(larger, wrapper.baseContext)
    }

    @Test
    fun `the font responder answers only the exact font address, and refuses anything not https`() {
        val responder = CampaignFontResponder { ByteArrayInputStream(byteArrayOf(1, 2, 3)) }

        val font = responder.respond("GET", CampaignFontResponder.FONT_URL)
        assertNotNull(font)
        assertEquals("font/ttf", font!!.mimeType)
        assertEquals(3, font.data.readBytes().size)

        assertNull(responder.respond("POST", CampaignFontResponder.FONT_URL))
        assertNull(responder.respond("GET", CampaignFontResponder.FONT_URL + "?v=2"))
        assertNull(responder.respond("GET", "https://boxlore.in/fonts/Other.woff2"))
        assertNull(responder.respond("GET", "https://boxlore.in/c/ipl-2027/art.webp"))
        assertEquals(403, responder.respond("GET", "http://boxlore.in/fonts/GoogleSansFlex-latin.woff2")?.statusCode)
        assertEquals(403, responder.respond("GET", "file:///android_asset/campaign/shell.js")?.statusCode)
    }

    @Test
    fun `a cache-only miss is offline, lookups, connections and timeouts say what failed`() {
        assertEquals(CampaignFailure.OFFLINE, failureFor(WebViewClient.ERROR_UNKNOWN, WebSettings.LOAD_CACHE_ONLY))
        assertEquals(CampaignFailure.OFFLINE, failureFor(WebViewClient.ERROR_HOST_LOOKUP, WebSettings.LOAD_DEFAULT))
        assertEquals(CampaignFailure.TIMEOUT, failureFor(WebViewClient.ERROR_TIMEOUT, WebSettings.LOAD_DEFAULT))
        assertEquals(CampaignFailure.HTTP_ERROR, failureFor(WebViewClient.ERROR_FAILED_SSL_HANDSHAKE, WebSettings.LOAD_DEFAULT))
    }

    @Test
    fun `the container counts taps, confirm keys and accessibility clicks, never drags or long presses`() {
        var activations = 0
        val container = CampaignActivationContainer(context) { activations++ }
        val child = View(context)
        container.addView(child)
        container.layout(0, 0, 500, 500)
        child.layout(0, 0, 500, 500)

        val down = SystemClock.uptimeMillis()
        tap(container, down, 100f, 100f, down + 50, 102f, 101f)
        assertEquals(1, activations)
        tap(container, down, 100f, 100f, down + 50, 300f, 100f)
        tap(container, down, 100f, 100f, down + 5_000, 100f, 100f)
        assertEquals(1, activations)

        container.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER))
        container.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_A))
        assertEquals(2, activations)

        container.onRequestSendAccessibilityEvent(child, AccessibilityEvent(AccessibilityEvent.TYPE_VIEW_CLICKED))
        container.onRequestSendAccessibilityEvent(child, AccessibilityEvent(AccessibilityEvent.TYPE_VIEW_FOCUSED))
        assertEquals(3, activations)
    }

    private fun tap(view: View, downAt: Long, x: Float, y: Float, upAt: Long, upX: Float, upY: Float) {
        view.dispatchTouchEvent(MotionEvent.obtain(downAt, downAt, MotionEvent.ACTION_DOWN, x, y, 0))
        view.dispatchTouchEvent(MotionEvent.obtain(downAt, upAt, MotionEvent.ACTION_UP, upX, upY, 0))
    }
}
