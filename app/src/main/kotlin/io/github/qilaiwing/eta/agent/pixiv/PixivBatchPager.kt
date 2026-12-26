package io.github.qilaiwing.eta.agent.pixiv

import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.CancellationException

internal data class PixivBatchResult(
    val items: List<PixivCardIllust>,
    val paging: PixivPagingMeta,
    val hiddenR18Count: Int,
    val fromCache: Boolean,
)

/**
 * Pixiv 客户端两级分页器（零 LLM Token）：
 * - 一级：Pixiv App API 页（每页约 30 项），以仓库级 LRU 缓存最近 [MAX_CACHED_API_PAGES] 页；
 * - 二级：前端卡片每批展示 [PixivPagingMeta.DEFAULT_BATCH_SIZE]（18）项，批内切换 0 网络请求，
 *   跨页时静默请求下一页（bookmarks 自动沿用 `max_bookmark_id` 游标），并严格执行 `hideR18` 与 `hideAi` 双重过滤。
 */
internal class PixivBatchPager(
    private val dataSource: PixivDataSource,
    private val hideR18Provider: () -> Boolean,
    private val maxCachedPages: Int = MAX_CACHED_API_PAGES,
) {
    private data class CachedApiPage(
        val items: List<PixivIllust>,
        val hiddenR18Count: Int,
        val hasNextApiPage: Boolean,
        val nextBookmarkCursor: String?,
        val exactTotal: Int,
    )

    private val cacheLock = Any()
    private val pageCache = object : LinkedHashMap<String, CachedApiPage>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedApiPage>?): Boolean =
            size > maxCachedPages
    }

    fun seedPage(
        meta: PixivPagingMeta,
        apiPage: Int,
        rawItems: List<PixivIllust>,
        nextUrl: String?,
        existingHiddenR18: Int = 0,
        exactTotal: Int = 0,
    ) {
        val hideR18 = hideR18Provider()
        val safePage = apiPage.coerceIn(1, maxApiPageFor(meta.action))
        val (filtered, extraHidden) = applyFilters(meta, rawItems, hideR18)
        dataSource.cacheIllusts(filtered)
        val cursor = extractQueryParam(nextUrl, "max_bookmark_id").orEmpty()
            .filter { it.isDigit() }
            .take(32)
            .ifBlank { null }
        val hasNext = computeHasNextApiPage(
            action = meta.action,
            apiPage = safePage,
            nextUrl = nextUrl,
            nextBookmarkCursor = cursor,
        )
        val cached = CachedApiPage(
            items = filtered,
            hiddenR18Count = (existingHiddenR18 + extraHidden).coerceAtLeast(0),
            hasNextApiPage = hasNext,
            nextBookmarkCursor = cursor,
            exactTotal = exactTotal.coerceAtLeast(0),
        )
        synchronized(cacheLock) {
            pageCache[cacheKey(meta, safePage, hideR18)] = cached
        }
    }

    fun clear() {
        synchronized(cacheLock) {
            pageCache.clear()
        }
    }

    internal fun cachedPageCount(): Int = synchronized(cacheLock) { pageCache.size }

    suspend fun loadBatch(
        meta: PixivPagingMeta,
        targetBatchIndex: Int,
    ): PixivBatchResult {
        val hideR18 = hideR18Provider()
        if (meta.action == PixivActivityPayload.ACTION_RANKING &&
            hideR18 &&
            PixivRankingMode.fromWireValue(meta.mode).isR18
        ) {
            throw PixivException(
                PixivErrorCode.INVALID_ARGUMENT,
                "当前已开启「隐藏 R-18 作品」，无法查看 R-18 榜单；如需查看请前往「设置 → Magic Room → Pixiv 画廊」调整。",
            )
        }

        val maxPage = maxApiPageFor(meta.action)
        val safeTargetBatch = targetBatchIndex.coerceAtLeast(1)
        val batchSize = meta.batchSize.coerceIn(1, 20)
        val baseApiPage = meta.baseApiPage.coerceIn(1, maxPage)
        val targetStart = (safeTargetBatch - 1) * batchSize

        val seenIds = HashSet<String>()
        val collected = ArrayList<PixivIllust>(batchSize)
        var cursorGlobal = 0
        var apiPage = baseApiPage
        var bookmarkCursorForNext: String? = null
        var anyNetworkFetch = false
        var extraNetworkPages = 0
        var lastApiPage = baseApiPage
        var lastPageOffset = 0
        var lastHasMore = false
        var lastHasNextApiPage = false
        var lastNextCursor = ""
        var totalHiddenR18 = 0
        var exactTotal = 0
        var pagesWalked = 0

        while (pagesWalked < MAX_PAGES_WALK && apiPage <= maxPage) {
            pagesWalked += 1
            val (pageData, fromCache) = getOrFetchPage(
                meta = meta,
                apiPage = apiPage,
                hideR18 = hideR18,
                bookmarkCursor = if (apiPage == baseApiPage) null else bookmarkCursorForNext,
            )
            if (!fromCache) {
                anyNetworkFetch = true
                extraNetworkPages += 1
            }
            if (pageData.exactTotal > exactTotal) {
                exactTotal = pageData.exactTotal
            }
            bookmarkCursorForNext = pageData.nextBookmarkCursor
            lastNextCursor = pageData.nextBookmarkCursor.orEmpty()
            lastHasNextApiPage = pageData.hasNextApiPage

            val uniqueItems = ArrayList<PixivIllust>(pageData.items.size)
            for (item in pageData.items) {
                val id = item.id.trim()
                if (id.isEmpty() || seenIds.add(id)) {
                    uniqueItems.add(item)
                }
            }

            if (uniqueItems.isEmpty()) {
                // 若当前页全部被 R-18 / AI 过滤，但服务端还有下一页，允许继续翻页补齐（受上限保护）
                if (pageData.hasNextApiPage && apiPage < maxPage && extraNetworkPages < MAX_EXTRA_NETWORK_PAGES_PER_BATCH) {
                    totalHiddenR18 += pageData.hiddenR18Count
                    apiPage += 1
                    continue
                }
                lastHasMore = pageData.hasNextApiPage && apiPage < maxPage
                break
            }

            val pageEndGlobal = cursorGlobal + uniqueItems.size
            if (pageEndGlobal <= targetStart) {
                cursorGlobal = pageEndGlobal
                if (!pageData.hasNextApiPage || apiPage >= maxPage) {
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
            totalHiddenR18 += pageData.hiddenR18Count
            for (i in localStart until localEnd) {
                collected.add(uniqueItems[i])
            }
            cursorGlobal = pageEndGlobal

            if (collected.size >= batchSize) {
                val hasRemainingInPage = localEnd < uniqueItems.size
                lastHasMore = hasRemainingInPage || (pageData.hasNextApiPage && apiPage < maxPage)
                break
            }

            if (!pageData.hasNextApiPage || apiPage >= maxPage || extraNetworkPages >= MAX_EXTRA_NETWORK_PAGES_PER_BATCH) {
                lastHasMore = pageData.hasNextApiPage && apiPage < maxPage
                break
            }
            apiPage += 1
        }

        val estimatedTotal = when {
            exactTotal > 0 -> exactTotal
            !lastHasMore && collected.isNotEmpty() -> targetStart + collected.size
            lastHasNextApiPage -> maxOf(meta.estimatedTotal, cursorGlobal + PIXIV_PAGE_ESTIMATE)
            else -> maxOf(meta.estimatedTotal, cursorGlobal)
        }

        val nextPaging = meta.copy(
            baseApiPage = baseApiPage,
            apiPage = lastApiPage,
            pageOffset = lastPageOffset,
            batchIndex = safeTargetBatch,
            batchSize = batchSize,
            hasMore = lastHasMore,
            hasNextApiPage = lastHasNextApiPage,
            estimatedTotal = estimatedTotal,
            nextBookmarkCursor = lastNextCursor,
        ).normalized()

        return PixivBatchResult(
            items = collected.map { PixivCardIllust.from(it) },
            paging = nextPaging,
            hiddenR18Count = totalHiddenR18,
            fromCache = !anyNetworkFetch,
        )
    }

    private suspend fun getOrFetchPage(
        meta: PixivPagingMeta,
        apiPage: Int,
        hideR18: Boolean,
        bookmarkCursor: String?,
    ): Pair<CachedApiPage, Boolean> {
        val key = cacheKey(meta, apiPage, hideR18)
        synchronized(cacheLock) {
            pageCache[key]?.let { return it to true }
        }
        val fetched = try {
            fetchPageFromDataSource(meta, apiPage, bookmarkCursor)
        } catch (ce: CancellationException) {
            throw ce
        }
        val (filtered, extraHidden) = applyFilters(meta, fetched.items, hideR18)
        dataSource.cacheIllusts(filtered)
        val nextCursor = extractQueryParam(fetched.nextUrl, "max_bookmark_id").orEmpty()
            .filter { it.isDigit() }
            .take(32)
            .ifBlank { null }
        val hasNext = computeHasNextApiPage(
            action = meta.action,
            apiPage = apiPage,
            nextUrl = fetched.nextUrl,
            nextBookmarkCursor = nextCursor,
        )
        val cached = CachedApiPage(
            items = filtered,
            hiddenR18Count = (fetched.hiddenR18Count + extraHidden).coerceAtLeast(0),
            hasNextApiPage = hasNext,
            nextBookmarkCursor = nextCursor,
            exactTotal = fetched.exactTotal.coerceAtLeast(0),
        )
        synchronized(cacheLock) {
            pageCache[key] = cached
        }
        return cached to false
    }

    private data class FetchedRawPage(
        val items: List<PixivIllust>,
        val nextUrl: String?,
        val hiddenR18Count: Int,
        val exactTotal: Int = 0,
    )

    private suspend fun fetchPageFromDataSource(
        meta: PixivPagingMeta,
        apiPage: Int,
        bookmarkCursor: String?,
    ): FetchedRawPage = when (meta.action) {
        PixivActivityPayload.ACTION_SEARCH -> {
            val res = dataSource.searchIllust(
                word = meta.query,
                target = PixivSearchTarget.fromWireValue(meta.target),
                sort = PixivSearchSort.fromWireValue(meta.sort),
                duration = meta.duration.takeIf { it.isNotBlank() },
                minBookmarks = meta.minBookmarks,
                hideAi = meta.hideAi,
                page = apiPage,
            )
            FetchedRawPage(
                items = res.items,
                nextUrl = if (res.isPopularPreview) null else res.nextUrl,
                hiddenR18Count = res.hiddenR18Count,
            )
        }
        PixivActivityPayload.ACTION_RANKING -> {
            val res = dataSource.fetchRanking(
                mode = PixivRankingMode.fromWireValue(meta.mode),
                date = meta.date.takeIf { it.isNotBlank() },
                page = apiPage,
            )
            FetchedRawPage(
                items = res.items,
                nextUrl = res.nextUrl,
                hiddenR18Count = res.hiddenR18Count,
            )
        }
        PixivActivityPayload.ACTION_ARTIST -> {
            val res = dataSource.fetchArtist(
                userId = meta.artistId,
                page = apiPage,
            )
            FetchedRawPage(
                items = res.illusts,
                nextUrl = res.nextUrl,
                hiddenR18Count = res.hiddenR18Count,
                exactTotal = res.user.totalIllusts.coerceAtLeast(0),
            )
        }
        PixivActivityPayload.ACTION_RELATED -> {
            val res = dataSource.fetchRelated(
                illustId = meta.sourceIllustId,
                page = apiPage,
            )
            FetchedRawPage(
                items = res.items,
                nextUrl = res.nextUrl,
                hiddenR18Count = res.hiddenR18Count,
            )
        }
        PixivActivityPayload.ACTION_BOOKMARKS -> {
            val res = dataSource.fetchBookmarks(
                restrict = PixivBookmarkRestrict.fromWireValue(meta.restrict),
                tag = meta.tag.takeIf { it.isNotBlank() },
                maxBookmarkId = bookmarkCursor,
                page = apiPage,
            )
            FetchedRawPage(
                items = res.items,
                nextUrl = res.nextUrl,
                hiddenR18Count = res.hiddenR18Count,
            )
        }
        else -> throw PixivException(
            PixivErrorCode.INVALID_ARGUMENT,
            "不支持分页的 Pixiv 操作：${meta.action}",
        )
    }

    private fun applyFilters(
        meta: PixivPagingMeta,
        items: List<PixivIllust>,
        hideR18: Boolean,
    ): Pair<List<PixivIllust>, Int> {
        val (r18Filtered, hiddenCount) = PixivRepository.filterIllustsForR18(items, hideR18)
        val aiFiltered = if (meta.action == PixivActivityPayload.ACTION_SEARCH && meta.hideAi) {
            r18Filtered.filterNot { it.isAiGenerated }
        } else {
            r18Filtered
        }
        return aiFiltered to hiddenCount
    }

    private fun cacheKey(
        meta: PixivPagingMeta,
        apiPage: Int,
        hideR18: Boolean,
    ): String {
        val r18Flag = if (hideR18) "1" else "0"
        return when (meta.action) {
            PixivActivityPayload.ACTION_SEARCH ->
                "search|${meta.query}|${meta.target}|${meta.sort}|${meta.duration}|${meta.minBookmarks}|ai=${meta.hideAi}|r18=$r18Flag|p=$apiPage"
            PixivActivityPayload.ACTION_RANKING ->
                "ranking|${meta.mode}|${meta.date}|r18=$r18Flag|p=$apiPage"
            PixivActivityPayload.ACTION_ARTIST ->
                "artist|${meta.artistId}|r18=$r18Flag|p=$apiPage"
            PixivActivityPayload.ACTION_RELATED ->
                "related|${meta.sourceIllustId}|r18=$r18Flag|p=$apiPage"
            PixivActivityPayload.ACTION_BOOKMARKS -> {
                val uid = dataSource.currentAccount()?.userId.orEmpty()
                "bookmarks|u=$uid|${meta.restrict}|${meta.tag}|r18=$r18Flag|p=$apiPage"
            }
            else -> "${meta.action}|r18=$r18Flag|p=$apiPage"
        }
    }

    companion object {
        const val MAX_CACHED_API_PAGES = 12
        const val PIXIV_PAGE_ESTIMATE = 30
        private const val MAX_PAGES_WALK = 20
        private const val MAX_EXTRA_NETWORK_PAGES_PER_BATCH = 3

        internal fun maxApiPageFor(action: String): Int =
            if (action == PixivActivityPayload.ACTION_BOOKMARKS) 10 else 20

        internal fun computeHasNextApiPage(
            action: String,
            apiPage: Int,
            nextUrl: String?,
            nextBookmarkCursor: String?,
        ): Boolean {
            if (nextUrl.isNullOrBlank()) return false
            if (apiPage >= maxApiPageFor(action)) return false
            if (action == PixivActivityPayload.ACTION_BOOKMARKS) {
                return !nextBookmarkCursor.isNullOrBlank()
            }
            return true
        }

        internal fun extractQueryParam(url: String?, key: String): String? {
            val raw = url?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val queryStart = raw.indexOf('?')
            if (queryStart < 0 || queryStart >= raw.lastIndex) return null
            val fragmentStart = raw.indexOf('#', queryStart + 1)
            val queryPart = if (fragmentStart > queryStart) {
                raw.substring(queryStart + 1, fragmentStart)
            } else {
                raw.substring(queryStart + 1)
            }
            for (pair in queryPart.split('&')) {
                val eq = pair.indexOf('=')
                if (eq <= 0) continue
                val k = runCatching {
                    URLDecoder.decode(pair.substring(0, eq), StandardCharsets.UTF_8.name())
                }.getOrDefault(pair.substring(0, eq))
                if (k == key) {
                    val v = pair.substring(eq + 1)
                    return runCatching {
                        URLDecoder.decode(v, StandardCharsets.UTF_8.name())
                    }.getOrDefault(v).trim().takeIf { it.isNotEmpty() }
                }
            }
            return null
        }
    }
}
