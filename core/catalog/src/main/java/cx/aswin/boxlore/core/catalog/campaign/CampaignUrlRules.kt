package cx.aswin.boxlore.core.catalog.campaign

import java.net.URI

/**
 * The address rules for campaign pages and files. Every address is `https`, on an allowed host, with
 * no port, user info, query or fragment, at most [MAX_URL_LENGTH] characters, and a path made of plain
 * segments (letters, digits, `.`, `_`, `-`; never `.` or `..`). A page may be any such path on
 * [PAGE_HOST]; a file must sit under `/c/<id>/`.
 */
object CampaignUrlRules {
    /** The page host; the web view (a later build) allows only this one. */
    const val PAGE_HOST = "boxlore.in"

    /** Hosts files may download from. Shipped in the APK, so a payload can never widen it. */
    val ASSET_HOSTS: Set<String> = setOf(PAGE_HOST, "assets.boxlore.in")

    const val MAX_URL_LENGTH = 512

    private val SEGMENT = Regex("^[A-Za-z0-9._-]+$")

    /** Escapes and backslashes could hide a path the rules would refuse. */
    private val FORBIDDEN_CHARS = setOf('\\', '%')

    /** Whether [url] may be a campaign page: any plain path on `https://boxlore.in`, such as `/c/<id>/` or `/yearinreview/`. */
    fun isPageUrl(url: String): Boolean {
        val last = segments(url, setOf(PAGE_HOST))?.last() ?: return false
        return last.isEmpty() || isPlainSegment(last)
    }

    /**
     * Whether [url] may open in the phone's browser: `https`, a host, no user info, and no whitespace,
     * control characters or backslashes, within [MAX_URL_LENGTH]. A port, query, fragment or escapes
     * are fine: the browser loads it, never boxlore's page frame.
     */
    fun isBrowserUrl(url: String): Boolean {
        val forbidden = url.any { it.isWhitespace() || it.isISOControl() || it == '\\' }
        if (url.length > MAX_URL_LENGTH || forbidden) return false
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        return uri.scheme == "https" && !uri.host.isNullOrEmpty() && uri.rawUserInfo == null
    }

    /** Whether [url] names a file of campaign [id] on one of [hosts]: `/c/<id>/<file path>`. */
    fun isAssetUrl(url: String, id: String, hosts: Set<String> = ASSET_HOSTS): Boolean {
        val segments = segments(url, hosts) ?: return false
        if (segments.size < 3 || segments[0] != "c" || segments[1] != id) return false
        return segments.drop(2).all(::isPlainSegment)
    }

    /** The path's segments after the leading `/` when [url] passes the shared rules, else null. */
    private fun segments(url: String, hosts: Set<String>): List<String>? {
        val forbidden = url.any { it.isWhitespace() || it in FORBIDDEN_CHARS }
        if (url.length > MAX_URL_LENGTH || forbidden) return null
        val uri = runCatching { URI(url) }.getOrNull() ?: return null
        val path = uri.rawPath?.takeIf { hasAllowedShape(uri, url, hosts) && it.startsWith("/") } ?: return null
        val segments = path.substring(1).split('/')
        return segments.takeIf { all -> all.dropLast(1).all(::isPlainSegment) }
    }

    /** `https`, an allowed host, and no user info, port, query or fragment. */
    private fun hasAllowedShape(uri: URI, url: String, hosts: Set<String>): Boolean {
        val bare = (uri.rawUserInfo == null && uri.port == -1) && (uri.rawQuery == null && uri.rawFragment == null)
        val allowedHost = uri.host in hosts && url.startsWith("https://${uri.host}/")
        return uri.scheme == "https" && allowedHost && bare
    }

    /** Letters, digits, `.`, `_` and `-` (never empty), and never `.` or `..`. */
    private fun isPlainSegment(segment: String): Boolean = segment != "." && segment != ".." && SEGMENT.matches(segment)
}
