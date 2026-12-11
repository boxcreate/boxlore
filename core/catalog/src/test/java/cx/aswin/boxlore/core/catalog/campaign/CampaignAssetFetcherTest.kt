package cx.aswin.boxlore.core.catalog.campaign

import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/**
 * Streaming downloads with hard caps. Requests for the campaign hosts are sent to a local
 * [MockWebServer], so addresses keep the production shape.
 */
class CampaignAssetFetcherTest {
    @TempDir
    lateinit var dir: File

    private val server = MockWebServer()
    private val still = CampaignFixtures.STILL
    private val asset = CampaignAsset(still.url, still.sha256, still.bytes.size, CampaignAssetKind.IMAGE)

    private val store get() = CampaignAssetStore(File(dir, "assets"))

    private fun fetcher(): CampaignAssetFetcher {
        val local = server.url("/")
        val client =
            CampaignAssetFetcher.defaultClient().newBuilder()
                .addInterceptor { chain ->
                    val request = chain.request()
                    val target = request.url.newBuilder().scheme("http").host(local.host).port(local.port).build()
                    chain.proceed(request.newBuilder().url(target).header("X-Host", request.url.host).build())
                }.build()
        return CampaignAssetFetcher(store, { client })
    }

    private fun answer(body: ByteArray = still.bytes, type: String = still.contentType) =
        MockResponse().setHeader("Content-Type", type).setBody(Buffer().write(body))

    private fun fetch(target: CampaignAsset = asset) = runBlocking { fetcher().fetch(target, CampaignFixtures.ID) }

    @BeforeEach
    fun start() = server.start()

    @AfterEach
    fun stop() = server.shutdown()

    @Test
    fun aMatchingFileIsStoredByItsHash() {
        server.enqueue(answer(type = "image/webp; charset=binary"))

        val result = fetch() as CampaignFetchResult.Stored

        assertEquals("${still.sha256}.webp", result.file.name)
        assertEquals(still.bytes.toList(), result.file.readBytes().toList())
        assertEquals(listOf(result.file.name), File(dir, "assets").list()!!.toList())
        assertEquals("/c/ipl-2027/assets/still-light", server.takeRequest().path)
    }

    @Test
    fun aFileAlreadyStoredIsNotFetchedAgain() {
        server.enqueue(answer())
        fetch()

        assertInstanceOf(CampaignFetchResult.Stored::class.java, fetch())
        assertEquals(1, server.requestCount)
        // The same hash and size asked for as another kind of file is not the stored image.
        assertNull(store.fileFor(asset.copy(kind = CampaignAssetKind.LOTTIE)))
    }

    @Test
    fun aBodyLongerThanDeclaredStopsAtTheCapEvenWithoutALength() {
        server.enqueue(answer().setChunkedBody(Buffer().write(still.bytes + ByteArray(4096)), 512))

        assertEquals(CampaignFetchResult.Rejected(CampaignRejectReason.ASSET_SIZE), fetch())
        assertTrue(File(dir, "assets").list()!!.isEmpty(), "nothing is kept")
    }

    @Test
    fun aDeclaredLengthOverTheCapIsRefusedBeforeReading() {
        server.enqueue(answer(body = still.bytes + 1))

        assertEquals(CampaignFetchResult.Rejected(CampaignRejectReason.ASSET_SIZE), fetch())
    }

    @Test
    fun aShorterBodyOrAnotherHashRejects() {
        server.enqueue(answer(body = still.bytes.copyOf(still.bytes.size - 1)))
        assertEquals(CampaignFetchResult.Rejected(CampaignRejectReason.ASSET_SIZE), fetch())

        server.enqueue(answer(body = still.bytes.reversedArray()))
        assertEquals(CampaignFetchResult.Rejected(CampaignRejectReason.ASSET_HASH), fetch())
        assertTrue(File(dir, "assets").list()!!.isEmpty())
    }

    @Test
    fun theContentTypeMustMatchTheFilesKind() {
        server.enqueue(answer(type = "application/json"))
        assertEquals(CampaignFetchResult.Rejected(CampaignRejectReason.ASSET_TYPE), fetch())

        server.enqueue(answer().removeHeader("Content-Type"))
        assertEquals(CampaignFetchResult.Rejected(CampaignRejectReason.ASSET_TYPE), fetch())
    }

    @Test
    fun serverErrorsAreFailuresToTryAgain() {
        server.enqueue(MockResponse().setResponseCode(503))

        assertInstanceOf(CampaignFetchResult.Failed::class.java, fetch())
    }

    @Test
    fun redirectsAreFollowedOnlyToAllowedAddresses() {
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "https://assets.boxlore.in/c/ipl-2027/v2/still"))
        server.enqueue(answer())
        assertInstanceOf(CampaignFetchResult.Stored::class.java, fetch())
        server.takeRequest()
        assertEquals("assets.boxlore.in", server.takeRequest().getHeader("X-Host"))

        File(dir, "assets").listFiles()!!.forEach { it.delete() }
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "https://evil.example/c/ipl-2027/still"))
        assertInstanceOf(CampaignFetchResult.Failed::class.java, fetch())
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "https://boxlore.in/c/other-one/still"))
        assertInstanceOf(CampaignFetchResult.Failed::class.java, fetch())
        assertEquals(4, server.requestCount, "no request leaves the allowlist")
    }

    @Test
    fun cancellingTheCallerCancelsTheDownloadAndKeepsNothing() {
        server.enqueue(answer().throttleBody(8, 1, TimeUnit.SECONDS))

        assertThrows(CancellationException::class.java) {
            runBlocking {
                val download = async { fetcher().fetch(asset, CampaignFixtures.ID) }
                withTimeout(300) { download.await() }
            }
        }
        assertTrue(File(dir, "assets").list().orEmpty().isEmpty())
    }
}
