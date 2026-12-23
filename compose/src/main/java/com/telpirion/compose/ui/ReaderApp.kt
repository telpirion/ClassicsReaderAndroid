package com.telpirion.compose.ui

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldValue
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.material3.adaptive.navigationsuite.rememberNavigationSuiteScaffoldState
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSerializable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ericmschmidt.classicsreader.data.DictionaryIndexItem
import com.ericmschmidt.classicsreader.data.PreferencesDataStore
import com.ericmschmidt.classicsreader.data.PreferencesState
import com.ericmschmidt.classicsreader.dictionary.DictionaryUiState
import com.ericmschmidt.classicsreader.dictionary.DictionaryViewModel
import com.ericmschmidt.classicsreader.reader.NotesViewModel
import com.telpirion.compose.downloads.CatalogViewModel
import com.telpirion.compose.navigation.LibraryRoute
import com.telpirion.compose.navigation.Navigator
import com.telpirion.compose.navigation.ReaderAppNavDisplay
import com.telpirion.compose.navigation.ReferenceTab
import com.telpirion.compose.navigation.TOP_LEVEL_DESTINATIONS
import com.telpirion.compose.navigation.TopLevelRoute
import com.telpirion.compose.navigation.rememberNavigationState
import com.telpirion.compose.ui.components.ReaderTopAppBar
import com.telpirion.compose.ui.components.TopBarAction
import com.telpirion.compose.ui.screens.DictionarySavedState
import com.telpirion.compose.ui.screens.toSavedState
import kotlinx.coroutines.launch

@Composable
fun ReaderApp(
    windowSizeClass: WindowSizeClass,
) {
    val navigationState = rememberNavigationState(startRoute = LibraryRoute)
    val navigator = remember(navigationState) { Navigator(navigationState) }

    // Persist dictionary/vocab state across orientation changes, foldable posture switches, and
    // process death; read only inside Factory.create and updated via SideEffect to avoid extra
    // recompositions in ReaderApp.
    val savedDictionaryState = rememberSerializable(
        stateSerializer = DictionarySavedState.serializer(),
    ) {
        mutableStateOf(DictionarySavedState())
    }
    val dictionaryViewModel: DictionaryViewModel = viewModel(
        factory = remember {
            DictionaryViewModel.factory { savedDictionaryState.value.toRestoredState() }
        },
    )
    val dictionaryUiState by dictionaryViewModel.uiState.collectAsStateWithLifecycle()
    SideEffect {
        if (dictionaryUiState.metadata != null ||
            dictionaryUiState.searchQuery.isNotEmpty() ||
            dictionaryUiState.activeEntry != null ||
            dictionaryUiState.vocabEntry != null
        ) {
            val snapshot = dictionaryUiState.toSavedState()
            if (savedDictionaryState.value != snapshot) {
                savedDictionaryState.value = snapshot
            }
        }
    }

    val catalogViewModel: CatalogViewModel = viewModel(
        factory = CatalogViewModel.Factory,
    )
    val catalogWorks by catalogViewModel.works.collectAsStateWithLifecycle()
    val downloadStates by catalogViewModel.downloadStates.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val notesViewModel: NotesViewModel = viewModel(
        factory = remember(context) {
            NotesViewModel.factory(context.applicationContext as Application)
        },
    )
    val preferencesDataStore = remember(context) { PreferencesDataStore(context) }
    val preferencesFlow = remember(preferencesDataStore) { preferencesDataStore.preferencesFlow() }
    val preferences by preferencesFlow.collectAsState(initial = PreferencesState())

    var selectedReferenceTab by rememberSaveable { mutableStateOf(ReferenceTab.Dictionary) }
    var topBarActions by remember { mutableStateOf<List<TopBarAction>>(emptyList()) }

    ReaderAppContent(
        dictionaryUiState = dictionaryUiState,
        windowSizeClass = windowSizeClass,
        onQueryChange = dictionaryViewModel::onQueryChange,
        onSearch = {
            dictionaryViewModel.search(dictionaryUiState.searchQuery)
            selectedReferenceTab = ReferenceTab.Dictionary
            navigator.openReference()
        },
        onSuggestionClick = { item ->
            dictionaryViewModel.selectSuggestion(item)
            selectedReferenceTab = ReferenceTab.Dictionary
            navigator.openReference()
        },
        onDismissSuggestions = dictionaryViewModel::dismissSuggestions,
        onClearSearch = dictionaryViewModel::clearSearch,
        selectedRoute = navigationState.topLevelRoute,
        onSelectDestination = navigator::navigate,
        topBarActions = topBarActions,
        content = { modifier ->
            ReaderAppNavDisplay(
                navigationState = navigationState,
                navigator = navigator,
                recentWorkId = preferences.recentlyRead,
                selectedReferenceTab = selectedReferenceTab,
                onSelectReferenceTab = { selectedReferenceTab = it },
                dictionaryViewModel = dictionaryViewModel,
                notesViewModel = notesViewModel,
                catalogWorks = catalogWorks,
                downloadStates = downloadStates,
                onDownloadWork = catalogViewModel::download,
                onCancelDownload = catalogViewModel::cancel,
                onDeleteDownload = catalogViewModel::delete,
                onRefreshCatalog = catalogViewModel::refreshCatalog,
                onLookupWord = { word ->
                    dictionaryViewModel.search(word)
                    selectedReferenceTab = ReferenceTab.Dictionary
                    navigator.openReference()
                },
                setTopBarActions = { actions -> topBarActions = actions },
                modifier = modifier,
            )
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderAppContent(
    dictionaryUiState: DictionaryUiState,
    windowSizeClass: WindowSizeClass,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onClearSearch: () -> Unit,
    selectedRoute: TopLevelRoute,
    onSelectDestination: (TopLevelRoute) -> Unit,
    topBarActions: List<TopBarAction>,
    content: @Composable (Modifier) -> Unit,
    onSuggestionClick: (DictionaryIndexItem) -> Unit = {},
    onDismissSuggestions: () -> Unit = {},
) {
    val isCompact = windowSizeClass.widthSizeClass == WindowWidthSizeClass.Compact
    val navSuiteType = when (windowSizeClass.widthSizeClass) {
        WindowWidthSizeClass.Compact -> NavigationSuiteType.NavigationBar
        WindowWidthSizeClass.Medium -> NavigationSuiteType.WideNavigationRailCollapsed
        else -> NavigationSuiteType.WideNavigationRailExpanded
    }

    val navigationScaffoldState = rememberNavigationSuiteScaffoldState()
    val coroutineScope = rememberCoroutineScope()

    val onHamburgerClick: () -> Unit = {
        coroutineScope.launch {
            if (navigationScaffoldState.currentValue == NavigationSuiteScaffoldValue.Visible) {
                navigationScaffoldState.hide()
            } else {
                navigationScaffoldState.show()
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            ReaderTopAppBar(
                searchText = dictionaryUiState.searchQuery,
                onSearchTextChange = onQueryChange,
                onSearch = onSearch,
                onClearSearch = onClearSearch,
                onMenuClick = if (isCompact) null else onHamburgerClick,
                actions = topBarActions,
                suggestions = dictionaryUiState.suggestions,
                inputPreview = dictionaryUiState.betaCodePreview,
                onSuggestionClick = onSuggestionClick,
                onDismissSuggestions = onDismissSuggestions,
            )
        },
    ) { innerPadding ->
        NavigationSuiteScaffold(
            modifier = Modifier
                .then(if (isCompact) Modifier else Modifier.padding(top = 25.dp))
                .testTag("NavRail"),
            navigationSuiteItems = {
                TOP_LEVEL_DESTINATIONS.forEach { destination ->
                    item(
                        icon = { Icon(painterResource(destination.iconRes), contentDescription = null) },
                        label = { Text(stringResource(destination.labelRes)) },
                        selected = selectedRoute == destination.route,
                        onClick = { onSelectDestination(destination.route) },
                    )
                }
            },
            layoutType = navSuiteType,
            state = navigationScaffoldState,
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(
                        top = innerPadding.calculateTopPadding(),
                        start = if (isCompact) 0.dp else 16.dp,
                        bottom = if (isCompact) 0.dp else innerPadding.calculateBottomPadding(),
                    ),
            ) {
                content(Modifier.fillMaxSize())
            }
        }
    }
}

@OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
@DevicePreviews
@Composable
fun ReaderAppExpandedPreview() {
    ReaderAppContent(
        dictionaryUiState = DictionaryUiState(),
        onQueryChange = {},
        onSearch = {},
        onClearSearch = {},
        selectedRoute = LibraryRoute,
        onSelectDestination = {},
        topBarActions = emptyList(),
        windowSizeClass = WindowSizeClass.calculateFromSize(DpSize(400.dp, 900.dp)),
        content = {
            Box(Modifier.fillMaxSize()) {
                Text("NavDisplay Content")
            }
        },
    )
}
