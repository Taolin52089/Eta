package io.github.qilaiwing.eta.ui.components.chat

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.onConsumedWindowInsetsChanged
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentSize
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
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

// —— COUI 17.0.2 MessageInputBar 共享几何与动效常量 ——
// 公开默认值直接取自 CouiMessageInputBarDefaults；其 internal 操作位尺寸/留白按 17.0.2 源码常量对齐，
// 供胶囊、上方胶囊条、fallback 布局与 overlay 统一引用，避免会话区再次散落 14dp/28dp 旧值。
internal val ChatInputCapsuleHorizontalMargin: Dp =
    CouiMessageInputBarDefaults.surfacePadding.calculateStartPadding(LayoutDirection.Ltr)
internal val ChatInputSurfaceTopInset: Dp = CouiMessageInputBarDefaults.surfacePadding.calculateTopPadding()
internal val ChatInputSurfaceBottomInset: Dp = CouiMessageInputBarDefaults.surfacePadding.calculateBottomPadding()
internal val ChatInputCapsuleMinHeight: Dp = CouiMessageInputBarDefaults.minHeight
internal val ChatInputCapsuleCornerRadius: Dp = CouiMessageInputBarDefaults.cornerRadius
internal val ChatCapsuleActionSize: Dp = 48.dp
internal val ChatInputLeadingActionSize: Dp = 40.dp
internal val ChatInputLeadingActionStart: Dp = 6.dp
internal val ChatInputLeadingActionBottom: Dp = 5.dp
internal val ChatInputActionsEnd: Dp = 2.dp
internal val ChatInputActionsBottom: Dp = 1.dp
internal val ChatInputActionSpacing: Dp = (-10).dp
internal val ChatInputTextStartBase: Dp = 16.dp
internal val ChatInputTextStartWithLeading: Dp = 46.dp
internal val ChatInputTextEndBase: Dp = 16.dp
internal val ChatInputTextActionSpacing: Dp = 8.dp
internal const val ChatInputActionAnimationMillis: Int = 280
internal const val ChatInputHiddenActionScale: Float = 0.8f
internal val ChatInputActionEasing: Easing = FastOutSlowInEasing

// —— 输入栏操作图标统一设计规格（与 COUI MessageInputBar iconSize=24dp 对齐；ChatInputActionIconSize=24dp 见 AgentChatFileAttachments.kt） ——
/** 上下文用量圆环 20dp：细线环与 24dp 线性图标视觉重量一致，居中于 48dp 槽位。 */
internal val ChatInputContextRingSize: Dp = 20.dp
/** 按压背景圆直径上限：留在 48dp（前置 40dp）槽内，不改变布局也不触碰相邻槽。 */
internal val ChatInputActionPressFeedbackSize: Dp = 40.dp
/** 普通按压轻微缩放（0.92–0.96 区间）；长按/激活态不再叠加放大。 */
internal const val ChatInputActionPressScale: Float = 0.94f
/** 按压背景反馈不透明度（中性 content 色）。 */
internal const val ChatInputActionPressFeedbackAlpha: Float = 0.08f
/** 禁用态沿用 COUI fallback 的 38% 不透明度。 */
internal const val ChatInputDisabledAlpha: Float = 0.38f
/** 按下收拢 90ms，松手回弹由 [ChatInputActionReleaseSpring] 驱动。 */
internal const val ChatInputActionPressDownMillis: Int = 90
internal val ChatInputActionReleaseSpring: SpringSpec<Float> = spring(dampingRatio = 0.68f, stiffness = 520f)

/** 普通按压缩放：pressAmount 0→1 对应 1→0.94，绝不放大。 */
internal fun chatInputPressedScale(pressAmount: Float): Float =
    1f - (1f - ChatInputActionPressScale) * pressAmount.coerceIn(0f, 1f)

/** 按压背景圆直径（dp）：从 92% 展开到 40dp 上限，始终小于槽位。 */
internal fun chatInputPressFeedbackDiameterDp(pressAmount: Float): Float {
    val amount = pressAmount.coerceIn(0f, 1f)
    return ChatInputActionPressFeedbackSize.value * (0.92f + 0.08f * amount)
}

/** 禁用态图标/文字色调：保持色相并按 COUI 38% 不透明度变淡。 */
internal fun chatInputDisabledTint(base: Color): Color =
    base.copy(alpha = base.alpha * ChatInputDisabledAlpha)

/** 输入框上方胶囊/提示条统一水平边距：与 COUI 胶囊外缘（16dp）对齐。 */
internal val ChatInputAboveCapsuleHorizontalPadding: Dp = ChatInputCapsuleHorizontalMargin

/** 上方元素之间以及最末项与胶囊顶边之间的紧凑统一间距。 */
internal val ChatInputAboveCapsuleGap: Dp = 8.dp

/** 操作位 presence 对应的图标缩放：与 COUI 一致 0.8f → 1f。 */
internal fun chatInputActionIconScale(presence: Float): Float =
    ChatInputHiddenActionScale +
        (1f - ChatInputHiddenActionScale) * presence.coerceIn(0f, 1f)

/** 前置操作位出现时文本起点 16dp → 46dp 的连续让位（对应 COUI textStart）。 */
internal fun chatInputTextStart(leadingPresence: Float): Dp =
    ChatInputTextStartBase +
        (ChatInputTextStartWithLeading - ChatInputTextStartBase) * leadingPresence.coerceIn(0f, 1f)

/** 尾部/主操作位数量对应的文本终点（对应 COUI textEnd 公式：16dp / 58dp / 96dp）。 */
internal fun chatInputTextEnd(hasTrailingAction: Boolean, hasPrimaryAction: Boolean): Dp {
    val count = (if (hasTrailingAction) 1 else 0) + (if (hasPrimaryAction) 1 else 0)
    return if (count == 0) {
        ChatInputTextEndBase
    } else {
        ChatInputActionsEnd + ChatCapsuleActionSize * count +
            ChatInputActionSpacing * (count - 1) + ChatInputTextActionSpacing
    }
}

/** 主操作位出现时尾部操作位向左让位的偏移（COUI：-(48dp + -10dp) * primaryPresence）。 */
internal fun chatInputTrailingActionOffsetX(primaryPresence: Float): Dp =
    -(ChatCapsuleActionSize + ChatInputActionSpacing) * primaryPresence.coerceIn(0f, 1f)

/**
 * 操作位图标/圆环状态切换：与 COUI action presence 同时长同曲线（280ms FastOutSlowInEasing）的
 * 淡入淡出 + 0.8↔1 缩放；退出内容不保留点击或语义节点。
 */
internal fun chatInputSlotTransitionSpec(): ContentTransform =
    ContentTransform(
        targetContentEnter = fadeIn(tween(ChatInputActionAnimationMillis, easing = ChatInputActionEasing)) +
            scaleIn(
                animationSpec = tween(ChatInputActionAnimationMillis, easing = ChatInputActionEasing),
                initialScale = ChatInputHiddenActionScale,
            ),
        initialContentExit = fadeOut(tween(ChatInputActionAnimationMillis, easing = ChatInputActionEasing)) +
            scaleOut(
                animationSpec = tween(ChatInputActionAnimationMillis, easing = ChatInputActionEasing),
                targetScale = ChatInputHiddenActionScale,
            ),
        sizeTransform = SizeTransform(clip = false),
    )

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
    val right = barWidthPx - (ChatInputCapsuleHorizontalMargin + ChatInputActionsEnd).value * density
    val bottom = barHeightPx - remainingNavBottomPx -
        (ChatInputSurfaceBottomInset + ChatInputActionsBottom).value * density
    val size = ChatCapsuleActionSize.value * density
    return Rect(right - size, bottom - size, right, bottom)
}

/**
 * 计算 COUI MessageInputBar trailing 操作位在输入栏容器内的命中区域（像素）。
 * 胶囊内 trailing 操作底 1dp，叠加 surfacePadding（右 16dp、底 16dp）后底缘距底部（扣除导航栏后）17dp；
 * 有主操作时随 primaryPresence 向左让位 38dp，默认满让位时右缘距输入栏右侧 56dp。
 */
internal fun computeChatInputTrailingActionBounds(
    barWidthPx: Float,
    barHeightPx: Float,
    remainingNavBottomPx: Float,
    density: Float,
    primaryPresence: Float = 1f,
): Rect {
    if (barWidthPx <= 0f || barHeightPx <= 0f || density <= 0f) return Rect.Zero
    val right = barWidthPx - (ChatInputCapsuleHorizontalMargin + ChatInputActionsEnd).value * density +
        chatInputTrailingActionOffsetX(primaryPresence).value * density
    val bottom = barHeightPx - remainingNavBottomPx -
        (ChatInputSurfaceBottomInset + ChatInputActionsBottom).value * density
    val size = ChatCapsuleActionSize.value * density
    return Rect(right - size, bottom - size, right, bottom)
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
    val left = (ChatInputCapsuleHorizontalMargin + ChatInputLeadingActionStart).value * density
    val bottom = barHeightPx - remainingNavBottomPx -
        (ChatInputSurfaceBottomInset + ChatInputLeadingActionBottom).value * density
    val size = ChatInputLeadingActionSize.value * density
    return Rect(left, bottom - size, left + size, bottom)
}

/**
 * 会话底部输入甲板：让输入栏上方元素（浏览器 Header 槽、候选表单/任务 Overlay 槽以及队列/附件/编辑提示/听写反馈/流式提示）
 * 与 COUI 胶囊共享同一坐标系。COUI MessageInputBar 自带 28dp 顶部渐变留白，本布局把上方内容叠放到该留白之上
 * （绘制顺序在输入栏之后，不遮挡点击），使最末项与胶囊保持统一的 [ChatInputAboveCapsuleGap] 间距；
 * 输入栏的渐变背景、导航栏消费、IME 行为保持原样。
 *
 * 自下而上的槽位顺序为：inputBar → internalAbove → overlay（候选表单/任务）→ header（浏览器舞台/微缩胶囊）。
 * 顶部安全区 [topSafeInsetPx] 通过限制甲板最大高度生效；当高度不足时依次收紧 internalAbove 与 overlay 的测量上限，
 * 让表单内部滚动而不是把 header 顶到顶栏安全区上方。
 */
@Composable
internal fun EtaChatInputDeck(
    inputBar: @Composable () -> Unit,
    internalAbove: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    header: @Composable () -> Unit = {},
    overlay: @Composable () -> Unit = {},
    topSafeInsetPx: Int = 0,
) {
    Layout(
        modifier = modifier,
        content = {
            Box(Modifier.fillMaxWidth()) { inputBar() }
            Box(Modifier.fillMaxWidth()) { internalAbove() }
            Box(Modifier.fillMaxWidth()) { overlay() }
            Box(Modifier.fillMaxWidth()) { header() }
        },
    ) { measurables, constraints ->
        val looseConstraints = constraints.copy(minHeight = 0)
        val inputPlaceable = measurables[0].measure(looseConstraints)
        val topInsetPx = ChatInputSurfaceTopInset.roundToPx()
        val safeTopPx = topSafeInsetPx.coerceAtLeast(0)
        // 甲板贴底：其最大高度需扣除顶部安全区，确保最上方 header 的屏幕 y 不会小于安全区。
        val safeMaxHeight = (constraints.maxHeight - safeTopPx).coerceIn(0, constraints.maxHeight)
        val maxDeckHeight = safeMaxHeight.coerceAtLeast(inputPlaceable.height)
            .coerceAtMost(constraints.maxHeight)
        val aboveBudget = (maxDeckHeight - inputPlaceable.height + topInsetPx).coerceAtLeast(0)

        // 先量 header（浏览器）与 internalAbove（队列等固定胶囊条），再把剩余高度留给可滚动的候选表单 overlay。
        val headerPlaceable = measurables[3].measure(
            looseConstraints.copy(maxHeight = aboveBudget.coerceAtMost(constraints.maxHeight)),
        )
        val afterHeader = (aboveBudget - headerPlaceable.height).coerceAtLeast(0)
        val internalPlaceable = measurables[1].measure(
            looseConstraints.copy(maxHeight = afterHeader.coerceAtMost(constraints.maxHeight)),
        )
        val afterInternal = (afterHeader - internalPlaceable.height).coerceAtLeast(0)
        val overlayPlaceable = measurables[2].measure(
            looseConstraints.copy(maxHeight = afterInternal.coerceAtMost(constraints.maxHeight)),
        )

        val width = maxOf(
            inputPlaceable.width,
            internalPlaceable.width,
            overlayPlaceable.width,
            headerPlaceable.width,
        ).coerceIn(constraints.minWidth, constraints.maxWidth)
        val aboveHeight = internalPlaceable.height + overlayPlaceable.height + headerPlaceable.height
        val desiredHeight = maxOf(inputPlaceable.height, aboveHeight + inputPlaceable.height - topInsetPx)
        val minDeckHeight = constraints.minHeight.coerceAtMost(constraints.maxHeight)
        val height = desiredHeight.coerceIn(minDeckHeight, maxDeckHeight.coerceAtLeast(minDeckHeight))
        // 输入栏贴底；上方内容底边对齐胶囊顶边（inputTop + 28dp），各末项自带 8dp 底部间距。
        val inputTop = height - inputPlaceable.height
        val internalBottom = inputTop + topInsetPx
        val internalTop = internalBottom - internalPlaceable.height
        val overlayTop = internalTop - overlayPlaceable.height
        val headerTop = (overlayTop - headerPlaceable.height).coerceAtLeast(0)
        layout(width, height) {
            inputPlaceable.placeRelative((width - inputPlaceable.width) / 2, inputTop)
            internalPlaceable.placeRelative((width - internalPlaceable.width) / 2, internalTop)
            overlayPlaceable.placeRelative((width - overlayPlaceable.width) / 2, overlayTop)
            headerPlaceable.placeRelative((width - headerPlaceable.width) / 2, headerTop)
        }
    }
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
    leadingPresence: Float = if (leadingAction != null) 1f else 0f,
    trailingPresence: Float = if (trailingAction != null) 1f else 0f,
    primaryPresence: Float = if (primaryAction != null) 1f else 0f,
    textStart: Dp = chatInputTextStart(leadingPresence),
    textEnd: Dp = chatInputTextEnd(trailingAction != null, primaryAction != null),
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
        // 真机走 COUI 原生 MessageInputBar：presence/textStart/textEnd 由其在内部按同规格动画计算，
        // 与上层 overlay 共用 280ms FastOutSlowInEasing 与相同几何公式。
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
            leadingPresence = leadingPresence,
            trailingPresence = trailingPresence,
            primaryPresence = primaryPresence,
            textStart = textStart,
            textEnd = textEnd,
        )
    }
}

/**
 * COUI MessageInputBar 的纯色降级实现：保留相同遮罩渐变、导航栏占位消费、胶囊圆角与留白、
 * 三个操作位（前置/尾部/主操作）的显隐、让位曲线（textStart/textEnd 280ms、尾部随主操作位左移）与禁用语义，
 * 以及输入法“发送”提交行为；不创建任何 RuntimeShader。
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
    leadingPresence: Float,
    trailingPresence: Float,
    primaryPresence: Float,
    textStart: Dp,
    textEnd: Dp,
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
                // 与 COUI MessageInputBar 相同的裁剪边界：前缀区宽度随 textStart 动画展开。
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .width(textStart)
                        .height(minHeight)
                        .clipToBounds(),
                ) {
                    if (leadingAction != null) {
                        FallbackMessageAction(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .wrapContentSize(Alignment.BottomStart, unbounded = true)
                                .padding(
                                    start = ChatInputLeadingActionStart,
                                    bottom = ChatInputLeadingActionBottom,
                                )
                                .size(ChatInputLeadingActionSize),
                            action = leadingAction,
                            color = colors.content,
                            enabled = enabled,
                            pressedColor = colors.content,
                            presence = leadingPresence,
                        )
                    }
                }
                // 尾部与主操作位共享 textEnd 裁剪区；尾部随主操作位 presence 向左让位，
                // 与 COUI 在画面收拢时同时裁剪图标和点击区的行为一致。
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .width(textEnd)
                        .height(minHeight)
                        .clipToBounds(),
                ) {
                    if (trailingAction != null) {
                        FallbackMessageAction(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .wrapContentSize(Alignment.BottomEnd, unbounded = true)
                                .padding(end = ChatInputActionsEnd, bottom = ChatInputActionsBottom)
                                .offset(x = chatInputTrailingActionOffsetX(primaryPresence))
                                .size(ChatCapsuleActionSize),
                            action = trailingAction,
                            color = colors.content,
                            enabled = enabled,
                            pressedColor = colors.content,
                            presence = trailingPresence,
                        )
                    }
                    if (primaryAction != null) {
                        FallbackMessageAction(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .wrapContentSize(Alignment.BottomEnd, unbounded = true)
                                .padding(end = ChatInputActionsEnd, bottom = ChatInputActionsBottom)
                                .size(ChatCapsuleActionSize),
                            action = primaryAction,
                            color = colors.content,
                            enabled = enabled,
                            pressedColor = colors.pressedIcon,
                            presence = primaryPresence,
                        )
                    }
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
    presence: Float,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val actionEnabled = enabled && action.enabled
    val tint = when {
        !actionEnabled -> color.copy(alpha = color.alpha * 0.38f)
        pressed -> pressedColor
        else -> color
    }
    val clampedPresence = presence.coerceIn(0f, 1f)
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
            modifier = Modifier
                .size(24.dp)
                .graphicsLayer {
                    alpha = clampedPresence
                    val scale = chatInputActionIconScale(clampedPresence)
                    scaleX = scale
                    scaleY = scale
                },
            painter = action.icon,
            contentDescription = null,
            tint = tint,
        )
    }
}
