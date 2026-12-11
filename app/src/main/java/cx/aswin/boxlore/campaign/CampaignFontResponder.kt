package cx.aswin.boxlore.campaign

import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import java.io.InputStream

/**
 * Answers a campaign page's subresource requests that must not reach the network:
 * - exactly `GET` [FONT_URL] gets boxlore's own Google Sans Flex from the APK, so the page's first
 *   paint uses the app's font (with its roundness axis) and no font request leaves the phone. The
 *   address and the bytes are both fixed; the page can't name another file;
 * - anything that is not https is refused with an empty answer, and so is a main-frame request that
 *   isn't a GET: a form posted elsewhere would skip the navigation rules, which only see GETs.
 * Everything else (null) goes to the network as usual.
 */
internal class CampaignFontResponder(private val openFont: () -> InputStream) {
    fun respond(method: String?, url: String, isMainFrame: Boolean = false): WebResourceResponse? {
        if (isMainFrame && method != "GET") return refused()
        if (method == "GET" && url == FONT_URL) {
            val font = runCatching(openFont).getOrNull() ?: return refused()
            return WebResourceResponse(FONT_TYPE, null, font)
        }
        return if (url.startsWith("https://")) null else refused()
    }

    private fun refused(): WebResourceResponse =
        WebResourceResponse("text/plain", null, REFUSED_STATUS, "Forbidden", emptyMap(), ByteArrayInputStream(ByteArray(0)))

    companion object {
        /** The font address campaign pages ask for; the web template links exactly this. */
        const val FONT_URL = "https://boxlore.in/fonts/GoogleSansFlex-latin.woff2"
        const val FONT_TYPE = "font/ttf"
        private const val REFUSED_STATUS = 403
    }
}
