package io.github.qilaiwing.eta.agent.manga

import java.nio.charset.StandardCharsets
import org.json.JSONArray
import org.json.JSONObject
internal fun MangaToolExecutor.buildFavoritesLlmJson(favPage: MangaFavoritesPage): String {
    val safeFolderId = sanitizeIdForLlm(favPage.folderId).ifEmpty { "0" }
    val safeFolderName = sanitizeNoUrls(favPage.folderName.take(160)).take(48)
    val safeOrder = sanitizeNoUrls(favPage.order.take(32)).take(24)
    var maxFolders = minOf(favPage.folders.size, MangaToolExecutor.MAX_LLM_FOLDERS)
    var maxItems = minOf(favPage.items.size, MangaToolExecutor.MAX_LLM_SEARCH_ITEMS)
    while (true) {
        val foldersArr = JSONArray()
        for (i in 0 until maxFolders) {
            val folder = favPage.folders[i]
            val fObj = JSONObject()
                .put("folder_id", sanitizeIdForLlm(folder.folderId))
                .put("name", sanitizeNoUrls(folder.name.take(160)).take(40))
            if (folder.count != null) {
                fObj.put("count", folder.count)
            }
            foldersArr.put(fObj)
        }
        val itemsArr = JSONArray()
        for (i in 0 until maxItems) {
            val item = favPage.items[i]
            itemsArr.put(
                JSONObject()
                    .put("album_id", sanitizeIdForLlm(item.albumId))
                    .put("title", sanitizeNoUrls(item.title.take(500)).take(100))
                    .put("author", sanitizeNoUrls(item.author.take(200)).take(40))
                    .put("category", sanitizeNoUrls(item.category.take(160)).take(32))
                    .put("add_date", sanitizeNoUrls(item.addDate.take(120)).take(24)),
            )
        }
        val text = JSONObject()
            .put("ok", true)
            .put("action", MangaActivityPayload.ACTION_FAVORITES)
            .put("folder_id", safeFolderId)
            .put("folder_name", safeFolderName)
            .put("order", safeOrder)
            .put("page", favPage.page)
            .put("total", favPage.total)
            .put("returned_count", maxItems)
            .put("folders", foldersArr)
            .put("items", itemsArr)
            .put("display_note", MangaToolExecutor.LLM_DISPLAY_NOTE)
            .toString()
        if (text.toByteArray(StandardCharsets.UTF_8).size <= MangaToolExecutor.MAX_LLM_CONTENT_BYTES) {
            return text
        }
        when {
            maxItems > 0 -> maxItems = (maxItems - 2).coerceAtLeast(0)
            maxFolders > 0 -> maxFolders = (maxFolders - 4).coerceAtLeast(0)
            else -> return JSONObject()
                .put("ok", true)
                .put("action", MangaActivityPayload.ACTION_FAVORITES)
                .put("folder_id", safeFolderId)
                .put("total", favPage.total)
                .put("folders", JSONArray())
                .put("items", JSONArray())
                .put("display_note", MangaToolExecutor.LLM_DISPLAY_NOTE)
                .toString()
        }
    }
}

internal fun MangaToolExecutor.buildSearchLlmJson(page: MangaSearchPage): String {
    var maxItems = minOf(page.items.size, MangaToolExecutor.MAX_LLM_SEARCH_ITEMS)
    while (maxItems >= 0) {
        val arr = JSONArray()
        for (i in 0 until maxItems) {
            val item = page.items[i]
            arr.put(
                JSONObject()
                    .put("album_id", sanitizeIdForLlm(item.albumId))
                    .put("title", sanitizeNoUrls(item.title.take(500)).take(100))
                    .put("author", sanitizeNoUrls(item.author.take(200)).take(40))
                    .put("category", sanitizeNoUrls(item.category.take(160)).take(32))
                    .put("add_date", sanitizeNoUrls(item.addDate.take(120)).take(24)),
            )
        }
        val text = JSONObject()
            .put("ok", true)
            .put("action", MangaActivityPayload.ACTION_SEARCH)
            .put("query", sanitizeNoUrls(page.query.take(300)).take(80))
            .put("scope", sanitizeNoUrls(page.scope.ifBlank { MangaSearchScope.ALL.wireValue }).take(24))
            .put("order", sanitizeNoUrls(page.order.take(32)).take(24))
            .put("page", page.page)
            .put("total", page.total)
            .put("returned_count", maxItems)
            .put("items", arr)
            .put("display_note", MangaToolExecutor.LLM_DISPLAY_NOTE)
            .toString()
        if (text.toByteArray(StandardCharsets.UTF_8).size <= MangaToolExecutor.MAX_LLM_CONTENT_BYTES || maxItems == 0) {
            return text
        }
        maxItems -= 2
        if (maxItems < 0) maxItems = 0
    }
    return JSONObject()
        .put("ok", true)
        .put("action", MangaActivityPayload.ACTION_SEARCH)
        .put("total", page.total)
        .put("items", JSONArray())
        .put("display_note", MangaToolExecutor.LLM_DISPLAY_NOTE)
        .toString()
}

internal fun MangaToolExecutor.buildBrowseLlmJson(
    page: MangaSearchPage,
    category: MangaBrowseCategory,
    timeRange: MangaTimeRange,
): String {
    val safeCategory = sanitizeNoUrls(page.category.ifBlank { category.wireValue }).take(32)
    val safeTimeRange = sanitizeNoUrls(page.timeRange.ifBlank { timeRange.wireValue }).take(24)
    var maxItems = minOf(page.items.size, MangaToolExecutor.MAX_LLM_SEARCH_ITEMS)
    while (maxItems >= 0) {
        val arr = JSONArray()
        for (i in 0 until maxItems) {
            val item = page.items[i]
            arr.put(
                JSONObject()
                    .put("album_id", sanitizeIdForLlm(item.albumId))
                    .put("title", sanitizeNoUrls(item.title.take(500)).take(100))
                    .put("author", sanitizeNoUrls(item.author.take(200)).take(40))
                    .put("category", sanitizeNoUrls(item.category.take(160)).take(32))
                    .put("add_date", sanitizeNoUrls(item.addDate.take(120)).take(24)),
            )
        }
        val text = JSONObject()
            .put("ok", true)
            .put("action", MangaActivityPayload.ACTION_BROWSE)
            .put("category", safeCategory)
            .put("time_range", safeTimeRange)
            .put("order", sanitizeNoUrls(page.order.take(32)).take(24))
            .put("page", page.page)
            .put("total", page.total)
            .put("returned_count", maxItems)
            .put("items", arr)
            .put("display_note", MangaToolExecutor.LLM_DISPLAY_NOTE)
            .toString()
        if (text.toByteArray(StandardCharsets.UTF_8).size <= MangaToolExecutor.MAX_LLM_CONTENT_BYTES || maxItems == 0) {
            return text
        }
        maxItems -= 2
        if (maxItems < 0) maxItems = 0
    }
    return JSONObject()
        .put("ok", true)
        .put("action", MangaActivityPayload.ACTION_BROWSE)
        .put("category", safeCategory)
        .put("time_range", safeTimeRange)
        .put("total", page.total)
        .put("items", JSONArray())
        .put("display_note", MangaToolExecutor.LLM_DISPLAY_NOTE)
        .toString()
}

internal fun MangaToolExecutor.buildAlbumLlmJson(
    action: String,
    detail: MangaAlbumDetail,
    targetChapter: MangaChapterBrief,
    targetPageIndex: Int,
    savedProgress: MangaProgress?,
): String {
    val cleanDescSource = sanitizeNoUrls(detail.description.take(MangaToolExecutor.MAX_DESC_SANITIZE_INPUT))
    val safeAlbumId = sanitizeIdForLlm(detail.albumId)
    val safeTotalViews = sanitizeNoUrls(detail.totalViews.take(120)).take(24)
    val safeLikes = sanitizeNoUrls(detail.likes.take(120)).take(24)
    var maxChapters = minOf(detail.chapters.size, MangaToolExecutor.MAX_LLM_CHAPTERS)
    var descLimit = 300
    var maxTags = 15
    while (true) {
        val chaptersArr = JSONArray()
        for (i in 0 until maxChapters) {
            val ch = detail.chapters[i]
            chaptersArr.put(
                JSONObject()
                    .put("chapter_id", sanitizeIdForLlm(ch.chapterId))
                    .put("sort", ch.sort)
                    .put("title", sanitizeNoUrls(ch.title.take(200)).take(48)),
            )
        }
        val obj = JSONObject()
            .put("ok", true)
            .put("action", action.take(32))
            .put("album_id", safeAlbumId)
            .put("title", sanitizeNoUrls(detail.title.take(500)).take(140))
            .put("authors", JSONArray(detail.authors.take(5).map { sanitizeNoUrls(it.take(200)).take(40) }))
            .put("tags", JSONArray(detail.tags.take(maxTags).map { sanitizeNoUrls(it.take(120)).take(32) }))
            .put("description", cleanDescSource.take(descLimit))
            .put("total_views", safeTotalViews)
            .put("likes", safeLikes)
            .put("total_photos", detail.totalPhotos)
            .put("chapter_count", detail.chapters.size)
            .put("chapters", chaptersArr)
            .put(
                "target",
                JSONObject()
                    .put("chapter_id", sanitizeIdForLlm(targetChapter.chapterId))
                    .put("chapter_index", targetChapter.sort)
                    .put("chapter_title", sanitizeNoUrls(targetChapter.title.take(200)).take(48))
                    .put("page_index", targetPageIndex + 1),
            )
            .put("display_note", MangaToolExecutor.LLM_DISPLAY_NOTE)
        if (savedProgress != null) {
            obj.put(
                "saved_progress",
                JSONObject()
                    .put("chapter_id", sanitizeIdForLlm(savedProgress.chapterId))
                    .put("chapter_index", savedProgress.chapterIndex)
                    .put("page_index", savedProgress.displayPageNumber),
            )
        }
        val text = obj.toString()
        if (text.toByteArray(StandardCharsets.UTF_8).size <= MangaToolExecutor.MAX_LLM_CONTENT_BYTES) {
            return text
        }
        when {
            maxChapters > 4 -> maxChapters /= 2
            descLimit > 0 -> descLimit = 0
            maxTags > 0 -> maxTags = 0
            maxChapters > 0 -> maxChapters = 0
            else -> return JSONObject()
                .put("ok", true)
                .put("action", action.take(32))
                .put("album_id", safeAlbumId)
                .put("title", sanitizeNoUrls(detail.title.take(200)).take(60))
                .put("chapter_count", detail.chapters.size)
                .put("display_note", MangaToolExecutor.LLM_DISPLAY_NOTE)
                .toString()
        }
    }
}

internal fun MangaToolExecutor.buildDownloadLlmJson(result: MangaExportResult): String {
    val obj = JSONObject()
        .put("ok", true)
        .put("action", MangaActivityPayload.ACTION_DOWNLOAD)
        .put("album_id", sanitizeIdForLlm(result.albumId))
        .put("album_title", sanitizeNoUrls(result.albumTitle.take(400)).take(120))
        .put("format", result.format.wireValue)
        .put("download_scope", result.downloadScope)
        .put("chapter_count", result.chapterCount)
        .put("page_count", result.pageCount)
        .put("file_name", sanitizeNoUrls(result.fileName.take(200)).take(120))
        .put("relative_path", sanitizeNoUrls(result.relativePath.take(300)).take(180))
        .put("file_size_bytes", result.fileSizeBytes)
        .put("display_note", MangaToolExecutor.LLM_DOWNLOAD_NOTE)
    if (result.downloadScope == MangaDownloadSummary.SCOPE_CHAPTER && result.chapterTitle.isNotBlank()) {
        obj.put("chapter_title", sanitizeNoUrls(result.chapterTitle.take(200)).take(64))
    }
    val text = obj.toString()
    if (text.toByteArray(StandardCharsets.UTF_8).size <= MangaToolExecutor.MAX_LLM_CONTENT_BYTES) {
        return text
    }
    return JSONObject()
        .put("ok", true)
        .put("action", MangaActivityPayload.ACTION_DOWNLOAD)
        .put("album_id", sanitizeIdForLlm(result.albumId))
        .put("format", result.format.wireValue)
        .put("chapter_count", result.chapterCount)
        .put("page_count", result.pageCount)
        .put("file_name", sanitizeNoUrls(result.fileName.take(80)).take(64))
        .put("relative_path", sanitizeNoUrls(result.relativePath.take(120)).take(96))
        .put("file_size_bytes", result.fileSizeBytes)
        .put("display_note", MangaToolExecutor.LLM_DOWNLOAD_NOTE)
        .toString()
}
