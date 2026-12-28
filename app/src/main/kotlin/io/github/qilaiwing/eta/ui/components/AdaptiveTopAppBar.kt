package io.github.qilaiwing.eta.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import com.itos.coui.theme.CouiTheme
import com.itos.coui.theme.LocalCouiTextStyle
import com.itos.coui.topappbar.CouiTopAppBarDefaults
import com.itos.coui.topappbar.CouiTopAppBarScrollBehavior
import com.itos.coui.topappbar.LargeTopAppBar
import com.itos.coui.topappbar.TopAppBar
import com.itos.coui.topappbar.TopAppBarSurface
import io.github.qilaiwing.eta.ui.app.LocalAppearanceSettings
import androidx.compose.foundation.background
import io.github.qilaiwing.eta.ui.coui.EtaTheme
import io.github.qilaiwing.eta.ui.layout.rememberIsWideScreen

/**
 * 自适应 COUI 顶栏：宽屏/紧凑模式使用固定小标题 [TopAppBar]，手机使用可折叠大标题 [LargeTopAppBar]；
 * 背景渐进模糊与渐变遮罩由 COUI 顶栏表面自动消费 Scaffold 正文源。
 * 带底部扩展内容（例如吸顶分段控件）时复用 [TopAppBarSurface] 提供完整顶栏背景与按钮采样源。
 */
@Composable
fun AdaptiveTopAppBar(
    title: String,
    modifier: Modifier = Modifier,
    expandable: Boolean = !rememberIsWideScreen(),
    subtitle: String = "",
    scrollBehavior: CouiTopAppBarScrollBehavior? = null,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    bottomContent: (@Composable () -> Unit)? = null,
    fitTitle: Boolean = false,
) {
    val dark = CouiTheme.isDark
    val colors = CouiTopAppBarDefaults.colors(dark = dark)
    val barInsets = couiAdaptiveTopBarInsets()
    val titleContent: @Composable () -> Unit = {
        if (subtitle.isBlank()) {
            val titleStyle = LocalCouiTextStyle.current
            if (fitTitle) {
                val maxFontSize = titleStyle.fontSize.takeIf { it.isSpecified && it.value > 0f } ?: 20.sp
                BasicText(
                    text = title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = titleStyle,
                    autoSize = TextAutoSize.StepBased(
                        minFontSize = 12.sp,
                        maxFontSize = maxFontSize,
                        stepSize = 1.sp,
                    ),
                )
            } else {
                BasicText(
                    text = title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = titleStyle,
                )
            }
        } else {
            Column {
                BasicText(
                    text = title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = LocalCouiTextStyle.current,
                )
                BasicText(
                    text = subtitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = EtaTheme.textStyles.footnote1.copy(
                        color = EtaTheme.colors.onSurfaceVariantSummary,
                    ),
                )
            }
        }
    }
    val barModifier = if (bottomContent != null) Modifier.fillMaxWidth() else modifier
    val bar: @Composable () -> Unit = {
        if (expandable) {
            LargeTopAppBar(
                modifier = barModifier,
                title = titleContent,
                navigationIcon = navigationIcon,
                actions = actions,
                scrollBehavior = scrollBehavior,
                dark = dark,
                colors = colors,
                windowInsets = barInsets,
            )
        } else {
            TopAppBar(
                modifier = barModifier,
                title = titleContent,
                navigationIcon = navigationIcon,
                actions = actions,
                dark = dark,
                colors = colors,
                windowInsets = barInsets,
            )
        }
    }
    if (bottomContent == null) {
        bar()
    } else {
        Column(modifier.fillMaxWidth()) {
            bar()
            // 关闭渐进模糊偏好时底部扩展区回退纯色表面（COUI 顶栏本体无模糊开关，见外观设置说明）。
            if (LocalAppearanceSettings.current.progressiveBlurEnabled) {
                TopAppBarSurface(
                    modifier = Modifier.fillMaxWidth(),
                    dark = dark,
                ) {
                    bottomContent()
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(EtaTheme.colors.surface),
                ) {
                    bottomContent()
                }
            }
        }
    }
}
