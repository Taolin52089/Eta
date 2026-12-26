package io.github.qilaiwing.eta.ui.components.chat

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.ui.components.StatusError
import io.github.qilaiwing.eta.ui.components.StatusWarning
import io.github.qilaiwing.eta.ui.coui.EtaIconButton
import io.github.qilaiwing.eta.ui.coui.EtaTheme
import io.github.qilaiwing.eta.ui.model.AgentContextUsageUi
import io.github.qilaiwing.eta.ui.model.formatContextUsage

@Composable
internal fun AgentContextUsageButton(
    usage: AgentContextUsageUi,
    inputContainerTopPx: Float = 0f,
    onCompact: () -> Unit = {},
    canCompact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    @Suppress("UNUSED_VARIABLE")
    val unusedInputTop = inputContainerTopPx
    val progress = usage.progress
    val isDark = EtaTheme.colors.surface.luminance() < 0.5f
    val ink = EtaTheme.colors.onSurface.copy(alpha = 1f)
    // 常态低占用采用中性细环，避免小比例蓝色缺口在输入栏里看起来像卡住的加载圈；高水位再亮起预警色。
    val progressColor = when {
        progress == null -> ink.copy(alpha = if (isDark) 0.36f else 0.32f)
        progress >= 0.92f -> StatusError
        progress >= 0.75f -> StatusWarning
        else -> ink.copy(alpha = if (isDark) 0.48f else 0.42f)
    }
    val trackColor = ink.copy(alpha = if (isDark) 0.12f else 0.08f)
    val locale = LocalConfiguration.current.locales[0]
    val summary = formatContextUsage(
        usage = usage,
        noUsageText = stringResource(R.string.context_no_previous_usage),
        noLimitText = stringResource(R.string.context_no_model_limit),
        locale = locale,
    )
    val detail = when {
        usage.contextWindow == null -> summary
        usage.contextTokens == null -> stringResource(R.string.context_usage_after_response)
        else -> stringResource(R.string.context_usage_previous_response, summary)
    }
    val usageDescription = stringResource(
        R.string.context_usage_description,
        summary.replace('\n', ' '),
    )
    var showPopover by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        EtaIconButton(
            onClick = { showPopover = !showPopover },
            minWidth = 34.dp,
            minHeight = 34.dp,
        ) {
            ContextUsageRing(
                progress = progress,
                color = progressColor,
                trackColor = trackColor,
                modifier = Modifier
                    .size(16.dp)
                    .semantics { contentDescription = usageDescription },
            )
        }
        ContextUsageStatsPopoverPopup(
            usage = usage,
            summaryText = summary,
            detailText = detail,
            canCompact = canCompact,
            onCompact = onCompact,
            onDismissRequest = { showPopover = false },
            show = showPopover,
        )
    }
}

/** COUI 视觉的上下文占用圆环：按占用比例绘制前景弧，无历史用量时仅显示中性轨道环。 */
@Composable
private fun ContextUsageRing(
    progress: Float?,
    color: Color,
    trackColor: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val strokeWidth = size.minDimension * 0.14f
        val inset = strokeWidth / 2f
        val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
        val topLeft = Offset(inset, inset)
        val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Round)
        drawArc(
            color = trackColor,
            startAngle = 0f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = stroke,
        )
        if (progress != null) {
            val fraction = progress.coerceIn(0f, 1f)
            if (fraction > 0f) {
                drawArc(
                    color = color,
                    startAngle = -90f,
                    sweepAngle = 360f * fraction,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = stroke,
                )
            }
        }
    }
}
