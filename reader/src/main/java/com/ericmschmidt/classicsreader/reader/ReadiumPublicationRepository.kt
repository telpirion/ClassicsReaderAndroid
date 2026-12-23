package com.ericmschmidt.classicsreader.reader

import android.content.Context
import android.os.Build
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.readium.r2.shared.publication.Link
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.publication.services.positions
import kotlin.math.roundToInt
import org.readium.r2.shared.util.asset.AssetRetriever
import org.readium.r2.shared.util.getOrElse
import org.readium.r2.shared.util.http.DefaultHttpClient
import org.readium.r2.streamer.PublicationOpener
import org.readium.r2.streamer.parser.DefaultPublicationParser
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipFile

/** Readium-backed [OpenedPublication] retaining the underlying [Publication] for [EpubNavigatorFragment]. */
class ReadiumOpenedPublication(
    val publication: Publication,
    val positions: List<Locator>,
    override val sections: Map<String, String>,
) : OpenedPublication {
    override val totalPositions: Int = positions.size
    override val title: String = publication.metadata.title ?: ""
    override val author: String = publication.metadata.authors.joinToString(", ") { it.name }
    override val chapterFilenames: List<String> =
        publication.readingOrder.map { it.href.toString().substringBefore('#').substringAfterLast('/') }
    override val tableOfContents: List<ReaderTocItem> =
        mapTocLinks(publication.tableOfContents, depth = 0)

    fun findLinkByFilename(filename: String): Link? {
        val target = filename.substringBefore('#').substringAfterLast('/')
        return publication.readingOrder.firstOrNull {
            it.href.toString().substringBefore('#').substringAfterLast('/') == target
        }
    }

    fun locatorForPosition(position: Int): Locator? {
        if (positions.isEmpty()) return null
        val index = (position - 1).coerceIn(0, positions.lastIndex)
        return positions[index]
    }

    fun locatorForTotalProgression(progression: Double): Locator? {
        val clamped = progression.coerceIn(0.0, 1.0)
        if (positions.isNotEmpty()) {
            val index = (positions.lastIndex * clamped).roundToInt().coerceIn(0, positions.lastIndex)
            return positions[index]
        }
        val order = publication.readingOrder
        if (order.isEmpty()) return null
        val scaled = clamped * order.size
        val chapterIdx = scaled.toInt().coerceIn(0, order.lastIndex)
        val chapterProg = (scaled - chapterIdx).coerceIn(0.0, 1.0)
        return publication.locatorFromLink(order[chapterIdx])?.copyWithLocations(
            progression = chapterProg,
            position = null,
            totalProgression = null,
        )
    }

    override fun close() {
        publication.close()
    }

    private companion object {
        fun mapTocLinks(links: List<Link>, depth: Int): List<ReaderTocItem> = links.map { link ->
            ReaderTocItem(
                title = link.title?.ifBlank { null }
                    ?: link.href.toString().substringAfterLast('/'),
                href = link.href.toString(),
                depth = depth,
                children = mapTocLinks(link.children, depth + 1),
            )
        }
    }
}

/**
 * [PublicationRepository] powered by Readium Kotlin Toolkit 3.4.0.
 *
 * Bundled EPUBs under `assets/` are copied atomically into `filesDir/epub_cache/` (keyed by app
 * `lastUpdateTime` so updated builds refresh cleanly); downloaded `LocalFile` EPUBs (Phase 7) are
 * opened directly from disk without copying.
 */
class ReadiumPublicationRepository(
    context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : PublicationRepository {

    private val appContext = context.applicationContext
    private val copyMutex = Mutex()
    private val httpClient by lazy { DefaultHttpClient() }
    private val assetRetriever by lazy { AssetRetriever(appContext.contentResolver, httpClient) }
    private val publicationOpener by lazy {
        PublicationOpener(
            publicationParser = DefaultPublicationParser(
                context = appContext,
                httpClient = httpClient,
                assetRetriever = assetRetriever,
                pdfFactory = null,
            ),
        )
    }

    override suspend fun open(source: ReaderSource, loadSections: Boolean): ReadiumOpenedPublication =
        withContext(ioDispatcher) {
            val file = resolveFile(source)
            val asset = assetRetriever.retrieve(file).getOrElse { error ->
                throw IllegalStateException("Failed to retrieve ${source.cacheKey}: ${error.message}")
            }
            val publication = publicationOpener.open(asset, allowUserInteraction = false).getOrElse { error ->
                asset.close()
                throw IllegalStateException("Failed to open ${source.cacheKey}: ${error.message}")
            }
            val positions = runCatching { publication.positions() }.getOrDefault(emptyList())
            val sections = if (loadSections) readSectionsJson(file) else emptyMap()
            ReadiumOpenedPublication(
                publication = publication,
                positions = positions,
                sections = sections,
            )
        }

    override suspend fun loadAnchorIndex(source: ReaderSource): AnchorIndex = withContext(ioDispatcher) {
        val file = resolveFile(source)
        runCatching {
            ZipFile(file).use { zip ->
                val chapters = HashMap<String, String>()
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    val name = entry.name
                    if (!entry.isDirectory && name.startsWith("OEBPS/text/") && name.endsWith(".xhtml")) {
                        val filename = name.substringAfterLast('/')
                        chapters[filename] = zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).use { it.readText() }
                    }
                }
                AnchorSyncHelper.buildIndex(chapters)
            }
        }.getOrDefault(AnchorIndex.EMPTY)
    }

    private suspend fun resolveFile(source: ReaderSource): File = when (source) {
        is ReaderSource.LocalFile -> File(source.absolutePath)
        is ReaderSource.BundledAsset -> ensureAssetCached(source.assetPath)
    }

    private suspend fun ensureAssetCached(assetPath: String): File = copyMutex.withLock {
        val cacheDir = File(appContext.filesDir, CACHE_DIR_NAME)
        val safeName = assetPath.replace('/', '_')
        val target = File(cacheDir, safeName)
        val stamp = File(cacheDir, "$safeName.stamp")
        val expectedStamp = "$assetPath:${appUpdateTime()}"

        if (target.exists() && stamp.exists() && runCatching { stamp.readText() }.getOrNull() == expectedStamp) {
            return@withLock target
        }

        if (!cacheDir.exists()) cacheDir.mkdirs()
        val tmp = File(cacheDir, "$safeName.tmp")
        if (tmp.exists()) tmp.delete()
        try {
            appContext.assets.open(assetPath).use { input ->
                FileOutputStream(tmp).use { output ->
                    val buf = ByteArray(COPY_BUFFER_BYTES)
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        output.write(buf, 0, read)
                    }
                    output.fd.sync()
                }
            }
            if (target.exists() && !target.delete()) {
                throw IllegalStateException("Could not replace cached EPUB $safeName")
            }
            if (!tmp.renameTo(target)) {
                throw IllegalStateException("Could not move cached EPUB $safeName into place")
            }
            stamp.writeText(expectedStamp)
            target
        } catch (t: Throwable) {
            tmp.delete()
            throw t
        }
    }

    private fun readSectionsJson(file: File): Map<String, String> = runCatching {
        ZipFile(file).use { zip ->
            val entry = zip.getEntry("OEBPS/sections.json") ?: return@runCatching emptyMap()
            val text = zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).use { it.readText() }
            GrammarSectionIndex.parse(text)
        }
    }.getOrDefault(emptyMap())

    private fun appUpdateTime(): Long = runCatching {
        val pm = appContext.packageManager
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(appContext.packageName, android.content.pm.PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(appContext.packageName, 0)
        }
        info.lastUpdateTime
    }.getOrDefault(0L)

    companion object {
        private const val CACHE_DIR_NAME = "epub_cache"
        private const val COPY_BUFFER_BYTES = 16 * 1024
    }
}
