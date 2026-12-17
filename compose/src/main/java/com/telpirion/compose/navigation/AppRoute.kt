package com.telpirion.compose.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.navigation3.runtime.NavKey
import androidx.savedstate.serialization.SavedStateConfiguration
import com.telpirion.compose.R
import kotlinx.serialization.Serializable
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic
import kotlinx.serialization.modules.subclass
import com.ericmschmidt.classicsreader.R as CoreResources

/**
 * Type-safe Navigation 3 destination keys for the Compose app.
 */
@Serializable
sealed interface AppRoute : NavKey

/**
 * One of the 5 primary navigation destinations (each owns its own back stack).
 */
@Serializable
sealed interface TopLevelRoute : AppRoute

@Serializable
data object LibraryRoute : TopLevelRoute

@Serializable
data object RecentRoute : TopLevelRoute

@Serializable
data object ReferenceRoute : TopLevelRoute

@Serializable
data object HelpRoute : TopLevelRoute

@Serializable
data object SettingsRoute : TopLevelRoute

@Serializable
data class ReaderRoute(
    val workId: String,
    val isTranslation: Boolean,
) : AppRoute

data class TopLevelDestination(
    val route: TopLevelRoute,
    @StringRes val labelRes: Int,
    @DrawableRes val iconRes: Int,
)

val TOP_LEVEL_DESTINATIONS: List<TopLevelDestination> = listOf(
    TopLevelDestination(
        route = LibraryRoute,
        labelRes = CoreResources.string.nav_drawer_library,
        iconRes = CoreResources.drawable.ic_book_black_24dp,
    ),
    TopLevelDestination(
        route = RecentRoute,
        labelRes = CoreResources.string.nav_drawer_recent,
        iconRes = CoreResources.drawable.ic_bookmark_black_24dp,
    ),
    TopLevelDestination(
        route = ReferenceRoute,
        labelRes = R.string.nav_reference,
        iconRes = CoreResources.drawable.ic_school_black_24dp,
    ),
    TopLevelDestination(
        route = HelpRoute,
        labelRes = CoreResources.string.nav_drawer_help,
        iconRes = CoreResources.drawable.ic_baseline_help_24,
    ),
    TopLevelDestination(
        route = SettingsRoute,
        labelRes = CoreResources.string.action_settings,
        iconRes = CoreResources.drawable.ic_settings_black_24dp,
    ),
)

enum class LibraryTab(@StringRes val labelRes: Int) {
    Library(CoreResources.string.nav_drawer_library),
    Translations(CoreResources.string.nav_drawer_translations),
}

enum class ReferenceTab(@StringRes val labelRes: Int) {
    Dictionary(CoreResources.string.nav_drawer_dictionary),
    Vocab(CoreResources.string.nav_drawer_vocab),
    Grammar(R.string.screen_grammar),
}

/**
 * Explicit polymorphic serializer registration so back-stack saving works under R8 full mode
 * without reflective class lookup.
 */
val AppNavSavedStateConfiguration = SavedStateConfiguration {
    serializersModule = SerializersModule {
        polymorphic(NavKey::class) {
            subclass(LibraryRoute.serializer())
            subclass(RecentRoute.serializer())
            subclass(ReferenceRoute.serializer())
            subclass(HelpRoute.serializer())
            subclass(SettingsRoute.serializer())
            subclass(ReaderRoute.serializer())
        }
    }
}
