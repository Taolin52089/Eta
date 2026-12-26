package io.github.qilaiwing.eta.ui.navigation

import androidx.compose.runtime.Composable
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.rememberNavBackStack

/**
 * 记住类型化的 Navigation 3 返回栈，并由 Navigation 3 的 SavedState 配置负责序列化与恢复。
 *
 * Navigation 3 的 `rememberNavBackStack` 在 JVM 上暴露为 `NavBackStack<NavKey>`；栈内元素始终是
 * [AppRoute]，因此在此集中做一次受控类型收窄，避免每个调用点重复强转。
 */
@Composable
fun rememberAppBackStack(vararg initialRoutes: AppRoute): NavBackStack<AppRoute> {
    val stack = rememberNavBackStack(*initialRoutes)
    @Suppress("UNCHECKED_CAST")
    return stack as NavBackStack<AppRoute>
}
