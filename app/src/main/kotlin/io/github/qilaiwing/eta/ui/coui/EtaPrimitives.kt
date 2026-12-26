package io.github.qilaiwing.eta.ui.coui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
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
    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier
            .defaultMinSize(minWidth = minWidth, minHeight = minHeight)
            .clip(shape)
            .then(if (backgroundColor.isSpecified) Modifier.background(backgroundColor, shape) else Modifier)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { if (!enabled) disabled() },
        contentAlignment = Alignment.Center,
        content = content,
    )
}

/** COUI 视觉的文字按钮：主操作使用主题强调色，次操作使用高容器表面色。 */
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
    val colors = EtaTheme.colors
    val shape = RoundedCornerShape(14.dp)
    val defaultBackground = when {
        primary && enabled -> colors.primary
        primary -> colors.disabledPrimaryButton
        enabled -> colors.surfaceContainerHigh
        else -> colors.surfaceContainer
    }
    val background = containerColor.takeOrElse { defaultBackground }
    val defaultContentColor = when {
        primary && enabled -> colors.onPrimary
        primary -> colors.disabledOnPrimaryButton
        enabled -> colors.onSurface
        else -> colors.disabledOnSurface
    }
    val resolvedContentColor = contentColor.takeOrElse {
        if (enabled) defaultContentColor else colors.disabledOnSurface
    }
    val contentModifier = if (insideMargin != null) {
        Modifier.padding(insideMargin)
    } else {
        Modifier.padding(horizontal = horizontalPadding, vertical = verticalPadding)
    }
    Box(
        modifier = modifier
            .defaultMinSize(minWidth = minWidth, minHeight = minHeight)
            .clip(shape)
            .background(background, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { if (!enabled) disabled() }
            .then(contentModifier),
        contentAlignment = Alignment.Center,
    ) {
        EtaText(
            text = text,
            color = resolvedContentColor,
            style = textStyle,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
