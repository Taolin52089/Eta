package io.github.qilaiwing.eta.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.itos.coui.theme.CouiTheme
import com.itos.coui.topappbar.TopAppBarSurface
import io.github.qilaiwing.eta.ui.app.LocalAppearanceSettings
import io.github.qilaiwing.eta.ui.coui.EtaTheme

/**
 * COUI 自定义顶栏背景容器：在 COUI Scaffold 顶栏槽位内使用 [TopAppBarSurface] 自动采样正文背景，
 * 提供渐进模糊/渐变遮罩与顶栏按钮所需的工具栏背景源；关闭渐进模糊偏好时回退为纯色表面。
 */
@Composable
internal fun TopBarBackdrop(
    modifier: Modifier = Modifier,
    backgroundColor: Color = EtaTheme.colors.surface,
    content: @Composable BoxScope.() -> Unit,
) {
    if (LocalAppearanceSettings.current.progressiveBlurEnabled) {
        TopAppBarSurface(
            modifier = modifier,
            dark = CouiTheme.isDark,
            gradientColor = backgroundColor,
        ) {
            Box(content = content)
        }
    } else {
        Box(
            modifier = modifier.background(backgroundColor),
            content = content,
        )
    }
}
