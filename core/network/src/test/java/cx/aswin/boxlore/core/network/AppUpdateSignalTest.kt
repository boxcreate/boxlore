package cx.aswin.boxlore.core.network

import cx.aswin.boxlore.core.network.session.ApiErrorCodes
import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import okhttp3.Cache
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** The server's update ask: how its header and 426 are read, and what never changes it. */
class AppUpdateSignalTest {
    private lateinit var server: MockWebServer
    private lateinit var cacheDir: File
    private val signal = AppUpdateSignal()

    @BeforeEach
    fun setUp() {
        server = MockWebServer().apply { start() }
        cacheDir = Files.createTempDirectory("update-signal-cache").toFile()
    }

    @AfterEach
    fun tearDown() {
        server.shutdown()
        cacheDir.deleteRecursively()
    }

    private val client by lazy {
        OkHttpClient.Builder()
            .cache(Cache(cacheDir, 1024L * 1024L))
            .addInterceptor(Interceptor { chain -> chain.proceed(chain.request()).also(signal::observe) })
            .build()
    }

    private fun send(path: String = "/trending") = client.newCall(Request.Builder().url(server.url(path)).build()).execute().use { it.code }

    private fun answer(status: Int = 200, header: String? = null, body: String = "{}") =
        server.enqueue(MockResponse().setResponseCode(status).setBody(body).apply { header?.let { setHeader(AppUpdateSignal.HEADER, it) } })

    @Test
    fun `the header says soft, with or without a date, or required, and anything else is not an ask`() {
        assertEquals(AppUpdateAsk.Soft(null), AppUpdateSignal.parse("soft"))
        assertEquals(AppUpdateAsk.Soft(LocalDate.of(2027, 1, 12)), AppUpdateSignal.parse(" Soft ; until=2027-01-12 ; reason=x"))
        assertEquals(AppUpdateAsk.Soft(null), AppUpdateSignal.parse("soft;until=12/01/2027"), "a garbled date reads as no date")
        assertEquals(AppUpdateAsk.Soft(null), AppUpdateSignal.parse("soft;until=2027-02-30"))
        assertEquals(AppUpdateAsk.Required, AppUpdateSignal.parse("required;until=2027-01-12"))
        listOf(null, "", " ", "none", "later", "soft-ish", ";soft", "required".repeat(20)).forEach {
            assertNull(AppUpdateSignal.parse(it), "<$it>")
        }
    }

    @Test
    fun `the latest answer wins, a 426 asks for the update, and a plain success clears the ask`() {
        answer(header = "soft;until=2027-01-12")
        answer(status = 426, body = """{"error":"app_update_required","message":"Update boxlore."}""")
        answer()

        send()
        assertEquals(AppUpdateAsk.Soft(LocalDate.of(2027, 1, 12)), signal.ask.value)
        assertEquals(426, send())
        assertEquals(AppUpdateAsk.Required, signal.ask.value)
        send()
        assertEquals(AppUpdateAsk.None, signal.ask.value)
    }

    @Test
    fun `garbled headers, other 426s, error answers and cached answers never change the ask`() {
        // Cacheable for an hour and saying nothing: replayed from the cache later, it must not clear the ask.
        server.enqueue(MockResponse().setHeader("Cache-Control", "max-age=3600").setBody("{}"))
        answer(header = "required")
        answer(header = "required, please")
        answer(status = 426, body = "Upgrade Required")
        answer(status = 503)
        answer(status = 404, body = """{"error":"app_update_required"}""")

        send("/cached")
        repeat(5) { send() }
        assertEquals(AppUpdateAsk.Required, signal.ask.value)
        send("/cached")
        assertEquals(6, server.requestCount, "the second read came from the cache")
        assertEquals(AppUpdateAsk.Required, signal.ask.value)
    }

    @Test
    fun `only the 426 with its code asks for the update`() {
        server.enqueue(MockResponse().setResponseCode(426).setBody("""{"error":"${ApiErrorCodes.APP_UPDATE_REQUIRED}"}"""))
        server.enqueue(MockResponse().setResponseCode(426).setBody("""{"error":"session_expired"}"""))
        val plain = OkHttpClient()
        fun asks() = plain.newCall(Request.Builder().url(server.url("/x")).build()).execute().use { response ->
            ApiErrorCodes.asksForUpdate(response).also { response.body?.string() }
        }
        assertEquals(true, asks())
        assertEquals(false, asks())
    }

    @Test
    fun `the API client feeds the app's signal`() {
        val client = OkHttpClient.Builder().addInterceptor(NetworkModule.clientHeadersInterceptor).build()
        fun send() = client.newCall(Request.Builder().url(server.url("/trending")).build()).execute().close()
        answer(header = "required")
        answer()

        send()
        assertEquals(AppUpdateAsk.Required, NetworkModule.appUpdateSignal.ask.value)
        send()
        assertEquals(AppUpdateAsk.None, NetworkModule.appUpdateSignal.ask.value)
    }
}
