package com.ericmschmidt.classicsreader.desktop.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Help
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ericmschmidt.classicsreader.data.PreferencesState
import com.ericmschmidt.classicsreader.data.SharedPreferencesStore
import com.ericmschmidt.classicsreader.desktop.DesktopCatalogDownloadManager
import com.ericmschmidt.classicsreader.desktop.DesktopFileNotesRepository
import com.ericmschmidt.classicsreader.desktop.DesktopPublicationRepository
import com.ericmschmidt.classicsreader.desktop.DesktopReadingProgressStore
import com.ericmschmidt.classicsreader.reader.SharedWorkItem
import com.ericmschmidt.classicsreader.ui.SharedMarkdownDocument
import kotlinx.coroutines.launch
import java.io.InputStream

enum class DesktopDestination(val label: String, val icon: ImageVector) {
    Library("Library", Icons.Default.Book),
    Recent("Recent", Icons.Default.Bookmark),
    Reference("Reference", Icons.Default.School),
    Help("Help", Icons.AutoMirrored.Filled.Help),
    Settings("Settings", Icons.Default.Settings),
}

enum class DesktopReferenceTab(val label: String) {
    Dictionary("Dictionary"),
    Vocab("Vocabulary"),
    Grammar("Grammar"),
}

/** Root Compose Multiplatform Desktop shell matching the 5-slot Classics Reader navigation. */
@Composable
fun DesktopAppShell(
    appTitle: String,
    lightColorScheme: ColorScheme,
    darkColorScheme: ColorScheme,
    grammarWork: SharedWorkItem,
    aboutMarkdown: String,
    helpMarkdown: String,
    preferencesStore: SharedPreferencesStore,
    catalogManager: DesktopCatalogDownloadManager,
    publicationRepository: DesktopPublicationRepository,
    progressStore: DesktopReadingProgressStore,
    notesRepository: DesktopFileNotesRepository,
    dictionaryController: DesktopDictionaryController,
    openResource: (String) -> InputStream?,
    initialDarkTheme: Boolean = false,
    initialDestination: DesktopDestination = DesktopDestination.Library,
    initialReferenceTab: DesktopReferenceTab = DesktopReferenceTab.Dictionary,
    initialShowingReader: Boolean = false,
    initialActiveWorkId: String? = null,
    initialReaderPanels: Set<com.ericmschmidt.classicsreader.reader.WorkspacePanel> = setOf(com.ericmschmidt.classicsreader.reader.WorkspacePanel.SOURCE),
    initialChapterIndex: Int = 0,
    initialShowDictionaryToc: Boolean = false,
) {
    val scope = rememberCoroutineScope()
    val preferences by preferencesStore.preferencesFlow().collectAsState(initial = PreferencesState())
    val works by catalogManager.works.collectAsState()
    val downloadStates by catalogManager.downloadStates.collectAsState()
    val isRefreshing by catalogManager.isRefreshing.collectAsState()
    val dictState by dictionaryController.state.collectAsState()

    var darkTheme by remember { mutableStateOf(initialDarkTheme) }
    var destination by remember { mutableStateOf(initialDestination) }
    var referenceTab by remember { mutableStateOf(initialReferenceTab) }
    var activeReaderWorkId by remember { mutableStateOf<String?>(initialActiveWorkId) }
    var activeReaderIsTranslation by remember { mutableStateOf(false) }
    var showingReader by remember { mutableStateOf(initialShowingReader) }

    MaterialTheme(colorScheme = if (darkTheme) darkColorScheme else lightColorScheme) {
        Surface(
            color = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.fillMaxSize(),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Top bar with app title and persistent dictionary search bar
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                    ) {
                        Text(
                            text = appTitle,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Box(modifier = Modifier.weight(1f).padding(horizontal = 24.dp)) {
                            OutlinedTextField(
                                value = dictState.searchQuery,
                                onValueChange = dictionaryController::onQueryChange,
                                placeholder = { Text("Search dictionary (e.g. amo, gall-)…") },
                                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                                trailingIcon = {
                                    if (dictState.searchQuery.isNotEmpty()) {
                                        IconButton(onClick = dictionaryController::clearSearch) {
                                            Icon(Icons.Default.Close, contentDescription = "Clear search")
                                        }
                                    }
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(28.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .onPreviewKeyEvent { event ->
                                        if (event.type == KeyEventType.KeyUp && event.key == Key.Enter) {
                                            dictionaryController.search(dictState.searchQuery)
                                            showingReader = false
                                            destination = DesktopDestination.Reference
                                            referenceTab = DesktopReferenceTab.Dictionary
                                            true
                                        } else {
                                            false
                                        }
                                    },
                            )
                            DropdownMenu(
                                expanded = dictState.suggestions.isNotEmpty(),
                                onDismissRequest = dictionaryController::dismissSuggestions,
                            ) {
                                dictState.suggestions.forEach { item ->
                                    DropdownMenuItem(
                                        text = { Text(item.headword) },
                                        onClick = {
                                            dictionaryController.selectIndexItem(item)
                                            showingReader = false
                                            destination = DesktopDestination.Reference
                                            referenceTab = DesktopReferenceTab.Dictionary
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
                HorizontalDivider()

                Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    // 5-slot Navigation Rail
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxHeight().padding(top = 8.dp),
                    ) {
                        DesktopDestination.entries.forEach { dest ->
                            NavigationRailItem(
                                selected = !showingReader && destination == dest,
                                onClick = {
                                    showingReader = false
                                    destination = dest
                                },
                                icon = { Icon(dest.icon, contentDescription = dest.label) },
                                label = { Text(dest.label) },
                            )
                        }
                    }
                    VerticalDivider()

                    // Main Content
                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        if (showingReader) {
                            val work = works.firstOrNull { it.id == activeReaderWorkId }
                            DesktopReaderWorkspace(
                                work = work,
                                isTranslation = activeReaderIsTranslation,
                                isGrammar = false,
                                grammarWork = grammarWork,
                                publicationRepository = publicationRepository,
                                progressStore = progressStore,
                                notesRepository = notesRepository,
                                dictionaryController = dictionaryController,
                                textSizeSp = preferences.textSize,
                                showPageControls = preferences.showPageControls,
                                useWavyProgressSlider = preferences.useWavyProgressSlider,
                                onRecordRecentlyRead = { id -> scope.launch { preferencesStore.updateRecentlyRead(id) } },
                                initialPanels = initialReaderPanels,
                                initialChapterIndex = initialChapterIndex,
                            )
                        } else {
                            when (destination) {
                                DesktopDestination.Library -> DesktopLibraryView(
                                    works = works,
                                    downloadStates = downloadStates,
                                    displayType = preferences.displayType,
                                    isRefreshing = isRefreshing,
                                    openResource = openResource,
                                    onOpenWork = { workId, isTrans ->
                                        activeReaderWorkId = workId
                                        activeReaderIsTranslation = isTrans
                                        showingReader = true
                                    },
                                    onDownloadWork = catalogManager::enqueueDownload,
                                    onCancelDownload = catalogManager::cancelDownload,
                                    onDeleteDownload = catalogManager::deleteDownload,
                                    onRefreshCatalog = { scope.launch { catalogManager.refreshCatalog() } },
                                )

                                DesktopDestination.Recent -> {
                                    val recentId = preferences.recentlyRead.ifBlank { activeReaderWorkId.orEmpty() }
                                    val recentWork = works.firstOrNull { it.id == recentId }
                                    DesktopReaderWorkspace(
                                        work = recentWork,
                                        isTranslation = false,
                                        isGrammar = false,
                                        grammarWork = grammarWork,
                                        publicationRepository = publicationRepository,
                                        progressStore = progressStore,
                                        notesRepository = notesRepository,
                                        dictionaryController = dictionaryController,
                                        textSizeSp = preferences.textSize,
                                        showPageControls = preferences.showPageControls,
                                        useWavyProgressSlider = preferences.useWavyProgressSlider,
                                        onRecordRecentlyRead = { id -> scope.launch { preferencesStore.updateRecentlyRead(id) } },
                                    )
                                }

                                DesktopDestination.Reference -> Column(modifier = Modifier.fillMaxSize()) {
                                    PrimaryTabRow(selectedTabIndex = referenceTab.ordinal) {
                                        DesktopReferenceTab.entries.forEach { tab ->
                                            Tab(
                                                selected = referenceTab == tab,
                                                onClick = { referenceTab = tab },
                                                text = { Text(tab.label) },
                                            )
                                        }
                                    }
                                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                        when (referenceTab) {
                                            DesktopReferenceTab.Dictionary -> DesktopDictionaryView(
                                                controller = dictionaryController,
                                                initialShowToc = initialShowDictionaryToc,
                                            )
                                            DesktopReferenceTab.Vocab -> DesktopVocabView(controller = dictionaryController)
                                            DesktopReferenceTab.Grammar -> DesktopReaderWorkspace(
                                                work = grammarWork,
                                                isTranslation = false,
                                                isGrammar = true,
                                                grammarWork = grammarWork,
                                                publicationRepository = publicationRepository,
                                                progressStore = progressStore,
                                                notesRepository = notesRepository,
                                                dictionaryController = dictionaryController,
                                                textSizeSp = preferences.textSize,
                                                showPageControls = preferences.showPageControls,
                                                useWavyProgressSlider = preferences.useWavyProgressSlider,
                                                onRecordRecentlyRead = {},
                                                initialChapterIndex = initialChapterIndex,
                                            )
                                        }
                                    }
                                }

                                DesktopDestination.Help -> {
                                    var helpTab by remember { mutableStateOf(0) }
                                    Column(modifier = Modifier.fillMaxSize()) {
                                        PrimaryTabRow(selectedTabIndex = helpTab) {
                                            Tab(selected = helpTab == 0, onClick = { helpTab = 0 }, text = { Text("About") })
                                            Tab(selected = helpTab == 1, onClick = { helpTab = 1 }, text = { Text("Help") })
                                        }
                                        SharedMarkdownDocument(
                                            markdown = if (helpTab == 0) aboutMarkdown else helpMarkdown,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }

                                DesktopDestination.Settings -> DesktopSettingsView(
                                    preferences = preferences,
                                    darkTheme = darkTheme,
                                    onToggleDarkTheme = { darkTheme = it },
                                    onUpdateTextSize = { sz -> scope.launch { preferencesStore.updateTextSize(sz) } },
                                    onUpdateShowControls = { v -> scope.launch { preferencesStore.updateShowPageControls(v) } },
                                    onUpdateWavySlider = { v -> scope.launch { preferencesStore.updateUseWavyProgressSlider(v) } },
                                    onUpdateDisplayType = { t -> scope.launch { preferencesStore.updateDisplayType(t) } },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopSettingsView(
    preferences: PreferencesState,
    darkTheme: Boolean,
    onToggleDarkTheme: (Boolean) -> Unit,
    onUpdateTextSize: (Int) -> Unit,
    onUpdateShowControls: (Boolean) -> Unit,
    onUpdateWavySlider: (Boolean) -> Unit,
    onUpdateDisplayType: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(28.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)

        Card(modifier = Modifier.width(640.dp)) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text("Dark appearance", style = MaterialTheme.typography.titleMedium)
                        Text("Use dark Material 3 palette", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = darkTheme, onCheckedChange = onToggleDarkTheme)
                }

                HorizontalDivider()

                Column {
                    Text("Reader text size: ${preferences.textSize} pt", style = MaterialTheme.typography.titleMedium)
                    Slider(
                        value = preferences.textSize.toFloat(),
                        onValueChange = { onUpdateTextSize(it.toInt()) },
                        valueRange = 14f..32f,
                        steps = 17,
                    )
                }

                HorizontalDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text("Show chapter navigation bar", style = MaterialTheme.typography.titleMedium)
                        Text("Display bottom Prev/Next controls in the reader", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = preferences.showPageControls, onCheckedChange = onUpdateShowControls)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text("Use progress slider", style = MaterialTheme.typography.titleMedium)
                        Text("Show interactive section scrubber alongside arrows", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = preferences.useWavyProgressSlider, onCheckedChange = onUpdateWavySlider)
                }

                HorizontalDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Library layout", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = preferences.displayType != "Grid",
                            onClick = { onUpdateDisplayType("List") },
                            label = { Text("List") },
                        )
                        FilterChip(
                            selected = preferences.displayType == "Grid",
                            onClick = { onUpdateDisplayType("Grid") },
                            label = { Text("Grid") },
                        )
                    }
                }
            }
        }
    }
}
