package com.telpirion.compose.ui.screens

import com.ericmschmidt.classicsreader.data.DictionaryEntry
import com.ericmschmidt.classicsreader.data.DictionaryRestoredState
import com.ericmschmidt.classicsreader.dictionary.DictionaryUiState
import kotlinx.serialization.Serializable

private const val MAX_SAVED_BODY_CHARS = 32_768

/** Serializable snapshot of a single lexicon entry so definitions stay visible immediately on restore. */
@Serializable
data class SavedDictionaryEntry(
    val id: Long,
    val sortOrder: Int,
    val entryKey: String,
    val headword: String,
    val headwordNormalized: String,
    val betacode: String? = null,
    val prefix3: String,
    val bodyHtml: String,
) {
    fun toEntry(): DictionaryEntry = DictionaryEntry(
        id = id,
        sortOrder = sortOrder,
        entryKey = entryKey,
        headword = headword,
        headwordNormalized = headwordNormalized,
        betacode = betacode,
        prefix3 = prefix3,
        bodyHtml = bodyHtml,
    )
}

/**
 * Dictionary and vocabulary UI snapshot persisted via Compose `rememberSerializable` across
 * orientation changes, foldable mode changes, and process death. Uses an explicit `KSerializer`
 * so R8 full mode requires no reflection.
 */
@Serializable
data class DictionarySavedState(
    val searchQuery: String = "",
    val submittedQuery: String? = null,
    val activeSortOrder: Int? = null,
    val activeEntry: SavedDictionaryEntry? = null,
    val expandedLetter: String? = null,
    val vocabSortOrder: Int? = null,
    val vocabFromHistory: Boolean = false,
    val vocabEntry: SavedDictionaryEntry? = null,
) {
    fun toRestoredState(): DictionaryRestoredState = DictionaryRestoredState(
        searchQuery = searchQuery,
        submittedQuery = submittedQuery,
        activeSortOrder = activeSortOrder,
        activeEntry = activeEntry?.toEntry(),
        expandedLetter = expandedLetter,
        vocabSortOrder = vocabSortOrder,
        vocabFromHistory = vocabFromHistory,
        vocabEntry = vocabEntry?.toEntry(),
    )
}

internal fun DictionaryUiState.toSavedState(): DictionarySavedState = DictionarySavedState(
    searchQuery = searchQuery,
    submittedQuery = submittedQuery,
    activeSortOrder = activeEntry?.sortOrder,
    activeEntry = activeEntry?.toSavedEntry(),
    expandedLetter = expandedLetter,
    vocabSortOrder = vocabEntry?.sortOrder,
    vocabFromHistory = vocabFromHistory,
    vocabEntry = vocabEntry?.toSavedEntry(),
)

private fun DictionaryEntry.toSavedEntry(): SavedDictionaryEntry? {
    // Keep the saved-instance Bundle comfortably below Android's 1 MB Binder limit; when omitted,
    // `activeSortOrder` / `vocabSortOrder` still reloads the full entry from SQLite.
    if (bodyHtml.length > MAX_SAVED_BODY_CHARS) return null
    return SavedDictionaryEntry(
        id = id,
        sortOrder = sortOrder,
        entryKey = entryKey,
        headword = headword,
        headwordNormalized = headwordNormalized,
        betacode = betacode,
        prefix3 = prefix3,
        bodyHtml = bodyHtml,
    )
}
