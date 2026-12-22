package io.github.qilaiwing.eta.agent.pixiv

import io.github.qilaiwing.eta.agent.model.provider.AgentModelClient
import io.github.qilaiwing.eta.agent.pixiv.PixivToolExecutor.Companion.MAX_CARD_ITEMS
import io.github.qilaiwing.eta.agent.pixiv.PixivToolExecutor.Companion.sanitizeForLlm
import org.json.JSONObject

internal fun PixivToolExecutor.handleIllust(args: JSONObject): AgentModelClient.ToolResult {
    val illustId = PixivUrlParser.parseIllustId(args.optString("illust_id"))
    if (illustId.isNullOrEmpty()) {
        return failure(
            action = PixivActivityPayload.ACTION_ILLUST,
            code = PixivErrorCode.INVALID_ARGUMENT,
            message = "action=illust 缺少有效的纯数字 illust_id。",
        )
    }
    return executeIllustDetail(illustId, PixivActivityPayload.ACTION_ILLUST)
}

internal fun PixivToolExecutor.executeIllustDetail(
    illustId: String,
    actionName: String,
): AgentModelClient.ToolResult = runSafely(actionName) {
    val illust = dataSourceProvider().fetchIllustDetail(illustId)
    runController.throwIfCancelled()

    val cardDetail = PixivCardIllust.from(illust, includeCaption = true)
    val payload = PixivActivityPayload(
        action = PixivActivityPayload.ACTION_ILLUST,
        detail = cardDetail,
        items = listOf(cardDetail),
        total = 1,
    ).enforceBudget()

    val llmJson = buildSingleIllustLlmJson(illust)
    AgentModelClient.ToolResult(
        content = llmJson,
        images = emptyList(),
        command = payload.encode(),
    )
}

internal fun PixivToolExecutor.handleRelated(args: JSONObject): AgentModelClient.ToolResult {
    val illustId = PixivUrlParser.parseIllustId(args.optString("illust_id"))
    if (illustId.isNullOrEmpty()) {
        return failure(
            action = PixivActivityPayload.ACTION_RELATED,
            code = PixivErrorCode.INVALID_ARGUMENT,
            message = "action=related 缺少有效的纯数字 illust_id。",
        )
    }
    val page = args.optInt("page", 1).coerceIn(1, 20)
    return runSafely(PixivActivityPayload.ACTION_RELATED) {
        val dataSource = dataSourceProvider()
        val result = dataSource.fetchRelated(illustId = illustId, page = page)
        runController.throwIfCancelled()

        val cardItems = result.items.take(MAX_CARD_ITEMS).map { PixivCardIllust.from(it) }
        val safePage = result.page.coerceIn(1, 20)
        val hasNextApiPage = PixivBatchPager.computeHasNextApiPage(
            action = PixivActivityPayload.ACTION_RELATED,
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
            action = PixivActivityPayload.ACTION_RELATED,
            sourceIllustId = illustId,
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
            action = PixivActivityPayload.ACTION_RELATED,
            query = illustId,
            page = safePage,
            total = result.total,
            hiddenR18Count = result.hiddenR18Count,
            items = cardItems,
            paging = pagingMeta,
        ).enforceBudget()

        val llmJson = buildIllustListLlmJson(
            action = PixivActivityPayload.ACTION_RELATED,
            result = result,
            extraFields = mapOf("source_illust_id" to illustId),
        )
        AgentModelClient.ToolResult(
            content = llmJson,
            images = emptyList(),
            command = payload.encode(),
        )
    }
}
