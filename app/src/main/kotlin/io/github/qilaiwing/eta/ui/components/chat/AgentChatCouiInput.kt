package io.github.qilaiwing.eta.ui.components.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.onConsumedWindowInsetsChanged
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.effect.CouiFloatingRenderer
import com.itos.coui.icon.Icon
import com.itos.coui.messageinput.CouiMessageInputAction
import com.itos.coui.messageinput.CouiMessageInputBarColors
import com.itos.coui.messageinput.CouiMessageInputBarDefaults
import com.itos.coui.messageinput.MessageInputBar
import com.itos.coui.theme.CouiTheme
import io.github.qilaiwing.eta.ui.coui.isRobolectricRuntime

/**
 * 测试环境（Robolectric）或浮动渲染器不可用时走纯色回退；真机/模拟器保持 COUI 原生 MessageInputBar。
 * 单独抽出纯函数便于单测覆盖降级判定。
 */
internal fun etaChatInputUsesCouiMessageInputBar(
    robolectric: Boolean = isRobolectricRuntime(),
): Boolean = !robolectric

/**
 * 计算 COUI MessageInputBar 主操作按钮在输入栏容器内的命中区域（像素）。
 * 几何与 COUI 默认值保持一致：胶囊底边扣除剩余导航栏、16dp 底部留白与 1dp 操作底距，主操作固定在最右侧 48dp。
 */
internal fun computeChatInputPrimaryActionBounds(
    barWidthPx: Float,
    barHeightPx: Float,
    remainingNavBottomPx: Float,
    density: Float,
): Rect {
    if (barWidthPx <= 0f || barHeightPx <= 0f || density <= 0f) return Rect.Zero
    val right = barWidthPx - 18f * density
    val bottom = barHeightPx - remainingNavBottomPx - 17f * density
    val left = right - 48f * density
    val top = bottom - 48f * density
    return Rect(left, top, right, bottom)
}

/**
 * 计算 COUI MessageInputBar trailing 操作位在输入栏容器内的命中区域（像素）。
 * 胶囊内 trailing 操作距右 40dp、底 1dp，叠加 surfacePadding（右 16dp、底 16dp）后，
 * 命中框右缘距输入栏右侧 56dp，底缘距底部（扣除导航栏后）17dp。
 */
internal fun computeChatInputTrailingActionBounds(
    barWidthPx: Float,
    barHeightPx: Float,
    remainingNavBottomPx: Float,
    density: Float,
): Rect {
    if (barWidthPx <= 0f || barHeightPx <= 0f || density <= 0f) return Rect.Zero
    val right = barWidthPx - 56f * density
    val bottom = barHeightPx - remainingNavBottomPx - 17f * density
    return Rect(right - 48f * density, bottom - 48f * density, right, bottom)
}

/**
 * 计算 COUI MessageInputBar 前置（附件）操作位在输入栏容器内的命中区域（像素）。
 * 胶囊内前置操作距左 6dp、底 5dp、尺寸 40dp，叠加 surfacePadding（左 16dp、底 16dp）。
 */
internal fun computeChatInputLeadingActionBounds(
    barWidthPx: Float,
    barHeightPx: Float,
    remainingNavBottomPx: Float,
    density: Float,
): Rect {
    if (barWidthPx <= 0f || barHeightPx <= 0f || density <= 0f) return Rect.Zero
    val left = 22f * density
    val bottom = barHeightPx - remainingNavBottomPx - 21f * density
    return Rect(left, bottom - 40f * density, left + 40f * density, bottom)
}

/**
 * Eta 会话输入胶囊统一入口：真机使用 COUI 原生 [MessageInputBar]（模糊材质、渐变遮罩、按压反馈与操作位动画）；
 * Robolectric 或渲染器/背景源不可用时退回同布局、同语义、同 COUI 配色的纯色胶囊，不挂载会崩的浮层渲染器。
 */
@Composable
internal fun EtaChatMessageInputBar(
    state: TextFieldState,
    onSubmit: () -> Unit,
    enabled: Boolean,
    dark: Boolean,
    backdrop: CouiBackdrop?,
    colors: CouiMessageInputBarColors,
    placeholder: String,
    textStyle: TextStyle,
    placeholderStyle: TextStyle,
    leadingAction: CouiMessageInputAction?,
    trailingAction: CouiMessageInputAction?,
    primaryAction: CouiMessageInputAction?,
    interactionSource: MutableInteractionSource,
    modifier: Modifier = Modifier,
) {
    val renderer = remember {
        if (etaChatInputUsesCouiMessageInputBar()) {
            // COUI 浮动渲染器依赖 Skia Mesh/RuntimeShader，个别 ROM 或测试图形桩可能创建失败。
            runCatching { CouiFloatingRenderer.standalone() }.getOrNull()
        } else {
            null
        }
    }
    if (renderer != null && backdrop != null) {
        MessageInputBar(
            modifier = modifier,
            state = state,
            onSubmit = onSubmit,
            enabled = enabled,
            dark = dark,
            backdrop = backdrop,
            renderer = renderer,
            colors = colors,
            placeholder = placeholder,
            leadingAction = leadingAction,
            trailingAction = trailingAction,
            primaryAction = primaryAction,
            interactionSource = interactionSource,
            textStyle = textStyle,
            placeholderStyle = placeholderStyle,
            placeholderMaxLines = 2,
            placeholderOverflow = TextOverflow.Ellipsis,
            lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 1, maxHeightInLines = 6),
        )
    } else {
        EtaChatMessageInputBarFallback(
            modifier = modifier,
            state = state,
            onSubmit = onSubmit,
            enabled = enabled,
            dark = dark,
            colors = colors,
            placeholder = placeholder,
            textStyle = textStyle,
            placeholderStyle = placeholderStyle,
            leadingAction = leadingAction,
            trailingAction = trailingAction,
            primaryAction = primaryAction,
            interactionSource = interactionSource,
        )
    }
}

/**
 * COUI MessageInputBar 的纯色降级实现：保留相同遮罩渐变、导航栏占位消费、胶囊圆角与留白、
 * 三个操作位（前置/尾部/主操作）的显隐与禁用语义，以及输入法“发送”提交行为；不创建任何 RuntimeShader。
 */
@Composable
private fun EtaChatMessageInputBarFallback(
    state: TextFieldState,
    onSubmit: () -> Unit,
    enabled: Boolean,
    dark: Boolean,
    colors: CouiMessageInputBarColors,
    placeholder: String,
    textStyle: TextStyle,
    placeholderStyle: TextStyle,
    leadingAction: CouiMessageInputAction?,
    trailingAction: CouiMessageInputAction?,
    primaryAction: CouiMessageInputAction?,
    interactionSource: MutableInteractionSource,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val navigation = WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)
    var consumedInsets by remember { mutableStateOf(WindowInsets(0, 0, 0, 0)) }
    val remainingNavBottomPx = navigation.exclude(consumedInsets).getBottom(density)
    val shape = CouiMessageInputBarDefaults.shape
    val themeBackground = CouiTheme.colorSchemeFor(dark).background
    val surfaceColors = remember(dark, themeBackground) {
        if (dark) listOf(themeBackground, themeBackground) else listOf(Color(0x00C2C2C2), Color(0xCCF0F1F2))
    }
    val capsuleColor = remember(dark) { Color(if (dark) 0xFA1E1E1E else 0xFAFAFAFA) }
    val contentColor = if (enabled) colors.content else colors.content.copy(alpha = colors.content.alpha * 0.38f)
    val resolvedTextStyle = CouiMessageInputBarDefaults.textStyle().merge(textStyle).copy(color = contentColor)
    val resolvedPlaceholderStyle = CouiMessageInputBarDefaults.placeholderStyle()
        .merge(placeholderStyle)
        .copy(color = colors.hint)
    var ownsFocus by remember { mutableStateOf(false) }
    LaunchedEffect(enabled) {
        if (!enabled && ownsFocus) {
            keyboard?.hide()
            focusManager.clearFocus()
        }
    }
    val leadingVisible = leadingAction != null
    val trailingVisible = trailingAction != null
    val primaryVisible = primaryAction != null
    val actionCount = (if (trailingVisible) 1 else 0) + (if (primaryVisible) 1 else 0)
    val textStart = if (leadingVisible) 46.dp else 16.dp
    val textEnd = when (actionCount) {
        0 -> 16.dp
        1 -> 58.dp
        else -> 96.dp
    }
    val minHeight = CouiMessageInputBarDefaults.minHeight
    val surfacePadding = CouiMessageInputBarDefaults.surfacePadding
    Box(
        modifier = modifier
            .fillMaxWidth()
            .onConsumedWindowInsetsChanged { consumedInsets = it },
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .drawBehind {
                    val gap = remainingNavBottomPx.toFloat().coerceAtMost(size.height)
                    val bottom = size.height - gap
                    val top = 6.dp.toPx().coerceAtMost(bottom)
                    if (bottom > top) {
                        drawRect(
                            brush = Brush.verticalGradient(surfaceColors, startY = top, endY = bottom),
                            topLeft = Offset(0f, top),
                            size = Size(size.width, bottom - top),
                        )
                    }
                    if (gap > 0f) {
                        drawRect(
                            color = surfaceColors.last(),
                            topLeft = Offset(0f, bottom),
                            size = Size(size.width, gap),
                        )
                    }
                },
        )
        Box(Modifier.windowInsetsPadding(navigation)) {
            Box(
                modifier = Modifier
                    .padding(surfacePadding)
                    .fillMaxWidth()
                    .heightIn(min = minHeight)
                    .clip(shape)
                    .background(capsuleColor, shape),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = textStart, end = textEnd)
                        .heightIn(min = minHeight),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    BasicTextField(
                        state = state,
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { ownsFocus = it.hasFocus },
                        enabled = enabled,
                        textStyle = resolvedTextStyle,
                        interactionSource = interactionSource,
                        cursorBrush = SolidColor(colors.cursor),
                        lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 1, maxHeightInLines = 6),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        onKeyboardAction = { if (enabled) onSubmit() },
                        decorator = { field ->
                            Box(
                                modifier = Modifier.heightIn(min = minHeight),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 14.dp),
                                ) {
                                    field()
                                }
                                if (state.text.isEmpty() && placeholder.isNotEmpty()) {
                                    BasicText(
                                        text = placeholder,
                                        modifier = Modifier.graphicsLayer { translationY = (-0.5).dp.toPx() },
                                        style = resolvedPlaceholderStyle,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        },
                    )
                }
                if (leadingAction != null) {
                    FallbackMessageAction(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 6.dp, bottom = 5.dp)
                            .size(40.dp),
                        action = leadingAction,
                        color = colors.content,
                        enabled = enabled,
                        pressedColor = colors.content,
                    )
                }
                if (trailingAction != null) {
                    FallbackMessageAction(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 40.dp, bottom = 1.dp)
                            .size(48.dp),
                        action = trailingAction,
                        color = colors.content,
                        enabled = enabled,
                        pressedColor = colors.content,
                    )
                }
                if (primaryAction != null) {
                    FallbackMessageAction(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 2.dp, bottom = 1.dp)
                            .size(48.dp),
                        action = primaryAction,
                        color = colors.content,
                        enabled = enabled,
                        pressedColor = colors.pressedIcon,
                    )
                }
            }
        }
    }
}

@Composable
private fun FallbackMessageAction(
    modifier: Modifier,
    action: CouiMessageInputAction,
    color: Color,
    enabled: Boolean,
    pressedColor: Color,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val actionEnabled = enabled && action.enabled
    val tint = when {
        !actionEnabled -> color.copy(alpha = color.alpha * 0.38f)
        pressed -> pressedColor
        else -> color
    }
    Box(
        modifier = modifier
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = actionEnabled,
                role = Role.Button,
                onClick = action.onClick,
            )
            .semantics { contentDescription = action.contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            modifier = Modifier.size(24.dp),
            painter = action.icon,
            contentDescription = null,
            tint = tint,
        )
    }
}
