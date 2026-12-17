@file:Suppress("unused", "UnusedVariable")

package com.telpirion.compose.ui.components

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavOptionsBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.ericmschmidt.classicsreader.info.HelpScreen
import com.ericmschmidt.classicsreader.info.InfoScreen
import com.telpirion.compose.MainActivity
import com.telpirion.compose.ui.screens.LibraryScreen
import com.telpirion.compose.ui.screens.ReadingScreen
import com.telpirion.compose.ui.screens.SettingsScreen
import com.telpirion.compose.viewmodels.DictionaryViewModel
import com.ericmschmidt.classicsreader.R as CoreResources

/**
 * Defines the primary navigation destinations in the app.
 */
open class Screen(val route: String, val label: Int, @DrawableRes val iconRes: Int) {
    object Library : Screen(
        "library/",
        CoreResources.string.nav_drawer_library,
        CoreResources.drawable.ic_book_black_24dp
    ) {
        fun createRoute() = "library/"
    }
    object Recent : Screen(
        "recent/{workId}/{isTranslation}",
        CoreResources.string.nav_drawer_recent,
        CoreResources.drawable.ic_bookmark_black_24dp
    ) {
        fun createRoute(workId: String?, isTranslation: Boolean?) = "recent/$workId/$isTranslation"
    }
    object Translation : Screen(
        "translation/",
        CoreResources.string.nav_drawer_translations,
        CoreResources.drawable.ic_description_black_24dp
    ) {
        fun createRoute() = "translation/"
    }
    object Vocab : Screen(
        "vocab/",
        CoreResources.string.nav_drawer_vocab,
        CoreResources.drawable.ic_school_black_24dp
    ) {
        fun createRoute() = "vocab/"
    }

    object Dictionary : Screen(
        "dictionary/",
        CoreResources.string.nav_drawer_dictionary,
        CoreResources.drawable.ic_description_black_24dp
    ) {
        fun createRoute() = "dictionary/"
    }

    object Settings : Screen(
        "settings/",
        CoreResources.string.action_settings,
        CoreResources.drawable.ic_settings_black_24dp
    ) {
        fun createRoute() = "settings/"
    }
    object Help : Screen(
        "help/",
        CoreResources.string.nav_drawer_help,
        CoreResources.drawable.ic_baseline_help_24
    ) {
        fun createRoute() = "help/"
    }
    object Info : Screen(
        "info/",
        CoreResources.string.nav_drawer_info,
        CoreResources.drawable.ic_baseline_info_24
    ) {
        fun createRoute() = "info/"
    }
}

// NavOptions builder function
fun navOptionsBuilder(navController: NavHostController):  NavOptionsBuilder.() -> Unit {
    return {
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
fun ReaderAppNavHost(
    modifier: Modifier = Modifier,
    context: Context = LocalContext.current,
    dictionaryViewModel: DictionaryViewModel = viewModel(
        viewModelStoreOwner = (context as MainActivity)
    ),
    navController: NavHostController,
    setTopBarActions: (List<TopBarAction>) -> Unit = {}
) {

    NavHost(
        navController = navController,
        startDestination = Screen.Library.route,
        modifier = modifier
    ) {
        composable(
            Screen.Library.route,
        ) { backStackEntry ->
            // Pass the NavController here
            LaunchedEffect(Unit) { setTopBarActions(emptyList()) }
            LibraryScreen(modifier = modifier, screen = Screen.Library, navController = navController)
        }

        composable(
            Screen.Translation.route,
        ) { backStackEntry ->
            LaunchedEffect(Unit) { setTopBarActions(emptyList()) }
            LibraryScreen(modifier = modifier, navController = navController, screen = Screen.Translation)
        }

        composable(
            route = Screen.Recent.route,
            arguments = listOf(
                navArgument("workId") { type = NavType.StringType },
                navArgument("isTranslation") { type = NavType.BoolType })
        ) { backStackEntry ->

            // TODO: Pull from PreferencesDataStore?
            val workId = backStackEntry.arguments?.getString("workId")
            val isTranslation = backStackEntry.arguments?.getBoolean("isTranslation")
            ReadingScreen(
                workId = workId,
                isTranslation = isTranslation ?: false,
                navController = navController,
                setTopBarActions = setTopBarActions
            )
        }

        composable (
            Screen.Vocab.route
        ) { backStackEntry ->
            LaunchedEffect(Unit) {
                dictionaryViewModel.getVocab()
            }
            // Handled by ReadingScreen internally
            ReadingScreen(
                workId = "",
                isTranslation = false,
                navController = navController,
                screen = Screen.Vocab,
                setTopBarActions = setTopBarActions
            )
        }

        composable (
            Screen.Dictionary.route
        ) { backStackEntry ->
            // Handled by ReadingScreen internally
            ReadingScreen(
                workId = "",
                isTranslation = false,
                navController = navController,
                screen = Screen.Dictionary,
                setTopBarActions = setTopBarActions
            )
        }

        composable (
            Screen.Help.route
        ) { backStackEntry ->
            LaunchedEffect(Unit) { setTopBarActions(emptyList()) }
            HelpScreen()
        }

        composable (
            Screen.Info.route
        ) { backStackEntry ->
            LaunchedEffect(Unit) { setTopBarActions(emptyList()) }
            InfoScreen()
        }

        composable(
            Screen.Settings.route,
        ) { backStackEntry ->
            LaunchedEffect(Unit) { setTopBarActions(emptyList()) }
            SettingsScreen()
        }
    }
}