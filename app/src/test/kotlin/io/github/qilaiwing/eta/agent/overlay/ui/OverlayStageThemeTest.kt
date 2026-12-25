package io.github.qilaiwing.eta.agent.overlay.ui

import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayStageThemeTest {

    @Test
    fun fluidCloudEntrySelectsDarkPaletteAndNormalOverlayKeepsOriginalTheme() {
        assertEquals(OverlayStageTheme.FLUID_CLOUD_DARK, OverlayStageThemePolicy.resolve(fluidCloudStage = true))
        assertEquals(OverlayStageTheme.NORMAL, OverlayStageThemePolicy.resolve(fluidCloudStage = false))
        assertTrue(OverlayStageThemePolicy.isDark(fluidCloudStage = true))
        assertFalse(OverlayStageThemePolicy.isDark(fluidCloudStage = false))

        assertNotNull(OverlayStagePalette.resolve(fluidCloudStage = true))
        assertNull(OverlayStagePalette.resolve(fluidCloudStage = false))
    }

    @Test
    fun darkPaletteHasDarkStageSurfaceHighContrastTextAndBlackCanvas() {
        val palette = OverlayStagePalette.resolve(fluidCloudStage = true)
        assertNotNull(palette)
        palette!!
        assertTrue("stage background should be dark", palette.stageBackground.luminance() < 0.15f)
        assertTrue("headline should be light", palette.headlineText.luminance() > 0.7f)
        assertTrue("secondary text should remain readable", palette.secondaryText.luminance() > 0.4f)
        assertTrue("control background should be dark", palette.controlBackground.luminance() < 0.2f)
        assertTrue("control foreground should be light", palette.controlForeground.luminance() > 0.7f)
        assertTrue("pill background should be dark", palette.pillBackground.luminance() < 0.2f)
        assertTrue("pill text should be light", palette.pillText.luminance() > 0.7f)
        assertEquals(androidx.compose.ui.graphics.Color.Black, palette.canvasBackground)
        assertTrue("input text should be light", palette.inputText.luminance() > 0.7f)
        assertTrue("input background should be dark", palette.inputBackground.luminance() < 0.2f)
    }

    @Test
    fun normalAndDarkStagesShareNativeShadowWithDarkBlueBoostOnly() {
        // 普通浅色模式保持原 elevation 与 0.75dp 单层边框，不启用深色增强。
        assertEquals(10f, OverlayStageNativeChrome.shadowElevationDp(0f, fluidCloudStage = false), 0.0001f)
        assertEquals(3f, OverlayStageNativeChrome.shadowElevationDp(1f, fluidCloudStage = false), 0.0001f)
        assertEquals(6.5f, OverlayStageNativeChrome.shadowElevationDp(0.5f, fluidCloudStage = false), 0.0001f)
        assertEquals(0.13f, OverlayStageNativeChrome.backdropAlpha(fluidCloudStage = false), 0.0001f)
        assertEquals(0.75f, OverlayStageNativeChrome.BorderWidthDp, 0.0001f)

        // 深色模式仅提升同一原生阴影 elevation、降低遮罩并提亮 accent 阴影，不走独立手绘光效。
        val darkExpandedElevation = OverlayStageNativeChrome.shadowElevationDp(0f, fluidCloudStage = true)
        val darkPeekElevation = OverlayStageNativeChrome.shadowElevationDp(1f, fluidCloudStage = true)
        assertTrue("dark expanded shadow should be stronger", darkExpandedElevation > 10f)
        assertTrue("dark peek shadow should stay above original", darkPeekElevation > 3f)
        assertTrue("dark shadow boost should stay restrained", darkExpandedElevation <= 18f)
        assertTrue(
            "dark backdrop should be lighter than before but still dark",
            OverlayStageNativeChrome.backdropAlpha(fluidCloudStage = true) in 0.22f..0.30f,
        )
        val accent = androidx.compose.ui.graphics.Color(0xFF4C8DFF)
        val shadow = OverlayStageNativeChrome.darkShadowColor(accent, androidx.compose.ui.graphics.Color.White)
        assertTrue("dark shadow color should stay accent-hued and brighter", shadow.luminance() > accent.luminance())
        assertTrue(shadow.blue > shadow.red)

        // 深色 palette 边框改为蓝调可见描边，画布 idle 边框使用低透明冷蓝。
        val palette = requireNotNull(OverlayStagePalette.resolve(fluidCloudStage = true))
        assertTrue("dark stage border should be visible blue tint", palette.stageBorder.alpha in 0.35f..0.5f)
        assertTrue("dark stage border should be blue-tinted", palette.stageBorder.blue > palette.stageBorder.red)
        assertTrue("dark canvas idle border should be subtle blue", palette.canvasBorderIdle.alpha in 0.2f..0.35f)
        assertTrue("dark canvas idle border should be blue-tinted", palette.canvasBorderIdle.blue > palette.canvasBorderIdle.red)
        val stageBorder = OverlayStageNativeChrome.darkStageBorder(accent, palette)
        assertEquals(palette.stageBorder.alpha, stageBorder.alpha, 0.0001f)
        assertTrue(stageBorder.blue > stageBorder.red)
        val canvasBorder = OverlayStageNativeChrome.darkCanvasBorder(accent, palette)
        assertEquals(palette.canvasBorderIdle.alpha, canvasBorder.alpha, 0.0001f)
        assertTrue(canvasBorder.blue > canvasBorder.red)
    }
}
