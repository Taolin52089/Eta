package io.github.qilaiwing.eta.ui.components.chat

import androidx.collection.LruCache
import androidx.compose.runtime.Immutable
import io.github.qilaiwing.eta.agent.manga.MangaActivityPayload
import io.github.qilaiwing.eta.agent.manga.MangaBatchResult
import io.github.qilaiwing.eta.agent.manga.MangaErrorCode
import io.github.qilaiwing.eta.agent.manga.MangaException
import io.github.qilaiwing.eta.agent.manga.MangaFolderBrief
import io.github.qilaiwing.eta.agent.manga.MangaPagingMeta
import io.github.qilaiwing.eta.agent.manga.MangaSearchItem
import io.github.qilaiwing.eta.agent.pixiv.PixivActivityPayload
import io.github.qilaiwing.eta.agent.pixiv.PixivBatchResult
import io.github.qilaiwing.eta.agent.pixiv.PixivCardIllust
import io.github.qilaiwing.eta.agent.pixiv.PixivPagingMeta
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal enum class DimensionCardModule {
    MANGA,
    PIXIV,
}

@Immutable
internal data class DimensionDeckUiState(
    val currentIndex: Int = 0,
    val batchIndex: Int = 1,
)

@Immutable
internal data class MangaSearchCardState(
    val pagingMeta: MangaPagingMeta?,
    val batchItems: List<MangaSearchItem>,
    val totalCount: Int,
    val batchLoading: Boolean = false,
    val batchError: String? = null,
    val failedBatch: Int = 1,
)

@Immutable
internal data class MangaFavoritesCardState(
    val currentFolderId: String,
    val pagingMeta: MangaPagingMeta?,
    val currentPage: Int,
    val totalCount: Int,
    val folders: List<MangaFolderBrief>,
    val items: List<MangaSearchItem>,
    val loadingList: Boolean = false,
    val listError: String? = null,
    val listAuthRequired: Boolean = false,
    val failedBatch: Int = 1,
    val failedFolderId: String? = null,
)

@Immutable
internal data class MangaDetailUiState(
    val descExpanded: Boolean = false,
    val inlineChaptersExpanded: Boolean = false,
)

@Immutable
internal data class PixivGridCardState(
    val pagingMeta: PixivPagingMeta?,
    val batchItems: List<PixivCardIllust>,
    val hiddenR18Count: Int,
    val batchLoading: Boolean = false,
    val batchError: String? = null,
    val failedBatch: Int = 1,
)

internal data class MangaFavoritesFolderLoadResult(
    val folderId: String,
    val page: Int,
    val total: Int,
    val items: List<MangaSearchItem>,
    val folders: List<MangaFolderBrief>,
    val paging: MangaPagingMeta,
)

/**
 * 异次元（JM & Pixiv）聊天卡片进程内内存态仓库：
 * - 依托线程安全的 [androidx.collection.LruCache]（默认 120 项上限），在 `LazyColumn` 滚屏销毁后保留牌堆索引、
 *   两级翻页批次、收藏夹切换态、JM 详情态及详情折叠态；
 * - 翻页与详情加载任务挂在独立 [scope]，`LazyColumn` item 离屏不中断请求，回滚即见最新结果；
 * - 账号登出时按模块同步递增 `sessionEpoch`、取消在途任务并清空对应模块缓存，杜绝跨账号收藏/R-18 态串号。
 */
internal class DimensionCardStateStoreInstance(
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    maxEntries: Int = DEFAULT_MAX_ENTRIES,
) {
    private class DeckUiEntry(
        @Volatile var module: DimensionCardModule?,
        val state: MutableStateFlow<DimensionDeckUiState>,
        val readOnlyState: StateFlow<DimensionDeckUiState> = state.asStateFlow(),
    )

    private class MangaSearchEntry(
        val state: MutableStateFlow<MangaSearchCardState>,
        val readOnlyState: StateFlow<MangaSearchCardState> = state.asStateFlow(),
        var batchJob: Job? = null,
    )

    private class MangaFavoritesEntry(
        val state: MutableStateFlow<MangaFavoritesCardState>,
        val readOnlyState: StateFlow<MangaFavoritesCardState> = state.asStateFlow(),
        var listJob: Job? = null,
    )

    private class MangaDetailUiEntry(
        val state: MutableStateFlow<MangaDetailUiState>,
        val readOnlyState: StateFlow<MangaDetailUiState> = state.asStateFlow(),
    )

    private class PixivGridEntry(
        val state: MutableStateFlow<PixivGridCardState>,
        val readOnlyState: StateFlow<PixivGridCardState> = state.asStateFlow(),
        var batchJob: Job? = null,
    )

    private val lock = Any()
    private val safeMaxEntries = maxEntries.coerceAtLeast(1)

    private val deckUiCache = LruCache<String, DeckUiEntry>(safeMaxEntries)
    private val mangaSearchCache = LruCache<String, MangaSearchEntry>(safeMaxEntries)
    private val mangaFavoritesCache = LruCache<String, MangaFavoritesEntry>(safeMaxEntries)
    private val mangaDetailUiCache = LruCache<String, MangaDetailUiEntry>(safeMaxEntries)
    private val pixivGridCache = LruCache<String, PixivGridEntry>(safeMaxEntries)

    private val _mangaEpoch = MutableStateFlow(0L)
    val mangaEpoch: StateFlow<Long> = _mangaEpoch.asStateFlow()

    private val _pixivEpoch = MutableStateFlow(0L)
    val pixivEpoch: StateFlow<Long> = _pixivEpoch.asStateFlow()

    fun currentMangaEpoch(): Long = _mangaEpoch.value

    fun currentPixivEpoch(): Long = _pixivEpoch.value

    fun favoritesDeckKey(messageId: String, folderId: String): String =
        "${messageId}_fav_${folderId.ifBlank { "0" }}"

    fun mangaPayloadKey(messageId: String, payload: MangaActivityPayload): String {
        val sig = buildString {
            append(payload.action)
            append('|').append(payload.query)
            append('|').append(payload.scope)
            append('|').append(payload.category)
            append('|').append(payload.timeRange)
            append('|').append(payload.order)
            append('|').append(payload.selectedFolderId)
            append('|').append(payload.page)
            append('|').append(payload.total)
            append('|').append(payload.items.size)
            append('|').append(payload.items.firstOrNull()?.albumId.orEmpty())
            append('|').append(payload.items.lastOrNull()?.albumId.orEmpty())
            append('|').append(payload.paging?.baseApiPage ?: 0)
            append('|').append(payload.paging?.batchIndex ?: 0)
            append('|').append(payload.hashCode())
        }
        return "$messageId|$sig"
    }

    fun pixivPayloadKey(messageId: String, payload: PixivActivityPayload): String {
        val sig = buildString {
            append(payload.action)
            append('|').append(payload.query)
            append('|').append(payload.mode)
            append('|').append(payload.date)
            append('|').append(payload.sort)
            append('|').append(payload.restrict)
            append('|').append(payload.tag)
            append('|').append(payload.page)
            append('|').append(payload.total)
            append('|').append(payload.items.size)
            append('|').append(payload.items.firstOrNull()?.id.orEmpty())
            append('|').append(payload.items.lastOrNull()?.id.orEmpty())
            append('|').append(payload.paging?.baseApiPage ?: 0)
            append('|').append(payload.paging?.batchIndex ?: 0)
            append('|').append(payload.hashCode())
        }
        return "$messageId|$sig"
    }

    fun observeDeckUiState(
        deckKey: String,
        batchIndex: Int,
        itemCount: Int,
        module: DimensionCardModule? = null,
    ): StateFlow<DimensionDeckUiState> {
        synchronized(lock) {
            return getOrCreateDeckEntryLocked(
                deckKey = deckKey,
                batchIndex = batchIndex,
                itemCount = itemCount,
                module = module,
            ).readOnlyState
        }
    }

    fun syncDeckUiState(
        deckKey: String,
        batchIndex: Int,
        itemCount: Int,
        module: DimensionCardModule? = null,
    ) {
        synchronized(lock) {
            getOrCreateDeckEntryLocked(
                deckKey = deckKey,
                batchIndex = batchIndex,
                itemCount = itemCount,
                module = module,
            )
        }
    }

    fun updateDeckIndex(
        deckKey: String,
        index: Int,
        batchIndex: Int,
        module: DimensionCardModule? = null,
    ) {
        synchronized(lock) {
            val entry = getOrCreateDeckEntryLocked(
                deckKey = deckKey,
                batchIndex = batchIndex,
                itemCount = Int.MAX_VALUE,
                module = module,
            )
            entry.state.value = entry.state.value.copy(
                currentIndex = index.coerceAtLeast(0),
                batchIndex = batchIndex,
            )
        }
    }

    fun observeMangaSearchState(
        storeKey: String,
        payload: MangaActivityPayload,
    ): StateFlow<MangaSearchCardState> {
        synchronized(lock) {
            return getOrCreateMangaSearchEntryLocked(storeKey, payload).readOnlyState
        }
    }

    fun loadMangaSearchBatch(
        storeKey: String,
        deckKey: String,
        payload: MangaActivityPayload,
        targetBatch: Int,
        errorFallback: String,
        loader: suspend (MangaPagingMeta, Int) -> MangaBatchResult,
        preloadCover: suspend (String) -> Unit = {},
    ): Job? {
        val entry: MangaSearchEntry
        val meta: MangaPagingMeta
        val launchEpoch: Long
        val prevJob: Job?
        val safeTarget = targetBatch.coerceAtLeast(1)

        synchronized(lock) {
            entry = getOrCreateMangaSearchEntryLocked(storeKey, payload)
            meta = entry.state.value.pagingMeta ?: return null
            launchEpoch = _mangaEpoch.value
            prevJob = entry.batchJob
            entry.state.value = entry.state.value.copy(
                batchLoading = true,
                batchError = null,
                failedBatch = safeTarget,
            )
        }
        prevJob?.cancel()

        var createdJob: Job? = null
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val res = loader(meta, safeTarget)
                val shouldPreload = synchronized(lock) {
                    if (launchEpoch == _mangaEpoch.value && entry.batchJob === createdJob) {
                        val cur = entry.state.value
                        entry.state.value = cur.copy(
                            batchItems = res.items,
                            pagingMeta = res.paging,
                            totalCount = if (res.paging.total > 0) res.paging.total else cur.totalCount,
                            batchLoading = false,
                            batchError = null,
                        )
                        resetDeckIndexLocked(
                            deckKey = deckKey,
                            batchIndex = res.paging.batchIndex,
                            module = DimensionCardModule.MANGA,
                        )
                        true
                    } else {
                        false
                    }
                }
                if (shouldPreload) {
                    preloadCoversAsync(res.items.take(PRELOAD_COVER_COUNT).map { it.albumId }, launchEpoch, DimensionCardModule.MANGA, preloadCover)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                synchronized(lock) {
                    if (launchEpoch == _mangaEpoch.value && entry.batchJob === createdJob) {
                        entry.state.value = entry.state.value.copy(
                            batchLoading = false,
                            batchError = t.message ?: errorFallback,
                        )
                    }
                }
            } finally {
                synchronized(lock) {
                    if (entry.batchJob === createdJob) {
                        entry.batchJob = null
                        if (launchEpoch == _mangaEpoch.value && entry.state.value.batchLoading) {
                            entry.state.value = entry.state.value.copy(batchLoading = false)
                        }
                    }
                }
            }
        }
        createdJob = job
        val startJob = synchronized(lock) {
            if (launchEpoch != _mangaEpoch.value) {
                false
            } else {
                entry.batchJob = job
                true
            }
        }
        if (startJob) {
            job.start()
            return job
        } else {
            job.cancel()
            return null
        }
    }

    fun observeMangaFavoritesState(
        storeKey: String,
        payload: MangaActivityPayload,
    ): StateFlow<MangaFavoritesCardState> {
        synchronized(lock) {
            return getOrCreateMangaFavoritesEntryLocked(storeKey, payload).readOnlyState
        }
    }

    fun loadMangaFavoritesFolder(
        storeKey: String,
        messageId: String,
        payload: MangaActivityPayload,
        targetFolderId: String,
        errorFallback: String,
        loader: suspend (String) -> MangaFavoritesFolderLoadResult,
        preloadCover: suspend (String) -> Unit = {},
    ): Job? {
        val entry: MangaFavoritesEntry
        val launchEpoch: Long
        val prevJob: Job?

        synchronized(lock) {
            entry = getOrCreateMangaFavoritesEntryLocked(storeKey, payload)
            launchEpoch = _mangaEpoch.value
            prevJob = entry.listJob
            entry.state.value = entry.state.value.copy(
                loadingList = true,
                listError = null,
                listAuthRequired = false,
                failedBatch = 1,
                failedFolderId = targetFolderId,
            )
        }
        prevJob?.cancel()

        var createdJob: Job? = null
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val res = loader(targetFolderId)
                val shouldPreload = synchronized(lock) {
                    if (launchEpoch == _mangaEpoch.value && entry.listJob === createdJob) {
                        val cur = entry.state.value
                        val nextItems = res.items.take(MangaPagingMeta.DEFAULT_BATCH_SIZE)
                        entry.state.value = cur.copy(
                            currentFolderId = res.folderId,
                            currentPage = res.page,
                            totalCount = res.total,
                            pagingMeta = res.paging,
                            folders = if (res.folders.isNotEmpty()) res.folders else cur.folders,
                            items = nextItems,
                            loadingList = false,
                            listError = null,
                            listAuthRequired = false,
                            failedFolderId = null,
                        )
                        resetDeckIndexLocked(
                            deckKey = favoritesDeckKey(messageId, res.folderId),
                            batchIndex = res.paging.batchIndex,
                            module = DimensionCardModule.MANGA,
                        )
                        nextItems
                    } else {
                        null
                    }
                }
                if (shouldPreload != null) {
                    preloadCoversAsync(shouldPreload.take(PRELOAD_COVER_COUNT).map { it.albumId }, launchEpoch, DimensionCardModule.MANGA, preloadCover)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: MangaException) {
                synchronized(lock) {
                    if (launchEpoch == _mangaEpoch.value && entry.listJob === createdJob) {
                        entry.state.value = entry.state.value.copy(
                            loadingList = false,
                            listAuthRequired = e.code == MangaErrorCode.AUTH_REQUIRED,
                            listError = e.message,
                        )
                    }
                }
            } catch (t: Throwable) {
                synchronized(lock) {
                    if (launchEpoch == _mangaEpoch.value && entry.listJob === createdJob) {
                        entry.state.value = entry.state.value.copy(
                            loadingList = false,
                            listError = t.message ?: errorFallback,
                        )
                    }
                }
            } finally {
                synchronized(lock) {
                    if (entry.listJob === createdJob) {
                        entry.listJob = null
                        if (launchEpoch == _mangaEpoch.value && entry.state.value.loadingList) {
                            entry.state.value = entry.state.value.copy(loadingList = false)
                        }
                    }
                }
            }
        }
        createdJob = job
        val startJob = synchronized(lock) {
            if (launchEpoch != _mangaEpoch.value) {
                false
            } else {
                entry.listJob = job
                true
            }
        }
        if (startJob) {
            job.start()
            return job
        } else {
            job.cancel()
            return null
        }
    }

    fun loadMangaFavoritesBatch(
        storeKey: String,
        messageId: String,
        payload: MangaActivityPayload,
        targetBatch: Int,
        errorFallback: String,
        loader: suspend (MangaPagingMeta, Int) -> MangaBatchResult,
        preloadCover: suspend (String) -> Unit = {},
    ): Job? {
        val entry: MangaFavoritesEntry
        val meta: MangaPagingMeta
        val launchEpoch: Long
        val prevJob: Job?
        val safeTarget = targetBatch.coerceAtLeast(1)

        synchronized(lock) {
            entry = getOrCreateMangaFavoritesEntryLocked(storeKey, payload)
            meta = entry.state.value.pagingMeta ?: return null
            launchEpoch = _mangaEpoch.value
            prevJob = entry.listJob
            entry.state.value = entry.state.value.copy(
                loadingList = true,
                listError = null,
                listAuthRequired = false,
                failedBatch = safeTarget,
                failedFolderId = null,
            )
        }
        prevJob?.cancel()

        var createdJob: Job? = null
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val res = loader(meta, safeTarget)
                val shouldPreload = synchronized(lock) {
                    if (launchEpoch == _mangaEpoch.value && entry.listJob === createdJob) {
                        val cur = entry.state.value
                        val activeFolderId = res.paging.folderId.ifBlank { cur.currentFolderId }
                        entry.state.value = cur.copy(
                            items = res.items,
                            pagingMeta = res.paging,
                            currentPage = res.paging.apiPage,
                            totalCount = if (res.paging.total > 0) res.paging.total else cur.totalCount,
                            loadingList = false,
                            listError = null,
                            listAuthRequired = false,
                        )
                        resetDeckIndexLocked(
                            deckKey = favoritesDeckKey(messageId, activeFolderId),
                            batchIndex = res.paging.batchIndex,
                            module = DimensionCardModule.MANGA,
                        )
                        true
                    } else {
                        false
                    }
                }
                if (shouldPreload) {
                    preloadCoversAsync(res.items.take(PRELOAD_COVER_COUNT).map { it.albumId }, launchEpoch, DimensionCardModule.MANGA, preloadCover)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: MangaException) {
                synchronized(lock) {
                    if (launchEpoch == _mangaEpoch.value && entry.listJob === createdJob) {
                        entry.state.value = entry.state.value.copy(
                            loadingList = false,
                            listAuthRequired = e.code == MangaErrorCode.AUTH_REQUIRED,
                            listError = e.message,
                        )
                    }
                }
            } catch (t: Throwable) {
                synchronized(lock) {
                    if (launchEpoch == _mangaEpoch.value && entry.listJob === createdJob) {
                        entry.state.value = entry.state.value.copy(
                            loadingList = false,
                            listError = t.message ?: errorFallback,
                        )
                    }
                }
            } finally {
                synchronized(lock) {
                    if (entry.listJob === createdJob) {
                        entry.listJob = null
                        if (launchEpoch == _mangaEpoch.value && entry.state.value.loadingList) {
                            entry.state.value = entry.state.value.copy(loadingList = false)
                        }
                    }
                }
            }
        }
        createdJob = job
        val startJob = synchronized(lock) {
            if (launchEpoch != _mangaEpoch.value) {
                false
            } else {
                entry.listJob = job
                true
            }
        }
        if (startJob) {
            job.start()
            return job
        } else {
            job.cancel()
            return null
        }
    }

    fun observeMangaDetailUiState(detailKey: String): StateFlow<MangaDetailUiState> {
        synchronized(lock) {
            return getOrCreateMangaDetailUiLocked(detailKey).readOnlyState
        }
    }

    fun updateMangaDetailUiState(
        detailKey: String,
        descExpanded: Boolean? = null,
        inlineChaptersExpanded: Boolean? = null,
    ) {
        synchronized(lock) {
            val flow = getOrCreateMangaDetailUiLocked(detailKey).state
            val cur = flow.value
            flow.value = cur.copy(
                descExpanded = descExpanded ?: cur.descExpanded,
                inlineChaptersExpanded = inlineChaptersExpanded ?: cur.inlineChaptersExpanded,
            )
        }
    }

    fun observePixivGridState(
        storeKey: String,
        payload: PixivActivityPayload,
    ): StateFlow<PixivGridCardState> {
        synchronized(lock) {
            return getOrCreatePixivGridEntryLocked(storeKey, payload).readOnlyState
        }
    }

    fun loadPixivGridBatch(
        storeKey: String,
        deckKey: String,
        payload: PixivActivityPayload,
        targetBatch: Int,
        errorFallback: String,
        loader: suspend (PixivPagingMeta, Int) -> PixivBatchResult,
        preloadThumb: suspend (String) -> Unit = {},
    ): Job? {
        val entry: PixivGridEntry
        val meta: PixivPagingMeta
        val launchEpoch: Long
        val prevJob: Job?
        val safeTarget = targetBatch.coerceAtLeast(1)

        synchronized(lock) {
            entry = getOrCreatePixivGridEntryLocked(storeKey, payload)
            meta = entry.state.value.pagingMeta ?: return null
            launchEpoch = _pixivEpoch.value
            prevJob = entry.batchJob
            entry.state.value = entry.state.value.copy(
                batchLoading = true,
                batchError = null,
                failedBatch = safeTarget,
            )
        }
        prevJob?.cancel()

        var createdJob: Job? = null
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val res = loader(meta, safeTarget)
                val shouldPreload = synchronized(lock) {
                    if (launchEpoch == _pixivEpoch.value && entry.batchJob === createdJob) {
                        val cur = entry.state.value
                        entry.state.value = cur.copy(
                            batchItems = res.items,
                            pagingMeta = res.paging,
                            hiddenR18Count = res.hiddenR18Count,
                            batchLoading = false,
                            batchError = null,
                        )
                        resetDeckIndexLocked(
                            deckKey = deckKey,
                            batchIndex = res.paging.batchIndex,
                            module = DimensionCardModule.PIXIV,
                        )
                        true
                    } else {
                        false
                    }
                }
                if (shouldPreload) {
                    val thumbUrls = res.items.take(PRELOAD_COVER_COUNT).map { it.thumbUrl }.filter { it.isNotBlank() }
                    preloadCoversAsync(thumbUrls, launchEpoch, DimensionCardModule.PIXIV, preloadThumb)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                synchronized(lock) {
                    if (launchEpoch == _pixivEpoch.value && entry.batchJob === createdJob) {
                        entry.state.value = entry.state.value.copy(
                            batchLoading = false,
                            batchError = t.message ?: errorFallback,
                        )
                    }
                }
            } finally {
                synchronized(lock) {
                    if (entry.batchJob === createdJob) {
                        entry.batchJob = null
                        if (launchEpoch == _pixivEpoch.value && entry.state.value.batchLoading) {
                            entry.state.value = entry.state.value.copy(batchLoading = false)
                        }
                    }
                }
            }
        }
        createdJob = job
        val startJob = synchronized(lock) {
            if (launchEpoch != _pixivEpoch.value) {
                false
            } else {
                entry.batchJob = job
                true
            }
        }
        if (startJob) {
            job.start()
            return job
        } else {
            job.cancel()
            return null
        }
    }

    fun preloadMangaCovers(
        albumIds: List<String>,
        loader: suspend (String) -> Unit,
    ) {
        val launchEpoch = _mangaEpoch.value
        preloadCoversAsync(albumIds, launchEpoch, DimensionCardModule.MANGA, loader)
    }

    fun preloadPixivThumbs(
        thumbUrls: List<String>,
        loader: suspend (String) -> Unit,
    ) {
        val launchEpoch = _pixivEpoch.value
        preloadCoversAsync(thumbUrls, launchEpoch, DimensionCardModule.PIXIV, loader)
    }

    /**
     * JM 账号登出/切换时同步调用：递增 `mangaEpoch`、取消 JM 在途请求并清空 JM 卡片及牌堆缓存。
     */
    fun clearMangaSession() {
        val jobsToCancel = ArrayList<Job>()
        synchronized(lock) {
            _mangaEpoch.value = _mangaEpoch.value + 1L
            mangaSearchCache.snapshot().values.forEach { entry ->
                entry.batchJob?.let(jobsToCancel::add)
                entry.batchJob = null
            }
            mangaFavoritesCache.snapshot().values.forEach { entry ->
                entry.listJob?.let(jobsToCancel::add)
                entry.listJob = null
            }
            mangaSearchCache.evictAll()
            mangaFavoritesCache.evictAll()
            mangaDetailUiCache.evictAll()
            val deckSnapshot = deckUiCache.snapshot()
            for ((key, entry) in deckSnapshot) {
                if (entry.module == DimensionCardModule.MANGA || entry.module == null) {
                    deckUiCache.remove(key)
                }
            }
        }
        jobsToCancel.forEach { it.cancel() }
    }

    /**
     * Pixiv 账号登出/切换时同步调用：递增 `pixivEpoch`、取消 Pixiv 在途请求并清空 Pixiv 卡片及牌堆缓存。
     */
    fun clearPixivSession() {
        val jobsToCancel = ArrayList<Job>()
        synchronized(lock) {
            _pixivEpoch.value = _pixivEpoch.value + 1L
            pixivGridCache.snapshot().values.forEach { entry ->
                entry.batchJob?.let(jobsToCancel::add)
                entry.batchJob = null
            }
            pixivGridCache.evictAll()
            val deckSnapshot = deckUiCache.snapshot()
            for ((key, entry) in deckSnapshot) {
                if (entry.module == DimensionCardModule.PIXIV || entry.module == null) {
                    deckUiCache.remove(key)
                }
            }
        }
        jobsToCancel.forEach { it.cancel() }
    }

    internal fun clearAllForTesting() {
        clearMangaSession()
        clearPixivSession()
    }

    internal fun snapshotCountsForTesting(): StoreCounts = synchronized(lock) {
        StoreCounts(
            deck = deckUiCache.size(),
            mangaSearch = mangaSearchCache.size(),
            mangaFavorites = mangaFavoritesCache.size(),
            mangaDetailUi = mangaDetailUiCache.size(),
            pixivGrid = pixivGridCache.size(),
        )
    }

    internal data class StoreCounts(
        val deck: Int,
        val mangaSearch: Int,
        val mangaFavorites: Int,
        val mangaDetailUi: Int,
        val pixivGrid: Int,
    )

    private fun preloadCoversAsync(
        keys: List<String>,
        launchEpoch: Long,
        module: DimensionCardModule,
        preloadFn: suspend (String) -> Unit,
    ) {
        if (keys.isEmpty()) return
        for (key in keys) {
            if (key.isBlank()) continue
            scope.launch {
                val activeEpoch = when (module) {
                    DimensionCardModule.MANGA -> _mangaEpoch.value
                    DimensionCardModule.PIXIV -> _pixivEpoch.value
                }
                if (launchEpoch != activeEpoch) return@launch
                try {
                    preloadFn(key)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                }
            }
        }
    }

    private fun getOrCreateDeckEntryLocked(
        deckKey: String,
        batchIndex: Int,
        itemCount: Int,
        module: DimensionCardModule?,
    ): DeckUiEntry {
        val existing = deckUiCache.get(deckKey)
        if (existing != null) {
            if (existing.module == null && module != null) {
                existing.module = module
            }
            val cur = existing.state.value
            val normalized = when {
                cur.batchIndex != batchIndex -> cur.copy(
                    currentIndex = 0,
                    batchIndex = batchIndex,
                )
                itemCount > 0 && cur.currentIndex >= itemCount -> cur.copy(
                    currentIndex = 0,
                )
                else -> cur
            }
            if (normalized != cur) {
                existing.state.value = normalized
            }
            return existing
        }
        val created = DeckUiEntry(
            module = module,
            state = MutableStateFlow(
                DimensionDeckUiState(
                    currentIndex = 0,
                    batchIndex = batchIndex,
                ),
            ),
        )
        deckUiCache.put(deckKey, created)
        return created
    }

    private fun resetDeckIndexLocked(
        deckKey: String,
        batchIndex: Int,
        module: DimensionCardModule?,
    ) {
        val existing = deckUiCache.get(deckKey)
        if (existing != null) {
            if (existing.module == null && module != null) {
                existing.module = module
            }
            existing.state.value = existing.state.value.copy(
                currentIndex = 0,
                batchIndex = batchIndex,
            )
        } else {
            deckUiCache.put(
                deckKey,
                DeckUiEntry(
                    module = module,
                    state = MutableStateFlow(
                        DimensionDeckUiState(
                            currentIndex = 0,
                            batchIndex = batchIndex,
                        ),
                    ),
                ),
            )
        }
    }

    private fun getOrCreateMangaSearchEntryLocked(
        storeKey: String,
        payload: MangaActivityPayload,
    ): MangaSearchEntry {
        mangaSearchCache.get(storeKey)?.let { return it }
        val initial = MangaSearchCardState(
            pagingMeta = payload.paging,
            batchItems = payload.items,
            totalCount = payload.paging?.total?.takeIf { it > 0 } ?: payload.total,
        )
        return MangaSearchEntry(MutableStateFlow(initial)).also {
            mangaSearchCache.put(storeKey, it)
        }
    }

    private fun getOrCreateMangaFavoritesEntryLocked(
        storeKey: String,
        payload: MangaActivityPayload,
    ): MangaFavoritesEntry {
        mangaFavoritesCache.get(storeKey)?.let { return it }
        val initial = MangaFavoritesCardState(
            currentFolderId = payload.selectedFolderId.ifBlank { "0" },
            pagingMeta = payload.paging,
            currentPage = payload.paging?.apiPage ?: payload.page.coerceAtLeast(1),
            totalCount = payload.paging?.total?.takeIf { it > 0 } ?: payload.total,
            folders = payload.folders,
            items = payload.items,
        )
        return MangaFavoritesEntry(MutableStateFlow(initial)).also {
            mangaFavoritesCache.put(storeKey, it)
        }
    }

    private fun getOrCreateMangaDetailUiLocked(detailKey: String): MangaDetailUiEntry {
        mangaDetailUiCache.get(detailKey)?.let { return it }
        return MangaDetailUiEntry(MutableStateFlow(MangaDetailUiState())).also {
            mangaDetailUiCache.put(detailKey, it)
        }
    }

    private fun getOrCreatePixivGridEntryLocked(
        storeKey: String,
        payload: PixivActivityPayload,
    ): PixivGridEntry {
        pixivGridCache.get(storeKey)?.let { return it }
        val initial = PixivGridCardState(
            pagingMeta = payload.paging,
            batchItems = payload.items,
            hiddenR18Count = payload.hiddenR18Count,
        )
        return PixivGridEntry(MutableStateFlow(initial)).also {
            pixivGridCache.put(storeKey, it)
        }
    }

    companion object {
        const val DEFAULT_MAX_ENTRIES = 120
        private const val PRELOAD_COVER_COUNT = 2
    }
}

internal object DimensionCardStateStore {
    private val defaultInstance = DimensionCardStateStoreInstance()

    val mangaEpoch: StateFlow<Long> get() = defaultInstance.mangaEpoch
    val pixivEpoch: StateFlow<Long> get() = defaultInstance.pixivEpoch

    fun favoritesDeckKey(messageId: String, folderId: String): String =
        defaultInstance.favoritesDeckKey(messageId, folderId)

    fun mangaPayloadKey(messageId: String, payload: MangaActivityPayload): String =
        defaultInstance.mangaPayloadKey(messageId, payload)

    fun pixivPayloadKey(messageId: String, payload: PixivActivityPayload): String =
        defaultInstance.pixivPayloadKey(messageId, payload)

    fun observeDeckUiState(
        deckKey: String,
        batchIndex: Int,
        itemCount: Int,
        module: DimensionCardModule? = null,
    ): StateFlow<DimensionDeckUiState> =
        defaultInstance.observeDeckUiState(deckKey, batchIndex, itemCount, module)

    fun syncDeckUiState(
        deckKey: String,
        batchIndex: Int,
        itemCount: Int,
        module: DimensionCardModule? = null,
    ) {
        defaultInstance.syncDeckUiState(deckKey, batchIndex, itemCount, module)
    }

    fun updateDeckIndex(
        deckKey: String,
        index: Int,
        batchIndex: Int,
        module: DimensionCardModule? = null,
    ) {
        defaultInstance.updateDeckIndex(deckKey, index, batchIndex, module)
    }

    fun observeMangaSearchState(
        storeKey: String,
        payload: MangaActivityPayload,
    ): StateFlow<MangaSearchCardState> =
        defaultInstance.observeMangaSearchState(storeKey, payload)

    fun loadMangaSearchBatch(
        storeKey: String,
        deckKey: String,
        payload: MangaActivityPayload,
        targetBatch: Int,
        errorFallback: String,
        loader: suspend (MangaPagingMeta, Int) -> MangaBatchResult,
        preloadCover: suspend (String) -> Unit = {},
    ): Job? = defaultInstance.loadMangaSearchBatch(
        storeKey = storeKey,
        deckKey = deckKey,
        payload = payload,
        targetBatch = targetBatch,
        errorFallback = errorFallback,
        loader = loader,
        preloadCover = preloadCover,
    )

    fun observeMangaFavoritesState(
        storeKey: String,
        payload: MangaActivityPayload,
    ): StateFlow<MangaFavoritesCardState> =
        defaultInstance.observeMangaFavoritesState(storeKey, payload)

    fun loadMangaFavoritesFolder(
        storeKey: String,
        messageId: String,
        payload: MangaActivityPayload,
        targetFolderId: String,
        errorFallback: String,
        loader: suspend (String) -> MangaFavoritesFolderLoadResult,
        preloadCover: suspend (String) -> Unit = {},
    ): Job? = defaultInstance.loadMangaFavoritesFolder(
        storeKey = storeKey,
        messageId = messageId,
        payload = payload,
        targetFolderId = targetFolderId,
        errorFallback = errorFallback,
        loader = loader,
        preloadCover = preloadCover,
    )

    fun loadMangaFavoritesBatch(
        storeKey: String,
        messageId: String,
        payload: MangaActivityPayload,
        targetBatch: Int,
        errorFallback: String,
        loader: suspend (MangaPagingMeta, Int) -> MangaBatchResult,
        preloadCover: suspend (String) -> Unit = {},
    ): Job? = defaultInstance.loadMangaFavoritesBatch(
        storeKey = storeKey,
        messageId = messageId,
        payload = payload,
        targetBatch = targetBatch,
        errorFallback = errorFallback,
        loader = loader,
        preloadCover = preloadCover,
    )

    fun observeMangaDetailUiState(detailKey: String): StateFlow<MangaDetailUiState> =
        defaultInstance.observeMangaDetailUiState(detailKey)

    fun updateMangaDetailUiState(
        detailKey: String,
        descExpanded: Boolean? = null,
        inlineChaptersExpanded: Boolean? = null,
    ) {
        defaultInstance.updateMangaDetailUiState(
            detailKey = detailKey,
            descExpanded = descExpanded,
            inlineChaptersExpanded = inlineChaptersExpanded,
        )
    }

    fun observePixivGridState(
        storeKey: String,
        payload: PixivActivityPayload,
    ): StateFlow<PixivGridCardState> =
        defaultInstance.observePixivGridState(storeKey, payload)

    fun loadPixivGridBatch(
        storeKey: String,
        deckKey: String,
        payload: PixivActivityPayload,
        targetBatch: Int,
        errorFallback: String,
        loader: suspend (PixivPagingMeta, Int) -> PixivBatchResult,
        preloadThumb: suspend (String) -> Unit = {},
    ): Job? = defaultInstance.loadPixivGridBatch(
        storeKey = storeKey,
        deckKey = deckKey,
        payload = payload,
        targetBatch = targetBatch,
        errorFallback = errorFallback,
        loader = loader,
        preloadThumb = preloadThumb,
    )

    fun preloadMangaCovers(
        albumIds: List<String>,
        loader: suspend (String) -> Unit,
    ) {
        defaultInstance.preloadMangaCovers(albumIds, loader)
    }

    fun preloadPixivThumbs(
        thumbUrls: List<String>,
        loader: suspend (String) -> Unit,
    ) {
        defaultInstance.preloadPixivThumbs(thumbUrls, loader)
    }

    fun clearMangaSession() {
        defaultInstance.clearMangaSession()
    }

    fun clearPixivSession() {
        defaultInstance.clearPixivSession()
    }

    internal fun clearAllForTesting() {
        defaultInstance.clearAllForTesting()
    }
}
