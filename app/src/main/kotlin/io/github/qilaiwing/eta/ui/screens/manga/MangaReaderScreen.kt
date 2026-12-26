package io.github.qilaiwing.eta.ui.screens.manga

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.manga.MangaReadingMode
import io.github.qilaiwing.eta.ui.coui.EtaText
import io.github.qilaiwing.eta.ui.coui.EtaTheme

@Composable
internal fun MangaReaderScreen(
    state: MangaReaderUiState,
    onBack: () -> Unit,
    onToggleBars: () -> Unit,
    onCycleReadingMode: () -> Unit,
    onReloadCurrentPage: () -> Unit,
    onRetryChapter: () -> Unit,
    onOpenSettings: () -> Unit,
    onPageFocused: (Int) -> Unit,
    onJumpToPage: (Int) -> Unit,
    onEnsurePageLoaded: (Int, Boolean) -> Unit,
    onPrevChapter: () -> Boolean,
    onNextChapter: () -> Boolean,
    onOpenChapterDrawer: () -> Unit,
    onCloseChapterDrawer: () -> Unit,
    onSelectChapter: (Int) -> Unit,
    onOpenWorkInfo: () -> Unit,
    onCloseWorkInfo: () -> Unit,
    onRetryWorkInfo: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ReaderBackground),
    ) {
        when {
            state.isLoadingChapter -> {
                ReaderLoadingPlaceholder(
                    onTap = onToggleBars,
                )
            }

            state.chapterError != null -> {
                ReaderErrorView(
                    message = state.chapterError,
                    onRetry = onRetryChapter,
                    onOpenSettings = onOpenSettings,
                )
            }

            state.pageCount == 0 -> {
                ReaderErrorView(
                    message = stringResource(R.string.manga_reader_empty_pages),
                    onRetry = onRetryChapter,
                    onOpenSettings = onOpenSettings,
                )
            }

            state.readingMode == MangaReadingMode.VERTICAL -> {
                VerticalStripReader(
                    state = state,
                    onToggleBars = onToggleBars,
                    onPageFocused = onPageFocused,
                    onEnsurePageLoaded = onEnsurePageLoaded,
                )
            }

            else -> {
                HorizontalPagerReader(
                    state = state,
                    isRtl = state.readingMode == MangaReadingMode.RTL,
                    onToggleBars = onToggleBars,
                    onPageFocused = onPageFocused,
                    onEnsurePageLoaded = onEnsurePageLoaded,
                )
            }
        }

        // 右下角常驻极简页码角标（悬浮栏隐藏时仍可见当前位置）
        if (!state.barsVisible && state.pageCount > 0 && !state.isLoadingChapter) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 12.dp, bottom = 10.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0x99000000))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
                EtaText(
                    text = stringResource(
                        R.string.manga_reader_page_indicator,
                        state.currentPageIndex + 1,
                        state.pageCount,
                    ),
                    color = ReaderTextPrimary.copy(alpha = 0.88f),
                    fontSize = 11.sp,
                )
            }
        }

        // 悬浮顶栏
        AnimatedVisibility(
            visible = state.barsVisible,
            enter = slideInVertically { -it } + fadeIn(),
            exit = slideOutVertically { -it } + fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            ReaderTopBar(
                albumTitle = state.albumTitle,
                chapterTitle = state.activeChapterBrief?.title
                    ?: state.currentChapter?.title.orEmpty(),
                readingMode = state.readingMode,
                onBack = onBack,
                onCycleReadingMode = onCycleReadingMode,
                onReloadCurrentPage = onReloadCurrentPage,
            )
        }

        // 悬浮底栏（无页时隐藏）
        AnimatedVisibility(
            visible = state.barsVisible && !state.isLoadingChapter && state.chapterError == null && state.pageCount > 0,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            ReaderBottomBar(
                currentPageIndex = state.currentPageIndex,
                pageCount = state.pageCount,
                hasPrevChapter = state.hasPrevChapter,
                hasNextChapter = state.hasNextChapter,
                chaptersCount = state.chapters.size,
                onJumpToPage = onJumpToPage,
                onPrevChapter = {
                    if (!onPrevChapter()) {
                        Toast.makeText(
                            context,
                            resources.getString(R.string.manga_reader_no_prev_chapter),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                },
                onNextChapter = {
                    if (!onNextChapter()) {
                        Toast.makeText(
                            context,
                            resources.getString(R.string.manga_reader_no_next_chapter),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                },
                onOpenChapterDrawer = onOpenChapterDrawer,
                onOpenWorkInfo = onOpenWorkInfo,
            )
        }

        // 章节列表抽屉
        AnimatedVisibility(
            visible = state.chapterDrawerVisible,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            ReaderChapterDrawer(
                chapters = state.chapters,
                currentChapterIndex = state.currentChapterIndex,
                onSelectChapter = onSelectChapter,
                onDismiss = onCloseChapterDrawer,
            )
        }

        // 深色沉浸式作品信息抽屉
        AnimatedVisibility(
            visible = state.workInfoSheetVisible,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            ReaderWorkInfoDrawer(
                albumId = state.albumId,
                fallbackTitle = state.albumTitle,
                fallbackChaptersCount = state.chapters.size,
                fallbackPageCount = state.pageCount,
                albumDetail = state.albumDetail,
                isLoading = state.isLoadingWorkInfo,
                errorMessage = state.workInfoError,
                onRetry = onRetryWorkInfo,
                onDismiss = onCloseWorkInfo,
            )
        }
    }
}
