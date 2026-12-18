package com.telpirion.compose.ui.screens

import com.ericmschmidt.classicsreader.data.DictionaryEntry
import com.ericmschmidt.classicsreader.dictionary.DictionaryUiState
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DictionarySavedStateTest {

    @Test
    fun serializerRoundTripsStateAndRestoredSnapshot() {
        val entry = DictionaryEntry(
            id = 42L,
            sortOrder = 5432,
            entryKey = "facio",
            headword = "faciō",
            headwordNormalized = "facio",
            betacode = null,
            prefix3 = "fac",
            bodyHtml = "<i>to make, do</i>",
        )
        val uiState = DictionaryUiState(
            searchQuery = "facio",
            submittedQuery = "facio",
            activeEntry = entry,
            expandedLetter = "F",
            vocabEntry = entry.copy(sortOrder = 10, headword = "abacus"),
            vocabFromHistory = true,
        )
        val saved = uiState.toSavedState()
        val encoded = Json.encodeToString(DictionarySavedState.serializer(), saved)
        val decoded = Json.decodeFromString(DictionarySavedState.serializer(), encoded)

        assertEquals(saved, decoded)
        val restored = decoded.toRestoredState()
        assertEquals("facio", restored.searchQuery)
        assertEquals("facio", restored.submittedQuery)
        assertEquals(5432, restored.activeSortOrder)
        assertEquals(entry, restored.activeEntry)
        assertEquals("F", restored.expandedLetter)
        assertEquals(10, restored.vocabSortOrder)
        assertEquals("abacus", restored.vocabEntry?.headword)
        assertEquals(true, restored.vocabFromHistory)
    }

    @Test
    fun omitsOversizedInlineBodyHtmlWhileKeepingSortOrder() {
        val huge = DictionaryEntry(
            id = 1L,
            sortOrder = 99,
            entryKey = "huge",
            headword = "huge",
            headwordNormalized = "huge",
            betacode = null,
            prefix3 = "hug",
            bodyHtml = "x".repeat(40_000),
        )
        val saved = DictionaryUiState(activeEntry = huge, vocabEntry = huge).toSavedState()
        assertEquals(99, saved.activeSortOrder)
        assertNull(saved.activeEntry)
        assertEquals(99, saved.vocabSortOrder)
        assertNull(saved.vocabEntry)
    }
}
