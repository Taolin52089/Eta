package io.github.qilaiwing.eta.ui.components

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.chip.ChipTab
import com.itos.coui.chip.ChipTabRow
import com.itos.coui.chip.CouiChipTabItem
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.theme.CouiTheme
import io.github.qilaiwing.eta.ui.coui.EtaTheme
import io.github.qilaiwing.eta.ui.coui.LocalEtaInBottomSheet
import io.github.qilaiwing.eta.ui.coui.LocalEtaOverlaySurfaceColor
import io.github.qilaiwing.eta.ui.coui.etaFloatingRendererAvailable
import io.github.qilaiwing.eta.ui.coui.isRobolectricRuntime
import io.github.qilaiwing.eta.ui.coui.rememberEtaSafeBackdrop

/**
 * 可单选胶囊标签，用于快捷路径、筛选项与多选/单选。
 *
 * 真机 API 34+（非 Robolectric 且浮动渲染器可用）走 COUI `ChipTab`（原生玻璃材质、选中/未选中动效）；
 * Robolectric 或渲染器不可用时降级为同配色 COUI 风格静态胶囊（保留原 API、Role.Button 与 selected 语义）。
 * 注：本地 COUI 17.0.2 仅提供 `ChipTab`/`ChipTabRow`，不含 `com.itos.coui.chip.Chip`，因此单选标签复用 `ChipTab`。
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
    val backdrop = rememberCouiBackdrop()
    val safeBackdrop = rememberEtaSafeBackdrop(backdrop)
    val useCoui = safeBackdrop != null && Build.VERSION.SDK_INT >= 34 && !isRobolectricRuntime()
    if (useCoui && safeBackdrop != null) {
        val sourceColor = LocalEtaOverlaySurfaceColor.current
            ?: CouiTheme.colorSchemeFor(isDark).background
        Box(modifier) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clip(CouiCapsuleShape)
                    .couiBackdrop(backdrop)
                    .background(sourceColor),
            )
            ChipTab(
                selected = selected,
                onClick = { if (enabled) onClick() },
                label = text,
                backdrop = safeBackdrop,
                dark = isDark,
                enabled = enabled,
                contentColor = if (enabled) colors.onSurfaceSecondary else colors.disabledOnSurface,
                selectedColor = if (enabled) colors.primary else colors.disabledPrimary,
                selectedContentColor = if (enabled) colors.onPrimary else colors.disabledOnPrimary,
            )
        }
        return
    }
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
    val interactionModifier = if (enabled) {
        Modifier.clickable(enabled = true, role = Role.Button, onClick = onClick)
    } else {
        Modifier.semantics {
            role = Role.Button
            this.selected = selected
            disabled()
            onClick { false }
        }
    }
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
            .then(interactionModifier)
            .padding(horizontal = 14.dp, vertical = 7.dp),
    )
}

/** 横向单选分类项（COUI `ChipTabRow` 的稳定输入模型）。 */
internal data class EtaChipTabItem(
    val key: Any,
    val label: String,
    val enabled: Boolean = true,
)

/**
 * 横向可滚动单选分类/筛选标签行：
 * - 真机 API 34+ 使用 COUI `ChipTabRow`（自带左右 16dp、上下 8dp 内边距与滚动/选中动效）；
 * - Robolectric 或渲染器不可用时降级为 `LazyRow` + [ChoiceChip]，保留点击与 selected 语义。
 *
 * 空列表直接不渲染；越界 `selectedKey` 会被归一到首项，避免 COUI `require` 崩溃。
 */
@Composable
internal fun EtaChipTabRow(
    items: List<EtaChipTabItem>,
    selectedKey: Any?,
    onSelectedKeyChange: (Any) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    if (items.isEmpty()) return
    val safeSelectedKey = items.firstOrNull { it.key == selectedKey }?.key ?: items.first().key
    val colors = EtaTheme.colors
    val isDark = EtaTheme.isDark
    val backdrop = rememberCouiBackdrop()
    val safeBackdrop = rememberEtaSafeBackdrop(backdrop)
    val useCoui = safeBackdrop != null && Build.VERSION.SDK_INT >= 34 && !isRobolectricRuntime()
    if (useCoui && safeBackdrop != null) {
        val inBottomSheet = LocalEtaInBottomSheet.current
        val sourceColor = LocalEtaOverlaySurfaceColor.current
            ?: CouiTheme.colorSchemeFor(isDark).background
        val couiItems = remember(items) {
            items.map { item -> CouiChipTabItem(key = item.key, label = item.label, enabled = item.enabled) }
        }
        val onSelected: (Any) -> Unit = { key ->
            if (enabled) {
                val item = items.firstOrNull { it.key == key }
                if (item?.enabled != false) onSelectedKeyChange(key)
            }
        }
        if (inBottomSheet) {
            // BottomSheet 已通过 LocalCouiBackdrop 提供容器背景源，直接消费避免自采样。
            ChipTabRow(
                modifier = modifier.fillMaxWidth(),
                items = couiItems,
                selectedKey = safeSelectedKey,
                onSelectedKeyChange = onSelected,
                dark = isDark,
                enabled = enabled,
                contentColor = colors.onSurfaceSecondary,
                selectedColor = colors.primary,
                selectedContentColor = colors.onPrimary,
            )
        } else {
            Box(modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .couiBackdrop(backdrop)
                        .background(sourceColor),
                )
                ChipTabRow(
                    modifier = Modifier.fillMaxWidth(),
                    items = couiItems,
                    selectedKey = safeSelectedKey,
                    onSelectedKeyChange = onSelected,
                    backdrop = safeBackdrop,
                    dark = isDark,
                    enabled = enabled,
                    contentColor = colors.onSurfaceSecondary,
                    selectedColor = colors.primary,
                    selectedContentColor = colors.onPrimary,
                )
            }
        }
        return
    }
    LazyRow(
        modifier = modifier.fillMaxWidth().height(48.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(items, key = { it.key }) { item ->
            ChoiceChip(
                text = item.label,
                selected = item.key == safeSelectedKey,
                enabled = enabled && item.enabled,
                onClick = { onSelectedKeyChange(item.key) },
            )
        }
    }
}
