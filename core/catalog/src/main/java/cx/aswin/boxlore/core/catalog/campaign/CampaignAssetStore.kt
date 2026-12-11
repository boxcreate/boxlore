package cx.aswin.boxlore.core.catalog.campaign

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Campaign files stored by content in [directory] (`noBackupFilesDir/campaign/assets`), named
 * `<sha256>.<ext>`, so a spec whose text changed downloads nothing again. Only verified files are
 * added ([CampaignAssetFetcher] checks size and hash before [add]).
 */
class CampaignAssetStore(private val directory: File) {
    /** The stored file for [asset] when its kind and size match, else null. */
    fun fileFor(asset: CampaignAsset): File? =
        asset.kind.contentTypes.mapNotNull { EXTENSIONS[it] }.asSequence()
            .map { File(directory, "${asset.sha256}.$it") }
            .firstOrNull { it.isFile && it.length() == asset.bytes.toLong() }

    fun has(asset: CampaignAsset): Boolean = fileFor(asset) != null

    /** A fresh temporary file for a download; [add] moves it into place. */
    fun newTempFile(): File {
        directory.mkdirs()
        return File.createTempFile("download", ".tmp", directory)
    }

    /** Moves the verified [temp] into place as [sha256] with the extension for [contentType]. */
    fun add(temp: File, sha256: String, contentType: String): File {
        val target = File(directory, "$sha256.${EXTENSIONS[contentType] ?: "bin"}")
        Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        return target
    }

    /** Deletes every file (and leftover download) whose hash is not in [keep]. */
    fun retainOnly(keep: Set<String>) {
        directory.listFiles()?.forEach { file ->
            if (file.name.substringBefore('.') !in keep) runCatching { Files.deleteIfExists(file.toPath()) }
        }
    }

    companion object {
        /** The stable folder inside `noBackupFilesDir/campaign`. */
        const val DIRECTORY = "assets"

        private val EXTENSIONS = mapOf("image/webp" to "webp", "image/png" to "png", "application/json" to "json")
    }
}
