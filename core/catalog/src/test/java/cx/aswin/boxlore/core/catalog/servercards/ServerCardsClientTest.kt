package cx.aswin.boxlore.core.catalog.servercards

import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import okhttp3.Headers.Companion.toHeaders
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import retrofit2.Response

/**
 * The last good copy and when to ask again: `validUntil` read against the server's `Date`, the ETag
 * sent back for a 304, and failures, refusals and degraded answers that never lose the copy.
 */
class ServerCardsClientTest {
    @TempDir lateinit var dir: File

    private val sent = mutableListOf<String?>()
    private val answers = ArrayDeque<() -> Response<ResponseBody>>()
    private val client by lazy {
        ServerCardsClient(ServerCardsStore(File(dir, ServerCardsStore.FILE_NAME))) { etag ->
            sent += etag
            answers.removeFirst().invoke()
        }
    }

    /** The server's clock is 2 hours ahead of the phone's; only the difference to `validUntil` counts. */
    private val phoneNow = 1_000_000_000L
    private val serverNow = Instant.parse("2026-12-13T09:00:00Z").toEpochMilli()

    @Test
    fun `a document holds until its validUntil on the server's clock, then revalidates with its ETag`() {
        answers += { ok(document("first"), etag = "\"c1\"", validUntil = "2026-12-13T09:20:00Z") }
        answers += { status(304, mapOf("ETag" to "\"c1\"", "X-Valid-Until" to "2026-12-13T09:50:00Z")) }

        assertTrue(client.isDue(phoneNow))
        assertEquals(listOf("first"), client.fetch(phoneNow)?.cards?.map { it.id })
        assertFalse(client.isDue(phoneNow + 19 * MINUTE))
        assertTrue(client.isDue(phoneNow + 20 * MINUTE))
        assertTrue(client.isDue(phoneNow - 1), "a clock moved back makes a request due")

        val kept = client.fetch(phoneNow + 20 * MINUTE)
        assertEquals(listOf(null, "\"c1\""), sent)
        assertEquals(listOf("first"), kept?.cards?.map { it.id })
        assertFalse(client.isDue(phoneNow + 20 * MINUTE + 49 * MINUTE), "the 304's X-Valid-Until holds the copy again")
        assertEquals(listOf("first"), ServerCardsClient(ServerCardsStore(File(dir, ServerCardsStore.FILE_NAME))) { error("no request") }.lastGood()?.cards?.map { it.id })
    }

    @Test
    fun `failures and a degraded answer keep the last good copy and back off`() {
        answers += { ok(document("kept"), etag = "\"c1\"", validUntil = "2026-12-13T09:00:00Z") }
        answers += { throw java.io.IOException("offline") }
        answers += { status(503) }
        answers += { ok("""{"schema":1,"cards":[],"validUntil":"2026-12-13T09:15:00Z","degraded":true}""", etag = "\"empty\"") }

        client.fetch(phoneNow)
        assertEquals(listOf("kept"), client.fetch(phoneNow)?.cards?.map { it.id })
        assertFalse(client.isDue(phoneNow + 4 * MINUTE), "5 minutes after the first failure")
        assertTrue(client.isDue(phoneNow + 5 * MINUTE))
        assertEquals(listOf("kept"), client.fetch(phoneNow + 5 * MINUTE)?.cards?.map { it.id })
        assertFalse(client.isDue(phoneNow + 34 * MINUTE), "30 minutes after a later one")

        val afterDegraded = client.fetch(phoneNow + 35 * MINUTE)
        assertEquals(listOf("kept"), afterDegraded?.cards?.map { it.id })
        assertFalse(client.isDue(phoneNow + 49 * MINUTE))
        assertTrue(client.isDue(phoneNow + 50 * MINUTE))
        answers += { status(304) }
        client.fetch(phoneNow + 50 * MINUTE)
        assertEquals("\"c1\"", sent.last(), "a degraded answer's ETag never replaces the good copy's")
    }

    @Test
    fun `a refusal holds for hours and a 304 with nothing to keep asks again in full`() {
        answers += { status(404) }

        assertNull(client.fetch(phoneNow))
        assertFalse(client.isDue(phoneNow + ServerCardsClient.REFUSAL_MS - 1))
        assertTrue(client.isDue(phoneNow + ServerCardsClient.REFUSAL_MS))

        File(dir, ServerCardsStore.FILE_NAME).writeText(
            ServerCardsStore.encode(ServerCardsRecord(etag = "\"gone\"", body = "not json", receivedAtMs = phoneNow)).toString(),
        )
        answers += { status(304) }
        answers += { ok(document("fresh"), etag = "\"c2\"", validUntil = "2026-12-13T10:00:00Z") }
        assertEquals(listOf("fresh"), client.fetch(phoneNow + 1)?.cards?.map { it.id })
        assertEquals(listOf(null, "\"gone\"", null), sent)
    }

    private fun document(id: String) = ServerCardsParserTest.document(ServerCardsParserTest.card(id))

    private fun ok(body: String, etag: String, validUntil: String? = null): Response<ResponseBody> {
        val json = validUntil?.let { body.replace("2026-12-13T10:00:00Z", it) } ?: body
        return Response.success(json.toResponseBody(), raw(200, mapOf("ETag" to etag)))
    }

    private fun status(code: Int, headers: Map<String, String> = emptyMap()): Response<ResponseBody> = Response.error("".toResponseBody(), raw(code, headers))

    private fun raw(code: Int, headers: Map<String, String>) = okhttp3.Response.Builder()
        .request(Request.Builder().url("https://api.example.com/v2/cards").build())
        .protocol(Protocol.HTTP_1_1)
        .code(code)
        .message("answer")
        .headers((headers + ("Date" to httpDate(serverNow))).toHeaders())
        .build()

    private fun httpDate(ms: Long) = DateTimeFormatter.RFC_1123_DATE_TIME.format(Instant.ofEpochMilli(ms).atOffset(ZoneOffset.UTC))

    private companion object {
        const val MINUTE = 60_000L
    }
}
