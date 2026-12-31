package com.telpirion.compose.downloads

import android.content.Context
import com.ericmschmidt.classicsreader.reader.CatalogManifest
import com.ericmschmidt.classicsreader.reader.CatalogParser
import com.ericmschmidt.classicsreader.reader.CatalogSecurity
import com.ericmschmidt.classicsreader.reader.InstalledBookRecord
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/** Installed local EPUB pair with verified paths under `filesDir/books/<workId>/`. */
data class InstalledBook(
    val record: InstalledBookRecord,
    val originalPath: String,
    val translationPath: String,
)

/**
 * Manages downloaded EPUB pairs under `filesDir/books/<workId>/` and cached `catalog.json`.
 *
 * Enforces strict work-ID/filename allowlists and canonical-path containment checks before touching
 * disk so manifest entries can never escape the app's private books directory.
 */
class BookStorage(context: Context) {
    private val appContext = context.applicationContext
    private val booksRoot: File = File(appContext.filesDir, BOOKS_DIR_NAME)
    private val cachedCatalogFile: File = File(appContext.filesDir, CACHED_CATALOG_FILENAME)
    private val lastRefreshFile: File = File(appContext.filesDir, LAST_REFRESH_FILENAME)

    fun bookDir(workId: String): File {
        require(CatalogSecurity.isSafeWorkId(workId)) { "Invalid workId: $workId" }
        val rootCanonical = booksRoot.canonicalFile
        val candidate = File(rootCanonical, workId).canonicalFile
        require(candidate.parentFile == rootCanonical) { "Path escapes books directory: $workId" }
        return candidate
    }

    fun bookFile(workId: String, filename: String): File {
        require(CatalogSecurity.isSafeEpubFilename(filename)) { "Invalid filename: $filename" }
        val dir = bookDir(workId)
        val candidate = File(dir, filename).canonicalFile
        require(candidate.parentFile == dir) { "Path escapes work directory: $filename" }
        return candidate
    }

    fun readBundledCatalog(assetName: String): CatalogManifest? = runCatching {
        appContext.assets.open(assetName).bufferedReader(Charsets.UTF_8).use { reader ->
            CatalogParser.parseManifest(reader.readText())
        }
    }.getOrNull()

    fun readCachedCatalog(): CatalogManifest? = runCatching {
        if (!cachedCatalogFile.isFile) return@runCatching null
        CatalogParser.parseManifest(cachedCatalogFile.readText(Charsets.UTF_8))
    }.getOrNull()

    fun writeCachedCatalog(rawJson: String) {
        val parent = cachedCatalogFile.parentFile ?: return
        if (!parent.exists()) parent.mkdirs()
        writeAtomically(cachedCatalogFile, rawJson.toByteArray(Charsets.UTF_8))
    }

    fun readLastCatalogRefreshTimeMs(): Long = runCatching {
        if (!lastRefreshFile.isFile) return@runCatching 0L
        lastRefreshFile.readText(Charsets.UTF_8).trim().toLongOrNull() ?: 0L
    }.getOrDefault(0L)

    fun writeLastCatalogRefreshTimeMs(timestampMs: Long) {
        val parent = lastRefreshFile.parentFile ?: return
        if (!parent.exists()) parent.mkdirs()
        writeAtomically(lastRefreshFile, timestampMs.toString().toByteArray(Charsets.UTF_8))
    }

    fun scanInstalled(): Map<String, InstalledBook> {
        if (!booksRoot.isDirectory) return emptyMap()
        val children = booksRoot.listFiles() ?: return emptyMap()
        val out = LinkedHashMap<String, InstalledBook>()
        for (dir in children) {
            if (!dir.isDirectory || !CatalogSecurity.isSafeWorkId(dir.name)) continue
            readInstalled(dir.name)?.let { out[dir.name] = it }
        }
        return out
    }

    fun readInstalled(workId: String): InstalledBook? = runCatching {
        val dir = bookDir(workId)
        val manifestFile = File(dir, MANIFEST_FILENAME)
        if (!manifestFile.isFile) return@runCatching null
        val record = CatalogParser.parseInstalled(manifestFile.readText(Charsets.UTF_8)) ?: return@runCatching null
        if (record.workId != workId) return@runCatching null
        val orig = bookFile(workId, record.originalFile)
        val trans = bookFile(workId, record.translationFile)
        if (!orig.isFile || !trans.isFile) return@runCatching null
        InstalledBook(
            record = record,
            originalPath = orig.absolutePath,
            translationPath = trans.absolutePath,
        )
    }.getOrNull()

    /** Atomically commits two verified `.tmp` EPUB files and their `manifest.json`. */
    fun commitDownloadedPair(
        workId: String,
        version: Int,
        originalFilename: String,
        originalTmp: File,
        originalSha256: String,
        translationFilename: String,
        translationTmp: File,
        translationSha256: String,
    ) {
        val dir = bookDir(workId)
        if (!dir.exists() && !dir.mkdirs()) {
            throw IOException("Unable to create directory for $workId")
        }
        val origDest = bookFile(workId, originalFilename)
        val transDest = bookFile(workId, translationFilename)
        replaceFile(originalTmp, origDest)
        replaceFile(translationTmp, transDest)

        val record = InstalledBookRecord(
            workId = workId,
            version = version,
            originalFile = originalFilename,
            translationFile = translationFilename,
            originalSha256 = originalSha256.lowercase(),
            translationSha256 = translationSha256.lowercase(),
        )
        val manifestFile = File(dir, MANIFEST_FILENAME)
        writeAtomically(manifestFile, CatalogParser.serializeInstalled(record).toByteArray(Charsets.UTF_8))
    }

    fun deleteBook(workId: String): Boolean = runCatching {
        val dir = bookDir(workId)
        if (!dir.exists()) return@runCatching true
        dir.deleteRecursively()
    }.getOrDefault(false)

    private fun replaceFile(tmp: File, dest: File) {
        if (dest.exists() && !dest.delete()) {
            throw IOException("Unable to replace ${dest.name}")
        }
        if (!tmp.renameTo(dest)) {
            throw IOException("Unable to move ${tmp.name} into place")
        }
    }

    private fun writeAtomically(dest: File, bytes: ByteArray) {
        val tmp = File(dest.parentFile, "${dest.name}.tmp")
        if (tmp.exists()) tmp.delete()
        try {
            FileOutputStream(tmp).use { out ->
                out.write(bytes)
                out.fd.sync()
            }
            replaceFile(tmp, dest)
        } catch (t: Throwable) {
            tmp.delete()
            throw t
        }
    }

    companion object {
        private const val BOOKS_DIR_NAME = "books"
        private const val MANIFEST_FILENAME = "manifest.json"
        private const val CACHED_CATALOG_FILENAME = "catalog_cache.json"
        private const val LAST_REFRESH_FILENAME = "catalog_last_refresh.txt"
    }
}
