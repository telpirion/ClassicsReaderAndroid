package com.telpirion.compose.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ericmschmidt.classicsreader.dictionary.DictionaryViewModel
import com.ericmschmidt.classicsreader.reader.NotesViewModel
import com.telpirion.compose.navigation.ReferenceTab
import com.telpirion.compose.ui.components.TopBarAction

@Composable
fun ReferenceScreen(
    selectedTab: ReferenceTab,
    onSelectTab: (ReferenceTab) -> Unit,
    dictionaryViewModel: DictionaryViewModel,
    notesViewModel: NotesViewModel,
    onLookupWord: (String) -> Unit,
    setTopBarActions: (List<TopBarAction>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tabs = ReferenceTab.entries
    val dictionaryUiState by dictionaryViewModel.uiState.collectAsStateWithLifecycle()

    Column(modifier = modifier.fillMaxSize()) {
        PrimaryTabRow(selectedTabIndex = selectedTab.ordinal) {
            tabs.forEach { tab ->
                Tab(
                    selected = selectedTab == tab,
                    onClick = { onSelectTab(tab) },
                    text = { Text(stringResource(tab.labelRes)) },
                )
            }
        }

        when (selectedTab) {
            ReferenceTab.Dictionary -> {
                DictionaryScreen(
                    uiState = dictionaryUiState,
                    onRetryLoad = dictionaryViewModel::ensureLoaded,
                    onLoadBrowseWindow = dictionaryViewModel::loadBrowseWindow,
                    onSelectEntry = dictionaryViewModel::selectEntry,
                    onStepPage = dictionaryViewModel::stepPage,
                    onClearSearch = dictionaryViewModel::clearSearch,
                    onToggleTocLetter = dictionaryViewModel::toggleTocLetter,
                    onJumpToTocPrefix = dictionaryViewModel::jumpToTocPrefix,
                    onConsumeScrollRequest = dictionaryViewModel::consumeScrollRequest,
                    setTopBarActions = setTopBarActions,
                    modifier = Modifier.weight(1f),
                )
            }

            ReferenceTab.Vocab -> {
                VocabScreen(
                    uiState = dictionaryUiState,
                    onEnsureLoaded = { dictionaryViewModel.loadVocab(forceRefresh = false) },
                    onNextWord = { dictionaryViewModel.loadVocab(forceRefresh = true) },
                    onOpenInDictionary = {
                        dictionaryViewModel.openVocabInDictionary()
                        onSelectTab(ReferenceTab.Dictionary)
                    },
                    setTopBarActions = setTopBarActions,
                    modifier = Modifier.weight(1f),
                )
            }

            ReferenceTab.Grammar -> {
                EpubReaderScreen(
                    workId = "grammar",
                    isTranslation = false,
                    isGrammar = true,
                    notesViewModel = notesViewModel,
                    onLookupWord = onLookupWord,
                    setTopBarActions = setTopBarActions,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
