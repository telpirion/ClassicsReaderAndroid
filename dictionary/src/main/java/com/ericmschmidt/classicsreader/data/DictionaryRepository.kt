package com.ericmschmidt.classicsreader.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.ericmschmidt.classicsreader.MyApplication
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import java.text.Normalizer
import kotlin.random.Random

/**
 * Repository coordinating the pre-indexed SQLite dictionary and DataStore search history.
 *
 * All heavy I/O (including first-run `.db.gz` extraction) runs inside [DictionaryDataSource] off
 * the main thread. Legacy [Dictionary] remains untouched for the frozen `:views` apps.
 */
class DictionaryRepository(
    private val dataSource: DictionaryDataSource,
    private val dataStore: DataStore<Preferences>,
    val isGreek: Boolean,
    private val random: Random = Random.Default,
) {

    constructor(context: Context) : this(
        dataSource = createDefaultDataSource(context),
        dataStore = context.applicationContext.dictionaryDataStore,
        isGreek = MyApplication.applicationInstance().isNonRomanChar,
    )

    private object PreferencesKeys {
        val SEARCH_HISTORY = stringSetPreferencesKey("search_history")
    }

    val searchHistoryFlow: Flow<List<String>> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { preferences ->
            (preferences[PreferencesKeys.SEARCH_HISTORY] ?: emptySet()).sorted()
        }

    suspend fun addSearchTerm(term: String) {
        val cleaned = Normalizer.normalize(term.trim(), Normalizer.Form.NFC)
        if (cleaned.isEmpty()) return
        dataStore.edit { preferences ->
            val currentHistory = preferences[PreferencesKeys.SEARCH_HISTORY] ?: emptySet()
            preferences[PreferencesKeys.SEARCH_HISTORY] = currentHistory + cleaned
        }
    }

    suspend fun getMetadata(): DictionaryMetadata = dataSource.getMetadata()

    suspend fun getEntryCount(): Int = dataSource.getEntryCount()

    suspend fun getEntriesSlice(offset: Int, limit: Int): List<DictionaryIndexItem> =
        dataSource.getEntriesSlice(offset, limit)

    suspend fun getEntryBySortOrder(sortOrder: Int): DictionaryEntry? =
        dataSource.getEntryBySortOrder(sortOrder)

    suspend fun getHomonyms(headwordNormalized: String): List<DictionaryEntry> =
        dataSource.getHomonyms(headwordNormalized)

    suspend fun search(query: String, limit: Int = 100): DictionarySearchOutcome =
        dataSource.search(query, limit)

    suspend fun getTocPrefixes(): List<TocPrefix> = dataSource.getTocPrefixes()

    /**
     * Selects a vocabulary entry by picking a random headword from [history] (when available) and
     * resolving it via the index, falling back to a uniformly random entry from the lexicon.
     * Avoids repeating [excludeSortOrder] when another entry is available.
     */
    suspend fun getRandomVocabEntry(
        history: List<String>,
        excludeSortOrder: Int? = null,
    ): VocabSelection? {
        if (history.isNotEmpty()) {
            val candidates = history.shuffled(random)
            var fallbackMatch: DictionaryEntry? = null
            for (term in candidates) {
                val resolved = resolveTermToEntry(term) ?: continue
                if (resolved.sortOrder != excludeSortOrder) {
                    return VocabSelection(entry = resolved, fromHistory = true)
                }
                fallbackMatch = resolved
            }
            if (fallbackMatch != null && getEntryCount() <= 1) {
                return VocabSelection(entry = fallbackMatch, fromHistory = true)
            }
        }

        val count = getEntryCount()
        if (count <= 0) return null
        repeat(4) {
            val entry = dataSource.getRandomEntry() ?: return null
            if (entry.sortOrder != excludeSortOrder || count == 1) {
                return VocabSelection(entry = entry, fromHistory = false)
            }
        }
        val nextIndex = ((excludeSortOrder ?: -1) + 1) % count
        val entry = dataSource.getEntryBySortOrder(nextIndex) ?: return null
        return VocabSelection(entry = entry, fromHistory = false)
    }

    fun close() = dataSource.close()

    private suspend fun resolveTermToEntry(term: String): DictionaryEntry? {
        val outcome = dataSource.search(term, limit = 1)
        if (outcome is DictionarySearchOutcome.Results) {
            val first = outcome.items.firstOrNull() ?: return null
            return dataSource.getEntryBySortOrder(first.sortOrder)
        }
        return dataSource.getEntryByKey(term)
    }

    companion object {
        private fun createDefaultDataSource(context: Context): DictionaryDataSource {
            val app = MyApplication.applicationInstance()
            val assetName = app.library.getDictionaryAssetName()
                ?: error("Library ${app.library.javaClass.simpleName} does not declare a dictionary asset")
            return SQLiteDictionaryDataSource(
                context = context.applicationContext,
                assetName = assetName,
                isGreek = app.isNonRomanChar,
            )
        }
    }
}
