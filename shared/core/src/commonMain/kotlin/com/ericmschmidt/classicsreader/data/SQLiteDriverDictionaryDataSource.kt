package com.ericmschmidt.classicsreader.data

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.SQLiteStatement
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.random.Random

/**
 * Multiplatform SQLite dictionary data source backed by `androidx.sqlite.SQLiteDriver`.
 *
 * Uses `BundledSQLiteDriver` on Desktop (Windows/macOS/Linux), `AndroidSQLiteDriver` on Android
 * (zero extra native `.so` size), and `NativeSQLiteDriver` on iOS, running identical `COLLATE BINARY`
 * B-tree queries across all platforms.
 */
class SQLiteDriverDictionaryDataSource(
    private val driver: SQLiteDriver,
    private val openDbPath: suspend () -> String,
    private val isGreek: Boolean,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val random: Random = Random.Default,
) : DictionaryDataSource {

    private val queryMutex = Mutex()
    private var connection: SQLiteConnection? = null
    private var cachedMetadata: DictionaryMetadata? = null
    private var cachedToc: List<TocPrefix>? = null

    override suspend fun getMetadata(): DictionaryMetadata = withContext(ioDispatcher) {
        cachedMetadata?.let { return@withContext it }
        queryMutex.withLock {
            cachedMetadata?.let { return@withLock it }
            val conn = requireConnectionLocked()
            readMetadata(conn).also { cachedMetadata = it }
        }
    }

    override suspend fun getEntryCount(): Int = getMetadata().entryCount

    override suspend fun getEntriesSlice(offset: Int, limit: Int): List<DictionaryIndexItem> =
        withContext(ioDispatcher) {
            if (limit <= 0) return@withContext emptyList()
            val safeOffset = offset.coerceAtLeast(0).toLong()
            val endExclusive = safeOffset + limit.toLong()
            queryMutex.withLock {
                val conn = requireConnectionLocked()
                conn.prepare(
                    "SELECT id, sort_order, entry_key, headword, headword_normalized, prefix3 " +
                        "FROM entries WHERE sort_order >= ? AND sort_order < ? ORDER BY sort_order",
                ).use { stmt ->
                    stmt.bindLong(1, safeOffset)
                    stmt.bindLong(2, endExclusive)
                    stmt.readIndexItems()
                }
            }
        }

    override suspend fun getEntryBySortOrder(sortOrder: Int): DictionaryEntry? =
        withContext(ioDispatcher) {
            if (sortOrder < 0) return@withContext null
            queryMutex.withLock {
                val conn = requireConnectionLocked()
                conn.prepare(
                    "SELECT id, sort_order, entry_key, headword, headword_normalized, betacode, prefix3, body_html " +
                        "FROM entries WHERE sort_order = ? LIMIT 1",
                ).use { stmt ->
                    stmt.bindLong(1, sortOrder.toLong())
                    if (stmt.step()) stmt.readEntry() else null
                }
            }
        }

    override suspend fun getEntryByKey(entryKey: String): DictionaryEntry? =
        withContext(ioDispatcher) {
            if (entryKey.isBlank()) return@withContext null
            queryMutex.withLock {
                val conn = requireConnectionLocked()
                conn.prepare(
                    "SELECT id, sort_order, entry_key, headword, headword_normalized, betacode, prefix3, body_html " +
                        "FROM entries WHERE entry_key = ? LIMIT 1",
                ).use { stmt ->
                    stmt.bindText(1, entryKey)
                    if (stmt.step()) stmt.readEntry() else null
                }
            }
        }

    override suspend fun getHomonyms(headwordNormalized: String): List<DictionaryEntry> =
        withContext(ioDispatcher) {
            if (headwordNormalized.isBlank()) return@withContext emptyList()
            queryMutex.withLock {
                val conn = requireConnectionLocked()
                conn.prepare(
                    "SELECT id, sort_order, entry_key, headword, headword_normalized, betacode, prefix3, body_html " +
                        "FROM entries WHERE headword_normalized = ? ORDER BY sort_order",
                ).use { stmt ->
                    stmt.bindText(1, headwordNormalized)
                    buildList {
                        while (stmt.step()) add(stmt.readEntry())
                    }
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
                    val column = if (parsed.betaCodeStem != null) "betacode" else "headword_normalized"
                    val key = parsed.lookupKey
                    val items = queryMutex.withLock {
                        queryPrefix(requireConnectionLocked(), column, key, safeLimit)
                    }
                    DictionarySearchOutcome.Results(
                        items = items,
                        isPartialStem = true,
                        normalizedQuery = key,
                    )
                }
                is ParsedDictionaryQuery.Term -> {
                    val column = if (parsed.betaCode != null) "betacode" else "headword_normalized"
                    val key = parsed.lookupKey
                    val combined = queryMutex.withLock {
                        val conn = requireConnectionLocked()
                        val exact = queryExact(conn, column, key, safeLimit)
                        if (exact.size >= safeLimit) {
                            exact
                        } else {
                            val seen = exact.mapTo(HashSet(exact.size)) { it.sortOrder }
                            val prefix = queryPrefix(conn, column, key, safeLimit)
                            buildList(safeLimit) {
                                addAll(exact)
                                for (item in prefix) {
                                    if (seen.add(item.sortOrder)) {
                                        add(item)
                                        if (size >= safeLimit) break
                                    }
                                }
                            }
                        }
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
        getEntryBySortOrder(random.nextInt(count))
    }

    override suspend fun getTocPrefixes(): List<TocPrefix> = withContext(ioDispatcher) {
        cachedToc?.let { return@withContext it }
        queryMutex.withLock {
            cachedToc?.let { return@withLock it }
            val conn = requireConnectionLocked()
            conn.prepare(
                "SELECT letter, prefix3, first_sort_order, entry_count " +
                    "FROM toc_prefix ORDER BY first_sort_order",
            ).use { stmt ->
                buildList {
                    while (stmt.step()) {
                        add(
                            TocPrefix(
                                letter = stmt.getText(0),
                                prefix3 = stmt.getText(1),
                                firstSortOrder = stmt.getLong(2).toInt(),
                                entryCount = stmt.getLong(3).toInt(),
                            ),
                        )
                    }
                }
            }.also { cachedToc = it }
        }
    }

    override fun close() {
        val conn = connection
        connection = null
        cachedMetadata = null
        cachedToc = null
        conn?.close()
    }

    private suspend fun requireConnectionLocked(): SQLiteConnection {
        connection?.let { return it }
        val path = openDbPath()
        val opened = driver.open(path)
        val version = readSchemaVersion(opened)
        if (version != EXPECTED_SCHEMA_VERSION) {
            opened.close()
            error("Unsupported dictionary schema_version=$version at $path (expected $EXPECTED_SCHEMA_VERSION)")
        }
        connection = opened
        return opened
    }

    private fun readSchemaVersion(conn: SQLiteConnection): Int {
        return conn.prepare("SELECT value FROM metadata WHERE key = 'schema_version' LIMIT 1").use { stmt ->
            if (stmt.step()) stmt.getText(0).toIntOrNull() ?: -1 else -1
        }
    }

    private fun readMetadata(conn: SQLiteConnection): DictionaryMetadata {
        val map = HashMap<String, String>()
        conn.prepare("SELECT key, value FROM metadata").use { stmt ->
            while (stmt.step()) {
                map[stmt.getText(0)] = stmt.getText(1)
            }
        }
        val entryCount = map["entry_count"]?.toIntOrNull()
            ?: conn.prepare("SELECT COUNT(*) FROM entries").use { stmt ->
                if (stmt.step()) stmt.getLong(0).toInt() else 0
            }
        val prefixCount = map["prefix_count"]?.toIntOrNull()
            ?: conn.prepare("SELECT COUNT(*) FROM toc_prefix").use { stmt ->
                if (stmt.step()) stmt.getLong(0).toInt() else 0
            }
        return DictionaryMetadata(
            title = map["title"].orEmpty(),
            author = map["author"].orEmpty(),
            language = map["language"].orEmpty(),
            entryCount = entryCount,
            prefixCount = prefixCount,
        )
    }

    private fun queryExact(
        conn: SQLiteConnection,
        column: String,
        key: String,
        limit: Int,
    ): List<DictionaryIndexItem> {
        if (key.isEmpty()) return emptyList()
        return conn.prepare(
            "SELECT id, sort_order, entry_key, headword, headword_normalized, prefix3 " +
                "FROM entries WHERE $column = ? ORDER BY sort_order LIMIT ?",
        ).use { stmt ->
            stmt.bindText(1, key)
            stmt.bindLong(2, limit.toLong())
            stmt.readIndexItems()
        }
    }

    private fun queryPrefix(
        conn: SQLiteConnection,
        column: String,
        prefix: String,
        limit: Int,
    ): List<DictionaryIndexItem> {
        if (prefix.isEmpty()) return emptyList()
        val upper = DictionaryQueryNormalizer.prefixUpperBound(prefix)
        return conn.prepare(
            "SELECT id, sort_order, entry_key, headword, headword_normalized, prefix3 " +
                "FROM entries WHERE $column >= ? AND $column < ? ORDER BY sort_order LIMIT ?",
        ).use { stmt ->
            stmt.bindText(1, prefix)
            stmt.bindText(2, upper)
            stmt.bindLong(3, limit.toLong())
            stmt.readIndexItems()
        }
    }

    private fun SQLiteStatement.readIndexItems(): List<DictionaryIndexItem> = buildList {
        while (step()) {
            add(
                DictionaryIndexItem(
                    id = getLong(0),
                    sortOrder = getLong(1).toInt(),
                    entryKey = getText(2),
                    headword = getText(3),
                    headwordNormalized = getText(4),
                    prefix3 = getText(5),
                ),
            )
        }
    }

    private fun SQLiteStatement.readEntry(): DictionaryEntry = DictionaryEntry(
        id = getLong(0),
        sortOrder = getLong(1).toInt(),
        entryKey = getText(2),
        headword = getText(3),
        headwordNormalized = getText(4),
        betacode = if (isNull(5)) null else getText(5),
        prefix3 = getText(6),
        bodyHtml = getText(7),
    )

    companion object {
        const val EXPECTED_SCHEMA_VERSION = 1
        private const val MAX_SEARCH_LIMIT = 200
    }
}
