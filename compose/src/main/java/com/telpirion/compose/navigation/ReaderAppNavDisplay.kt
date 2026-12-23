package com.telpirion.compose.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import com.ericmschmidt.classicsreader.data.WorkInfo
import com.ericmschmidt.classicsreader.dictionary.DictionaryViewModel
import com.ericmschmidt.classicsreader.info.HelpInfoScreen
import com.ericmschmidt.classicsreader.reader.BookDownloadState
import com.ericmschmidt.classicsreader.reader.NotesViewModel
import com.telpirion.compose.R
import com.telpirion.compose.ui.components.TopBarAction
import com.telpirion.compose.ui.screens.EpubReaderScreen
import com.telpirion.compose.ui.screens.LibraryScreen
import com.telpirion.compose.ui.screens.ReferenceScreen
import com.telpirion.compose.ui.screens.SettingsScreen

@Composable
fun ReaderAppNavDisplay(
    navigationState: NavigationState,
    navigator: Navigator,
    recentWorkId: String,
    selectedReferenceTab: ReferenceTab,
    onSelectReferenceTab: (ReferenceTab) -> Unit,
    dictionaryViewModel: DictionaryViewModel,
    notesViewModel: NotesViewModel,
    catalogWorks: List<WorkInfo>,
    downloadStates: Map<String, BookDownloadState>,
    onDownloadWork: (String) -> Unit,
    onCancelDownload: (String) -> Unit,
    onDeleteDownload: (String) -> Unit,
    onRefreshCatalog: () -> Unit,
    onLookupWord: (String) -> Unit,
    setTopBarActions: (List<TopBarAction>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val refreshLabel = stringResource(R.string.action_refresh_catalog)
    val provider = entryProvider<NavKey> {
        entry<LibraryRoute> {
            LaunchedEffect(refreshLabel) {
                setTopBarActions(listOf(TopBarAction(refreshLabel, onRefreshCatalog)))
            }
            LibraryScreen(
                onOpenWork = navigator::openWork,
                catalogWorks = catalogWorks,
                downloadStates = downloadStates,
                onDownloadWork = onDownloadWork,
                onCancelDownload = onCancelDownload,
                onDeleteDownload = onDeleteDownload,
            )
        }

        entry<RecentRoute> {
            EpubReaderScreen(
                workId = recentWorkId,
                isTranslation = false,
                catalogWorks = catalogWorks,
                notesViewModel = notesViewModel,
                onLookupWord = onLookupWord,
                setTopBarActions = setTopBarActions,
            )
        }

        entry<ReaderRoute> { route ->
            EpubReaderScreen(
                workId = route.workId,
                isTranslation = route.isTranslation,
                catalogWorks = catalogWorks,
                notesViewModel = notesViewModel,
                onLookupWord = onLookupWord,
                setTopBarActions = setTopBarActions,
            )
        }

        entry<ReferenceRoute> {
            ReferenceScreen(
                selectedTab = selectedReferenceTab,
                onSelectTab = onSelectReferenceTab,
                dictionaryViewModel = dictionaryViewModel,
                notesViewModel = notesViewModel,
                onLookupWord = onLookupWord,
                setTopBarActions = setTopBarActions,
            )
        }

        entry<HelpRoute> {
            LaunchedEffect(Unit) { setTopBarActions(emptyList()) }
            HelpInfoScreen()
        }

        entry<SettingsRoute> {
            LaunchedEffect(Unit) { setTopBarActions(emptyList()) }
            SettingsScreen()
        }
    }

    NavDisplay(
        entries = navigationState.toEntries(provider),
        onBack = navigator::goBack,
        modifier = modifier,
    )
}
