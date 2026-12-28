package io.github.qilaiwing.eta.ui.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.itos.coui.menu.ProvideCouiMenuBackdrop
import com.itos.coui.theme.CouiTheme
import io.github.qilaiwing.eta.data.model.AppearanceSettings
import io.github.qilaiwing.eta.data.model.AppearanceThemeMode
import io.github.qilaiwing.eta.data.model.DEFAULT_APPEARANCE_DENSITY_SCALE
import io.github.qilaiwing.eta.data.model.normalizeAppearanceDensityScale
import io.github.qilaiwing.eta.ui.coui.EtaColors
import io.github.qilaiwing.eta.ui.coui.EtaPaletteEngine
import io.github.qilaiwing.eta.ui.coui.EtaTheme
import io.github.qilaiwing.eta.ui.coui.EtaTypography
import io.github.qilaiwing.eta.ui.coui.LocalEtaColors
import io.github.qilaiwing.eta.ui.coui.LocalEtaDarkMode
import io.github.qilaiwing.eta.ui.coui.LocalEtaTypography
import io.github.qilaiwing.eta.ui.coui.rememberEtaSystemSeedColor

@Composable
fun AgentAppTheme(
    appearance: AppearanceSettings,
    provideGlassHost: Boolean = false,
    applyDensityScale: Boolean = true,
    onResolvedDarkModeChange: (Boolean) -> Unit = {},
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val isDark = when (appearance.themeMode) {
        AppearanceThemeMode.SYSTEM -> systemDark
        AppearanceThemeMode.LIGHT -> false
        AppearanceThemeMode.DARK -> true
    }

    var lastNotifiedDarkMode by remember { mutableStateOf<Boolean?>(null) }
    SideEffect {
        if (lastNotifiedDarkMode != isDark) {
            lastNotifiedDarkMode = isDark
            onResolvedDarkModeChange(isDark)
        }
    }

    // 单一 AppearanceSettings 数据源驱动 COUI 主题与 Eta 语义 token。
    val systemSeedColor = rememberEtaSystemSeedColor(isDark)
    val palette = remember(appearance, isDark, systemSeedColor) {
        EtaPaletteEngine.generate(
            appearance = appearance,
            isDark = isDark,
            systemSeedColor = systemSeedColor,
        )
    }
    val etaTypography = remember { EtaTypography.Default }
    val couiTypography = remember(etaTypography) { etaTypography.toCouiTypography() }

    CouiTheme(
        darkTheme = isDark,
        colorScheme = palette.couiColors,
        typography = couiTypography,
        materialTint = palette.materialTint,
    ) {
        CompositionLocalProvider(
            LocalEtaColors provides palette.colors,
            LocalEtaTypography provides etaTypography,
            LocalEtaDarkMode provides isDark,
        ) {
            val baseDensity = LocalDensity.current
            val effectiveScale = if (applyDensityScale) {
                normalizeAppearanceDensityScale(appearance.densityScale)
            } else {
                DEFAULT_APPEARANCE_DENSITY_SCALE
            }
            val appDensity = remember(baseDensity, effectiveScale) {
                if (effectiveScale == DEFAULT_APPEARANCE_DENSITY_SCALE) {
                    baseDensity
                } else {
                    Density(
                        density = baseDensity.density * effectiveScale,
                        fontScale = baseDensity.fontScale,
                    )
                }
            }
            CompositionLocalProvider(
                LocalAppearanceSettings provides appearance,
                LocalResolvedDarkMode provides isDark,
                LocalPlatformDensity provides baseDensity,
                LocalDensity provides appDensity,
            ) {
                if (provideGlassHost) {
                    // COUI 窗口背景源：Menu / 材质 Dialog / BottomSheet 从根部采样。
                    // 仅在有 COUI 消费者时离屏录制（isolateWhenIdle=true），空闲时不额外消耗。
                    ProvideCouiMenuBackdrop { windowSource ->
                        Box(modifier = Modifier.fillMaxSize().then(windowSource)) {
                            content()
                        }
                    }
                } else {
                    content()
                }
            }
        }
    }
}

private val DefaultLightHomePaneColor = Color(0xFFF3F3F3)
private val DefaultDarkHomeCanvasColor = Color(0xFF141414)
private val DefaultDarkHomePaneColor = Color(0xFF1C1C1C)

/**
 * 首页聊天舞台的局部 Eta 配色投影（保留聊天舞台的四层明暗关系）：
 * - 浅色下将 `surfaceVariant` 定为柔和浅灰（经典 `#F3F3F3` / Monet `surfaceContainer`），
 *   让搜索胶囊、快捷功能卡片与选中对话块都能在浅灰底上通透浮起；
 * - 经典深色下对齐 Monet 深色 HCT tone 阶梯，采用纯中性炭灰 `#141414` 作为阅读画布、
 *   `#1C1C1C` 作为侧边栏与轻卡片的 `surfaceVariant`，避免纯黑眩光并让 `surface` /
 *   `surfaceVariant` / `surfaceContainer` / `surfaceContainerHigh` 四层层级自然贯通聊天组件。
 */
@Composable
internal fun HomeChatTheme(content: @Composable () -> Unit) {
    val homeColors = resolveHomeChatColors(
        baseColors = EtaTheme.colors,
        appearance = LocalAppearanceSettings.current,
        isDark = LocalResolvedDarkMode.current,
    )
    CompositionLocalProvider(
        LocalEtaColors provides homeColors,
        content = content,
    )
}

internal fun resolveHomeChatColors(
    baseColors: EtaColors,
    appearance: AppearanceSettings,
    isDark: Boolean,
): EtaColors {
    if (!isDark) {
        val lightPane = if (appearance.monetEnabled) {
            baseColors.surfaceContainer
        } else {
            DefaultLightHomePaneColor
        }
        return baseColors.copy(surfaceVariant = lightPane)
    }
    val pureBlack = appearance.pureBlackEnabled
    val isClassicDark = !appearance.monetEnabled && !pureBlack && baseColors.surface.luminance() <= 0.004f
    val canvas = when {
        pureBlack -> Color.Black
        isClassicDark -> DefaultDarkHomeCanvasColor
        else -> baseColors.surface
    }
    val paneSurface = when {
        pureBlack -> lerp(Color.Black, baseColors.surfaceContainer, 0.75f)
        isClassicDark -> DefaultDarkHomePaneColor
        else -> lerp(canvas, baseColors.surfaceContainer, 0.50f)
    }
    return if (isClassicDark) {
        val ink = baseColors.onSurface.copy(alpha = 1f)
        baseColors.copy(
            background = canvas,
            surface = canvas,
            surfaceVariant = paneSurface,
            // 对齐 Monet 深色阶梯（65% / 45%+），保证过程摘要、时间与细小操作图标在炭灰底上清晰易读。
            onSurfaceVariantSummary = ink.copy(alpha = 0.65f),
            onSurfaceVariantActions = ink.copy(alpha = 0.48f),
        )
    } else {
        baseColors.copy(
            background = if (pureBlack) Color.Black else baseColors.background,
            surface = canvas,
            surfaceVariant = paneSurface,
        )
    }
}
