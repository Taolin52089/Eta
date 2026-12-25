package io.github.qilaiwing.eta.agent.overlay.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

internal enum class OverlayStageTheme {
    NORMAL,
    FLUID_CLOUD_DARK,
}

/** 根据是否由流体云入口临时展开选择舞台主题；普通悬浮窗入口保持原主题。 */
internal object OverlayStageThemePolicy {
    fun resolve(fluidCloudStage: Boolean): OverlayStageTheme =
        if (fluidCloudStage) OverlayStageTheme.FLUID_CLOUD_DARK else OverlayStageTheme.NORMAL

    fun isDark(fluidCloudStage: Boolean): Boolean =
        resolve(fluidCloudStage) == OverlayStageTheme.FLUID_CLOUD_DARK
}

/**
 * 普通浅色舞台与流体云深色舞台共用的原生阴影/边框参数与深色增强系数。
 * 两模式仍走同一套 graphicsLayer 原生阴影 + 单层 0.75dp 边框，不引入独立手绘光效路径；
 * 深色仅按系数提升原生 elevation、提亮 accent 阴影并改用蓝调可见边框。
 */
internal object OverlayStageNativeChrome {
    const val ShadowMaxElevationDp = 10f
    const val ShadowMinElevationDp = 3f
    const val DarkShadowBoostFactor = 1.65f
    const val BorderWidthDp = 0.75f
    const val LightBackdropAlpha = 0.13f
    const val DarkBackdropAlpha = 0.26f
    const val DarkShadowHighlightMix = 0.28f
    const val DarkBorderAccentMix = 0.35f
    const val DarkCanvasBorderAccentMix = 0.35f

    fun shadowElevationDp(peekProgress: Float, fluidCloudStage: Boolean = false): Float {
        val base = ShadowMaxElevationDp +
            (ShadowMinElevationDp - ShadowMaxElevationDp) * peekProgress.coerceIn(0f, 1f)
        return if (fluidCloudStage) base * DarkShadowBoostFactor else base
    }

    fun backdropAlpha(fluidCloudStage: Boolean): Float =
        if (fluidCloudStage) DarkBackdropAlpha else LightBackdropAlpha

    /** 深色舞台保留阶段 accent 色相，仅与浅色高光混合提亮原生阴影颜色。 */
    fun darkShadowColor(accent: Color, highlight: Color): Color =
        lerp(accent, highlight, DarkShadowHighlightMix)

    /** 深色卡片单层边框：阶段 accent 与 palette 蓝调边框色混合，并采用 palette 指定 alpha。 */
    fun darkStageBorder(accent: Color, palette: OverlayStagePalette): Color =
        lerp(accent, palette.stageBorder, DarkBorderAccentMix).copy(alpha = palette.stageBorder.alpha)

    /** 深色画布 idle 单层边框：阶段 accent 与 palette 冷蓝 idle 边框色混合。 */
    fun darkCanvasBorder(accent: Color, palette: OverlayStagePalette): Color =
        lerp(accent, palette.canvasBorderIdle, DarkCanvasBorderAccentMix)
            .copy(alpha = palette.canvasBorderIdle.alpha)
}

/**
 * 流体云入口专用深色舞台配色；仅在 fluidCloudStage=true 时覆盖原 Miuix 浅色/夜间主题色，
 * 不修改全局主题，也不影响普通悬浮窗/结果卡片/胶囊。
 */
internal data class OverlayStagePalette(
    val stageBackground: Color,
    val stageBorder: Color,
    val headlineText: Color,
    val secondaryText: Color,
    val controlBackground: Color,
    val controlForeground: Color,
    val controlActive: Color,
    val stopForeground: Color,
    val canvasBackground: Color,
    val canvasBorderIdle: Color,
    val pillBackground: Color,
    val pillText: Color,
    val inputBackground: Color,
    val inputText: Color,
    val inputHint: Color,
    val inputCursor: Color,
) {
    companion object {
        val FluidCloudDark = OverlayStagePalette(
            stageBackground = Color(0xFF121317).copy(alpha = 0.96f),
            stageBorder = Color(0xFFA8C8FF).copy(alpha = 0.42f),
            headlineText = Color(0xFFF4F6FA),
            secondaryText = Color(0xFFB8BEC9),
            controlBackground = Color(0xFF2B2E36),
            controlForeground = Color(0xFFF2F4F8),
            controlActive = Color(0xFF8AB4F8),
            stopForeground = Color(0xFFFF8A80),
            canvasBackground = Color(0xFF000000),
            canvasBorderIdle = Color(0xFF9CC4FF).copy(alpha = 0.26f),
            pillBackground = Color(0xFF2B2E36),
            pillText = Color(0xFFF2F4F8),
            inputBackground = Color(0xFF1F2128),
            inputText = Color(0xFFF2F4F8),
            inputHint = Color(0xFFF2F4F8).copy(alpha = 0.45f),
            inputCursor = Color(0xFF8AB4F8),
        )

        fun resolve(fluidCloudStage: Boolean): OverlayStagePalette? =
            if (OverlayStageThemePolicy.isDark(fluidCloudStage)) FluidCloudDark else null
    }
}
