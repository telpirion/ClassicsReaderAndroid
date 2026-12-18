package com.ericmschmidt.classicsreader.dictionary

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ericmschmidt.classicsreader.MyApplication
import com.ericmschmidt.classicsreader.data.DictionaryEntry
import com.ericmschmidt.classicsreader.data.DictionaryIndexItem
import com.ericmschmidt.classicsreader.data.DictionaryMetadata
import com.ericmschmidt.classicsreader.data.DictionaryQueryNormalizer
import com.ericmschmidt.classicsreader.data.DictionaryRepository
import com.ericmschmidt.classicsreader.data.DictionaryRestoredState
import com.ericmschmidt.classicsreader.data.DictionarySearchOutcome
import com.ericmschmidt.classicsreader.data.TocLetterBucket
import com.ericmschmidt.classicsreader.data.TocPrefix
import com.ericmschmidt.classicsreader.utilities.ITextConverter
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DictionaryUiState(
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val isGreek: Boolean = false,
    val metadata: DictionaryMetadata? = null,
    val searchQuery: String = "",
    val submittedQuery: String? = null,
    val betaCodePreview: String? = null,
    val suggestions: List<DictionaryIndexItem> = emptyList(),
    val searchResults: List<DictionaryIndexItem>? = null,
    val isPartialStemMode: Boolean = false,
    val stemTooShort: Boolean = false,
    val minStemLength: Int = DictionaryQueryNormalizer.MIN_STEM_LENGTH,
    val searchHistory: List<String> = emptyList(),
    val browseItems: Map<Int, DictionaryIndexItem> = emptyMap(),
    val activeEntry: DictionaryEntry? = null,
    val activeHomonyms: List<DictionaryEntry> = emptyList(),
    val tocBuckets: List<TocLetterBucket> = emptyList(),
    val expandedLetter: String? = null,
    val vocabEntry: DictionaryEntry? = null,
    val vocabFromHistory: Boolean = false,
    val vocabIsLoading: Boolean = false,
    val scrollToSortOrder: Int? = null,
    val openDetailRequestId: Int = 0,
) {
    val totalCount: Int get() = metadata?.entryCount ?: 0

    val canGoPrevious: Boolean
        get() = (activeEntry?.sortOrder ?: 0) > 0

    val canGoNext: Boolean
        get() {
            val current = activeEntry?.sortOrder ?: return false
            return current < totalCount - 1
        }
}

/**
 * ViewModel for browsing, searching (exact, prefix, trailing-hyphen stem, Greek Beta Code),
 * page-turning, 3-letter TOC navigation, and vocabulary practice over the SQLite lexicon.
 */
class DictionaryViewModel(
    private val repository: DictionaryRepository,
    private val textConverter: ITextConverter? = null,
    private val suggestionDebounceMs: Long = SUGGESTION_DEBOUNCE_MS,
    private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
    private val externalScope: CoroutineScope? = null,
    initialState: DictionaryRestoredState? = null,
) : ViewModel() {

    private val scope: CoroutineScope get() = externalScope ?: viewModelScope
    private val pendingRestore: DictionaryRestoredState? = initialState?.takeUnless { it.isEmpty }
    private var hasUserMutated = false

    private val _uiState = MutableStateFlow(
        DictionaryUiState(
            isGreek = repository.isGreek,
            searchQuery = pendingRestore?.searchQuery.orEmpty(),
            submittedQuery = pendingRestore?.submittedQuery,
            betaCodePreview = pendingRestore?.searchQuery?.let { computeBetaCodePreview(it) },
            activeEntry = pendingRestore?.activeEntry,
            expandedLetter = pendingRestore?.expandedLetter,
            vocabEntry = pendingRestore?.vocabEntry,
            vocabFromHistory = pendingRestore?.vocabFromHistory ?: false,
        ),
    )
    val uiState: StateFlow<DictionaryUiState> = _uiState.asStateFlow()

    private val loadedChunks = LinkedHashSet<Int>()
    private val loadingChunks = HashSet<Int>()
    private var initJob: Job? = null
    private var suggestionJob: Job? = null
    private var searchJob: Job? = null

    init {
        // Observe search history without disturbing active entry or search results.
        scope.launch(mainDispatcher) {
            repository.searchHistoryFlow.collect { history ->
                _uiState.update { it.copy(searchHistory = history) }
            }
        }
        ensureLoaded()
    }

    fun ensureLoaded() {
        val current = _uiState.value
        if (current.metadata != null || initJob?.isActive == true) return
        initJob = scope.launch(mainDispatcher) {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                val restored = pendingRestore
                val metadata = repository.getMetadata()
                val tocBuckets = DictionaryQueryNormalizer.groupTocByLetter(repository.getTocPrefixes())

                var restoredResults: List<DictionaryIndexItem>? = null
                var restoredPartialStem = false
                var restoredStemTooShort = false
                var restoredMinStem = DictionaryQueryNormalizer.MIN_STEM_LENGTH
                val submitted = restored?.submittedQuery?.trim().orEmpty()
                if (submitted.isNotEmpty() && !hasUserMutated) {
                    val limit = if (submitted.endsWith('-')) STEM_RESULT_LIMIT else SEARCH_RESULT_LIMIT
                    when (val outcome = repository.search(submitted, limit = limit)) {
                        DictionarySearchOutcome.Empty -> {
                            restoredResults = null
                        }
                        is DictionarySearchOutcome.StemTooShort -> {
                            restoredResults = emptyList()
                            restoredPartialStem = true
                            restoredStemTooShort = true
                            restoredMinStem = outcome.minLength
                        }
                        is DictionarySearchOutcome.Results -> {
                            restoredResults = outcome.items
                            restoredPartialStem = outcome.isPartialStem
                        }
                    }
                }

                val requestedSort = restored?.activeSortOrder
                val keepEmptyResult = submitted.isNotEmpty() &&
                    restoredResults?.isEmpty() == true &&
                    !restoredStemTooShort &&
                    requestedSort == null
                val targetSort = when {
                    requestedSort != null && metadata.entryCount > 0 ->
                        requestedSort.coerceIn(0, metadata.entryCount - 1)
                    !restoredResults.isNullOrEmpty() -> restoredResults.first().sortOrder
                    keepEmptyResult -> null
                    metadata.entryCount > 0 -> 0
                    else -> null
                }
                val targetChunk = (targetSort ?: 0) / CHUNK_SIZE
                val initialChunk = if (metadata.entryCount > 0) {
                    repository.getEntriesSlice(targetChunk * CHUNK_SIZE, CHUNK_SIZE)
                } else {
                    emptyList()
                }
                val targetEntry = targetSort?.let { repository.getEntryBySortOrder(it) }
                val homonyms = targetEntry?.let { repository.getHomonyms(it.headwordNormalized) }.orEmpty()
                val restoredVocab = restored?.vocabSortOrder
                    ?.takeIf { it in 0 until metadata.entryCount }
                    ?.let { repository.getEntryBySortOrder(it) }

                loadedChunks.clear()
                loadingChunks.clear()
                if (initialChunk.isNotEmpty()) loadedChunks.add(targetChunk)

                val initialMap = HashMap<Int, DictionaryIndexItem>(initialChunk.size).apply {
                    for (item in initialChunk) put(item.sortOrder, item)
                }

                _uiState.update { state ->
                    val preserveLive = hasUserMutated
                    state.copy(
                        isLoading = false,
                        errorMessage = null,
                        metadata = metadata,
                        tocBuckets = tocBuckets,
                        expandedLetter = state.expandedLetter ?: tocBuckets.firstOrNull()?.letter,
                        browseItems = initialMap,
                        searchResults = if (preserveLive) state.searchResults else restoredResults,
                        isPartialStemMode = if (preserveLive) state.isPartialStemMode else restoredPartialStem,
                        stemTooShort = if (preserveLive) state.stemTooShort else restoredStemTooShort,
                        minStemLength = if (preserveLive) state.minStemLength else restoredMinStem,
                        activeEntry = if (preserveLive) state.activeEntry else targetEntry,
                        activeHomonyms = if (preserveLive) state.activeHomonyms else homonyms,
                        vocabEntry = if (preserveLive || state.vocabEntry != null) {
                            state.vocabEntry
                        } else {
                            restoredVocab
                        },
                        vocabFromHistory = if (preserveLive || state.vocabEntry != null) {
                            state.vocabFromHistory
                        } else {
                            restored?.vocabFromHistory ?: false
                        },
                    )
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = t.message ?: "Unable to open dictionary.",
                    )
                }
            }
        }
    }

    fun onQueryChange(query: String) {
        hasUserMutated = true
        val preview = computeBetaCodePreview(query)
        _uiState.update { it.copy(searchQuery = query, betaCodePreview = preview) }
        suggestionJob?.cancel()

        if (query.isBlank()) {
            _uiState.update {
                it.copy(
                    submittedQuery = null,
                    suggestions = emptyList(),
                    searchResults = null,
                    isPartialStemMode = false,
                    stemTooShort = false,
                )
            }
            return
        }

        suggestionJob = scope.launch(mainDispatcher) {
            if (suggestionDebounceMs > 0) delay(suggestionDebounceMs)
            try {
                when (val outcome = repository.search(query, limit = SUGGESTION_LIMIT)) {
                    is DictionarySearchOutcome.Results -> {
                        if (_uiState.value.searchQuery == query) {
                            _uiState.update { it.copy(suggestions = outcome.items, stemTooShort = false) }
                        }
                    }
                    is DictionarySearchOutcome.StemTooShort -> {
                        if (_uiState.value.searchQuery == query) {
                            _uiState.update {
                                it.copy(
                                    suggestions = emptyList(),
                                    stemTooShort = true,
                                    minStemLength = outcome.minLength,
                                )
                            }
                        }
                    }
                    DictionarySearchOutcome.Empty -> {
                        if (_uiState.value.searchQuery == query) {
                            _uiState.update { it.copy(suggestions = emptyList(), stemTooShort = false) }
                        }
                    }
                }
            } catch (_: Throwable) {
                // Keep UI responsive while typing; explicit submit surfaces any error.
            }
        }
    }

    fun dismissSuggestions() {
        suggestionJob?.cancel()
        _uiState.update { it.copy(suggestions = emptyList()) }
    }

    fun search(query: String = _uiState.value.searchQuery) {
        hasUserMutated = true
        val trimmed = query.trim()
        suggestionJob?.cancel()
        searchJob?.cancel()

        if (trimmed.isEmpty()) {
            clearSearch()
            return
        }

        _uiState.update {
            it.copy(
                searchQuery = trimmed,
                submittedQuery = trimmed,
                betaCodePreview = computeBetaCodePreview(trimmed),
                suggestions = emptyList(),
                errorMessage = null,
            )
        }

        searchJob = scope.launch(mainDispatcher) {
            try {
                val limit = if (trimmed.endsWith('-')) STEM_RESULT_LIMIT else SEARCH_RESULT_LIMIT
                when (val outcome = repository.search(trimmed, limit = limit)) {
                    DictionarySearchOutcome.Empty -> clearSearch()
                    is DictionarySearchOutcome.StemTooShort -> {
                        _uiState.update {
                            it.copy(
                                searchResults = emptyList(),
                                isPartialStemMode = true,
                                stemTooShort = true,
                                minStemLength = outcome.minLength,
                            )
                        }
                    }
                    is DictionarySearchOutcome.Results -> {
                        val firstItem = outcome.items.firstOrNull()
                        val firstEntry = firstItem?.let { repository.getEntryBySortOrder(it.sortOrder) }
                        val homonyms = firstEntry?.let { repository.getHomonyms(it.headwordNormalized) }.orEmpty()
                        if (firstEntry != null && !outcome.isPartialStem) {
                            repository.addSearchTerm(firstEntry.headword)
                        }
                        _uiState.update { state ->
                            state.copy(
                                searchResults = outcome.items,
                                isPartialStemMode = outcome.isPartialStem,
                                stemTooShort = false,
                                activeEntry = firstEntry,
                                activeHomonyms = homonyms,
                                openDetailRequestId = if (firstEntry != null && !outcome.isPartialStem) {
                                    state.openDetailRequestId + 1
                                } else {
                                    state.openDetailRequestId
                                },
                            )
                        }
                    }
                }
            } catch (t: Throwable) {
                _uiState.update { it.copy(errorMessage = t.message ?: "Search failed.") }
            }
        }
    }

    fun selectSuggestion(item: DictionaryIndexItem) {
        hasUserMutated = true
        suggestionJob?.cancel()
        searchJob?.cancel()
        _uiState.update {
            it.copy(
                searchQuery = item.headword,
                submittedQuery = null,
                betaCodePreview = null,
                suggestions = emptyList(),
                stemTooShort = false,
                isPartialStemMode = false,
                searchResults = null,
            )
        }
        scope.launch(mainDispatcher) {
            repository.addSearchTerm(item.headword)
            openEntryInternal(item.sortOrder, openDetail = true, requestScroll = true)
        }
    }

    fun clearSearch() {
        hasUserMutated = true
        suggestionJob?.cancel()
        searchJob?.cancel()
        val activeSort = _uiState.value.activeEntry?.sortOrder ?: 0
        _uiState.update {
            it.copy(
                searchQuery = "",
                submittedQuery = null,
                betaCodePreview = null,
                suggestions = emptyList(),
                searchResults = null,
                isPartialStemMode = false,
                stemTooShort = false,
            )
        }
        loadBrowseWindow(activeSort)
    }

    fun loadBrowseWindow(centerSortOrder: Int) {
        val total = _uiState.value.totalCount
        if (total <= 0) return
        val clamped = centerSortOrder.coerceIn(0, total - 1)
        val centerChunk = clamped / CHUNK_SIZE
        val maxChunk = (total - 1) / CHUNK_SIZE
        val targetChunks = ((centerChunk - 1).coerceAtLeast(0)..(centerChunk + 1).coerceAtMost(maxChunk))
            .filter { it !in loadedChunks && it !in loadingChunks }
        if (targetChunks.isEmpty()) return

        loadingChunks.addAll(targetChunks)
        scope.launch(mainDispatcher) {
            try {
                val fetched = ArrayList<DictionaryIndexItem>(targetChunks.size * CHUNK_SIZE)
                for (chunk in targetChunks) {
                    fetched.addAll(repository.getEntriesSlice(chunk * CHUNK_SIZE, CHUNK_SIZE))
                }
                loadingChunks.removeAll(targetChunks.toSet())
                loadedChunks.addAll(targetChunks)

                _uiState.update { state ->
                    val updated = HashMap(state.browseItems)
                    for (item in fetched) {
                        updated[item.sortOrder] = item
                    }
                    // Evict farthest chunks to keep memory bounded across 36k+ lexica.
                    while (loadedChunks.size > MAX_CACHED_CHUNKS) {
                        val farthest = loadedChunks.maxByOrNull { kotlin.math.abs(it - centerChunk) } ?: break
                        if (farthest == centerChunk) break
                        loadedChunks.remove(farthest)
                        val start = farthest * CHUNK_SIZE
                        for (i in start until start + CHUNK_SIZE) {
                            updated.remove(i)
                        }
                    }
                    state.copy(browseItems = updated)
                }
            } catch (_: Throwable) {
                loadingChunks.removeAll(targetChunks.toSet())
            }
        }
    }

    fun selectEntry(sortOrder: Int, recordHistory: Boolean = false) {
        hasUserMutated = true
        scope.launch(mainDispatcher) {
            openEntryInternal(sortOrder, openDetail = true, requestScroll = false, recordHistory = recordHistory)
        }
    }

    fun stepPage(delta: Int) {
        if (delta == 0) return
        val total = _uiState.value.totalCount
        val current = _uiState.value.activeEntry?.sortOrder ?: return
        val target = (current + delta).coerceIn(0, total - 1)
        if (target == current) return
        hasUserMutated = true
        loadBrowseWindow(target)
        scope.launch(mainDispatcher) {
            openEntryInternal(target, openDetail = false, requestScroll = true)
        }
    }

    fun toggleTocLetter(letter: String) {
        _uiState.update { state ->
            state.copy(expandedLetter = if (state.expandedLetter == letter) null else letter)
        }
    }

    fun jumpToTocPrefix(prefix: TocPrefix) {
        hasUserMutated = true
        suggestionJob?.cancel()
        searchJob?.cancel()
        _uiState.update {
            it.copy(
                searchQuery = "",
                submittedQuery = null,
                betaCodePreview = null,
                suggestions = emptyList(),
                searchResults = null,
                isPartialStemMode = false,
                stemTooShort = false,
            )
        }
        loadBrowseWindow(prefix.firstSortOrder)
        scope.launch(mainDispatcher) {
            openEntryInternal(prefix.firstSortOrder, openDetail = false, requestScroll = true)
        }
    }

    fun consumeScrollRequest() {
        _uiState.update { it.copy(scrollToSortOrder = null) }
    }

    fun loadVocab(forceRefresh: Boolean = false) {
        val state = _uiState.value
        if (!forceRefresh && state.vocabEntry != null) return
        if (state.vocabIsLoading) return
        if (forceRefresh) hasUserMutated = true
        val excludeSortOrder = if (forceRefresh) state.vocabEntry?.sortOrder else null
        _uiState.update { it.copy(vocabIsLoading = true) }
        scope.launch(mainDispatcher) {
            try {
                val selection = repository.getRandomVocabEntry(
                    history = _uiState.value.searchHistory,
                    excludeSortOrder = excludeSortOrder,
                )
                _uiState.update {
                    it.copy(
                        vocabEntry = selection?.entry,
                        vocabFromHistory = selection?.fromHistory ?: false,
                        vocabIsLoading = false,
                    )
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        vocabIsLoading = false,
                        errorMessage = t.message ?: "Unable to load vocabulary word.",
                    )
                }
            }
        }
    }

    fun openVocabInDictionary() {
        val entry = _uiState.value.vocabEntry ?: return
        clearSearch()
        loadBrowseWindow(entry.sortOrder)
        scope.launch(mainDispatcher) {
            openEntryInternal(entry.sortOrder, openDetail = true, requestScroll = true)
        }
    }

    private suspend fun openEntryInternal(
        sortOrder: Int,
        openDetail: Boolean,
        requestScroll: Boolean,
        recordHistory: Boolean = false,
    ) {
        val entry = repository.getEntryBySortOrder(sortOrder) ?: return
        val homonyms = repository.getHomonyms(entry.headwordNormalized)
        if (recordHistory) {
            repository.addSearchTerm(entry.headword)
        }
        _uiState.update { state ->
            state.copy(
                activeEntry = entry,
                activeHomonyms = homonyms,
                scrollToSortOrder = if (requestScroll) entry.sortOrder else state.scrollToSortOrder,
                openDetailRequestId = if (openDetail) state.openDetailRequestId + 1 else state.openDetailRequestId,
            )
        }
    }

    private fun computeBetaCodePreview(query: String): String? {
        if (!repository.isGreek || textConverter == null) return null
        val trimmed = query.trim()
        if (trimmed.isEmpty() || !DictionaryQueryNormalizer.containsAsciiLetter(trimmed)) return null
        val converted = textConverter.convertSourceToTargetCharacters(trimmed)?.trim().orEmpty()
        return converted.takeIf { it.isNotEmpty() && it != trimmed }
    }

    override fun onCleared() {
        super.onCleared()
        repository.close()
    }

    companion object {
        const val CHUNK_SIZE = 100
        private const val MAX_CACHED_CHUNKS = 20
        private const val SUGGESTION_LIMIT = 6
        private const val SEARCH_RESULT_LIMIT = 100
        private const val STEM_RESULT_LIMIT = 200
        private const val SUGGESTION_DEBOUNCE_MS = 120L

        val Factory: ViewModelProvider.Factory = factory()

        fun factory(
            initialStateProvider: () -> DictionaryRestoredState? = { null },
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val application = this[APPLICATION_KEY] as Application
                val converter = MyApplication.applicationInstance().textConverter
                DictionaryViewModel(
                    repository = DictionaryRepository(application),
                    textConverter = converter,
                    initialState = initialStateProvider(),
                )
            }
        }
    }
}
