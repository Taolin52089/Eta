package io.github.qilaiwing.eta.agent.manga

import io.github.qilaiwing.eta.agent.model.provider.AgentModelClient
import org.json.JSONObject
internal fun MangaToolExecutor.handleSearch(args: JSONObject): AgentModelClient.ToolResult {
    val query = args.optString("query").trim()
    if (query.isEmpty()) {
        return failure(
            action = MangaActivityPayload.ACTION_SEARCH,
            code = MangaErrorCode.INVALID_ARGUMENT,
            message = "action=search 缺少 query 搜索关键词。",
        )
    }
    val order = MangaSearchOrder.fromWireValue(args.optString("order"), defaultOrder = MangaSearchOrder.LATEST)
    val scope = MangaSearchScope.fromWireValue(args.optString("scope"))
    val page = args.optInt("page", 1).coerceAtLeast(1)

    return runSafely(MangaActivityPayload.ACTION_SEARCH, query = query) {
        val dataSource = dataSourceProvider()
        val result = dataSource.search(
            query = query,
            order = order,
            page = page,
            scope = scope,
        )
        runController.throwIfCancelled()
        val cardItems = result.items.take(MangaToolExecutor.MAX_CARD_SEARCH_ITEMS)
        val safePage = result.page.coerceAtLeast(1)
        val hasNextApiPage = MangaBatchPager.computeHasNextApiPage(
            apiPage = safePage,
            pageItemCount = result.items.size,
            total = result.total,
            batchSize = MangaToolExecutor.MAX_CARD_SEARCH_ITEMS,
            pageSizeHint = result.items.size,
        )
        val effectiveTotal = if (result.total > 0) {
            result.total
        } else if (!hasNextApiPage) {
            result.items.size
        } else {
            0
        }
        val pagingMeta = MangaPagingMeta(
            action = MangaActivityPayload.ACTION_SEARCH,
            query = result.query,
            scope = result.scope,
            order = result.order,
            baseApiPage = safePage,
            apiPage = safePage,
            pageOffset = 0,
            batchIndex = 1,
            batchSize = MangaToolExecutor.MAX_CARD_SEARCH_ITEMS,
            hasMore = result.items.size > MangaToolExecutor.MAX_CARD_SEARCH_ITEMS || hasNextApiPage,
            total = effectiveTotal,
        ).normalized()
        dataSource.batchPager?.seedPage(
            meta = pagingMeta,
            apiPage = safePage,
            items = result.items,
            total = result.total,
        )
        val payload = MangaActivityPayload(
            action = MangaActivityPayload.ACTION_SEARCH,
            query = result.query,
            scope = result.scope,
            order = result.order,
            page = safePage,
            total = effectiveTotal,
            items = cardItems,
            paging = pagingMeta,
        ).enforceBudget()

        val llmJson = buildSearchLlmJson(result)
        AgentModelClient.ToolResult(
            content = llmJson,
            images = emptyList(),
            command = payload.encode(),
        )
    }
}

internal fun MangaToolExecutor.handleBrowse(args: JSONObject): AgentModelClient.ToolResult {
    val category = MangaBrowseCategory.fromWireValue(args.optString("category"))
    val timeRange = MangaTimeRange.fromWireValue(args.optString("time_range"))
    val order = MangaSearchOrder.fromWireValue(args.optString("order"), defaultOrder = MangaSearchOrder.POPULAR)
    val page = args.optInt("page", 1).coerceAtLeast(1)

    return runSafely(MangaActivityPayload.ACTION_BROWSE) {
        val dataSource = dataSourceProvider()
        val result = dataSource.browse(
            category = category,
            timeRange = timeRange,
            order = order,
            page = page,
        )
        runController.throwIfCancelled()
        val cardItems = result.items.take(MangaToolExecutor.MAX_CARD_SEARCH_ITEMS)
        val safePage = result.page.coerceAtLeast(1)
        val safeCategory = result.category.ifBlank { category.wireValue }
        val safeTimeRange = result.timeRange.ifBlank { timeRange.wireValue }
        val hasNextApiPage = MangaBatchPager.computeHasNextApiPage(
            apiPage = safePage,
            pageItemCount = result.items.size,
            total = result.total,
            batchSize = MangaToolExecutor.MAX_CARD_SEARCH_ITEMS,
            pageSizeHint = result.items.size,
        )
        val effectiveTotal = if (result.total > 0) {
            result.total
        } else if (!hasNextApiPage) {
            result.items.size
        } else {
            0
        }
        val pagingMeta = MangaPagingMeta(
            action = MangaActivityPayload.ACTION_BROWSE,
            category = safeCategory,
            timeRange = safeTimeRange,
            order = result.order,
            baseApiPage = safePage,
            apiPage = safePage,
            pageOffset = 0,
            batchIndex = 1,
            batchSize = MangaToolExecutor.MAX_CARD_SEARCH_ITEMS,
            hasMore = result.items.size > MangaToolExecutor.MAX_CARD_SEARCH_ITEMS || hasNextApiPage,
            total = effectiveTotal,
        ).normalized()
        dataSource.batchPager?.seedPage(
            meta = pagingMeta,
            apiPage = safePage,
            items = result.items,
            total = result.total,
        )
        val payload = MangaActivityPayload(
            action = MangaActivityPayload.ACTION_BROWSE,
            category = safeCategory,
            timeRange = safeTimeRange,
            order = result.order,
            page = safePage,
            total = effectiveTotal,
            items = cardItems,
            paging = pagingMeta,
        ).enforceBudget()

        val llmJson = buildBrowseLlmJson(result, category, timeRange)
        AgentModelClient.ToolResult(
            content = llmJson,
            images = emptyList(),
            command = payload.encode(),
        )
    }
}

internal fun MangaToolExecutor.handleDetail(args: JSONObject): AgentModelClient.ToolResult {
    val albumId = sanitizeAlbumId(args.optString("album_id"))
    if (albumId.isEmpty()) {
        return failure(
            action = MangaActivityPayload.ACTION_DETAIL,
            code = MangaErrorCode.INVALID_ARGUMENT,
            message = "action=detail 缺少有效的纯数字 album_id。",
        )
    }

    return runSafely(MangaActivityPayload.ACTION_DETAIL) {
        val detail = dataSourceProvider().fetchAlbum(albumId)
        runController.throwIfCancelled()
        val savedProgress = progressProvider(detail.albumId)
        val targetChapter = resolveTargetChapter(
            detail = detail,
            requestedChapterId = savedProgress?.chapterId.orEmpty(),
            requestedChapterIndex = savedProgress?.chapterIndex ?: 1,
        )
        val targetPageIndex = if (savedProgress != null && savedProgress.chapterId == targetChapter.chapterId) {
            savedProgress.pageIndex
        } else {
            0
        }
        val payload = MangaActivityPayload(
            action = MangaActivityPayload.ACTION_DETAIL,
            album = detail,
            chapterCount = detail.chapters.size,
            targetChapterId = targetChapter.chapterId,
            targetChapterIndex = targetChapter.sort,
            targetPageIndex = targetPageIndex,
        ).enforceBudget()

        val llmJson = buildAlbumLlmJson(
            action = MangaActivityPayload.ACTION_DETAIL,
            detail = detail,
            targetChapter = targetChapter,
            targetPageIndex = targetPageIndex,
            savedProgress = savedProgress,
        )
        AgentModelClient.ToolResult(
            content = llmJson,
            images = emptyList(),
            command = payload.encode(),
        )
    }
}

internal fun MangaToolExecutor.handleRead(args: JSONObject): AgentModelClient.ToolResult {
    val albumId = sanitizeAlbumId(args.optString("album_id"))
    if (albumId.isEmpty()) {
        return failure(
            action = MangaActivityPayload.ACTION_READ,
            code = MangaErrorCode.INVALID_ARGUMENT,
            message = "action=read 缺少有效的纯数字 album_id。",
        )
    }
    val rawChapterId = args.optString("chapter_id").trim()
    val requestedChapterId = sanitizeFolderId(rawChapterId)
    if (rawChapterId.isNotEmpty() && requestedChapterId.isEmpty()) {
        return failure(
            action = MangaActivityPayload.ACTION_READ,
            code = MangaErrorCode.INVALID_ARGUMENT,
            message = "action=read 的 chapter_id 必须为纯数字。",
        )
    }
    val requestedChapterIndex = args.optInt("chapter_index", -1)
    val requestedPageOneBased = args.optInt("page_index", -1)

    return runSafely(MangaActivityPayload.ACTION_READ) {
        // 仅拉取 album 元数据解析目标章节与断点，不阻塞拉取整话图片，阅读器打开后流式加载。
        val detail = dataSourceProvider().fetchAlbum(albumId)
        runController.throwIfCancelled()
        val savedProgress = progressProvider(detail.albumId)

        val explicitChapterRequested = requestedChapterId.isNotEmpty() || requestedChapterIndex > 0
        val targetChapter = if (explicitChapterRequested) {
            resolveTargetChapter(
                detail = detail,
                requestedChapterId = requestedChapterId,
                requestedChapterIndex = requestedChapterIndex.coerceAtLeast(1),
            )
        } else if (savedProgress != null) {
            resolveTargetChapter(
                detail = detail,
                requestedChapterId = savedProgress.chapterId,
                requestedChapterIndex = savedProgress.chapterIndex,
            )
        } else {
            detail.chapters.first()
        }

        val targetPageIndex = when {
            requestedPageOneBased > 0 -> requestedPageOneBased - 1
            !explicitChapterRequested && savedProgress != null && savedProgress.chapterId == targetChapter.chapterId ->
                savedProgress.pageIndex
            else -> 0
        }.coerceAtLeast(0)

        val payload = MangaActivityPayload(
            action = MangaActivityPayload.ACTION_READ,
            album = detail,
            chapterCount = detail.chapters.size,
            targetChapterId = targetChapter.chapterId,
            targetChapterIndex = targetChapter.sort,
            targetPageIndex = targetPageIndex,
        ).enforceBudget()

        val llmJson = buildAlbumLlmJson(
            action = MangaActivityPayload.ACTION_READ,
            detail = detail,
            targetChapter = targetChapter,
            targetPageIndex = targetPageIndex,
            savedProgress = savedProgress,
        )
        AgentModelClient.ToolResult(
            content = llmJson,
            images = emptyList(),
            command = payload.encode(),
        )
    }
}
