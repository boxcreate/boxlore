package cx.aswin.boxlore.core.catalog

import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal const val CONTENT_CATALOG_JSON = "catalog_v3_json"
internal const val CONTENT_CATALOG_ETAG = "catalog_v3_etag"
internal const val CONTENT_CATALOG_FETCHED_AT = "catalog_v3_fetched_at"

internal fun PodcastRepository.readCachedContentCatalog(now: Long,): cx.aswin.boxlore.core.catalog.content.ContentCatalogSnapshot? {
    val json = contentCatalogPreferences.getString(CONTENT_CATALOG_JSON, null) ?: return null
    val fetchedAt = contentCatalogPreferences.getLong(CONTENT_CATALOG_FETCHED_AT, 0L)
    return runCatching {
        Gson().fromJson(
            json,
            cx.aswin.boxlore.core.network.model.ContentCatalogResponse::class.java,
        ).toContentCatalogSnapshot(fetchedAt.takeIf { it > 0L } ?: now)
    }.getOrNull()
}

/**
 * The saved content catalog while it is still current, read without the network; null when none is
 * saved or it has expired. [PodcastRepository.getContentCatalog] refreshes it.
 */
suspend fun PodcastRepository.cachedContentCatalog(): cx.aswin.boxlore.core.catalog.content.ContentCatalogSnapshot? = withContext(Dispatchers.IO) {
    val now = System.currentTimeMillis()
    readCachedContentCatalog(now)?.takeIf { it.isSupported(now) }
}
