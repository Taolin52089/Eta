package io.github.qilaiwing.eta.ui.components.chat.shell

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassEdgeStrokes
import top.yukonga.miuix.kmp.material.GlassMaterials
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 输入框与贴近输入框的悬浮胶囊共用的玻璃圆角半径。 */
internal val ChatGlassCornerRadius: Dp = 24.dp

/**
 * 输入框的玻璃兜底底色：浅色主题下 Miuix 的 surfaceContainer 与 surface 重合时，
 * 用略深一档的中性底把输入胶囊从页面背景里分出来；其余情况直接复用主题 token。
 */
@Composable
internal fun rememberChatGlassSurfaceColor(): Color {
    val colors = MiuixTheme.colorScheme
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
 * 与底部输入框一致的玻璃容器材质：支持实时背景采样时使用薄玻璃，
 * 不可用或未提供 backdrop 时退回同色 squircle 表面与描边。
 */
@Composable
internal fun Modifier.chatGlassSurface(
    backdrop: Backdrop?,
    isDark: Boolean,
    shape: GlassShape,
    borderColor: Color,
    borderWidth: Dp = 0.5.dp,
): Modifier {
    val fallbackColor = rememberChatGlassSurfaceColor()
    return glassPanel(
        backdrop = backdrop,
        shape = shape,
        style = GlassDefaults.style(isDark),
        material = GlassMaterials.puredThinGlass(isDark),
        stroke = GlassEdgeStrokes.forTheme(
            isDark = isDark,
            light = GlassEdgeStrokes.SmallLight,
            dark = GlassEdgeStrokes.SmallDark,
        ),
        shadow = GlassShadows.Regular,
        shading = false,
        fallback = Modifier
            .squircleSurface(
                color = fallbackColor,
                cornerRadius = ChatGlassCornerRadius,
            )
            .squircleBorder(
                width = borderWidth,
                color = borderColor,
                cornerRadius = ChatGlassCornerRadius,
            ),
    )
}
