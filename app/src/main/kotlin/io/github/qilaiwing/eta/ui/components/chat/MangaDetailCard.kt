package io.github.qilaiwing.eta.ui.components.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.manga.MangaAlbumDetail
import io.github.qilaiwing.eta.agent.manga.MangaChapterBrief
import io.github.qilaiwing.eta.agent.manga.MangaProgress
import io.github.qilaiwing.eta.ui.screens.manga.MangaReaderActivity
import io.github.qilaiwing.eta.ui.coui.EtaIcon
import io.github.qilaiwing.eta.ui.coui.EtaText
import io.github.qilaiwing.eta.ui.coui.etaBorder
import io.github.qilaiwing.eta.ui.coui.etaSurface
import io.github.qilaiwing.eta.ui.coui.EtaTheme

internal data class MangaDetailSheetSeed(
    val albumId: String,
    val title: String,
    val author: String = "",
    val detailStateKey: String = "detail_$albumId",
    val preloadedDetail: MangaAlbumDetail? = null,
    val totalChapterCount: Int = 0,
    val preferredChapterId: String = "",
    val preferredPageIndex: Int = -1,
)

internal data class ResolvedPrimaryReadTarget(
    val chapter: MangaChapterBrief,
    val pageIndex: Int,
    val isResume: Boolean,
    val resumeChapterIndex: Int,
    val resumeDisplayPageNumber: Int,
)

@Composable
internal fun rememberPrimaryReadTarget(
    album: MangaAlbumDetail,
    savedProgress: MangaProgress?,
    preferredChapterId: String,
    preferredPageIndex: Int,
): ResolvedPrimaryReadTarget {
    val context = LocalContext.current
    val resources = LocalResources.current
    val validSavedProgress = savedProgress?.takeIf { it.chapterId.isNotBlank() }
    return remember(album.albumId, album.chapters, validSavedProgress, preferredChapterId, preferredPageIndex, context) {
        val chapter = if (validSavedProgress != null) {
            album.chapters.firstOrNull { it.chapterId == validSavedProgress.chapterId }
                ?: MangaChapterBrief(
                    chapterId = validSavedProgress.chapterId,
                    title = validSavedProgress.chapterTitle.ifBlank {
                        resources.getString(
                            R.string.manga_card_chapter_default,
                            validSavedProgress.chapterIndex.coerceAtLeast(1),
                        )
                    },
                    sort = validSavedProgress.chapterIndex.coerceAtLeast(1),
                )
        } else {
            album.chapters.firstOrNull { it.chapterId == preferredChapterId }
                ?: album.chapters.firstOrNull()
                ?: MangaChapterBrief(
                    album.albumId,
                    resources.getString(R.string.manga_card_chapter_default, 1),
                    1,
                )
        }
        val isResume = validSavedProgress != null && validSavedProgress.chapterId == chapter.chapterId
        val pageIndex = when {
            isResume -> validSavedProgress.pageIndex
            preferredPageIndex >= 0 && chapter.chapterId == preferredChapterId -> preferredPageIndex
            else -> 0
        }
        ResolvedPrimaryReadTarget(
            chapter = chapter,
            pageIndex = pageIndex,
            isResume = isResume,
            resumeChapterIndex = validSavedProgress?.chapterIndex ?: chapter.sort.coerceAtLeast(1),
            resumeDisplayPageNumber = validSavedProgress?.displayPageNumber ?: 1,
        )
    }
}

@Composable
internal fun MangaPrimaryReadPill(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val isDark = EtaTheme.colors.surface.luminance() < 0.5f
    val pillBg = if (isDark) Color(0xFFE8ECF4) else Color(0xFF1D2433)
    val pillFg = if (isDark) Color(0xFF151924) else Color.White

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .clip(CircleShape)
            .background(pillBg)
            .clickable(onClick = onClick)
            .padding(
                horizontal = if (compact) 14.dp else 18.dp,
                vertical = if (compact) 10.dp else 12.dp,
            ),
    ) {
        EtaIcon(
            imageVector = Icons.Rounded.PlayArrow,
            contentDescription = null,
            tint = pillFg,
            modifier = Modifier.size(if (compact) 17.dp else 18.dp),
        )
        Spacer(modifier = Modifier.width(5.dp))
        EtaText(
            text = label,
            fontSize = if (compact) 12.5.sp else 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = pillFg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MangaDetailPosterCard(
    album: MangaAlbumDetail,
    totalChapterCount: Int,
    preferredChapterId: String,
    preferredPageIndex: Int,
    savedProgress: MangaProgress?,
    maxCardWidth: Dp,
    assistantOverlay: Boolean,
    detailStateKey: String = "detail_${album.albumId}",
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val effectiveChapterCount = maxOf(totalChapterCount, album.chapters.size)
    val readTarget = rememberPrimaryReadTarget(
        album = album,
        savedProgress = savedProgress,
        preferredChapterId = preferredChapterId,
        preferredPageIndex = preferredPageIndex,
    )
    val primaryButtonLabel = if (readTarget.isResume) {
        stringResource(
            R.string.manga_card_continue_reading_compact,
            readTarget.resumeChapterIndex,
            readTarget.resumeDisplayPageNumber,
        )
    } else {
        stringResource(R.string.manga_card_start_reading)
    }

    var sheetOpen by remember(detailStateKey) { mutableStateOf(false) }

    val surfaceBg = EtaTheme.colors.surfaceContainerHigh
    val outline = EtaTheme.colors.outline.copy(alpha = 0.24f)
    val onSurface = EtaTheme.colors.onSurface
    val secondaryPillBg = EtaTheme.colors.surfaceContainerHighest.copy(alpha = 0.78f)

    val topBadgeText = buildString {
        append("JM")
        append(album.albumId)
        if (effectiveChapterCount > 1) {
            append(" · ")
            append(stringResource(R.string.manga_card_chapters_count, effectiveChapterCount))
        } else if (album.totalPhotos > 0) {
            append(" · ")
            append(stringResource(R.string.manga_card_pages_count, album.totalPhotos))
        }
    }

    val openSheet = { sheetOpen = true }
    val launchReader = {
        MangaReaderActivity.launch(
            context = context,
            albumId = album.albumId,
            albumTitle = album.title,
            chapterId = readTarget.chapter.chapterId,
            chapterSort = readTarget.chapter.sort,
            pageIndex = readTarget.pageIndex,
            chapters = album.chapters,
            expectedChapterCount = effectiveChapterCount,
            albumDetail = album,
        )
    }

    Column(
        modifier = Modifier
            .widthIn(max = maxCardWidth)
            .fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .etaSurface(color = surfaceBg, cornerRadius = 18.dp)
                .etaBorder(0.75.dp, outline, 18.dp)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // 竖版高清海报封面区：极简毛玻璃角标 + 底部柔黑渐变信息区
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val posterHeight = (maxWidth * 1.16f).coerceIn(
                    minimumValue = if (assistantOverlay) 216.dp else 252.dp,
                    maximumValue = if (assistantOverlay) 268.dp else 340.dp,
                )
                val posterShape = RoundedCornerShape(15.dp)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(posterHeight)
                        .clip(posterShape)
                        .background(EtaTheme.colors.surfaceContainerHighest)
                        .border(0.75.dp, outline, posterShape)
                        .clickable(onClick = openSheet),
                ) {
                    MangaCoverThumbnail(
                        albumId = album.albumId,
                        modifier = Modifier.fillMaxSize(),
                    )

                    // 顶部极简半透明毛玻璃角标
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(10.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.56f))
                            .border(0.6.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        EtaText(
                            text = topBadgeText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    // 底部柔黑渐变信息遮罩
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(posterHeight * 0.56f)
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        Color.Black.copy(alpha = 0.52f),
                                        Color.Black.copy(alpha = 0.88f),
                                    ),
                                ),
                            ),
                    )

                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                    ) {
                        EtaText(
                            text = album.title,
                            fontSize = if (assistantOverlay) 14.sp else 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            lineHeight = if (assistantOverlay) 18.sp else 20.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (album.authors.isNotEmpty()) {
                            EtaText(
                                text = album.authors.joinToString(", "),
                                fontSize = 11.5.sp,
                                color = Color.White.copy(alpha = 0.82f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        val curatedTags = remember(album.tags) { album.tags.take(3) }
                        if (curatedTags.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(top = 2.dp),
                            ) {
                                curatedTags.forEach { tag ->
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(Color.White.copy(alpha = 0.16f))
                                            .border(0.5.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                                            .padding(horizontal = 8.dp, vertical = 2.5.dp),
                                    ) {
                                        EtaText(
                                            text = tag,
                                            fontSize = 10.5.sp,
                                            color = Color.White.copy(alpha = 0.94f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 底部轻量操作条：左主阅读胶囊 + 右「作品信息」副胶囊
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                MangaPrimaryReadPill(
                    label = primaryButtonLabel,
                    onClick = launchReader,
                    compact = assistantOverlay,
                    modifier = Modifier.weight(1f),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(secondaryPillBg)
                        .border(0.75.dp, outline, CircleShape)
                        .clickable(onClick = openSheet)
                        .padding(
                            horizontal = if (assistantOverlay) 12.dp else 14.dp,
                            vertical = if (assistantOverlay) 10.dp else 12.dp,
                        ),
                ) {
                    EtaIcon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = onSurface.copy(alpha = 0.82f),
                        modifier = Modifier.size(16.dp),
                    )
                    EtaText(
                        text = stringResource(R.string.manga_card_work_info),
                        fontSize = if (assistantOverlay) 12.sp else 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = onSurface,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        val drawerSeed = remember(
            sheetOpen,
            album,
            effectiveChapterCount,
            preferredChapterId,
            preferredPageIndex,
            detailStateKey,
        ) {
            if (!sheetOpen) {
                null
            } else {
                MangaDetailSheetSeed(
                    albumId = album.albumId,
                    title = album.title,
                    author = album.authors.joinToString(", "),
                    detailStateKey = detailStateKey,
                    preloadedDetail = album,
                    totalChapterCount = effectiveChapterCount,
                    preferredChapterId = preferredChapterId,
                    preferredPageIndex = preferredPageIndex,
                )
            }
        }
        MangaDetailDrawerHost(
            seed = drawerSeed,
            progressMap = savedProgress?.let { mapOf(album.albumId to it) } ?: emptyMap(),
            assistantOverlay = assistantOverlay,
            onDismiss = { sheetOpen = false },
        )
    }
}
