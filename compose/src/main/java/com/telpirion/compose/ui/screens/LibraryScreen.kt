package com.telpirion.compose.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.ericmschmidt.classicsreader.data.Library
import com.ericmschmidt.classicsreader.data.WorkInfo
import com.ericmschmidt.classicsreader.data.placeholders.PseudoLibrary
import com.ericmschmidt.classicsreader.reader.BookDownloadState
import com.telpirion.compose.navigation.LibraryTab
import com.telpirion.compose.ui.DevicePreviews
import com.telpirion.compose.ui.components.ListDetailPane
import com.telpirion.compose.ui.theme.ReaderTheme

@Composable
fun LibraryScreen(
    onOpenWork: (workId: String, isTranslation: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    initialTab: LibraryTab = LibraryTab.Library,
    library: Library? = null,
    catalogWorks: List<WorkInfo>? = null,
    downloadStates: Map<String, BookDownloadState> = emptyMap(),
    onDownloadWork: (String) -> Unit = {},
    onCancelDownload: (String) -> Unit = {},
    onDeleteDownload: (String) -> Unit = {},
) {
    var selectedTab by rememberSaveable { mutableStateOf(initialTab) }
    val tabs = LibraryTab.entries

    Column(modifier = modifier.fillMaxSize()) {
        PrimaryTabRow(selectedTabIndex = selectedTab.ordinal) {
            tabs.forEach { tab ->
                Tab(
                    selected = selectedTab == tab,
                    onClick = { selectedTab = tab },
                    text = { Text(stringResource(tab.labelRes)) },
                )
            }
        }
        key(selectedTab) {
            ListDetailPane(
                isTranslation = selectedTab == LibraryTab.Translations,
                onOpenWork = onOpenWork,
                library = library,
                catalogWorks = catalogWorks,
                downloadStates = downloadStates,
                onDownloadWork = onDownloadWork,
                onCancelDownload = onCancelDownload,
                onDeleteDownload = onDeleteDownload,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@DevicePreviews
@Composable
private fun LibraryScreenPreview() {
    ReaderTheme {
        LibraryScreen(
            onOpenWork = { _, _ -> },
            library = PseudoLibrary(),
        )
    }
}
