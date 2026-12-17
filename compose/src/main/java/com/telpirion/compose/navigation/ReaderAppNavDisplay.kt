package com.telpirion.compose.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import com.ericmschmidt.classicsreader.info.HelpInfoScreen
import com.telpirion.compose.ui.components.TopBarAction
import com.telpirion.compose.ui.screens.LibraryScreen
import com.telpirion.compose.ui.screens.ReadingMode
import com.telpirion.compose.ui.screens.ReadingScreen
import com.telpirion.compose.ui.screens.ReferenceScreen
import com.telpirion.compose.ui.screens.SettingsScreen
import com.telpirion.compose.viewmodels.DictionaryViewModel

@Composable
fun ReaderAppNavDisplay(
    navigationState: NavigationState,
    navigator: Navigator,
    recentWorkId: String,
    selectedReferenceTab: ReferenceTab,
    onSelectReferenceTab: (ReferenceTab) -> Unit,
    dictionaryViewModel: DictionaryViewModel,
    setTopBarActions: (List<TopBarAction>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val provider = entryProvider<NavKey> {
        entry<LibraryRoute> {
            LaunchedEffect(Unit) { setTopBarActions(emptyList()) }
            LibraryScreen(
                onOpenWork = navigator::openWork,
            )
        }

        entry<RecentRoute> {
            ReadingScreen(
                workId = recentWorkId,
                isTranslation = false,
                mode = ReadingMode.Work,
                dictionaryViewModel = dictionaryViewModel,
                setTopBarActions = setTopBarActions,
            )
        }

        entry<ReaderRoute> { route ->
            ReadingScreen(
                workId = route.workId,
                isTranslation = route.isTranslation,
                mode = ReadingMode.Work,
                dictionaryViewModel = dictionaryViewModel,
                setTopBarActions = setTopBarActions,
            )
        }

        entry<ReferenceRoute> {
            ReferenceScreen(
                selectedTab = selectedReferenceTab,
                onSelectTab = onSelectReferenceTab,
                dictionaryViewModel = dictionaryViewModel,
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
