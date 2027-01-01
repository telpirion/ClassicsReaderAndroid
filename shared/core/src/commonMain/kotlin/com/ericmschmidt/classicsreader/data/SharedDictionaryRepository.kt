package com.ericmschmidt.classicsreader.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.ericmschmidt.classicsreader.utilities.UnicodeNormalizer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlin.random.Random

/**
 * Multiplatform dictionary repository coordinating a [DictionaryDataSource] and DataStore search history.
 */
class SharedDictionaryRepository(
    private val dataSource: DictionaryDataSource,
    private val dataStore: DataStore<Preferences>,
    val isGreek: Boolean,
    private val random: Random = Random.Default,
) {
    private object Keys {
        val SEARCH_HISTORY = stringSetPreferencesKey("search_history")
    }

    val searchHistoryFlow: Flow<List<String>> = dataStore.data
        .catch { emit(emptyPreferences()) }
        .map { preferences ->
            (preferences[Keys.SEARCH_HISTORY] ?: emptySet()).sorted()
        }

    suspend fun addSearchTerm(term: String) {
        val cleaned = UnicodeNormalizer.normalizeNfc(term.trim())
        if (cleaned.isEmpty()) return
        dataStore.edit { preferences ->
            val current = preferences[Keys.SEARCH_HISTORY] ?: emptySet()
            preferences[Keys.SEARCH_HISTORY] = current + cleaned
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
}
