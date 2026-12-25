package io.github.qilaiwing.eta.agent.manga

import kotlinx.coroutines.CancellationException

internal data class MangaBatchResult(
    val items: List<MangaSearchItem>,
    val paging: MangaPagingMeta,
    val fromCache: Boolean,
)

/**
 * JM 客户端两级分页器（零 LLM Token）：
 * - 一级：服务端 API 页（每页约 20~80 项），以仓库级 LRU 缓存最近 [MAX_CACHED_API_PAGES] 页；
 * - 二级：前端卡片每批展示 [MangaPagingMeta.DEFAULT_BATCH_SIZE]（18）项，批内切换 0 网络请求，
 *   跨页时静默向 [MangaDataSource] 拉取下一页并无缝拼接；进程重启后可凭持久化 [MangaPagingMeta] 恢复分页。
 */
internal class MangaBatchPager(
    private val dataSource: MangaDataSource,
    private val maxCachedPages: Int = MAX_CACHED_API_PAGES,
) {
    private data class CachedApiPage(
        val items: List<MangaSearchItem>,
        val total: Int,
        val hasNextApiPage: Boolean,
    )

    private val cacheLock = Any()
    private val pageCache = object : LinkedHashMap<String, CachedApiPage>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedApiPage>?): Boolean =
            size > maxCachedPages
    }

    fun seedPage(
        meta: MangaPagingMeta,
        apiPage: Int,
        items: List<MangaSearchItem>,
        total: Int,
    ) {
        val safePage = apiPage.coerceAtLeast(1)
        val batchSize = meta.batchSize.coerceIn(1, 20)
        val baseHint = synchronized(cacheLock) {
            pageCache[cacheKey(meta, meta.baseApiPage.coerceAtLeast(1))]?.items?.size
        } ?: items.size
        val hasNext = computeHasNextApiPage(
            apiPage = safePage,
            pageItemCount = items.size,
            total = total,
            batchSize = batchSize,
            pageSizeHint = baseHint,
        )
        synchronized(cacheLock) {
            pageCache[cacheKey(meta, safePage)] = CachedApiPage(
                items = items,
                total = total.coerceAtLeast(0),
                hasNextApiPage = hasNext,
            )
        }
    }

    fun clear() {
        synchronized(cacheLock) {
            pageCache.clear()
        }
    }

    internal fun cachedPageCount(): Int = synchronized(cacheLock) { pageCache.size }

    suspend fun loadBatch(
        meta: MangaPagingMeta,
        targetBatchIndex: Int,
    ): MangaBatchResult {
        val safeTargetBatch = targetBatchIndex.coerceAtLeast(1)
        val batchSize = meta.batchSize.coerceIn(1, 20)
        val baseApiPage = meta.baseApiPage.coerceAtLeast(1)
        val targetStart = (safeTargetBatch - 1) * batchSize

        val seenIds = HashSet<String>()
        val collected = ArrayList<MangaSearchItem>(batchSize)
        var cursorGlobal = 0
        var apiPage = baseApiPage
        var anyNetworkFetch = false
        var resolvedTotal = meta.total.coerceAtLeast(0)
        var lastApiPage = baseApiPage
        var lastPageOffset = 0
        var lastHasMore = false
        var pageSizeHint = 0
        var pagesWalked = 0

        while (pagesWalked < MAX_PAGES_WALK) {
            pagesWalked += 1
            val (pageData, fromCache) = getOrFetchPage(
                meta = meta,
                apiPage = apiPage,
                batchSize = batchSize,
                pageSizeHint = pageSizeHint,
            )
            if (!fromCache) {
                anyNetworkFetch = true
            }
            if (pageSizeHint <= 0 && pageData.items.isNotEmpty()) {
                pageSizeHint = pageData.items.size
            }
            if (pageData.total > resolvedTotal) {
                resolvedTotal = pageData.total
            }

            val uniqueItems = ArrayList<MangaSearchItem>(pageData.items.size)
            for (item in pageData.items) {
                val id = item.albumId.trim()
                if (id.isEmpty() || seenIds.add(id)) {
                    uniqueItems.add(item)
                }
            }

            if (uniqueItems.isEmpty()) {
                lastHasMore = false
                break
            }

            val pageEndGlobal = cursorGlobal + uniqueItems.size
            if (pageEndGlobal <= targetStart) {
                cursorGlobal = pageEndGlobal
                if (!pageData.hasNextApiPage) {
                    lastHasMore = false
                    break
                }
                apiPage += 1
                continue
            }

            val localStart = (targetStart - cursorGlobal).coerceAtLeast(0)
            val needed = batchSize - collected.size
            val localEnd = (localStart + needed).coerceAtMost(uniqueItems.size)
            if (collected.isEmpty()) {
                lastApiPage = apiPage
                lastPageOffset = localStart
            }
            for (i in localStart until localEnd) {
                collected.add(uniqueItems[i])
            }
            cursorGlobal = pageEndGlobal

            if (collected.size >= batchSize) {
                val hasRemainingInPage = localEnd < uniqueItems.size
                lastHasMore = hasRemainingInPage || pageData.hasNextApiPage
                break
            }

            if (!pageData.hasNextApiPage) {
                lastHasMore = false
                break
            }
            apiPage += 1
        }

        val finalTotal = when {
            resolvedTotal > 0 -> resolvedTotal
            !lastHasMore && collected.isNotEmpty() -> targetStart + collected.size
            else -> resolvedTotal
        }
        val nextPaging = meta.copy(
            baseApiPage = baseApiPage,
            apiPage = lastApiPage,
            pageOffset = lastPageOffset,
            batchIndex = safeTargetBatch,
            batchSize = batchSize,
            hasMore = lastHasMore,
            total = finalTotal,
        ).normalized()

        return MangaBatchResult(
            items = collected,
            paging = nextPaging,
            fromCache = !anyNetworkFetch,
        )
    }

    private suspend fun getOrFetchPage(
        meta: MangaPagingMeta,
        apiPage: Int,
        batchSize: Int,
        pageSizeHint: Int,
    ): Pair<CachedApiPage, Boolean> {
        val key = cacheKey(meta, apiPage)
        synchronized(cacheLock) {
            pageCache[key]?.let { return it to true }
        }
        val fetched = try {
            fetchPageFromDataSource(meta, apiPage)
        } catch (ce: CancellationException) {
            throw ce
        }
        val effectiveHint = if (pageSizeHint > 0) pageSizeHint else fetched.first.size
        val hasNext = computeHasNextApiPage(
            apiPage = apiPage,
            pageItemCount = fetched.first.size,
            total = fetched.second,
            batchSize = batchSize,
            pageSizeHint = effectiveHint,
        )
        val cached = CachedApiPage(
            items = fetched.first,
            total = fetched.second.coerceAtLeast(0),
            hasNextApiPage = hasNext,
        )
        synchronized(cacheLock) {
            pageCache[key] = cached
        }
        return cached to false
    }

    private suspend fun fetchPageFromDataSource(
        meta: MangaPagingMeta,
        apiPage: Int,
    ): Pair<List<MangaSearchItem>, Int> = when (meta.action) {
        MangaActivityPayload.ACTION_SEARCH -> {
            val page = dataSource.search(
                query = meta.query,
                order = MangaSearchOrder.fromWireValue(meta.order, defaultOrder = MangaSearchOrder.LATEST),
                page = apiPage,
                scope = MangaSearchScope.fromWireValue(meta.scope),
            )
            page.items to page.total
        }
        MangaActivityPayload.ACTION_BROWSE -> {
            val page = dataSource.browse(
                category = MangaBrowseCategory.fromWireValue(meta.category),
                timeRange = MangaTimeRange.fromWireValue(meta.timeRange),
                order = MangaSearchOrder.fromWireValue(meta.order, defaultOrder = MangaSearchOrder.POPULAR),
                page = apiPage,
            )
            page.items to page.total
        }
        MangaActivityPayload.ACTION_FAVORITES -> {
            val page = dataSource.fetchFavorites(
                page = apiPage,
                folderId = meta.folderId.ifBlank { "0" },
                order = MangaFavoriteOrder.fromWireValue(meta.order),
            )
            page.items to page.total
        }
        else -> throw MangaException(
            MangaErrorCode.INVALID_ARGUMENT,
            "不支持分页的漫画操作：${meta.action}",
        )
    }

    private fun cacheKey(meta: MangaPagingMeta, apiPage: Int): String = when (meta.action) {
        MangaActivityPayload.ACTION_SEARCH ->
            "search|${meta.query}|${meta.scope}|${meta.order}|p=$apiPage"
        MangaActivityPayload.ACTION_BROWSE ->
            "browse|${meta.category}|${meta.timeRange}|${meta.order}|p=$apiPage"
        MangaActivityPayload.ACTION_FAVORITES -> {
            val uid = dataSource.currentAccount()?.uid.orEmpty()
            "fav|u=$uid|${meta.folderId.ifBlank { "0" }}|${meta.order}|p=$apiPage"
        }
        else -> "${meta.action}|p=$apiPage"
    }

    companion object {
        const val MAX_CACHED_API_PAGES = 12
        private const val MAX_PAGES_WALK = 24

        internal fun computeHasNextApiPage(
            apiPage: Int,
            pageItemCount: Int,
            total: Int,
            batchSize: Int,
            pageSizeHint: Int,
        ): Boolean {
            if (pageItemCount <= 0) return false
            if (total > 0) {
                val perPage = pageSizeHint.coerceAtLeast(pageItemCount).coerceAtLeast(1)
                val consumedEstimate = (apiPage.coerceAtLeast(1) - 1) * perPage + pageItemCount
                return consumedEstimate < total
            }
            return pageItemCount >= batchSize.coerceAtLeast(1)
        }
    }
}
