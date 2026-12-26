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

/** 上下文用量圆环的进度与低/高水位配色，供胶囊 trailing 槽位与独立按钮共用。 */
internal data class ContextUsageRingPalette(
    val progress: Float?,
    val progressColor: Color,
    val trackColor: Color,
)

/** 上下文用量弹层/无障碍描述文案，供胶囊 trailing 槽位与独立按钮共用。 */
internal data class ContextUsageText(
    val summary: String,
    val detail: String,
    val description: String,
)

@Composable
internal fun rememberContextUsageRingPalette(usage: AgentContextUsageUi): ContextUsageRingPalette {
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
    return ContextUsageRingPalette(progress = progress, progressColor = progressColor, trackColor = trackColor)
}

@Composable
internal fun rememberContextUsageText(usage: AgentContextUsageUi): ContextUsageText {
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
    return ContextUsageText(summary = summary, detail = detail, description = usageDescription)
}

/**
 * 胶囊 trailing 槽位内的纯视觉圆环：自身不声明语义也不消费点击，
 * 点击、禁用与无障碍节点由承载它的 COUI/fallback 操作位统一提供，避免重复节点。
 */
@Composable
internal fun ContextUsageRingIndicator(
    usage: AgentContextUsageUi,
    modifier: Modifier = Modifier,
) {
    val palette = rememberContextUsageRingPalette(usage)
    ContextUsageRing(
        progress = palette.progress,
        color = palette.progressColor,
        trackColor = palette.trackColor,
        modifier = modifier,
    )
}

/**
 * 可复用的上下文用量入口：约 38dp 触控环 + 统计/压缩弹层。
 * 输入胶囊内由 COUI trailing 操作位承载点击与无障碍语义，圆环视觉使用 [ContextUsageRingIndicator]。
 */
@Composable
internal fun AgentContextUsageButton(
    usage: AgentContextUsageUi,
    onCompact: () -> Unit = {},
    canCompact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val palette = rememberContextUsageRingPalette(usage)
    val text = rememberContextUsageText(usage)
    var showPopover by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        EtaIconButton(
            onClick = { showPopover = !showPopover },
            minWidth = 38.dp,
            minHeight = 38.dp,
        ) {
            ContextUsageRing(
                progress = palette.progress,
                color = palette.progressColor,
                trackColor = palette.trackColor,
                modifier = Modifier
                    .size(18.dp)
                    .semantics { contentDescription = text.description },
            )
        }
        ContextUsageStatsPopoverPopup(
            usage = usage,
            summaryText = text.summary,
            detailText = text.detail,
            canCompact = canCompact,
            onCompact = onCompact,
            onDismissRequest = { showPopover = false },
            show = showPopover,
        )
    }
}

/** COUI 视觉的上下文占用圆环：按占用比例绘制前景弧，无历史用量时仅显示中性轨道环。 */
@Composable
internal fun ContextUsageRing(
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
