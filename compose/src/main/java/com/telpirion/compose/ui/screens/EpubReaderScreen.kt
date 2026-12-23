package com.telpirion.compose.ui.screens

import android.app.Application
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Button
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.layout.AnimatedPane
import androidx.compose.material3.adaptive.layout.PaneAdaptedValue
import androidx.compose.material3.adaptive.layout.SupportingPaneScaffoldRole
import androidx.compose.material3.adaptive.navigation.NavigableSupportingPaneScaffold
import androidx.compose.material3.adaptive.navigation.rememberSupportingPaneScaffoldNavigator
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ericmschmidt.classicsreader.data.PreferencesDataStore
import com.ericmschmidt.classicsreader.data.PreferencesState
import com.ericmschmidt.classicsreader.data.WorkInfo
import com.ericmschmidt.classicsreader.reader.EpubReaderUiState
import com.ericmschmidt.classicsreader.reader.EpubReaderViewModel
import com.ericmschmidt.classicsreader.reader.NotesFilter
import com.ericmschmidt.classicsreader.reader.NotesViewModel
import com.ericmschmidt.classicsreader.reader.ReaderController
import com.ericmschmidt.classicsreader.reader.ReaderFormatting
import com.ericmschmidt.classicsreader.reader.ReaderJumpCommand
import com.ericmschmidt.classicsreader.reader.ReaderLocation
import com.ericmschmidt.classicsreader.reader.ReaderNote
import com.ericmschmidt.classicsreader.reader.ReaderTocItem
import com.ericmschmidt.classicsreader.reader.ReadiumOpenedPublication
import com.telpirion.compose.R
import com.telpirion.compose.ui.components.EPUB_FRAGMENT_TAG_PREFIX
import com.telpirion.compose.ui.components.NoteEditorDialog
import com.telpirion.compose.ui.components.PageControls
import com.telpirion.compose.ui.components.ReaderNoteCard
import com.telpirion.compose.ui.components.ReadiumNavigatorController
import com.telpirion.compose.ui.components.ReadiumNavigatorHost
import com.telpirion.compose.ui.components.SupportingPaneTemplate
import com.telpirion.compose.ui.components.TopBarAction
import com.telpirion.compose.ui.components.WavyReadingProgressSlider
import com.telpirion.compose.ui.components.toEpubPreferences
import kotlinx.coroutines.launch
import com.ericmschmidt.classicsreader.R as CoreResources

const val READING_SCREEN_TAG = "ReadingScreen"
const val READER_POSITION_TAG = "ReaderPosition"
const val GRAMMAR_SECTION_FIELD_TAG = "GrammarSectionField"
const val GRAMMAR_SECTION_GO_TAG = "GrammarSectionGo"
const val READER_TOC_FILTER_TAG = "ReaderTocFilter"
const val READER_TOC_LIST_TAG = "ReaderTocList"
const val COMPANION_PAGE_CONTROLS_TAG = "CompanionPageControls"
const val READER_LOADING_DONUT_TAG = "ReaderLoadingDonut"
const val READER_NOTES_ADD_BUTTON_TAG = "ReaderNotesAddButton"
const val READER_PAGE_NOTE_INDICATOR_TAG = "ReaderPageNoteIndicator"

enum class SupportingPaneContent {
    Translation,
    TableOfContents,
    Notes,
}

@Composable
fun EpubReaderScreen(
    workId: String?,
    isTranslation: Boolean,
    onLookupWord: (String) -> Unit,
    setTopBarActions: (List<TopBarAction>) -> Unit,
    modifier: Modifier = Modifier,
    isGrammar: Boolean = false,
    catalogWorks: List<WorkInfo> = emptyList(),
    notesViewModel: NotesViewModel? = null,
) {
    if (LocalInspectionMode.current) {
        Box(modifier = modifier.fillMaxSize().testTag(READING_SCREEN_TAG))
        return
    }

    val context = LocalContext.current
    val preferencesDataStore = remember(context) { PreferencesDataStore(context) }
    val preferences by remember(preferencesDataStore) {
        preferencesDataStore.preferencesFlow()
    }.collectAsState(initial = PreferencesState())

    val resolvedWorkId = when {
        isGrammar -> "grammar"
        workId.isNullOrEmpty() -> preferences.recentlyRead
        else -> workId
    }

    val workInfo = remember(resolvedWorkId, isGrammar, catalogWorks) {
        when {
            isGrammar -> EpubReaderViewModel.resolveWorkInfo(resolvedWorkId, true)
            resolvedWorkId.isBlank() -> null
            else -> catalogWorks.firstOrNull { it.id == resolvedWorkId }
                ?: EpubReaderViewModel.resolveWorkInfo(resolvedWorkId, false)
        }
    }

    if (workInfo == null || (!isGrammar && !workInfo.isBundled && workInfo.epubAsset.isBlank())) {
        LaunchedEffect(isGrammar, resolvedWorkId, workInfo?.epubAsset) { setTopBarActions(emptyList()) }
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = if (workInfo != null && !workInfo.isBundled) {
                    stringResource(R.string.reader_book_not_downloaded)
                } else {
                    stringResource(CoreResources.string.reading_no_book_open)
                },
                textAlign = TextAlign.Center,
            )
        }
        return
    }

    val viewModel: EpubReaderViewModel = viewModel(
        key = "${workInfo.id}_${isTranslation}_${isGrammar}_${workInfo.epubAsset}",
        factory = remember(context, workInfo, isTranslation) {
            EpubReaderViewModel.factory(
                application = context.applicationContext as Application,
                workInfo = workInfo,
                isTranslation = isTranslation,
            )
        },
    )
    val resolvedNotesViewModel: NotesViewModel = notesViewModel ?: viewModel(
        factory = remember(context) {
            NotesViewModel.factory(context.applicationContext as Application)
        },
    )
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val allNotes by resolvedNotesViewModel.notes.collectAsStateWithLifecycle()
    val workNotes = remember(allNotes, uiState.workId) {
        NotesFilter.forWork(allNotes, uiState.workId)
    }
    val pageNotes = remember(workNotes, uiState.workId, uiState.isTranslation, uiState.currentLocation) {
        NotesFilter.forPage(
            notes = workNotes,
            workId = uiState.workId,
            isTranslation = uiState.isTranslation,
            currentLocation = uiState.currentLocation,
        )
    }

    EpubReaderScreenContent(
        uiState = uiState,
        textSizeSp = preferences.textSize,
        showPageControls = preferences.showPageControls,
        useWavyProgressSlider = preferences.useWavyProgressSlider,
        workNotes = workNotes,
        pageNotes = pageNotes,
        onRetryLoad = viewModel::retryLoad,
        onLocationChanged = viewModel::onLocationChanged,
        onTocFilterChange = viewModel::onTocFilterChange,
        onJumpToHref = viewModel::jumpToHref,
        onJumpToAnchor = viewModel::jumpToAnchor,
        onConsumePendingJump = viewModel::consumePendingJump,
        onSectionQueryChange = viewModel::onSectionQueryChange,
        onJumpToSection = { viewModel.jumpToSection() },
        onOpenOrSyncCompanion = viewModel::openOrSyncCompanion,
        onConsumePendingCompanionJump = viewModel::consumePendingCompanionJump,
        onSaveNote = { existing, excerpt, body ->
            val loc = uiState.currentLocation
            resolvedNotesViewModel.saveNote(
                existingNote = existing,
                workId = uiState.workId,
                workTitle = uiState.title,
                isTranslation = uiState.isTranslation,
                locationLabel = uiState.positionLabel,
                position = loc?.position,
                chapterFilename = loc?.chapterFilename,
                anchorId = loc?.fragment,
                progression = loc?.progression,
                totalProgression = loc?.totalProgression,
                excerpt = excerpt,
                body = body,
            )
        },
        onDeleteNote = resolvedNotesViewModel::deleteNote,
        onLookupWord = onLookupWord,
        setTopBarActions = setTopBarActions,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
private fun EpubReaderScreenContent(
    uiState: EpubReaderUiState,
    textSizeSp: Int,
    showPageControls: Boolean,
    useWavyProgressSlider: Boolean,
    workNotes: List<ReaderNote>,
    pageNotes: List<ReaderNote>,
    onRetryLoad: () -> Unit,
    onLocationChanged: (ReaderLocation) -> Unit,
    onTocFilterChange: (String) -> Unit,
    onJumpToHref: (String) -> Unit,
    onJumpToAnchor: (chapterFilename: String, anchorId: String?, progression: Double?, position: Int?) -> Unit,
    onConsumePendingJump: (Int) -> Unit,
    onSectionQueryChange: (String) -> Unit,
    onJumpToSection: () -> Unit,
    onOpenOrSyncCompanion: (String?) -> Unit,
    onConsumePendingCompanionJump: (Int) -> Unit,
    onSaveNote: (existingNote: ReaderNote?, excerpt: String, body: String) -> Unit,
    onDeleteNote: (String) -> Unit,
    onLookupWord: (String) -> Unit,
    setTopBarActions: (List<TopBarAction>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scaffoldNavigator = rememberSupportingPaneScaffoldNavigator<SupportingPaneContent>()
    val scope = rememberCoroutineScope()
    val isDarkTheme = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val epubPreferences = remember(textSizeSp, isDarkTheme) {
        toEpubPreferences(textSizeSp = textSizeSp, isDarkTheme = isDarkTheme)
    }

    val primaryOpened = uiState.publication as? ReadiumOpenedPublication
    val primaryController = remember(primaryOpened) {
        primaryOpened?.let(::ReadiumNavigatorController)
    }
    var isPrimaryContentReady by remember(primaryOpened) { mutableStateOf(false) }
    var scrubPreview by remember(primaryOpened) { mutableStateOf<Float?>(null) }

    var pendingNoteExcerpt by remember { mutableStateOf<String?>(null) }
    var editingNote by remember { mutableStateOf<ReaderNote?>(null) }

    val companionOpened = uiState.companionPublication as? ReadiumOpenedPublication
    val companionController = remember(companionOpened) {
        companionOpened?.let(::ReadiumNavigatorController)
    }

    LaunchedEffect(primaryController, uiState.pendingJump) {
        val controller = primaryController ?: return@LaunchedEffect
        val cmd = uiState.pendingJump ?: return@LaunchedEffect
        executeJump(controller, cmd)
        onConsumePendingJump(cmd.id)
    }

    LaunchedEffect(companionController, uiState.pendingCompanionJump) {
        val controller = companionController ?: return@LaunchedEffect
        val cmd = uiState.pendingCompanionJump ?: return@LaunchedEffect
        executeJump(controller, cmd)
        onConsumePendingCompanionJump(cmd.id)
    }

    val switchViewLabel = if (uiState.isTranslation) {
        stringResource(R.string.action_switch_view_source)
    } else {
        stringResource(R.string.action_switch_view_english)
    }
    val tocLabel = stringResource(R.string.screen_toc)
    val notesBaseLabel = stringResource(R.string.screen_notes)
    val notesMenuLabel = if (workNotes.isNotEmpty()) "$notesBaseLabel (${workNotes.size})" else notesBaseLabel

    LaunchedEffect(uiState.workId, uiState.isTranslation, uiState.isGrammar, uiState.hasCompanion, notesMenuLabel) {
        val actions = buildList {
            if (!uiState.isGrammar && uiState.hasCompanion) {
                add(
                    TopBarAction(switchViewLabel) {
                        scope.launch {
                            scaffoldNavigator.navigateTo(
                                SupportingPaneScaffoldRole.Supporting,
                                contentKey = SupportingPaneContent.Translation,
                            )
                        }
                    },
                )
            }
            add(
                TopBarAction(tocLabel) {
                    scope.launch {
                        scaffoldNavigator.navigateTo(
                            SupportingPaneScaffoldRole.Supporting,
                            contentKey = SupportingPaneContent.TableOfContents,
                        )
                    }
                },
            )
            add(
                TopBarAction(notesMenuLabel) {
                    scope.launch {
                        scaffoldNavigator.navigateTo(
                            SupportingPaneScaffoldRole.Supporting,
                            contentKey = SupportingPaneContent.Notes,
                        )
                    }
                },
            )
        }
        setTopBarActions(actions)
    }

    val supportingVisible =
        scaffoldNavigator.scaffoldValue[SupportingPaneScaffoldRole.Supporting] != PaneAdaptedValue.Hidden
    val activeSupporting = scaffoldNavigator.currentDestination?.contentKey

    LaunchedEffect(supportingVisible, activeSupporting, primaryOpened) {
        if (supportingVisible && activeSupporting == SupportingPaneContent.Translation && primaryOpened != null) {
            val anchor = primaryController?.firstVisibleAnchorId()
            onOpenOrSyncCompanion(anchor)
        }
    }

    val currentProgressFraction = remember(uiState.currentLocation, uiState.totalPositions) {
        val loc = uiState.currentLocation
        val totalProg = loc?.totalProgression
        val pos = loc?.position
        when {
            totalProg != null -> totalProg.toFloat().coerceIn(0f, 1f)
            pos != null && uiState.totalPositions > 1 ->
                ((pos - 1).toFloat() / (uiState.totalPositions - 1).toFloat()).coerceIn(0f, 1f)
            else -> 0f
        }
    }

    val displayedPositionLabel = scrubPreview?.let { preview ->
        ReaderFormatting.formatProgressionPreview(preview.toDouble(), uiState.totalPositions)
    } ?: uiState.positionLabel

    NavigableSupportingPaneScaffold(
        modifier = modifier,
        navigator = scaffoldNavigator,
        mainPane = {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = uiState.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (pageNotes.isNotEmpty()) {
                        PageNoteIndicatorBadge(
                            count = pageNotes.size,
                            onClick = {
                                scope.launch {
                                    scaffoldNavigator.navigateTo(
                                        SupportingPaneScaffoldRole.Supporting,
                                        contentKey = SupportingPaneContent.Notes,
                                    )
                                }
                            },
                        )
                    }
                }

                if (uiState.isGrammar && uiState.hasSectionIndex) {
                    GrammarSectionJumpBar(
                        query = uiState.sectionQuery,
                        notFound = uiState.sectionJumpNotFound,
                        onQueryChange = onSectionQueryChange,
                        onJump = onJumpToSection,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }

                Spacer(Modifier.height(4.dp))

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .testTag(READING_SCREEN_TAG),
                    contentAlignment = Alignment.Center,
                ) {
                    if (uiState.errorMessage != null) {
                        ReaderErrorState(
                            message = uiState.errorMessage.orEmpty(),
                            onRetry = onRetryLoad,
                        )
                    } else {
                        if (primaryOpened != null && primaryController != null) {
                            ReadiumNavigatorHost(
                                opened = primaryOpened,
                                fragmentTag = "${EPUB_FRAGMENT_TAG_PREFIX}primary_${uiState.workId}_${uiState.isTranslation}",
                                initialLocation = uiState.initialLocation,
                                preferences = epubPreferences,
                                controller = primaryController,
                                onLocationChanged = onLocationChanged,
                                onLookupSelection = onLookupWord,
                                onAddNoteSelection = { excerpt ->
                                    pendingNoteExcerpt = excerpt
                                    scope.launch {
                                        scaffoldNavigator.navigateTo(
                                            SupportingPaneScaffoldRole.Supporting,
                                            contentKey = SupportingPaneContent.Notes,
                                        )
                                    }
                                },
                                onContentReady = { isPrimaryContentReady = true },
                                modifier = Modifier.fillMaxSize(),
                            )
                        }

                        if (uiState.isLoading || !isPrimaryContentReady) {
                            Surface(
                                color = MaterialTheme.colorScheme.background,
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxSize(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center,
                                ) {
                                    CircularWavyProgressIndicator(
                                        modifier = Modifier.testTag(READER_LOADING_DONUT_TAG),
                                    )
                                    Spacer(Modifier.height(12.dp))
                                    Text(stringResource(R.string.reader_loading))
                                }
                            }
                        }
                    }
                }

                if (displayedPositionLabel.isNotBlank()) {
                    Text(
                        text = displayedPositionLabel,
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.End,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                            .testTag(READER_POSITION_TAG),
                    )
                }

                if (showPageControls && primaryController != null) {
                    if (useWavyProgressSlider) {
                        WavyReadingProgressSlider(
                            progress = currentProgressFraction,
                            onScrubPreviewChange = { scrubPreview = it },
                            onSeekToProgression = { fraction ->
                                primaryController.goToTotalProgression(fraction.toDouble(), animated = false)
                            },
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    } else {
                        PageControls(
                            onPrev = { primaryController.goBackward() },
                            onNext = { primaryController.goForward() },
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }
        },
        supportingPane = {
            if (activeSupporting != null) {
                AnimatedPane {
                    if (supportingVisible) {
                        when (activeSupporting) {
                            SupportingPaneContent.TableOfContents -> {
                                EpubTocPane(
                                    items = uiState.filteredTocItems,
                                    filter = uiState.tocFilter,
                                    onFilterChange = onTocFilterChange,
                                    onItemClick = { item ->
                                        onJumpToHref(item.href)
                                        scope.launch { scaffoldNavigator.navigateBack() }
                                    },
                                    onClose = { scope.launch { scaffoldNavigator.navigateBack() } },
                                )
                            }

                            SupportingPaneContent.Translation -> {
                                if (!uiState.isGrammar) {
                                    CompanionTranslationPane(
                                        title = uiState.companionTitle,
                                        workId = uiState.workId,
                                        isLoading = uiState.isCompanionLoading,
                                        errorMessage = uiState.companionError,
                                        opened = companionOpened,
                                        controller = companionController,
                                        initialTarget = uiState.companionInitialTarget,
                                        preferences = epubPreferences,
                                        onSync = {
                                            scope.launch {
                                                val anchor = primaryController?.firstVisibleAnchorId()
                                                onOpenOrSyncCompanion(anchor)
                                            }
                                        },
                                        onClose = { scope.launch { scaffoldNavigator.navigateBack() } },
                                    )
                                }
                            }

                            SupportingPaneContent.Notes -> {
                                ReaderNotesPane(
                                    pageNotes = pageNotes,
                                    allWorkNotes = workNotes,
                                    onAddNote = { pendingNoteExcerpt = "" },
                                    onJumpToNote = { note ->
                                        if (note.hasLocationTarget) {
                                            onJumpToAnchor(
                                                note.chapterFilename.orEmpty(),
                                                note.anchorId,
                                                note.progression,
                                                note.position,
                                            )
                                            scope.launch { scaffoldNavigator.navigateBack() }
                                        }
                                    },
                                    onEditNote = { note -> editingNote = note },
                                    onDeleteNote = onDeleteNote,
                                    onClose = { scope.launch { scaffoldNavigator.navigateBack() } },
                                )
                            }
                        }
                    }
                }
            }
        },
    )

    pendingNoteExcerpt?.let { initialExcerpt ->
        NoteEditorDialog(
            title = stringResource(R.string.notes_add),
            initialExcerpt = initialExcerpt,
            initialBody = "",
            locationLabel = uiState.positionLabel,
            onDismiss = { pendingNoteExcerpt = null },
            onSave = { excerpt, body ->
                onSaveNote(null, excerpt, body)
                pendingNoteExcerpt = null
            },
        )
    }

    editingNote?.let { note ->
        NoteEditorDialog(
            title = stringResource(R.string.notes_edit),
            initialExcerpt = note.excerpt,
            initialBody = note.body,
            locationLabel = note.locationLabel,
            onDismiss = { editingNote = null },
            onSave = { excerpt, body ->
                onSaveNote(note, excerpt, body)
                editingNote = null
            },
        )
    }
}

@Composable
private fun GrammarSectionJumpBar(
    query: String,
    notFound: Boolean,
    onQueryChange: (String) -> Unit,
    onJump: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = { Text(stringResource(R.string.grammar_section_hint)) },
                singleLine = true,
                isError = notFound,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = {
                    keyboardController?.hide()
                    onJump()
                }),
                modifier = Modifier
                    .weight(1f)
                    .testTag(GRAMMAR_SECTION_FIELD_TAG),
            )
            Spacer(Modifier.width(8.dp))
            TextButton(
                onClick = {
                    keyboardController?.hide()
                    onJump()
                },
                modifier = Modifier.testTag(GRAMMAR_SECTION_GO_TAG),
            ) {
                Text(stringResource(R.string.grammar_section_go))
            }
        }
        if (notFound) {
            Text(
                text = stringResource(R.string.grammar_section_not_found),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

@Composable
private fun EpubTocPane(
    items: List<ReaderTocItem>,
    filter: String,
    onFilterChange: (String) -> Unit,
    onItemClick: (ReaderTocItem) -> Unit,
    onClose: () -> Unit,
) {
    SupportingPaneTemplate(
        onClose = onClose,
        paneTitle = stringResource(R.string.screen_toc),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            OutlinedTextField(
                value = filter,
                onValueChange = onFilterChange,
                placeholder = { Text(stringResource(R.string.reader_toc_filter_hint)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
                    .testTag(READER_TOC_FILTER_TAG),
            )
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag(READER_TOC_LIST_TAG),
            ) {
                items(items) { entry ->
                    Text(
                        text = entry.title,
                        style = if (entry.depth == 0) {
                            MaterialTheme.typography.bodyLarge
                        } else {
                            MaterialTheme.typography.bodyMedium
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onItemClick(entry) }
                            .padding(
                                start = (entry.depth.coerceAtMost(4) * 16).dp,
                                top = 12.dp,
                                bottom = 12.dp,
                            ),
                    )
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun PageNoteIndicatorBadge(
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = modifier.testTag(READER_PAGE_NOTE_INDICATOR_TAG),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_note_24),
                contentDescription = stringResource(R.string.cd_page_has_notes, count),
                modifier = Modifier.size(16.dp),
            )
            if (count > 1) {
                Text(
                    text = count.toString(),
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
}

@Composable
private fun ReaderNotesPane(
    pageNotes: List<ReaderNote>,
    allWorkNotes: List<ReaderNote>,
    onAddNote: () -> Unit,
    onJumpToNote: (ReaderNote) -> Unit,
    onEditNote: (ReaderNote) -> Unit,
    onDeleteNote: (String) -> Unit,
    onClose: () -> Unit,
) {
    val pageNoteIds = remember(pageNotes) { pageNotes.mapTo(HashSet()) { it.id } }
    val otherNotes = remember(allWorkNotes, pageNoteIds) {
        allWorkNotes.filterNot { it.id in pageNoteIds }
    }

    SupportingPaneTemplate(
        onClose = onClose,
        paneTitle = stringResource(R.string.screen_notes),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                Button(
                    onClick = onAddNote,
                    modifier = Modifier.testTag(READER_NOTES_ADD_BUTTON_TAG),
                ) {
                    Icon(imageVector = Icons.Default.Add, contentDescription = null)
                    Text(
                        text = stringResource(R.string.notes_add),
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
            }
            if (allWorkNotes.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.notes_empty_book),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (pageNotes.isNotEmpty()) {
                        item(key = "header_this_page") {
                            Text(
                                text = stringResource(R.string.notes_section_this_page),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        items(pageNotes, key = { it.id }) { note ->
                            ReaderNoteCard(
                                note = note,
                                showWorkTitle = false,
                                jumpActionLabel = stringResource(R.string.notes_jump_to_page),
                                onJumpToNote = null,
                                onEdit = { onEditNote(note) },
                                onDelete = { onDeleteNote(note.id) },
                            )
                        }
                    }
                    if (otherNotes.isNotEmpty()) {
                        if (pageNotes.isNotEmpty()) {
                            item(key = "header_other_pages") {
                                Text(
                                    text = stringResource(R.string.notes_section_other_pages),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 6.dp),
                                )
                            }
                        }
                        items(otherNotes, key = { it.id }) { note ->
                            ReaderNoteCard(
                                note = note,
                                showWorkTitle = false,
                                jumpActionLabel = stringResource(R.string.notes_jump_to_page),
                                onJumpToNote = if (note.hasLocationTarget) {
                                    { onJumpToNote(note) }
                                } else {
                                    null
                                },
                                onEdit = { onEditNote(note) },
                                onDelete = { onDeleteNote(note.id) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompanionTranslationPane(
    title: String,
    workId: String,
    isLoading: Boolean,
    errorMessage: String?,
    opened: ReadiumOpenedPublication?,
    controller: ReadiumNavigatorController?,
    initialTarget: com.ericmschmidt.classicsreader.reader.CompanionTarget?,
    preferences: org.readium.r2.navigator.epub.EpubPreferences,
    onSync: () -> Unit,
    onClose: () -> Unit,
) {
    var isCompanionReady by remember(opened) { mutableStateOf(false) }

    SupportingPaneTemplate(
        onClose = onClose,
        paneTitle = title,
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onSync) {
                    Text(stringResource(R.string.reader_sync_translation))
                }
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                if (errorMessage != null) {
                    ReaderErrorState(message = errorMessage, onRetry = onSync)
                } else {
                    if (opened != null && controller != null) {
                        ReadiumNavigatorHost(
                            opened = opened,
                            fragmentTag = "${EPUB_FRAGMENT_TAG_PREFIX}comp_$workId",
                            initialLocation = null,
                            initialTarget = initialTarget,
                            preferences = preferences,
                            controller = controller,
                            onLocationChanged = {},
                            onContentReady = { isCompanionReady = true },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    if (isLoading || !isCompanionReady) {
                        Surface(
                            color = MaterialTheme.colorScheme.background,
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularWavyProgressIndicator()
                            }
                        }
                    }
                }
            }
            if (controller != null) {
                PageControls(
                    onPrev = { controller.goBackward() },
                    onNext = { controller.goForward() },
                    modifier = Modifier
                        .padding(vertical = 4.dp)
                        .testTag(COMPANION_PAGE_CONTROLS_TAG),
                )
            }
        }
    }
}

@Composable
private fun ReaderErrorState(
    message: String,
    onRetry: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier.padding(16.dp),
    ) {
        Text(text = message, textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        Button(onClick = onRetry) {
            Text(stringResource(R.string.action_retry))
        }
    }
}

private fun executeJump(controller: ReaderController, cmd: ReaderJumpCommand) {
    val targetPosition = cmd.position
    val targetChapter = cmd.chapterFilename
    val targetHref = cmd.href
    when {
        targetPosition != null -> {
            controller.goToPosition(targetPosition, animated = false)
        }

        !targetChapter.isNullOrBlank() -> {
            controller.goToAnchor(
                chapterFilename = targetChapter,
                anchorId = cmd.anchorId,
                progression = cmd.progression,
            )
        }

        !targetHref.isNullOrBlank() -> {
            controller.goToHref(targetHref, animated = false)
        }
    }
}
