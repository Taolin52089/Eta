package io.github.qilaiwing.eta.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.qilaiwing.eta.ui.coui.EtaTheme

/**
 * 可单选的胶囊标签，用于快捷路径、筛选项与多选/单选。
 * 采用 COUI 主题色：未选中为低透明度内容色底，选中为实心强调色 + onAccent 文字，
 * 自动跟随浅/深色、Monet 与纯黑配置。
 */
@Composable
internal fun ChoiceChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = EtaTheme.colors
    val isDark = EtaTheme.isDark
    val container by animateColorAsState(
        targetValue = when {
            selected && !enabled -> colors.disabledPrimary
            selected -> colors.primary
            else -> colors.onSurface.copy(alpha = if (isDark) 0.12f else 0.08f)
        },
        animationSpec = tween(durationMillis = 160),
        label = "choice_chip_container",
    )
    val content by animateColorAsState(
        targetValue = when {
            !enabled && selected -> colors.disabledOnPrimary
            !enabled -> colors.disabledOnSurface
            selected -> colors.onPrimary
            else -> colors.onSurfaceSecondary
        },
        animationSpec = tween(durationMillis = 160),
        label = "choice_chip_content",
    )
    BasicText(
        text = text,
        style = EtaTheme.textStyles.footnote1.copy(
            color = content,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
        ),
        maxLines = 1,
        modifier = modifier
            .semantics { this.selected = selected }
            .clip(RoundedCornerShape(16.dp))
            .background(container)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
    )
}
