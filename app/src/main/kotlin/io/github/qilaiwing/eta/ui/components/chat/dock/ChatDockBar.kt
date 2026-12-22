package io.github.qilaiwing.eta.ui.components.chat.dock

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import io.github.qilaiwing.eta.R
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Layout constants tuned for the five-entry chat dock:
 * - [DockBarHorizontalPadding] widens the side gutters from the original zero-padding full-width bar;
 * - [DockBarIconSpacing] (with the compact fallback on narrow screens) keeps the gaps between the five
 *   icons tighter than the original SpaceEvenly spread while keeping 48dp touch targets;
 * - [DockBarMaxContentWidth] keeps the icon group balanced under the wider tablet input bar.
 */
private val DockBarHorizontalPadding = 26.dp
private val DockBarMediumHorizontalPadding = 18.dp
private val DockBarNarrowHorizontalPadding = 12.dp
private val DockBarTinyHorizontalPadding = 4.dp
private val DockBarIconSpacing = 10.dp
private val DockBarCompactIconSpacing = 2.dp
private val DockBarMaxContentWidth = 460.dp
private val DockBarTopPadding = 2.dp
private val DockBarBottomPadding = 2.dp
private val DockBarItemSize = 48.dp
private val DockBarIconSize = 25.dp

/**
 * 纯图标底栏：选中只改变图标颜色，不加胶囊底。
 *
 * [taskProgress] 为 null 表示任务空闲；负数表示任务正在运行但总进度未知；
 * 0..1 表示可确定的任务进度。任务运行时在图标外画一圈动态进度。
 */
@Composable
internal fun ChatDockBar(
    destinations: List<ChatDockDestination> = ChatDockDestination.entries,
    selected: ChatDockDestination?,
    taskProgress: Float?,
    onSelected: (ChatDockDestination) -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val horizontalPadding = when {
            maxWidth >= 340.dp -> DockBarHorizontalPadding
            maxWidth >= 300.dp -> DockBarMediumHorizontalPadding
            maxWidth >= 280.dp -> DockBarNarrowHorizontalPadding
            else -> DockBarTinyHorizontalPadding
        }
        val iconSpacing = if (maxWidth >= 340.dp) DockBarIconSpacing else DockBarCompactIconSpacing
        Row(
            modifier = Modifier
                .align(Alignment.Center)
                .widthIn(max = DockBarMaxContentWidth)
                .fillMaxWidth()
                .padding(
                    start = horizontalPadding,
                    end = horizontalPadding,
                    top = DockBarTopPadding,
                    bottom = DockBarBottomPadding,
                ),
            horizontalArrangement = Arrangement.spacedBy(iconSpacing, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            destinations.forEach { destination ->
                val active = destination == selected
                val label = stringResource(destination.labelRes())
                val running = destination == ChatDockDestination.Tasks && taskProgress != null
                val runningLabel = stringResource(R.string.dock_task_running)
                Box(
                    modifier = Modifier
                        .size(DockBarItemSize)
                        .clip(CircleShape)
                        .selectable(
                            selected = active,
                            role = Role.Tab,
                            onClick = { onSelected(destination) },
                        )
                        .semantics {
                            contentDescription = if (running) "$label，$runningLabel" else label
                            if (running) stateDescription = runningLabel
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    if (running) {
                        DockTaskProgressRing(
                            progress = taskProgress,
                            modifier = Modifier.size(36.dp),
                        )
                    }
                    Icon(
                        painter = rememberSymbolPainter(destination.icon()),
                        contentDescription = null,
                        modifier = Modifier.size(DockBarIconSize),
                        tint = if (active) {
                            MiuixTheme.colorScheme.primary
                        } else {
                            MiuixTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun DockTaskProgressRing(
    progress: Float?,
    modifier: Modifier = Modifier,
) {
    val color = MiuixTheme.colorScheme.primary
    val infinite = rememberInfiniteTransition(label = "dock_task_progress")
    val rotation by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_100, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "dock_task_progress_rotation",
    )
    Canvas(modifier = modifier) {
        val stroke = 2.dp.toPx()
        val arcSize = Size(size.width - stroke, size.height - stroke)
        val topLeft = Offset(stroke / 2f, stroke / 2f)
        if (progress == null) return@Canvas
        if (progress < 0f) {
            drawArc(
                color = color,
                startAngle = rotation,
                sweepAngle = 110f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
        } else {
            drawArc(
                color = color,
                startAngle = -90f,
                sweepAngle = 360f * progress.coerceIn(0f, 1f),
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
        }
    }
}
