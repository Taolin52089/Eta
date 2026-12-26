package io.github.qilaiwing.eta.ui.markdown.rich

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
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
import io.github.qilaiwing.eta.ui.components.ChatImagePreviewer
import io.github.qilaiwing.eta.ui.components.chat.ChatImageLoadState
import io.github.qilaiwing.eta.ui.components.chat.DECK_DEFAULT_PAGE_SIZE
import io.github.qilaiwing.eta.ui.components.chat.DeckPageControls
import io.github.qilaiwing.eta.ui.components.chat.rememberChatImageState
import io.github.qilaiwing.eta.ui.coui.EtaIconSizes
import io.github.qilaiwing.eta.ui.coui.EtaIcons
import io.github.qilaiwing.eta.ui.markdown.MarkdownStyle
import kotlin.math.abs
import io.github.qilaiwing.eta.ui.coui.EtaIcon
import io.github.qilaiwing.eta.ui.coui.EtaText
import io.github.qilaiwing.eta.ui.coui.EtaTheme

/** 牌堆当前索引安全钳制；空列表返回 0。 */
internal fun clampDeckIndex(index: Int, itemCount: Int): Int =
    if (itemCount <= 0) 0 else index.coerceIn(0, itemCount - 1)

/** 背景牌姿态在 3 种非对称摆位间循环。 */
internal fun deckPoseIndex(index: Int): Int {
    val mod = index % 3
    return if (mod < 0) mod + 3 else mod
}

/** 背景牌索引：2 张时仅叠 1 张，3 张及以上叠 2 张，循环取后续项。 */
internal fun deckBackgroundIndices(currentIndex: Int, itemCount: Int): List<Int> {
    if (itemCount <= 1) return emptyList()
    val cur = clampDeckIndex(currentIndex, itemCount)
    val first = (cur + 1) % itemCount
    if (itemCount == 2) return listOf(first)
    val second = (cur + 2) % itemCount
    return listOf(first, second)
}

/** 到达首尾边界时降低拖拽跟手位移，产生橡皮筋阻尼。 */
internal fun dampenedDeckDragDelta(dx: Float, atBoundary: Boolean): Float =
    if (atBoundary) dx * 0.3f else dx

/** 松手时按水平位移与阈值判定是否切换，未过阈值或已到边界返回 null。 */
internal fun resolveDeckSwipeTarget(
    currentIndex: Int,
    itemCount: Int,
    dragOffsetPx: Float,
    thresholdPx: Float,
): Int? {
    if (itemCount <= 1 || thresholdPx <= 0f) return null
    val cur = clampDeckIndex(currentIndex, itemCount)
    return when {
        dragOffsetPx <= -thresholdPx && cur < itemCount - 1 -> cur + 1
        dragOffsetPx >= thresholdPx && cur > 0 -> cur - 1
        else -> null
    }
}

/** 富图集牌堆本地每页最多展示的图片数，与 Manga/Pixiv 共用同一分页大小。 */
internal const val IMAGE_DECK_PAGE_SIZE = DECK_DEFAULT_PAGE_SIZE

/** 本地图集总页数：ceil(图片数 / 每页大小)，至少 1 页。 */
internal fun imageDeckPageCount(
    itemCount: Int,
    pageSize: Int = IMAGE_DECK_PAGE_SIZE,
): Int {
    if (itemCount <= 0) return 1
    val safePageSize = pageSize.coerceAtLeast(1)
    return ((itemCount + safePageSize - 1) / safePageSize).coerceAtLeast(1)
}

/** 取指定页（越界自动钳制）的图片切片，页内最多 pageSize 张。 */
internal fun <T> imageDeckPageItems(
    items: List<T>,
    pageIndex: Int,
    pageSize: Int = IMAGE_DECK_PAGE_SIZE,
): List<T> {
    if (items.isEmpty()) return emptyList()
    val safePageSize = pageSize.coerceAtLeast(1)
    val safePage = pageIndex.coerceIn(0, imageDeckPageCount(items.size, safePageSize) - 1)
    val start = safePage * safePageSize
    val end = minOf(start + safePageSize, items.size)
    return items.subList(start, end)
}

/** 指定页首张图片在完整列表中的全局下标（越界自动钳制）。 */
internal fun imageDeckPageStart(
    pageIndex: Int,
    itemCount: Int,
    pageSize: Int = IMAGE_DECK_PAGE_SIZE,
): Int {
    val safePageSize = pageSize.coerceAtLeast(1)
    val safePage = pageIndex.coerceIn(0, imageDeckPageCount(itemCount, safePageSize) - 1)
    return safePage * safePageSize
}

/**
 * 富格式图集牌堆（eta-gallery 的 Stack / Auto 命中路径）：
 * - 本地图片按每页最多 [IMAGE_DECK_PAGE_SIZE] 张分页；单页/≤18 张时隐藏底部翻页条；
 * - 当前页单条：干净纵版单卡；当前页多条：居中纵版牌堆，下方 1–2 张非对称倾斜背景卡与阴影；
 * - 支持水平滑动（awaitHorizontalTouchSlopOrCancellation，不抢聊天纵向滚动），页内滑动不跨页；
 * - 翻页时回到该页第 1 张；页码与页内牌位使用 rememberSaveable 按牌堆内容本地保存；
 * - 回调与全屏预览使用完整列表的全局下标，避免跨页后预览/共享元素错位。
 */
@Composable
internal fun EtaImageDeckCard(
    spec: ImageGridSpec,
    items: List<ImageGridItemSpec>,
    previewer: ChatImagePreviewer?,
    style: MarkdownStyle,
    modifier: Modifier = Modifier,
    onBoundsChanged: (Int, Rect) -> Unit,
    onCardClick: (Int) -> Unit,
) {
    if (items.isEmpty()) return

    val deckKey = remember(items, spec.title) {
        buildString {
            append(spec.title.orEmpty())
            items.forEach {
                append('\u0001')
                append(it.url)
            }
        }
    }
    val totalPages = imageDeckPageCount(items.size)
    var currentPage by rememberSaveable(deckKey) { mutableStateOf(0) }
    val safePage = currentPage.coerceIn(0, totalPages - 1)
    val pageStart = imageDeckPageStart(safePage, items.size)
    val pageItems = remember(items, safePage) { imageDeckPageItems(items, safePage) }
    var currentIndex by rememberSaveable(deckKey) { mutableStateOf(0) }
    val safeIndex = clampDeckIndex(currentIndex, pageItems.size)
    val isMulti = pageItems.size > 1
    val pageDeckKey = "$deckKey|page=$safePage"
    val selectPage: (Int) -> Unit = { target ->
        val clamped = target.coerceIn(0, totalPages - 1)
        if (clamped != safePage) {
            currentPage = clamped
            currentIndex = 0
        }
    }

    val containerShape = RoundedCornerShape(20.dp)
    val accent = EtaTheme.colors.primary

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(containerShape)
            .background(style.codeBackground, containerShape)
            .border(0.5.dp, style.subtleBorderColor, containerShape)
            .padding(top = 14.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 顶栏：搜索图标 + 标题 + 关键词副标题 + 右侧轻量徽章
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            EtaIcon(
                imageVector = EtaIcons.Search,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(EtaIconSizes.ListAction),
            )
            Column(modifier = Modifier.weight(1f)) {
                EtaText(
                    text = spec.title?.takeIf { it.isNotBlank() }
                        ?: stringResource(R.string.tool_image_search),
                    style = EtaTheme.textStyles.footnote1.copy(
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = style.strongColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!spec.subtitle.isNullOrBlank()) {
                    EtaText(
                        text = spec.subtitle,
                        style = EtaTheme.textStyles.footnote2.copy(fontSize = 12.sp),
                        color = style.secondaryColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            val rightBadge = spec.badge?.takeIf { it.isNotBlank() }
            if (!rightBadge.isNullOrBlank()) {
                EtaText(
                    text = rightBadge,
                    style = EtaTheme.textStyles.footnote2.copy(fontSize = 11.5.sp),
                    color = style.secondaryColor,
                    maxLines = 1,
                )
            }
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        ) {
            val stackWidth = (maxWidth - 64.dp).coerceAtLeast(136.dp).coerceAtMost(236.dp)
            val stackHeight = stackWidth * 1.35f

            if (!isMulti) {
                val single = pageItems.first()
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                ) {
                    DeckFrontCard(
                        item = single,
                        index = pageStart,
                        width = stackWidth,
                        height = stackHeight,
                        cornerRadius = 18.dp,
                        spec = spec,
                        previewer = previewer,
                        style = style,
                        onBoundsChanged = onBoundsChanged,
                        onCardClick = onCardClick,
                    )
                }
            } else {
                CollapsedDeckSection(
                    deckKey = pageDeckKey,
                    items = pageItems,
                    currentIndex = safeIndex,
                    pageStartIndex = pageStart,
                    stackWidth = stackWidth,
                    stackHeight = stackHeight,
                    spec = spec,
                    previewer = previewer,
                    style = style,
                    onSelectIndex = { idx ->
                        currentIndex = clampDeckIndex(idx, pageItems.size)
                    },
                    onBoundsChanged = onBoundsChanged,
                    onCardClick = onCardClick,
                )
            }
        }

        if (totalPages > 1) {
            DeckPageControls(
                currentPage = safePage + 1,
                totalPages = totalPages,
                prevEnabled = safePage > 0,
                nextEnabled = safePage < totalPages - 1,
                onPrevPage = { selectPage(safePage - 1) },
                onNextPage = { selectPage(safePage + 1) },
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
    }
}

@Composable
private fun CollapsedDeckSection(
    deckKey: String,
    items: List<ImageGridItemSpec>,
    currentIndex: Int,
    pageStartIndex: Int,
    stackWidth: Dp,
    stackHeight: Dp,
    spec: ImageGridSpec,
    previewer: ChatImagePreviewer?,
    style: MarkdownStyle,
    onSelectIndex: (Int) -> Unit,
    onBoundsChanged: (Int, Rect) -> Unit,
    onCardClick: (Int) -> Unit,
) {
    val safeIndex = clampDeckIndex(currentIndex, items.size)
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    var activeDrag by remember(deckKey) { mutableStateOf(false) }
    var rawDragOffset by remember(deckKey) { mutableFloatStateOf(0f) }
    val dragOffset by animateFloatAsState(
        targetValue = if (activeDrag) rawDragOffset else 0f,
        animationSpec = if (activeDrag) snap() else tween(220, easing = FastOutSlowInEasing),
        label = "eta_deck_front_drag",
    )
    val swipeThresholdPx = with(density) { 46.dp.toPx() }
    val stackWidthPx = with(density) { stackWidth.toPx() }.coerceAtLeast(1f)

    val latestCurrentIndex by rememberUpdatedState(safeIndex)
    val latestItemCount by rememberUpdatedState(items.size)
    val latestOnSelectIndex by rememberUpdatedState(onSelectIndex)
    val latestSwipeThresholdPx by rememberUpdatedState(swipeThresholdPx)
    val latestStackWidthPx by rememberUpdatedState(stackWidthPx)

    // 3 种非对称背景牌姿态，随当前索引循环呼吸变换；锚点偏下产生真实扇形手感。
    val pose = deckPoseIndex(safeIndex)
    val back1TargetRot = when (pose) {
        0 -> 6.5f
        1 -> -6.0f
        else -> 4.5f
    }
    val back1TargetTx = with(density) {
        when (pose) {
            0 -> 15.dp.toPx()
            1 -> (-15).dp.toPx()
            else -> 12.dp.toPx()
        }
    }
    val back1TargetTy = with(density) {
        when (pose) {
            0, 1 -> 4.dp.toPx()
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
            0 -> (-14).dp.toPx()
            1 -> 14.dp.toPx()
            else -> (-17).dp.toPx()
        }
    }
    val back2TargetTy = with(density) {
        when (pose) {
            0, 1 -> 8.dp.toPx()
            else -> 5.dp.toPx()
        }
    }

    val poseSpec = tween<Float>(durationMillis = 240, easing = FastOutSlowInEasing)
    val back1Rot by animateFloatAsState(back1TargetRot, poseSpec, label = "eta_deck_b1_rot")
    val back1Tx by animateFloatAsState(back1TargetTx, poseSpec, label = "eta_deck_b1_tx")
    val back1Ty by animateFloatAsState(back1TargetTy, poseSpec, label = "eta_deck_b1_ty")
    val back2Rot by animateFloatAsState(back2TargetRot, poseSpec, label = "eta_deck_b2_rot")
    val back2Tx by animateFloatAsState(back2TargetTx, poseSpec, label = "eta_deck_b2_tx")
    val back2Ty by animateFloatAsState(back2TargetTy, poseSpec, label = "eta_deck_b2_ty")

    val frontItem = items[safeIndex]
    val backgroundIndices = deckBackgroundIndices(safeIndex, items.size)
    val back1Item = backgroundIndices.getOrNull(0)?.let { items[it] }
    val back2Item = backgroundIndices.getOrNull(1)?.let { items[it] }
    val cardShape = RoundedCornerShape(18.dp)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        // 外层不裁剪，让旋转倾斜的背景卡完整露边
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
                                        val lastIdx = latestItemCount - 1
                                        val widthPx = latestStackWidthPx
                                        val atBoundary = (rawDragOffset + dx > 0f && curIdx == 0) ||
                                            (rawDragOffset + dx < 0f && curIdx == lastIdx)
                                        val dampened = dampenedDeckDragDelta(dx, atBoundary)
                                        rawDragOffset = (rawDragOffset + dampened)
                                            .coerceIn(-widthPx * 0.7f, widthPx * 0.7f)
                                    }
                                    val target = resolveDeckSwipeTarget(
                                        currentIndex = latestCurrentIndex,
                                        itemCount = latestItemCount,
                                        dragOffsetPx = rawDragOffset,
                                        thresholdPx = latestSwipeThresholdPx,
                                    )
                                    if (target != null) {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        latestOnSelectIndex(target)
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
                        cornerRadius = 18.dp,
                        style = style,
                        modifier = Modifier
                            .zIndex(1f)
                            .graphicsLayer {
                                translationX = back2Tx
                                translationY = back2Ty
                                rotationZ = back2Rot
                                scaleX = 0.89f
                                scaleY = 0.89f
                                transformOrigin = TransformOrigin(0.5f, 0.72f)
                            }
                            .shadow(
                                elevation = 4.dp,
                                shape = cardShape,
                                ambientColor = Color.Black.copy(alpha = 0.12f),
                                spotColor = Color.Black.copy(alpha = 0.16f),
                            ),
                    )
                }

                if (back1Item != null) {
                    DeckBackgroundLayer(
                        item = back1Item,
                        width = stackWidth,
                        height = stackHeight,
                        cornerRadius = 18.dp,
                        style = style,
                        modifier = Modifier
                            .zIndex(2f)
                            .graphicsLayer {
                                translationX = back1Tx
                                translationY = back1Ty
                                rotationZ = back1Rot
                                scaleX = 0.94f
                                scaleY = 0.94f
                                transformOrigin = TransformOrigin(0.5f, 0.72f)
                            }
                            .shadow(
                                elevation = 6.dp,
                                shape = cardShape,
                                ambientColor = Color.Black.copy(alpha = 0.14f),
                                spotColor = Color.Black.copy(alpha = 0.18f),
                            ),
                    )
                }

                key(frontItem.url) {
                    DeckFrontCard(
                        item = frontItem,
                        index = pageStartIndex + safeIndex,
                        width = stackWidth,
                        height = stackHeight,
                        cornerRadius = 18.dp,
                        spec = spec,
                        previewer = previewer,
                        style = style,
                        onBoundsChanged = onBoundsChanged,
                        onCardClick = onCardClick,
                        modifier = Modifier
                            .zIndex(3f)
                            .graphicsLayer {
                                translationX = dragOffset
                                rotationZ = (dragOffset / stackWidthPx) * 7f
                                alpha = (1f - (abs(dragOffset) / (stackWidthPx * 1.8f))).coerceIn(0.65f, 1f)
                                transformOrigin = TransformOrigin(0.5f, 0.72f)
                            }
                            .shadow(
                                elevation = if (activeDrag) 8.dp else 12.dp,
                                shape = cardShape,
                                ambientColor = Color.Black.copy(alpha = 0.18f),
                                spotColor = Color.Black.copy(alpha = 0.24f),
                            ),
                    )
                }
            }
        }

    }
}


@Composable
private fun DeckFrontCard(
    item: ImageGridItemSpec,
    index: Int,
    width: Dp,
    height: Dp,
    cornerRadius: Dp,
    spec: ImageGridSpec,
    previewer: ChatImagePreviewer?,
    style: MarkdownStyle,
    onBoundsChanged: (Int, Rect) -> Unit,
    onCardClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var retryNonce by remember(item.url) { mutableIntStateOf(0) }
    val loadState = rememberChatImageState(
        source = item.url,
        maxDimensionPx = 1400,
        retryNonce = retryNonce,
        referer = item.referer,
        fallbackUrl = item.fallbackUrl,
    )
    ImageTileFrame(
        item = item,
        loadState = loadState,
        groupKey = spec,
        index = index,
        previewer = previewer,
        style = style,
        cornerRadius = cornerRadius,
        modifier = modifier.size(width = width, height = height),
        onBoundsChanged = { rect -> onBoundsChanged(index, rect) },
        onPreviewClick = { onCardClick(index) },
        onRetryClick = { retryNonce += 1 },
    ) {
        DeckCardMetadata(
            item = item,
            loadState = loadState,
            compact = false,
        )
    }
}


@Composable
private fun DeckBackgroundLayer(
    item: ImageGridItemSpec,
    width: Dp,
    height: Dp,
    cornerRadius: Dp,
    style: MarkdownStyle,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(cornerRadius)
    val loadState = rememberChatImageState(
        source = item.url,
        maxDimensionPx = 1400,
        referer = item.referer,
        fallbackUrl = item.fallbackUrl,
    )
    Box(
        modifier = modifier
            .size(width = width, height = height)
            .clip(shape)
            .background(style.codeBackground)
            .border(0.75.dp, style.subtleBorderColor, shape),
    ) {
        if (loadState is ChatImageLoadState.Loaded) {
            Image(
                bitmap = loadState.bitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.18f)),
        )
    }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.DeckCardMetadata(
    item: ImageGridItemSpec,
    loadState: ChatImageLoadState,
    compact: Boolean,
) {
    if (loadState !is ChatImageLoadState.Loaded) return
    val primaryTitle = item.title?.takeIf { it.isNotBlank() }
        ?: item.caption?.takeIf { it.isNotBlank() }
    val subMeta = listOfNotNull(
        item.author?.takeIf { it.isNotBlank() },
        item.meta?.takeIf { it.isNotBlank() },
    ).joinToString(" · ")
    if (primaryTitle.isNullOrBlank() && subMeta.isBlank()) return

    Box(
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .height(if (compact) 68.dp else 84.dp)
            .background(
                Brush.verticalGradient(
                    0.0f to Color.Transparent,
                    1.0f to Color.Black.copy(alpha = 0.80f),
                ),
            ),
    )
    Column(
        modifier = Modifier
            .align(Alignment.BottomStart)
            .fillMaxWidth()
            .padding(
                horizontal = if (compact) 9.dp else 12.dp,
                vertical = if (compact) 8.dp else 11.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (!primaryTitle.isNullOrBlank()) {
            EtaText(
                text = primaryTitle,
                style = EtaTheme.textStyles.footnote1.copy(
                    fontSize = if (compact) 11.5.sp else 13.5.sp,
                    lineHeight = if (compact) 14.5.sp else 17.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (subMeta.isNotBlank()) {
            EtaText(
                text = subMeta,
                style = EtaTheme.textStyles.footnote2.copy(
                    fontSize = if (compact) 10.sp else 11.5.sp,
                ),
                color = Color.White.copy(alpha = 0.88f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
