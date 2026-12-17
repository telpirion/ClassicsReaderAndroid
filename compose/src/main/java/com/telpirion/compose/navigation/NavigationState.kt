package com.telpirion.compose.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator

private val TopLevelRouteSaver: Saver<TopLevelRoute, String> = Saver(
    save = { route ->
        when (route) {
            LibraryRoute -> "library"
            RecentRoute -> "recent"
            ReferenceRoute -> "reference"
            HelpRoute -> "help"
            SettingsRoute -> "settings"
        }
    },
    restore = { key ->
        when (key) {
            "library" -> LibraryRoute
            "recent" -> RecentRoute
            "reference" -> ReferenceRoute
            "help" -> HelpRoute
            "settings" -> SettingsRoute
            else -> LibraryRoute
        }
    },
)

/**
 * Holds independent back stacks for each top-level destination plus the currently selected tab.
 */
@Stable
class NavigationState(
    val startRoute: TopLevelRoute,
    topLevelRoute: MutableState<TopLevelRoute>,
    val backStacks: Map<TopLevelRoute, NavBackStack<NavKey>>,
) {
    var topLevelRoute: TopLevelRoute by topLevelRoute

    val stacksInUse: List<TopLevelRoute>
        get() = if (topLevelRoute == startRoute) {
            listOf(startRoute)
        } else {
            listOf(startRoute, topLevelRoute)
        }

    val currentKey: NavKey
        get() = backStacks[topLevelRoute]?.lastOrNull() ?: topLevelRoute
}

@Composable
fun rememberNavigationState(
    startRoute: TopLevelRoute = LibraryRoute,
    topLevelRoutes: List<TopLevelRoute> = TOP_LEVEL_DESTINATIONS.map { it.route },
): NavigationState {
    val topLevelRoute = rememberSaveable(startRoute, stateSaver = TopLevelRouteSaver) {
        mutableStateOf(startRoute)
    }
    val backStacks = topLevelRoutes.associateWith { route ->
        rememberNavBackStack(AppNavSavedStateConfiguration, route)
    }
    return remember(startRoute, topLevelRoutes) {
        NavigationState(
            startRoute = startRoute,
            topLevelRoute = topLevelRoute,
            backStacks = backStacks,
        )
    }
}

/**
 * Decorates each tab's back stack so saveable UI state and ViewModels survive tab switches and
 * are cleared only when an entry is popped from its own stack.
 */
@Composable
fun NavigationState.toEntries(
    entryProvider: (NavKey) -> NavEntry<NavKey>,
): SnapshotStateList<NavEntry<NavKey>> {
    val decorators = listOf(
        rememberSaveableStateHolderNavEntryDecorator<NavKey>(),
        rememberViewModelStoreNavEntryDecorator(),
    )
    val decoratedEntries = backStacks.mapValues { (_, stack) ->
        rememberDecoratedNavEntries(
            backStack = stack,
            entryDecorators = decorators,
            entryProvider = entryProvider,
        )
    }
    return stacksInUse
        .flatMap { route -> decoratedEntries[route].orEmpty() }
        .toMutableStateList()
}
