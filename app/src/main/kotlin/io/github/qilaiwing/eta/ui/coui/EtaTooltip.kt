package io.github.qilaiwing.eta.ui.coui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.itos.coui.menu.CouiMenuDefaults
import com.itos.coui.theme.CouiTheme
import com.itos.coui.layout.rememberCouiImeInsets
import kotlin.math.roundToInt

/**
 * Eta 自绘 Tooltip（COUI 无通用 Tooltip 组件）：
 * - 轻量文本提示 [EtaTooltip]：长按触发、点击外部/返回键消失，弹出层自动避开 IME；
 * - 富内容提示 [EtaRichTooltip]：由外部 [EtaTooltipState] 控制常驻显隐，可放置复制/编辑等操作。
 * 气泡使用 COUI 圆角与主题色，独立 `Popup` 窗口绘制，不再依赖 TopLayer/Miuix Tooltip。
 */

enum class EtaTooltipPosition { Above, Below }

@Stable
class EtaTooltipState {
    var isVisible by mutableStateOf(false)
        private set

    fun show() {
        isVisible = true
    }

    fun dismiss() {
        isVisible = false
    }
}

@Composable
fun rememberEtaTooltipState(): EtaTooltipState = remember { EtaTooltipState() }

/** 轻量文本 Tooltip：长按 [content] 显示 [text]，支持禁用与上下定位。 */
@Composable
fun EtaTooltip(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    position: EtaTooltipPosition = EtaTooltipPosition.Below,
    state: EtaTooltipState = rememberEtaTooltipState(),
    content: @Composable () -> Unit,
) {
    LaunchedEffect(enabled) {
        if (!enabled) state.dismiss()
    }
    EtaTooltipSurface(
        state = state,
        modifier = modifier,
        position = position,
        triggerOnLongPress = true,
        longPressEnabled = enabled,
        tooltip = { EtaSimpleTooltipBubble(text) },
        content = content,
    )
}

/** 富内容 Tooltip：由外部调用 [EtaTooltipState.show] / [dismiss] 控制显隐。 */
@Composable
fun EtaRichTooltip(
    state: EtaTooltipState,
    modifier: Modifier = Modifier,
    position: EtaTooltipPosition = EtaTooltipPosition.Below,
    triggerOnLongPress: Boolean = false,
    longPressEnabled: Boolean = true,
    tooltip: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    EtaTooltipSurface(
        state = state,
        modifier = modifier,
        position = position,
        triggerOnLongPress = triggerOnLongPress,
        longPressEnabled = longPressEnabled,
        tooltip = tooltip,
        content = content,
    )
}

@Composable
private fun EtaTooltipSurface(
    state: EtaTooltipState,
    modifier: Modifier,
    position: EtaTooltipPosition,
    triggerOnLongPress: Boolean,
    longPressEnabled: Boolean,
    tooltip: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    var anchorBounds by remember { mutableStateOf(IntRect.Zero) }
    val gestureModifier = if (triggerOnLongPress) {
        Modifier.pointerInput(longPressEnabled) {
            if (longPressEnabled) {
                detectTapGestures(onLongPress = { state.show() })
            }
        }
    } else {
        Modifier
    }
    Box(
        modifier = modifier
            .onGloballyPositioned { coordinates ->
                val bounds = coordinates.boundsInWindow()
                anchorBounds = IntRect(
                    bounds.left.roundToInt(),
                    bounds.top.roundToInt(),
                    bounds.right.roundToInt(),
                    bounds.bottom.roundToInt(),
                )
            }
            .then(gestureModifier),
    ) {
        content()
    }
    if (state.isVisible) {
        val density = LocalDensity.current
        val imeBottomPx = rememberCouiImeInsets().getBottom(density)
        val marginPx = with(density) { 8.dp.roundToPx() }
        val gapPx = with(density) { 8.dp.roundToPx() }
        val provider = remember(imeBottomPx, marginPx, gapPx, position, anchorBounds) {
            EtaAnchoredPopupPositionProvider(
                capturedAnchor = anchorBounds,
                imeBottomPx = imeBottomPx,
                marginPx = marginPx,
                gapPx = gapPx,
                tooltip = true,
                preferAbove = position == EtaTooltipPosition.Above,
            )
        }
        Popup(
            popupPositionProvider = provider,
            onDismissRequest = { state.dismiss() },
            properties = PopupProperties(
                focusable = true,
                dismissOnBackPress = true,
                dismissOnClickOutside = true,
            ),
        ) {
            Box(modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                tooltip()
            }
        }
    }
}

@Composable
private fun EtaSimpleTooltipBubble(text: String) {
    val dark = CouiTheme.isDark
    val background = if (dark) Color(0xFF3A3A3C) else Color(0xE6202020)
    BasicText(
        text = text,
        style = CouiTheme.typography.label.copy(color = Color.White),
        modifier = Modifier
            .widthIn(max = 240.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(background)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        maxLines = 3,
    )
}

/** 富提示/气泡的 COUI 表面容器：菜单圆角 + 主题容器色 + 细描边。 */
@Composable
fun EtaTooltipSurfaceContainer(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val colors = CouiTheme.colorScheme
    val shape = CouiMenuDefaults.shape
    Box(
        modifier = modifier
            .clip(shape)
            .background(colors.container)
            .border(0.5.dp, colors.outlineVariant, shape),
    ) {
        content()
    }
}
