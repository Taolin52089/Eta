package io.github.qilaiwing.eta.ui.components.chat

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.ui.components.StatusError
import kotlin.math.abs
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Immutable
internal data class DimensionDeckItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val topBadge: String? = null,
    val isSensitiveBadge: Boolean = false,
    val progressLabel: String? = null,
)

/**
 * 「异次元」统一纵版封面牌堆组件（JM & Pixiv 共用）：
 * - 单条且无后续分页时退化为简洁单卡（无堆叠阴影、无分页条）；
 * - 多条始终为居中纵版牌堆（3 种非对称背景卡姿态 + 水平滑切）；
 * - 水平滑动使用 `awaitHorizontalTouchSlopOrCancellation`，绝不抢占聊天流纵向滚动；
 * - 多页批次通过底部 `DeckBatchControls` 完成翻页。
 */
@Composable
internal fun DimensionDeckCard(
    messageId: String,
    items: List<DimensionDeckItem>,
    batchIndex: Int,
    hasMore: Boolean,
    totalCount: Int,
    assistantOverlay: Boolean,
    module: DimensionCardModule,
    batchLoading: Boolean = false,
    batchError: String? = null,
    loadingItemId: String? = null,
    emptyText: String,
    onItemClick: (DimensionDeckItem) -> Unit,
    onPrevBatch: () -> Unit = {},
    onNextBatch: () -> Unit = {},
    onRetryBatch: () -> Unit = {},
    onPreloadItems: ((List<DimensionDeckItem>) -> Unit)? = null,
    coverContent: @Composable (item: DimensionDeckItem, modifier: Modifier) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) {
        if (batchLoading) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = modifier.padding(vertical = 10.dp),
            ) {
                CircularProgressIndicator(size = 16.dp)
                Text(
                    text = stringResource(R.string.dimension_deck_loading),
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        } else {
            Text(
                text = emptyText,
                fontSize = 13.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = modifier.padding(vertical = 8.dp),
            )
        }
        return
    }

    val moduleEpoch = when (module) {
        DimensionCardModule.MANGA -> DimensionCardStateStore.mangaEpoch.collectAsStateWithLifecycle().value
        DimensionCardModule.PIXIV -> DimensionCardStateStore.pixivEpoch.collectAsStateWithLifecycle().value
    }
    val deckUiStateFlow = remember(messageId, batchIndex, items.size, module, moduleEpoch) {
        DimensionCardStateStore.observeDeckUiState(
            deckKey = messageId,
            batchIndex = batchIndex,
            itemCount = items.size,
            module = module,
        )
    }
    val deckUiState by deckUiStateFlow.collectAsStateWithLifecycle()
    val safeIndex = deckUiState.currentIndex.coerceIn(0, items.lastIndex)

    val itemIds = remember(items) { items.map { it.id } }
    val latestOnPreloadItems by rememberUpdatedState(onPreloadItems)
    val latestItems by rememberUpdatedState(items)
    LaunchedEffect(messageId, batchIndex, safeIndex, itemIds, moduleEpoch) {
        val preload = latestOnPreloadItems ?: return@LaunchedEffect
        val currentItems = latestItems
        if (currentItems.isEmpty()) return@LaunchedEffect
        val top = currentItems[safeIndex.coerceIn(0, currentItems.lastIndex)]
        val next = if (currentItems.size > 1) currentItems[(safeIndex + 1) % currentItems.size] else null
        preload(listOfNotNull(top, next).distinctBy { it.id })
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxWidth(),
    ) {
        val stackWidth = if (assistantOverlay) {
            val safeAvail = (maxWidth - 36.dp).coerceAtLeast(144.dp)
            safeAvail.coerceAtMost(208.dp)
        } else {
            val safeAvail = (maxWidth - 48.dp).coerceAtLeast(160.dp)
            safeAvail.coerceAtMost(256.dp)
        }
        val stackHeight = stackWidth * 1.35f

        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            // 单条且无翻页时直接呈现干净单卡；多条时始终呈现纵版叠牌
            if (items.size == 1) {
                val single = items.first()
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                ) {
                    DeckPortraitCard(
                        item = single,
                        width = stackWidth,
                        height = stackHeight,
                        cornerRadius = 16.dp,
                        isItemLoading = loadingItemId == single.id,
                        onClick = { onItemClick(single) },
                        coverContent = coverContent,
                    )
                }

                if (hasMore || batchIndex > 1) {
                    DeckBatchControls(
                        batchIndex = batchIndex,
                        hasMore = hasMore,
                        totalCount = totalCount,
                        batchLoading = batchLoading,
                        batchError = batchError,
                        onPrevBatch = onPrevBatch,
                        onNextBatch = onNextBatch,
                        onRetryBatch = onRetryBatch,
                    )
                }
            } else {
                CollapsedStackSection(
                    deckKey = messageId,
                    items = items,
                    currentIndex = safeIndex,
                    stackWidth = stackWidth,
                    stackHeight = stackHeight,
                    assistantOverlay = assistantOverlay,
                    batchIndex = batchIndex,
                    hasMore = hasMore,
                    totalCount = totalCount,
                    batchLoading = batchLoading,
                    batchError = batchError,
                    loadingItemId = loadingItemId,
                    onSelectIndex = { idx ->
                        DimensionCardStateStore.updateDeckIndex(
                            deckKey = messageId,
                            index = idx.coerceIn(0, items.lastIndex),
                            batchIndex = batchIndex,
                            module = module,
                        )
                    },
                    onItemClick = onItemClick,
                    onPrevBatch = onPrevBatch,
                    onNextBatch = onNextBatch,
                    onRetryBatch = onRetryBatch,
                    coverContent = coverContent,
                )
            }
        }
    }
}

@Composable
private fun CollapsedStackSection(
    deckKey: String,
    items: List<DimensionDeckItem>,
    currentIndex: Int,
    stackWidth: Dp,
    stackHeight: Dp,
    assistantOverlay: Boolean,
    batchIndex: Int,
    hasMore: Boolean,
    totalCount: Int,
    batchLoading: Boolean,
    batchError: String?,
    loadingItemId: String?,
    onSelectIndex: (Int) -> Unit,
    onItemClick: (DimensionDeckItem) -> Unit,
    onPrevBatch: () -> Unit,
    onNextBatch: () -> Unit,
    onRetryBatch: () -> Unit,
    coverContent: @Composable (item: DimensionDeckItem, modifier: Modifier) -> Unit,
) {
    val safeCurrentIndex = currentIndex.coerceIn(0, items.lastIndex)
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    var activeDrag by remember(deckKey) { mutableStateOf(false) }
    var rawDragOffset by remember(deckKey) { mutableFloatStateOf(0f) }
    val dragOffset by animateFloatAsState(
        targetValue = if (activeDrag) rawDragOffset else 0f,
        animationSpec = if (activeDrag) snap() else tween(220, easing = FastOutSlowInEasing),
        label = "deck_front_drag",
    )
    val swipeThresholdPx = with(density) { 46.dp.toPx() }
    val stackWidthPx = with(density) { stackWidth.toPx() }.coerceAtLeast(1f)

    val latestCurrentIndex by rememberUpdatedState(safeCurrentIndex)
    val latestLastIndex by rememberUpdatedState(items.lastIndex)
    val latestOnSelectIndex by rememberUpdatedState(onSelectIndex)
    val latestSwipeThresholdPx by rememberUpdatedState(swipeThresholdPx)
    val latestStackWidthPx by rememberUpdatedState(stackWidthPx)

    // 3 种非对称背景牌姿态（随 safeCurrentIndex % 3 呼吸变换，锚点偏下产生真实扇形手感；窄浮窗下收紧横向偏置防止贴边碰撞）
    val txScale = if (assistantOverlay) 0.78f else 1f
    val pose = safeCurrentIndex % 3
    val back1TargetRot = when (pose) {
        0 -> 6.5f
        1 -> -6.0f
        else -> 4.5f
    }
    val back1TargetTx = with(density) {
        when (pose) {
            0 -> (15.dp * txScale).toPx()
            1 -> (-15.dp * txScale).toPx()
            else -> (12.dp * txScale).toPx()
        }
    }
    val back1TargetTy = with(density) {
        when (pose) {
            0 -> 4.dp.toPx()
            1 -> 4.dp.toPx()
            else -> 6.dp.toPx()
        }
    }

    val back2TargetRot = when (pose) {
        0 -> -5.5f
        1 -> 7.0f
        else -> -7.5f
    }
    val back2TargetTx = with(density) {
        when (pose) {
            0 -> (-14.dp * txScale).toPx()
            1 -> (14.dp * txScale).toPx()
            else -> (-17.dp * txScale).toPx()
        }
    }
    val back2TargetTy = with(density) {
        when (pose) {
            0 -> 8.dp.toPx()
            1 -> 8.dp.toPx()
            else -> 5.dp.toPx()
        }
    }

    val animSpec = tween<Float>(durationMillis = 240, easing = FastOutSlowInEasing)
    val back1Rot by animateFloatAsState(back1TargetRot, animSpec, label = "deck_b1_rot")
    val back1Tx by animateFloatAsState(back1TargetTx, animSpec, label = "deck_b1_tx")
    val back1Ty by animateFloatAsState(back1TargetTy, animSpec, label = "deck_b1_ty")
    val back2Rot by animateFloatAsState(back2TargetRot, animSpec, label = "deck_b2_rot")
    val back2Tx by animateFloatAsState(back2TargetTx, animSpec, label = "deck_b2_tx")
    val back2Ty by animateFloatAsState(back2TargetTy, animSpec, label = "deck_b2_ty")

    val frontItem = items[safeCurrentIndex]
    val back1Item = items[(safeCurrentIndex + 1) % items.size]
    val back2Item = if (items.size >= 3) items[(safeCurrentIndex + 2) % items.size] else null

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        // 外层不设 clipToBounds()，让旋转倾斜的背景卡完整呼吸露边
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.Center)
                    .pointerInput(deckKey) {
                        awaitEachGesture {
                            try {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                var started = false
                                val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, overSlop ->
                                    change.consume()
                                    started = true
                                    activeDrag = true
                                    val widthPx = latestStackWidthPx
                                    rawDragOffset = (overSlop * 0.6f).coerceIn(-widthPx * 0.7f, widthPx * 0.7f)
                                }
                                if (drag != null && started) {
                                    horizontalDrag(drag.id) { change ->
                                        val dx = change.positionChange().x
                                        change.consume()
                                        val curIdx = latestCurrentIndex
                                        val lastIdx = latestLastIndex
                                        val widthPx = latestStackWidthPx
                                        val atBoundary = (rawDragOffset + dx > 0f && curIdx == 0) ||
                                            (rawDragOffset + dx < 0f && curIdx == lastIdx)
                                        val dampened = if (atBoundary) dx * 0.3f else dx
                                        rawDragOffset = (rawDragOffset + dampened).coerceIn(-widthPx * 0.7f, widthPx * 0.7f)
                                    }
                                    val curIdx = latestCurrentIndex
                                    val lastIdx = latestLastIndex
                                    val thresholdPx = latestSwipeThresholdPx
                                    when {
                                        rawDragOffset <= -thresholdPx && curIdx < lastIdx -> {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            latestOnSelectIndex(curIdx + 1)
                                        }
                                        rawDragOffset >= thresholdPx && curIdx > 0 -> {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            latestOnSelectIndex(curIdx - 1)
                                        }
                                    }
                                }
                            } finally {
                                activeDrag = false
                                rawDragOffset = 0f
                            }
                        }
                    },
            ) {
                if (back2Item != null) {
                    DeckBackgroundLayer(
                        item = back2Item,
                        width = stackWidth,
                        height = stackHeight,
                        modifier = Modifier
                            .zIndex(1f)
                            .graphicsLayer {
                                translationX = back2Tx
                                translationY = back2Ty
                                rotationZ = back2Rot
                                scaleX = 0.89f
                                scaleY = 0.89f
                                transformOrigin = TransformOrigin(0.5f, 0.72f)
                            },
                        coverContent = coverContent,
                    )
                }

                DeckBackgroundLayer(
                    item = back1Item,
                    width = stackWidth,
                    height = stackHeight,
                    modifier = Modifier
                        .zIndex(2f)
                        .graphicsLayer {
                            translationX = back1Tx
                            translationY = back1Ty
                            rotationZ = back1Rot
                            scaleX = 0.94f
                            scaleY = 0.94f
                            transformOrigin = TransformOrigin(0.5f, 0.72f)
                        },
                    coverContent = coverContent,
                )

                DeckPortraitCard(
                    item = frontItem,
                    width = stackWidth,
                    height = stackHeight,
                    cornerRadius = 16.dp,
                    isItemLoading = loadingItemId == frontItem.id,
                    onClick = { onItemClick(frontItem) },
                    coverContent = coverContent,
                    modifier = Modifier
                        .zIndex(3f)
                        .graphicsLayer {
                            translationX = dragOffset
                            rotationZ = (dragOffset / stackWidthPx) * 7f
                            alpha = (1f - (abs(dragOffset) / (stackWidthPx * 1.8f))).coerceIn(0.65f, 1f)
                            transformOrigin = TransformOrigin(0.5f, 0.72f)
                        },
                )
            }
        }

        if (hasMore || batchIndex > 1) {
            DeckBatchControls(
                batchIndex = batchIndex,
                hasMore = hasMore,
                totalCount = totalCount,
                batchLoading = batchLoading,
                batchError = batchError,
                onPrevBatch = onPrevBatch,
                onNextBatch = onNextBatch,
                onRetryBatch = onRetryBatch,
            )
        }
    }
}


@Composable
private fun DeckBackgroundLayer(
    item: DimensionDeckItem,
    width: Dp,
    height: Dp,
    modifier: Modifier = Modifier,
    coverContent: @Composable (item: DimensionDeckItem, modifier: Modifier) -> Unit,
) {
    val borderColor = MiuixTheme.colorScheme.outline.copy(alpha = 0.22f)
    Box(
        modifier = modifier
            .size(width = width, height = height)
            .clip(RoundedCornerShape(16.dp))
            .background(MiuixTheme.colorScheme.surfaceContainerHighest)
            .border(0.75.dp, borderColor, RoundedCornerShape(16.dp)),
    ) {
        coverContent(item, Modifier.fillMaxSize())
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.16f)),
        )
    }
}

@Composable
private fun DeckPortraitCard(
    item: DimensionDeckItem,
    width: Dp,
    height: Dp,
    cornerRadius: Dp,
    isItemLoading: Boolean,
    onClick: () -> Unit,
    coverContent: @Composable (item: DimensionDeckItem, modifier: Modifier) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(cornerRadius)
    val borderColor = MiuixTheme.colorScheme.outline.copy(alpha = 0.26f)

    Box(
        modifier = modifier
            .size(width = width, height = height)
            .clip(shape)
            .background(MiuixTheme.colorScheme.surfaceContainerHighest)
            .border(0.75.dp, borderColor, shape)
            .clickable(enabled = !isItemLoading, onClick = onClick),
    ) {
        coverContent(item, Modifier.fillMaxSize())

        // 顶部极简角标（仅当有 R-18 / 多页 / 加载状态时显示）
        if (!item.topBadge.isNullOrBlank() || isItemLoading) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(7.dp),
            ) {
                if (!item.topBadge.isNullOrBlank()) {
                    Text(
                        text = item.topBadge,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                if (item.isSensitiveBadge) {
                                    StatusError.copy(alpha = 0.90f)
                                } else {
                                    Color.Black.copy(alpha = 0.62f)
                                },
                            )
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
                if (isItemLoading) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.60f)),
                    ) {
                        CircularProgressIndicator(size = 12.dp)
                    }
                }
            }
        }

        // 底部轻量渐变遮罩 + 标题/副标题
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(74.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f)),
                    ),
                ),
        )

        Column(
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 9.dp),
        ) {
            Text(
                text = item.title,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 15.sp,
            )
            if (item.subtitle.isNotBlank() || !item.progressLabel.isNullOrBlank()) {
                val bottomLine = buildString {
                    if (item.subtitle.isNotBlank()) append(item.subtitle)
                    if (!item.progressLabel.isNullOrBlank()) {
                        if (isNotEmpty()) append(" · ")
                        append(item.progressLabel)
                    }
                }
                Text(
                    text = bottomLine,
                    fontSize = 10.sp,
                    color = Color.White.copy(alpha = 0.84f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}



@Composable
private fun DeckBatchControls(
    batchIndex: Int,
    hasMore: Boolean,
    totalCount: Int,
    batchLoading: Boolean,
    batchError: String?,
    onPrevBatch: () -> Unit,
    onNextBatch: () -> Unit,
    onRetryBatch: () -> Unit,
) {
    val accent = MiuixTheme.colorScheme.primary
    val summaryColor = MiuixTheme.colorScheme.onSurfaceVariantSummary
    val outline = MiuixTheme.colorScheme.outline.copy(alpha = 0.20f)
    val prevEnabled = batchIndex > 1 && !batchLoading
    val nextEnabled = hasMore && !batchLoading

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (prevEnabled) accent.copy(alpha = 0.12f) else outline.copy(alpha = 0.25f))
                    .clickable(enabled = prevEnabled, onClick = onPrevBatch)
                    .padding(horizontal = 11.dp, vertical = 6.dp),
            ) {
                Text(
                    text = stringResource(R.string.dimension_deck_prev_batch),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (prevEnabled) accent else summaryColor.copy(alpha = 0.45f),
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                if (batchLoading) {
                    CircularProgressIndicator(size = 13.dp)
                    Text(
                        text = stringResource(R.string.dimension_deck_loading),
                        fontSize = 11.sp,
                        color = summaryColor,
                    )
                } else {
                    val label = if (totalCount > 0) {
                        stringResource(R.string.dimension_deck_batch_total, batchIndex, totalCount)
                    } else {
                        stringResource(R.string.dimension_deck_batch_label, batchIndex)
                    }
                    Text(
                        text = label,
                        fontSize = 11.sp,
                        color = summaryColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (nextEnabled) accent.copy(alpha = 0.12f) else outline.copy(alpha = 0.25f))
                    .clickable(enabled = nextEnabled, onClick = onNextBatch)
                    .padding(horizontal = 11.dp, vertical = 6.dp),
            ) {
                Text(
                    text = stringResource(R.string.dimension_deck_next_batch),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (nextEnabled) accent else summaryColor.copy(alpha = 0.45f),
                )
            }
        }

        if (!batchError.isNullOrBlank()) {
            DeckBatchErrorRow(
                message = batchError,
                onRetry = onRetryBatch,
            )
        }
    }
}


@Composable
private fun DeckBatchErrorRow(
    message: String,
    onRetry: () -> Unit,
) {
    val accent = MiuixTheme.colorScheme.primary
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(StatusError.copy(alpha = 0.12f))
            .padding(horizontal = 10.dp, vertical = 7.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.ErrorOutline,
            contentDescription = null,
            tint = StatusError,
            modifier = Modifier.size(15.dp),
        )
        Text(
            text = message,
            fontSize = 11.sp,
            color = StatusError,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = stringResource(R.string.dimension_deck_retry),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = accent,
            modifier = Modifier.clickable(onClick = onRetry),
        )
    }
}
