package com.ericmschmidt.classicsreader.desktop

import com.ericmschmidt.classicsreader.reader.BookDownloadManager
import com.ericmschmidt.classicsreader.reader.BookDownloadState
import com.ericmschmidt.classicsreader.reader.BookStateResolver
import com.ericmschmidt.classicsreader.reader.CatalogManifest
import com.ericmschmidt.classicsreader.reader.CatalogParser
import com.ericmschmidt.classicsreader.reader.CatalogRefreshPolicy
import com.ericmschmidt.classicsreader.reader.CatalogSecurity
import com.ericmschmidt.classicsreader.reader.CatalogWork
import com.ericmschmidt.classicsreader.reader.InstalledBookRecord
import com.ericmschmidt.classicsreader.reader.SharedWorkItem
import io.ktor.client.HttpClient
import io.ktor.client.engine.java.Java
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.URI
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

data class DesktopInstalledBook(
    val record: InstalledBookRecord,
    val originalPath: String,
    val translationPath: String,
)

/** File storage for Desktop downloaded books and cached `catalog.json` manifests. */
class DesktopBookStorage(private val paths: DesktopAppPaths) {
    private val booksRoot: File get() = paths.booksDir
    private val cachedCatalogFile: File get() = File(paths.rootDir, "catalog_cached.json")
    private val lastRefreshFile: File get() = File(paths.rootDir, "catalog_last_refresh.txt")

    fun workDir(workId: String): File {
        require(CatalogSecurity.isSafeWorkId(workId)) { "Unsafe workId: $workId" }
        val dir = File(booksRoot, workId).canonicalFile
        val rootCanonical = booksRoot.canonicalFile
        require(dir.path.startsWith(rootCanonical.path + File.separator)) { "Path escapes books dir" }
        return dir
    }

    fun epubFile(workId: String, filename: String): File {
        require(CatalogSecurity.isSafeEpubFilename(filename)) { "Unsafe filename: $filename" }
        val dir = workDir(workId)
        val file = File(dir, filename).canonicalFile
        require(file.path.startsWith(dir.path + File.separator)) { "File escapes work dir" }
        return file
    }

    fun readCachedCatalog(): CatalogManifest? {
        if (!cachedCatalogFile.exists()) return null
        return runCatching { CatalogParser.parseManifest(cachedCatalogFile.readText(Charsets.UTF_8)) }.getOrNull()
    }

    fun writeCachedCatalog(rawJson: String) {
        paths.rootDir.mkdirs()
        val tmp = File(paths.rootDir, "${cachedCatalogFile.name}.tmp")
        tmp.writeText(rawJson, Charsets.UTF_8)
        if (cachedCatalogFile.exists()) cachedCatalogFile.delete()
        if (!tmp.renameTo(cachedCatalogFile)) {
            cachedCatalogFile.writeText(rawJson, Charsets.UTF_8)
            tmp.delete()
        }
    }

    fun readLastCatalogRefreshTimeMs(): Long {
        if (!lastRefreshFile.exists()) return 0L
        return runCatching { lastRefreshFile.readText(Charsets.UTF_8).trim().toLong() }.getOrDefault(0L)
    }

    fun writeLastCatalogRefreshTimeMs(epochMs: Long) {
        paths.rootDir.mkdirs()
        lastRefreshFile.writeText(epochMs.toString(), Charsets.UTF_8)
    }

    fun writeInstalledManifest(record: InstalledBookRecord) {
        val dir = workDir(record.workId).apply { mkdirs() }
        val manifestFile = File(dir, "manifest.json")
        val tmp = File(dir, "manifest.json.tmp")
        tmp.writeText(CatalogParser.serializeInstalled(record), Charsets.UTF_8)
        if (manifestFile.exists()) manifestFile.delete()
        if (!tmp.renameTo(manifestFile)) {
            manifestFile.writeText(CatalogParser.serializeInstalled(record), Charsets.UTF_8)
            tmp.delete()
        }
    }

    fun scanInstalled(): Map<String, DesktopInstalledBook> {
        if (!booksRoot.exists()) return emptyMap()
        val result = LinkedHashMap<String, DesktopInstalledBook>()
        for (child in booksRoot.listFiles().orEmpty()) {
            if (!child.isDirectory || !CatalogSecurity.isSafeWorkId(child.name)) continue
            val manifestFile = File(child, "manifest.json")
            if (!manifestFile.exists()) continue
            val record = runCatching {
                CatalogParser.parseInstalled(manifestFile.readText(Charsets.UTF_8))
            }.getOrNull() ?: continue
            if (record.workId != child.name) continue
            val orig = runCatching { epubFile(record.workId, record.originalFile) }.getOrNull() ?: continue
            val trans = runCatching { epubFile(record.workId, record.translationFile) }.getOrNull() ?: continue
            if (orig.isFile && trans.isFile) {
                result[record.workId] = DesktopInstalledBook(
                    record = record,
                    originalPath = orig.absolutePath,
                    translationPath = trans.absolutePath,
                )
            }
        }
        return result
    }

    fun deleteBook(workId: String) {
        if (!CatalogSecurity.isSafeWorkId(workId)) return
        val dir = workDir(workId)
        if (dir.exists()) dir.deleteRecursively()
    }
}

/**
 * Ktor-backed Desktop [BookDownloadManager] enforcing strict HTTPS-only redirects, size caps,
 * SHA-256 verification, atomic `.tmp` commits, and a foreground 6-hour startup refresh cooldown.
 */
class DesktopCatalogDownloadManager(
    private val paths: DesktopAppPaths,
    private val baseWorks: List<SharedWorkItem>,
    private val readBundledCatalogJson: () -> String?,
    private val remoteCatalogUrl: String?,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = System::currentTimeMillis,
    private val autoRefreshOnInit: Boolean = true,
) : BookDownloadManager {

    private val storage = DesktopBookStorage(paths)
    private val httpClient = HttpClient(Java) {
        followRedirects = false
    }

    private val _manifest = MutableStateFlow<CatalogManifest?>(null)
    private val _installed = MutableStateFlow<Map<String, DesktopInstalledBook>>(emptyMap())
    private val _progress = MutableStateFlow<Map<String, Float?>>(emptyMap())
    private val _failures = MutableStateFlow<Map<String, String>>(emptyMap())
    private val activeJobs = ConcurrentHashMap<String, Job>()

    private val _works = MutableStateFlow(baseWorks)
    val works: StateFlow<List<SharedWorkItem>> = _works.asStateFlow()

    private val _downloadStates = MutableStateFlow<Map<String, BookDownloadState>>(
        baseWorks.associate { it.id to if (it.isBundled) BookDownloadState.Bundled else BookDownloadState.Available(0L) },
    )
    override val downloadStates: StateFlow<Map<String, BookDownloadState>> = _downloadStates.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    init {
        scope.launch {
            val (chosen, installed, lastRefresh) = withContext(ioDispatcher) {
                val bundled = readBundledCatalogJson()?.let { CatalogParser.parseManifest(it) }
                val cached = storage.readCachedCatalog()
                Triple(chooseManifest(bundled, cached), storage.scanInstalled(), storage.readLastCatalogRefreshTimeMs())
            }
            _manifest.value = chosen
            _installed.value = installed
            recompute()

            if (autoRefreshOnInit && CatalogRefreshPolicy.shouldAutoRefresh(lastRefresh, clock())) {
                refreshCatalog()
            }
        }
    }

    override fun enqueueDownload(workId: String) {
        val manifest = _manifest.value ?: return
        val entry = manifest.worksById[workId] ?: return
        if (activeJobs[workId]?.isActive == true) return
        val origUrl = CatalogSecurity.resolveDownloadUrl(manifest, entry.original)
        val transUrl = CatalogSecurity.resolveDownloadUrl(manifest, entry.translation)
        if (origUrl == null || transUrl == null) {
            _failures.value = _failures.value + (workId to "No valid HTTPS download URL configured.")
            recompute()
            return
        }

        _failures.value = _failures.value - workId
        _progress.value = _progress.value + (workId to 0f)
        recompute()

        val job = scope.launch {
            try {
                withContext(ioDispatcher) {
                    val dir = storage.workDir(workId).apply { mkdirs() }
                    val origTarget = storage.epubFile(workId, entry.original.filename)
                    val transTarget = storage.epubFile(workId, entry.translation.filename)
                    val origTmp = File(dir, "${entry.original.filename}.tmp")
                    val transTmp = File(dir, "${entry.translation.filename}.tmp")
                    val totalBytes = (entry.original.sizeBytes + entry.translation.sizeBytes).coerceAtLeast(1L)
                    try {
                        downloadAndVerify(
                            url = origUrl,
                            destTmp = origTmp,
                            expectedSize = entry.original.sizeBytes,
                            expectedSha256 = entry.original.sha256,
                            onBytes = { read ->
                                _progress.value = _progress.value + (workId to (read.toFloat() / totalBytes).coerceIn(0f, 0.99f))
                                recompute()
                            },
                        )
                        downloadAndVerify(
                            url = transUrl,
                            destTmp = transTmp,
                            expectedSize = entry.translation.sizeBytes,
                            expectedSha256 = entry.translation.sha256,
                            onBytes = { read ->
                                val combined = entry.original.sizeBytes + read
                                _progress.value = _progress.value + (workId to (combined.toFloat() / totalBytes).coerceIn(0f, 0.99f))
                                recompute()
                            },
                        )
                        replaceAtomically(origTmp, origTarget)
                        replaceAtomically(transTmp, transTarget)
                        storage.writeInstalledManifest(
                            InstalledBookRecord(
                                workId = workId,
                                version = entry.version,
                                originalFile = entry.original.filename,
                                translationFile = entry.translation.filename,
                                originalSha256 = entry.original.sha256,
                                translationSha256 = entry.translation.sha256,
                            ),
                        )
                    } finally {
                        if (origTmp.exists()) origTmp.delete()
                        if (transTmp.exists()) transTmp.delete()
                    }
                }
                _installed.value = withContext(ioDispatcher) { storage.scanInstalled() }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _failures.value = _failures.value + (workId to (t.message ?: "Download failed."))
            } finally {
                activeJobs.remove(workId)
                _progress.value = _progress.value - workId
                recompute()
            }
        }
        activeJobs[workId] = job
    }

    override fun cancelDownload(workId: String) {
        activeJobs.remove(workId)?.cancel()
        _progress.value = _progress.value - workId
        recompute()
    }

    override fun deleteDownload(workId: String) {
        cancelDownload(workId)
        scope.launch {
            withContext(ioDispatcher) { storage.deleteBook(workId) }
            _installed.value = withContext(ioDispatcher) { storage.scanInstalled() }
            _failures.value = _failures.value - workId
            recompute()
        }
    }

    override suspend fun refreshCatalog(): Result<Unit> {
        val url = remoteCatalogUrl?.takeIf { CatalogSecurity.isSafeHttpsUrl(it) }
            ?: return Result.failure(IOException("No valid remote catalog URL configured."))
        if (_isRefreshing.value) return Result.success(Unit)
        _isRefreshing.value = true
        return try {
            val parsed = withContext(ioDispatcher) {
                val raw = fetchHttpsText(url)
                val manifest = CatalogParser.parseManifest(raw)
                    ?: throw IOException("Remote catalog could not be parsed.")
                val bundled = readBundledCatalogJson()?.let { CatalogParser.parseManifest(it) }
                if (bundled != null && manifest.app != bundled.app) {
                    throw IOException("Remote catalog app mismatch.")
                }
                storage.writeCachedCatalog(raw)
                storage.writeLastCatalogRefreshTimeMs(clock())
                chooseManifest(bundled, manifest) ?: manifest
            }
            _manifest.value = parsed
            recompute()
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            _isRefreshing.value = false
        }
    }

    fun close() {
        activeJobs.values.forEach { it.cancel() }
        httpClient.close()
    }

    private suspend fun fetchHttpsText(url: String): String {
        var current = url
        repeat(MAX_REDIRECTS + 1) {
            if (!CatalogSecurity.isSafeHttpsUrl(current)) {
                throw IOException("Blocked non-HTTPS URL: $current")
            }
            val response = httpClient.get(current) {
                header(HttpHeaders.UserAgent, USER_AGENT)
            }
            val code = response.status.value
            if (code in 301..308 && code != 304) {
                val location = response.headers[HttpHeaders.Location]
                    ?: throw IOException("Redirect without Location header")
                current = URI(current).resolve(location).toString()
                return@repeat
            }
            if (!response.status.isSuccess()) {
                throw IOException("HTTP $code fetching catalog")
            }
            val channel = response.bodyAsChannel()
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            var total = 0L
            while (true) {
                val n = channel.readAvailable(buf, 0, buf.size)
                if (n <= 0) break
                total += n
                if (total > MAX_MANIFEST_BYTES) throw IOException("Manifest exceeds size limit")
                out.write(buf, 0, n)
            }
            return out.toString(Charsets.UTF_8)
        }
        throw IOException("Too many redirects")
    }

    private suspend fun downloadAndVerify(
        url: String,
        destTmp: File,
        expectedSize: Long,
        expectedSha256: String,
        onBytes: (Long) -> Unit,
    ) {
        var current = url
        repeat(MAX_REDIRECTS + 1) {
            if (!CatalogSecurity.isSafeHttpsUrl(current)) {
                throw IOException("Blocked non-HTTPS URL: $current")
            }
            val response = httpClient.get(current) {
                header(HttpHeaders.UserAgent, USER_AGENT)
            }
            val code = response.status.value
            if (code in 301..308 && code != 304) {
                val location = response.headers[HttpHeaders.Location]
                    ?: throw IOException("Redirect without Location header")
                current = URI(current).resolve(location).toString()
                return@repeat
            }
            if (!response.status.isSuccess()) {
                throw IOException("HTTP $code downloading book")
            }
            val digest = MessageDigest.getInstance("SHA-256")
            val channel = response.bodyAsChannel()
            val buf = ByteArray(16 * 1024)
            var total = 0L
            FileOutputStream(destTmp).use { fos ->
                while (true) {
                    val n = channel.readAvailable(buf, 0, buf.size)
                    if (n <= 0) break
                    total += n
                    if (total > MAX_EPUB_BYTES) throw IOException("EPUB exceeds size limit")
                    digest.update(buf, 0, n)
                    fos.write(buf, 0, n)
                    onBytes(total)
                }
                fos.fd.sync()
            }
            if (expectedSize > 0 && total != expectedSize) {
                throw IOException("Size mismatch: expected $expectedSize bytes, got $total")
            }
            val actualHex = digest.digest().joinToString("") { "%02x".format(it) }
            val expectedBytes = hexToBytes(expectedSha256)
            val actualBytes = hexToBytes(actualHex)
            if (!MessageDigest.isEqual(expectedBytes, actualBytes)) {
                throw IOException("SHA-256 verification failed")
            }
            return
        }
        throw IOException("Too many redirects")
    }

    private fun replaceAtomically(tmp: File, target: File) {
        if (target.exists() && !target.delete()) {
            throw IOException("Failed to replace ${target.name}")
        }
        if (!tmp.renameTo(target)) {
            throw IOException("Failed to commit ${target.name}")
        }
    }

    private fun hexToBytes(hex: String): ByteArray {
        val clean = hex.trim().lowercase()
        return ByteArray(clean.length / 2) { i ->
            clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }

    private fun recompute() {
        val manifest = _manifest.value
        val installed = _installed.value
        val progressMap = _progress.value
        val failures = _failures.value

        val knownIds = baseWorks.mapTo(HashSet()) { it.id }
        val merged = ArrayList<SharedWorkItem>(baseWorks.size + (manifest?.works?.size ?: 0))
        val states = LinkedHashMap<String, BookDownloadState>()

        for (work in baseWorks) {
            val catWork = manifest?.worksById?.get(work.id)
            val state = resolveState(work.isBundled, work.id, catWork, installed[work.id], progressMap, failures[work.id])
            states[work.id] = state
            val enriched = if (work.description.isBlank() && !catWork?.description.isNullOrBlank()) {
                work.copy(description = catWork.description)
            } else {
                work
            }
            merged.add(applyPaths(enriched, state))
        }

        if (manifest != null) {
            for (catWork in manifest.works) {
                if (catWork.id in knownIds || catWork.bundled) continue
                val synthetic = catWork.toSharedWorkItem()
                val state = resolveState(false, catWork.id, catWork, installed[catWork.id], progressMap, failures[catWork.id])
                states[catWork.id] = state
                merged.add(applyPaths(synthetic, state))
            }
        }

        _works.value = merged
        _downloadStates.value = states
    }

    private fun resolveState(
        isBundled: Boolean,
        workId: String,
        catWork: CatalogWork?,
        installed: DesktopInstalledBook?,
        progressMap: Map<String, Float?>,
        failure: String?,
    ): BookDownloadState = BookStateResolver.resolve(
        isBundled = isBundled,
        catalogWork = catWork,
        installed = installed?.record,
        installedPaths = installed?.let { it.originalPath to it.translationPath },
        isDownloading = progressMap.containsKey(workId),
        downloadProgress = progressMap[workId],
        failureMessage = failure,
    )

    private fun applyPaths(work: SharedWorkItem, state: BookDownloadState): SharedWorkItem = when (state) {
        is BookDownloadState.Downloaded -> work.copy(
            epubAsset = state.originalPath,
            englishEpubAsset = state.translationPath,
        )
        is BookDownloadState.UpdateAvailable -> work.copy(
            epubAsset = state.originalPath,
            englishEpubAsset = state.translationPath,
        )
        is BookDownloadState.Bundled -> work
        else -> if (work.isBundled) work else work.copy(epubAsset = "", englishEpubAsset = "")
    }

    private fun CatalogWork.toSharedWorkItem(): SharedWorkItem = SharedWorkItem(
        id = id,
        title = title,
        author = author,
        englishTitle = englishTitle,
        englishAuthor = englishAuthor,
        editor = editor,
        translator = translator,
        description = description,
        coverKey = cover.removeSuffix(".webp").removeSuffix(".png"),
        workType = workType,
        epubAsset = "",
        englishEpubAsset = "",
        isBundled = false,
    )

    private fun chooseManifest(bundled: CatalogManifest?, cached: CatalogManifest?): CatalogManifest? {
        if (bundled == null) return cached
        if (cached == null || cached.app != bundled.app || cached.catalogVersion < bundled.catalogVersion) {
            return bundled
        }
        val bundledIds = bundled.works.filter { it.bundled }.mapTo(HashSet()) { it.id }
        val mergedWorks = cached.works.map { w ->
            if (w.id in bundledIds) w.copy(bundled = true) else w.copy(bundled = false)
        }
        val cachedIds = mergedWorks.mapTo(HashSet()) { it.id }
        val missingBundled = bundled.works.filter { it.bundled && it.id !in cachedIds }
        return cached.copy(works = mergedWorks + missingBundled)
    }

    companion object {
        private const val MAX_REDIRECTS = 5
        private const val MAX_MANIFEST_BYTES = 2L * 1024L * 1024L
        private const val MAX_EPUB_BYTES = 50L * 1024L * 1024L
        private const val USER_AGENT = "ClassicsReaderDesktop/3.2"
    }
}
