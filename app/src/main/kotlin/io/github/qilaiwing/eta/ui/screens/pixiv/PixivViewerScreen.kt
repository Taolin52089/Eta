package io.github.qilaiwing.eta.ui.screens.pixiv

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.pixiv.PixivConfigStore
import io.github.qilaiwing.eta.agent.pixiv.PixivDownloadProgress
import io.github.qilaiwing.eta.agent.pixiv.PixivIllust
import io.github.qilaiwing.eta.agent.pixiv.PixivImageQuality
import io.github.qilaiwing.eta.agent.pixiv.PixivRuntime
import io.github.qilaiwing.eta.agent.pixiv.PixivUserDetail
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private inline fun <T> runCatchingCancellable(block: () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (ce: CancellationException) {
        throw ce
    } catch (t: Throwable) {
        Result.failure(t)
    }

@Composable
internal fun PixivViewerScreen(
    context: Context,
    initialIllustId: String,
    initialPageIndex: Int,
    onClose: () -> Unit,
    onSecureContentChange: (Boolean) -> Unit = {},
) {
    val appContext = remember(context) { context.applicationContext }
    val repository = remember(appContext) { PixivRuntime.get(appContext) }
    val config by remember(appContext) { PixivConfigStore.configFlow(appContext) }.collectAsStateWithLifecycle()
    val coroutineScope = rememberCoroutineScope()

    var currentIllustId by rememberSaveable { mutableStateOf(initialIllustId) }
    var targetStartPage by rememberSaveable { mutableStateOf(initialPageIndex) }
    var illust by remember(currentIllustId) { mutableStateOf(repository.getCachedIllust(currentIllustId)) }
    var loadingIllust by remember(currentIllustId) { mutableStateOf(illust == null) }
    var loadError by remember(currentIllustId) { mutableStateOf<String?>(null) }
    var reloadNonce by rememberSaveable { mutableStateOf(0) }

    var chromeVisible by rememberSaveable { mutableStateOf(true) }
    var drawerVisible by rememberSaveable { mutableStateOf(false) }

    var isBookmarked by remember(currentIllustId) { mutableStateOf(illust?.isBookmarked ?: false) }
    var bookmarkBusy by remember { mutableStateOf(false) }

    var artistDetail by remember(currentIllustId) { mutableStateOf<PixivUserDetail?>(null) }
    var followBusy by remember { mutableStateOf(false) }
    var artistWorks by remember(currentIllustId) { mutableStateOf<List<PixivIllust>>(emptyList()) }
    var relatedWorks by remember(currentIllustId) { mutableStateOf<List<PixivIllust>>(emptyList()) }
    var drawerExtrasStatus by remember(currentIllustId) {
        mutableStateOf(PixivDrawerExtrasLoadState.Idle)
    }
    var drawerExtrasError by remember(currentIllustId) { mutableStateOf<String?>(null) }
    var drawerExtrasRetry by remember(currentIllustId) { mutableStateOf(0) }

    var downloadJob by remember { mutableStateOf<Job?>(null) }
    var downloadProgress by remember { mutableStateOf<PixivDownloadProgress?>(null) }

    val isSensitiveIllust = (illust?.xRestrict ?: 0) > 0
    DisposableEffect(isSensitiveIllust) {
        onSecureContentChange(isSensitiveIllust)
        onDispose {
            onSecureContentChange(false)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            downloadJob?.cancel()
            downloadJob = null
        }
    }

    LaunchedEffect(currentIllustId, reloadNonce) {
        val requestedId = currentIllustId
        loadingIllust = true
        loadError = null
        try {
            val fetched = withContext(Dispatchers.IO) {
                repository.fetchIllustDetail(requestedId)
            }
            if (!isPixivAsyncResultCurrent(requestedId, currentIllustId)) return@LaunchedEffect
            illust = fetched
            isBookmarked = fetched.isBookmarked
        } catch (ce: CancellationException) {
            throw ce
        } catch (err: Throwable) {
            if (!isPixivAsyncResultCurrent(requestedId, currentIllustId)) return@LaunchedEffect
            if (illust == null) {
                loadError = err.message ?: appContext.getString(R.string.pixiv_viewer_load_failed)
            }
        } finally {
            if (isPixivAsyncResultCurrent(requestedId, currentIllustId)) {
                loadingIllust = false
            }
        }
    }

    // 抽屉展开时异步加载画师关注态、同画师作品与相似推荐；成功后才进入 Loaded，失败可重试。
    LaunchedEffect(drawerVisible, illust?.id, drawerExtrasRetry) {
        val current = illust ?: return@LaunchedEffect
        if (!shouldStartPixivDrawerExtrasLoad(
                drawerVisible = drawerVisible,
                hasIllust = true,
                currentIllustId = currentIllustId,
                targetIllustId = current.id,
                state = drawerExtrasStatus,
            )
        ) {
            return@LaunchedEffect
        }
        drawerExtrasStatus = PixivDrawerExtrasLoadState.Loading
        drawerExtrasError = null
        var completed = false
        try {
            val artistDeferred = if (current.userId.isNotBlank()) {
                async { repository.fetchArtist(current.userId, page = 1) }
            } else {
                null
            }
            val relatedDeferred = async { repository.fetchRelated(current.id, page = 1) }
            val artistRes = artistDeferred?.await()
            val relatedRes = relatedDeferred.await()
            if (!isPixivAsyncResultCurrent(current.id, currentIllustId)) return@LaunchedEffect
            if (artistRes != null) {
                artistDetail = artistRes.user
                artistWorks = artistRes.illusts.filter { it.id != current.id }.take(10)
            } else {
                artistDetail = null
                artistWorks = emptyList()
            }
            relatedWorks = relatedRes.items.filter { it.id != current.id }.take(10)
            drawerExtrasStatus = PixivDrawerExtrasLoadState.Loaded
            completed = true
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            if (isPixivAsyncResultCurrent(current.id, currentIllustId)) {
                drawerExtrasStatus = PixivDrawerExtrasLoadState.Failed
                drawerExtrasError = t.message?.take(200)?.ifBlank { null }
            }
        } finally {
            if (!completed && isPixivAsyncResultCurrent(current.id, currentIllustId)) {
                drawerExtrasStatus = pixivDrawerExtrasStateAfterCancel(drawerExtrasStatus)
            }
        }
    }

    fun startDownload(targetIllust: PixivIllust, pageIndices: List<Int>?) {
        if (downloadJob?.isActive == true) return
        val total = pageIndices?.size ?: targetIllust.pages.size.coerceAtLeast(1)
        downloadProgress = PixivDownloadProgress(completedPages = 0, totalPages = total, currentFileName = "")
        downloadJob = coroutineScope.launch {
            val currentJob = coroutineContext[Job]
            try {
                val res = repository.downloadIllust(
                    illust = targetIllust,
                    pageIndices = pageIndices,
                    quality = config.imageQuality,
                    onProgress = { prog ->
                        if (downloadJob === currentJob) {
                            downloadProgress = prog
                        }
                    },
                )
                Toast.makeText(
                    appContext,
                    appContext.getString(R.string.pixiv_viewer_download_done, res.pageCount),
                    Toast.LENGTH_SHORT,
                ).show()
            } catch (_: CancellationException) {
                Toast.makeText(
                    appContext,
                    appContext.getString(R.string.pixiv_card_confirm_cancelled),
                    Toast.LENGTH_SHORT,
                ).show()
            } catch (t: Throwable) {
                Toast.makeText(
                    appContext,
                    t.message ?: appContext.getString(R.string.pixiv_viewer_download_failed),
                    Toast.LENGTH_SHORT,
                ).show()
            } finally {
                if (downloadJob === currentJob) {
                    downloadProgress = null
                    downloadJob = null
                }
            }
        }
    }

    fun toggleBookmark(targetIllust: PixivIllust) {
        if (bookmarkBusy) return
        val targetIllustId = targetIllust.id
        bookmarkBusy = true
        val targetAdd = !isBookmarked
        coroutineScope.launch {
            val res = try {
                runCatchingCancellable {
                    withContext(Dispatchers.IO) {
                        if (targetAdd) {
                            repository.addBookmark(targetIllustId, restrict = config.bookmarkRestrict)
                        } else {
                            repository.deleteBookmark(targetIllustId)
                        }
                    }
                }
            } finally {
                bookmarkBusy = false
            }
            res.fold(
                onSuccess = {
                    if (isPixivAsyncResultCurrent(targetIllustId, currentIllustId)) {
                        isBookmarked = targetAdd
                    }
                },
                onFailure = { err ->
                    if (isPixivAsyncResultCurrent(targetIllustId, currentIllustId)) {
                        Toast.makeText(
                            appContext,
                            err.message ?: appContext.getString(R.string.pixiv_viewer_bookmark_failed),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                },
            )
        }
    }

    fun toggleFollow(userId: String) {
        if (followBusy || userId.isBlank()) return
        val targetUserId = userId
        val currentlyFollowed = artistDetail?.isFollowed == true
        followBusy = true
        coroutineScope.launch {
            val res = try {
                runCatchingCancellable {
                    withContext(Dispatchers.IO) {
                        if (currentlyFollowed) {
                            repository.unfollowUser(targetUserId)
                        } else {
                            repository.followUser(targetUserId)
                        }
                    }
                }
            } finally {
                followBusy = false
            }
            res.fold(
                onSuccess = {
                    if (illust?.userId == targetUserId || artistDetail?.userId == targetUserId) {
                        artistDetail = artistDetail?.copy(isFollowed = !currentlyFollowed)
                    }
                },
                onFailure = { err ->
                    Toast.makeText(
                        appContext,
                        err.message ?: appContext.getString(R.string.pixiv_viewer_follow_failed),
                        Toast.LENGTH_SHORT,
                    ).show()
                },
            )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        val activeIllust = illust
        if (activeIllust == null) {
            PixivViewerLoadState(
                loading = loadingIllust,
                loadError = loadError,
                onRetry = { reloadNonce += 1 },
                onClose = onClose,
            )
        } else {
            key(activeIllust.id) {
                val pageCount = activeIllust.pages.size.coerceAtLeast(1)
                val safeStart = targetStartPage.coerceIn(0, pageCount - 1)
                val pagerState = rememberPagerState(
                    initialPage = safeStart,
                    pageCount = { pageCount },
                )
                var currentPageZoomed by remember { mutableStateOf(false) }

                LaunchedEffect(pagerState.currentPage) {
                    currentPageZoomed = false
                    if (targetStartPage != pagerState.currentPage) {
                        targetStartPage = pagerState.currentPage
                    }
                }

                HorizontalPager(
                    state = pagerState,
                    userScrollEnabled = !currentPageZoomed,
                    key = { idx -> "${activeIllust.id}_$idx" },
                    modifier = Modifier.fillMaxSize(),
                ) { pageIndex ->
                    val url = activeIllust.pageUrl(pageIndex, config.imageQuality)
                    val fallbackUrl = if (config.imageQuality == PixivImageQuality.ORIGINAL) {
                        activeIllust.pageUrl(pageIndex, PixivImageQuality.LARGE)
                    } else {
                        ""
                    }
                    ZoomablePixivPage(
                        imageUrl = url,
                        fallbackUrl = fallbackUrl,
                        repository = repository,
                        onZoomedChange = { zoomed ->
                            if (pagerState.currentPage == pageIndex) {
                                currentPageZoomed = zoomed
                            }
                        },
                        onSingleTap = {
                            if (drawerVisible) {
                                drawerVisible = false
                            } else {
                                chromeVisible = !chromeVisible
                            }
                        },
                    )
                }

                PixivViewerTopBar(
                    visible = chromeVisible,
                    illust = activeIllust,
                    pageCount = pageCount,
                    currentPage = pagerState.currentPage,
                    isBookmarked = isBookmarked,
                    bookmarkBusy = bookmarkBusy,
                    onClose = onClose,
                    onToggleBookmark = { toggleBookmark(activeIllust) },
                    modifier = Modifier.align(Alignment.TopCenter),
                )

                PixivViewerBottomBar(
                    visible = chromeVisible && !drawerVisible,
                    pageCount = pageCount,
                    downloadProgress = downloadProgress,
                    onCancelDownload = { downloadJob?.cancel() },
                    onDownloadPage = { startDownload(activeIllust, listOf(pagerState.currentPage)) },
                    onDownloadAll = { startDownload(activeIllust, null) },
                    onDownloadSingle = { startDownload(activeIllust, listOf(pagerState.currentPage)) },
                    onOpenInfo = { drawerVisible = true },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )

                // 可展开信息抽屉（收藏 / 关注 / 同画师作品 / 相似推荐 / 浏览器打开）
                AnimatedVisibility(
                    visible = drawerVisible,
                    enter = fadeIn() + slideInVertically { it },
                    exit = fadeOut() + slideOutVertically { it },
                    modifier = Modifier.align(Alignment.BottomCenter),
                ) {
                    PixivInfoDrawer(
                        illust = activeIllust,
                        isBookmarked = isBookmarked,
                        bookmarkBusy = bookmarkBusy,
                        artistDetail = artistDetail,
                        followBusy = followBusy,
                        artistWorks = artistWorks,
                        relatedWorks = relatedWorks,
                        extrasLoading = drawerExtrasStatus == PixivDrawerExtrasLoadState.Loading,
                        extrasError = drawerExtrasStatus == PixivDrawerExtrasLoadState.Failed,
                        extrasErrorMessage = drawerExtrasError,
                        repository = repository,
                        onClose = { drawerVisible = false },
                        onRetryExtras = { drawerExtrasRetry += 1 },
                        onToggleBookmark = { toggleBookmark(activeIllust) },
                        onToggleFollow = { toggleFollow(activeIllust.userId) },
                        onOpenInBrowser = {
                            runCatching {
                                val uri = Uri.parse("https://www.pixiv.net/artworks/${activeIllust.id}")
                                val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                appContext.startActivity(intent)
                            }
                        },
                        onSelectIllust = { nextId ->
                            drawerVisible = false
                            targetStartPage = 0
                            currentIllustId = nextId
                        },
                    )
                }
            }
        }
    }
}
