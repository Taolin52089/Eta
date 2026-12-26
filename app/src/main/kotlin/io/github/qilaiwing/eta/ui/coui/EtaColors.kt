package io.github.qilaiwing.eta.ui.coui

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * Eta 语义色门面。
 *
 * 字段名与数量镜像 Miuix `Colors`（53 个角色），便于旧页面按字段名批量迁移到 [EtaTheme.colors]，
 * 但本类型不依赖任何 Miuix 类型，最终移除 Miuix 后仍可独立存在。
 * 主源码直接使用的 26 个字段（onSurfaceVariantSummary / primary / onSurface / surface / ...）全部保留，
 * 其余常用字段（disabled 系列、secondary / tertiary 系列、windowDimming、slider 系列等）一并保留。
 */
@Immutable
data class EtaColors(
    val primary: Color,
    val onPrimary: Color,
    val primaryVariant: Color,
    val onPrimaryVariant: Color,
    val error: Color,
    val onError: Color,
    val errorContainer: Color,
    val onErrorContainer: Color,
    val disabledPrimary: Color,
    val disabledOnPrimary: Color,
    val disabledPrimaryButton: Color,
    val disabledOnPrimaryButton: Color,
    val disabledPrimarySlider: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val secondary: Color,
    val onSecondary: Color,
    val secondaryVariant: Color,
    val onSecondaryVariant: Color,
    val disabledSecondary: Color,
    val disabledOnSecondary: Color,
    val disabledSecondaryVariant: Color,
    val disabledOnSecondaryVariant: Color,
    val secondaryContainer: Color,
    val onSecondaryContainer: Color,
    val secondaryContainerVariant: Color,
    val onSecondaryContainerVariant: Color,
    val tertiaryContainer: Color,
    val onTertiaryContainer: Color,
    val tertiaryContainerVariant: Color,
    val background: Color,
    val onBackground: Color,
    val onBackgroundVariant: Color,
    val surface: Color,
    val onSurface: Color,
    val surfaceVariant: Color,
    val onSurfaceSecondary: Color,
    val onSurfaceVariantSummary: Color,
    val onSurfaceVariantActions: Color,
    val disabledOnSurface: Color,
    val surfaceContainer: Color,
    val onSurfaceContainer: Color,
    val onSurfaceContainerVariant: Color,
    val surfaceContainerHigh: Color,
    val onSurfaceContainerHigh: Color,
    val surfaceContainerHighest: Color,
    val onSurfaceContainerHighest: Color,
    val outline: Color,
    val dividerLine: Color,
    val windowDimming: Color,
    val sliderKeyPoint: Color,
    val sliderKeyPointForeground: Color,
    val sliderBackground: Color,
) {
    companion object {
        /** 当前主源码直接使用的 26 个颜色角色（迁移回归与测试守卫）。 */
        val UsedRoleNames: Set<String> = setOf(
            "onSurfaceVariantSummary",
            "primary",
            "onSurface",
            "onSurfaceVariantActions",
            "surfaceContainerHigh",
            "error",
            "outline",
            "surface",
            "surfaceContainer",
            "surfaceContainerHighest",
            "disabledOnSecondaryVariant",
            "onBackground",
            "surfaceVariant",
            "onPrimary",
            "dividerLine",
            "onSurfaceContainer",
            "secondaryContainer",
            "background",
            "disabledOnSurface",
            "tertiaryContainer",
            "onSurfaceContainerVariant",
            "onError",
            "onTertiaryContainer",
            "onBackgroundVariant",
            "onSurfaceSecondary",
            "onSecondaryVariant",
        )
    }
}
