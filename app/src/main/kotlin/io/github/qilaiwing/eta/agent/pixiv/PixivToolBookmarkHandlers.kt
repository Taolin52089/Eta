package io.github.qilaiwing.eta.agent.pixiv

import io.github.qilaiwing.eta.agent.model.provider.AgentModelClient
import io.github.qilaiwing.eta.agent.pixiv.PixivToolExecutor.Companion.LLM_NATIVE_CARD_NOTE
import io.github.qilaiwing.eta.agent.pixiv.PixivToolExecutor.Companion.MAX_CARD_ITEMS
import io.github.qilaiwing.eta.agent.pixiv.PixivToolExecutor.Companion.sanitizeForLlm
import io.github.qilaiwing.eta.agent.runtime.AgentRunCancelledException
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

internal fun PixivToolExecutor.handleBookmarks(args: JSONObject): AgentModelClient.ToolResult {
    val defaultRestrict = configProvider().bookmarkRestrict
    val restrict = PixivBookmarkRestrict.fromWireValue(args.optString("restrict"), defaultRestrict)
    val tag = args.optString("tag").trim().takeIf { it.isNotEmpty() }
    val page = args.optInt("page", 1).coerceIn(1, 10)

    return runSafely(PixivActivityPayload.ACTION_BOOKMARKS) {
        val dataSource = dataSourceProvider()
        val result = dataSource.fetchBookmarks(
            restrict = restrict,
            tag = tag,
            page = page,
        )
        runController.throwIfCancelled()

        val cardItems = result.items.take(MAX_CARD_ITEMS).map { PixivCardIllust.from(it) }
        val safePage = result.page.coerceIn(1, 10)
        val nextCursor = PixivBatchPager.extractQueryParam(result.nextUrl, "max_bookmark_id").orEmpty()
        val hasNextApiPage = PixivBatchPager.computeHasNextApiPage(
            action = PixivActivityPayload.ACTION_BOOKMARKS,
            apiPage = safePage,
            nextUrl = result.nextUrl,
            nextBookmarkCursor = nextCursor,
        )
        val estimatedTotal = if (!hasNextApiPage) {
            result.items.size
        } else {
            maxOf(result.total, result.items.size + PixivBatchPager.PIXIV_PAGE_ESTIMATE)
        }
        val pagingMeta = PixivPagingMeta(
            action = PixivActivityPayload.ACTION_BOOKMARKS,
            restrict = restrict.wireValue,
            tag = sanitizeForLlm(tag.orEmpty(), 48),
            baseApiPage = safePage,
            apiPage = safePage,
            pageOffset = 0,
            batchIndex = 1,
            batchSize = MAX_CARD_ITEMS,
            hasMore = result.items.size > MAX_CARD_ITEMS || hasNextApiPage,
            hasNextApiPage = hasNextApiPage,
            estimatedTotal = estimatedTotal,
            nextBookmarkCursor = nextCursor,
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
            action = PixivActivityPayload.ACTION_BOOKMARKS,
            restrict = restrict.wireValue,
            tag = sanitizeForLlm(tag.orEmpty(), 48),
            page = safePage,
            total = result.total,
            hiddenR18Count = result.hiddenR18Count,
            items = cardItems,
            paging = pagingMeta,
        ).enforceBudget()

        val llmJson = buildIllustListLlmJson(
            action = PixivActivityPayload.ACTION_BOOKMARKS,
            result = result,
            extraFields = buildMap {
                put("restrict", restrict.wireValue)
                if (!tag.isNullOrEmpty()) put("tag", sanitizeForLlm(tag, 48))
            },
        )
        AgentModelClient.ToolResult(
            content = llmJson,
            images = emptyList(),
            command = payload.encode(),
        )
    }
}

internal fun PixivToolExecutor.handleBookmark(args: JSONObject): AgentModelClient.ToolResult {
    val illustId = PixivUrlParser.parseIllustId(args.optString("illust_id"))
    if (illustId.isNullOrEmpty()) {
        return failure(
            action = PixivActivityPayload.ACTION_BOOKMARK,
            code = PixivErrorCode.INVALID_ARGUMENT,
            message = "action=bookmark 缺少有效的纯数字 illust_id。",
        )
    }
    val op = args.optString("bookmark_action").trim().lowercase()
    val defaultRestrict = configProvider().bookmarkRestrict
    val restrict = PixivBookmarkRestrict.fromWireValue(args.optString("restrict"), defaultRestrict)

    return when (op) {
        "add" -> runSafely(PixivActivityPayload.ACTION_BOOKMARK) {
            val dataSource = dataSourceProvider()
            requireLoggedIn(dataSource)
            val tags = parseTagsArray(args.optJSONArray("tags"))
            dataSource.addBookmark(illustId = illustId, restrict = restrict, tags = tags)
            runController.throwIfCancelled()

            val cached = dataSource.getCachedIllust(illustId)
            val safeTitle = sanitizeForLlm(cached?.title.orEmpty(), 80)
            val safeArtist = sanitizeForLlm(cached?.userName.orEmpty(), 48)
            val msg = if (safeTitle.isNotEmpty()) {
                "已收藏「$safeTitle」(#$illustId)"
            } else {
                "已收藏作品 #$illustId"
            }
            val payload = PixivActivityPayload(
                action = PixivActivityPayload.ACTION_BOOKMARK,
                bookmark = PixivCardBookmark(
                    bookmarkAction = "add",
                    illustId = illustId,
                    title = safeTitle,
                    artistName = safeArtist,
                    restrict = restrict.wireValue,
                    confirmed = true,
                    message = msg,
                ),
            ).enforceBudget()
            val llmJson = enforceLlmBudget(
                JSONObject()
                    .put("ok", true)
                    .put("action", PixivActivityPayload.ACTION_BOOKMARK)
                    .put("bookmark_action", "add")
                    .put("illust_id", illustId)
                    .put("title", safeTitle)
                    .put("restrict", restrict.wireValue)
                    .put("message", msg)
                    .put("display_note", LLM_NATIVE_CARD_NOTE),
            )
            AgentModelClient.ToolResult(
                content = llmJson,
                images = emptyList(),
                command = payload.encode(),
            )
        }

        "remove" -> runSafely(PixivActivityPayload.ACTION_BOOKMARK) {
            // 高危写操作护栏：绝不直接调用 deleteBookmark！先核实登录与作品信息，仅返回 CONFIRM_REQUIRED 确认卡
            val dataSource = dataSourceProvider()
            requireLoggedIn(dataSource)
            val boundUserId = dataSource.currentAccount()?.userId.orEmpty().trim()
            val verified = dataSource.getCachedIllust(illustId) ?: try {
                dataSource.fetchIllustDetail(illustId)
            } catch (ce: CancellationException) {
                throw ce
            } catch (ace: AgentRunCancelledException) {
                throw ace
            } catch (_: Throwable) {
                null
            }
            runController.throwIfCancelled()

            val safeTitle = sanitizeForLlm(verified?.title.orEmpty(), 80)
            val safeArtist = sanitizeForLlm(verified?.userName.orEmpty(), 48)
            val label = if (safeTitle.isNotEmpty()) "「$safeTitle」(#$illustId)" else "#$illustId"
            val payload = PixivActivityPayload(
                action = PixivActivityPayload.ACTION_BOOKMARK,
                confirmRequired = true,
                errorCode = PixivErrorCode.CONFIRM_REQUIRED.name,
                bookmark = PixivCardBookmark(
                    bookmarkAction = "remove",
                    illustId = illustId,
                    title = safeTitle,
                    artistName = safeArtist,
                    restrict = restrict.wireValue,
                    confirmed = false,
                    message = "确认取消收藏 $label？",
                    accountUserId = boundUserId,
                ),
            ).enforceBudget()
            val llmJson = enforceLlmBudget(
                JSONObject()
                    .put("ok", false)
                    .put("code", PixivErrorCode.CONFIRM_REQUIRED.name)
                    .put("confirm_required", true)
                    .put("executed", false)
                    .put("action", PixivActivityPayload.ACTION_BOOKMARK)
                    .put("bookmark_action", "remove")
                    .put("illust_id", illustId)
                    .put("title", safeTitle)
                    .put(
                        "message",
                        "取消收藏属于破坏性操作，已在聊天界面为 $label 生成确认卡片，尚未在服务端执行。请提醒用户点击卡片上的确认按钮以完成取消收藏。",
                    ),
            )
            AgentModelClient.ToolResult(
                content = llmJson,
                images = emptyList(),
                command = payload.encode(),
            )
        }

        else -> failure(
            action = PixivActivityPayload.ACTION_BOOKMARK,
            code = PixivErrorCode.INVALID_ARGUMENT,
            message = "action=bookmark 必须提供 bookmark_action（add 或 remove）。",
        )
    }
}
