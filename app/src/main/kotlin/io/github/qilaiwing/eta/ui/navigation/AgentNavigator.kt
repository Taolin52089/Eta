package io.github.qilaiwing.eta.ui.navigation

import androidx.navigation3.runtime.NavBackStack

/**
 * Eta 导航栈门面：基于 AndroidX Navigation 3 的 [NavBackStack] 保留原有去重、替换截断与回首页语义。
 */
class AgentNavigator(
    val backStack: NavBackStack<AppRoute>,
) {
    fun push(route: AppRoute) {
        if (route !in backStack) {
            backStack.add(route)
        }
    }

    fun replace(route: AppRoute) {
        val existingIndex = backStack.indexOf(route)
        if (existingIndex >= 0) {
            while (backStack.lastIndex > existingIndex) {
                backStack.removeLastOrNull()
            }
            return
        }

        if (backStack.isNotEmpty()) {
            backStack[backStack.lastIndex] = route
        } else {
            backStack.add(route)
        }
    }

    fun pop(): Boolean {
        if (backStack.size <= 1) return false
        backStack.removeLastOrNull()
        return true
    }

    fun popToHome() {
        while (backStack.size > 1) {
            backStack.removeLastOrNull()
        }
        backStack.firstOrNull()?.let { first ->
            if (first !is AppRoute.Home) {
                backStack.clear()
                backStack.add(AppRoute.Home)
            }
        }
    }

    fun current(): AppRoute? = backStack.lastOrNull()
}
