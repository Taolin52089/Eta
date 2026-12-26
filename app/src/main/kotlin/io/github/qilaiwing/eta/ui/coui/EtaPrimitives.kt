package io.github.qilaiwing.eta.ui.coui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.button.Button
import com.itos.coui.button.CouiButtonColors
import com.itos.coui.button.CouiButtonDefaults
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.itos.coui.theme.CouiTheme

/**
 * Eta 基础文本/按钮原语：供悬浮窗、服务与独立 Activity 等非设置页在去除 Miuix 后使用。
 *
 * - [EtaText]：基于 `BasicText` + [EtaTheme] 的排版与语义色，兼容旧页面常用的 style/color/fontSize 参数；
 * - [EtaIconButton]：COUI 视觉的图标按钮（圆角容器 + 禁用语义 + 无障碍描述），不依赖 TopAppBarButton；
 * - [EtaTextButton]：COUI 视觉的文字按钮，支持主/次样式与等宽布局。
 */
@Composable
fun EtaText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
    style: TextStyle = EtaTheme.textStyles.body1,
) {
    val colors = EtaTheme.colors
    val resolvedColor = color.takeOrElse { colors.onSurface }
    val baseStyle = TextStyle(
        color = resolvedColor,
        fontSize = fontSize,
        fontStyle = fontStyle,
        fontWeight = fontWeight,
        fontFamily = fontFamily,
        letterSpacing = letterSpacing,
        textDecoration = textDecoration,
        lineHeight = lineHeight,
    )
    val mergedStyle = style.merge(
        if (textAlign != null) baseStyle.copy(textAlign = textAlign) else baseStyle,
    )
    if (onTextLayout != null) {
        BasicText(
            text = text,
            modifier = modifier,
            style = mergedStyle,
            onTextLayout = onTextLayout,
            overflow = overflow,
            softWrap = softWrap,
            maxLines = maxLines,
            minLines = minLines,
        )
    } else {
        BasicText(
            text = text,
            modifier = modifier,
            style = mergedStyle,
            overflow = overflow,
            softWrap = softWrap,
            maxLines = maxLines,
            minLines = minLines,
        )
    }
}

/** COUI 视觉的图标按钮：圆角容器、可配置最小尺寸与背景，禁用态保留语义并阻止点击。 */
/** Eta 富文本：支持 AnnotatedString 与 inlineContent（代码高亮、ANSI 输出、内联公式等）。 */
@Composable
fun EtaText(
    text: AnnotatedString,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    inlineContent: Map<String, InlineTextContent> = emptyMap(),
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
    style: TextStyle = EtaTheme.textStyles.body1,
) {
    val colors = EtaTheme.colors
    val resolvedColor = color.takeOrElse { colors.onSurface }
    val baseStyle = TextStyle(
        color = resolvedColor,
        fontSize = fontSize,
        fontStyle = fontStyle,
        fontWeight = fontWeight,
        fontFamily = fontFamily,
        letterSpacing = letterSpacing,
        textDecoration = textDecoration,
        lineHeight = lineHeight,
    )
    val mergedStyle = style.merge(
        if (textAlign != null) baseStyle.copy(textAlign = textAlign) else baseStyle,
    )
    if (onTextLayout != null) {
        BasicText(
            text = text,
            modifier = modifier,
            style = mergedStyle,
            onTextLayout = onTextLayout,
            overflow = overflow,
            softWrap = softWrap,
            maxLines = maxLines,
            minLines = minLines,
            inlineContent = inlineContent,
        )
    } else {
        BasicText(
            text = text,
            modifier = modifier,
            style = mergedStyle,
            overflow = overflow,
            softWrap = softWrap,
            maxLines = maxLines,
            minLines = minLines,
            inlineContent = inlineContent,
        )
    }
}

/**
 * Eta 统一步骤按钮：包装 COUI `Button`（胶囊形、按压形变、轮廓光/跟手光），
 * 自动接入安全的窗口/页面 backdrop，在 API 34+ 真机启用 COUI 背景模糊材质；
 * Robolectric 或渲染器不可用时自动降级为纯色按钮，绝不让渲染器构造失败影响测试。
 */
@Composable
fun EtaButton(
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    enabled: Boolean = true,
    backdrop: CouiBackdrop? = null,
    dark: Boolean = EtaTheme.isDark,
    style: CouiButtonStyle = CouiButtonStyle.Secondary,
    themeTint: Color = CouiTheme.materialTintFor(dark),
    colors: CouiButtonColors = when (style) {
        CouiButtonStyle.Primary -> CouiButtonDefaults.primaryColors(dark)
        CouiButtonStyle.Secondary -> CouiButtonDefaults.secondaryColors(dark)
        CouiButtonStyle.Transparent -> CouiButtonDefaults.transparentColors(dark)
    },
    contentPadding: PaddingValues = CouiButtonDefaults.contentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    val windowBackdrop = rememberCouiWindowBackdrop()
    // 严禁主窗口内按钮采样包含自身的窗口源：RenderThread 会在 RenderNode::prepareTreeImpl 递归栈溢出。
    // 仅当按钮位于 EtaDialog/EtaBottomSheet 独立浮层（源为宿主窗口、天然排除浮层自身）时启用窗口材质。
    val inOverlay = LocalEtaOverlaySurfaceColor.current != null
    val resolvedBackdrop = backdrop ?: if (inOverlay) windowBackdrop else null
    val safeBackdrop = rememberEtaSafeBackdrop(resolvedBackdrop)
    val disabledSemantics = if (!enabled) {
        Modifier.semantics {
            disabled()
            onClick { false }
        }
    } else {
        Modifier
    }
    Button(
        modifier = modifier.then(disabledSemantics),
        onClick = onClick,
        enabled = enabled,
        backdrop = safeBackdrop,
        dark = dark,
        style = style,
        themeTint = themeTint,
        colors = colors,
        contentPadding = contentPadding,
        content = content,
    )
}

/** COUI `Button` 文字重载的 Eta 包装，同样接入安全 backdrop 与纯色降级。 */
@Composable
fun EtaButton(
    modifier: Modifier = Modifier,
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    backdrop: CouiBackdrop? = null,
    dark: Boolean = EtaTheme.isDark,
    style: CouiButtonStyle = CouiButtonStyle.Secondary,
    themeTint: Color = CouiTheme.materialTintFor(dark),
    colors: CouiButtonColors = when (style) {
        CouiButtonStyle.Primary -> CouiButtonDefaults.primaryColors(dark)
        CouiButtonStyle.Secondary -> CouiButtonDefaults.secondaryColors(dark)
        CouiButtonStyle.Transparent -> CouiButtonDefaults.transparentColors(dark)
    },
) {
    require(text.isNotBlank()) { "按钮文案不能为空" }
    EtaButton(
        modifier = modifier,
        onClick = onClick,
        enabled = enabled,
        backdrop = backdrop,
        dark = dark,
        style = style,
        themeTint = themeTint,
        colors = colors,
    ) {
        EtaText(
            text = text,
            color = if (enabled) colors.content else colors.disabledContent,
            style = CouiButtonDefaults.textStyle(),
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * COUI 图标按钮：包装 `com.itos.coui.button.Button`（胶囊形、按压形变与安全 backdrop 材质）。
 *
 * - 默认透明底映射为 `CouiButtonStyle.Transparent`；自定义不透明 `backgroundColor` 映射为
 *   `Secondary` 并覆盖 surface/disabledSurface；
 * - `cornerRadius` 保留参数兼容旧调用，COUI Button 为原生胶囊轮廓（等宽高呈正圆）；
 * - `minWidth`/`minHeight` 通过 `defaultMinSize` 传入，小于 44dp 的紧凑按钮（如 28/36dp）仍保持原尺寸；
 * - 禁用态由 COUI `clickable(enabled = false)` 提供 Disabled 语义并阻止点击。
 */
@Composable
fun EtaIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    backgroundColor: Color = Color.Transparent,
    cornerRadius: Dp = 12.dp,
    minWidth: Dp = 40.dp,
    minHeight: Dp = 40.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    val hasContainer = backgroundColor.isSpecified && backgroundColor.alpha > 0f
    val style = if (hasContainer) CouiButtonStyle.Secondary else CouiButtonStyle.Transparent
    val baseColors = if (hasContainer) {
        CouiButtonDefaults.secondaryColors()
    } else {
        CouiButtonDefaults.transparentColors()
    }
    val buttonColors = if (hasContainer) {
        baseColors.copy(
            surface = backgroundColor,
            disabledSurface = backgroundColor,
        )
    } else {
        baseColors
    }
    EtaButton(
        modifier = modifier.defaultMinSize(minWidth = minWidth, minHeight = minHeight),
        onClick = onClick,
        enabled = enabled,
        style = style,
        colors = buttonColors,
        contentPadding = PaddingValues(0.dp),
    ) {
        Box(contentAlignment = Alignment.Center, content = content)
    }
}

/** COUI 视觉的文字按钮：主操作使用主题强调色，次操作使用高容器表面色；底层为 COUI `Button`。 */
@Composable
fun EtaTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    primary: Boolean = false,
    minWidth: Dp = 0.dp,
    minHeight: Dp = 40.dp,
    horizontalPadding: Dp = 14.dp,
    verticalPadding: Dp = 8.dp,
    insideMargin: PaddingValues? = null,
    contentColor: Color = Color.Unspecified,
    containerColor: Color = Color.Unspecified,
    textStyle: TextStyle = EtaTheme.textStyles.button,
) {
    val etaColors = EtaTheme.colors
    val dark = EtaTheme.isDark
    val style = if (primary) CouiButtonStyle.Primary else CouiButtonStyle.Secondary
    val baseColors = if (primary) {
        CouiButtonDefaults.primaryColors(dark)
    } else {
        CouiButtonDefaults.secondaryColors(dark)
    }
    val defaultBackground = if (primary) etaColors.primary else etaColors.surfaceContainerHigh
    val defaultDisabledBackground = if (primary) etaColors.disabledPrimaryButton else etaColors.surfaceContainer
    val defaultContentColor = if (primary) etaColors.onPrimary else etaColors.onSurface
    val defaultDisabledContent = if (primary) etaColors.disabledOnPrimaryButton else etaColors.disabledOnSurface
    val surface = containerColor.takeOrElse { defaultBackground }
    val disabledSurface = containerColor.takeOrElse { defaultDisabledBackground }
    val content = contentColor.takeOrElse { defaultContentColor }
    val disabledContent = contentColor.takeOrElse { defaultDisabledContent }
    val buttonColors = baseColors.copy(
        surface = surface,
        content = content,
        disabledSurface = disabledSurface,
        disabledContent = disabledContent,
    )
    EtaButton(
        modifier = modifier.defaultMinSize(minWidth = minWidth, minHeight = minHeight),
        onClick = onClick,
        enabled = enabled,
        dark = dark,
        style = style,
        colors = buttonColors,
        contentPadding = insideMargin ?: PaddingValues(
            horizontal = horizontalPadding,
            vertical = verticalPadding,
        ),
    ) {
        EtaText(
            text = text,
            color = if (enabled) content else disabledContent,
            style = textStyle,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
