package io.github.qilaiwing.eta.ui.components.chat.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.draw.shadow
import io.github.qilaiwing.eta.ui.coui.EtaTheme

/** 聊天输入胶囊、任务条与候选表单共用的容器圆角半径。 */
internal val ChatGlassCornerRadius: Dp = 24.dp

/**
 * 聊天浮层表面兜底底色：浅色下当 `surfaceContainer` 与 `surface` 重合时，
 * 选用略深一点的浅灰，保证半透明胶囊、任务条与候选卡片能从背景中分离。
 */
@Composable
internal fun rememberChatGlassSurfaceColor(): Color {
    val colors = EtaTheme.colors
    return chatGlassSurfaceFallbackColor(
        surface = colors.surface,
        surfaceContainer = colors.surfaceContainer,
    )
}

internal fun chatGlassSurfaceFallbackColor(
    surface: Color,
    surfaceContainer: Color,
): Color {
    val isDark = surface.luminance() < 0.5f
    return if (!isDark && surfaceContainer == surface) {
        Color(0xFFF5F6F8)
    } else {
        surfaceContainer
    }
}

/**
 * COUI 原生视觉的聊天浮层表面：半透明主题容器 + 细描边 + 柔和投影。
 *
 * 旧实现依赖 Miuix `glassPanel` / `LayerBackdrop` 离屏模糊；迁移后统一改用
 * COUI/ColorOS 17 原生圆角表面与层级阴影，任意设备与 Robolectric 环境均可渲染，
 * 在浅色 / 深色 / 纯黑 / Monet 下均保持可读对比度。
 */
@Composable
internal fun Modifier.chatGlassSurface(
    isDark: Boolean,
    shape: Shape = RoundedCornerShape(ChatGlassCornerRadius),
    borderColor: Color = EtaTheme.colors.outline.copy(alpha = 0.35f),
    borderWidth: Dp = 0.5.dp,
): Modifier {
    val fallbackColor = rememberChatGlassSurfaceColor()
    val fill = if (isDark) {
        fallbackColor.copy(alpha = 0.94f)
    } else {
        Color.White.copy(alpha = 0.94f)
    }
    return this
        .shadow(
            elevation = 10.dp,
            shape = shape,
            clip = false,
            ambientColor = Color.Black.copy(alpha = 0.16f),
            spotColor = Color.Black.copy(alpha = 0.20f),
        )
        .clip(shape)
        .background(fill, shape)
        .border(borderWidth, borderColor, shape)
}
