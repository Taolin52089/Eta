package io.github.qilaiwing.eta.agent.manga

import io.github.qilaiwing.eta.agent.common.tool.TextSanitizer
internal fun resolveExplicitChapterForDownload(
    chapters: List<MangaChapterBrief>,
    requestedChapterId: String,
    requestedChapterIndex: Int,
): MangaChapterBrief? {
    if (chapters.isEmpty()) return null
    if (requestedChapterId.isNotEmpty()) {
        return chapters.firstOrNull { it.chapterId == requestedChapterId }
    }
    if (requestedChapterIndex > 0) {
        chapters.firstOrNull { it.sort == requestedChapterIndex }?.let { return it }
        return chapters.getOrNull(requestedChapterIndex - 1)
    }
    return null
}

internal fun resolveTargetChapter(
    detail: MangaAlbumDetail,
    requestedChapterId: String,
    requestedChapterIndex: Int,
): MangaChapterBrief {
    if (detail.chapters.isEmpty()) {
        return MangaChapterBrief(chapterId = detail.albumId, title = "第1话", sort = 1)
    }
    if (requestedChapterId.isNotEmpty()) {
        detail.chapters.firstOrNull { it.chapterId == requestedChapterId }?.let { return it }
    }
    detail.chapters.firstOrNull { it.sort == requestedChapterIndex }?.let { return it }
    val zeroIdx = (requestedChapterIndex - 1).coerceIn(0, detail.chapters.lastIndex)
    return detail.chapters[zeroIdx]
}

internal fun sanitizeAlbumId(raw: String): String =
    MangaToolExecutor.ALBUM_ID_REGEX.matchEntire(raw)?.groupValues?.getOrNull(1).orEmpty()

internal fun sanitizeFolderId(raw: String): String =
    MangaToolExecutor.STRICT_NUMERIC_ID_REGEX.matchEntire(raw)?.groupValues?.getOrNull(1).orEmpty()

internal fun sanitizeIdForLlm(raw: String): String =
    raw.filter { it.isDigit() }.take(32)

internal fun sanitizeNoUrls(raw: String): String = TextSanitizer.sanitizeNoUrls(raw)
