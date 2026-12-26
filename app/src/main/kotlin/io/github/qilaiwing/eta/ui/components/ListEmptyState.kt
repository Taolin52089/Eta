package io.github.qilaiwing.eta.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.qilaiwing.eta.ui.coui.EtaIcon
import io.github.qilaiwing.eta.ui.coui.EtaIconSizes
import io.github.qilaiwing.eta.ui.coui.EtaText
import io.github.qilaiwing.eta.ui.coui.EtaTheme
import io.github.qilaiwing.eta.ui.coui.etaBackground

/**
 * 列表空态：无说明时仅显示标题，有副标题时为次要说明；只有一个动作按钮时保持视觉收敛。
 * 避免一个操作把内容区挤成整页留白或让按钮看起来像主要任务。
 */
@Composable
internal fun ListEmptyState(
    title: String,
    modifier: Modifier = Modifier,
    summary: String? = null,
    imageVector: ImageVector? = null,
    action: (@Composable () -> Unit)? = null,
) {
    val colors = EtaTheme.colors
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 40.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (imageVector != null) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .etaBackground(colors.surfaceContainerHigh, 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                EtaIcon(
                    imageVector = imageVector,
                    contentDescription = null,
                    modifier = Modifier.size(EtaIconSizes.Standard),
                    tint = colors.onSurfaceVariantSummary,
                )
            }
            Spacer(Modifier.height(6.dp))
        }
        EtaText(
            text = title,
            style = if (summary != null) EtaTheme.textStyles.body1 else EtaTheme.textStyles.body2,
            fontWeight = if (summary != null) FontWeight.Medium else null,
            color = if (summary != null) colors.onSurface else colors.onSurfaceVariantSummary,
            textAlign = TextAlign.Center,
        )
        summary?.let {
            EtaText(
                text = it,
                style = EtaTheme.textStyles.body2,
                color = colors.onSurfaceVariantSummary,
                textAlign = TextAlign.Center,
            )
        }
        action?.let {
            Spacer(Modifier.height(10.dp))
            it()
        }
    }
}
