package cx.aswin.boxlore.core.catalog.homesection

import cx.aswin.boxlore.core.network.model.HomeSectionResponse
import cx.aswin.boxlore.core.network.session.ApiErrorCodes
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import retrofit2.Response

/** A Home section answer before its shows are mapped: a stored body, or an answer without one. */
internal sealed interface HomeSectionWire {
    /** An `ok` or `use_built_in` body, good until [expiresAtMs]; the schedule moves on at [endsAtMs]. */
    data class Stored(val response: HomeSectionResponse, val expiresAtMs: Long, val endsAtMs: Long) : HomeSectionWire

    /** A refusal or an unavailable answer. */
    data class Other(val answer: HomeSectionAnswer) : HomeSectionWire
}

/**
 * `GET /v2/home/section` and the stored answer ([HomeSectionStore]). Callers read [local] first
 * and ask the network ([fetch]) only when it has nothing: a stored answer, refusal or backoff for
 * the same [HomeSectionKey] holds until its time is up, with no request.
 *
 * - **Expiry from the server's clock.** `validUntil` and `sectionEndsAt` are read against the
 *   response's `Date` and added to the device's receive time, so a phone clock that is off doesn't
 *   change how long an answer holds (at most [MAX_VALID_MS] and [MAX_ENDS_MS]). A device clock
 *   moved back before the receive time counts as expired.
 * - **304.** `If-None-Match` goes out only with a stored body of the same content (region and
 *   languages). A 304 keeps that body with the new times from `X-Valid-Until` and
 *   `X-Section-Ends-At`; a 304 with no body to keep asks again without `If-None-Match`.
 * - **Clock check.** An answer whose `utcOffsetMinutes` (a 304's `X-Utc-Offset-Minutes`) differs
 *   from the phone's own offset is dropped. A whole-hour offset asks once more as `Etc/GMT∓H`
 *   (still only a time zone); otherwise the phone stays built-in ([HomeSectionAnswer.CLOCK_MISMATCH])
 *   until the key changes or a day passes.
 * - **Failures** (network, timeout, 5xx, 429, a body that won't parse, a 401 about the session,
 *   `verification_required` included) back off: no request for 5 minutes after the first, 30 after
 *   later ones, or longer for a 429's `Retry-After`. Success or another key resets it.
 * - **Refusals** (any other 4xx) hold for [REFUSAL_MS], until the key changes or the app version does.
 */
internal class HomeSectionClient(
    private val store: HomeSectionStore,
    private val call: (tz: String, country: String, languages: String, etag: String?) -> Response<HomeSectionResponse>,
) {
    /** The stored answer for [key] that still holds at [nowMs], or null when a request is due. */
    fun local(key: HomeSectionKey, nowMs: Long): HomeSectionWire? {
        val record = store.read()?.takeIf { nowMs >= it.receivedAtMs } ?: return null
        record.refusal?.let { refusal ->
            if (record.key.sameForRefusal(key) && nowMs < refusal.untilMs) {
                return HomeSectionWire.Other(HomeSectionAnswer.Refused(refusal.status, refusal.untilMs))
            }
        }
        if (!record.key.sameForAnswer(key)) return null
        val body = record.body?.takeIf { record.refusal == null && nowMs < record.expiresAtMs }?.let(::decode)
        if (body != null) return HomeSectionWire.Stored(body, record.expiresAtMs, record.endsAtMs)
        return record.backoff?.takeIf { nowMs < it.notBeforeMs }?.let { HomeSectionWire.Other(HomeSectionAnswer.Unavailable(HomeSectionAnswer.BACKOFF, it.notBeforeMs)) }
    }

    /** Asks the server for [key]'s section and stores what comes back. Cancellation propagates. */
    fun fetch(key: HomeSectionKey, nowMs: Long): HomeSectionWire {
        val record = store.read()
        val tz = key.requestZone ?: return refuse(key, record, HomeSectionAnswer.UNSUPPORTED_ZONE, nowMs)
        val etag = record?.takeIf { it.body != null && it.refusal == null && it.key.sameContent(key) }?.etag
        return request(Request(key, tz, etag, record, nowMs), clockRetry = true)
    }

    private class Request(val key: HomeSectionKey, val tz: String, val etag: String?, val record: HomeSectionRecord?, val nowMs: Long)

    private fun request(request: Request, clockRetry: Boolean): HomeSectionWire {
        val key = request.key
        val response =
            try {
                call(request.tz, key.country, key.languages, request.etag)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                android.util.Log.w(TAG, "Home section request failed", error)
                return fail(key, request.record, request.nowMs, retryAfterMs = null)
            }
        val dateMs = response.headers().getDate("Date")?.time ?: request.nowMs
        val code = response.code()
        return when {
            code == HTTP_NOT_MODIFIED -> notModified(request, response, dateMs, clockRetry)
            response.isSuccessful -> answered(request, response, dateMs, clockRetry)
            code == HTTP_TOO_MANY || code >= HTTP_SERVER_ERROR || isSessionProblem(response) ->
                fail(key, request.record, request.nowMs, retryAfterMs(response, dateMs))
            else -> refuse(key, request.record, "http_$code", request.nowMs)
        }
    }

    private fun notModified(request: Request, response: Response<HomeSectionResponse>, dateMs: Long, clockRetry: Boolean): HomeSectionWire {
        val record = request.record
        val kept = record?.body?.takeIf { request.etag != null }?.let(::decode)
        if (record == null || kept == null) {
            // Nothing to keep (the file went or won't parse): ask again for the whole answer.
            return if (request.etag == null) {
                fail(request.key, record, request.nowMs, retryAfterMs = null)
            } else {
                request(Request(request.key, request.tz, null, record, request.nowMs), clockRetry = true)
            }
        }
        val headers = response.headers()
        // The 304's times were worked out with the server's offset for this zone: checked like an answer's.
        clockMismatch(request, headers[HEADER_UTC_OFFSET]?.trim()?.toIntOrNull(), clockRetry)?.let { return it }
        val expiresAt = expiresAt(request.nowMs, dateMs, headers[HEADER_VALID_UNTIL])
        val endsAt = endsAt(request.nowMs, dateMs, headers[HEADER_SECTION_ENDS_AT], expiresAt)
        store.write(
            record.copy(
                key = request.key,
                etag = headers["ETag"] ?: record.etag,
                receivedAtMs = request.nowMs,
                expiresAtMs = expiresAt,
                endsAtMs = endsAt,
                refusal = null,
                backoff = null,
            ),
        )
        return HomeSectionWire.Stored(kept, expiresAt, endsAt)
    }

    private fun answered(request: Request, response: Response<HomeSectionResponse>, dateMs: Long, clockRetry: Boolean): HomeSectionWire {
        val key = request.key
        val body = response.body()
        if (body == null || body.status !in KNOWN_STATUSES) return fail(key, request.record, request.nowMs, retryAfterMs = null)
        clockMismatch(request, body.utcOffsetMinutes, clockRetry)?.let { return it }
        val expiresAt = expiresAt(request.nowMs, dateMs, body.validUntil)
        val endsAt = endsAt(request.nowMs, dateMs, body.sectionEndsAt, expiresAt)
        store.write(
            HomeSectionRecord(
                key = key,
                etag = response.headers()["ETag"],
                body = json.encodeToString(HomeSectionResponse.serializer(), body),
                receivedAtMs = request.nowMs,
                expiresAtMs = expiresAt,
                endsAtMs = endsAt,
            ),
        )
        return HomeSectionWire.Stored(body, expiresAt, endsAt)
    }

    /**
     * Null when the server worked its times out with the phone's own UTC offset (or sent none).
     * Otherwise one side has outdated zone rules: a whole-hour offset asks once more as `Etc/GMT∓H`
     * (with the same validator, so an unchanged body can still come back as a 304, checked the same
     * way); anything else is a [HomeSectionAnswer.CLOCK_MISMATCH] refusal.
     */
    private fun clockMismatch(request: Request, serverOffset: Int?, clockRetry: Boolean): HomeSectionWire? {
        val key = request.key
        if (serverOffset == null || serverOffset == key.offsetMinutes) return null
        val etcZone = HomeSectionKey.etcZoneFor(key.offsetMinutes)
        return if (clockRetry && etcZone != null && etcZone != request.tz) {
            request(Request(key, etcZone, request.etag, request.record, request.nowMs), clockRetry = false)
        } else {
            refuse(key, request.record, HomeSectionAnswer.CLOCK_MISMATCH, request.nowMs)
        }
    }

    private fun fail(key: HomeSectionKey, record: HomeSectionRecord?, nowMs: Long, retryAfterMs: Long?): HomeSectionWire {
        val base = record?.takeIf { it.key.sameForAnswer(key) } ?: HomeSectionRecord(key)
        val failures = (base.backoff?.failures ?: 0) + 1
        val wait = maxOf(if (failures == 1) FIRST_BACKOFF_MS else LATER_BACKOFF_MS, retryAfterMs ?: 0L)
        store.write(base.copy(key = key, receivedAtMs = nowMs, refusal = null, backoff = HomeSectionRecord.Backoff(failures, nowMs + wait)))
        return HomeSectionWire.Other(HomeSectionAnswer.Unavailable(HomeSectionAnswer.ERROR, nowMs + wait))
    }

    private fun refuse(key: HomeSectionKey, record: HomeSectionRecord?, status: String, nowMs: Long): HomeSectionWire {
        val base = record?.takeIf { it.key.sameForAnswer(key) } ?: HomeSectionRecord(key)
        val until = nowMs + REFUSAL_MS
        store.write(base.copy(key = key, receivedAtMs = nowMs, refusal = HomeSectionRecord.Refusal(status, until), backoff = null))
        return HomeSectionWire.Other(HomeSectionAnswer.Refused(status, until))
    }

    private fun decode(body: String): HomeSectionResponse? = runCatching { json.decodeFromString(HomeSectionResponse.serializer(), body) }.getOrNull()

    companion object {
        private const val TAG = "HomeSection"
        private const val HTTP_NOT_MODIFIED = 304
        private const val HTTP_UNAUTHORIZED = 401
        private const val HTTP_TOO_MANY = 429
        private const val HTTP_SERVER_ERROR = 500
        private const val MINUTE_MS = 60_000L
        private const val HOUR_MS = 60 * MINUTE_MS
        const val FIRST_BACKOFF_MS = 5 * MINUTE_MS
        const val LATER_BACKOFF_MS = 30 * MINUTE_MS
        const val REFUSAL_MS = 24 * HOUR_MS

        /** The longest an answer holds: the server's 6 h cap and a little slack for its clock. */
        const val MAX_VALID_MS = 6 * HOUR_MS + 5 * MINUTE_MS
        const val MAX_ENDS_MS = 24 * HOUR_MS

        /** How long an answer without a readable `validUntil` holds. */
        const val DEFAULT_VALID_MS = 15 * MINUTE_MS
        const val HEADER_VALID_UNTIL = "X-Valid-Until"
        const val HEADER_SECTION_ENDS_AT = "X-Section-Ends-At"
        const val HEADER_UTC_OFFSET = "X-Utc-Offset-Minutes"
        private val KNOWN_STATUSES = setOf(HomeSectionResponse.STATUS_OK, HomeSectionResponse.STATUS_USE_BUILT_IN)
        private val json =
            Json {
                ignoreUnknownKeys = true
                coerceInputValues = true
            }

        internal fun expiresAt(nowMs: Long, dateMs: Long, validUntil: String?): Long {
            val until = parseInstant(validUntil) ?: return nowMs + DEFAULT_VALID_MS
            return nowMs + (until - dateMs).coerceIn(0L, MAX_VALID_MS)
        }

        internal fun endsAt(nowMs: Long, dateMs: Long, sectionEndsAt: String?, expiresAtMs: Long): Long {
            val ends = parseInstant(sectionEndsAt) ?: return expiresAtMs
            return (nowMs + (ends - dateMs).coerceIn(0L, MAX_ENDS_MS)).coerceAtLeast(expiresAtMs)
        }

        private fun parseInstant(value: String?): Long? = value?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }

        /**
         * A 401 about the session (expired, invalid, revoked, missing, or not checked well enough for
         * this route): the app renews or upgrades it by itself, often within a minute, so the next
         * request may well work. Backs off like a failure instead of being refused for a day.
         * Consumes the error body.
         */
        private fun isSessionProblem(response: Response<*>): Boolean {
            if (response.code() != HTTP_UNAUTHORIZED) return false
            val code = ApiErrorCodes.of(response)
            return code in ApiErrorCodes.SESSION_REJECTIONS || code in ApiErrorCodes.AWAITS_SESSION
        }

        private fun retryAfterMs(response: Response<*>, dateMs: Long): Long? {
            val value = response.headers()["Retry-After"]?.trim() ?: return null
            value.toLongOrNull()?.let { return it.coerceAtLeast(0L) * SECOND_MS }
            return response.headers().getDate("Retry-After")?.time?.let { (it - dateMs).coerceAtLeast(0L) }
        }

        private const val SECOND_MS = 1_000L
    }
}
