package cx.aswin.boxlore.core.catalog.servercards

import cx.aswin.boxlore.core.network.session.ApiErrorCodes
import kotlinx.coroutines.CancellationException
import okhttp3.ResponseBody
import retrofit2.Response

/**
 * `GET /v2/cards` and the phone's last good copy ([ServerCardsStore]). Callers read [lastGood] for
 * what to draw, whatever its age, and ask the network ([fetch]) only when [isDue]: the stored copy
 * holds until its `validUntil` with no request.
 *
 * - **Last good copy.** Only a document that parses replaces it. A failure, a refusal or a
 *   `degraded` answer (the server couldn't read its own store) keeps it, so offline and cold starts
 *   still show the cards.
 * - **Expiry from the server's clock.** `validUntil` is read against the response's `Date` and added
 *   to the device's receive time, so a phone clock that is off doesn't change how long a copy holds
 *   (at most [MAX_VALID_MS]). A device clock moved back before the receive time makes a request due.
 * - **304.** `If-None-Match` goes out only with a stored body. A 304 keeps it, held until the
 *   304's `X-Valid-Until`, or [DEFAULT_VALID_MS] without one; a 304 with no body to keep asks again
 *   without the validator.
 * - **Failures** (network, timeout, 5xx, 429, a body that won't parse, a 401 about the session
 *   itself) back off: no request for 5 minutes after the first, 30 after later ones, or longer for a
 *   429's `Retry-After`. **Refusals** (any other 4xx) hold for [REFUSAL_MS].
 */
internal class ServerCardsClient(
    private val store: ServerCardsStore,
    private val call: (etag: String?) -> Response<ResponseBody>,
) {
    /** The last good document, whatever its age; null before the first one. */
    fun lastGood(): ServerCardsDocument? = store.read()?.body?.let(ServerCardsParser::parse)

    /** Whether a request is due at [nowMs]: no copy, an expired one, and no backoff or refusal holding. */
    fun isDue(nowMs: Long): Boolean {
        val record = store.read() ?: return true
        if (nowMs < record.receivedAtMs) return true
        if (nowMs < record.notBeforeMs) return false
        return record.body == null || nowMs >= record.expiresAtMs
    }

    /** Asks the server and stores what comes back; returns the last good document afterwards. Cancellation propagates. */
    fun fetch(nowMs: Long): ServerCardsDocument? {
        val record = store.read()
        val etag = record?.etag?.takeIf { record.body != null }
        return request(record, etag, nowMs)
    }

    private fun request(record: ServerCardsRecord?, etag: String?, nowMs: Long): ServerCardsDocument? {
        val response =
            try {
                call(etag)
            } catch (error: CancellationException) {
                throw error
            } catch (@Suppress("TooGenericExceptionCaught") error: Exception) {
                return fail(record, nowMs, retryAfterMs = null)
            }
        val dateMs = response.headers().getDate("Date")?.time ?: nowMs
        val code = response.code()
        return when {
            code == HTTP_NOT_MODIFIED -> notModified(record, etag, response, dateMs, nowMs)
            response.isSuccessful -> answered(record, response, dateMs, nowMs)
            code == HTTP_TOO_MANY || code >= HTTP_SERVER_ERROR || isSessionProblem(response) -> fail(record, nowMs, retryAfterMs(response, dateMs))
            else -> {
                store.write((record ?: ServerCardsRecord()).copy(receivedAtMs = nowMs, notBeforeMs = nowMs + REFUSAL_MS))
                record?.body?.let(ServerCardsParser::parse)
            }
        }
    }

    private fun notModified(record: ServerCardsRecord?, etag: String?, response: Response<ResponseBody>, dateMs: Long, nowMs: Long): ServerCardsDocument? {
        val kept = record?.body?.takeIf { etag != null }?.let(ServerCardsParser::parse)
        if (record == null || kept == null) {
            // Nothing to keep (the file went or won't parse): ask once more for the whole document.
            return if (etag == null) fail(record, nowMs, retryAfterMs = null) else request(record, null, nowMs)
        }
        val headers = response.headers()
        val expiresAt = expiresAt(nowMs, dateMs, headers[HEADER_VALID_UNTIL])
        store.write(record.copy(etag = headers["ETag"] ?: record.etag, receivedAtMs = nowMs, expiresAtMs = expiresAt, failures = 0, notBeforeMs = 0L))
        return kept
    }

    private fun answered(record: ServerCardsRecord?, response: Response<ResponseBody>, dateMs: Long, nowMs: Long): ServerCardsDocument? {
        val body = runCatching { response.body()?.use { it.string() } }.getOrNull()?.takeIf { it.length <= MAX_BODY_CHARS }
        val document = body?.let(ServerCardsParser::parse) ?: return fail(record, nowMs, retryAfterMs = null)
        val expiresAt = expiresAt(nowMs, dateMs, document.validUntilMs)
        if (document.degraded) {
            // The server couldn't read its cards: keep the last good copy and ask again when it says.
            store.write((record ?: ServerCardsRecord()).copy(receivedAtMs = nowMs, notBeforeMs = expiresAt))
            return record?.body?.let(ServerCardsParser::parse)
        }
        store.write(ServerCardsRecord(etag = response.headers()["ETag"], body = body, receivedAtMs = nowMs, expiresAtMs = expiresAt))
        return document
    }

    private fun fail(record: ServerCardsRecord?, nowMs: Long, retryAfterMs: Long?): ServerCardsDocument? {
        val base = record ?: ServerCardsRecord()
        val failures = base.failures + 1
        val wait = maxOf(if (failures == 1) FIRST_BACKOFF_MS else LATER_BACKOFF_MS, retryAfterMs ?: 0L)
        store.write(base.copy(receivedAtMs = nowMs, failures = failures, notBeforeMs = nowMs + wait))
        return base.body?.let(ServerCardsParser::parse)
    }

    companion object {
        private const val HTTP_NOT_MODIFIED = 304
        private const val HTTP_UNAUTHORIZED = 401
        private const val HTTP_TOO_MANY = 429
        private const val HTTP_SERVER_ERROR = 500
        private const val SECOND_MS = 1_000L
        private const val MINUTE_MS = 60 * SECOND_MS
        private const val HOUR_MS = 60 * MINUTE_MS
        const val FIRST_BACKOFF_MS = 5 * MINUTE_MS
        const val LATER_BACKOFF_MS = 30 * MINUTE_MS
        const val REFUSAL_MS = 6 * HOUR_MS

        /** The longest a copy holds: the server's 1 h and a little slack for its clock. */
        const val MAX_VALID_MS = HOUR_MS + 5 * MINUTE_MS

        /** How long a copy without a readable `validUntil` holds. */
        const val DEFAULT_VALID_MS = 30 * MINUTE_MS
        const val HEADER_VALID_UNTIL = "X-Valid-Until"

        /** 20 cards fit in far less; anything bigger is not a cards document. */
        private const val MAX_BODY_CHARS = 256 * 1024

        internal fun expiresAt(nowMs: Long, dateMs: Long, validUntil: String?): Long = expiresAt(nowMs, dateMs, validUntil?.let(ServerCardsParser::instantMs))

        internal fun expiresAt(nowMs: Long, dateMs: Long, validUntilMs: Long?): Long {
            val until = validUntilMs ?: return nowMs + DEFAULT_VALID_MS
            return nowMs + (until - dateMs).coerceIn(0L, MAX_VALID_MS)
        }

        /** A 401 about the session itself: the next request may well work, so it backs off like a failure. Consumes the error body. */
        private fun isSessionProblem(response: Response<*>): Boolean {
            if (response.code() != HTTP_UNAUTHORIZED) return false
            val code = ApiErrorCodes.of(response)
            return code in ApiErrorCodes.SESSION_REJECTIONS || code == ApiErrorCodes.SESSION_REQUIRED
        }

        private fun retryAfterMs(response: Response<*>, dateMs: Long): Long? {
            val value = response.headers()["Retry-After"]?.trim() ?: return null
            value.toLongOrNull()?.let { return it.coerceAtLeast(0L) * SECOND_MS }
            return response.headers().getDate("Retry-After")?.time?.let { (it - dateMs).coerceAtLeast(0L) }
        }
    }
}
