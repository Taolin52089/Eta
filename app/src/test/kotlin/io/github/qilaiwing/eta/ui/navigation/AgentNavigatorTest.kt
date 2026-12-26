package io.github.qilaiwing.eta.ui.navigation

import androidx.navigation3.runtime.NavBackStack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentNavigatorTest {
    private fun stack(vararg initial: AppRoute): NavBackStack<AppRoute> =
        NavBackStack<AppRoute>().apply { addAll(initial) }

    @Test
    fun pushDeduplicatesRoutesAndKeepsOrder() {
        val backStack = stack(AppRoute.Home)
        val navigator = AgentNavigator(backStack)

        navigator.push(AppRoute.Settings)
        navigator.push(AppRoute.Settings)
        navigator.push(AppRoute.ModelProviderDetail("provider"))

        assertEquals(
            listOf(AppRoute.Home, AppRoute.Settings, AppRoute.ModelProviderDetail("provider")),
            backStack.toList(),
        )
        assertEquals(AppRoute.ModelProviderDetail("provider"), navigator.current())
    }

    @Test
    fun replaceTruncatesExistingTailOrReplacesOnlyTop() {
        val backStack = stack(AppRoute.Home, AppRoute.Settings, AppRoute.Tools, AppRoute.Skills)
        val navigator = AgentNavigator(backStack)

        navigator.replace(AppRoute.Settings)
        assertEquals(listOf(AppRoute.Home, AppRoute.Settings), backStack.toList())

        navigator.replace(AppRoute.ModelProviderDetail("provider"))
        assertEquals(
            listOf(AppRoute.Home, AppRoute.ModelProviderDetail("provider")),
            backStack.toList(),
        )

        val emptyStack = stack()
        val emptyNavigator = AgentNavigator(emptyStack)
        emptyNavigator.replace(AppRoute.Terminal)
        assertEquals(listOf(AppRoute.Terminal), emptyStack.toList())
    }

    @Test
    fun popStopsAtRootAndPopToHomeRestoresHome() {
        val backStack = stack(AppRoute.Home)
        val navigator = AgentNavigator(backStack)
        assertFalse(navigator.pop())
        assertEquals(listOf(AppRoute.Home), backStack.toList())

        navigator.push(AppRoute.Settings)
        navigator.push(AppRoute.Tools)
        assertTrue(navigator.pop())
        assertEquals(listOf(AppRoute.Home, AppRoute.Settings), backStack.toList())

        navigator.popToHome()
        assertEquals(listOf(AppRoute.Home), backStack.toList())

        val otherRoot = stack(AppRoute.Settings, AppRoute.Tools)
        AgentNavigator(otherRoot).popToHome()
        assertEquals(listOf(AppRoute.Home), otherRoot.toList())

        val empty = stack()
        val emptyNavigator = AgentNavigator(empty)
        emptyNavigator.popToHome()
        assertTrue(empty.isEmpty())
        assertNull(emptyNavigator.current())
    }
}
