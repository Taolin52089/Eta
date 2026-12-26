package io.github.qilaiwing.eta.ui.coui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import com.itos.coui.theme.CouiColorScheme
import com.itos.coui.theme.CouiTheme

/** 当前 Eta 语义色；由 AgentAppTheme 在根部提供，并与 CouiTheme 同源。 */
val LocalEtaColors = staticCompositionLocalOf { EtaPaletteEngine.EtaBaselineLight }

/** 当前 Eta 排版梯度。 */
val LocalEtaTypography = staticCompositionLocalOf { EtaTypography.Default }

/** 当前深浅模式；null 表示尚未由 Eta 根显式提供，回退到 CouiTheme.isDark。 */
val LocalEtaDarkMode = staticCompositionLocalOf<Boolean?> { null }

/**
 * Eta 主题访问入口。
 *
 * [colors] / [textStyles] 来自 Eta 自有适配层；[isDark] 与 [couiColorScheme] 与 [CouiTheme] 保持一致，
 * 因为 AgentAppTheme 使用同一份 [EtaPalette] 同时驱动 CouiTheme 与 Eta locals。
 */
object EtaTheme {
    val colors: EtaColors
        @Composable get() = LocalEtaColors.current

    val textStyles: EtaTypography
        @Composable get() = LocalEtaTypography.current

    val isDark: Boolean
        @Composable get() = LocalEtaDarkMode.current ?: CouiTheme.isDark

    val couiColorScheme: CouiColorScheme
        @Composable get() = CouiTheme.colorScheme
}
