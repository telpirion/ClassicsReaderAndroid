package com.telpirion.compose.navigation

import androidx.compose.runtime.Stable
import androidx.navigation3.runtime.NavKey

/**
 * Handles navigation mutations against [NavigationState] using per-tab back stacks.
 */
@Stable
class Navigator(val state: NavigationState) {

    fun navigate(route: NavKey) {
        if (route is TopLevelRoute && route in state.backStacks) {
            if (route == state.topLevelRoute) {
                popToRoot(route)
            } else {
                state.topLevelRoute = route
            }
            return
        }

        val currentStack = state.backStacks[state.topLevelRoute]
            ?: error("Back stack missing for ${state.topLevelRoute}")
        if (currentStack.lastOrNull() != route) {
            currentStack.add(route)
        }
    }

    fun openWork(workId: String, isTranslation: Boolean) {
        navigate(ReaderRoute(workId = workId, isTranslation = isTranslation))
    }

    fun openReference() {
        popToRoot(ReferenceRoute)
        state.topLevelRoute = ReferenceRoute
    }

    fun goBack() {
        val currentStack = state.backStacks[state.topLevelRoute] ?: return
        if (currentStack.size > 1) {
            currentStack.removeAt(currentStack.lastIndex)
        } else if (state.topLevelRoute != state.startRoute) {
            state.topLevelRoute = state.startRoute
        }
    }

    private fun popToRoot(route: TopLevelRoute) {
        val stack = state.backStacks[route] ?: return
        while (stack.size > 1) {
            stack.removeAt(stack.lastIndex)
        }
    }
}
