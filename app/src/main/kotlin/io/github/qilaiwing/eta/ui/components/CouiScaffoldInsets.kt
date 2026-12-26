package io.github.qilaiwing.eta.ui.components

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.Composable
import com.itos.coui.topappbar.CouiTopAppBarDefaults
import io.github.qilaiwing.eta.ui.app.LocalHorizontalCutoutSides

/**
 * COUI Scaffold 使用的横向安全区：遵循双栏窗格的 [LocalHorizontalCutoutSides]，仅消费横向系统栏/缺口，
 * 纵向状态栏交给顶栏、底部导航栏交给页面底部占位自行处理，避免与旧页面内边距重复叠加。
 */
@Composable
internal fun couiHorizontalScaffoldInsets(): WindowInsets =
    WindowInsets.systemBars
        .union(WindowInsets.displayCutout)
        .only(LocalHorizontalCutoutSides.current)

/**
 * COUI 顶栏安全区：默认使用 COUI 顶栏默认值；双栏窗格只避让所属外侧横向缺口，不跨窗格重复留白。
 */
@Composable
internal fun couiAdaptiveTopBarInsets(): WindowInsets {
    val sides = LocalHorizontalCutoutSides.current
    return if (sides == WindowInsetsSides.Horizontal) {
        CouiTopAppBarDefaults.windowInsets
    } else {
        WindowInsets.systemBars
            .union(WindowInsets.displayCutout)
            .only(WindowInsetsSides.Top + sides)
    }
}
