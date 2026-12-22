package io.github.qilaiwing.eta.ui.screens.manga

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.manga.MangaAlbumDetail
import io.github.qilaiwing.eta.agent.manga.MangaChapterBrief
import io.github.qilaiwing.eta.agent.manga.MangaChapterDetail
import io.github.qilaiwing.eta.agent.manga.MangaConfigStore
import io.github.qilaiwing.eta.agent.manga.MangaProgress
import io.github.qilaiwing.eta.agent.manga.MangaProgressStore
import io.github.qilaiwing.eta.agent.manga.MangaReadingMode
import io.github.qilaiwing.eta.agent.manga.MangaRuntime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal sealed interface MangaPageUiState {
    data object Idle : MangaPageUiState
    data object Loading : MangaPageUiState
    data class Ready(val bitmap: Bitmap) : MangaPageUiState
    data class Error(val message: String) : MangaPageUiState
}

@Immutable
internal data class MangaReaderUiState(
    val albumId: String = "",
    val albumTitle: String = "",
    val albumDetail: MangaAlbumDetail? = null,
    val chapters: List<MangaChapterBrief> = emptyList(),
    val currentChapterIndex: Int = 0,
    val currentChapter: MangaChapterDetail? = null,
    val isLoadingChapter: Boolean = true,
    val chapterError: String? = null,
    val pageStates: Map<Int, MangaPageUiState> = emptyMap(),
    val currentPageIndex: Int = 0,
    val readingMode: MangaReadingMode = MangaReadingMode.VERTICAL,
    val barsVisible: Boolean = true,
    val chapterDrawerVisible: Boolean = false,
    val workInfoSheetVisible: Boolean = false,
    val isLoadingWorkInfo: Boolean = false,
    val workInfoError: String? = null,
    val scrollRequestNonce: Int = 0,
    val requestedScrollPage: Int = 0,
) {
    val pageCount: Int
        get() = currentChapter?.images?.size ?: 0

    val activeChapterBrief: MangaChapterBrief?
        get() = chapters.getOrNull(currentChapterIndex)

    val hasPrevChapter: Boolean
        get() = currentChapterIndex > 0

    val hasNextChapter: Boolean
        get() = currentChapterIndex in 0 until (chapters.size - 1)
}

internal class MangaReaderViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application.applicationContext
    private val repository = MangaRuntime.get(appContext)
    private val progressIoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _uiState = MutableStateFlow(
        MangaReaderUiState(
            readingMode = MangaConfigStore.snapshot(appContext).readingModeEnum,
        ),
    )
    val uiState: StateFlow<MangaReaderUiState> = _uiState.asStateFlow()

    private var initialized = false
    private var loadChapterJob: Job? = null
    private var workInfoJob: Job? = null
    private var progressDebounceJob: Job? = null
    private var prefetchDebounceJob: Job? = null
    private val activePageJobs = HashMap<Int, Job>()

    fun initialize(
        albumId: String,
        albumTitle: String,
        initialChapterId: String,
        initialChapterSort: Int,
        initialPageIndex: Int,
        initialChapters: List<MangaChapterBrief>,
        expectedChapterCount: Int = 0,
        initialAlbumDetail: MangaAlbumDetail? = null,
    ) {
        if (initialized) return
        initialized = true

        val saved = MangaProgressStore.get(appContext, albumId)
        val startChapterId = initialChapterId.ifBlank { saved?.chapterId ?: albumId }
        val startChapterSort = if (initialChapterId.isNotBlank()) {
            initialChapterSort
        } else {
            saved?.chapterIndex ?: initialChapterSort
        }
        val startPage = if (initialPageIndex >= 0) {
            initialPageIndex
        } else if (saved != null && saved.chapterId == startChapterId) {
            saved.pageIndex
        } else {
            0
        }

        val resolvedChapters = if (initialChapters.isNotEmpty()) {
            initialChapters
        } else {
            initialAlbumDetail?.chapters.orEmpty()
        }

        _uiState.update {
            it.copy(
                albumId = albumId,
                albumTitle = albumTitle.ifBlank { initialAlbumDetail?.title.orEmpty() },
                albumDetail = initialAlbumDetail,
                chapters = resolvedChapters,
                currentPageIndex = startPage.coerceAtLeast(0),
                readingMode = MangaConfigStore.snapshot(appContext).readingModeEnum,
            )
        }

        loadAlbumAndChapter(
            albumId = albumId,
            targetChapterId = startChapterId,
            targetChapterSort = startChapterSort,
            targetPageIndex = startPage,
            expectedChapterCount = expectedChapterCount,
        )
    }

    fun toggleBars() {
        _uiState.update { it.copy(barsVisible = !it.barsVisible) }
    }

    fun setBarsVisible(visible: Boolean) {
        _uiState.update { it.copy(barsVisible = visible) }
    }

    fun setChapterDrawerVisible(visible: Boolean) {
        _uiState.update {
            it.copy(
                chapterDrawerVisible = visible,
                workInfoSheetVisible = if (visible) false else it.workInfoSheetVisible,
                barsVisible = if (visible) true else it.barsVisible,
            )
        }
    }

    fun setWorkInfoSheetVisible(visible: Boolean) {
        _uiState.update {
            it.copy(
                workInfoSheetVisible = visible,
                chapterDrawerVisible = if (visible) false else it.chapterDrawerVisible,
                barsVisible = if (visible) true else it.barsVisible,
            )
        }
        if (visible) {
            val cur = _uiState.value
            if (cur.albumDetail == null && !cur.isLoadingWorkInfo && cur.albumId.isNotBlank()) {
                loadWorkInfo(forceRefresh = false)
            }
        }
    }

    fun retryWorkInfo() {
        if (_uiState.value.albumId.isNotBlank()) {
            loadWorkInfo(forceRefresh = true)
        }
    }

    private fun loadWorkInfo(forceRefresh: Boolean) {
        val albumId = _uiState.value.albumId.trim()
        if (albumId.isEmpty()) return
        workInfoJob?.cancel()
        _uiState.update { it.copy(isLoadingWorkInfo = true, workInfoError = null) }
        workInfoJob = viewModelScope.launch {
            try {
                val detail = if (forceRefresh) {
                    repository.refreshAlbum(albumId)
                } else {
                    repository.fetchAlbum(albumId)
                }
                _uiState.update { cur ->
                    val currentChapterId = cur.currentChapter?.chapterId
                        ?: cur.chapters.getOrNull(cur.currentChapterIndex)?.chapterId
                    val (mergedChapters, nextChapterIndex) = mergeWorkInfoChapters(
                        currentChapters = cur.chapters,
                        currentChapterIndex = cur.currentChapterIndex,
                        currentChapterId = currentChapterId,
                        detailChapters = detail.chapters,
                        forceRefresh = forceRefresh,
                    )
                    cur.copy(
                        albumDetail = detail,
                        albumTitle = cur.albumTitle.ifBlank { detail.title },
                        chapters = mergedChapters,
                        currentChapterIndex = nextChapterIndex,
                        isLoadingWorkInfo = false,
                        workInfoError = null,
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update { cur ->
                    cur.copy(
                        isLoadingWorkInfo = false,
                        workInfoError = t.message?.take(240)?.ifBlank { null }
                            ?: appContext.getString(R.string.manga_reader_work_info_failed),
                    )
                }
            }
        }
    }

    fun cycleReadingMode() {
        val next = when (_uiState.value.readingMode) {
            MangaReadingMode.VERTICAL -> MangaReadingMode.LTR
            MangaReadingMode.LTR -> MangaReadingMode.RTL
            MangaReadingMode.RTL -> MangaReadingMode.VERTICAL
        }
        setReadingMode(next)
    }

    fun setReadingMode(mode: MangaReadingMode) {
        _uiState.update { cur ->
            cur.copy(
                readingMode = mode,
                requestedScrollPage = cur.currentPageIndex,
                scrollRequestNonce = cur.scrollRequestNonce + 1,
            )
        }
        MangaConfigStore.update(appContext) { it.copy(defaultReadingMode = mode.wireValue) }
    }

    fun onPageFocused(pageIndex: Int) {
        val cur = _uiState.value
        val total = cur.pageCount
        if (total <= 0) return
        val clamped = pageIndex.coerceIn(0, total - 1)
        if (cur.currentPageIndex != clamped) {
            _uiState.update { it.copy(currentPageIndex = clamped) }
            scheduleProgressSave()
        }
        prunePagesAround(clamped)
        cur.currentChapter?.let { chapter ->
            schedulePrefetchAround(chapter, clamped)
        }
    }

    fun jumpToPage(pageIndex: Int) {
        val cur = _uiState.value
        val total = cur.pageCount
        if (total <= 0) return
        val clamped = pageIndex.coerceIn(0, total - 1)
        _uiState.update {
            it.copy(
                currentPageIndex = clamped,
                requestedScrollPage = clamped,
                scrollRequestNonce = it.scrollRequestNonce + 1,
            )
        }
        prunePagesAround(clamped)
        scheduleProgressSave()
        cur.currentChapter?.let { chapter ->
            ensurePageLoaded(clamped)
            schedulePrefetchAround(chapter, clamped)
        }
    }

    /**
     * 裁剪窗口外的页面状态与加载协程，防止长章节在 `pageStates` 中强引用整话所有 Bitmap 导致 OOM。
     */
    internal fun prunePagesAround(center: Int, radius: Int = PAGE_WINDOW_RADIUS) {
        prunePageJobs(activePageJobs, center, radius).forEach { it.cancel() }
        _uiState.update { state ->
            val pruned = prunePageStateMap(state.pageStates, center, radius)
            if (pruned.size == state.pageStates.size) state else state.copy(pageStates = pruned)
        }
    }

    fun ensurePageLoaded(pageIndex: Int, forceReload: Boolean = false) {
        val chapter = _uiState.value.currentChapter ?: return
        if (pageIndex !in chapter.images.indices) return
        val existingState = _uiState.value.pageStates[pageIndex]
        if (!forceReload && (existingState is MangaPageUiState.Ready || existingState is MangaPageUiState.Loading)) {
            return
        }
        activePageJobs[pageIndex]?.cancel()
        _uiState.update { state ->
            state.copy(pageStates = state.pageStates + (pageIndex to MangaPageUiState.Loading))
        }
        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try {
                val bmp = repository.loadPage(
                    chapter = chapter,
                    pageIndex = pageIndex,
                    forceReload = forceReload,
                )
                if (_uiState.value.currentChapter?.chapterId == chapter.chapterId) {
                    _uiState.update { state ->
                        val nextStates = state.pageStates + (pageIndex to MangaPageUiState.Ready(bmp))
                        state.copy(
                            pageStates = prunePageStateMap(nextStates, state.currentPageIndex, PAGE_WINDOW_RADIUS),
                        )
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                if (_uiState.value.currentChapter?.chapterId == chapter.chapterId) {
                    _uiState.update { state ->
                        state.copy(
                            pageStates = state.pageStates + (
                                pageIndex to MangaPageUiState.Error((t.message ?: "加载失败").take(200))
                            ),
                        )
                    }
                }
            } finally {
                val finishedJob = currentCoroutineContext()[Job]
                if (finishedJob != null) {
                    removePageJobIfCurrent(activePageJobs, pageIndex, finishedJob)
                }
            }
        }
        activePageJobs[pageIndex] = job
        job.start()
    }

    fun reloadCurrentPage() {
        val idx = _uiState.value.currentPageIndex
        ensurePageLoaded(idx, forceReload = true)
    }

    fun retryChapter() {
        val state = _uiState.value
        val targetBrief = state.chapters.getOrNull(state.currentChapterIndex)
        val cid = targetBrief?.chapterId ?: state.currentChapter?.chapterId ?: state.albumId
        loadChapterInternal(
            chapterId = cid,
            chapterIndexInList = state.currentChapterIndex.coerceAtLeast(0),
            targetPageIndex = state.currentPageIndex,
            forceRefresh = true,
        )
    }

    fun switchToChapter(index: Int) {
        val chapters = _uiState.value.chapters
        if (index !in chapters.indices) return
        val target = chapters[index]
        _uiState.update { it.copy(chapterDrawerVisible = false) }
        loadChapterInternal(
            chapterId = target.chapterId,
            chapterIndexInList = index,
            targetPageIndex = 0,
            forceRefresh = false,
        )
    }

    fun goPrevChapter(): Boolean {
        val prev = _uiState.value.currentChapterIndex - 1
        if (prev < 0) return false
        switchToChapter(prev)
        return true
    }

    fun goNextChapter(): Boolean {
        val next = _uiState.value.currentChapterIndex + 1
        if (next >= _uiState.value.chapters.size) return false
        switchToChapter(next)
        return true
    }

    /**
     * 在 `onStop` / `onCleared` 时非阻塞落盘进度（主线程更新内存态并交由 IO 线程持久化，避免同步 `commit()` 引发 ANR）。
     */
    fun flushProgressAsync() {
        progressDebounceJob?.cancel()
        val snapshot = buildCurrentProgress() ?: return
        progressIoScope.launch {
            MangaProgressStore.save(
                context = appContext,
                progress = snapshot,
                commitSync = false,
            )
        }
    }

    override fun onCleared() {
        flushProgressAsync()
        workInfoJob?.cancel()
        cancelChapterJobs()
        super.onCleared()
    }

    private fun loadAlbumAndChapter(
        albumId: String,
        targetChapterId: String,
        targetChapterSort: Int,
        targetPageIndex: Int,
        expectedChapterCount: Int,
    ) {
        cancelChapterJobs()
        _uiState.update { it.copy(isLoadingChapter = true, chapterError = null) }
        loadChapterJob = viewModelScope.launch {
            try {
                var chapters = _uiState.value.chapters
                var albumTitle = _uiState.value.albumTitle
                val missingTargetInInitial = targetChapterId.isNotBlank() &&
                    chapters.none { it.chapterId == targetChapterId }
                val chaptersIncomplete = chapters.isEmpty() ||
                    albumTitle.isBlank() ||
                    missingTargetInInitial ||
                    (expectedChapterCount > 0 && chapters.size < expectedChapterCount)

                var loadedAlbumDetail = _uiState.value.albumDetail
                if (chaptersIncomplete) {
                    val album = runCatching { repository.fetchAlbum(albumId) }.getOrNull()
                    if (album != null) {
                        loadedAlbumDetail = album
                        if (album.chapters.isNotEmpty()) {
                            chapters = album.chapters
                        }
                        if (albumTitle.isBlank()) albumTitle = album.title
                    }
                }
                if (chapters.isEmpty()) {
                    chapters = listOf(
                        MangaChapterBrief(
                            chapterId = targetChapterId.ifBlank { albumId },
                            title = "第${targetChapterSort.coerceAtLeast(1)}话",
                            sort = targetChapterSort.coerceAtLeast(1),
                        ),
                    )
                } else if (targetChapterId.isNotBlank() && chapters.none { it.chapterId == targetChapterId }) {
                    // 兜底：若 album 补拉失败且目标章不在裁剪列表中，临时加入以确保能打开用户指定的断点章
                    chapters = (
                        chapters + MangaChapterBrief(
                            chapterId = targetChapterId,
                            title = "第${targetChapterSort.coerceAtLeast(1)}话",
                            sort = targetChapterSort.coerceAtLeast(1),
                        )
                        ).sortedBy { it.sort }.distinctBy { it.chapterId }
                }

                val resolvedIdx = chapters.indexOfFirst { it.chapterId == targetChapterId }
                    .takeIf { it >= 0 }
                    ?: chapters.indexOfFirst { it.sort == targetChapterSort }.takeIf { it >= 0 }
                    ?: 0
                val resolvedChapter = chapters[resolvedIdx]
                _uiState.update {
                    it.copy(
                        albumTitle = albumTitle,
                        albumDetail = loadedAlbumDetail ?: it.albumDetail,
                        chapters = chapters,
                        currentChapterIndex = resolvedIdx,
                    )
                }
                fetchAndBindChapter(
                    chapterId = resolvedChapter.chapterId,
                    chapterIndexInList = resolvedIdx,
                    targetPageIndex = targetPageIndex,
                    forceRefresh = false,
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isLoadingChapter = false,
                        chapterError = (t.message ?: "章节加载失败，请检查网络或代理设置").take(300),
                    )
                }
            }
        }
    }

    private fun loadChapterInternal(
        chapterId: String,
        chapterIndexInList: Int,
        targetPageIndex: Int,
        forceRefresh: Boolean,
    ) {
        cancelChapterJobs()
        _uiState.update {
            it.copy(
                currentChapterIndex = chapterIndexInList.coerceIn(0, it.chapters.lastIndex.coerceAtLeast(0)),
                isLoadingChapter = true,
                chapterError = null,
                pageStates = emptyMap(),
                currentPageIndex = targetPageIndex.coerceAtLeast(0),
            )
        }
        loadChapterJob = viewModelScope.launch {
            try {
                fetchAndBindChapter(
                    chapterId = chapterId,
                    chapterIndexInList = chapterIndexInList,
                    targetPageIndex = targetPageIndex,
                    forceRefresh = forceRefresh,
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isLoadingChapter = false,
                        chapterError = (t.message ?: "章节加载失败，请检查网络或代理设置").take(300),
                    )
                }
            }
        }
    }

    private suspend fun fetchAndBindChapter(
        chapterId: String,
        chapterIndexInList: Int,
        targetPageIndex: Int,
        forceRefresh: Boolean,
    ) {
        val albumId = _uiState.value.albumId
        val detail = if (forceRefresh) {
            repository.refreshChapter(chapterId, albumId)
        } else {
            repository.fetchChapter(chapterId, albumId)
        }
        val mergedChapters = if (detail.series.isNotEmpty() &&
            (forceRefresh || detail.series.size > _uiState.value.chapters.size)
        ) {
            detail.series
        } else {
            _uiState.value.chapters
        }
        val maxIdx = mergedChapters.lastIndex.coerceAtLeast(0)
        val finalIdx = mergedChapters.indexOfFirst { it.chapterId == detail.chapterId }
            .takeIf { it >= 0 }
            ?: chapterIndexInList.coerceIn(0, maxIdx)
        val clampedPage = if (detail.images.isNotEmpty()) {
            targetPageIndex.coerceIn(0, detail.images.lastIndex)
        } else {
            0
        }
        _uiState.update { cur ->
            cur.copy(
                albumTitle = cur.albumTitle.ifBlank { detail.title },
                chapters = mergedChapters,
                currentChapterIndex = finalIdx,
                currentChapter = detail,
                isLoadingChapter = false,
                chapterError = null,
                pageStates = emptyMap(),
                currentPageIndex = clampedPage,
                requestedScrollPage = clampedPage,
                scrollRequestNonce = cur.scrollRequestNonce + 1,
            )
        }
        prunePagesAround(clampedPage)
        saveProgressNow()
        if (detail.images.isNotEmpty()) {
            ensurePageLoaded(clampedPage)
            schedulePrefetchAround(detail, clampedPage, immediate = true)
        }
    }

    private fun schedulePrefetchAround(
        chapter: MangaChapterDetail,
        centerIndex: Int,
        immediate: Boolean = false,
    ) {
        prefetchDebounceJob?.cancel()
        if (immediate) {
            repository.prefetchAround(chapter, centerIndex)
            return
        }
        prefetchDebounceJob = viewModelScope.launch {
            delay(PREFETCH_DEBOUNCE_MS)
            if (_uiState.value.currentChapter?.chapterId == chapter.chapterId) {
                repository.prefetchAround(chapter, centerIndex)
            }
        }
    }

    private fun scheduleProgressSave() {
        progressDebounceJob?.cancel()
        progressDebounceJob = viewModelScope.launch {
            delay(PROGRESS_DEBOUNCE_MS)
            saveProgressNow()
        }
    }

    private fun saveProgressNow() {
        val progress = buildCurrentProgress() ?: return
        MangaProgressStore.save(
            context = appContext,
            progress = progress,
            commitSync = false,
        )
    }

    private fun buildCurrentProgress(): MangaProgress? {
        val state = _uiState.value
        val chapter = state.currentChapter ?: return null
        if (state.albumId.isBlank()) return null
        val brief = state.chapters.getOrNull(state.currentChapterIndex)
        return MangaProgress(
            albumId = state.albumId,
            chapterId = chapter.chapterId,
            chapterIndex = brief?.sort ?: (state.currentChapterIndex + 1),
            chapterTitle = brief?.title ?: chapter.title,
            pageIndex = state.currentPageIndex,
            pageCount = chapter.images.size,
            updatedAt = System.currentTimeMillis(),
        )
    }

    private fun cancelChapterJobs() {
        loadChapterJob?.cancel()
        loadChapterJob = null
        prefetchDebounceJob?.cancel()
        prefetchDebounceJob = null
        activePageJobs.values.forEach { it.cancel() }
        activePageJobs.clear()
        repository.cancelPrefetch()
    }

    companion object {
        const val PAGE_WINDOW_RADIUS = 2
        private const val PROGRESS_DEBOUNCE_MS = 400L
        private const val PREFETCH_DEBOUNCE_MS = 180L

        internal fun prunePageStateMap(
            states: Map<Int, MangaPageUiState>,
            center: Int,
            radius: Int = PAGE_WINDOW_RADIUS,
        ): Map<Int, MangaPageUiState> {
            if (states.isEmpty()) return states
            val minIdx = center - radius
            val maxIdx = center + radius
            if (states.keys.all { it in minIdx..maxIdx }) return states
            return states.filterKeys { it in minIdx..maxIdx }
        }

        internal fun prunePageJobs(
            activeJobs: MutableMap<Int, Job>,
            center: Int,
            radius: Int = PAGE_WINDOW_RADIUS,
        ): List<Job> {
            if (activeJobs.isEmpty()) return emptyList()
            val window = (center - radius)..(center + radius)
            val staleKeys = activeJobs.keys.filter { it !in window }
            return staleKeys.mapNotNull { idx -> activeJobs.remove(idx) }
        }

        internal fun removePageJobIfCurrent(
            activeJobs: MutableMap<Int, Job>,
            pageIndex: Int,
            finishedJob: Job,
        ) {
            activeJobs.remove(pageIndex, finishedJob)
        }

        internal fun mergeWorkInfoChapters(
            currentChapters: List<MangaChapterBrief>,
            currentChapterIndex: Int,
            currentChapterId: String?,
            detailChapters: List<MangaChapterBrief>,
            forceRefresh: Boolean,
        ): Pair<List<MangaChapterBrief>, Int> {
            val mergedChapters = if (forceRefresh || detailChapters.size > currentChapters.size) {
                detailChapters
            } else {
                currentChapters
            }
            val matchedIndex = if (mergedChapters !== currentChapters && currentChapterId != null) {
                mergedChapters.indexOfFirst { it.chapterId == currentChapterId }
            } else {
                -1
            }
            val nextChapterIndex = when {
                mergedChapters.isEmpty() -> 0
                matchedIndex >= 0 -> matchedIndex
                else -> currentChapterIndex.coerceIn(0, mergedChapters.lastIndex)
            }
            return mergedChapters to nextChapterIndex
        }
    }
}
