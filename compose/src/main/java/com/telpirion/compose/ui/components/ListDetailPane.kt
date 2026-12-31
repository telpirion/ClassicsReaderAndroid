package com.telpirion.compose.ui.components

import android.content.Context
import android.os.Parcelable
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.layout.AnimatedPane
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffoldRole
import androidx.compose.material3.adaptive.navigation.NavigableListDetailPaneScaffold
import androidx.compose.material3.adaptive.navigation.rememberListDetailPaneScaffoldNavigator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.ericmschmidt.classicsreader.MyApplication
import com.ericmschmidt.classicsreader.data.Library
import com.ericmschmidt.classicsreader.data.PreferencesDataStore
import com.ericmschmidt.classicsreader.data.PreferencesState
import com.ericmschmidt.classicsreader.data.WorkInfo
import com.ericmschmidt.classicsreader.data.placeholders.PseudoLibrary
import com.ericmschmidt.classicsreader.reader.BookDownloadState
import com.ericmschmidt.classicsreader.reader.LibrarySectionPartitioner
import com.ericmschmidt.classicsreader.ui.components.PrettyCardLazyList
import com.ericmschmidt.classicsreader.ui.components.PrettyCardLazyVerticalGrid
import com.ericmschmidt.classicsreader.ui.components.WorkSection
import com.telpirion.compose.R
import com.telpirion.compose.ui.DevicePreviews
import kotlinx.coroutines.launch
import kotlinx.parcelize.Parcelize

const val LIBRARY_WORK_LIST_TAG = "LibraryWorkList"

@DevicePreviews
@Composable
fun NavigableListDetailPaneScaffoldFullPreview() {
    ListDetailPane()
}

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun ListDetailPane(
    modifier: Modifier = Modifier,
    isTranslation: Boolean = false,
    onOpenWork: (workId: String, isTranslation: Boolean) -> Unit = { _, _ -> },
    onDismiss: () -> Unit = {},
    library: Library? = null,
    catalogWorks: List<WorkInfo>? = null,
    downloadStates: Map<String, BookDownloadState> = emptyMap(),
    onDownloadWork: (String) -> Unit = {},
    onCancelDownload: (String) -> Unit = {},
    onDeleteDownload: (String) -> Unit = {},
) {

    // Fix for Preview: The application context is not available in previews.
    // To work around this, we can check if we are in a preview and provide
    // a mock library and context.
    val inPreview = LocalInspectionMode.current
    val context: Context = if (inPreview) {
        LocalContext.current
    } else {
        MyApplication.applicationInstance().context
    }
    val resolvedLibrary: Library = library ?: if (inPreview) {
        PseudoLibrary()
    } else {
        MyApplication.applicationInstance().library
    }

    val scaffoldNavigator = rememberListDetailPaneScaffoldNavigator<SelectedItem>()
    val scope = rememberCoroutineScope()
    val works = remember(resolvedLibrary, catalogWorks) {
        (catalogWorks ?: resolvedLibrary.getCatalogWorks()).toTypedArray()
    }
    val badgeDownload = stringResource(R.string.badge_download)
    val badgeDownloading = stringResource(R.string.badge_downloading)
    val badgeDownloaded = stringResource(R.string.badge_downloaded)
    val badgeUpdate = stringResource(R.string.badge_update)
    val badgeFailed = stringResource(R.string.badge_failed)
    val sectionOnDeviceTitle = stringResource(R.string.library_section_on_device)
    val sectionAvailableTitle = stringResource(R.string.library_section_available)
    val sections: List<WorkSection>? = remember(works, downloadStates, sectionOnDeviceTitle, sectionAvailableTitle) {
        val partitioned = LibrarySectionPartitioner.partition(works.toList(), downloadStates)
        if (partitioned.availableToDownload.isEmpty()) {
            null
        } else {
            listOf(
                WorkSection("on_device", sectionOnDeviceTitle, partitioned.onDevice),
                WorkSection("available", sectionAvailableTitle, partitioned.availableToDownload),
            )
        }
    }
    val badgeForWork: (WorkInfo) -> String? = remember(
        downloadStates,
        badgeDownload,
        badgeDownloading,
        badgeDownloaded,
        badgeUpdate,
        badgeFailed,
    ) {
        { work ->
            when (downloadStates[work.id]) {
                BookDownloadState.Bundled -> null
                is BookDownloadState.Available -> badgeDownload
                is BookDownloadState.Downloading -> badgeDownloading
                is BookDownloadState.Downloaded -> badgeDownloaded
                is BookDownloadState.UpdateAvailable -> badgeUpdate
                is BookDownloadState.Failed -> badgeFailed
                null -> if (work.isBundled) null else badgeDownload
            }
        }
    }

    // Get display type from preferences
    val preferencesDataStore = remember(context) { PreferencesDataStore(context) }
    val preferences = preferencesDataStore.preferencesFlow().collectAsState(
        initial = PreferencesState()
    ).value
    val displayTypeValue = preferences.displayType

    val onItemClick : (workInfo: WorkInfo) -> Unit = { workInfo ->
        // Find the index of the clicked work to maintain compatibility
        // with SelectedItem(id: Int).
        val index = works.indexOf(workInfo)
        if (index != -1) {
            // Navigate to the detail pane with the passed item
            scope.launch {
                scaffoldNavigator.navigateTo(
                    ListDetailPaneScaffoldRole.Detail,
                    SelectedItem(index)
                )
            }
        }
    }

    NavigableListDetailPaneScaffold(
        navigator = scaffoldNavigator,
        listPane = {
            AnimatedPane {
                val selectedWork = scaffoldNavigator.currentDestination?.contentKey?.id?.let {
                    works.getOrNull(it)
                }
                if (displayTypeValue == "Grid") {
                    PrettyCardLazyVerticalGrid(
                        library = resolvedLibrary,
                        modifier = modifier.testTag(LIBRARY_WORK_LIST_TAG),
                        selectedWork = selectedWork,
                        onCardClick = onItemClick,
                        isTranslation = isTranslation,
                        works = works,
                        badgeForWork = badgeForWork,
                        sections = sections,
                    )
                } else {
                    PrettyCardLazyList(
                        library = resolvedLibrary,
                        modifier = modifier.testTag(LIBRARY_WORK_LIST_TAG),
                        selectedWork = selectedWork,
                        onRowClick = onItemClick,
                        isTranslation = isTranslation,
                        works = works,
                        badgeForWork = badgeForWork,
                        sections = sections,
                    )
                }
            }
        },
        detailPane = {
            //AnimatedPane {
                // Show the detail pane content if an item is selected
                scaffoldNavigator.currentDestination?.contentKey?.let { selectedItem ->
                    AnimatedPane {
                    DetailsPane(
                        item = selectedItem,
                        works = works,
                        downloadState = works.getOrNull(selectedItem.id)?.id?.let { downloadStates[it] },
                        onReadClick = { workId ->
                            onOpenWork(workId, isTranslation)
                        },
                        onDownloadClick = onDownloadWork,
                        onCancelDownloadClick = onCancelDownload,
                        onDeleteClick = onDeleteDownload,
                        onDismiss = {
                            scope.launch {
                                scaffoldNavigator.navigateBack()
                                onDismiss()
                            }
                        },
                    )
                    }
                }
            //}
        },
    )
}
@Parcelize
class SelectedItem(val id: Int) : Parcelable