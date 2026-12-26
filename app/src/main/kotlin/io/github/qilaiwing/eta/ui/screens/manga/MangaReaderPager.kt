package io.github.qilaiwing.eta.ui.screens.manga

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.ui.coui.EtaIconSizes
import io.github.qilaiwing.eta.ui.coui.EtaIcons
import kotlin.math.abs
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import io.github.qilaiwing.eta.ui.coui.EtaIcon
import io.github.qilaiwing.eta.ui.coui.EtaLoadingIndicator
import io.github.qilaiwing.eta.ui.coui.EtaText
import io.github.qilaiwing.eta.ui.coui.EtaTheme

@Composable
internal fun VerticalStripReader(
    state: MangaReaderUiState,
    onToggleBars: () -> Unit,
    onPageFocused: (Int) -> Unit,
    onEnsurePageLoaded: (Int, Boolean) -> Unit,
) {
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = state.currentPageIndex)
    var scale by remember(state.currentChapter?.chapterId) { mutableFloatStateOf(1f) }
    var panOffset by remember(state.currentChapter?.chapterId) { mutableStateOf(Offset.Zero) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }

    LaunchedEffect(state.scrollRequestNonce) {
        if (state.pageCount > 0) {
            val target = state.requestedScrollPage.coerceIn(0, state.pageCount - 1)
            scale = 1f
            panOffset = Offset.Zero
            listState.scrollToItem(target)
        }
    }

    LaunchedEffect(listState, state.currentChapter?.chapterId) {
        snapshotFlow {
            val layout = listState.layoutInfo
            val visible = layout.visibleItemsInfo
            if (visible.isEmpty()) {
                listState.firstVisibleItemIndex
            } else {
                val viewportCenter = (layout.viewportStartOffset + layout.viewportEndOffset) / 2
                visible.minByOrNull { abs((it.offset + it.size / 2) - viewportCenter) }?.index
                    ?: listState.firstVisibleItemIndex
            }
        }
            .distinctUntilChanged()
            .collect { focused ->
                onPageFocused(focused)
            }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { containerSize = it }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onToggleBars() },
                    onDoubleTap = { tapOffset ->
                        if (scale > 1.05f) {
                            scale = 1f
                            panOffset = Offset.Zero
                        } else {
                            val targetScale = 2.5f
                            val cx = containerSize.width / 2f
                            val cy = containerSize.height / 2f
                            val rawOffset = Offset(
                                x = (cx - tapOffset.x) * (targetScale - 1f),
                                y = (cy - tapOffset.y) * (targetScale - 1f),
                            )
                            scale = targetScale
                            panOffset = clampPan(rawOffset, targetScale, containerSize)
                        }
                    },
                )
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val pointerCount = event.changes.count { it.pressed }
                        if (pointerCount >= 2 || scale > 1.02f) {
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            val nextScale = (scale * zoomChange).coerceIn(1f, 3.5f)
                            scale = nextScale
                            panOffset = if (nextScale <= 1.02f) {
                                Offset.Zero
                            } else {
                                clampPan(panOffset + panChange, nextScale, containerSize)
                            }
                            if (pointerCount >= 2 || scale > 1.02f) {
                                event.changes.forEach { it.consume() }
                            }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
    ) {
        LazyColumn(
            state = listState,
            userScrollEnabled = scale <= 1.02f,
            verticalArrangement = Arrangement.spacedBy(0.dp),
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = panOffset.x
                    translationY = panOffset.y
                },
        ) {
            items(
                count = state.pageCount,
                key = { idx -> "${state.currentChapter?.chapterId}_$idx" },
            ) { index ->
                val pageState = state.pageStates[index] ?: MangaPageUiState.Idle
                val isIdle = pageState is MangaPageUiState.Idle
                LaunchedEffect(state.currentChapter?.chapterId, index, isIdle) {
                    if (isIdle) {
                        onEnsurePageLoaded(index, false)
                    }
                }
                VerticalMangaPageItem(
                    pageIndex = index,
                    pageState = pageState,
                    onRetry = { onEnsurePageLoaded(index, true) },
                )
            }
        }
    }
}

@Composable
internal fun VerticalMangaPageItem(
    pageIndex: Int,
    pageState: MangaPageUiState,
    onRetry: () -> Unit,
) {
    when (pageState) {
        is MangaPageUiState.Ready -> {
            val bmp = pageState.bitmap
            val ratio = (bmp.width.toFloat() / bmp.height.coerceAtLeast(1).toFloat())
                .coerceIn(0.15f, 3.0f)
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = stringResource(R.string.manga_reader_page_cd, pageIndex + 1),
                contentScale = ContentScale.FillWidth,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(ratio),
            )
        }

        is MangaPageUiState.Error -> {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(340.dp)
                    .background(ReaderCardBg)
                    .clickable(onClick = onRetry)
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    EtaIcon(
                        imageVector = EtaIcons.BrokenImage,
                        contentDescription = null,
                        tint = ReaderTextSecondary,
                        modifier = Modifier.size(EtaIconSizes.Emphasis),
                    )
                    EtaText(
                        text = stringResource(R.string.manga_reader_page_error, pageIndex + 1),
                        color = ReaderTextPrimary,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                    )
                    EtaText(
                        text = pageState.message,
                        color = ReaderTextSecondary,
                        fontSize = 11.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }

        MangaPageUiState.Idle, MangaPageUiState.Loading -> {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(420.dp)
                    .background(Color(0xFF101116)),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    EtaLoadingIndicator(size = 28.dp)
                    EtaText(
                        text = "${pageIndex + 1}",
                        color = ReaderTextSecondary,
                        fontSize = 12.sp,
                    )
                }
            }
        }
    }
}

@Composable
internal fun HorizontalPagerReader(
    state: MangaReaderUiState,
    isRtl: Boolean,
    onToggleBars: () -> Unit,
    onPageFocused: (Int) -> Unit,
    onEnsurePageLoaded: (Int, Boolean) -> Unit,
) {
    val pageCount = state.pageCount
    fun toPagerIndex(actual: Int): Int =
        if (isRtl) (pageCount - 1 - actual).coerceIn(0, pageCount - 1)
        else actual.coerceIn(0, pageCount - 1)

    fun toActualIndex(pagerIdx: Int): Int =
        if (isRtl) (pageCount - 1 - pagerIdx).coerceIn(0, pageCount - 1)
        else pagerIdx.coerceIn(0, pageCount - 1)

    val pagerState = rememberPagerState(
        initialPage = toPagerIndex(state.currentPageIndex),
        pageCount = { pageCount },
    )
    val coroutineScope = rememberCoroutineScope()
    var zoomedPage by remember(state.currentChapter?.chapterId) { mutableStateOf(false) }

    LaunchedEffect(state.scrollRequestNonce, isRtl) {
        if (pageCount > 0) {
            val targetPager = toPagerIndex(state.requestedScrollPage)
            zoomedPage = false
            pagerState.scrollToPage(targetPager)
        }
    }

    LaunchedEffect(pagerState, isRtl, state.currentChapter?.chapterId) {
        snapshotFlow { pagerState.currentPage }
            .distinctUntilChanged()
            .collect { pagerIdx ->
                zoomedPage = false
                onPageFocused(toActualIndex(pagerIdx))
            }
    }

    HorizontalPager(
        state = pagerState,
        userScrollEnabled = !zoomedPage,
        modifier = Modifier.fillMaxSize(),
    ) { pagerIdx ->
        val actualIndex = toActualIndex(pagerIdx)
        val chapterId = state.currentChapter?.chapterId.orEmpty()
        val pageState = state.pageStates[actualIndex] ?: MangaPageUiState.Idle
        val isIdle = pageState is MangaPageUiState.Idle
        LaunchedEffect(chapterId, actualIndex, isIdle) {
            if (isIdle) {
                onEnsurePageLoaded(actualIndex, false)
            }
        }
        ZoomablePagerPage(
            chapterId = chapterId,
            pageIndex = actualIndex,
            pageState = pageState,
            isActivePage = pagerState.currentPage == pagerIdx,
            onZoomStateChange = { isZoomed ->
                if (pagerState.currentPage == pagerIdx) {
                    zoomedPage = isZoomed
                }
            },
            onTapZone = { fractionX ->
                when {
                    fractionX < 0.25f -> {
                        val nextPager = pagerIdx - 1
                        if (nextPager in 0 until pageCount) {
                            coroutineScope.launch { pagerState.animateScrollToPage(nextPager) }
                        } else {
                            onToggleBars()
                        }
                    }

                    fractionX > 0.75f -> {
                        val nextPager = pagerIdx + 1
                        if (nextPager in 0 until pageCount) {
                            coroutineScope.launch { pagerState.animateScrollToPage(nextPager) }
                        } else {
                            onToggleBars()
                        }
                    }

                    else -> onToggleBars()
                }
            },
            onRetry = { onEnsurePageLoaded(actualIndex, true) },
        )
    }
}

@Composable
internal fun ZoomablePagerPage(
    chapterId: String,
    pageIndex: Int,
    pageState: MangaPageUiState,
    isActivePage: Boolean,
    onZoomStateChange: (Boolean) -> Unit,
    onTapZone: (Float) -> Unit,
    onRetry: () -> Unit,
) {
    var scale by remember(chapterId, pageIndex) { mutableFloatStateOf(1f) }
    var offset by remember(chapterId, pageIndex) { mutableStateOf(Offset.Zero) }
    var size by remember { mutableStateOf(IntSize.Zero) }

    LaunchedEffect(chapterId, isActivePage) {
        if (!isActivePage && scale != 1f) {
            scale = 1f
            offset = Offset.Zero
        }
    }

    LaunchedEffect(scale) {
        onZoomStateChange(scale > 1.02f)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { size = it }
            .pointerInput(chapterId, pageIndex) {
                detectTapGestures(
                    onTap = { pos ->
                        val frac = if (size.width > 0) pos.x / size.width.toFloat() else 0.5f
                        onTapZone(frac)
                    },
                    onDoubleTap = { tapOffset ->
                        if (scale > 1.05f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            val targetScale = 2.5f
                            val cx = size.width / 2f
                            val cy = size.height / 2f
                            val rawOffset = Offset(
                                x = (cx - tapOffset.x) * (targetScale - 1f),
                                y = (cy - tapOffset.y) * (targetScale - 1f),
                            )
                            scale = targetScale
                            offset = clampPan(rawOffset, targetScale, size)
                        }
                    },
                )
            }
            .pointerInput(chapterId, pageIndex) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.count { it.pressed }
                        if (pressed >= 2 || scale > 1.02f) {
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            val nextScale = (scale * zoomChange).coerceIn(1f, 3.5f)
                            scale = nextScale
                            offset = if (nextScale <= 1.02f) {
                                Offset.Zero
                            } else {
                                clampPan(offset + panChange, nextScale, size)
                            }
                            if (pressed >= 2 || scale > 1.02f) {
                                event.changes.forEach { it.consume() }
                            }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        when (pageState) {
            is MangaPageUiState.Ready -> {
                Image(
                    bitmap = pageState.bitmap.asImageBitmap(),
                    contentDescription = stringResource(R.string.manga_reader_page_cd, pageIndex + 1),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        },
                )
            }

            is MangaPageUiState.Error -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(ReaderCardBg)
                        .clickable(onClick = onRetry)
                        .padding(horizontal = 24.dp, vertical = 20.dp),
                ) {
                    EtaIcon(
                        imageVector = EtaIcons.BrokenImage,
                        contentDescription = null,
                        tint = ReaderTextSecondary,
                        modifier = Modifier.size(EtaIconSizes.Emphasis),
                    )
                    EtaText(
                        text = stringResource(R.string.manga_reader_page_error, pageIndex + 1),
                        color = ReaderTextPrimary,
                        fontSize = 13.sp,
                    )
                    EtaText(
                        text = pageState.message,
                        color = ReaderTextSecondary,
                        fontSize = 11.sp,
                    )
                }
            }

            MangaPageUiState.Idle, MangaPageUiState.Loading -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    EtaLoadingIndicator(size = 30.dp)
                    EtaText(
                        text = "${pageIndex + 1}",
                        color = ReaderTextSecondary,
                        fontSize = 12.sp,
                    )
                }
            }
        }
    }
}

internal fun clampPan(offset: Offset, scale: Float, size: IntSize): Offset {
    if (scale <= 1f || size.width <= 0 || size.height <= 0) return Offset.Zero
    val maxX = (size.width * (scale - 1f)) / 2f
    val maxY = (size.height * (scale - 1f)) / 2f
    return Offset(
        x = offset.x.coerceIn(-maxX, maxX),
        y = offset.y.coerceIn(-maxY, maxY),
    )
}
