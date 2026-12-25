package io.github.qilaiwing.eta.ui.components.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.NavigateBefore
import androidx.compose.material.icons.automirrored.rounded.NavigateNext
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.qilaiwing.eta.R
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal const val DECK_DEFAULT_PAGE_SIZE = 18

/**
 * 计算牌堆总页数：基于总数与每页大小向上取整，且不少于当前页；
 * 有下一页时至少保留下一页，避免估算总数让“N / N 页”与可用下一页矛盾。
 * 总数为 0（未知）时返回 null，由 UI 退化为“N 页”。
 */
internal fun calculateDeckTotalPages(
    batchIndex: Int,
    batchSize: Int,
    totalCount: Int,
    hasMore: Boolean,
): Int? {
    if (totalCount <= 0) return null
    val safeBatchIndex = batchIndex.coerceAtLeast(1)
    val safeBatchSize = if (batchSize > 0) batchSize else DECK_DEFAULT_PAGE_SIZE
    val pagesFromTotal = (totalCount + safeBatchSize - 1) / safeBatchSize
    val pagesForBoundary = safeBatchIndex + if (hasMore) 1 else 0
    return maxOf(pagesFromTotal, pagesForBoundary, 1)
}

/** 按下时仅叠加一层很轻的圆形高亮底；静止与禁用态保持完全透明。 */
internal fun deckPageArrowHighlightAlpha(enabled: Boolean, pressed: Boolean): Float =
    if (enabled && pressed) 0.10f else 0f

/**
 * 牌堆共用的紧凑底部翻页条：中间“N / M 页”，左右圆润箭头图标按钮
 * （Material AutoMirrored Rounded NavigateBefore / NavigateNext）。
 * 图标 18dp、按钮热区 32dp、整行最小高度 32dp；静止无实心圆底，按下才短暂高亮。
 * 首/末页及加载中由调用方通过 enabled 禁用。
 */
@Composable
internal fun DeckPageControls(
    currentPage: Int,
    totalPages: Int?,
    prevEnabled: Boolean,
    nextEnabled: Boolean,
    onPrevPage: () -> Unit,
    onNextPage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val summaryColor = MiuixTheme.colorScheme.onSurfaceVariantSummary
    val safeCurrentPage = currentPage.coerceAtLeast(1)
    val pageLabel = if (totalPages != null) {
        stringResource(
            R.string.dimension_deck_page_of_total,
            safeCurrentPage,
            totalPages.coerceAtLeast(safeCurrentPage),
        )
    } else {
        stringResource(R.string.dimension_deck_page_only, safeCurrentPage)
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 32.dp),
    ) {
        DeckPageArrowButton(
            icon = Icons.AutoMirrored.Rounded.NavigateBefore,
            contentDescription = stringResource(R.string.dimension_deck_prev_page),
            enabled = prevEnabled,
            onClick = onPrevPage,
        )
        Text(
            text = pageLabel,
            style = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = summaryColor,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(min = 44.dp),
        )
        DeckPageArrowButton(
            icon = Icons.AutoMirrored.Rounded.NavigateNext,
            contentDescription = stringResource(R.string.dimension_deck_next_page),
            enabled = nextEnabled,
            onClick = onNextPage,
        )
    }
}

@Composable
private fun DeckPageArrowButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val highlightAlpha = deckPageArrowHighlightAlpha(enabled = enabled, pressed = pressed)
    val containerColor = if (highlightAlpha > 0f) {
        MiuixTheme.colorScheme.primary.copy(alpha = highlightAlpha)
    } else {
        Color.Transparent
    }
    val iconColor = when {
        !enabled -> MiuixTheme.colorScheme.disabledOnSecondaryVariant
        pressed -> MiuixTheme.colorScheme.primary
        else -> MiuixTheme.colorScheme.onSurfaceVariantSummary
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(containerColor)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { if (!enabled) disabled() },
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = iconColor,
            modifier = Modifier.size(18.dp),
        )
    }
}
