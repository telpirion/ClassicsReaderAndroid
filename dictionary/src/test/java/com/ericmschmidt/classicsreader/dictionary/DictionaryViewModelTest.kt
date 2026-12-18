package com.ericmschmidt.classicsreader.dictionary

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.ericmschmidt.classicsreader.data.DictionaryDataSource
import com.ericmschmidt.classicsreader.data.DictionaryEntry
import com.ericmschmidt.classicsreader.data.DictionaryIndexItem
import com.ericmschmidt.classicsreader.data.DictionaryMetadata
import com.ericmschmidt.classicsreader.data.DictionaryQueryNormalizer
import com.ericmschmidt.classicsreader.data.DictionaryRepository
import com.ericmschmidt.classicsreader.data.DictionaryRestoredState
import com.ericmschmidt.classicsreader.data.DictionarySearchOutcome
import com.ericmschmidt.classicsreader.data.ParsedDictionaryQuery
import com.ericmschmidt.classicsreader.data.TocPrefix
import com.ericmschmidt.classicsreader.utilities.ITextConverter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

private class InMemoryDataStore(initial: Preferences = emptyPreferences()) : DataStore<Preferences> {
    private val state = MutableStateFlow(initial)
    override val data: Flow<Preferences> = state
    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
        return transform(state.value).also { state.value = it }
    }
}

private class FakeDictionaryDataSource(
    private val entries: List<DictionaryEntry>,
    private val isGreek: Boolean,
    private val title: String = "Test Lexicon",
) : DictionaryDataSource {

    var closed = false

    private fun DictionaryEntry.toIndex() = DictionaryIndexItem(
        id = id,
        sortOrder = sortOrder,
        entryKey = entryKey,
        headword = headword,
        headwordNormalized = headwordNormalized,
        prefix3 = prefix3,
    )

    override suspend fun getMetadata() = DictionaryMetadata(
        title = title,
        author = "Tester",
        language = if (isGreek) "grc" else "la",
        entryCount = entries.size,
        prefixCount = getTocPrefixes().size,
    )

    override suspend fun getEntryCount(): Int = entries.size

    override suspend fun getEntriesSlice(offset: Int, limit: Int): List<DictionaryIndexItem> =
        entries.filter { it.sortOrder in offset until (offset + limit) }.map { it.toIndex() }

    override suspend fun getEntryBySortOrder(sortOrder: Int): DictionaryEntry? =
        entries.find { it.sortOrder == sortOrder }

    override suspend fun getEntryByKey(entryKey: String): DictionaryEntry? =
        entries.find { it.entryKey == entryKey }

    override suspend fun getHomonyms(headwordNormalized: String): List<DictionaryEntry> =
        entries.filter { it.headwordNormalized == headwordNormalized }

    override suspend fun search(query: String, limit: Int): DictionarySearchOutcome {
        return when (val parsed = DictionaryQueryNormalizer.parse(query, isGreek)) {
            ParsedDictionaryQuery.Empty -> DictionarySearchOutcome.Empty
            is ParsedDictionaryQuery.StemTooShort ->
                DictionarySearchOutcome.StemTooShort(parsed.stem, DictionaryQueryNormalizer.MIN_STEM_LENGTH)
            is ParsedDictionaryQuery.PartialStem -> {
                val key = parsed.lookupKey
                val hits = entries.filter {
                    val col = if (parsed.betaCodeStem != null) it.betacode.orEmpty() else it.headwordNormalized
                    col.startsWith(key)
                }.take(limit).map { it.toIndex() }
                DictionarySearchOutcome.Results(hits, isPartialStem = true, normalizedQuery = key)
            }
            is ParsedDictionaryQuery.Term -> {
                val key = parsed.lookupKey
                val exact = entries.filter {
                    val col = if (parsed.betaCode != null) it.betacode.orEmpty() else it.headwordNormalized
                    col == key
                }
                val prefix = entries.filter {
                    val col = if (parsed.betaCode != null) it.betacode.orEmpty() else it.headwordNormalized
                    col.startsWith(key) && it !in exact
                }
                DictionarySearchOutcome.Results(
                    items = (exact + prefix).take(limit).map { it.toIndex() },
                    isPartialStem = false,
                    normalizedQuery = key,
                )
            }
        }
    }

    override suspend fun getRandomEntry(): DictionaryEntry? = entries.lastOrNull()

    override suspend fun getTocPrefixes(): List<TocPrefix> {
        val grouped = LinkedHashMap<String, MutableList<DictionaryEntry>>()
        for (e in entries) grouped.getOrPut(e.prefix3) { mutableListOf() }.add(e)
        return grouped.map { (p3, list) ->
            TocPrefix(
                letter = p3.first().uppercase(),
                prefix3 = p3,
                firstSortOrder = list.first().sortOrder,
                entryCount = list.size,
            )
        }
    }

    override fun close() {
        closed = true
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class DictionaryViewModelTest {

    private val latinEntries = listOf(
        DictionaryEntry(1, 0, "abactus", "abāctus", "abactus", null, "aba", "driven away"),
        DictionaryEntry(2, 1, "abacus", "abacus", "abacus", null, "aba", "a sideboard"),
        DictionaryEntry(3, 2, "facile", "facile", "facile", null, "fac", "easily"),
        DictionaryEntry(4, 3, "facio", "faciō", "facio", null, "fac", "to make, do"),
    )

    private val greekEntries = listOf(
        DictionaryEntry(1, 0, "a(mo/s1", "ἁμός1", "αμοσ", "amos", "αμο", "our, ours"),
        DictionaryEntry(2, 1, "a(mo/s2", "ἁμός2", "αμοσ", "amos", "αμο", "one, some"),
        DictionaryEntry(3, 2, "lo/gos", "λόγος", "λογοσ", "logos", "λογ", "word, speech"),
    )

    private fun withViewModel(
        entries: List<DictionaryEntry> = latinEntries,
        isGreek: Boolean = false,
        converter: ITextConverter? = null,
        initialState: DictionaryRestoredState? = null,
        block: suspend (DictionaryViewModel, FakeDictionaryDataSource) -> Unit,
    ) = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val ds = FakeDictionaryDataSource(entries, isGreek)
        val repo = DictionaryRepository(ds, InMemoryDataStore(), isGreek, Random(42))
        val vm = DictionaryViewModel(
            repository = repo,
            textConverter = converter,
            suggestionDebounceMs = 0L,
            mainDispatcher = Dispatchers.Unconfined,
            externalScope = scope,
            initialState = initialState,
        )
        try {
            block(vm, ds)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun initialLoadPopulatesMetadataTocBrowseAndFirstEntry() = withViewModel { vm, _ ->
        val state = vm.uiState.value
        assertFalse(state.isLoading)
        assertEquals(4, state.totalCount)
        assertEquals(2, state.tocBuckets.size)
        assertEquals("A", state.expandedLetter)
        assertEquals("abāctus", state.activeEntry?.headword)
        assertFalse(state.canGoPrevious)
        assertTrue(state.canGoNext)
        assertEquals(4, state.browseItems.size)
    }

    @Test
    fun searchRecordsHistoryWithoutWipingActiveEntryAndSupportsPartialStem() = withViewModel { vm, _ ->
        vm.search("facio")
        var state = vm.uiState.value
        assertEquals("faciō", state.activeEntry?.headword)
        assertEquals(listOf("faciō"), state.searchHistory)
        assertEquals(1, state.openDetailRequestId)
        assertEquals(1, state.searchResults?.size)

        // Too-short partial stem rejected cleanly.
        vm.search("ab-")
        state = vm.uiState.value
        assertTrue(state.stemTooShort)
        assertTrue(state.searchResults!!.isEmpty())

        // Valid 3-letter partial stem returns both matches and keeps list open (doesn't increment openDetailRequestId).
        vm.search("fac-")
        state = vm.uiState.value
        assertFalse(state.stemTooShort)
        assertTrue(state.isPartialStemMode)
        assertEquals(listOf("facile", "faciō"), state.searchResults!!.map { it.headword })
        assertEquals(1, state.openDetailRequestId)

        // Missing query clears activeEntry and shows empty results.
        vm.search("zzzz")
        state = vm.uiState.value
        assertNull(state.activeEntry)
        assertTrue(state.searchResults!!.isEmpty())
    }

    @Test
    fun pageTurningRespectsBoundsAndSyncsScroll() = withViewModel { vm, _ ->
        vm.stepPage(-1)
        assertEquals(0, vm.uiState.value.activeEntry?.sortOrder)

        vm.stepPage(1)
        assertEquals(1, vm.uiState.value.activeEntry?.sortOrder)
        assertEquals(1, vm.uiState.value.scrollToSortOrder)
        vm.consumeScrollRequest()
        assertNull(vm.uiState.value.scrollToSortOrder)

        vm.selectEntry(3)
        assertFalse(vm.uiState.value.canGoNext)
        vm.stepPage(1)
        assertEquals(3, vm.uiState.value.activeEntry?.sortOrder)
    }

    @Test
    fun tocJumpClearsFilterAndSelectsPrefixStart() = withViewModel { vm, _ ->
        vm.search("fac-")
        vm.toggleTocLetter("F")
        assertEquals("F", vm.uiState.value.expandedLetter)
        val facPrefix = vm.uiState.value.tocBuckets[1].prefixes.first()
        vm.jumpToTocPrefix(facPrefix)

        val state = vm.uiState.value
        assertNull(state.searchResults)
        assertEquals("", state.searchQuery)
        assertEquals(2, state.activeEntry?.sortOrder)
        assertEquals(2, state.scrollToSortOrder)
    }

    @Test
    fun vocabDrawsFromHistoryFirstAndFallsBackToRandomWithoutRepeating() = withViewModel { vm, _ ->
        // Empty history -> random entry (last in fake = facio, sortOrder 3).
        vm.loadVocab()
        assertEquals("faciō", vm.uiState.value.vocabEntry?.headword)
        assertFalse(vm.uiState.value.vocabFromHistory)

        // Add abacus to history -> next vocab picks abacus (resolved from history key, not definition!).
        vm.search("abacus")
        vm.loadVocab(forceRefresh = true)
        assertEquals("abacus", vm.uiState.value.vocabEntry?.headword)
        assertTrue(vm.uiState.value.vocabFromHistory)

        // Refreshing again avoids repeating abacus when another entry exists.
        vm.loadVocab(forceRefresh = true)
        assertNotNull(vm.uiState.value.vocabEntry)
        assertTrue(vm.uiState.value.vocabEntry!!.sortOrder != 1)
    }

    @Test
    fun greekHomonymsBetaCodeSearchAndPreview() {
        val fakeConverter = object : ITextConverter {
            override fun convertSourceToTargetCharacters(source: String?) =
                if (source == "lo/gos") "λόγος" else source
            override fun convertTargetToSourceCharacters(target: String?) = target
            override fun getLang() = "greek"
        }
        withViewModel(entries = greekEntries, isGreek = true, converter = fakeConverter) { vm, _ ->
            vm.onQueryChange("lo/gos")
            assertEquals("λόγος", vm.uiState.value.betaCodePreview)
            assertEquals(listOf("λόγος"), vm.uiState.value.suggestions.map { it.headword })
            // Typing must not wipe activeEntry.
            assertEquals("ἁμός1", vm.uiState.value.activeEntry?.headword)

            vm.search("αμος")
            assertEquals(2, vm.uiState.value.activeHomonyms.size)
            assertEquals(listOf("ἁμός1", "ἁμός2"), vm.uiState.value.activeHomonyms.map { it.headword })
        }
    }

    @Test
    fun restoresSnapshotWithoutResettingToFirstEntryOrDuplicatingHistory() {
        val snapshot = DictionaryRestoredState(
            searchQuery = "fac-",
            submittedQuery = "fac-",
            activeSortOrder = 3,
            activeEntry = latinEntries[3],
            expandedLetter = "F",
            vocabSortOrder = 1,
            vocabFromHistory = true,
            vocabEntry = latinEntries[1],
        )
        withViewModel(initialState = snapshot) { vm, _ ->
            val state = vm.uiState.value
            assertFalse(state.isLoading)
            assertEquals("fac-", state.searchQuery)
            assertEquals("fac-", state.submittedQuery)
            assertTrue(state.isPartialStemMode)
            assertEquals(listOf("facile", "faciō"), state.searchResults?.map { it.headword })
            // Preserves user's chosen entry (faciō, sortOrder 3) instead of resetting to 0 or first stem hit.
            assertEquals("faciō", state.activeEntry?.headword)
            assertEquals("F", state.expandedLetter)
            assertEquals(0, state.openDetailRequestId)
            assertTrue(state.searchHistory.isEmpty())

            // Preserves vocab entry across loadVocab(forceRefresh = false).
            vm.loadVocab(forceRefresh = false)
            assertEquals("abacus", vm.uiState.value.vocabEntry?.headword)
            assertTrue(vm.uiState.value.vocabFromHistory)
        }
    }

    @Test
    fun restoresEntryBySortOrderWhenInlineSnapshotOmitted() {
        val snapshot = DictionaryRestoredState(activeSortOrder = 2, activeEntry = null)
        withViewModel(initialState = snapshot) { vm, _ ->
            assertEquals("facile", vm.uiState.value.activeEntry?.headword)
            assertNull(vm.uiState.value.searchResults)
        }
    }
}
