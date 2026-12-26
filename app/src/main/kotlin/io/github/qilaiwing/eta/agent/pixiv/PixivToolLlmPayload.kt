package io.github.qilaiwing.eta.agent.pixiv

import io.github.qilaiwing.eta.agent.pixiv.PixivToolExecutor.Companion.LLM_NATIVE_CARD_NOTE
import io.github.qilaiwing.eta.agent.pixiv.PixivToolExecutor.Companion.MAX_LLM_CONTENT_BYTES
import io.github.qilaiwing.eta.agent.pixiv.PixivToolExecutor.Companion.MAX_LLM_LIST_ITEMS
import io.github.qilaiwing.eta.agent.pixiv.PixivToolExecutor.Companion.sanitizeForLlm
import java.nio.charset.StandardCharsets
import org.json.JSONArray
import org.json.JSONObject

internal fun requireLoggedIn(dataSource: PixivDataSource) {
    val acc = dataSource.currentAccount()
    if (acc == null || acc.expired) {
        val msg = if (acc != null && acc.expired) {
            "Pixiv 登录已过期，请前往「设置 → Magic Room → Pixiv 画廊」重新登录。"
        } else {
            PixivAuthManager.AUTH_REQUIRED_MESSAGE
        }
        throw PixivException(PixivErrorCode.AUTH_REQUIRED, msg)
    }
}

internal fun parseTagsArray(arr: JSONArray?): List<String> {
    if (arr == null || arr.length() == 0) return emptyList()
    return buildList {
        for (i in 0 until minOf(arr.length(), 10)) {
            val item = arr.optString(i).trim()
            if (item.isNotEmpty()) add(item.take(40))
        }
    }
}

internal fun buildIllustListLlmJson(
    action: String,
    result: PixivIllustListResult,
    extraFields: Map<String, Any>,
): String {
    val root = JSONObject()
        .put("ok", true)
        .put("action", action)
        .put("page", result.page)
        .put("count", result.items.size)
        .put("has_next", !result.nextUrl.isNullOrBlank())
        .put("hidden_r18_count", result.hiddenR18Count)
        .put("display_note", LLM_NATIVE_CARD_NOTE)
    for ((k, v) in extraFields) {
        root.put(k, v)
    }
    val itemsArr = JSONArray()
    for (item in result.items.take(MAX_LLM_LIST_ITEMS)) {
        itemsArr.put(illustSummaryJson(item))
    }
    root.put("items", itemsArr)
    return enforceLlmBudget(root)
}

internal fun buildSingleIllustLlmJson(illust: PixivIllust): String {
    val tagsArr = JSONArray()
    illust.tags.take(10).forEach { tagsArr.put(sanitizeForLlm(it, 36)) }
    val root = JSONObject()
        .put("ok", true)
        .put("action", PixivActivityPayload.ACTION_ILLUST)
        .put("illust_id", illust.id)
        .put("title", sanitizeForLlm(illust.title, 100))
        .put("artist_id", illust.userId)
        .put("artist", sanitizeForLlm(illust.userName, 56))
        .put("page_count", illust.effectivePageCount)
        .put("bookmarks", illust.totalBookmarks)
        .put("views", illust.totalView)
        .put("create_date", sanitizeForLlm(illust.createDate, 32))
        .put("is_bookmarked", illust.isBookmarked)
        .put("is_r18", illust.isR18)
        .put("is_ai", illust.isAiGenerated)
        .put("caption", sanitizeForLlm(illust.caption, 280))
        .put("tags", tagsArr)
        .put("display_note", LLM_NATIVE_CARD_NOTE)
    return enforceLlmBudget(root)
}

internal fun buildArtistLlmJson(result: PixivArtistResult): String {
    val itemsArr = JSONArray()
    for (item in result.illusts.take(MAX_LLM_LIST_ITEMS)) {
        itemsArr.put(illustSummaryJson(item))
    }
    val root = JSONObject()
        .put("ok", true)
        .put("action", PixivActivityPayload.ACTION_ARTIST)
        .put("artist_id", result.user.userId)
        .put("artist", sanitizeForLlm(result.user.name, 56))
        .put("account", sanitizeForLlm(result.user.account, 40))
        .put("comment", sanitizeForLlm(result.user.comment, 200))
        .put("is_followed", result.user.isFollowed)
        .put("total_illusts", result.user.totalIllusts)
        .put("total_manga", result.user.totalManga)
        .put("page", result.page)
        .put("count", result.illusts.size)
        .put("hidden_r18_count", result.hiddenR18Count)
        .put("items", itemsArr)
        .put("display_note", LLM_NATIVE_CARD_NOTE)
    return enforceLlmBudget(root)
}

internal fun illustSummaryJson(item: PixivIllust): JSONObject {
    val tagsArr = JSONArray()
    item.tags.take(5).forEach { tagsArr.put(sanitizeForLlm(it, 28)) }
    return JSONObject()
        .put("id", item.id)
        .put("title", sanitizeForLlm(item.title, 72))
        .put("artist_id", item.userId)
        .put("artist", sanitizeForLlm(item.userName, 40))
        .put("pages", item.effectivePageCount)
        .put("bookmarks", item.totalBookmarks)
        .put("is_bookmarked", item.isBookmarked)
        .put("is_r18", item.isR18)
        .put("tags", tagsArr)
}

internal fun enforceLlmBudget(root: JSONObject): String {
    var encoded = root.toString()
    if (encoded.toByteArray(StandardCharsets.UTF_8).size <= MAX_LLM_CONTENT_BYTES) {
        return encoded
    }
    // 若仍超出 8KB，逐步缩减 items 与 caption 字段
    if (root.has("caption")) {
        root.put("caption", root.optString("caption").take(80))
    }
    if (root.has("comment")) {
        root.put("comment", root.optString("comment").take(80))
    }
    val items = root.optJSONArray("items")
    if (items != null) {
        while (items.length() > 0 && root.toString().toByteArray(StandardCharsets.UTF_8).size > MAX_LLM_CONTENT_BYTES) {
            items.remove(items.length() - 1)
        }
        root.put("truncated", true)
    }
    encoded = root.toString()
    if (encoded.toByteArray(StandardCharsets.UTF_8).size <= MAX_LLM_CONTENT_BYTES) {
        return encoded
    }
    return JSONObject()
        .put("ok", root.optBoolean("ok", false))
        .put("action", root.optString("action"))
        .put("truncated", true)
        .put("display_note", LLM_NATIVE_CARD_NOTE)
        .toString()
}
