package io.github.qilaiwing.eta.ui.screens.manga

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.manga.MangaReadingMode
import kotlin.math.roundToInt
import io.github.qilaiwing.eta.ui.coui.EtaIcon
import io.github.qilaiwing.eta.ui.coui.EtaText
import io.github.qilaiwing.eta.ui.coui.EtaTheme

@Composable
internal fun ReaderTopBar(
    albumTitle: String,
    chapterTitle: String,
    readingMode: MangaReadingMode,
    onBack: () -> Unit,
    onCycleReadingMode: () -> Unit,
    onReloadCurrentPage: () -> Unit,
) {
    val modeLabel = when (readingMode) {
        MangaReadingMode.VERTICAL -> stringResource(R.string.manga_reading_mode_vertical)
        MangaReadingMode.LTR -> stringResource(R.string.manga_reading_mode_ltr)
        MangaReadingMode.RTL -> stringResource(R.string.manga_reading_mode_rtl)
    }
    val modeIcon = if (readingMode == MangaReadingMode.VERTICAL) {
        Icons.Rounded.SwapVert
    } else {
        Icons.Rounded.SwapHoriz
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(ReaderOverlayBg, ReaderOverlayBg.copy(alpha = 0.72f), Color.Transparent),
                ),
            )
            .statusBarsPadding()
            .padding(horizontal = 8.dp, vertical = 10.dp),
    ) {
        ReaderIconButton(
            icon = Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = stringResource(R.string.manga_reader_back_cd),
            onClick = onBack,
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 8.dp),
        ) {
            EtaText(
                text = albumTitle.ifBlank { stringResource(R.string.manga_settings_title) },
                color = ReaderTextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (chapterTitle.isNotBlank()) {
                EtaText(
                    text = chapterTitle,
                    color = ReaderTextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0x33FFFFFF))
                .clickable(onClick = onCycleReadingMode)
                .padding(horizontal = 10.dp, vertical = 6.dp),
        ) {
            EtaIcon(
                imageVector = modeIcon,
                contentDescription = null,
                tint = ReaderTextPrimary,
                modifier = Modifier.size(16.dp),
            )
            EtaText(
                text = modeLabel,
                color = ReaderTextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        Spacer(modifier = Modifier.width(4.dp))
        ReaderIconButton(
            icon = Icons.Rounded.Refresh,
            contentDescription = stringResource(R.string.manga_reader_reload_page),
            onClick = onReloadCurrentPage,
        )
    }
}

@Composable
internal fun ReaderBottomBar(
    currentPageIndex: Int,
    pageCount: Int,
    hasPrevChapter: Boolean,
    hasNextChapter: Boolean,
    chaptersCount: Int,
    onJumpToPage: (Int) -> Unit,
    onPrevChapter: () -> Unit,
    onNextChapter: () -> Unit,
    onOpenChapterDrawer: () -> Unit,
    onOpenWorkInfo: () -> Unit,
) {
    var dragging by remember { mutableStateOf(false) }
    var dragPageIndex by remember { mutableIntStateOf(currentPageIndex) }
    val shownPage = if (dragging) dragPageIndex else currentPageIndex

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color.Transparent, ReaderOverlayBg.copy(alpha = 0.86f), ReaderOverlayBg),
                ),
            )
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // 页码与自绘可拖动进度条
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
        ) {
            EtaText(
                text = stringResource(
                    R.string.manga_reader_page_indicator,
                    (shownPage + 1).coerceIn(1, pageCount.coerceAtLeast(1)),
                    pageCount,
                ),
                color = ReaderTextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.width(64.dp),
            )
            ReaderSeekBar(
                pageIndex = shownPage,
                pageCount = pageCount,
                onScrub = { target ->
                    dragging = true
                    dragPageIndex = target
                },
                onScrubFinished = { target ->
                    dragging = false
                    onJumpToPage(target)
                },
                modifier = Modifier.weight(1f),
            )
        }

        // 上一话 / 章节 / 作品信息 / 下一话（弹性等宽排布，360dp 窄屏单行不溢出不截断）
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            ReaderPillButton(
                label = stringResource(R.string.manga_reader_prev_chapter),
                icon = Icons.Rounded.ChevronLeft,
                enabled = hasPrevChapter,
                compact = true,
                modifier = Modifier.weight(1f),
                onClick = onPrevChapter,
            )
            ReaderPillButton(
                label = stringResource(R.string.manga_reader_chapters),
                icon = Icons.AutoMirrored.Rounded.FormatListBulleted,
                enabled = chaptersCount > 0,
                compact = true,
                modifier = Modifier.weight(1f),
                onClick = onOpenChapterDrawer,
            )
            ReaderPillButton(
                label = stringResource(R.string.manga_reader_work_info),
                icon = Icons.Rounded.Info,
                enabled = true,
                compact = true,
                modifier = Modifier.weight(1f),
                onClick = onOpenWorkInfo,
            )
            ReaderPillButton(
                label = stringResource(R.string.manga_reader_next_chapter),
                icon = Icons.Rounded.ChevronRight,
                enabled = hasNextChapter,
                compact = true,
                modifier = Modifier.weight(1f),
                onClick = onNextChapter,
            )
        }
    }
}

@Composable
internal fun ReaderSeekBar(
    pageIndex: Int,
    pageCount: Int,
    onScrub: (Int) -> Unit,
    onScrubFinished: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var barWidthPx by remember { mutableFloatStateOf(1f) }
    var lastScrubbed by remember { mutableIntStateOf(pageIndex) }
    val maxIdx = (pageCount - 1).coerceAtLeast(1)
    val fraction = (pageIndex.toFloat() / maxIdx.toFloat()).coerceIn(0f, 1f)

    fun xToPage(x: Float): Int {
        if (pageCount <= 1) return 0
        val ratio = (x / barWidthPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
        return (ratio * (pageCount - 1)).roundToInt().coerceIn(0, pageCount - 1)
    }

    Box(
        modifier = modifier
            .height(32.dp)
            .onSizeChanged { barWidthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(pageCount) {
                detectTapGestures { pos ->
                    val target = xToPage(pos.x)
                    onScrubFinished(target)
                }
            }
            .pointerInput(pageCount) {
                detectHorizontalDragGestures(
                    onDragStart = { pos ->
                        val target = xToPage(pos.x)
                        lastScrubbed = target
                        onScrub(target)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val target = xToPage(change.position.x)
                        lastScrubbed = target
                        onScrub(target)
                    },
                    onDragEnd = { onScrubFinished(lastScrubbed) },
                    onDragCancel = { onScrubFinished(lastScrubbed) },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(20.dp),
        ) {
            val trackH = 4.dp.toPx()
            val cy = size.height / 2f
            val corner = CornerRadius(trackH / 2f, trackH / 2f)
            drawRoundRect(
                color = Color(0x44FFFFFF),
                topLeft = Offset(0f, cy - trackH / 2f),
                size = Size(size.width, trackH),
                cornerRadius = corner,
            )
            val fillW = size.width * fraction
            drawRoundRect(
                color = ReaderAccent,
                topLeft = Offset(0f, cy - trackH / 2f),
                size = Size(fillW, trackH),
                cornerRadius = corner,
            )
            drawCircle(
                color = Color.White,
                radius = 7.dp.toPx(),
                center = Offset(fillW.coerceIn(7.dp.toPx(), (size.width - 7.dp.toPx()).coerceAtLeast(7.dp.toPx())), cy),
            )
        }
    }
}
