@file:Suppress("AssignedValueIsNeverRead")

package com.telpirion.compose.ui.screens

import android.app.Application
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ericmschmidt.classicsreader.data.PreferencesDataStore
import com.ericmschmidt.classicsreader.data.PreferencesState
import com.ericmschmidt.classicsreader.data.TOCEntry
import com.telpirion.compose.R
import com.telpirion.compose.ui.DevicePreviews
import com.telpirion.compose.ui.components.PageControls
import com.telpirion.compose.ui.components.ReadingSupportingPane
import com.telpirion.compose.ui.components.TopBarAction
import com.telpirion.compose.viewmodels.DictionaryViewModel
import com.telpirion.compose.viewmodels.ReadingUiState
import com.telpirion.compose.viewmodels.ReadingViewModel
import kotlinx.coroutines.launch
import com.ericmschmidt.classicsreader.R as CoreResources


const val READING_SCREEN_TAG = "ReadingScreen"

enum class ReadingMode {
    Work,
    Vocab,
    Dictionary,
}

enum class SupportingPaneContent {
    Translation,
    TableOfContents,
}

@Composable
fun ReadingScreen(
    dictionaryViewModel: DictionaryViewModel,
    modifier: Modifier = Modifier,
    workId: String? = "",
    isTranslation: Boolean = false,
    mode: ReadingMode = ReadingMode.Work,
    setTopBarActions: (List<TopBarAction>) -> Unit = {},
) {
    val context = LocalContext.current
    val preferencesDataStore = remember(context) { PreferencesDataStore(context) }

    val preferences = preferencesDataStore.preferencesFlow().collectAsState(
        initial = PreferencesState()
    ).value

    val recentlyRead = preferences.recentlyRead
    val textSize = preferences.textSize
    val poemLines = preferences.poemLines
    val showPageControls = preferences.showPageControls

    val currentWorkId: String? = if (mode == ReadingMode.Work && workId.isNullOrEmpty()) {
        recentlyRead
    } else {
        workId
    }

    LaunchedEffect(mode, currentWorkId) {
        if (mode == ReadingMode.Work && !currentWorkId.isNullOrEmpty()) {
            preferencesDataStore.updateRecentlyRead(currentWorkId)
        }
    }

    val textSizeSp = textSize.toFloat()
    var lineSpacing = 30.0f

    // If the font size is too big, then the text gets scrunched.
    if (textSizeSp > 28.0) {
        lineSpacing = 50.0f
    }

    val uiState: ReadingUiState
    val onPageTurn: (Boolean) -> Unit
    val onPrev: () -> Unit
    val onNext: () -> Unit
    val onGoToChapter: (TOCEntry) -> Unit

    if (mode == ReadingMode.Vocab || mode == ReadingMode.Dictionary) {
        val dictionaryUiState by dictionaryViewModel.readingUiState.collectAsStateWithLifecycle()
        uiState = dictionaryUiState
        onPageTurn = { dictionaryViewModel.clearSearch() }
        onPrev = { dictionaryViewModel.clearSearch() }
        onNext = { dictionaryViewModel.clearSearch() }
        onGoToChapter = {}
    } else {
        if (currentWorkId.isNullOrEmpty()) {
            LaunchedEffect(Unit) { setTopBarActions(emptyList()) }
            Column(
                modifier = modifier
                    .fillMaxSize()
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(stringResource(CoreResources.string.reading_no_book_open))
            }
            return
        }

        val readingViewModel: ReadingViewModel = viewModel(
            key = "${currentWorkId}_$isTranslation",
            factory = ReadingViewModel.Factory(
                application = context.applicationContext as Application,
                workId = currentWorkId,
                isTranslation = isTranslation,
                poemLines = poemLines,
                preferencesDataStore = preferencesDataStore
            )
        )
        val readingUiState by readingViewModel.uiState.collectAsStateWithLifecycle()
        uiState = readingUiState

        onPageTurn = {
                isNext -> readingViewModel.goToPage(isNext)
        }

        onPrev = {
            readingViewModel.goToPage(false)
        }

        onNext = {
            readingViewModel.goToPage(true)
        }

        onGoToChapter = { entry ->
            readingViewModel.goToChapter(entry)
        }
    }

    ReadingScreenContent(
        modifier = modifier,
        isTranslation = isTranslation,
        uiState = uiState,
        textSizeSp = textSizeSp,
        lineSpacing = lineSpacing,
        showPageControls = showPageControls,
        mode = mode,
        currentWorkId = currentWorkId,
        onPageTurn = onPageTurn,
        onPrev = onPrev,
        onNext = onNext,
        onGoToChapter = onGoToChapter,
        setTopBarActions = setTopBarActions
    )
}

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun ReadingScreenContent(
    uiState: ReadingUiState,
    textSizeSp: Float,
    lineSpacing: Float,
    showPageControls: Boolean,
    mode: ReadingMode,
    currentWorkId: String?,
    onPageTurn: (Boolean) -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onGoToChapter: (TOCEntry) -> Unit,
    setTopBarActions: (List<TopBarAction>) -> Unit,
    modifier: Modifier = Modifier,
    isTranslation: Boolean = false,
) {
    val scaffoldNavigator = rememberSupportingPaneScaffoldNavigator()
    val scope = rememberCoroutineScope()

    val onSwitchView = {
        scope.launch {
            scaffoldNavigator.navigateTo(
                SupportingPaneScaffoldRole.Supporting,
                contentKey = SupportingPaneContent.Translation)
        }
    }
    val onShowToc = {
        scope.launch {
            scaffoldNavigator.navigateTo(
                SupportingPaneScaffoldRole.Supporting,
                contentKey = SupportingPaneContent.TableOfContents)
        }
    }

    val switchViewLabel = if (isTranslation) {
        stringResource(R.string.action_switch_view_source)
    } else {
        stringResource(R.string.action_switch_view_english)
    }
    val tocLabel = stringResource(R.string.screen_toc)

    LaunchedEffect(mode, isTranslation) {
        if (mode == ReadingMode.Work) {
            setTopBarActions(listOf(
                TopBarAction(switchViewLabel) { onSwitchView() },
                TopBarAction(tocLabel) { onShowToc() }
            ))
        } else {
            setTopBarActions(emptyList())
        }
    }

    NavigableSupportingPaneScaffold(
        modifier = modifier,
        navigator = scaffoldNavigator,
        mainPane = {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            ) {
                Text(
                    text = uiState.info,
                    style = MaterialTheme.typography.titleMedium
                )

                ReadingContent(
                    text = uiState.content,
                    textSizeSp = textSizeSp,
                    onPageTurn = onPageTurn,
                    modifier = Modifier.weight(1f),
                    lineHeight = lineSpacing
                )

                Text(
                    text = uiState.position,
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.End,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp)
                )

                if (showPageControls && mode == ReadingMode.Work) {
                    PageControls(
                        onPrev = onPrev,
                        onNext = onNext,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }
        },
        supportingPane = {
            scaffoldNavigator.currentDestination?.contentKey?.let { paneType ->
                AnimatedPane {
                    if (scaffoldNavigator.scaffoldValue[SupportingPaneScaffoldRole.Supporting] != PaneAdaptedValue.Hidden) {
                        ReadingSupportingPane(
                            supportingPaneContent = paneType as SupportingPaneContent,
                            currentWorkId = currentWorkId ?: "",
                            toc = uiState.toc?.toList().orEmpty(),
                            translationContent = uiState.translationContent,
                            translationInfo = uiState.info,
                            onClose = {
                                scope.launch {
                                    scaffoldNavigator.navigateBack()
                                }
                            },
                            onTocEntryClick = { entry ->
                                onGoToChapter(entry)
                                scope.launch {
                                    scaffoldNavigator.navigateBack()
                                }
                            }
                        )
                    }
                }
            }
        }
    )
}

@Composable
private fun ReadingContent(
    text: String,
    textSizeSp: Float,
    onPageTurn: (isNext: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    lineHeight: Float = 1.2f,

    ) {
    @Suppress("COMPOSE_APPLIER_CALL_MISMATCH")
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .fillMaxHeight()
            .padding(top = 16.dp)
            .testTag(READING_SCREEN_TAG)
    ) {
        val viewWidth = maxWidth
        val hitArea = viewWidth / 4 // Corresponds to HIT_AREA_RATIO = 4

        Column(
            modifier = Modifier.fillMaxHeight()
        ) {
            SelectionContainer {
                Text(
                    text = text,
                    fontSize = textSizeSp.sp,
                    lineHeight = lineHeight.sp,
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onTap = { offset ->
                                    when {
                                        offset.x < hitArea.toPx() -> onPageTurn(false)
                                        offset.x > (viewWidth - hitArea).toPx() -> onPageTurn(true)
                                        else -> {
                                            // Tapping in the middle no longer shows context menu
                                        }
                                    }
                                }
                            )
                        }
                )
            }
        }
    }
}

@DevicePreviews
@Composable
fun ReadingScreenPreview() {
    MaterialTheme {
        ReadingScreenContent(
            uiState = ReadingUiState(
                content = "Lorem ipsum dolor sit amet",
                info = "Sample Work",
                position = "1.1"
            ),
            textSizeSp = 18f,
            lineSpacing = 30f,
            showPageControls = true,
            mode = ReadingMode.Work,
            currentWorkId = "sample",
            onPageTurn = {},
            onPrev = {},
            onNext = {},
            onGoToChapter = {},
            setTopBarActions = {}
        )
    }
}
