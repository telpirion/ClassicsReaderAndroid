package com.ericmschmidt.classicsreader.data

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.os.Build
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.InputStream
import java.util.zip.GZIPInputStream
import kotlin.random.Random

/**
 * Android API 24+ SQLite dictionary backed by a gzipped database asset (`lewis.db.gz` or `ml.db.gz`).
 *
 * Extracts the asset atomically on first open (off the main thread, guarded by a [Mutex]), verifies
 * `schema_version` and app update timestamp so upgraded assets re-extract cleanly, and runs all
 * exact, prefix, partial-stem, slice, and TOC queries against `COLLATE BINARY` B-tree indexes.
 */
class SQLiteDictionaryDataSource(
    context: Context,
    private val assetName: String,
    private val isGreek: Boolean,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val random: Random = Random.Default,
) : DictionaryDataSource {

    private val appContext = context.applicationContext
    private val openMutex = Mutex()

    @Volatile
    private var database: SQLiteDatabase? = null

    @Volatile
    private var cachedMetadata: DictionaryMetadata? = null

    @Volatile
    private var cachedToc: List<TocPrefix>? = null

    override suspend fun getMetadata(): DictionaryMetadata = withContext(ioDispatcher) {
        cachedMetadata?.let { return@withContext it }
        val db = requireDatabase()
        readMetadata(db).also { cachedMetadata = it }
    }

    override suspend fun getEntryCount(): Int = getMetadata().entryCount

    override suspend fun getEntriesSlice(offset: Int, limit: Int): List<DictionaryIndexItem> =
        withContext(ioDispatcher) {
            if (limit <= 0) return@withContext emptyList()
            val safeOffset = offset.coerceAtLeast(0)
            val endExclusive = safeOffset.toLong() + limit.toLong()
            val db = requireDatabase()
            db.rawQuery(
                "SELECT id, sort_order, entry_key, headword, headword_normalized, prefix3 " +
                    "FROM entries WHERE sort_order >= ? AND sort_order < ? ORDER BY sort_order",
                arrayOf(safeOffset.toString(), endExclusive.toString()),
            ).use { cursor ->
                cursor.readIndexItems()
            }
        }

    override suspend fun getEntryBySortOrder(sortOrder: Int): DictionaryEntry? =
        withContext(ioDispatcher) {
            if (sortOrder < 0) return@withContext null
            val db = requireDatabase()
            db.rawQuery(
                "SELECT id, sort_order, entry_key, headword, headword_normalized, betacode, prefix3, body_html " +
                    "FROM entries WHERE sort_order = ? LIMIT 1",
                arrayOf(sortOrder.toString()),
            ).use { cursor ->
                if (cursor.moveToFirst()) cursor.readEntry() else null
            }
        }

    override suspend fun getEntryByKey(entryKey: String): DictionaryEntry? =
        withContext(ioDispatcher) {
            if (entryKey.isBlank()) return@withContext null
            val db = requireDatabase()
            db.rawQuery(
                "SELECT id, sort_order, entry_key, headword, headword_normalized, betacode, prefix3, body_html " +
                    "FROM entries WHERE entry_key = ? LIMIT 1",
                arrayOf(entryKey),
            ).use { cursor ->
                if (cursor.moveToFirst()) cursor.readEntry() else null
            }
        }

    override suspend fun getHomonyms(headwordNormalized: String): List<DictionaryEntry> =
        withContext(ioDispatcher) {
            if (headwordNormalized.isBlank()) return@withContext emptyList()
            val db = requireDatabase()
            db.rawQuery(
                "SELECT id, sort_order, entry_key, headword, headword_normalized, betacode, prefix3, body_html " +
                    "FROM entries WHERE headword_normalized = ? ORDER BY sort_order",
                arrayOf(headwordNormalized),
            ).use { cursor ->
                buildList {
                    while (cursor.moveToNext()) add(cursor.readEntry())
                }
            }
        }

    override suspend fun search(query: String, limit: Int): DictionarySearchOutcome =
        withContext(ioDispatcher) {
            val safeLimit = limit.coerceIn(1, MAX_SEARCH_LIMIT)
            when (val parsed = DictionaryQueryNormalizer.parse(query, isGreek = isGreek)) {
                ParsedDictionaryQuery.Empty -> DictionarySearchOutcome.Empty
                is ParsedDictionaryQuery.StemTooShort -> DictionarySearchOutcome.StemTooShort(
                    stem = parsed.stem,
                    minLength = DictionaryQueryNormalizer.MIN_STEM_LENGTH,
                )
                is ParsedDictionaryQuery.PartialStem -> {
                    val db = requireDatabase()
                    val column = if (parsed.betaCodeStem != null) "betacode" else "headword_normalized"
                    val key = parsed.lookupKey
                    val items = queryPrefix(db, column, key, safeLimit)
                    DictionarySearchOutcome.Results(
                        items = items,
                        isPartialStem = true,
                        normalizedQuery = key,
                    )
                }
                is ParsedDictionaryQuery.Term -> {
                    val db = requireDatabase()
                    val column = if (parsed.betaCode != null) "betacode" else "headword_normalized"
                    val key = parsed.lookupKey
                    val exact = queryExact(db, column, key, safeLimit)
                    val remaining = safeLimit - exact.size
                    val combined = if (remaining > 0) {
                        val seen = exact.mapTo(HashSet(exact.size)) { it.sortOrder }
                        val prefix = queryPrefix(db, column, key, safeLimit)
                        buildList(safeLimit) {
                            addAll(exact)
                            for (item in prefix) {
                                if (seen.add(item.sortOrder)) {
                                    add(item)
                                    if (size >= safeLimit) break
                                }
                            }
                        }
                    } else {
                        exact
                    }
                    DictionarySearchOutcome.Results(
                        items = combined,
                        isPartialStem = false,
                        normalizedQuery = key,
                    )
                }
            }
        }

    override suspend fun getRandomEntry(): DictionaryEntry? = withContext(ioDispatcher) {
        val count = getEntryCount()
        if (count <= 0) return@withContext null
        val sortOrder = random.nextInt(count)
        getEntryBySortOrder(sortOrder)
    }

    override suspend fun getTocPrefixes(): List<TocPrefix> = withContext(ioDispatcher) {
        cachedToc?.let { return@withContext it }
        val db = requireDatabase()
        db.rawQuery(
            "SELECT letter, prefix3, first_sort_order, entry_count " +
                "FROM toc_prefix ORDER BY first_sort_order",
            null,
        ).use { cursor ->
            buildList(cursor.count) {
                while (cursor.moveToNext()) {
                    add(
                        TocPrefix(
                            letter = cursor.getString(0),
                            prefix3 = cursor.getString(1),
                            firstSortOrder = cursor.getInt(2),
                            entryCount = cursor.getInt(3),
                        ),
                    )
                }
            }
        }.also { cachedToc = it }
    }

    override fun close() {
        val db = database
        database = null
        cachedMetadata = null
        cachedToc = null
        db?.close()
    }

    private suspend fun requireDatabase(): SQLiteDatabase {
        database?.takeIf { it.isOpen }?.let { return it }
        return openMutex.withLock {
            database?.takeIf { it.isOpen }?.let { return@withLock it }
            val opened = openOrExtract()
            database = opened
            opened
        }
    }

    private fun openOrExtract(): SQLiteDatabase {
        val dbFileName = assetName.removeSuffix(".gz").ifBlank { "dictionary.db" }
        val dbFile = appContext.getDatabasePath(dbFileName)
        val parent = dbFile.parentFile ?: appContext.filesDir
        val stampFile = File(parent, "$dbFileName.stamp")
        val expectedStamp = buildStamp()

        if (dbFile.exists() && stampFile.exists() && runCatching { stampFile.readText() }.getOrNull() == expectedStamp) {
            try {
                val existing = SQLiteDatabase.openDatabase(dbFile.path, null, SQLiteDatabase.OPEN_READONLY)
                val version = readSchemaVersion(existing)
                if (version == EXPECTED_SCHEMA_VERSION) {
                    return existing
                }
                existing.close()
            } catch (_: SQLiteException) {
                // Corrupted or incompatible cached DB; fall through and re-extract cleanly.
            }
        }

        extractAsset(dbFile, stampFile, expectedStamp)
        return SQLiteDatabase.openDatabase(dbFile.path, null, SQLiteDatabase.OPEN_READONLY).also { db ->
            val version = readSchemaVersion(db)
            check(version == EXPECTED_SCHEMA_VERSION) {
                "Unsupported dictionary schema_version=$version for $assetName (expected $EXPECTED_SCHEMA_VERSION)"
            }
        }
    }

    private fun extractAsset(dbFile: File, stampFile: File, expectedStamp: String) {
        val parent = dbFile.parentFile ?: appContext.filesDir
        if (!parent.exists()) parent.mkdirs()
        val tmpFile = File(parent, "${dbFile.name}.tmp")
        if (tmpFile.exists()) tmpFile.delete()
        try {
            openAssetStream().use { input ->
                FileOutputStream(tmpFile).use { output ->
                    val buffer = ByteArray(COPY_BUFFER_BYTES)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                    }
                    output.fd.sync()
                }
            }
            if (dbFile.exists() && !dbFile.delete()) {
                throw IllegalStateException("Could not replace existing dictionary database ${dbFile.name}")
            }
            if (!tmpFile.renameTo(dbFile)) {
                throw IllegalStateException("Could not move extracted dictionary database into place")
            }
            stampFile.writeText(expectedStamp)
        } catch (t: Throwable) {
            tmpFile.delete()
            throw t
        }
    }

    /**
     * Opens the bundled dictionary asset. AGP/aapt2 automatically strips `.gz` and re-deflates
     * gzipped database assets as `<name>.db` at build time, so we try the stripped name first and
     * inspect gzip magic bytes (`1F 8B`) to support both packaged forms seamlessly.
     */
    private fun openAssetStream(): InputStream {
        val stripped = assetName.removeSuffix(".gz")
        val raw = if (stripped != assetName) {
            try {
                appContext.assets.open(stripped)
            } catch (_: FileNotFoundException) {
                appContext.assets.open(assetName)
            }
        } else {
            appContext.assets.open(assetName)
        }
        return wrapIfGzipped(raw)
    }

    private fun buildStamp(): String {
        val updateTime = runCatching {
            val pm = appContext.packageManager
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(appContext.packageName, android.content.pm.PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(appContext.packageName, 0)
            }
            info.lastUpdateTime
        }.getOrDefault(0L)
        return "$EXPECTED_SCHEMA_VERSION:$assetName:$updateTime"
    }

    private fun readSchemaVersion(db: SQLiteDatabase): String? =
        db.rawQuery("SELECT value FROM metadata WHERE key = 'schema_version' LIMIT 1", null).use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }

    private fun readMetadata(db: SQLiteDatabase): DictionaryMetadata {
        val map = HashMap<String, String>()
        db.rawQuery("SELECT key, value FROM metadata", null).use { c ->
            while (c.moveToNext()) {
                map[c.getString(0)] = c.getString(1)
            }
        }
        return DictionaryMetadata(
            title = map["title"].orEmpty(),
            author = map["author"].orEmpty(),
            language = map["language"].orEmpty(),
            entryCount = map["entry_count"]?.toIntOrNull() ?: 0,
            prefixCount = map["prefix_count"]?.toIntOrNull() ?: 0,
        )
    }

    private fun queryExact(
        db: SQLiteDatabase,
        column: String,
        key: String,
        limit: Int,
    ): List<DictionaryIndexItem> = db.rawQuery(
        "SELECT id, sort_order, entry_key, headword, headword_normalized, prefix3 " +
            "FROM entries WHERE $column = ? ORDER BY sort_order LIMIT ?",
        arrayOf(key, limit.toString()),
    ).use { it.readIndexItems() }

    private fun queryPrefix(
        db: SQLiteDatabase,
        column: String,
        prefix: String,
        limit: Int,
    ): List<DictionaryIndexItem> {
        val upper = DictionaryQueryNormalizer.prefixUpperBound(prefix)
        return db.rawQuery(
            "SELECT id, sort_order, entry_key, headword, headword_normalized, prefix3 " +
                "FROM entries WHERE $column >= ? AND $column < ? ORDER BY sort_order, headword_normalized LIMIT ?",
            arrayOf(prefix, upper, limit.toString()),
        ).use { it.readIndexItems() }
    }

    private fun Cursor.readIndexItems(): List<DictionaryIndexItem> = buildList(count) {
        while (moveToNext()) {
            add(
                DictionaryIndexItem(
                    id = getLong(0),
                    sortOrder = getInt(1),
                    entryKey = getString(2),
                    headword = getString(3),
                    headwordNormalized = getString(4),
                    prefix3 = getString(5),
                ),
            )
        }
    }

    private fun Cursor.readEntry(): DictionaryEntry = DictionaryEntry(
        id = getLong(0),
        sortOrder = getInt(1),
        entryKey = getString(2),
        headword = getString(3),
        headwordNormalized = getString(4),
        betacode = if (isNull(5)) null else getString(5),
        prefix3 = getString(6),
        bodyHtml = getString(7),
    )

    companion object {
        const val EXPECTED_SCHEMA_VERSION = "1"
        private const val COPY_BUFFER_BYTES = 16 * 1024
        private const val MAX_SEARCH_LIMIT = 500
        private const val GZIP_MAGIC_0 = 0x1F
        private const val GZIP_MAGIC_1 = 0x8B

        internal fun wrapIfGzipped(stream: InputStream): InputStream {
            val buffered = BufferedInputStream(stream, COPY_BUFFER_BYTES)
            buffered.mark(2)
            val b0 = buffered.read()
            val b1 = buffered.read()
            buffered.reset()
            return if (b0 == GZIP_MAGIC_0 && b1 == GZIP_MAGIC_1) {
                GZIPInputStream(buffered, COPY_BUFFER_BYTES)
            } else {
                buffered
            }
        }
    }
}
