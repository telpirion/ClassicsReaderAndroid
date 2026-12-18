package com.telpirion.compose.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.layout.AnimatedPane
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffoldRole
import androidx.compose.material3.adaptive.layout.PaneAdaptedValue
import androidx.compose.material3.adaptive.navigation.NavigableListDetailPaneScaffold
import androidx.compose.material3.adaptive.navigation.rememberListDetailPaneScaffoldNavigator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSerializable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ericmschmidt.classicsreader.data.DictionaryEntry
import com.ericmschmidt.classicsreader.data.DictionaryIndexItem
import com.ericmschmidt.classicsreader.data.PreferencesDataStore
import com.ericmschmidt.classicsreader.data.PreferencesState
import com.ericmschmidt.classicsreader.data.TocLetterBucket
import com.ericmschmidt.classicsreader.data.TocPrefix
import com.ericmschmidt.classicsreader.dictionary.DictionaryUiState
import com.telpirion.compose.R
import com.telpirion.compose.ui.components.PageControls
import com.telpirion.compose.ui.components.TopBarAction
import com.telpirion.compose.ui.components.formatDictionaryHtml
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.serializer
import com.ericmschmidt.classicsreader.R as CoreResources

const val DICTIONARY_BROWSE_LIST_TAG = "DictionaryBrowseList"
const val DICTIONARY_HEADWORD_TAG = "DictionaryHeadword"
const val DICTIONARY_ENTRY_CONTENT_TAG = "DictionaryEntryContent"
const val DICTIONARY_TOC_BUTTON_TAG = "DictionaryTocButton"
const val DICTIONARY_TOC_LIST_TAG = "DictionaryTocList"

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun DictionaryScreen(
    uiState: DictionaryUiState,
    onRetryLoad: () -> Unit,
    onLoadBrowseWindow: (Int) -> Unit,
    onSelectEntry: (sortOrder: Int, recordHistory: Boolean) -> Unit,
    onStepPage: (Int) -> Unit,
    onClearSearch: () -> Unit,
    onToggleTocLetter: (String) -> Unit,
    onJumpToTocPrefix: (TocPrefix) -> Unit,
    onConsumeScrollRequest: () -> Unit,
    setTopBarActions: (List<TopBarAction>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val preferencesDataStore = remember(context) { PreferencesDataStore(context) }
    val preferences by preferencesDataStore.preferencesFlow().collectAsState(initial = PreferencesState())
    val textSizeSp = preferences.textSize.toFloat().coerceIn(14f, 40f)
    val showPageControls = preferences.showPageControls

    val scaffoldNavigator = rememberListDetailPaneScaffoldNavigator<Int>()
    val scope = rememberCoroutineScope()
    val tocLabel = stringResource(R.string.screen_toc)

    val openToc: () -> Unit = {
        scope.launch {
            scaffoldNavigator.navigateTo(ListDetailPaneScaffoldRole.Extra)
        }
    }

    LaunchedEffect(tocLabel) {
        setTopBarActions(listOf(TopBarAction(tocLabel, openToc)))
    }

    var lastHandledOpenRequestId by rememberSerializable(stateSerializer = Int.serializer()) {
        mutableStateOf(0)
    }
    LaunchedEffect(uiState.openDetailRequestId) {
        if (uiState.openDetailRequestId == 0) {
            lastHandledOpenRequestId = 0
        } else if (uiState.openDetailRequestId != lastHandledOpenRequestId) {
            lastHandledOpenRequestId = uiState.openDetailRequestId
            scaffoldNavigator.navigateTo(
                ListDetailPaneScaffoldRole.Detail,
                uiState.activeEntry?.sortOrder,
            )
        }
    }

    when {
        uiState.isLoading && uiState.metadata == null && uiState.activeEntry == null && uiState.searchResults == null -> {
            Column(
                modifier = modifier
                    .fillMaxSize()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                CircularProgressIndicator()
                Spacer(Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.dictionary_loading),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            return
        }

        uiState.errorMessage != null && uiState.metadata == null -> {
            Column(
                modifier = modifier
                    .fillMaxSize()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = uiState.errorMessage.orEmpty(),
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(16.dp))
                Button(onClick = onRetryLoad) {
                    Text(stringResource(R.string.action_retry))
                }
            }
            return
        }
    }

    NavigableListDetailPaneScaffold(
        modifier = modifier.fillMaxSize(),
        navigator = scaffoldNavigator,
        listPane = {
            AnimatedPane {
                DictionaryBrowsePane(
                    uiState = uiState,
                    onLoadBrowseWindow = onLoadBrowseWindow,
                    onSelectEntry = { sortOrder ->
                        onSelectEntry(sortOrder, uiState.searchResults != null)
                        scope.launch {
                            scaffoldNavigator.navigateTo(ListDetailPaneScaffoldRole.Detail, sortOrder)
                        }
                    },
                    onClearSearch = onClearSearch,
                    onOpenToc = openToc,
                    onConsumeScrollRequest = onConsumeScrollRequest,
                )
            }
        },
        detailPane = {
            AnimatedPane {
                val isSinglePane =
                    scaffoldNavigator.scaffoldValue[ListDetailPaneScaffoldRole.List] == PaneAdaptedValue.Hidden
                DictionaryDetailPane(
                    entry = uiState.activeEntry,
                    homonyms = uiState.activeHomonyms,
                    totalCount = uiState.totalCount,
                    dictionaryTitle = uiState.metadata?.title.orEmpty(),
                    hasEmptySearchResults = uiState.searchResults?.isEmpty() == true && !uiState.stemTooShort,
                    textSizeSp = textSizeSp,
                    showPageControls = showPageControls,
                    canGoPrevious = uiState.canGoPrevious,
                    canGoNext = uiState.canGoNext,
                    showBackButton = isSinglePane,
                    onBack = { scope.launch { scaffoldNavigator.navigateBack() } },
                    onSelectHomonym = { sortOrder -> onSelectEntry(sortOrder, false) },
                    onStepPage = { delta ->
                        onStepPage(delta)
                        if (scaffoldNavigator.currentDestination?.pane != ListDetailPaneScaffoldRole.Detail) {
                            scope.launch {
                                scaffoldNavigator.navigateTo(
                                    ListDetailPaneScaffoldRole.Detail,
                                    uiState.activeEntry?.sortOrder,
                                )
                            }
                        }
                    },
                    onOpenToc = openToc,
                )
            }
        },
        extraPane = {
            if (scaffoldNavigator.scaffoldValue[ListDetailPaneScaffoldRole.Extra] != PaneAdaptedValue.Hidden) {
                AnimatedPane {
                    DictionaryTocPane(
                        buckets = uiState.tocBuckets,
                        expandedLetter = uiState.expandedLetter,
                        onToggleLetter = onToggleTocLetter,
                        onJumpToPrefix = { prefix ->
                            onJumpToTocPrefix(prefix)
                            scope.launch {
                                scaffoldNavigator.navigateTo(ListDetailPaneScaffoldRole.List)
                            }
                        },
                        onClose = { scope.launch { scaffoldNavigator.navigateBack() } },
                    )
                }
            }
        },
    )
}

@Composable
private fun DictionaryBrowsePane(
    uiState: DictionaryUiState,
    onLoadBrowseWindow: (Int) -> Unit,
    onSelectEntry: (Int) -> Unit,
    onClearSearch: () -> Unit,
    onOpenToc: () -> Unit,
    onConsumeScrollRequest: () -> Unit,
) {
    val listState = rememberLazyListState()
    val results = uiState.searchResults

    LaunchedEffect(listState, results, uiState.totalCount) {
        if (results == null && uiState.totalCount > 0) {
            snapshotFlow { listState.firstVisibleItemIndex }
                .distinctUntilChanged()
                .collect { index -> onLoadBrowseWindow(index) }
        }
    }

    LaunchedEffect(uiState.scrollToSortOrder, results) {
        val target = uiState.scrollToSortOrder ?: return@LaunchedEffect
        if (results == null && target in 0 until uiState.totalCount) {
            listState.scrollToItem(target)
        }
        onConsumeScrollRequest()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                val heading = if (results != null) {
                    if (uiState.stemTooShort) {
                        stringResource(R.string.dictionary_stem_search_title)
                    } else {
                        stringResource(R.string.dictionary_results_count, results.size, uiState.searchQuery)
                    }
                } else {
                    stringResource(
                        R.string.dictionary_entry_count,
                        uiState.metadata?.title?.ifBlank { stringResource(CoreResources.string.nav_drawer_dictionary) }
                            ?: stringResource(CoreResources.string.nav_drawer_dictionary),
                        uiState.totalCount,
                    )
                }
                Text(
                    text = heading,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (results != null) {
                TextButton(onClick = onClearSearch) {
                    Text(stringResource(R.string.action_clear))
                }
            }
            TextButton(
                onClick = onOpenToc,
                modifier = Modifier.testTag(DICTIONARY_TOC_BUTTON_TAG),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.List,
                    contentDescription = null,
                )
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.dictionary_toc_short))
            }
        }
        HorizontalDivider()

        when {
            uiState.stemTooShort -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.dictionary_stem_too_short, uiState.minStemLength),
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            results != null && results.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(CoreResources.string.dictionary_query_no_results),
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            results != null -> {
                val resultsListState = rememberLazyListState()
                LazyColumn(
                    state = resultsListState,
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag(DICTIONARY_BROWSE_LIST_TAG),
                    contentPadding = PaddingValues(vertical = 4.dp),
                ) {
                    items(items = results, key = { it.sortOrder }) { item ->
                        DictionaryBrowseRow(
                            item = item,
                            isSelected = item.sortOrder == uiState.activeEntry?.sortOrder,
                            sectionHeader = null,
                            onClick = { onSelectEntry(item.sortOrder) },
                        )
                    }
                }
            }

            else -> {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag(DICTIONARY_BROWSE_LIST_TAG),
                    contentPadding = PaddingValues(vertical = 4.dp),
                ) {
                    items(count = uiState.totalCount, key = { it }) { index ->
                        val item = uiState.browseItems[index]
                        if (item == null) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .padding(horizontal = 16.dp),
                            )
                        } else {
                            val prev = uiState.browseItems[index - 1]
                            val header = if (index == 0 || (prev != null && prev.prefix3 != item.prefix3)) {
                                item.prefix3
                            } else {
                                null
                            }
                            DictionaryBrowseRow(
                                item = item,
                                isSelected = item.sortOrder == uiState.activeEntry?.sortOrder,
                                sectionHeader = header,
                                onClick = { onSelectEntry(item.sortOrder) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DictionaryBrowseRow(
    item: DictionaryIndexItem,
    isSelected: Boolean,
    sectionHeader: String?,
    onClick: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        if (sectionHeader != null) {
            Text(
                text = sectionHeader,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    if (isSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
                )
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = item.headword,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (isSelected) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DictionaryDetailPane(
    entry: DictionaryEntry?,
    homonyms: List<DictionaryEntry>,
    totalCount: Int,
    dictionaryTitle: String,
    hasEmptySearchResults: Boolean,
    textSizeSp: Float,
    showPageControls: Boolean,
    canGoPrevious: Boolean,
    canGoNext: Boolean,
    showBackButton: Boolean,
    onBack: () -> Unit,
    onSelectHomonym: (Int) -> Unit,
    onStepPage: (Int) -> Unit,
    onOpenToc: () -> Unit,
) {
    if (entry == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = if (hasEmptySearchResults) {
                    stringResource(CoreResources.string.dictionary_query_no_results)
                } else {
                    stringResource(R.string.dictionary_select_entry)
                },
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        return
    }

    val scrollState = rememberScrollState()
    var lastScrolledSortOrder by rememberSerializable(stateSerializer = Int.serializer()) {
        mutableStateOf(entry.sortOrder)
    }
    LaunchedEffect(entry.sortOrder) {
        if (entry.sortOrder != lastScrolledSortOrder) {
            lastScrolledSortOrder = entry.sortOrder
            scrollState.scrollTo(0)
        }
    }

    val colors = MaterialTheme.colorScheme
    val formattedBody = remember(entry.bodyHtml, colors) {
        formatDictionaryHtml(entry.bodyHtml, colors)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showBackButton) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back),
                    )
                }
            } else {
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = entry.headword,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .testTag(DICTIONARY_HEADWORD_TAG),
            )
            if (totalCount > 0) {
                Text(
                    text = "${entry.sortOrder + 1} / $totalCount",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
            IconButton(onClick = onOpenToc) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.List,
                    contentDescription = stringResource(R.string.screen_toc),
                )
            }
        }

        if (homonyms.size > 1) {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                homonyms.forEachIndexed { idx, hom ->
                    FilterChip(
                        selected = hom.sortOrder == entry.sortOrder,
                        onClick = { onSelectHomonym(hom.sortOrder) },
                        label = { Text("${hom.headword} (${idx + 1})") },
                    )
                }
            }
        }

        HorizontalDivider()

        SelectionContainer(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Text(
                text = formattedBody,
                fontSize = textSizeSp.sp,
                lineHeight = (textSizeSp * 1.45f).sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(DICTIONARY_ENTRY_CONTENT_TAG),
            )
        }

        if (dictionaryTitle.isNotBlank()) {
            Text(
                text = dictionaryTitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }

        if (showPageControls && totalCount > 1) {
            HorizontalDivider()
            PageControls(
                onPrev = { onStepPage(-1) },
                onNext = { onStepPage(1) },
                prevEnabled = canGoPrevious,
                nextEnabled = canGoNext,
                modifier = Modifier.padding(vertical = 4.dp),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DictionaryTocPane(
    buckets: List<TocLetterBucket>,
    expandedLetter: String?,
    onToggleLetter: (String) -> Unit,
    onJumpToPrefix: (TocPrefix) -> Unit,
    onClose: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.screen_toc),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onClose) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.cd_close_search),
                    )
                }
            }
            HorizontalDivider()
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag(DICTIONARY_TOC_LIST_TAG),
                contentPadding = PaddingValues(vertical = 4.dp),
            ) {
                items(items = buckets, key = { it.letter }) { bucket ->
                    val isExpanded = expandedLetter == bucket.letter
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onToggleLetter(bucket.letter) }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = bucket.letter,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = bucket.totalCount.toString(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(end = 8.dp),
                        )
                        Icon(
                            imageVector = if (isExpanded) {
                                Icons.Default.KeyboardArrowUp
                            } else {
                                Icons.Default.KeyboardArrowDown
                            },
                            contentDescription = null,
                        )
                    }
                    if (isExpanded) {
                        FlowRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            bucket.prefixes.forEach { prefix ->
                                AssistChip(
                                    onClick = { onJumpToPrefix(prefix) },
                                    label = { Text("${prefix.prefix3} (${prefix.entryCount})") },
                                )
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                }
            }
        }
    }
}
