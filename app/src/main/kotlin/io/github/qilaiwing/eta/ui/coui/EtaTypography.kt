package io.github.qilaiwing.eta.ui.coui

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.itos.coui.theme.CouiTypography

/**
 * Eta 排版梯度：保留 Miuix 默认的 14 种文字样式（主源码使用的 12 种全部覆盖），
 * 字号使用 sp，自动遵循系统字体缩放（fontScale）与 Eta 的密度缩放（LocalDensity）。
 *
 * 数值参照 Miuix 0.9.5-rc06 `defaultTextStyles()`：
 * main/paragraph/button/headline1 17sp，body1/headline2 16sp，body2/subtitle 14sp，
 * footnote1 13sp，footnote2 11sp，title1 32sp，title2 24sp，title3 20sp，title4 18sp。
 */
@Immutable
data class EtaTypography(
    val main: TextStyle = TextStyle(fontSize = 17.sp),
    val paragraph: TextStyle = TextStyle(fontSize = 17.sp, lineHeight = 1.2f.em),
    val body1: TextStyle = TextStyle(fontSize = 16.sp),
    val body2: TextStyle = TextStyle(fontSize = 14.sp),
    val button: TextStyle = TextStyle(fontSize = 17.sp),
    val footnote1: TextStyle = TextStyle(fontSize = 13.sp),
    val footnote2: TextStyle = TextStyle(fontSize = 11.sp),
    val headline1: TextStyle = TextStyle(fontSize = 17.sp),
    val headline2: TextStyle = TextStyle(fontSize = 16.sp),
    val subtitle: TextStyle = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold),
    val title1: TextStyle = TextStyle(fontSize = 32.sp),
    val title2: TextStyle = TextStyle(fontSize = 24.sp),
    val title3: TextStyle = TextStyle(fontSize = 20.sp),
    val title4: TextStyle = TextStyle(fontSize = 18.sp),
) {
    /** 映射到 COUI 的通用排版入口（body / label / menuItem），供 COUI 组件继承。 */
    fun toCouiTypography(): CouiTypography = CouiTypography(
        body = body1,
        label = footnote1.copy(fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.4.sp),
        menuItem = body2.copy(
            fontWeight = FontWeight.Medium,
            lineHeight = 20.sp,
            letterSpacing = 0.1.sp,
        ),
    )

    companion object {
        val Default: EtaTypography = EtaTypography()

        /** 当前主源码使用的 12 种文字样式名。 */
        val UsedStyleNames: Set<String> = setOf(
            "footnote2",
            "footnote1",
            "body2",
            "body1",
            "headline1",
            "button",
            "subtitle",
            "title2",
            "title3",
            "main",
            "title4",
            "title1",
        )
    }
}
