package io.github.qilaiwing.eta.agent.pixiv

import io.github.qilaiwing.eta.agent.model.provider.AgentModelClient
import io.github.qilaiwing.eta.agent.pixiv.PixivToolExecutor.Companion.MAX_CARD_ITEMS
import io.github.qilaiwing.eta.agent.pixiv.PixivToolExecutor.Companion.sanitizeForLlm
import java.io.IOException
import org.json.JSONObject

private sealed interface ArtistLookupResult {
    data class Found(val userId: String) : ArtistLookupResult
    data class NotFound(val candidates: List<Pair<String, String>>) : ArtistLookupResult
}

private fun isUrlLikeInput(raw: String): Boolean =
    raw.contains("://") ||
        raw.contains("pixiv.net", ignoreCase = true) ||
        raw.contains("pximg.net", ignoreCase = true) ||
        raw.startsWith("http:", ignoreCase = true) ||
        raw.startsWith("https:", ignoreCase = true)

internal fun PixivToolExecutor.handleArtist(args: JSONObject): AgentModelClient.ToolResult {
    val rawArtistId = args.optString("artist_id").trim()
    val rawArtistName = args.optString("artist_name").trim()
    val page = args.optInt("page", 1).coerceIn(1, 20)

    val artistIdFromIdArg = PixivUrlParser.parseArtistId(rawArtistId)
    if (!artistIdFromIdArg.isNullOrEmpty()) {
        return executeArtist(artistIdFromIdArg, page)
    }

    if (rawArtistName.isNotEmpty()) {
        if (isUrlLikeInput(rawArtistName)) {
            return failure(
                action = PixivActivityPayload.ACTION_ARTIST,
                code = PixivErrorCode.INVALID_ARGUMENT,
                message = "action=artist 的 artist_name 不能为 URL，请传画师昵称或纯数字 artist_id。",
            )
        }
        val cleanArtistName = rawArtistName.take(80).trim()
        PixivUrlParser.parseArtistId(cleanArtistName)?.let { uid ->
            return executeArtist(uid, page)
        }
        if (cleanArtistName.isNotEmpty()) {
            return executeArtistByName(cleanArtistName, page)
        }
    }

    if (rawArtistId.isNotEmpty() && !isUrlLikeInput(rawArtistId)) {
        val cleanFallbackName = rawArtistId.take(80).trim()
        if (cleanFallbackName.isNotEmpty()) {
            return executeArtistByName(cleanFallbackName, page)
        }
    }

    return failure(
        action = PixivActivityPayload.ACTION_ARTIST,
        code = PixivErrorCode.INVALID_ARGUMENT,
        message = "action=artist 缺少有效的 artist_id 或 artist_name。",
    )
}

internal fun PixivToolExecutor.executeArtist(
    artistId: String,
    page: Int,
): AgentModelClient.ToolResult = runSafely(PixivActivityPayload.ACTION_ARTIST) {
    val dataSource = dataSourceProvider()
    buildArtistToolResult(dataSource = dataSource, artistId = artistId, page = page)
}

internal fun PixivToolExecutor.executeArtistByName(
    artistName: String,
    page: Int,
): AgentModelClient.ToolResult = runSafely(
    action = PixivActivityPayload.ACTION_ARTIST,
    query = sanitizeForLlm(artistName, 80),
) {
    val dataSource = dataSourceProvider()
    when (val lookup = resolveArtistIdByName(dataSource, artistName)) {
        is ArtistLookupResult.Found -> {
            runController.throwIfCancelled()
            buildArtistToolResult(dataSource = dataSource, artistId = lookup.userId, page = page)
        }
        is ArtistLookupResult.NotFound -> {
            val safeQuery = sanitizeForLlm(artistName, 40)
            val candidateHint = if (lookup.candidates.isNotEmpty()) {
                "，相近候选：" + lookup.candidates.joinToString("、") { (uid, name) ->
                    "$name(UID:$uid)"
                }
            } else {
                "，请核对画师名或直接提供画师 UID。"
            }
            failure(
                action = PixivActivityPayload.ACTION_ARTIST,
                code = PixivErrorCode.NOT_FOUND,
                message = "未找到精确匹配的 Pixiv 画师「$safeQuery」$candidateHint",
                query = sanitizeForLlm(artistName, 80),
                artistCandidates = lookup.candidates,
            )
        }
    }
}

private suspend fun PixivToolExecutor.resolveArtistIdByName(
    dataSource: PixivDataSource,
    artistName: String,
): ArtistLookupResult {
    val cleanName = artistName.trim().take(80).trim()
    var userSearchFailure: Throwable? = null
    val userCandidates = try {
        dataSource.searchUsers(cleanName)
    } catch (e: PixivException) {
        if (e.code == PixivErrorCode.AUTH_REQUIRED || e.code == PixivErrorCode.RATE_LIMITED) {
            throw e
        }
        userSearchFailure = e
        emptyList()
    } catch (e: IOException) {
        userSearchFailure = e
        emptyList()
    }

    val matchedUser = userCandidates.firstOrNull {
        it.userId.isNotBlank() &&
            (
                it.name.trim().equals(cleanName, ignoreCase = true) ||
                    it.account.trim().equals(cleanName, ignoreCase = true)
                )
    } ?: if (cleanName.length >= 2) {
        userCandidates.firstOrNull {
            it.userId.isNotBlank() &&
                (
                    it.name.trim().contains(cleanName, ignoreCase = true) ||
                        it.account.trim().contains(cleanName, ignoreCase = true)
                    )
        }
    } else {
        null
    }

    if (matchedUser != null && matchedUser.userId.isNotBlank()) {
        return ArtistLookupResult.Found(matchedUser.userId)
    }

    runController.throwIfCancelled()
    val searchFallback = try {
        dataSource.searchIllust(
            word = cleanName,
            target = PixivSearchTarget.PARTIAL_TAG,
            sort = PixivSearchSort.POPULAR_DESC,
            hideAi = false,
            page = 1,
        )
    } catch (e: PixivException) {
        if (e.code == PixivErrorCode.AUTH_REQUIRED || e.code == PixivErrorCode.RATE_LIMITED) {
            throw e
        }
        if (userSearchFailure != null) throw e
        null
    } catch (e: IOException) {
        if (userSearchFailure != null) throw e
        null
    }

    val items = searchFallback?.items.orEmpty()
    val fallbackId = items.firstOrNull {
        it.userId.isNotBlank() &&
            (
                it.userName.trim().equals(cleanName, ignoreCase = true) ||
                    it.userAccount.trim().equals(cleanName, ignoreCase = true)
                )
    }?.userId?.takeIf { it.isNotBlank() }
        ?: if (cleanName.length >= 2) {
            items.firstOrNull {
                it.userId.isNotBlank() &&
                    (
                        it.userName.trim().contains(cleanName, ignoreCase = true) ||
                            it.userAccount.trim().contains(cleanName, ignoreCase = true)
                        )
            }?.userId?.takeIf { it.isNotBlank() }
        } else {
            null
        }

    if (fallbackId != null) {
        return ArtistLookupResult.Found(fallbackId)
    }

    val suggestedCandidates = LinkedHashMap<String, String>(3)
    for (user in userCandidates) {
        if (suggestedCandidates.size >= 3) break
        val uid = PixivUrlParser.parseStrictNumericId(user.userId) ?: continue
        val name = sanitizeForLlm(user.name, 40).ifBlank { sanitizeForLlm(user.account, 40) }
        if (name.isNotBlank()) {
            suggestedCandidates.putIfAbsent(uid, name)
        }
    }
    for (item in items) {
        if (suggestedCandidates.size >= 3) break
        val uid = PixivUrlParser.parseStrictNumericId(item.userId) ?: continue
        val name = sanitizeForLlm(item.userName, 40).ifBlank { sanitizeForLlm(item.userAccount, 40) }
        if (name.isNotBlank()) {
            suggestedCandidates.putIfAbsent(uid, name)
        }
    }
    return ArtistLookupResult.NotFound(
        candidates = suggestedCandidates.entries.map { (uid, name) -> uid to name },
    )
}

private suspend fun PixivToolExecutor.buildArtistToolResult(
    dataSource: PixivDataSource,
    artistId: String,
    page: Int,
): AgentModelClient.ToolResult {
    val result = dataSource.fetchArtist(userId = artistId, page = page)
    runController.throwIfCancelled()

    val cardItems = result.illusts.take(MAX_CARD_ITEMS).map { PixivCardIllust.from(it) }
    val safePage = result.page.coerceIn(1, 20)
    val hasNextApiPage = PixivBatchPager.computeHasNextApiPage(
        action = PixivActivityPayload.ACTION_ARTIST,
        apiPage = safePage,
        nextUrl = result.nextUrl,
        nextBookmarkCursor = null,
    )
    val exactTotal = result.user.totalIllusts.coerceAtLeast(0)
    val estimatedTotal = when {
        exactTotal > 0 -> exactTotal
        !hasNextApiPage -> result.illusts.size
        else -> result.illusts.size + PixivBatchPager.PIXIV_PAGE_ESTIMATE
    }
    val pagingMeta = PixivPagingMeta(
        action = PixivActivityPayload.ACTION_ARTIST,
        artistId = artistId,
        baseApiPage = safePage,
        apiPage = safePage,
        pageOffset = 0,
        batchIndex = 1,
        batchSize = MAX_CARD_ITEMS,
        hasMore = result.illusts.size > MAX_CARD_ITEMS || hasNextApiPage,
        hasNextApiPage = hasNextApiPage,
        estimatedTotal = estimatedTotal,
    ).normalized()
    dataSource.batchPager?.seedPage(
        meta = pagingMeta,
        apiPage = safePage,
        rawItems = result.illusts,
        nextUrl = result.nextUrl,
        existingHiddenR18 = result.hiddenR18Count,
        exactTotal = exactTotal,
    )
    val payload = PixivActivityPayload(
        action = PixivActivityPayload.ACTION_ARTIST,
        page = safePage,
        total = result.illusts.size,
        hiddenR18Count = result.hiddenR18Count,
        artist = PixivCardArtist.from(result.user),
        items = cardItems,
        paging = pagingMeta,
    ).enforceBudget()

    val llmJson = buildArtistLlmJson(result)
    return AgentModelClient.ToolResult(
        content = llmJson,
        images = emptyList(),
        command = payload.encode(),
    )
}
