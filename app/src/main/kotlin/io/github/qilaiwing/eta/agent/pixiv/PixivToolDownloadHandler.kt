package io.github.qilaiwing.eta.agent.pixiv

import io.github.qilaiwing.eta.agent.model.provider.AgentModelClient
import io.github.qilaiwing.eta.agent.pixiv.PixivToolExecutor.Companion.LLM_DOWNLOAD_NOTE
import io.github.qilaiwing.eta.agent.pixiv.PixivToolExecutor.Companion.sanitizeForLlm
import org.json.JSONObject

internal fun PixivToolExecutor.handleDownload(args: JSONObject): AgentModelClient.ToolResult {
    val illustId = PixivUrlParser.parseIllustId(args.optString("illust_id"))
    if (illustId.isNullOrEmpty()) {
        return failure(
            action = PixivActivityPayload.ACTION_DOWNLOAD,
            code = PixivErrorCode.INVALID_ARGUMENT,
            message = "action=download 缺少有效的纯数字 illust_id。",
        )
    }
    val requestedPageOneBased = when {
        args.has("page") -> args.optInt("page", 0)
        args.has("page_index") -> args.optInt("page_index", 0)
        else -> 0
    }
    if (requestedPageOneBased < 0) {
        return failure(
            action = PixivActivityPayload.ACTION_DOWNLOAD,
            code = PixivErrorCode.INVALID_ARGUMENT,
            message = "action=download 的 page 不能为负数（传 0 或省略表示下载整组全部页面）。",
        )
    }
    val qualityOverride = args.optString("quality").trim().takeIf { it.isNotEmpty() }
        ?.let { PixivImageQuality.fromWireValue(it) }

    return runSafely(PixivActivityPayload.ACTION_DOWNLOAD) {
        val dataSource = dataSourceProvider()
        requireLoggedIn(dataSource)
        val illust = dataSource.fetchIllustDetail(illustId)
        runController.throwIfCancelled()

        val pageIndices = if (requestedPageOneBased > 0) {
            val zeroBased = requestedPageOneBased - 1
            if (zeroBased !in illust.pages.indices) {
                throw PixivException(
                    PixivErrorCode.INVALID_ARGUMENT,
                    "页码越界：作品 #$illustId 共 ${illust.pages.size} 页。",
                )
            }
            listOf(zeroBased)
        } else {
            null
        }

        val downloadResult = dataSource.downloadIllust(
            illust = illust,
            pageIndices = pageIndices,
            quality = qualityOverride,
            checkCancelled = { runController.throwIfCancelled() },
        )
        runController.throwIfCancelled()

        val payload = PixivActivityPayload(
            action = PixivActivityPayload.ACTION_DOWNLOAD,
            download = PixivCardDownload.from(downloadResult),
            total = downloadResult.pageCount,
        ).enforceBudget()

        val llmJson = enforceLlmBudget(
            JSONObject()
                .put("ok", true)
                .put("action", PixivActivityPayload.ACTION_DOWNLOAD)
                .put("illust_id", downloadResult.illustId)
                .put("title", sanitizeForLlm(downloadResult.title, 80))
                .put("artist", sanitizeForLlm(downloadResult.artistName, 48))
                .put("saved_pages", downloadResult.pageCount)
                .put("total_bytes", downloadResult.totalBytes)
                .put("save_dir", sanitizeForLlm(downloadResult.relativeDir, 80))
                .put("first_file_name", sanitizeForLlm(downloadResult.firstFileName, 100))
                .put("display_note", LLM_DOWNLOAD_NOTE),
        )
        AgentModelClient.ToolResult(
            content = llmJson,
            images = emptyList(),
            command = payload.encode(),
        )
    }
}
