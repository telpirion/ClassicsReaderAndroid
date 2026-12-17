package com.telpirion.compose.navigation

import androidx.compose.runtime.mutableStateOf
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.PolymorphicSerializer
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class NavigatorTest {

    private fun createNavigator(startRoute: TopLevelRoute = LibraryRoute): Navigator {
        val routes = TOP_LEVEL_DESTINATIONS.map { it.route }
        val state = NavigationState(
            startRoute = startRoute,
            topLevelRoute = mutableStateOf(startRoute),
            backStacks = routes.associateWith { route -> NavBackStack<NavKey>(route) },
        )
        return Navigator(state)
    }

    @Test
    fun hasFiveTopLevelDestinations() {
        assertEquals(
            listOf(LibraryRoute, RecentRoute, ReferenceRoute, HelpRoute, SettingsRoute),
            TOP_LEVEL_DESTINATIONS.map { it.route },
        )
    }

    @Test
    fun switchingTabsPreservesIndependentBackStacksAndReselectPopsToRoot() {
        val navigator = createNavigator()
        assertEquals(LibraryRoute, navigator.state.currentKey)
        assertEquals(listOf(LibraryRoute), navigator.state.stacksInUse)

        navigator.openWork("CaesarBG", isTranslation = false)
        assertEquals(ReaderRoute("CaesarBG", false), navigator.state.currentKey)

        // Duplicate consecutive push is ignored.
        navigator.openWork("CaesarBG", isTranslation = false)
        assertEquals(2, navigator.state.backStacks[LibraryRoute]?.size)

        // Switch to Reference and back to Library: ReaderRoute is preserved.
        navigator.navigate(ReferenceRoute)
        assertEquals(ReferenceRoute, navigator.state.topLevelRoute)
        assertEquals(ReferenceRoute, navigator.state.currentKey)
        assertEquals(listOf(LibraryRoute, ReferenceRoute), navigator.state.stacksInUse)

        navigator.navigate(LibraryRoute)
        assertEquals(ReaderRoute("CaesarBG", false), navigator.state.currentKey)

        // Reselecting Library pops back to root.
        navigator.navigate(LibraryRoute)
        assertEquals(LibraryRoute, navigator.state.currentKey)
        assertEquals(1, navigator.state.backStacks[LibraryRoute]?.size)
    }

    @Test
    fun goBackPopsNestedRouteThenReturnsToStartRoute() {
        val navigator = createNavigator()
        navigator.navigate(ReferenceRoute)
        navigator.openWork("VirgA", isTranslation = true)
        assertEquals(ReaderRoute("VirgA", true), navigator.state.currentKey)

        navigator.goBack()
        assertEquals(ReferenceRoute, navigator.state.currentKey)

        navigator.goBack()
        assertEquals(LibraryRoute, navigator.state.topLevelRoute)
        assertEquals(LibraryRoute, navigator.state.currentKey)

        // At root of startRoute, goBack is a no-op.
        navigator.goBack()
        assertEquals(LibraryRoute, navigator.state.currentKey)
    }

    @Test
    fun openReferenceClearsNestedRoutesAndSelectsReference() {
        val navigator = createNavigator()
        navigator.navigate(ReferenceRoute)
        navigator.openWork("OvidM", isTranslation = false)
        navigator.navigate(HelpRoute)

        navigator.openReference()
        assertEquals(ReferenceRoute, navigator.state.topLevelRoute)
        assertEquals(ReferenceRoute, navigator.state.currentKey)
        assertEquals(1, navigator.state.backStacks[ReferenceRoute]?.size)
    }

    @Test
    fun savedStateSerializersModuleRoundTripsAllNavKeys() {
        val json = Json { serializersModule = AppNavSavedStateConfiguration.serializersModule }
        val serializer = PolymorphicSerializer(NavKey::class)
        val keys: List<NavKey> = listOf(
            LibraryRoute,
            RecentRoute,
            ReferenceRoute,
            HelpRoute,
            SettingsRoute,
            ReaderRoute(workId = "CaesarBG", isTranslation = true),
        )
        for (key in keys) {
            val encoded = json.encodeToString(serializer, key)
            val decoded = json.decodeFromString(serializer, encoded)
            assertEquals(key, decoded)
        }
    }
}
