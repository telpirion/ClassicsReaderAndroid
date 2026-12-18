package com.ericmschmidt.classicsreader.data

/** Full lexicon entry loaded from the pre-indexed SQLite dictionary database. */
data class DictionaryEntry(
    val id: Long,
    val sortOrder: Int,
    val entryKey: String,
    val headword: String,
    val headwordNormalized: String,
    val betacode: String?,
    val prefix3: String,
    val bodyHtml: String,
)

/** Lightweight index row used for virtualized browsing, search results, and live suggestions. */
data class DictionaryIndexItem(
    val id: Long,
    val sortOrder: Int,
    val entryKey: String,
    val headword: String,
    val headwordNormalized: String,
    val prefix3: String,
) {
    fun toSummaryLabel(): String = headword
}

/** Three-letter header bucket from `toc_prefix` pointing to its first [sortOrder]. */
data class TocPrefix(
    val letter: String,
    val prefix3: String,
    val firstSortOrder: Int,
    val entryCount: Int,
)

/** Collapsible initial-letter group of [TocPrefix] entries for the dictionary TOC. */
data class TocLetterBucket(
    val letter: String,
    val totalCount: Int,
    val prefixes: List<TocPrefix>,
)

/** Metadata stored in the dictionary database's `metadata` table. */
data class DictionaryMetadata(
    val title: String,
    val author: String,
    val language: String,
    val entryCount: Int,
    val prefixCount: Int,
)

/** Outcome of searching the dictionary for a user query. */
sealed interface DictionarySearchOutcome {
    data object Empty : DictionarySearchOutcome
    data class StemTooShort(val stem: String, val minLength: Int) : DictionarySearchOutcome
    data class Results(
        val items: List<DictionaryIndexItem>,
        val isPartialStem: Boolean,
        val normalizedQuery: String,
    ) : DictionarySearchOutcome
}

/** Result of fetching a vocabulary practice entry. */
data class VocabSelection(
    val entry: DictionaryEntry,
    val fromHistory: Boolean,
)

/** Compact snapshot used to restore dictionary and vocabulary UI across recreation or process death. */
data class DictionaryRestoredState(
    val searchQuery: String = "",
    val submittedQuery: String? = null,
    val activeSortOrder: Int? = null,
    val activeEntry: DictionaryEntry? = null,
    val expandedLetter: String? = null,
    val vocabSortOrder: Int? = null,
    val vocabFromHistory: Boolean = false,
    val vocabEntry: DictionaryEntry? = null,
) {
    val isEmpty: Boolean
        get() = searchQuery.isEmpty() &&
            submittedQuery == null &&
            activeSortOrder == null &&
            activeEntry == null &&
            expandedLetter == null &&
            vocabSortOrder == null &&
            vocabEntry == null
}
