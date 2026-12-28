package io.github.qilaiwing.eta.ui.coui

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.toArgb
import com.itos.coui.theme.CouiColorScheme
import com.materialkolor.dynamiccolor.ColorSpec
import com.materialkolor.dynamiccolor.DynamicScheme
import com.materialkolor.hct.Hct
import com.materialkolor.palettes.TonalPalette
import com.materialkolor.scheme.SchemeCmf
import com.materialkolor.scheme.SchemeContent
import com.materialkolor.scheme.SchemeExpressive
import com.materialkolor.scheme.SchemeFidelity
import com.materialkolor.scheme.SchemeFruitSalad
import com.materialkolor.scheme.SchemeMonochrome
import com.materialkolor.scheme.SchemeNeutral
import com.materialkolor.scheme.SchemeRainbow
import com.materialkolor.scheme.SchemeTonalSpot
import com.materialkolor.scheme.SchemeVibrant
import io.github.qilaiwing.eta.data.model.AppearanceAccentColor
import io.github.qilaiwing.eta.data.model.AppearancePaletteStyle
import io.github.qilaiwing.eta.data.model.AppearanceSettings

/** 一次解析得到的 Eta + COUI 双主题配色。 */
@Immutable
data class EtaPalette(
    val colors: EtaColors,
    val couiColors: CouiColorScheme,
    val isDark: Boolean,
    /** COUI 材质染色基准：Monet 时取带种子色相的 surface，经典模式保持透明不改变 COUI 原生观感。 */
    val materialTint: Color = Color.Transparent,
)

/**
 * Eta 配色引擎：使用 Material Color Utilities 的 HCT 调色板，按 [AppearanceSettings] 生成
 * [EtaColors] 与 COUI [CouiColorScheme]。
 *
 * 行为对齐 Miuix 0.9.5-rc06 `ThemeController` + `colorsFromSeed` + `monetColors`（Spec2025 仅用于
 * TonalSpot/Neutral/Vibrant/Expressive，CMF 固定 Spec2026，其余降级 Spec2021；色阶取色表一致），
 * 但完全不依赖 Miuix 类型。
 */
object EtaPaletteEngine {
    /** 与 Miuix 在无法读取系统动态色时的默认种子一致。 */
    const val DEFAULT_SYSTEM_SEED_ARGB: Int = 0xFF6750A4.toInt()

    /** 根据强调色枚举解析 HCT 种子色；SYSTEM 使用传入的系统动态主色，缺省时回退默认紫。 */
    fun seedColorFor(accentColor: AppearanceAccentColor, systemSeedColor: Color?): Color = when (accentColor) {
        AppearanceAccentColor.SYSTEM -> systemSeedColor
            ?.takeIf { it.isSpecified }
            ?: Color(DEFAULT_SYSTEM_SEED_ARGB)

        AppearanceAccentColor.BLUE -> Color(0xFF4285F4)
        AppearanceAccentColor.PURPLE -> Color(0xFF7C4DFF)
        AppearanceAccentColor.PINK -> Color(0xFFE91E63)
        AppearanceAccentColor.RED -> Color(0xFFEA4335)
        AppearanceAccentColor.ORANGE -> Color(0xFFFF5722)
        AppearanceAccentColor.YELLOW -> Color(0xFFFBBC04)
        AppearanceAccentColor.GREEN -> Color(0xFF34A853)
        AppearanceAccentColor.TEAL -> Color(0xFF00BCD4)
    }

    /**
     * @param systemSeedColor 系统动态主色；仅 [AppearanceAccentColor.SYSTEM] 且开启 Monet 时参与计算。
     *   为 null / Unspecified 时使用 [DEFAULT_SYSTEM_SEED_ARGB]。
     */
    fun generate(
        appearance: AppearanceSettings,
        isDark: Boolean,
        systemSeedColor: Color? = null,
    ): EtaPalette {
        val baseColors = if (!appearance.monetEnabled) {
            if (isDark) EtaBaselineDark else EtaBaselineLight
        } else {
            val seed = seedColorFor(appearance.accentColor, systemSeedColor)
            val scheme = createScheme(seed, appearance.paletteStyle, isDark)
            val generated = monetColors(
                primaryPalette = scheme.primaryPalette,
                secondaryPalette = scheme.secondaryPalette,
                tertiaryPalette = scheme.tertiaryPalette,
                neutralPalette = scheme.neutralPalette,
                neutralVariantPalette = scheme.neutralVariantPalette,
                errorPalette = scheme.errorPalette,
                dark = isDark,
            )
            generated
        }
        // 纯黑与 Monet 解耦：深色下无论经典还是 Monet 都把页面 background/surface 压到纯黑，
        // 卡片层次仍由容器色区分。
        val etaColors = if (appearance.pureBlackEnabled && isDark) {
            baseColors.copy(
                background = Color.Black,
                surface = Color.Black,
            )
        } else {
            baseColors
        }
        return EtaPalette(
            colors = etaColors,
            couiColors = etaColors.toCouiColorScheme(),
            isDark = isDark,
            materialTint = if (appearance.monetEnabled) etaColors.surface else Color.Transparent,
        )
    }

    /**
     * 语义色到 COUI 角色映射：页面背景取 Eta surface（与 ScaffoldPage 页面底同源），
     * 卡片/弹窗表面取 surfaceContainer，通用容器（搜索胶囊降级底、菜单子菜单）高一阶取
     * surfaceContainerHigh，避免坐在卡片上时同色消失。
     */
    fun EtaColors.toCouiColorScheme(): CouiColorScheme = CouiColorScheme(
        accent = primary,
        onAccent = onPrimary,
        surface = surfaceContainer,
        container = surfaceContainerHigh,
        onSurface = onSurface,
        onSurfaceVariant = onSurfaceVariantSummary,
        outlineVariant = dividerLine,
        accentOnSurface = primary,
        menuSurface = surfaceContainerHigh,
        checkboxAccent = primary,
        menuCheckboxAccent = primary,
        background = surface,
        card = surfaceContainer,
        barMaterialBase = surfaceContainer,
    )

    private fun createScheme(
        seed: Color,
        style: AppearancePaletteStyle,
        dark: Boolean,
    ): DynamicScheme {
        // 与 Miuix 一致：仅这四种风格支持 SPEC_2025，CMF 固定 SPEC_2026，其余降级 SPEC_2021。
        val spec = when (style) {
            AppearancePaletteStyle.TONAL_SPOT,
            AppearancePaletteStyle.NEUTRAL,
            AppearancePaletteStyle.VIBRANT,
            AppearancePaletteStyle.EXPRESSIVE,
            -> ColorSpec.SpecVersion.SPEC_2025

            AppearancePaletteStyle.CMF -> ColorSpec.SpecVersion.SPEC_2026
            else -> ColorSpec.SpecVersion.SPEC_2021
        }
        val hct = Hct.fromInt(seed.toArgb())
        return when (style) {
            AppearancePaletteStyle.TONAL_SPOT -> SchemeTonalSpot(hct, dark, 0.0, spec, DynamicScheme.Platform.PHONE)
            AppearancePaletteStyle.NEUTRAL -> SchemeNeutral(hct, dark, 0.0, spec, DynamicScheme.Platform.PHONE)
            AppearancePaletteStyle.VIBRANT -> SchemeVibrant(hct, dark, 0.0, spec, DynamicScheme.Platform.PHONE)
            AppearancePaletteStyle.EXPRESSIVE -> SchemeExpressive(hct, dark, 0.0, spec, DynamicScheme.Platform.PHONE)
            AppearancePaletteStyle.RAINBOW -> SchemeRainbow(hct, dark, 0.0, spec, DynamicScheme.Platform.PHONE)
            AppearancePaletteStyle.FRUIT_SALAD -> SchemeFruitSalad(hct, dark, 0.0, spec, DynamicScheme.Platform.PHONE)
            AppearancePaletteStyle.MONOCHROME -> SchemeMonochrome(hct, dark, 0.0, spec, DynamicScheme.Platform.PHONE)
            AppearancePaletteStyle.FIDELITY -> SchemeFidelity(hct, dark, 0.0, spec, DynamicScheme.Platform.PHONE)
            AppearancePaletteStyle.CONTENT -> SchemeContent(hct, dark, 0.0, spec, DynamicScheme.Platform.PHONE)
            AppearancePaletteStyle.CMF -> SchemeCmf(hct, dark, 0.0, spec, DynamicScheme.Platform.PHONE)
        }
    }

    /** 与 Miuix `monetColors` 完全一致的色阶取色表（浅/深 tone 对）。 */
    private fun monetColors(
        primaryPalette: TonalPalette,
        secondaryPalette: TonalPalette,
        tertiaryPalette: TonalPalette,
        neutralPalette: TonalPalette,
        neutralVariantPalette: TonalPalette,
        errorPalette: TonalPalette,
        dark: Boolean,
    ): EtaColors {
        fun TonalPalette.color(light: Int, darkTone: Int): Color = Color(tone(if (dark) darkTone else light))

        val primary = primaryPalette.color(42, 78)
        val onPrimary = primaryPalette.color(100, 14)
        val disabledPrimary = neutralPalette.color(90, 24)
        val disabledForeground = neutralPalette.color(72, 43)
        val onSurface = neutralPalette.color(10, 94)
        val surfaceContainer = neutralPalette.color(94, 15)
        val surfaceContainerHigh = neutralPalette.color(92, 17)
        val surfaceContainerHighest = neutralPalette.color(87, 22)
        val onSurfaceVariant = neutralVariantPalette.color(42, 77)

        return EtaColors(
            primary = primary,
            onPrimary = onPrimary,
            primaryVariant = primaryPalette.color(36, 85),
            onPrimaryVariant = onPrimary,
            error = errorPalette.color(40, 80),
            onError = errorPalette.color(100, 20),
            errorContainer = errorPalette.color(92, 28),
            onErrorContainer = errorPalette.color(15, 94),
            disabledPrimary = disabledPrimary,
            disabledOnPrimary = disabledForeground,
            disabledPrimaryButton = disabledPrimary,
            disabledOnPrimaryButton = disabledForeground,
            disabledPrimarySlider = neutralPalette.color(83, 32),
            primaryContainer = primaryPalette.color(90, 32),
            onPrimaryContainer = primaryPalette.color(15, 94),
            secondary = neutralVariantPalette.color(88, 32),
            onSecondary = neutralVariantPalette.color(47, 78),
            secondaryVariant = surfaceContainerHigh,
            onSecondaryVariant = onSurface,
            disabledSecondary = neutralPalette.color(91, 21),
            disabledOnSecondary = disabledForeground,
            disabledSecondaryVariant = neutralPalette.color(95, 14),
            disabledOnSecondaryVariant = disabledForeground,
            secondaryContainer = neutralPalette.color(90, 25),
            onSecondaryContainer = neutralPalette.color(68, 50),
            secondaryContainerVariant = secondaryPalette.color(86, 35),
            onSecondaryContainerVariant = secondaryPalette.color(25, 90),
            tertiaryContainer = tertiaryPalette.color(91, 29),
            onTertiaryContainer = tertiaryPalette.color(22, 91),
            tertiaryContainerVariant = tertiaryPalette.color(86, 35),
            background = neutralPalette.color(98, 6),
            onBackground = onSurface,
            onBackgroundVariant = primary,
            surface = neutralPalette.color(97, 7),
            onSurface = onSurface,
            surfaceVariant = neutralPalette.color(89, 9),
            onSurfaceSecondary = onSurface.copy(alpha = 0.8f),
            onSurfaceVariantSummary = onSurface.copy(alpha = 0.65f),
            onSurfaceVariantActions = onSurface.copy(alpha = 0.45f),
            disabledOnSurface = disabledForeground,
            surfaceContainer = surfaceContainer,
            onSurfaceContainer = onSurface,
            onSurfaceContainerVariant = onSurfaceVariant,
            surfaceContainerHigh = surfaceContainerHigh,
            onSurfaceContainerHigh = onSurfaceVariant,
            surfaceContainerHighest = surfaceContainerHighest,
            onSurfaceContainerHighest = onSurface,
            outline = neutralVariantPalette.color(54, 57),
            dividerLine = neutralPalette.color(83, 25),
            windowDimming = Color.Black.copy(alpha = if (dark) 0.6f else 0.3f),
            sliderKeyPoint = neutralVariantPalette.color(65, 55).copy(alpha = 0.3f),
            sliderKeyPointForeground = primaryPalette.color(70, 62),
            sliderBackground = onSurface.copy(alpha = if (dark) 0.15f else 0.06f),
        )
    }

    /** 非 Monet（经典浅色/深色）基线，数值与 Miuix `lightColorScheme()` / `darkColorScheme()` 一致。 */
    val EtaBaselineLight: EtaColors = EtaColors(
        primary = Color(0xFF3482FF),
        onPrimary = Color.White,
        primaryVariant = Color(0xFF3482FF),
        onPrimaryVariant = Color(0xFFAECDFF),
        error = Color(0xFFE94634),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFDF6F4),
        onErrorContainer = Color(0xFF410002),
        disabledPrimary = Color(0xFFC2D9FF),
        disabledOnPrimary = Color(0xFFF3F8FF),
        disabledPrimaryButton = Color(0xFFC2D9FF),
        disabledOnPrimaryButton = Color(0xFFFFFFFF),
        disabledPrimarySlider = Color(0xFFB8CFF5),
        primaryContainer = Color(0xFF5D9BFF),
        onPrimaryContainer = Color.White,
        secondary = Color(0xFFE6E6E6),
        onSecondary = Color.White,
        secondaryVariant = Color(0xFFF0F0F0),
        onSecondaryVariant = Color(0xFF303030),
        disabledSecondary = Color(0xFFF0F0F0),
        disabledOnSecondary = Color(0xFFFCFCFC),
        disabledSecondaryVariant = Color(0xFFF2F2F2),
        disabledOnSecondaryVariant = Color(0xFFB2B2B2),
        secondaryContainer = Color(0xFFF0F0F0),
        onSecondaryContainer = Color(0xFFA9A9A9),
        secondaryContainerVariant = Color(0xFFF0F0F0),
        onSecondaryContainerVariant = Color(0xFFA8A8A8),
        tertiaryContainer = Color(0xFFEAF2FF),
        onTertiaryContainer = Color(0xFF3482FF),
        tertiaryContainerVariant = Color(0xFFEAF2FF),
        background = Color.White,
        onBackground = Color.Black,
        onBackgroundVariant = Color(0xFF8C93B0),
        surface = Color(0xFFF7F7F7),
        onSurface = Color.Black,
        surfaceVariant = Color.White,
        onSurfaceSecondary = Color(0xCC000000),
        onSurfaceVariantSummary = Color(0x99000000),
        onSurfaceVariantActions = Color(0x66000000),
        disabledOnSurface = Color(0xFFB2B2B2),
        surfaceContainer = Color.White,
        onSurfaceContainer = Color.Black,
        onSurfaceContainerVariant = Color(0xFF959595),
        surfaceContainerHigh = Color(0xFFF0F0F0),
        onSurfaceContainerHigh = Color(0xFFA2A2A2),
        surfaceContainerHighest = Color(0xFFE8E8E8),
        onSurfaceContainerHighest = Color.Black,
        outline = Color(0xFFD9D9D9),
        dividerLine = Color(0xFFE0E0E0),
        windowDimming = Color.Black.copy(alpha = 0.3f),
        sliderKeyPoint = Color(0x4DA3B3CD),
        sliderKeyPointForeground = Color(0xFF6EB5FF),
        sliderBackground = Color(0x0F000000),
    )

    val EtaBaselineDark: EtaColors = EtaColors(
        primary = Color(0xFF277AF7),
        onPrimary = Color.White,
        primaryVariant = Color(0xFF0073DD),
        onPrimaryVariant = Color(0xFF99C7F1),
        error = Color(0xFFF12522),
        onError = Color.White,
        errorContainer = Color(0xFF2E0603),
        onErrorContainer = Color(0xFFFFDAD6),
        disabledPrimary = Color(0xFF253E64),
        disabledOnPrimary = Color(0xFF677993),
        disabledPrimaryButton = Color(0xFF253E64),
        disabledOnPrimaryButton = Color(0xFF677893),
        disabledPrimarySlider = Color(0xFF44587C),
        primaryContainer = Color(0xFF338FE4),
        onPrimaryContainer = Color.White,
        secondary = Color(0xFF505050),
        onSecondary = Color.White,
        secondaryVariant = Color(0xFF434343),
        onSecondaryVariant = Color(0xFFD9D9D9),
        disabledSecondary = Color(0xFF3F3F3F),
        disabledOnSecondary = Color(0xFF797979),
        disabledSecondaryVariant = Color(0xFF404040),
        disabledOnSecondaryVariant = Color(0xFF707170),
        secondaryContainer = Color(0xFF434343),
        onSecondaryContainer = Color(0xFF7C7C7C),
        secondaryContainerVariant = Color(0xFF4F4F4F),
        onSecondaryContainerVariant = Color(0xFF959595),
        tertiaryContainer = Color(0xFF2B3B54),
        onTertiaryContainer = Color(0xFF4788ff),
        tertiaryContainerVariant = Color(0xFF505050),
        background = Color(0xFF242424),
        onBackground = Color(0xE6FFFFFF),
        onBackgroundVariant = Color(0xFF787E96),
        surface = Color.Black,
        onSurface = Color(0xFFF2F2F2),
        surfaceVariant = Color(0xFF242424),
        onSurfaceSecondary = Color(0xCCFFFFFF),
        onSurfaceVariantSummary = Color(0x80FFFFFF),
        onSurfaceVariantActions = Color(0x66FFFFFF),
        disabledOnSurface = Color(0xFF666666),
        surfaceContainer = Color(0xFF242424),
        onSurfaceContainer = Color(0xE6FFFFFF),
        onSurfaceContainerVariant = Color(0xFF737373),
        surfaceContainerHigh = Color(0xFF292929),
        onSurfaceContainerHigh = Color(0xFF666666),
        surfaceContainerHighest = Color(0xFF2D2D2D),
        onSurfaceContainerHighest = Color(0xFFE9E9E9),
        outline = Color(0xFF404040),
        dividerLine = Color(0xFF393939),
        windowDimming = Color.Black.copy(alpha = 0.6f),
        sliderKeyPoint = Color(0x4D7A8AA6),
        sliderKeyPointForeground = Color(0xFF5DAAFF),
        sliderBackground = Color(0x26FFFFFF),
    )
}
