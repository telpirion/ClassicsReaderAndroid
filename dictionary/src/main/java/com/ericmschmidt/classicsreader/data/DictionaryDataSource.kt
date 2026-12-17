package com.ericmschmidt.classicsreader.data

/** Read-only abstraction over the pre-indexed dictionary store (SQLite on device, fake in tests). */
interface DictionaryDataSource {
    suspend fun getMetadata(): DictionaryMetadata
    suspend fun getEntryCount(): Int
    suspend fun getEntriesSlice(offset: Int, limit: Int): List<DictionaryIndexItem>
    suspend fun getEntryBySortOrder(sortOrder: Int): DictionaryEntry?
    suspend fun getEntryByKey(entryKey: String): DictionaryEntry?
    suspend fun getHomonyms(headwordNormalized: String): List<DictionaryEntry>
    suspend fun search(query: String, limit: Int = 100): DictionarySearchOutcome
    suspend fun getRandomEntry(): DictionaryEntry?
    suspend fun getTocPrefixes(): List<TocPrefix>
    fun close()
}
