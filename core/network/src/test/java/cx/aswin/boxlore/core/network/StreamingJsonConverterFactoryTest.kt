package cx.aswin.boxlore.core.network

import cx.aswin.boxlore.core.network.model.SupportThreadDto
import cx.aswin.boxlore.core.network.model.SyncPullRequest
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import retrofit2.Retrofit
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.HTTP
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT

class StreamingJsonConverterFactoryTest {

    @Serializable
    private data class TestDto(val id: String, val count: Int)

    private val contentType = "application/json; charset=utf-8".toMediaType()
    private val json = Json { ignoreUnknownKeys = true }
    private val factory = StreamingJsonConverterFactory.create(contentType, json)
    private val retrofit = Retrofit.Builder()
        .baseUrl("http://localhost/")
        .addConverterFactory(factory)
        .build()

    @Test
    fun `responseBodyConverter streams and deserializes JSON model`() {
        val converter = factory.responseBodyConverter(
            TestDto::class.java,
            emptyArray(),
            retrofit,
        )
        assertNotNull(converter)

        val jsonString = """{"id":"show_42","count":123}"""
        val responseBody = jsonString.toResponseBody(contentType)

        @Suppress("UNCHECKED_CAST")
        val result = (converter as retrofit2.Converter<okhttp3.ResponseBody, Any>).convert(responseBody) as TestDto
        assertEquals("show_42", result.id)
        assertEquals(123, result.count)
    }

    @Test
    fun `responseBodyConverter throws SerializationException on empty response body`() {
        val converter = factory.responseBodyConverter(
            TestDto::class.java,
            emptyArray(),
            retrofit,
        )
        assertNotNull(converter)

        val responseBody = "".toResponseBody(contentType)

        @Suppress("UNCHECKED_CAST")
        val typedConverter = converter as retrofit2.Converter<okhttp3.ResponseBody, Any>
        org.junit.jupiter.api.assertThrows<kotlinx.serialization.SerializationException> {
            typedConverter.convert(responseBody)
        }
    }

    @Test
    fun `responseBodyConverter throws SerializationException on malformed JSON`() {
        val converter = factory.responseBodyConverter(
            TestDto::class.java,
            emptyArray(),
            retrofit,
        )
        assertNotNull(converter)

        val responseBody = "{bad json}".toResponseBody(contentType)

        @Suppress("UNCHECKED_CAST")
        val typedConverter = converter as retrofit2.Converter<okhttp3.ResponseBody, Any>
        org.junit.jupiter.api.assertThrows<kotlinx.serialization.SerializationException> {
            typedConverter.convert(responseBody)
        }
    }

    // Regression: one null from the server in a field the app has a default for failed the whole answer.
    @Test
    fun `the API's JSON reads a null in a defaulted field as the default`() {
        @Suppress("UNCHECKED_CAST")
        val converter = NetworkModule.jsonConverterFactory.responseBodyConverter(SupportThreadDto::class.java, emptyArray(), retrofit)
            as retrofit2.Converter<okhttp3.ResponseBody, Any>

        val thread = converter.convert("""{"id":"t1","canReply":null,"unread":null,"future":1}""".toResponseBody(contentType)) as SupportThreadDto

        assertEquals(SupportThreadDto(id = "t1"), thread)
        org.junit.jupiter.api.assertThrows<kotlinx.serialization.SerializationException> {
            converter.convert("""{"id":null}""".toResponseBody(contentType))
        }
        org.junit.jupiter.api.assertThrows<kotlinx.serialization.SerializationException> {
            converter.convert("{bad json}".toResponseBody(contentType))
        }
    }

    @Test
    fun `a cloud sync answer with a null in a defaulted field fails instead of taking the default`() {
        val server = MockWebServer().apply { start() }
        try {
            server.enqueue(
                MockResponse().setBody(
                    """{"subscriptions":[{"podcastId":"77","isSubscribed":null,"subscribedAt":1,"updatedAt":2}],"syncedAt":3}""",
                ),
            )
            val api = NetworkModule.createBoxLoreApi(server.url("/").toString(), OkHttpClient())

            val result = runCatching { api.syncPull("key", "Bearer token", SyncPullRequest()).execute().body() }

            assertTrue(result.exceptionOrNull() is kotlinx.serialization.SerializationException, "never read as isSubscribed = true")
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `every cloud sync route decodes strictly`() {
        val syncRoutes = listOf(BoxLoreApi::class.java, BoxLoreApiV2::class.java, SupportApi::class.java, WatchAccountApi::class.java)
            .flatMap { it.declaredMethods.toList() }
            .filter { method -> routePath(method)?.contains("sync") == true }

        assertTrue(syncRoutes.size >= 6, "the sync routes are found: ${syncRoutes.map { it.name }}")
        for (method in syncRoutes) {
            assertNotNull(method.getAnnotation(StrictJson::class.java), "${method.declaringClass.simpleName}.${method.name} needs @StrictJson")
        }
    }

    private fun routePath(method: java.lang.reflect.Method): String? = method.annotations.firstNotNullOfOrNull { annotation ->
        when (annotation) {
            is GET -> annotation.value
            is POST -> annotation.value
            is PUT -> annotation.value
            is PATCH -> annotation.value
            is DELETE -> annotation.value
            is HTTP -> annotation.path
            else -> null
        }
    }

    @Test
    fun `requestBodyConverter serializes model into request body`() {
        val converter = factory.requestBodyConverter(
            TestDto::class.java,
            emptyArray(),
            emptyArray(),
            retrofit,
        )
        assertNotNull(converter)

        @Suppress("UNCHECKED_CAST")
        val requestBody = (converter as retrofit2.Converter<Any, okhttp3.RequestBody>).convert(TestDto("p_99", 5))
        assertNotNull(requestBody)
        assertEquals(contentType, requestBody?.contentType())

        val buffer = okio.Buffer()
        requestBody?.writeTo(buffer)
        assertEquals("""{"id":"p_99","count":5}""", buffer.readUtf8())
    }
}
