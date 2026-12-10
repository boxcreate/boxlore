package cx.aswin.boxlore.core.catalog.campaign

import java.net.URI

/**
 * The address rules for campaign pages and files. Every address is `https`, on an allowed host, with
 * no port, user info, query or fragment, at most [MAX_URL_LENGTH] characters, and a path made of plain
 * segments (letters, digits, `.`, `_`, `-`; never `.` or `..`) under `/c/<id>/`.
 */
object CampaignUrlRules {
    /** The page host; the web view (a later build) allows only this one. */
    const val PAGE_HOST = "boxlore.in"

    /** Hosts files may download from. Shipped in the APK, so a payload can never widen it. */
    val ASSET_HOSTS: Set<String> = setOf(PAGE_HOST, "assets.boxlore.in")

    const val MAX_URL_LENGTH = 512

    private val SEGMENT = Regex("^[A-Za-z0-9._-]+$")

    /** Whether [url] is exactly the page of campaign [id]: `https://boxlore.in/c/<id>/`. */
    fun isPageUrl(url: String, id: String): Boolean {
        val segments = segments(url, setOf(PAGE_HOST)) ?: return false
        return segments == listOf("c", id, "")
    }

    /** Whether [url] names a file of campaign [id] on one of [hosts]: `/c/<id>/<file path>`. */
    fun isAssetUrl(url: String, id: String, hosts: Set<String> = ASSET_HOSTS): Boolean {
        val segments = segments(url, hosts) ?: return false
        if (segments.size < 3 || segments[0] != "c" || segments[1] != id) return false
        val file = segments.drop(2)
        return file.all { it.isNotEmpty() && it != "." && it != ".." && SEGMENT.matches(it) }
    }

    /** The path's segments after the leading `/` when [url] passes the shared rules, else null. */
    private fun segments(url: String, hosts: Set<String>): List<String>? {
        if (url.length > MAX_URL_LENGTH || url.any { it.isWhitespace() || it == '\\' || it == '%' }) return null
        val uri = runCatching { URI(url) }.getOrNull() ?: return null
        val shapeOk =
            uri.scheme == "https" &&
                uri.rawUserInfo == null &&
                uri.port == -1 &&
                uri.rawQuery == null &&
                uri.rawFragment == null &&
                uri.host in hosts &&
                url.startsWith("https://${uri.host}/")
        val path = uri.rawPath
        if (!shapeOk || path == null || !path.startsWith("/")) return null
        val segments = path.substring(1).split('/')
        val plain = segments.dropLast(1).all { it.isNotEmpty() && it != "." && it != ".." && SEGMENT.matches(it) }
        return segments.takeIf { plain }
    }
}
