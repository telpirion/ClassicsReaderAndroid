package com.telpirion.compose.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ericmschmidt.classicsreader.MyApplication
import com.ericmschmidt.classicsreader.data.WorkInfo
import com.ericmschmidt.classicsreader.dictionary.DictionaryViewModel
import com.telpirion.compose.R
import com.telpirion.compose.navigation.ReferenceTab
import com.telpirion.compose.ui.components.TopBarAction

@Composable
fun ReferenceScreen(
    selectedTab: ReferenceTab,
    onSelectTab: (ReferenceTab) -> Unit,
    dictionaryViewModel: DictionaryViewModel,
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
                LaunchedEffect(Unit) { setTopBarActions(emptyList()) }
                val grammar = if (LocalInspectionMode.current) {
                    null
                } else {
                    MyApplication.applicationInstance().library.getGrammar()
                }
                GrammarPlaceholder(
                    grammar = grammar,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun GrammarPlaceholder(
    grammar: WorkInfo?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (grammar != null) {
            Text(
                text = grammar.title,
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
            )
            if (grammar.author.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = grammar.author,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(Modifier.height(16.dp))
        }
        Text(
            text = stringResource(R.string.grammar_coming_soon),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
        )
    }
}
