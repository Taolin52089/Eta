package io.github.qilaiwing.eta.ui.components.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.manga.MangaChapterBrief
import io.github.qilaiwing.eta.agent.manga.MangaProgress
import io.github.qilaiwing.eta.agent.manga.MangaRuntime
import io.github.qilaiwing.eta.ui.app.LocalAppearanceSettings
import io.github.qilaiwing.eta.ui.components.StatusError
import io.github.qilaiwing.eta.ui.components.currentGlassOverlayBackdrop
import io.github.qilaiwing.eta.ui.screens.manga.MangaReaderActivity
import kotlinx.coroutines.CancellationException
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun MangaDetailDrawerHost(
    seed: MangaDetailSheetSeed?,
    progressMap: Map<String, MangaProgress>,
    assistantOverlay: Boolean,
    onDismiss: () -> Unit,
) {
    var retainedSeed by remember { mutableStateOf(seed) }
    if (seed != null) {
        retainedSeed = seed
    }

    if (assistantOverlay) {
        if (seed != null) {
            val surfaceBg = MiuixTheme.colorScheme.surfaceContainerHigh
            val outline = MiuixTheme.colorScheme.outline.copy(alpha = 0.24f)
            val onSurface = MiuixTheme.colorScheme.onSurface
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .squircleSurface(color = surfaceBg, cornerRadius = 18.dp)
                    .squircleBorder(0.75.dp, outline, 18.dp)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.manga_card_work_info),
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(MiuixTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.72f))
                            .clickable(onClick = onDismiss),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.manga_reader_close_cd),
                            tint = onSurface,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                ) {
                    MangaDetailSheetContent(
                        seed = seed,
                        savedProgress = progressMap[seed.albumId],
                        assistantOverlay = true,
                        onDismissAfterLaunch = onDismiss,
                    )
                }
            }
        }
        return
    }

    val density = LocalDensity.current
    val maxSheetHeight = with(density) { LocalWindowInfo.current.containerSize.height.toDp() } * 0.78f

    GlassBottomSheet(
        show = seed != null,
        backdrop = currentGlassOverlayBackdrop(),
        progressiveBlur = LocalAppearanceSettings.current.progressiveBlurEnabled,
        title = stringResource(R.string.manga_card_work_info),
        onDismissRequest = onDismiss,
    ) { innerPadding ->
        val active = seed ?: retainedSeed
        if (active != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxSheetHeight)
                    .verticalScroll(rememberScrollState())
                    .padding(innerPadding)
                    .navigationBarsPadding()
                    .padding(top = 4.dp, bottom = 24.dp),
            ) {
                MangaDetailSheetContent(
                    seed = active,
                    savedProgress = progressMap[active.albumId],
                    assistantOverlay = false,
                    onDismissAfterLaunch = onDismiss,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MangaDetailSheetContent(
    seed: MangaDetailSheetSeed,
    savedProgress: MangaProgress?,
    assistantOverlay: Boolean,
    onDismissAfterLaunch: () -> Unit,
) {
    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext }

    var loadedDetail by remember(seed.albumId, seed.preloadedDetail) {
        mutableStateOf(seed.preloadedDetail)
    }
    var isLoading by remember(seed.albumId, seed.preloadedDetail) {
        mutableStateOf(seed.preloadedDetail == null)
    }
    var errorMessage by remember(seed.albumId, seed.preloadedDetail) {
        mutableStateOf<String?>(null)
    }
    var retryNonce by remember(seed.albumId) { mutableIntStateOf(0) }

    LaunchedEffect(seed.albumId, seed.preloadedDetail, retryNonce) {
        if (seed.preloadedDetail != null) {
            loadedDetail = seed.preloadedDetail
            isLoading = false
            errorMessage = null
            return@LaunchedEffect
        }
        isLoading = true
        errorMessage = null
        try {
            val detail = MangaRuntime.get(appContext).fetchAlbum(seed.albumId)
            loadedDetail = detail
            isLoading = false
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            isLoading = false
            errorMessage = t.message?.take(240)?.ifBlank { null }
                ?: appContext.getString(R.string.manga_card_detail_load_failed)
        }
    }

    val mangaEpoch by DimensionCardStateStore.mangaEpoch.collectAsStateWithLifecycle()
    val detailUiFlow = remember(seed.detailStateKey, mangaEpoch) {
        DimensionCardStateStore.observeMangaDetailUiState(seed.detailStateKey)
    }
    val detailUi by detailUiFlow.collectAsStateWithLifecycle()
    val descExpanded = detailUi.descExpanded
    val chaptersExpanded = detailUi.inlineChaptersExpanded

    val album = loadedDetail
    val displayTitle = album?.title?.takeIf { it.isNotBlank() }
        ?: seed.title.ifBlank { "JM${seed.albumId}" }
    val displayAuthor = album?.authors?.takeIf { it.isNotEmpty() }?.joinToString(", ")
        ?: seed.author
    val effectiveChapterCount = maxOf(seed.totalChapterCount, album?.chapters?.size ?: 0)

    val chipBg = MiuixTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.72f)
    val surfaceSubtle = MiuixTheme.colorScheme.surfaceContainer.copy(alpha = 0.85f)
    val outline = MiuixTheme.colorScheme.outline.copy(alpha = 0.20f)
    val accent = MiuixTheme.colorScheme.primary
    val onSurface = MiuixTheme.colorScheme.onSurface
    val summaryColor = MiuixTheme.colorScheme.onSurfaceVariantSummary

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // 沉浸式海报头部：柔黑渐变 + 圆角竖封面 + 白色标题/作者/JM号/统计
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            Color(0xFF232838),
                            Color(0xFF151823),
                        ),
                    ),
                )
                .border(0.75.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(16.dp))
                .padding(12.dp),
        ) {
            MangaCoverThumbnail(
                albumId = seed.albumId,
                modifier = Modifier
                    .width(if (assistantOverlay) 72.dp else 86.dp)
                    .aspectRatio(3f / 4f)
                    .clip(RoundedCornerShape(12.dp)),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    text = displayTitle,
                    fontSize = if (assistantOverlay) 14.sp else 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    lineHeight = if (assistantOverlay) 18.sp else 20.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                if (displayAuthor.isNotBlank()) {
                    Text(
                        text = displayAuthor,
                        fontSize = 12.sp,
                        color = Color.White.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val primaryMeta = buildList {
                    add("JM${seed.albumId}")
                    if (effectiveChapterCount > 1) {
                        add(stringResource(R.string.manga_card_chapters_count, effectiveChapterCount))
                    }
                    val photos = album?.totalPhotos ?: 0
                    if (photos > 0) {
                        add(stringResource(R.string.manga_card_pages_count, photos))
                    }
                }.joinToString(" · ")
                Text(
                    text = primaryMeta,
                    fontSize = 11.5.sp,
                    color = Color.White.copy(alpha = 0.86f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val engagementMeta = buildList {
                    if (!album?.totalViews.isNullOrBlank()) {
                        add(stringResource(R.string.manga_card_views_label, album.totalViews))
                    }
                    if (!album?.likes.isNullOrBlank()) {
                        add(stringResource(R.string.manga_card_likes_label, album.likes))
                    }
                }.joinToString(" · ")
                if (engagementMeta.isNotBlank()) {
                    Text(
                        text = engagementMeta,
                        fontSize = 11.sp,
                        color = Color.White.copy(alpha = 0.66f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        when {
            isLoading && album == null -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(surfaceSubtle)
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                ) {
                    CircularProgressIndicator(size = 18.dp)
                    Text(
                        text = stringResource(R.string.manga_card_loading_detail),
                        fontSize = 13.sp,
                        color = summaryColor,
                    )
                }
            }

            errorMessage != null && album == null -> {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(StatusError.copy(alpha = 0.10f))
                        .border(0.75.dp, StatusError.copy(alpha = 0.28f), RoundedCornerShape(12.dp))
                        .padding(12.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = StatusError,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = errorMessage!!,
                            fontSize = 12.5.sp,
                            color = StatusError,
                            lineHeight = 17.sp,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(StatusError.copy(alpha = 0.16f))
                            .clickable(enabled = !isLoading) {
                                if (!isLoading) {
                                    isLoading = true
                                    errorMessage = null
                                    retryNonce += 1
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            tint = StatusError,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = stringResource(R.string.manga_card_retry),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = StatusError,
                        )
                    }
                }
            }

            album != null -> {
                val readTarget = rememberPrimaryReadTarget(
                    album = album,
                    savedProgress = savedProgress,
                    preferredChapterId = seed.preferredChapterId,
                    preferredPageIndex = seed.preferredPageIndex,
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
                val launchChapter: (MangaChapterBrief, Int) -> Unit = { ch, pageIdx ->
                    onDismissAfterLaunch()
                    MangaReaderActivity.launch(
                        context = context,
                        albumId = album.albumId,
                        albumTitle = album.title,
                        chapterId = ch.chapterId,
                        chapterSort = ch.sort,
                        pageIndex = pageIdx,
                        chapters = album.chapters,
                        expectedChapterCount = effectiveChapterCount,
                        albumDetail = album,
                    )
                }

                // 标签胶囊（最多 10 个）
                if (album.tags.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text(
                            text = stringResource(R.string.manga_card_tags_section),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = summaryColor,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            val shownTags = album.tags.take(10)
                            val hiddenCount = (album.tags.size - shownTags.size).coerceAtLeast(0)
                            shownTags.forEach { tag ->
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(chipBg)
                                        .border(0.5.dp, outline, CircleShape)
                                        .padding(horizontal = 10.dp, vertical = 4.dp),
                                ) {
                                    Text(
                                        text = tag,
                                        fontSize = 11.5.sp,
                                        color = onSurface.copy(alpha = 0.86f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (hiddenCount > 0) {
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(surfaceSubtle)
                                        .padding(horizontal = 9.dp, vertical = 4.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.manga_card_tags_more, hiddenCount),
                                        fontSize = 11.sp,
                                        color = summaryColor,
                                    )
                                }
                            }
                        }
                    }
                }

                // 可展开简介
                if (album.description.isNotBlank()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = stringResource(R.string.manga_card_description_section),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = summaryColor,
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(surfaceSubtle)
                                .border(0.5.dp, outline, RoundedCornerShape(12.dp))
                                .clickable {
                                    DimensionCardStateStore.updateMangaDetailUiState(
                                        detailKey = seed.detailStateKey,
                                        descExpanded = !descExpanded,
                                    )
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Text(
                                text = album.description,
                                fontSize = 12.5.sp,
                                lineHeight = 18.sp,
                                color = onSurface.copy(alpha = 0.84f),
                                maxLines = if (descExpanded) 16 else 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (album.description.length > 60) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = stringResource(
                                            if (descExpanded) R.string.manga_card_collapse_desc
                                            else R.string.manga_card_expand_desc,
                                        ),
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = accent,
                                    )
                                    Icon(
                                        imageVector = if (descExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                        contentDescription = null,
                                        tint = accent,
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                // 多话章节快速选章胶囊（进度高亮，长篇可展开）
                if (album.chapters.size > 1) {
                    val inlineLimit = if (assistantOverlay) 6 else 12
                    val shownChapters = remember(album.chapters, inlineLimit, chaptersExpanded) {
                        if (chaptersExpanded) album.chapters else album.chapters.take(inlineLimit)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text(
                            text = stringResource(R.string.manga_card_chapters_section),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = summaryColor,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            shownChapters.forEach { ch ->
                                val isCurrent = ch.chapterId == readTarget.chapter.chapterId
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(if (isCurrent) accent.copy(alpha = 0.16f) else chipBg)
                                        .border(
                                            width = if (isCurrent) 0.8.dp else 0.5.dp,
                                            color = if (isCurrent) accent.copy(alpha = 0.45f) else outline,
                                            shape = CircleShape,
                                        )
                                        .clickable {
                                            val startPage = if (isCurrent) readTarget.pageIndex else 0
                                            launchChapter(ch, startPage)
                                        }
                                        .padding(horizontal = 11.dp, vertical = 6.dp),
                                ) {
                                    Text(
                                        text = ch.title.ifBlank {
                                            stringResource(R.string.manga_card_chapter_default, ch.sort)
                                        },
                                        fontSize = 11.5.sp,
                                        fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (isCurrent) accent else onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (album.chapters.size > inlineLimit || effectiveChapterCount > album.chapters.size) {
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(accent.copy(alpha = 0.12f))
                                        .clickable {
                                            if (album.chapters.size > inlineLimit) {
                                                DimensionCardStateStore.updateMangaDetailUiState(
                                                    detailKey = seed.detailStateKey,
                                                    inlineChaptersExpanded = !chaptersExpanded,
                                                )
                                            } else {
                                                launchChapter(readTarget.chapter, readTarget.pageIndex)
                                            }
                                        }
                                        .padding(horizontal = 11.dp, vertical = 6.dp),
                                ) {
                                    Text(
                                        text = if (chaptersExpanded && album.chapters.size > inlineLimit) {
                                            stringResource(R.string.manga_card_collapse_chapters)
                                        } else {
                                            stringResource(R.string.manga_card_all_chapters, effectiveChapterCount)
                                        },
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = accent,
                                    )
                                }
                            }
                        }
                    }
                }

                // 克制深色/柔色胶囊主阅读按钮
                MangaPrimaryReadPill(
                    label = primaryButtonLabel,
                    onClick = { launchChapter(readTarget.chapter, readTarget.pageIndex) },
                    compact = assistantOverlay,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
