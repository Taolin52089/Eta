package io.github.qilaiwing.eta.ui.screens.manga

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.manga.MangaAlbumDetail
import io.github.qilaiwing.eta.agent.manga.MangaChapterBrief
import io.github.qilaiwing.eta.agent.manga.MangaRuntime
import io.github.qilaiwing.eta.ui.coui.EtaIcon
import io.github.qilaiwing.eta.ui.coui.EtaLoadingIndicator
import io.github.qilaiwing.eta.ui.coui.EtaText
import io.github.qilaiwing.eta.ui.coui.EtaTheme

@Composable
internal fun ReaderChapterDrawer(
    chapters: List<MangaChapterBrief>,
    currentChapterIndex: Int,
    onSelectChapter: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = (currentChapterIndex - 2).coerceAtLeast(0),
    )
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x99000000))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 460.dp)
                .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                .background(ReaderCardBg)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                EtaText(
                    text = stringResource(R.string.manga_card_all_chapters, chapters.size),
                    color = ReaderTextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                ReaderIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.manga_reader_close_cd),
                    onClick = onDismiss,
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                itemsIndexed(
                    items = chapters,
                    key = { _, item -> item.chapterId },
                ) { idx, ch ->
                    val isCurrent = idx == currentChapterIndex
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (isCurrent) ReaderAccent.copy(alpha = 0.22f) else Color(0x14FFFFFF),
                            )
                            .border(
                                width = 1.dp,
                                color = if (isCurrent) ReaderAccent else Color.Transparent,
                                shape = RoundedCornerShape(12.dp),
                            )
                            .clickable { onSelectChapter(idx) }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        EtaText(
                            text = "#${ch.sort}",
                            color = if (isCurrent) ReaderAccent else ReaderTextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.width(42.dp),
                        )
                        EtaText(
                            text = ch.title.ifBlank { stringResource(R.string.manga_card_chapter_default, ch.sort) },
                            color = ReaderTextPrimary,
                            fontSize = 13.sp,
                            fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReaderWorkInfoDrawer(
    albumId: String,
    fallbackTitle: String,
    fallbackChaptersCount: Int,
    fallbackPageCount: Int,
    albumDetail: MangaAlbumDetail?,
    isLoading: Boolean,
    errorMessage: String?,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext }
    var coverBitmap by remember(albumId) {
        mutableStateOf<Bitmap?>(MangaRuntime.get(appContext).coverLoader.getCached(albumId))
    }
    LaunchedEffect(albumId) {
        if (coverBitmap == null && albumId.isNotBlank()) {
            coverBitmap = MangaRuntime.get(appContext).loadCover(albumId)
        }
    }

    val displayTitle = albumDetail?.title?.takeIf { it.isNotBlank() }
        ?: fallbackTitle.ifBlank { "JM$albumId" }
    val effectiveChapterCount = maxOf(albumDetail?.chapters?.size ?: 0, fallbackChaptersCount)
    val effectivePhotos = albumDetail?.totalPhotos?.takeIf { it > 0 } ?: fallbackPageCount

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xA6000000))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                .background(ReaderCardBg)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                EtaText(
                    text = stringResource(R.string.manga_reader_work_info_title),
                    color = ReaderTextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                ReaderIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.manga_reader_close_cd),
                    onClick = onDismiss,
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // 沉浸式深色海报头：圆角竖封面 + 白字标题 / 作者 / JM号 / 统计
                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.Top,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    Color(0xFF232838),
                                    Color(0xFF161923),
                                ),
                            ),
                        )
                        .border(0.75.dp, Color(0x1EFFFFFF), RoundedCornerShape(16.dp))
                        .padding(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .width(86.dp)
                            .aspectRatio(3f / 4f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF252936)),
                        contentAlignment = Alignment.Center,
                    ) {
                        val bmp = coverBitmap
                        if (bmp != null && !bmp.isRecycled) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            EtaIcon(
                                imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                                contentDescription = null,
                                tint = ReaderTextSecondary.copy(alpha = 0.6f),
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        EtaText(
                            text = displayTitle,
                            color = ReaderTextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = 20.sp,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (albumDetail != null && albumDetail.authors.isNotEmpty()) {
                            EtaText(
                                text = albumDetail.authors.joinToString(", "),
                                color = ReaderTextSecondary,
                                fontSize = 12.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        val metaLine = buildList {
                            if (albumId.isNotBlank()) add("JM$albumId")
                            if (effectiveChapterCount > 1) {
                                add(stringResource(R.string.manga_card_chapters_count, effectiveChapterCount))
                            }
                            if (effectivePhotos > 0) {
                                add(stringResource(R.string.manga_card_pages_count, effectivePhotos))
                            }
                        }.joinToString(" · ")
                        if (metaLine.isNotBlank()) {
                            EtaText(
                                text = metaLine,
                                color = ReaderTextSecondary.copy(alpha = 0.9f),
                                fontSize = 11.5.sp,
                            )
                        }
                        val engagementLine = buildList {
                            if (!albumDetail?.totalViews.isNullOrBlank()) {
                                add(stringResource(R.string.manga_card_views_label, albumDetail.totalViews))
                            }
                            if (!albumDetail?.likes.isNullOrBlank()) {
                                add(stringResource(R.string.manga_card_likes_label, albumDetail.likes))
                            }
                        }.joinToString(" · ")
                        if (engagementLine.isNotBlank()) {
                            EtaText(
                                text = engagementLine,
                                color = ReaderTextSecondary.copy(alpha = 0.78f),
                                fontSize = 11.sp,
                            )
                        }
                    }
                }

                when {
                    isLoading && albumDetail == null -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0x14FFFFFF))
                                .padding(horizontal = 14.dp, vertical = 14.dp),
                        ) {
                            EtaLoadingIndicator(size = 18.dp)
                            EtaText(
                                text = stringResource(R.string.manga_reader_work_info_loading),
                                color = ReaderTextSecondary,
                                fontSize = 13.sp,
                            )
                        }
                    }

                    errorMessage != null && albumDetail == null -> {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0x18FF6B6B))
                                .border(0.75.dp, Color(0x40FF6B6B), RoundedCornerShape(12.dp))
                                .padding(14.dp),
                        ) {
                            EtaText(
                                text = errorMessage,
                                color = ReaderTextPrimary,
                                fontSize = 12.5.sp,
                                lineHeight = 18.sp,
                            )
                            ReaderPillButton(
                                label = stringResource(R.string.manga_reader_work_info_retry),
                                icon = Icons.Rounded.Refresh,
                                enabled = true,
                                highlighted = true,
                                onClick = onRetry,
                            )
                        }
                    }

                    albumDetail != null -> {
                        var descExpanded by remember(albumDetail.albumId) { mutableStateOf(false) }
                        if (albumDetail.tags.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                EtaText(
                                    text = stringResource(R.string.manga_card_tags_section),
                                    color = ReaderTextSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    albumDetail.tags.take(10).forEach { tag ->
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(percent = 50))
                                                .background(Color(0x1AFFFFFF))
                                                .border(0.5.dp, Color(0x1FFFFFFF), RoundedCornerShape(percent = 50))
                                                .padding(horizontal = 10.dp, vertical = 4.dp),
                                        ) {
                                            EtaText(
                                                text = tag,
                                                color = ReaderTextPrimary.copy(alpha = 0.9f),
                                                fontSize = 11.5.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        val rawDesc = albumDetail.description.trim()
                        val canToggleDesc = rawDesc.length > 90 || rawDesc.lines().size > 4
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                EtaText(
                                    text = stringResource(R.string.manga_card_description_section),
                                    color = ReaderTextSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f),
                                )
                                if (canToggleDesc) {
                                    EtaText(
                                        text = stringResource(
                                            if (descExpanded) {
                                                R.string.manga_card_collapse_desc
                                            } else {
                                                R.string.manga_card_expand_desc
                                            },
                                        ),
                                        color = ReaderAccent,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable { descExpanded = !descExpanded }
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0x12FFFFFF))
                                    .then(
                                        if (canToggleDesc) {
                                            Modifier.clickable { descExpanded = !descExpanded }
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                            ) {
                                EtaText(
                                    text = rawDesc.ifBlank {
                                        stringResource(R.string.manga_card_no_description)
                                    },
                                    color = if (rawDesc.isNotBlank()) {
                                        ReaderTextPrimary.copy(alpha = 0.88f)
                                    } else {
                                        ReaderTextSecondary.copy(alpha = 0.65f)
                                    },
                                    fontSize = 12.5.sp,
                                    lineHeight = 19.sp,
                                    maxLines = if (descExpanded || !canToggleDesc) Int.MAX_VALUE else 4,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
