package io.github.qilaiwing.eta.agent.manga

import io.github.qilaiwing.eta.agent.model.provider.AgentModelClient
import org.json.JSONObject
internal fun MangaToolExecutor.handleDownload(args: JSONObject): AgentModelClient.ToolResult {
    val albumId = sanitizeAlbumId(args.optString("album_id"))
    if (albumId.isEmpty()) {
        return failure(
            action = MangaActivityPayload.ACTION_DOWNLOAD,
            code = MangaErrorCode.INVALID_ARGUMENT,
            message = "action=download 缺少有效的纯数字 album_id。",
        )
    }
    val format = MangaExportFormat.fromWireValue(args.optString("format"))
    val rawChapterId = args.optString("chapter_id").trim()
    val requestedChapterId = sanitizeFolderId(rawChapterId)
    if (rawChapterId.isNotEmpty() && requestedChapterId.isEmpty()) {
        return failure(
            action = MangaActivityPayload.ACTION_DOWNLOAD,
            code = MangaErrorCode.INVALID_ARGUMENT,
            message = "action=download 的 chapter_id 必须为纯数字。",
        )
    }
    val hasChapterIndex = args.has("chapter_index") && !args.isNull("chapter_index")
    val requestedChapterIndex = if (hasChapterIndex) args.optInt("chapter_index", -1) else -1
    if (hasChapterIndex && requestedChapterIndex <= 0) {
        return failure(
            action = MangaActivityPayload.ACTION_DOWNLOAD,
            code = MangaErrorCode.INVALID_ARGUMENT,
            message = "action=download 的 chapter_index 必须为正整数（从 1 开始）。",
        )
    }
    val explicitSingleChapter = requestedChapterId.isNotEmpty() || requestedChapterIndex > 0

    return runSafely(MangaActivityPayload.ACTION_DOWNLOAD) {
        val detail = dataSourceProvider().fetchAlbum(albumId)
        runController.throwIfCancelled()

        val allChapters = detail.chapters.ifEmpty {
            listOf(MangaChapterBrief(chapterId = detail.albumId, title = "第1话", sort = 1))
        }
        val chaptersToExport: List<MangaChapterBrief>
        val isSingleChapter: Boolean
        if (explicitSingleChapter) {
            val target = resolveExplicitChapterForDownload(
                chapters = allChapters,
                requestedChapterId = requestedChapterId,
                requestedChapterIndex = requestedChapterIndex,
            ) ?: return@runSafely failure(
                action = MangaActivityPayload.ACTION_DOWNLOAD,
                code = MangaErrorCode.NOT_FOUND,
                message = if (requestedChapterId.isNotEmpty()) {
                    "未找到指定章节（chapter_id=$requestedChapterId），该漫画共 ${allChapters.size} 话。"
                } else {
                    "未找到第 $requestedChapterIndex 话，该漫画共 ${allChapters.size} 话。"
                },
            )
            chaptersToExport = listOf(target)
            isSingleChapter = true
        } else {
            chaptersToExport = allChapters
            isSingleChapter = false
        }

        val checkCancelled: () -> Unit = { runController.throwIfCancelled() }
        val result = if (downloadHandler != null) {
            downloadHandler.invoke(detail, chaptersToExport, isSingleChapter, format, checkCancelled)
        } else {
            val repo = (dataSourceProvider() as? MangaRepository) ?: MangaRuntime.get(appContext)
            MangaExporter.exportToDownloads(
                context = appContext,
                repository = repo,
                album = detail,
                chaptersToExport = chaptersToExport,
                isSingleChapter = isSingleChapter,
                format = format,
                checkCancelled = checkCancelled,
            )
        }
        runController.throwIfCancelled()

        val summary = MangaDownloadSummary(
            albumId = result.albumId,
            albumTitle = result.albumTitle,
            format = result.format.wireValue,
            downloadScope = result.downloadScope,
            chapterTitle = result.chapterTitle,
            chapterCount = result.chapterCount,
            pageCount = result.pageCount,
            fileName = result.fileName,
            relativePath = result.relativePath,
            fileSizeBytes = result.fileSizeBytes,
            contentUri = result.contentUri,
        )
        val payload = MangaActivityPayload(
            action = MangaActivityPayload.ACTION_DOWNLOAD,
            download = summary,
            chapterCount = result.chapterCount,
        ).enforceBudget()

        val llmJson = buildDownloadLlmJson(result)
        AgentModelClient.ToolResult(
            content = llmJson,
            images = emptyList(),
            command = payload.encode(),
        )
    }
}
