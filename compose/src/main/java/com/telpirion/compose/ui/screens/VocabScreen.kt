package com.telpirion.compose.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSerializable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ericmschmidt.classicsreader.data.PreferencesDataStore
import com.ericmschmidt.classicsreader.data.PreferencesState
import com.ericmschmidt.classicsreader.dictionary.DictionaryUiState
import com.telpirion.compose.R
import com.telpirion.compose.ui.components.TopBarAction
import com.telpirion.compose.ui.components.formatDictionaryHtml
import kotlinx.serialization.builtins.serializer

const val VOCAB_HEADWORD_TAG = "VocabHeadword"
const val VOCAB_CONTENT_TAG = "VocabContent"

@Composable
fun VocabScreen(
    uiState: DictionaryUiState,
    onEnsureLoaded: () -> Unit,
    onNextWord: () -> Unit,
    onOpenInDictionary: () -> Unit,
    setTopBarActions: (List<TopBarAction>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val preferencesDataStore = remember(context) { PreferencesDataStore(context) }
    val preferences by preferencesDataStore.preferencesFlow().collectAsState(initial = PreferencesState())
    val textSizeSp = preferences.textSize.toFloat().coerceIn(14f, 40f)

    LaunchedEffect(Unit) {
        setTopBarActions(emptyList())
        onEnsureLoaded()
    }

    val entry = uiState.vocabEntry
    when {
        uiState.vocabIsLoading || (uiState.isLoading && entry == null) -> {
            Column(
                modifier = modifier
                    .fillMaxSize()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                CircularProgressIndicator()
                Spacer(Modifier.height(16.dp))
                Text(stringResource(R.string.dictionary_loading))
            }
        }

        entry == null -> {
            Column(
                modifier = modifier
                    .fillMaxSize()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = uiState.errorMessage ?: stringResource(R.string.vocab_empty),
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(16.dp))
                Button(onClick = onNextWord) {
                    Text(stringResource(R.string.vocab_next_word))
                }
            }
        }

        else -> {
            val colors = MaterialTheme.colorScheme
            val formatted = remember(entry.bodyHtml, colors) {
                formatDictionaryHtml(entry.bodyHtml, colors)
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

            Column(
                modifier = modifier
                    .fillMaxSize()
                    .padding(16.dp),
            ) {
                Text(
                    text = entry.headword,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.testTag(VOCAB_HEADWORD_TAG),
                )
                Text(
                    text = if (uiState.vocabFromHistory) {
                        stringResource(R.string.vocab_source_history)
                    } else {
                        stringResource(R.string.vocab_source_random)
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp, bottom = 12.dp),
                )
                HorizontalDivider()
                SelectionContainer(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(scrollState)
                        .padding(vertical = 12.dp),
                ) {
                    Text(
                        text = formatted,
                        fontSize = textSizeSp.sp,
                        lineHeight = (textSizeSp * 1.45f).sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(VOCAB_CONTENT_TAG),
                    )
                }
                HorizontalDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                ) {
                    OutlinedButton(onClick = onOpenInDictionary) {
                        Text(stringResource(R.string.vocab_open_in_dictionary))
                    }
                    Button(onClick = onNextWord) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = null,
                        )
                        Text(
                            text = stringResource(R.string.vocab_next_word),
                            modifier = Modifier.padding(start = 6.dp),
                        )
                    }
                }
            }
        }
    }
}
