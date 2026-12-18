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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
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
import com.ericmschmidt.classicsreader.reader.ReaderController
import com.ericmschmidt.classicsreader.reader.ReaderJumpCommand
import com.ericmschmidt.classicsreader.reader.ReaderLocation
import com.ericmschmidt.classicsreader.reader.ReaderTocItem
import com.ericmschmidt.classicsreader.reader.ReadiumOpenedPublication
import com.telpirion.compose.R
import com.telpirion.compose.ui.components.EPUB_FRAGMENT_TAG_PREFIX
import com.telpirion.compose.ui.components.PageControls
import com.telpirion.compose.ui.components.ReadiumNavigatorController
import com.telpirion.compose.ui.components.ReadiumNavigatorHost
import com.telpirion.compose.ui.components.SupportingPaneTemplate
import com.telpirion.compose.ui.components.TopBarAction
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

enum class SupportingPaneContent {
    Translation,
    TableOfContents,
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
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    EpubReaderScreenContent(
        uiState = uiState,
        textSizeSp = preferences.textSize,
        showPageControls = preferences.showPageControls,
        onRetryLoad = viewModel::retryLoad,
        onLocationChanged = viewModel::onLocationChanged,
        onTocFilterChange = viewModel::onTocFilterChange,
        onJumpToHref = viewModel::jumpToHref,
        onConsumePendingJump = viewModel::consumePendingJump,
        onSectionQueryChange = viewModel::onSectionQueryChange,
        onJumpToSection = { viewModel.jumpToSection() },
        onOpenOrSyncCompanion = viewModel::openOrSyncCompanion,
        onConsumePendingCompanionJump = viewModel::consumePendingCompanionJump,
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
    onRetryLoad: () -> Unit,
    onLocationChanged: (ReaderLocation) -> Unit,
    onTocFilterChange: (String) -> Unit,
    onJumpToHref: (String) -> Unit,
    onConsumePendingJump: (Int) -> Unit,
    onSectionQueryChange: (String) -> Unit,
    onJumpToSection: () -> Unit,
    onOpenOrSyncCompanion: (String?) -> Unit,
    onConsumePendingCompanionJump: (Int) -> Unit,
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

    LaunchedEffect(uiState.workId, uiState.isTranslation, uiState.isGrammar, uiState.hasCompanion) {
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

    NavigableSupportingPaneScaffold(
        modifier = modifier,
        navigator = scaffoldNavigator,
        mainPane = {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Text(
                    text = uiState.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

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
                    when {
                        uiState.isLoading -> {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator()
                                Spacer(Modifier.height(12.dp))
                                Text(stringResource(R.string.reader_loading))
                            }
                        }

                        uiState.errorMessage != null -> {
                            ReaderErrorState(
                                message = uiState.errorMessage.orEmpty(),
                                onRetry = onRetryLoad,
                            )
                        }

                        primaryOpened != null && primaryController != null -> {
                            ReadiumNavigatorHost(
                                opened = primaryOpened,
                                fragmentTag = "${EPUB_FRAGMENT_TAG_PREFIX}primary_${uiState.workId}_${uiState.isTranslation}",
                                initialLocation = uiState.initialLocation,
                                preferences = epubPreferences,
                                controller = primaryController,
                                onLocationChanged = onLocationChanged,
                                onLookupSelection = onLookupWord,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }

                if (uiState.positionLabel.isNotBlank()) {
                    Text(
                        text = uiState.positionLabel,
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.End,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                            .testTag(READER_POSITION_TAG),
                    )
                }

                if (showPageControls && primaryController != null) {
                    PageControls(
                        onPrev = { primaryController.goBackward() },
                        onNext = { primaryController.goForward() },
                        modifier = Modifier.padding(top = 4.dp),
                    )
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
                        }
                    }
                }
            }
        },
    )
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
                when {
                    isLoading -> CircularProgressIndicator()
                    errorMessage != null -> ReaderErrorState(message = errorMessage, onRetry = onSync)
                    opened != null && controller != null -> {
                        ReadiumNavigatorHost(
                            opened = opened,
                            fragmentTag = "${EPUB_FRAGMENT_TAG_PREFIX}comp_$workId",
                            initialLocation = null,
                            initialTarget = initialTarget,
                            preferences = preferences,
                            controller = controller,
                            onLocationChanged = {},
                            modifier = Modifier.fillMaxSize(),
                        )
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
    when {
        !cmd.chapterFilename.isNullOrBlank() -> {
            controller.goToAnchor(
                chapterFilename = cmd.chapterFilename.orEmpty(),
                anchorId = cmd.anchorId,
                progression = cmd.progression,
            )
        }

        !cmd.href.isNullOrBlank() -> {
            controller.goToHref(cmd.href.orEmpty(), animated = false)
        }
    }
}
