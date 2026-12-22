package io.github.qilaiwing.eta.ui.components.chat.dock

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.ui.components.currentGlassOverlayBackdrop
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val DockPanelHalfFraction = 0.55f
private const val DockPanelMinFraction = 0.5f
private const val DockPanelDragDismissVelocity = 900f

/**
 * 统一 Eta 毛玻璃底部面板外壳。
 *
 * 初始半屏，向上拖到全屏，向下拖回半屏或收起；返回键和点击遮罩由 GlassBottomSheet 处理。
 * 正文只拿到一个有界高度的 Modifier，长内容由各面板自己的列表滚动；键盘、系统边距、
 * 暗色和顶部遮罩沿用 GlassBottomSheet 的实现，不再自建 backdrop 采样。
 */
@Composable
internal fun DockPanelScaffold(
    show: Boolean,
    title: String,
    onDismiss: () -> Unit,
    onDismissFinished: (() -> Unit)? = null,
    content: @Composable (Modifier) -> Unit,
) {
    val backdrop = currentGlassOverlayBackdrop()
    GlassBottomSheet(
        show = show,
        backdrop = backdrop,
        progressiveBlur = false,
        title = null,
        onDismissRequest = onDismiss,
        onDismissFinished = onDismissFinished,
        insideMargin = DpSize(0.dp, 0.dp),
        allowDismiss = true,
        enableNestedScroll = true,
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(innerPadding),
        ) {
            val density = LocalDensity.current
            val windowHeight = with(density) { LocalWindowInfo.current.containerSize.height.toDp() }
            val availableHeight = if (maxHeight.value.isFinite() && maxHeight > 0.dp) {
                maxHeight
            } else {
                windowHeight
            }
            val availableHeightPx = with(density) { availableHeight.toPx() }.coerceAtLeast(1f)
            val fraction = remember { Animatable(DockPanelHalfFraction) }
            val scope = rememberCoroutineScope()
            LaunchedEffect(show) {
                if (show) fraction.snapTo(DockPanelHalfFraction)
            }
            val dragState = rememberDraggableState { delta ->
                val next = (fraction.value - delta / availableHeightPx)
                    .coerceIn(DockPanelMinFraction, 1f)
                scope.launch { fraction.snapTo(next) }
            }
            val dragModifier = Modifier.draggable(
                state = dragState,
                orientation = Orientation.Vertical,
                onDragStopped = { velocity ->
                    val current = fraction.value
                    val target = when {
                        velocity > DockPanelDragDismissVelocity ->
                            if (current < 0.7f) null else DockPanelHalfFraction
                        velocity < -DockPanelDragDismissVelocity -> 1f
                        current < 0.62f -> null
                        current > 0.8f -> 1f
                        else -> DockPanelHalfFraction
                    }
                    if (target == null) {
                        onDismiss()
                    } else {
                        scope.launch {
                            fraction.animateTo(
                                targetValue = target,
                                animationSpec = spring(stiffness = 420f, dampingRatio = 0.82f),
                            )
                        }
                    }
                },
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .dockPanelHeight(availableHeight) { fraction.value },
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .then(dragModifier)
                        .padding(start = 20.dp, end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = title,
                        style = MiuixTheme.textStyles.title3,
                        color = MiuixTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = onDismiss,
                        minWidth = 44.dp,
                        minHeight = 44.dp,
                    ) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Close1),
                            contentDescription = stringResource(R.string.action_close),
                            modifier = Modifier.size(22.dp),
                            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
                content(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f),
                )
            }
        }
    }
}

/**
 * 在测量阶段读取动画值，避免拖动时每帧重组整个面板正文。
 */
private fun Modifier.dockPanelHeight(
    maxHeight: Dp,
    fraction: () -> Float,
): Modifier = layout { measurable, constraints ->
    val target = (maxHeight.toPx() * fraction()).roundToInt()
        .coerceIn(0, constraints.maxHeight)
    val placeable = measurable.measure(
        constraints.copy(minHeight = target, maxHeight = target),
    )
    layout(placeable.width, target) {
        placeable.place(0, 0)
    }
}
