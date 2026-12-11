package cx.aswin.boxlore.core.catalog.campaign

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runInterruptible
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/** The outcome of fetching one campaign file. */
sealed interface CampaignFetchResult {
    data class Stored(val file: File) : CampaignFetchResult

    /** A network or server failure worth trying again later (counts as an attempt). */
    data class Failed(val cause: String) : CampaignFetchResult

    /** The file broke a rule (size, hash or type): the spec is rejected. */
    data class Rejected(val reason: CampaignRejectReason) : CampaignFetchResult
}

/** Fetches one verified campaign file into the [CampaignAssetStore]; replaced in tests. */
fun interface CampaignAssetSource {
    suspend fun fetch(asset: CampaignAsset, campaignId: String): CampaignFetchResult
}

/**
 * Downloads campaign files over a plain client (no boxlore API headers or session). Each body
 * streams into a temporary file with a hard cap at the declared size while its SHA-256 is computed;
 * the content type must match the file's kind. Redirects are followed by hand, at most
 * [MAX_REDIRECTS], and only to addresses the same rules allow. Cancelling the caller cancels the call.
 */
class CampaignAssetFetcher(
    private val store: CampaignAssetStore,
    clientFactory: () -> OkHttpClient = ::defaultClient,
    private val allowedHosts: Set<String> = CampaignUrlRules.ASSET_HOSTS,
) : CampaignAssetSource {
    /** Built on first download, never on the main thread at startup. */
    private val client: OkHttpClient by lazy(clientFactory)

    override suspend fun fetch(asset: CampaignAsset, campaignId: String): CampaignFetchResult {
        store.fileFor(asset)?.let { return CampaignFetchResult.Stored(it) }
        var url = asset.url
        repeat(MAX_REDIRECTS + 1) {
            if (!CampaignUrlRules.isAssetUrl(url, campaignId, allowedHosts)) return CampaignFetchResult.Failed("address not allowed")
            when (val step = request(url, asset)) {
                is Step.Redirect -> url = step.location
                is Step.Done -> return step.result
            }
        }
        return CampaignFetchResult.Failed("too many redirects")
    }

    private sealed interface Step {
        data class Redirect(val location: String) : Step

        data class Done(val result: CampaignFetchResult) : Step
    }

    /** One request, run as a blocking call on IO; a failure comes back as a result, never thrown. */
    private suspend fun request(url: String, asset: CampaignAsset): Step = coroutineScope {
        val call = client.newCall(Request.Builder().url(url).build())
        val answer =
            async(Dispatchers.IO) {
                try {
                    runInterruptible { execute(call, asset) }
                } catch (failed: IOException) {
                    Step.Done(CampaignFetchResult.Failed(failed.javaClass.simpleName))
                }
            }
        try {
            answer.await()
        } catch (cancelled: CancellationException) {
            call.cancel()
            throw cancelled
        }
    }

    private fun execute(call: Call, asset: CampaignAsset): Step =
        call.execute().use { response ->
            if (response.isRedirect) {
                val location =
                    response.header("Location")?.let { response.request.url.resolve(it)?.toString() }
                        ?: return Step.Done(CampaignFetchResult.Failed("bad redirect"))
                return Step.Redirect(location)
            }
            if (!response.isSuccessful) return Step.Done(CampaignFetchResult.Failed("HTTP ${response.code}"))
            Step.Done(save(response, asset))
        }

    private fun save(response: Response, asset: CampaignAsset): CampaignFetchResult {
        val contentType = response.header("Content-Type")?.substringBefore(';')?.trim()?.lowercase(java.util.Locale.ROOT)
        if (contentType == null || contentType !in asset.kind.contentTypes) return CampaignFetchResult.Rejected(CampaignRejectReason.ASSET_TYPE)
        val body = response.body ?: return CampaignFetchResult.Failed("empty body")
        if (body.contentLength() > asset.bytes) return CampaignFetchResult.Rejected(CampaignRejectReason.ASSET_SIZE)
        val temp = store.newTempFile()
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            val total = copyCapped(body.byteStream(), temp, digest, asset.bytes.toLong())
            return when {
                total != asset.bytes.toLong() -> CampaignFetchResult.Rejected(CampaignRejectReason.ASSET_SIZE)
                CampaignJson.hex(digest.digest()) != asset.sha256 -> CampaignFetchResult.Rejected(CampaignRejectReason.ASSET_HASH)
                else -> CampaignFetchResult.Stored(store.add(temp, asset.sha256, contentType))
            }
        } finally {
            // Best effort: a failed delete never replaces the result; the store's next retainOnly sweeps it.
            runCatching { Files.deleteIfExists(temp.toPath()) }
        }
    }

    /** Copies the body until it ends or passes [cap]; returns the bytes read (over [cap] means too long). */
    private fun copyCapped(input: java.io.InputStream, target: File, digest: MessageDigest, cap: Long): Long {
        var total = 0L
        val buffer = ByteArray(BUFFER_BYTES)
        target.outputStream().use { output ->
            var read = input.read(buffer)
            while (read >= 0 && total + read <= cap) {
                total += read
                digest.update(buffer, 0, read)
                output.write(buffer, 0, read)
                read = input.read(buffer)
            }
            if (read >= 0) total += read
        }
        return total
    }

    companion object {
        const val MAX_REDIRECTS = 2
        private const val TIMEOUT_MS = 20_000L
        private const val BUFFER_BYTES = 8 * 1024

        /** A plain client that never follows redirects on its own. */
        fun defaultClient(): OkHttpClient =
            OkHttpClient.Builder()
                .connectTimeout(TIMEOUT_MS, TimeUnit.MILLISECONDS)
                .readTimeout(TIMEOUT_MS, TimeUnit.MILLISECONDS)
                .callTimeout(TIMEOUT_MS * 2, TimeUnit.MILLISECONDS)
                .followRedirects(false)
                .followSslRedirects(false)
                .build()
    }
}
