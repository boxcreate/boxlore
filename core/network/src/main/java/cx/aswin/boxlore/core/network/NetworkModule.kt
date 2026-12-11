package cx.aswin.boxlore.core.network

import android.util.Log
import cx.aswin.boxlore.core.network.session.ApiSessionInterceptor
import cx.aswin.boxlore.core.network.session.ApiSessionManager
import cx.aswin.boxlore.core.network.session.RequestProofInterceptor
import kotlinx.serialization.json.Json
import okhttp3.Dispatcher
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit

object NetworkModule {
    private val contentType = "application/json".toMediaType()

    /**
     * Every service's JSON. Responses ignore unknown fields and read a null in a field with a
     * default as that default; [StrictJson] routes (cloud sync) and request bodies use the strict
     * form, which fails on such a null. Internal for tests.
     */
    internal val jsonConverterFactory = StreamingJsonConverterFactory.create(
        contentType,
        json = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
        },
        strictJson = Json { ignoreUnknownKeys = true },
    )

    /**
     * App version (BuildConfig.VERSION_NAME), set by the app module at startup.
     * Sent as X-App-Version so the API can slice session adoption by build.
     */
    @Volatile
    var appVersion: String? = null

    /**
     * Install channel (`play` or `github`), set by the app module at startup.
     * Sent as X-App-Channel and in the session exchange.
     */
    @Volatile
    var appChannel: String? = null

    /**
     * Device form, build and feature level, set by the phone, TV or watch app at startup (the phone
     * may refine its form once an Activity has measured the display). Sent as [ClientIdentity.HEADER].
     */
    @Volatile
    var clientIdentity: ClientIdentity? = null

    /**
     * This install's API session, set by the app module at startup. Requests carry
     * X-Boxlore-Session from it and never the bundled app key (see [ApiSessionInterceptor]).
     */
    @Volatile
    var sessionManager: ApiSessionManager? = null

    /**
     * What the API last said about this build's age, from every answer through these clients (the
     * app shows an update prompt or page from it). Process-scoped: it starts at none in every launch.
     */
    val appUpdateSignal = AppUpdateSignal()

    /**
     * Adds `X-App-Version`, `X-App-Channel` and [ClientIdentity.HEADER] from the values set at
     * startup, and passes every answer to [appUpdateSignal]; internal for tests.
     */
    internal val clientHeadersInterceptor = okhttp3.Interceptor { chain ->
        val builder = chain.request().newBuilder()
        appVersion?.let { builder.header("X-App-Version", it) }
        appChannel?.let { builder.header("X-App-Channel", it) }
        clientIdentity?.let { builder.header(ClientIdentity.HEADER, it.headerValue()) }
        chain.proceed(builder.build()).also(appUpdateSignal::observe)
    }

    private val sessionInterceptor = ApiSessionInterceptor { sessionManager }

    /**
     * The signed-in account's Firebase ID token (cached, may block briefly on an OkHttp thread), set
     * by app wiring. Support requests carry it so the API links conversations to the account.
     */
    @Volatile
    var accountToken: (() -> String?)? = null

    private val accountTokenInterceptor = AccountTokenInterceptor { accountToken?.invoke() }

    /** Signs support requests with the device key (see [RequestProofInterceptor]). */
    private val requestProofInterceptor = RequestProofInterceptor { token, method, path -> sessionManager?.requestProofs?.proof(token, method, path) }

    /**
     * Optional Authenticator (e.g. FirebaseAuthAuthenticator) for handling HTTP 401
     * token refreshes. Set by application wiring at startup.
     */
    @Volatile
    var authenticator: okhttp3.Authenticator? = null

    // Before the logging interceptor, which reads it as it is built.
    private val REDACTED_HEADERS = listOf(
        "X-Firebase-AppCheck",
        "X-App-Key",
        "Authorization",
        ApiSessionInterceptor.SESSION_HEADER,
        ApiSessionInterceptor.RENEW_HEADER,
        ApiSessionInterceptor.PROOF_HEADER,
        RequestProofInterceptor.PROOF_HEADER,
        // A watch's or TV's fresh account token.
        WatchAccountApi.RENEW_HEADER,
    )

    private val loggingInterceptor = headerLogger { message -> Log.d("BoxCastAPI", message) }.apply {
        level = if (cx.aswin.boxlore.core.network.BuildConfig.DEBUG) {
            HttpLoggingInterceptor.Level.HEADERS
        } else {
            HttpLoggingInterceptor.Level.NONE
        }
    }

    /** Debug header logging into [log], with every credential header redacted: keys, ID tokens, sessions, proofs and account tokens. */
    internal fun headerLogger(log: (String) -> Unit): HttpLoggingInterceptor =
        HttpLoggingInterceptor { message -> log(message) }.apply {
            level = HttpLoggingInterceptor.Level.HEADERS
            REDACTED_HEADERS.forEach(::redactHeader)
        }

    /**
     * Requests at once to the API: OkHttp's default of 5 per host would let a few requests waiting on
     * a step-up (each holds its thread up to [cx.aswin.boxlore.core.network.session.ApiSessionTiming.stepUpRequestWaitMs])
     * hold up every other read.
     */
    internal const val MAX_REQUESTS_PER_HOST = 16
    private const val MAX_REQUESTS = 64

    /** The API client's dispatcher, shared by every client built from it; internal for tests. */
    internal val apiDispatcher: Dispatcher get() = okHttpClient.dispatcher

    private val okHttpClient = OkHttpClient.Builder().apply {
        dispatcher(
            Dispatcher().apply {
                maxRequests = MAX_REQUESTS
                maxRequestsPerHost = MAX_REQUESTS_PER_HOST
            },
        )
        addInterceptor(EnglishOffInterceptor())
        addInterceptor(clientHeadersInterceptor)
        addInterceptor(sessionInterceptor)
        addInterceptor(loggingInterceptor)
        authenticator(
            okhttp3.Authenticator { route, response ->
            authenticator?.authenticate(route, response)
        }
        )
        connectTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
        readTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
        writeTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
    }.build()

    /**
     * Plain client for `POST /auth/session`: no session interceptor (it would wait on itself), no
     * Firebase authenticator and no cache. Shares the connection pool with API calls.
     */
    fun createSessionExchangeClient(): OkHttpClient = OkHttpClient.Builder()
        .connectionPool(okHttpClient.connectionPool)
        .addInterceptor(loggingInterceptor)
        .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
        .writeTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
        .build()

    /**
     * The shared API client with a 50 MiB HTTP cache in [context]'s cache directory. Create it once
     * per process and build every API version on it ([createBoxLoreApi], [createBoxLoreApiV2]): two
     * caches must never share a directory. There is deliberately no `createBoxLoreApi(baseUrl, context)`
     * shortcut, because each call would open another cache on the same directory.
     */
    fun createCachedClient(context: android.content.Context): OkHttpClient {
        val cacheSize = 50L * 1024L * 1024L // 50 MiB
        val cache = okhttp3.Cache(context.cacheDir, cacheSize)

        // Create a new client sharing the same connection pool/interceptors but with cache
        return okHttpClient.newBuilder()
            .cache(cache)
            .build()
    }

    /**
     * BoxCast API via Cloudflare Worker proxy, built on [client]. The base URL comes from BuildConfig
     * at runtime. Production passes the one client from [createCachedClient]; JVM tests pass a
     * MockWebServer or cache-less client.
     */
    fun createBoxLoreApi(baseUrl: String, client: OkHttpClient): BoxLoreApi = retrofit(baseUrl, client).create(BoxLoreApi::class.java)

    /**
     * Builds [BoxLoreApiV2] against [client]. Production passes the same cached client as
     * [BoxLoreApi] ([createCachedClient]); JVM tests pass a MockWebServer client.
     * Added in P4 of the own-episode-IDs plan (plan section 9).
     */
    fun createBoxLoreApiV2(baseUrl: String, client: OkHttpClient): BoxLoreApiV2 = retrofit(baseUrl, client).create(BoxLoreApiV2::class.java)

    /**
     * Builds [WatchAccountApi] on [client], the same cached client as the other APIs, with every
     * request signed by the device key: the account routes only answer the device that holds it.
     */
    fun createWatchAccountApi(baseUrl: String, client: OkHttpClient): WatchAccountApi =
        retrofit(baseUrl, client.newBuilder().addNetworkInterceptor(requestProofInterceptor).build()).create(WatchAccountApi::class.java)

    /**
     * Builds [SupportApi] on [client] (production: the cached client from [createCachedClient]),
     * with every request signed by the device key, which the support routes require, and the
     * account's ID token when signed in ([accountToken]).
     */
    fun createSupportApi(baseUrl: String, client: OkHttpClient): SupportApi =
        retrofit(
            baseUrl,
            client.newBuilder().addInterceptor(accountTokenInterceptor).addNetworkInterceptor(requestProofInterceptor).build(),
        ).create(SupportApi::class.java)

    private fun retrofit(baseUrl: String, client: OkHttpClient): Retrofit = Retrofit.Builder()
        .baseUrl(baseUrl)
        .client(client)
        .addConverterFactory(jsonConverterFactory)
        .build()
}
