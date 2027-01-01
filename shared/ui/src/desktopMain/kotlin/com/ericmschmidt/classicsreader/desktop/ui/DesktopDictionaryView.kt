package com.ericmschmidt.classicsreader.desktop.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ericmschmidt.classicsreader.data.DictionaryEntry
import com.ericmschmidt.classicsreader.data.DictionaryIndexItem
import com.ericmschmidt.classicsreader.data.DictionaryMetadata
import com.ericmschmidt.classicsreader.data.DictionaryQueryNormalizer
import com.ericmschmidt.classicsreader.data.DictionarySearchOutcome
import com.ericmschmidt.classicsreader.data.SharedDictionaryRepository
import com.ericmschmidt.classicsreader.data.TocLetterBucket
import com.ericmschmidt.classicsreader.data.VocabSelection
import com.ericmschmidt.classicsreader.ui.SharedDictionaryHtmlText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Shared desktop dictionary state holder usable both full-screen and docked inside the Reader workspace. */
class DesktopDictionaryController(
    private val repository: SharedDictionaryRepository,
    private val scope: kotlinx.coroutines.CoroutineScope,
) {
    data class UiState(
        val isLoading: Boolean = true,
        val metadata: DictionaryMetadata? = null,
        val searchQuery: String = "",
        val submittedQuery: String? = null,
        val searchResults: List<DictionaryIndexItem> = emptyList(),
        val suggestions: List<DictionaryIndexItem> = emptyList(),
        val stemTooShortMessage: String? = null,
        val browseItems: List<DictionaryIndexItem> = emptyList(),
        val browseOffset: Int = 0,
        val activeEntry: DictionaryEntry? = null,
        val homonyms: List<DictionaryEntry> = emptyList(),
        val tocBuckets: List<TocLetterBucket> = emptyList(),
        val expandedLetter: String? = null,
        val vocabSelection: VocabSelection? = null,
        val vocabRevealed: Boolean = false,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    val searchHistory = repository.searchHistoryFlow

    init {
        scope.launch {
            val meta = repository.getMetadata()
            val firstSlice = repository.getEntriesSlice(0, PAGE_SIZE)
            val firstEntry = firstSlice.firstOrNull()?.let { repository.getEntryBySortOrder(it.sortOrder) }
            val toc = DictionaryQueryNormalizer.groupTocByLetter(repository.getTocPrefixes())
            val homonyms = firstEntry?.let { repository.getHomonyms(it.headwordNormalized) }.orEmpty()
            val vocab = repository.getRandomVocabEntry(emptyList())
            _state.update {
                it.copy(
                    isLoading = false,
                    metadata = meta,
                    browseItems = firstSlice,
                    browseOffset = 0,
                    activeEntry = firstEntry,
                    homonyms = homonyms,
                    tocBuckets = toc,
                    vocabSelection = vocab,
                )
            }
        }
    }

    fun onQueryChange(query: String) {
        _state.update { it.copy(searchQuery = query) }
        if (query.isBlank()) {
            _state.update { it.copy(suggestions = emptyList(), stemTooShortMessage = null) }
            return
        }
        scope.launch {
            when (val res = repository.search(query, limit = 8)) {
                is DictionarySearchOutcome.Results -> _state.update {
                    it.copy(suggestions = res.items, stemTooShortMessage = null)
                }
                else -> _state.update { it.copy(suggestions = emptyList()) }
            }
        }
    }

    fun dismissSuggestions() {
        _state.update { it.copy(suggestions = emptyList()) }
    }

    fun clearSearch() {
        _state.update {
            it.copy(
                searchQuery = "",
                submittedQuery = null,
                searchResults = emptyList(),
                suggestions = emptyList(),
                stemTooShortMessage = null,
            )
        }
    }

    fun search(query: String) {
        val trimmed = query.trim()
        _state.update { it.copy(searchQuery = trimmed, suggestions = emptyList()) }
        if (trimmed.isEmpty()) {
            clearSearch()
            return
        }
        scope.launch {
            when (val outcome = repository.search(trimmed, limit = 100)) {
                DictionarySearchOutcome.Empty -> {
                    _state.update { it.copy(submittedQuery = trimmed, searchResults = emptyList(), stemTooShortMessage = null) }
                }
                is DictionarySearchOutcome.StemTooShort -> {
                    _state.update {
                        it.copy(
                            submittedQuery = trimmed,
                            searchResults = emptyList(),
                            stemTooShortMessage = "Enter at least ${outcome.minLength} letters before '-' for stem search.",
                        )
                    }
                }
                is DictionarySearchOutcome.Results -> {
                    val first = outcome.items.firstOrNull()?.let { repository.getEntryBySortOrder(it.sortOrder) }
                    val homonyms = first?.let { repository.getHomonyms(it.headwordNormalized) }.orEmpty()
                    if (first != null) {
                        repository.addSearchTerm(first.headword)
                    }
                    _state.update {
                        it.copy(
                            submittedQuery = trimmed,
                            searchResults = outcome.items,
                            stemTooShortMessage = null,
                            activeEntry = first ?: it.activeEntry,
                            homonyms = if (first != null) homonyms else it.homonyms,
                        )
                    }
                }
            }
        }
    }

    fun selectIndexItem(item: DictionaryIndexItem) {
        scope.launch {
            val entry = repository.getEntryBySortOrder(item.sortOrder) ?: return@launch
            val homonyms = repository.getHomonyms(entry.headwordNormalized)
            repository.addSearchTerm(entry.headword)
            _state.update {
                it.copy(
                    suggestions = emptyList(),
                    activeEntry = entry,
                    homonyms = homonyms,
                )
            }
        }
    }

    fun selectEntry(entry: DictionaryEntry) {
        scope.launch {
            val homonyms = repository.getHomonyms(entry.headwordNormalized)
            _state.update { it.copy(activeEntry = entry, homonyms = homonyms) }
        }
    }

    fun stepEntry(delta: Int) {
        val current = _state.value.activeEntry ?: return
        val max = (_state.value.metadata?.entryCount ?: 1) - 1
        val target = (current.sortOrder + delta).coerceIn(0, max.coerceAtLeast(0))
        if (target == current.sortOrder) return
        scope.launch {
            val entry = repository.getEntryBySortOrder(target) ?: return@launch
            val homonyms = repository.getHomonyms(entry.headwordNormalized)
            _state.update { it.copy(activeEntry = entry, homonyms = homonyms) }
        }
    }

    fun jumpToSortOrder(sortOrder: Int) {
        scope.launch {
            val slice = repository.getEntriesSlice(sortOrder, PAGE_SIZE)
            val entry = repository.getEntryBySortOrder(sortOrder)
            val homonyms = entry?.let { repository.getHomonyms(it.headwordNormalized) }.orEmpty()
            _state.update {
                it.copy(
                    submittedQuery = null,
                    searchResults = emptyList(),
                    browseOffset = sortOrder,
                    browseItems = slice,
                    activeEntry = entry ?: it.activeEntry,
                    homonyms = homonyms,
                )
            }
        }
    }

    fun pageBrowse(delta: Int) {
        val count = _state.value.metadata?.entryCount ?: return
        val nextOffset = (_state.value.browseOffset + delta * PAGE_SIZE).coerceIn(0, (count - 1).coerceAtLeast(0))
        scope.launch {
            val slice = repository.getEntriesSlice(nextOffset, PAGE_SIZE)
            _state.update { it.copy(browseOffset = nextOffset, browseItems = slice) }
        }
    }

    fun toggleLetter(letter: String) {
        _state.update { it.copy(expandedLetter = if (it.expandedLetter == letter) null else letter) }
    }

    fun nextVocab(history: List<String>) {
        scope.launch {
            val currentOrder = _state.value.vocabSelection?.entry?.sortOrder
            val next = repository.getRandomVocabEntry(history, excludeSortOrder = currentOrder)
            _state.update { it.copy(vocabSelection = next, vocabRevealed = false) }
        }
    }

    fun toggleVocabReveal() {
        _state.update { it.copy(vocabRevealed = !it.vocabRevealed) }
    }

    companion object {
        private const val PAGE_SIZE = 120
    }
}

/** Full Dictionary view (Browse/Search list + Definition detail + collapsible A-Z 3-letter TOC). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DesktopDictionaryView(
    controller: DesktopDictionaryController,
    compactDocked: Boolean = false,
    initialShowToc: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val state by controller.state.collectAsState()
    var showToc by remember { mutableStateOf(initialShowToc) }

    if (state.isLoading) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    if (compactDocked) {
        // Compact docked dictionary panel for the multi-panel Reader workspace.
        Column(modifier = modifier.fillMaxSize().padding(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = controller::onQueryChange,
                    placeholder = { Text("Look up word (e.g. amo, gall-)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Button(onClick = { controller.search(state.searchQuery) }) {
                    Text("Go")
                }
            }
            state.stemTooShortMessage?.let { msg ->
                Text(msg, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
            }
            if (state.searchResults.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    state.searchResults.take(10).forEach { item ->
                        FilterChip(
                            selected = item.sortOrder == state.activeEntry?.sortOrder,
                            onClick = { controller.selectIndexItem(item) },
                            label = { Text(item.headword) },
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            HorizontalDivider()
            Spacer(Modifier.height(10.dp))
            DictionaryEntryDetailPane(
                entry = state.activeEntry,
                homonyms = state.homonyms,
                totalCount = state.metadata?.entryCount ?: 0,
                onSelectHomonym = controller::selectEntry,
                onPrev = { controller.stepEntry(-1) },
                onNext = { controller.stepEntry(1) },
                modifier = Modifier.weight(1f),
            )
        }
        return
    }

    // Full Reference -> Dictionary view (3-pane adaptive desktop layout).
    Row(modifier = modifier.fillMaxSize()) {
        // Left: Browse / Search Results
        Column(modifier = Modifier.width(300.dp).fillMaxHeight()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = if (state.submittedQuery != null) {
                        "Results (${state.searchResults.size})"
                    } else {
                        "Entries (${state.metadata?.entryCount ?: 0})"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Row {
                    if (state.submittedQuery != null) {
                        TextButton(onClick = controller::clearSearch) { Text("Clear") }
                    }
                    IconButton(onClick = { showToc = !showToc }) {
                        Icon(Icons.Default.MenuBook, contentDescription = "Toggle A-Z index")
                    }
                }
            }
            state.stemTooShortMessage?.let { msg ->
                Text(
                    text = msg,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                )
            }
            HorizontalDivider()
            val listItems = if (state.submittedQuery != null) state.searchResults else state.browseItems
            val listState = rememberLazyListState()
            LaunchedEffect(state.browseOffset, state.submittedQuery) {
                listState.scrollToItem(0)
            }
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.weight(1f),
            ) {
                items(listItems, key = { it.sortOrder }) { item ->
                    val selected = item.sortOrder == state.activeEntry?.sortOrder
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { controller.selectIndexItem(item) },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = item.headword,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            )
                            Text(
                                text = item.prefix3,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            if (state.submittedQuery == null) {
                HorizontalDivider()
                Row(
                    modifier = Modifier.fillMaxWidth().padding(8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = { controller.pageBrowse(-1) },
                        enabled = state.browseOffset > 0,
                    ) { Text("Prev") }
                    Text(
                        text = "${state.browseOffset + 1}–${state.browseOffset + state.browseItems.size}",
                        style = MaterialTheme.typography.labelMedium,
                    )
                    TextButton(
                        onClick = { controller.pageBrowse(1) },
                        enabled = state.browseOffset + state.browseItems.size < (state.metadata?.entryCount ?: 0),
                    ) { Text("Next") }
                }
            }
        }

        VerticalDivider()

        // Center: Definition detail
        DictionaryEntryDetailPane(
            entry = state.activeEntry,
            homonyms = state.homonyms,
            totalCount = state.metadata?.entryCount ?: 0,
            onSelectHomonym = controller::selectEntry,
            onPrev = { controller.stepEntry(-1) },
            onNext = { controller.stepEntry(1) },
            modifier = Modifier.weight(1f).fillMaxHeight().padding(20.dp),
        )

        // Optional right: A-Z 3-letter TOC
        if (showToc) {
            VerticalDivider()
            Column(modifier = Modifier.width(260.dp).fillMaxHeight().padding(12.dp)) {
                Text("Index (A–Z)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(state.tocBuckets, key = { it.letter }) { bucket ->
                        val expanded = state.expandedLetter == bucket.letter
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { controller.toggleLetter(bucket.letter) },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(bucket.letter, fontWeight = FontWeight.Bold)
                                Text("${bucket.totalCount}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        if (expanded) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(vertical = 6.dp, horizontal = 4.dp),
                            ) {
                                bucket.prefixes.forEach { prefix ->
                                    FilterChip(
                                        selected = false,
                                        onClick = { controller.jumpToSortOrder(prefix.firstSortOrder) },
                                        label = { Text(prefix.prefix3) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DictionaryEntryDetailPane(
    entry: DictionaryEntry?,
    homonyms: List<DictionaryEntry>,
    totalCount: Int,
    onSelectHomonym: (DictionaryEntry) -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (entry == null) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Search or select an entry.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    val scroll = rememberScrollState()
    LaunchedEffect(entry.sortOrder) { scroll.scrollTo(0) }

    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = entry.headword,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onPrev, enabled = entry.sortOrder > 0) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Previous entry")
                }
                Text(
                    text = "${entry.sortOrder + 1} / $totalCount",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                IconButton(onClick = onNext, enabled = entry.sortOrder < totalCount - 1) {
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Next entry")
                }
            }
        }

        if (homonyms.size > 1) {
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                homonyms.forEachIndexed { idx, h ->
                    FilterChip(
                        selected = h.sortOrder == entry.sortOrder,
                        onClick = { onSelectHomonym(h) },
                        label = { Text("${h.headword} (${idx + 1})") },
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        HorizontalDivider()
        Spacer(Modifier.height(12.dp))

        SelectionContainer(
            modifier = Modifier.weight(1f).verticalScroll(scroll),
        ) {
            SharedDictionaryHtmlText(html = entry.bodyHtml, fontSize = 17.sp)
        }
    }
}

/** Vocabulary flashcard screen backed by search history and random Lewis lexicon sampling. */
@Composable
fun DesktopVocabView(
    controller: DesktopDictionaryController,
    modifier: Modifier = Modifier,
) {
    val state by controller.state.collectAsState()
    val history by controller.searchHistory.collectAsState(initial = emptyList())
    val vocab = state.vocabSelection

    Box(
        modifier = modifier.fillMaxSize().padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (vocab == null) {
            CircularProgressIndicator()
            return@Box
        }
        Card(
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.width(640.dp),
        ) {
            Column(
                modifier = Modifier.padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = if (vocab.fromHistory) "From your lookup history" else "Random lexicon word",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    text = vocab.entry.headword,
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(20.dp))

                if (state.vocabRevealed) {
                    HorizontalDivider()
                    Spacer(Modifier.height(16.dp))
                    SelectionContainer(
                        modifier = Modifier.height(260.dp).verticalScroll(rememberScrollState()),
                    ) {
                        SharedDictionaryHtmlText(html = vocab.entry.bodyHtml, fontSize = 16.sp)
                    }
                    Spacer(Modifier.height(16.dp))
                }

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = controller::toggleVocabReveal) {
                        Text(if (state.vocabRevealed) "Hide definition" else "Show definition")
                    }
                    Button(onClick = { controller.nextVocab(history) }) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Next card")
                    }
                }
            }
        }
    }
}
