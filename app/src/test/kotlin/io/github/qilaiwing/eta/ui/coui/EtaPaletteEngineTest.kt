package io.github.qilaiwing.eta.ui.coui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import io.github.qilaiwing.eta.data.model.AppearanceAccentColor
import io.github.qilaiwing.eta.data.model.AppearancePaletteStyle
import io.github.qilaiwing.eta.data.model.AppearanceSettings
import io.github.qilaiwing.eta.ui.coui.EtaPaletteEngine.toCouiColorScheme
import kotlin.math.max
import kotlin.math.min
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EtaPaletteEngineTest {

    private val systemSeed = Color(0xFF0088CC)
    private val allStyles = AppearancePaletteStyle.entries
    private val allAccents = AppearanceAccentColor.entries

    @Test
    fun paletteStylesCoverAllTenValues() {
        assertEquals(10, allStyles.size)
        assertEquals(
            setOf(
                "TONAL_SPOT", "NEUTRAL", "VIBRANT", "EXPRESSIVE", "RAINBOW",
                "FRUIT_SALAD", "MONOCHROME", "FIDELITY", "CONTENT", "CMF",
            ),
            allStyles.map { it.name }.toSet(),
        )
    }

    @Test
    fun allPaletteStylesProduceValidThemesInLightAndDark() {
        val primariesByStyle = mutableMapOf<AppearancePaletteStyle, Color>()
        for (style in allStyles) {
            val light = EtaPaletteEngine.generate(
                AppearanceSettings(monetEnabled = true, paletteStyle = style, accentColor = AppearanceAccentColor.BLUE),
                isDark = false,
                systemSeedColor = systemSeed,
            )
            val dark = EtaPaletteEngine.generate(
                AppearanceSettings(monetEnabled = true, paletteStyle = style, accentColor = AppearanceAccentColor.BLUE),
                isDark = true,
                systemSeedColor = systemSeed,
            )
            assertFalse(light.isDark)
            assertTrue(dark.isDark)
            assertValidPalette(style, false, light)
            assertValidPalette(style, true, dark)
            assertNotEquals("$style light/dark must differ", light.colors.primary, dark.colors.primary)
            assertTrue("$style light background must be bright", light.colors.surface.luminance() > 0.7f)
            assertTrue("$style dark background must be dark", dark.colors.surface.luminance() < 0.05f)
            primariesByStyle[style] = light.colors.primary
        }
        // 至少多种风格在同一强调色下产生不同的主色（避免引擎退化为单一风格）。
        assertTrue("Expected distinct palette styles, got $primariesByStyle", primariesByStyle.values.toSet().size >= 6)
    }

    private fun assertValidPalette(style: AppearancePaletteStyle, dark: Boolean, palette: EtaPalette) {
        val label = "$style dark=$dark"
        val c = palette.colors
        val keyColors = mapOf(
            "primary" to c.primary,
            "onPrimary" to c.onPrimary,
            "background" to c.background,
            "onBackground" to c.onBackground,
            "surface" to c.surface,
            "onSurface" to c.onSurface,
            "surfaceVariant" to c.surfaceVariant,
            "surfaceContainer" to c.surfaceContainer,
            "surfaceContainerHigh" to c.surfaceContainerHigh,
            "surfaceContainerHighest" to c.surfaceContainerHighest,
            "onSurfaceVariantSummary" to c.onSurfaceVariantSummary,
            "onSurfaceVariantActions" to c.onSurfaceVariantActions,
            "onSurfaceSecondary" to c.onSurfaceSecondary,
            "error" to c.error,
            "outline" to c.outline,
            "dividerLine" to c.dividerLine,
            "disabledOnSecondaryVariant" to c.disabledOnSecondaryVariant,
            "onSurfaceContainer" to c.onSurfaceContainer,
            "secondaryContainer" to c.secondaryContainer,
            "disabledOnSurface" to c.disabledOnSurface,
            "tertiaryContainer" to c.tertiaryContainer,
            "onSurfaceContainerVariant" to c.onSurfaceContainerVariant,
            "onError" to c.onError,
            "onTertiaryContainer" to c.onTertiaryContainer,
            "onBackgroundVariant" to c.onBackgroundVariant,
            "onSecondaryVariant" to c.onSecondaryVariant,
        )
        val translucentRoles = setOf("onSurfaceVariantSummary", "onSurfaceVariantActions", "onSurfaceSecondary")
        assertEquals("Used role list", 26, EtaColors.UsedRoleNames.size)
        for ((name, color) in keyColors) {
            assertTrue("$label $name unspecified", color != Color.Unspecified)
            if (name in translucentRoles) {
                // Miuix 的 summary/actions/secondary 文本角色以 onSurface 叠加透明度（0.8 / 0.65 / 0.45）。
                assertTrue("$label $name alpha=${color.alpha}", color.alpha in 0.4f..1f)
            } else {
                assertEquals("$label $name alpha", 1f, color.alpha, 0.0001f)
            }
            assertTrue("$label $name listed in UsedRoleNames", name in EtaColors.UsedRoleNames)
        }
        // 语义对比度：正文对背景、强调色上的文字对强调色均满足可读性。
        assertTrue(
            "$label onSurface/background contrast too low: ${contrast(c.onSurface, c.surface)}",
            contrast(c.onSurface, c.surface) >= 4.5f,
        )
        assertTrue(
            "$label onBackground/background contrast too low: ${contrast(c.onBackground, c.background)}",
            contrast(c.onBackground, c.background) >= 4.5f,
        )
        assertTrue(
            "$label onAccent/accent contrast too low: ${contrast(palette.couiColors.onAccent, palette.couiColors.accent)}",
            contrast(palette.couiColors.onAccent, palette.couiColors.accent) >= 3.0f,
        )
        // CouiColorScheme 映射一致。
        val coui = palette.couiColors
        assertEquals("$label accent", c.primary, coui.accent)
        assertEquals("$label onAccent", c.onPrimary, coui.onAccent)
        assertEquals("$label controlAccent", c.primary, coui.controlAccent)
        assertEquals("$label background", c.surface, coui.background)
        assertEquals("$label surface", c.surfaceContainer, coui.surface)
        assertEquals("$label container", c.surfaceContainer, coui.container)
        assertEquals("$label card", c.surfaceContainer, coui.card)
        assertEquals("$label menuSurface", c.surfaceContainerHigh, coui.menuSurface)
        assertEquals("$label onSurface", c.onSurface, coui.onSurface)
        assertEquals("$label onSurfaceVariant", c.onSurfaceVariantSummary, coui.onSurfaceVariant)
        assertEquals("$label outlineVariant", c.dividerLine, coui.outlineVariant)
        assertEquals("$label barMaterialBase", c.surfaceContainer, coui.barMaterialBase)
        assertNotEquals("$label barMaterialBase unspecified", Color.Unspecified, coui.barMaterialBase)
        assertEquals("$label accentOnSurface", c.primary, coui.accentOnSurface)
        assertEquals("$label checkboxAccent", c.primary, coui.checkboxAccent)
        assertEquals("$label menuCheckboxAccent", c.primary, coui.menuCheckboxAccent)
    }

    @Test
    fun pureBlackOverridesDarkBackgroundAndSurfaceInDarkModeRegardlessOfMonet() {
        val base = AppearanceSettings(
            monetEnabled = true,
            paletteStyle = AppearancePaletteStyle.TONAL_SPOT,
            accentColor = AppearanceAccentColor.BLUE,
            pureBlackEnabled = true,
        )
        val pureDark = EtaPaletteEngine.generate(base, isDark = true)
        assertEquals(Color.Black, pureDark.colors.background)
        assertEquals(Color.Black, pureDark.colors.surface)
        assertEquals(Color.Black, pureDark.couiColors.background)
        assertNotEquals("Cards must remain distinguishable in pure black", Color.Black, pureDark.colors.surfaceContainer)
        assertNotEquals("Container surface must remain distinguishable", Color.Black, pureDark.couiColors.container)

        val normalDark = EtaPaletteEngine.generate(base.copy(pureBlackEnabled = false), isDark = true)
        assertNotEquals(Color.Black, normalDark.colors.background)
        assertNotEquals(Color.Black, normalDark.colors.surface)

        val pureLight = EtaPaletteEngine.generate(base, isDark = false)
        assertNotEquals(Color.Black, pureLight.colors.background)
        assertNotEquals(Color.Black, pureLight.colors.surface)

        val classicDark = EtaPaletteEngine.generate(
            AppearanceSettings(
                monetEnabled = false,
                pureBlackEnabled = true,
                paletteStyle = AppearancePaletteStyle.TONAL_SPOT,
                accentColor = AppearanceAccentColor.BLUE,
            ),
            isDark = true,
        )
        // 纯黑与 Monet 解耦：经典深色下同样压黑 background/surface，卡片容器色保留层次。
        assertEquals(Color.Black, classicDark.colors.background)
        assertEquals(Color.Black, classicDark.colors.surface)
        assertEquals(
            EtaPaletteEngine.EtaBaselineDark.surfaceContainer,
            classicDark.colors.surfaceContainer,
        )
    }

    @Test
    fun allNineAccentColorsResolveAndSystemSeedDrivesSystemAccent() {
        assertEquals(9, allAccents.size)
        val seeds = allAccents.map { EtaPaletteEngine.seedColorFor(it, systemSeed) }
        assertEquals("All nine accent seeds must be distinct", 9, seeds.toSet().size)
        assertEquals(systemSeed, EtaPaletteEngine.seedColorFor(AppearanceAccentColor.SYSTEM, systemSeed))
        assertEquals(
            Color(EtaPaletteEngine.DEFAULT_SYSTEM_SEED_ARGB),
            EtaPaletteEngine.seedColorFor(AppearanceAccentColor.SYSTEM, null),
        )
        assertEquals(
            Color(EtaPaletteEngine.DEFAULT_SYSTEM_SEED_ARGB),
            EtaPaletteEngine.seedColorFor(AppearanceAccentColor.SYSTEM, Color.Unspecified),
        )
        // 固定强调色不受系统种子影响。
        assertEquals(
            EtaPaletteEngine.seedColorFor(AppearanceAccentColor.BLUE, null),
            EtaPaletteEngine.seedColorFor(AppearanceAccentColor.BLUE, systemSeed),
        )

        val primaries = allAccents.map { accent ->
            EtaPaletteEngine.generate(
                AppearanceSettings(monetEnabled = true, accentColor = accent),
                isDark = false,
                systemSeedColor = systemSeed,
            ).colors.primary
        }
        assertEquals("Each accent should yield a distinct primary", 9, primaries.toSet().size)

        val systemRed = EtaPaletteEngine.generate(
            AppearanceSettings(monetEnabled = true, accentColor = AppearanceAccentColor.SYSTEM),
            isDark = false,
            systemSeedColor = Color(0xFFFF0000),
        ).colors.primary
        val systemBlue = EtaPaletteEngine.generate(
            AppearanceSettings(monetEnabled = true, accentColor = AppearanceAccentColor.SYSTEM),
            isDark = false,
            systemSeedColor = Color(0xFF0000FF),
        ).colors.primary
        assertNotEquals("SYSTEM accent must follow system dynamic seed", systemRed, systemBlue)
        // 指定具体强调色时系统种子不应影响结果。
        val blueFixedA = EtaPaletteEngine.generate(
            AppearanceSettings(monetEnabled = true, accentColor = AppearanceAccentColor.BLUE),
            isDark = false,
            systemSeedColor = Color(0xFFFF0000),
        ).colors.primary
        val blueFixedB = EtaPaletteEngine.generate(
            AppearanceSettings(monetEnabled = true, accentColor = AppearanceAccentColor.BLUE),
            isDark = false,
            systemSeedColor = Color(0xFF0000FF),
        ).colors.primary
        assertEquals(blueFixedA, blueFixedB)
    }

    @Test
    fun monetDisabledUsesMiuixBaselineLightAndDark() {
        for (style in allStyles) {
            for (accent in allAccents) {
                val settings = AppearanceSettings(
                    monetEnabled = false,
                    paletteStyle = style,
                    accentColor = accent,
                    pureBlackEnabled = true,
                )
                val light = EtaPaletteEngine.generate(settings, isDark = false, systemSeedColor = systemSeed)
                val dark = EtaPaletteEngine.generate(settings, isDark = true, systemSeedColor = systemSeed)
                assertEquals(EtaPaletteEngine.EtaBaselineLight, light.colors)
                assertEquals(EtaPaletteEngine.EtaBaselineDark, dark.colors)
                assertEquals(EtaPaletteEngine.EtaBaselineLight.toCouiColorScheme(), light.couiColors)
                assertEquals(EtaPaletteEngine.EtaBaselineDark.toCouiColorScheme(), dark.couiColors)
                // 经典浅色主色与 Miuix 默认 #3482FF 一致，深色 #277AF7。
                assertEquals(Color(0xFF3482FF), light.colors.primary)
                assertEquals(Color(0xFF277AF7), dark.colors.primary)
            }
        }
    }

    @Test
    fun etaColorsMirrorAllMiuixColorRoles() {
        // 53 个角色：data class 主构造函数参数数量守卫，防止迁移中遗漏字段。
        assertEquals(53, EtaColors::class.java.declaredConstructors.first { it.parameterCount == 53 }.parameterCount)
        val palette = EtaPaletteEngine.generate(
            AppearanceSettings(monetEnabled = true, accentColor = AppearanceAccentColor.PURPLE),
            isDark = true,
        )
        assertNotNull(palette.colors.copy())
        assertEquals(palette.colors, palette.colors.copy(surface = palette.colors.surface))
    }

    private fun contrast(foreground: Color, background: Color): Float {
        val bg = background.compositeOver(Color.Black)
        val fg = foreground.compositeOver(bg)
        val l1 = fg.luminance()
        val l2 = bg.luminance()
        return (max(l1, l2) + 0.05f) / (min(l1, l2) + 0.05f)
    }

    private fun Color.compositeOver(background: Color): Color {
        if (alpha >= 0.999f) return this
        val a = alpha
        return Color(
            red = red * a + background.red * (1f - a),
            green = green * a + background.green * (1f - a),
            blue = blue * a + background.blue * (1f - a),
            alpha = 1f,
        )
    }
}
