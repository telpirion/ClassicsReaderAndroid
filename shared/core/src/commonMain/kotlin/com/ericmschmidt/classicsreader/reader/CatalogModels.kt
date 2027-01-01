package com.ericmschmidt.classicsreader.reader

import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/** Metadata for a single EPUB file listed in `catalog.json` (shared across Android, Desktop, and iOS). */
data class CatalogFile(
    val file: String,
    val sizeBytes: Long,
    val sha256: String,
    val url: String? = null,
) {
    val filename: String get() = file.substringAfterLast('/')
}

/** Manifest entry describing a classical work pair (original + translation) in `catalog.json`. */
data class CatalogWork(
    val id: String,
    val version: Int,
    val bundled: Boolean,
    val workType: String,
    val title: String,
    val author: String,
    val englishTitle: String,
    val englishAuthor: String,
    val editor: String = "",
    val translator: String = "",
    val cover: String = "",
    val sourceLang: String = "",
    val description: String = "",
    val original: CatalogFile,
    val translation: CatalogFile,
) {
    val totalSizeBytes: Long get() = (original.sizeBytes.coerceAtLeast(0L)) + (translation.sizeBytes.coerceAtLeast(0L))
}

/** Parsed representation of `catalog.json` (bundled offline baseline or cached HTTPS refresh). */
data class CatalogManifest(
    val catalogVersion: Int,
    val app: String,
    val baseUrl: String = "",
    val flatAssets: Boolean = true,
    val works: List<CatalogWork> = emptyList(),
) {
    val worksById: Map<String, CatalogWork> by lazy { works.associateBy { it.id } }
}

/** Metadata written atomically to `<booksDir>/<workId>/manifest.json` once a pair verifies. */
data class InstalledBookRecord(
    val workId: String,
    val version: Int,
    val originalFile: String,
    val translationFile: String,
    val originalSha256: String,
    val translationSha256: String,
)

/** Per-work availability and download lifecycle state shared across all platforms. */
sealed interface BookDownloadState {
    data object Bundled : BookDownloadState

    data class Available(val sizeBytes: Long) : BookDownloadState

    data class Downloading(val progress: Float?) : BookDownloadState

    data class Downloaded(
        val version: Int,
        val originalPath: String,
        val translationPath: String,
    ) : BookDownloadState

    data class UpdateAvailable(
        val installedVersion: Int,
        val latestVersion: Int,
        val sizeBytes: Long,
        val originalPath: String,
        val translationPath: String,
    ) : BookDownloadState

    data class Failed(
        val message: String,
        val sizeBytes: Long,
    ) : BookDownloadState
}

/** Platform-agnostic download manager contract (WorkManager on Android, Ktor on Desktop/iOS). */
interface BookDownloadManager {
    val downloadStates: StateFlow<Map<String, BookDownloadState>>
    fun enqueueDownload(workId: String)
    fun cancelDownload(workId: String)
    fun deleteDownload(workId: String)
    suspend fun refreshCatalog(): Result<Unit>
}

/** Validation and safe URL resolution for remote catalog manifests and EPUB downloads. */
object CatalogSecurity {
    private val safeWorkIdRegex = Regex("^[A-Za-z0-9_-]{1,64}$")
    private val safeEpubFilenameRegex = Regex("^[A-Za-z0-9_.-]{1,128}\\.epub$")
    private val sha256HexRegex = Regex("^[0-9a-f]{64}$")

    fun isSafeWorkId(workId: String): Boolean = safeWorkIdRegex.matches(workId)

    fun isSafeEpubFilename(filename: String): Boolean =
        safeEpubFilenameRegex.matches(filename) && !filename.contains("..") && !filename.startsWith('.')

    fun isSafeHttpsUrl(url: String?): Boolean {
        val trimmed = url?.trim().orEmpty()
        if (!trimmed.startsWith("https://", ignoreCase = true)) return false
        val rest = trimmed.substring(8)
        if (rest.isEmpty() || rest.startsWith('/') || rest.startsWith('@')) return false
        val authority = rest.substringBefore('/').substringBefore('?').substringBefore('#')
        if (authority.isEmpty() || authority.contains('@') || authority.any { it.isWhitespace() }) return false
        return true
    }

    fun isValidSha256(hex: String?): Boolean =
        hex != null && sha256HexRegex.matches(hex.trim().lowercase())

    fun resolveDownloadUrl(manifest: CatalogManifest, file: CatalogFile): String? {
        if (!isSafeEpubFilename(file.filename)) return null
        val explicit = file.url?.trim()?.takeIf { it.isNotEmpty() }
        if (explicit != null) {
            return explicit.takeIf { isSafeHttpsUrl(it) }
        }
        val base = manifest.baseUrl.trim().trimEnd('/')
        if (!isSafeHttpsUrl(base)) return null
        val relPath = if (manifest.flatAssets) {
            file.filename
        } else {
            val cleaned = file.file.trimStart('/')
            if (cleaned.contains("..") || cleaned.contains('\\') || cleaned.isEmpty()) return null
            cleaned
        }
        return "$base/$relPath"
    }
}

/** Pure-Kotlin JSON parser/serializer for `catalog.json` and local `manifest.json` (no reflection). */
object CatalogParser {
    private val json = Json { ignoreUnknownKeys = true }

    fun parseManifest(rawJson: String): CatalogManifest? {
        if (rawJson.isBlank()) return null
        val root = runCatching { json.parseToJsonElement(rawJson) as? JsonObject }.getOrNull() ?: return null
        val version = root.int("catalogVersion") ?: return null
        val app = root.str("app")?.takeIf { it.isNotBlank() } ?: return null
        val baseUrl = root.str("baseUrl").orEmpty().trim()
        val flatAssets = root.bool("flatAssets") ?: true
        val worksArray = root["works"] as? JsonArray ?: return null
        val works = ArrayList<CatalogWork>(worksArray.size)
        for (el in worksArray) {
            val obj = el as? JsonObject ?: continue
            parseWork(obj)?.let { works.add(it) }
        }
        if (works.isEmpty()) return null
        return CatalogManifest(
            catalogVersion = version,
            app = app,
            baseUrl = baseUrl,
            flatAssets = flatAssets,
            works = works,
        )
    }

    private fun parseWork(obj: JsonObject): CatalogWork? {
        val id = obj.str("id")?.trim().orEmpty()
        if (!CatalogSecurity.isSafeWorkId(id)) return null
        val version = obj.int("version")?.takeIf { it >= 1 } ?: 1
        val bundled = obj.bool("bundled") ?: false
        val title = obj.str("title").orEmpty()
        if (title.isBlank()) return null
        val original = (obj["original"] as? JsonObject)?.let(::parseFile) ?: return null
        val translation = (obj["translation"] as? JsonObject)?.let(::parseFile) ?: return null
        return CatalogWork(
            id = id,
            version = version,
            bundled = bundled,
            workType = obj.str("workType") ?: "prose",
            title = title,
            author = obj.str("author").orEmpty(),
            englishTitle = obj.str("englishTitle").orEmpty().ifBlank { title },
            englishAuthor = obj.str("englishAuthor").orEmpty().ifBlank { obj.str("author").orEmpty() },
            editor = obj.str("editor").orEmpty(),
            translator = obj.str("translator").orEmpty(),
            cover = obj.str("cover").orEmpty(),
            sourceLang = obj.str("sourceLang").orEmpty(),
            description = obj.str("description").orEmpty(),
            original = original,
            translation = translation,
        )
    }

    private fun parseFile(obj: JsonObject): CatalogFile? {
        val file = obj.str("file")?.trim().orEmpty()
        if (file.isEmpty() || !CatalogSecurity.isSafeEpubFilename(file.substringAfterLast('/'))) return null
        val sizeBytes = obj.long("sizeBytes")?.takeIf { it >= 0L } ?: 0L
        val sha256 = obj.str("sha256")?.trim()?.lowercase().orEmpty()
        if (!CatalogSecurity.isValidSha256(sha256)) return null
        val url = obj.str("url")?.trim()?.takeIf { it.isNotEmpty() }
        return CatalogFile(file = file, sizeBytes = sizeBytes, sha256 = sha256, url = url)
    }

    fun parseInstalled(rawJson: String): InstalledBookRecord? {
        if (rawJson.isBlank()) return null
        val obj = runCatching { json.parseToJsonElement(rawJson) as? JsonObject }.getOrNull() ?: return null
        val workId = obj.str("workId").orEmpty()
        if (!CatalogSecurity.isSafeWorkId(workId)) return null
        val version = obj.int("version")?.takeIf { it >= 1 } ?: return null
        val origFile = obj.str("originalFile").orEmpty()
        val transFile = obj.str("translationFile").orEmpty()
        if (!CatalogSecurity.isSafeEpubFilename(origFile) || !CatalogSecurity.isSafeEpubFilename(transFile)) return null
        val origSha = obj.str("originalSha256")?.lowercase().orEmpty()
        val transSha = obj.str("translationSha256")?.lowercase().orEmpty()
        if (!CatalogSecurity.isValidSha256(origSha) || !CatalogSecurity.isValidSha256(transSha)) return null
        return InstalledBookRecord(
            workId = workId,
            version = version,
            originalFile = origFile,
            translationFile = transFile,
            originalSha256 = origSha,
            translationSha256 = transSha,
        )
    }

    fun serializeInstalled(record: InstalledBookRecord): String = buildJsonObject {
        put("workId", record.workId)
        put("version", record.version)
        put("originalFile", record.originalFile)
        put("translationFile", record.translationFile)
        put("originalSha256", record.originalSha256.lowercase())
        put("translationSha256", record.translationSha256.lowercase())
    }.toString()

    private fun JsonObject.str(key: String): String? = runCatching { this[key]?.jsonPrimitive?.contentOrNull }.getOrNull()
    private fun JsonObject.int(key: String): Int? = runCatching { this[key]?.jsonPrimitive?.intOrNull }.getOrNull()
    private fun JsonObject.long(key: String): Long? = runCatching { this[key]?.jsonPrimitive?.longOrNull }.getOrNull()
    private fun JsonObject.bool(key: String): Boolean? = runCatching { this[key]?.jsonPrimitive?.booleanOrNull }.getOrNull()
}

/** Pure state resolution helper mapping catalog + local storage + active worker progress to UI state. */
object BookStateResolver {
    fun resolve(
        isBundled: Boolean,
        catalogWork: CatalogWork?,
        installed: InstalledBookRecord?,
        installedPaths: Pair<String, String>?,
        isDownloading: Boolean,
        downloadProgress: Float?,
        failureMessage: String?,
    ): BookDownloadState {
        if (isBundled) return BookDownloadState.Bundled
        val sizeBytes = catalogWork?.totalSizeBytes ?: 0L
        if (isDownloading) {
            return BookDownloadState.Downloading(progress = downloadProgress?.coerceIn(0f, 1f))
        }
        if (installed != null && installedPaths != null) {
            val latestVersion = catalogWork?.version ?: installed.version
            return if (latestVersion > installed.version) {
                BookDownloadState.UpdateAvailable(
                    installedVersion = installed.version,
                    latestVersion = latestVersion,
                    sizeBytes = sizeBytes,
                    originalPath = installedPaths.first,
                    translationPath = installedPaths.second,
                )
            } else {
                BookDownloadState.Downloaded(
                    version = installed.version,
                    originalPath = installedPaths.first,
                    translationPath = installedPaths.second,
                )
            }
        }
        if (!failureMessage.isNullOrBlank()) {
            return BookDownloadState.Failed(message = failureMessage, sizeBytes = sizeBytes)
        }
        return BookDownloadState.Available(sizeBytes = sizeBytes)
    }
}

/** Foreground startup refresh throttling policy (defaults to 6 hours; never runs in background). */
object CatalogRefreshPolicy {
    const val DEFAULT_COOLDOWN_MS: Long = 6L * 60L * 60L * 1000L

    fun shouldAutoRefresh(
        lastRefreshedAtMs: Long,
        nowMs: Long,
        cooldownMs: Long = DEFAULT_COOLDOWN_MS,
    ): Boolean {
        if (lastRefreshedAtMs <= 0L) return true
        val elapsed = nowMs - lastRefreshedAtMs
        return elapsed < 0L || elapsed >= cooldownMs
    }
}

/** Platform-neutral book descriptor used by shared KMP UI (Desktop, iOS, and future XR). */
data class SharedWorkItem(
    val id: String,
    val title: String,
    val author: String,
    val englishTitle: String = title,
    val englishAuthor: String = author,
    val editor: String = "",
    val translator: String = "",
    val description: String = "",
    val coverKey: String = "",
    val workType: String = "prose",
    val epubAsset: String = "",
    val englishEpubAsset: String = "",
    val isBundled: Boolean = true,
) {
    fun resolveSource(isTranslation: Boolean): ReaderSource? {
        val path = if (isTranslation) englishEpubAsset else epubAsset
        if (path.isBlank()) return null
        return if (path.startsWith("/") || (path.length > 2 && path[1] == ':')) {
            ReaderSource.LocalFile(path)
        } else {
            ReaderSource.BundledAsset(path)
        }
    }
}

/** Generic partitioned browse list (on-device works first, available-to-download works below). */
data class PartitionedWorks<T>(
    val onDevice: List<T>,
    val availableToDownload: List<T>,
)

object GenericWorkPartitioner {
    fun <T> partition(
        works: List<T>,
        downloadStates: Map<String, BookDownloadState>,
        idOf: (T) -> String,
        isBundledOf: (T) -> Boolean,
    ): PartitionedWorks<T> {
        val onDevice = ArrayList<T>(works.size)
        val available = ArrayList<T>()
        for (work in works) {
            val state = downloadStates[idOf(work)]
            val local = when (state) {
                BookDownloadState.Bundled,
                is BookDownloadState.Downloaded,
                is BookDownloadState.UpdateAvailable,
                -> true
                is BookDownloadState.Available,
                is BookDownloadState.Downloading,
                is BookDownloadState.Failed,
                -> false
                null -> isBundledOf(work)
            }
            if (local) onDevice.add(work) else available.add(work)
        }
        return PartitionedWorks(onDevice = onDevice, availableToDownload = available)
    }
}

/** Human-readable decimal byte formatter (e.g. `"305 KB"`, `"1.2 MB"`). */
object BookSizeFormatter {
    fun format(bytes: Long): String {
        if (bytes <= 0L) return ""
        return when {
            bytes < 1_000L -> "$bytes B"
            bytes < 1_000_000L -> "${(bytes + 500L) / 1_000L} KB"
            else -> {
                val tenths = (bytes + 50_000L) / 100_000L
                val whole = tenths / 10L
                val frac = tenths % 10L
                if (frac == 0L) "$whole MB" else "$whole.$frac MB"
            }
        }
    }
}
