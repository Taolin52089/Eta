package io.github.qilaiwing.eta.agent.pixiv

import io.github.qilaiwing.eta.agent.model.provider.AgentModelClient
import io.github.qilaiwing.eta.agent.pixiv.PixivToolExecutor.Companion.ALLOWED_DURATIONS
import io.github.qilaiwing.eta.agent.pixiv.PixivToolExecutor.Companion.DATE_REGEX
import io.github.qilaiwing.eta.agent.pixiv.PixivToolExecutor.Companion.MAX_CARD_ITEMS
import io.github.qilaiwing.eta.agent.pixiv.PixivToolExecutor.Companion.sanitizeForLlm
import org.json.JSONObject

internal fun PixivToolExecutor.handleResolve(args: JSONObject): AgentModelClient.ToolResult {
    val rawUrl = args.optString("url").trim().ifEmpty { args.optString("query").trim() }
    if (rawUrl.isEmpty()) {
        return failure(
            action = PixivActivityPayload.ACTION_RESOLVE,
            code = PixivErrorCode.INVALID_ARGUMENT,
            message = "action=resolve 缺少必填参数 url（支持 Pixiv 作品/画师/标签链接或 pid:作品ID）。",
        )
    }
    val parsed = PixivUrlParser.parse(rawUrl)
        ?: PixivUrlParser.parseStrictNumericId(rawUrl)?.let { ParsedPixivTarget.Illust(it) }
        ?: return failure(
            action = PixivActivityPayload.ACTION_RESOLVE,
            code = PixivErrorCode.INVALID_ARGUMENT,
            message = "无法识别该链接，请提供 Pixiv 作品链接、画师链接、标签链接、图床图片链接或纯数字作品 ID。",
        )

    return when (parsed) {
        is ParsedPixivTarget.Illust -> executeIllustDetail(
            illustId = parsed.illustId,
            actionName = PixivActivityPayload.ACTION_ILLUST,
        )
        is ParsedPixivTarget.Artist -> executeArtist(
            artistId = parsed.artistId,
            page = args.optInt("page", 1).coerceIn(1, 20),
        )
        is ParsedPixivTarget.TagSearch -> executeSearch(
            query = parsed.tag,
            target = PixivSearchTarget.EXACT_TAG,
            sort = PixivSearchSort.fromWireValue(args.optString("sort")),
            duration = args.optString("duration").trim().takeIf { it.isNotEmpty() },
            minBookmarks = args.optInt("min_bookmarks", 0).takeIf { it > 0 },
            hideAi = if (args.has("hide_ai")) args.optBoolean("hide_ai", true) else true,
            page = args.optInt("page", 1).coerceIn(1, 20),
        )
    }
}

internal fun PixivToolExecutor.handleSearch(args: JSONObject): AgentModelClient.ToolResult {
    val query = args.optString("query").trim()
    if (query.isEmpty()) {
        return failure(
            action = PixivActivityPayload.ACTION_SEARCH,
            code = PixivErrorCode.INVALID_ARGUMENT,
            message = "action=search 缺少必填参数 query。",
        )
    }
    val target = PixivSearchTarget.fromWireValue(args.optString("target"))
    val sort = PixivSearchSort.fromWireValue(args.optString("sort"))
    val duration = args.optString("duration").trim().takeIf { it in ALLOWED_DURATIONS }
    val minBookmarks = args.optInt("min_bookmarks", 0).takeIf { it > 0 }
    val hideAi = if (args.has("hide_ai")) args.optBoolean("hide_ai", true) else true
    val page = args.optInt("page", 1).coerceIn(1, 20)
    return executeSearch(
        query = query,
        target = target,
        sort = sort,
        duration = duration,
        minBookmarks = minBookmarks,
        hideAi = hideAi,
        page = page,
    )
}

internal fun PixivToolExecutor.executeSearch(
    query: String,
    target: PixivSearchTarget,
    sort: PixivSearchSort,
    duration: String?,
    minBookmarks: Int?,
    hideAi: Boolean,
    page: Int,
): AgentModelClient.ToolResult = runSafely(
    action = PixivActivityPayload.ACTION_SEARCH,
    query = sanitizeForLlm(query, 80),
) {
    val dataSource = dataSourceProvider()
    val result = dataSource.searchIllust(
        word = query,
        target = target,
        sort = sort,
        duration = duration,
        minBookmarks = minBookmarks,
        hideAi = hideAi,
        page = page,
    )
    runController.throwIfCancelled()

    val actualSort = result.effectiveSort ?: sort
    val cardItems = result.items.take(MAX_CARD_ITEMS).map { PixivCardIllust.from(it) }
    val safePage = result.page.coerceIn(1, 20)
    val effectiveNextUrl = if (result.isPopularPreview) null else result.nextUrl
    val hasNextApiPage = PixivBatchPager.computeHasNextApiPage(
        action = PixivActivityPayload.ACTION_SEARCH,
        apiPage = safePage,
        nextUrl = effectiveNextUrl,
        nextBookmarkCursor = null,
    )
    val estimatedTotal = if (!hasNextApiPage) {
        result.items.size
    } else {
        maxOf(result.total, result.items.size + PixivBatchPager.PIXIV_PAGE_ESTIMATE)
    }
    val pagingMeta = PixivPagingMeta(
        action = PixivActivityPayload.ACTION_SEARCH,
        query = sanitizeForLlm(query, 80),
        target = target.wireValue,
        sort = actualSort.wireValue,
        duration = duration.orEmpty(),
        minBookmarks = minBookmarks,
        hideAi = hideAi,
        baseApiPage = safePage,
        apiPage = safePage,
        pageOffset = 0,
        batchIndex = 1,
        batchSize = MAX_CARD_ITEMS,
        hasMore = result.items.size > MAX_CARD_ITEMS || hasNextApiPage,
        hasNextApiPage = hasNextApiPage,
        estimatedTotal = estimatedTotal,
    ).normalized()
    dataSource.batchPager?.seedPage(
        meta = pagingMeta,
        apiPage = safePage,
        rawItems = result.items,
        nextUrl = effectiveNextUrl,
        existingHiddenR18 = result.hiddenR18Count,
        exactTotal = if (!hasNextApiPage && safePage == 1) result.items.size else 0,
    )
    val payload = PixivActivityPayload(
        action = PixivActivityPayload.ACTION_SEARCH,
        query = sanitizeForLlm(query, 80),
        sort = actualSort.wireValue,
        page = safePage,
        total = result.total,
        hiddenR18Count = result.hiddenR18Count,
        isPopularPreview = result.isPopularPreview,
        items = cardItems,
        paging = pagingMeta,
    ).enforceBudget()

    val llmJson = buildIllustListLlmJson(
        action = PixivActivityPayload.ACTION_SEARCH,
        result = result,
        extraFields = buildMap {
            put("query", sanitizeForLlm(query, 80))
            put("sort", actualSort.wireValue)
            put("popular_preview", result.isPopularPreview)
            if (!result.note.isNullOrBlank()) {
                put("note", sanitizeForLlm(result.note, 160))
            }
        },
    )
    AgentModelClient.ToolResult(
        content = llmJson,
        images = emptyList(),
        command = payload.encode(),
    )
}

internal fun PixivToolExecutor.handleRanking(args: JSONObject): AgentModelClient.ToolResult {
    val mode = PixivRankingMode.fromWireValue(args.optString("mode"))
    val rawDate = args.optString("date").trim()
    if (rawDate.isNotEmpty() && !DATE_REGEX.matches(rawDate)) {
        return failure(
            action = PixivActivityPayload.ACTION_RANKING,
            code = PixivErrorCode.INVALID_ARGUMENT,
            message = "action=ranking 的 date 格式必须为 YYYY-MM-DD。",
        )
    }
    val page = args.optInt("page", 1).coerceIn(1, 20)

    return runSafely(PixivActivityPayload.ACTION_RANKING) {
        val dataSource = dataSourceProvider()
        val result = dataSource.fetchRanking(
            mode = mode,
            date = rawDate.takeIf { it.isNotEmpty() },
            page = page,
        )
        runController.throwIfCancelled()

        val cardItems = result.items.take(MAX_CARD_ITEMS).map { PixivCardIllust.from(it) }
        val safePage = result.page.coerceIn(1, 20)
        val hasNextApiPage = PixivBatchPager.computeHasNextApiPage(
            action = PixivActivityPayload.ACTION_RANKING,
            apiPage = safePage,
            nextUrl = result.nextUrl,
            nextBookmarkCursor = null,
        )
        val estimatedTotal = if (!hasNextApiPage) {
            result.items.size
        } else {
            maxOf(result.total, result.items.size + PixivBatchPager.PIXIV_PAGE_ESTIMATE)
        }
        val pagingMeta = PixivPagingMeta(
            action = PixivActivityPayload.ACTION_RANKING,
            mode = mode.wireValue,
            date = rawDate,
            baseApiPage = safePage,
            apiPage = safePage,
            pageOffset = 0,
            batchIndex = 1,
            batchSize = MAX_CARD_ITEMS,
            hasMore = result.items.size > MAX_CARD_ITEMS || hasNextApiPage,
            hasNextApiPage = hasNextApiPage,
            estimatedTotal = estimatedTotal,
        ).normalized()
        dataSource.batchPager?.seedPage(
            meta = pagingMeta,
            apiPage = safePage,
            rawItems = result.items,
            nextUrl = result.nextUrl,
            existingHiddenR18 = result.hiddenR18Count,
            exactTotal = if (!hasNextApiPage && safePage == 1) result.items.size else 0,
        )
        val payload = PixivActivityPayload(
            action = PixivActivityPayload.ACTION_RANKING,
            mode = mode.wireValue,
            date = rawDate,
            page = safePage,
            total = result.total,
            hiddenR18Count = result.hiddenR18Count,
            items = cardItems,
            paging = pagingMeta,
        ).enforceBudget()

        val llmJson = buildIllustListLlmJson(
            action = PixivActivityPayload.ACTION_RANKING,
            result = result,
            extraFields = buildMap {
                put("mode", mode.wireValue)
                if (rawDate.isNotEmpty()) put("date", rawDate)
            },
        )
        AgentModelClient.ToolResult(
            content = llmJson,
            images = emptyList(),
            command = payload.encode(),
        )
    }
}
