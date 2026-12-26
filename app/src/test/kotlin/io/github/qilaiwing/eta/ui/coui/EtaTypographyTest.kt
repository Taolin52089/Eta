package io.github.qilaiwing.eta.ui.coui

import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Test

class EtaTypographyTest {

    @Test
    fun typographyMirrorsMiuixDefaultFontSizes() {
        val t = EtaTypography.Default
        assertEquals(17f, t.main.fontSize.value)
        assertEquals(17f, t.paragraph.fontSize.value)
        assertEquals(16f, t.body1.fontSize.value)
        assertEquals(14f, t.body2.fontSize.value)
        assertEquals(17f, t.button.fontSize.value)
        assertEquals(13f, t.footnote1.fontSize.value)
        assertEquals(11f, t.footnote2.fontSize.value)
        assertEquals(17f, t.headline1.fontSize.value)
        assertEquals(16f, t.headline2.fontSize.value)
        assertEquals(14f, t.subtitle.fontSize.value)
        assertEquals(FontWeight.Bold, t.subtitle.fontWeight)
        assertEquals(32f, t.title1.fontSize.value)
        assertEquals(24f, t.title2.fontSize.value)
        assertEquals(20f, t.title3.fontSize.value)
        assertEquals(18f, t.title4.fontSize.value)
        for (style in listOf(t.main, t.body1, t.body2, t.footnote1, t.footnote2, t.button, t.title1, t.title2, t.title3, t.title4)) {
            assertEquals("Styles must keep sp units so system font scaling applies", true, style.fontSize.isSp)
        }
        assertEquals(12, EtaTypography.UsedStyleNames.size)
    }

    @Test
    fun couiTypographyUsesEtaGradient() {
        val t = EtaTypography.Default
        val coui = t.toCouiTypography()
        assertEquals(t.body1, coui.body)
        assertEquals(12.sp, coui.label.fontSize)
        assertEquals(t.body2.fontSize, coui.menuItem.fontSize)
        assertEquals(FontWeight.Medium, coui.menuItem.fontWeight)
    }
}
