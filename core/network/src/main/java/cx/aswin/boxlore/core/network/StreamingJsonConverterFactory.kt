package cx.aswin.boxlore.core.network

import java.lang.reflect.Type
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.serializer
import okhttp3.MediaType
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.ResponseBody
import retrofit2.Converter
import retrofit2.Retrofit

/**
 * A Retrofit [Converter.Factory] that deserializes JSON directly from OkHttp's response [java.io.InputStream]
 * using [Json.decodeFromStream], avoiding monolithic [ResponseBody.string] heap buffer allocations.
 *
 * Responses decode with `json`, except on routes marked [StrictJson], which decode with `strictJson`.
 * Request bodies are always encoded with `strictJson`.
 */
@OptIn(ExperimentalSerializationApi::class)
class StreamingJsonConverterFactory private constructor(
    private val contentType: MediaType,
    private val json: Json,
    private val strictJson: Json,
) : Converter.Factory() {

    override fun responseBodyConverter(
        type: Type,
        annotations: Array<out Annotation>,
        retrofit: Retrofit,
    ): Converter<ResponseBody, *> {
        val decoder = if (annotations.any { it is StrictJson }) strictJson else json
        val serializer = decoder.serializersModule.serializer(type)
        return Converter<ResponseBody, Any?> { body ->
            body.use { responseBody ->
                decoder.decodeFromStream(serializer, responseBody.byteStream())
            }
        }
    }

    override fun requestBodyConverter(
        type: Type,
        parameterAnnotations: Array<out Annotation>,
        methodAnnotations: Array<out Annotation>,
        retrofit: Retrofit,
    ): Converter<*, RequestBody> {
        val serializer = strictJson.serializersModule.serializer(type)
        return Converter<Any, RequestBody> { value ->
            val string = strictJson.encodeToString(serializer, value)
            string.toRequestBody(contentType)
        }
    }

    companion object {
        fun create(contentType: MediaType, json: Json, strictJson: Json = json): StreamingJsonConverterFactory =
            StreamingJsonConverterFactory(contentType, json, strictJson)
    }
}
