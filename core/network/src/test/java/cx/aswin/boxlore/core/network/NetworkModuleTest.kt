package cx.aswin.boxlore.core.network

import cx.aswin.boxlore.core.network.session.ApiSessionInterceptor
import java.util.concurrent.CopyOnWriteArrayList
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The shared API client's limits, the client headers it adds, and what its debug header logs keep out. */
class NetworkModuleTest {
    @Test
    fun `the API client runs enough requests per host that a few waiting on a step-up hold up nothing else`() {
        assertEquals(NetworkModule.MAX_REQUESTS_PER_HOST, NetworkModule.apiDispatcher.maxRequestsPerHost)
        assertTrue(NetworkModule.MAX_REQUESTS_PER_HOST >= 16)
    }

    @Test
    fun `debug header logs redact credentials, a watch's or TV's fresh account token included`() {
        val server = MockWebServer().apply { start() }
        try {
            server.enqueue(
                MockResponse()
                    .setHeader(WatchAccountApi.RENEW_HEADER, "bwt1.fresh-account-token")
                    .setHeader(ApiSessionInterceptor.RENEW_HEADER, "bls1.fresh-session")
                    .setBody("{}"),
            )
            val lines = CopyOnWriteArrayList<String>()
            val client = OkHttpClient.Builder().addInterceptor(NetworkModule.headerLogger { lines += it }).build()

            client.newCall(Request.Builder().url(server.url("/user/sync/pull")).header("Authorization", "Bearer bwt1.sent-token").build()).execute().close()

            assertTrue(lines.any { it.startsWith("${WatchAccountApi.RENEW_HEADER}:") }, "the header is named")
            assertFalse(lines.any { "bwt1." in it || "bls1." in it }, "no token value reaches the log")
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `every API request names the client's form, build and feature level once they are set, and nothing before`() {
        val server = MockWebServer().apply { start() }
        try {
            repeat(3) { server.enqueue(MockResponse().setBody("{}")) }
            val client = OkHttpClient.Builder().addInterceptor(NetworkModule.clientHeadersInterceptor).build()
            fun send() = client.newCall(Request.Builder().url(server.url("/trending")).build()).execute().close()

            send()
            NetworkModule.clientIdentity = ClientIdentity(ClientForm.Tablet, 35, 1)
            send()
            NetworkModule.clientIdentity = ClientIdentity(null, 35, 1)
            send()

            assertNull(server.takeRequest().getHeader(ClientIdentity.HEADER), "an app that set nothing sends no header")
            assertEquals("form=tablet;build=35;caps=1", server.takeRequest().getHeader("X-App-Client"))
            assertEquals("build=35;caps=1", server.takeRequest().getHeader("X-App-Client"), "an unknown form is left out")
        } finally {
            NetworkModule.clientIdentity = null
            server.shutdown()
        }
    }

    @Test
    fun `client identity follows the header grammar and refuses values the server could not read`() {
        val grammar = Regex("""[a-z]{1,8}=[a-z0-9]{1,12}(;[a-z]{1,8}=[a-z0-9]{1,12})*""")
        ClientForm.entries.forEach { form ->
            assertTrue(grammar.matches(ClientIdentity(form, Int.MAX_VALUE, 1).headerValue()), form.wire)
            assertEquals(form, ClientForm.fromWire(form.wire))
        }
        assertEquals(listOf("phone", "tablet", "tv", "watch"), ClientForm.entries.map { it.wire })
        assertNull(ClientForm.fromWire("foldable"))
        assertNull(ClientForm.fromWire(null))
        assertThrows(IllegalArgumentException::class.java) { ClientIdentity(ClientForm.Phone, 0, 1) }
        assertThrows(IllegalArgumentException::class.java) { ClientIdentity(ClientForm.Phone, 35, 0) }
    }
}
