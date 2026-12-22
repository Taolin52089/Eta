package io.github.qilaiwing.eta.agent.manga

import android.content.Context
import io.github.qilaiwing.eta.agent.common.cache.ManifestLruDiskCache
import java.io.File
import java.nio.charset.StandardCharsets

/**
 * 漫画磁盘缓存管理器（位于 `context.cacheDir/manga`）：
 * - `covers/<albumId>.img` 存封面原字节；
 * - `chapters/<chapterId>/.v` 存章节版本标记（变更时自动清理旧页文件）；
 * - `chapters/<chapterId>/<pageIndex>_<safeName>.img` 存原始图片字节；
 * - `manifest.json` 维护 LRU 访问时间与文件字节数，超过 [maxBytesProvider] 时自动驱逐最旧条目。
 */
internal class MangaDiskCache(
    rootDir: File,
    maxBytesProvider: () -> Long,
    clockMs: () -> Long = System::currentTimeMillis,
) : ManifestLruDiskCache(rootDir, maxBytesProvider, clockMs) {
    constructor(
        context: Context,
        maxBytesProvider: () -> Long = {
            MangaConfigStore.snapshot(context).maxDiskCacheMb.toLong() * BYTES_PER_MB
        },
    ) : this(
        rootDir = File(context.applicationContext.cacheDir, CACHE_DIR_NAME),
        maxBytesProvider = maxBytesProvider,
    )

    private val coversDir: File get() = File(rootDir, "covers")
    private val chaptersDir: File get() = File(rootDir, "chapters")

    fun getCover(albumId: String): ByteArray? {
        val safeId = sanitizeSegment(albumId)
        if (safeId.isEmpty()) return null
        val rel = "covers/$safeId.img"
        return readEntry(rel)
    }

    fun putCover(albumId: String, bytes: ByteArray) {
        val safeId = sanitizeSegment(albumId)
        if (safeId.isEmpty() || bytes.isEmpty()) return
        val rel = "covers/$safeId.img"
        writeEntry(rel, bytes)
    }

    fun removeCover(albumId: String) {
        val safeId = sanitizeSegment(albumId)
        if (safeId.isEmpty()) return
        removeEntry("covers/$safeId.img")
    }

    /**
     * 校验章节版本标记；若版本变更，删除该章节目录下全部旧页缓存并更新 `.v`。
     */
    fun ensureChapterVersion(chapterId: String, versionTag: String) {
        val safeChapter = sanitizeSegment(chapterId)
        if (safeChapter.isEmpty()) return
        synchronized(lock) {
            ensureManifestLocked()
            val dir = resolveSafeFile(chaptersDir, safeChapter) ?: return
            val versionFile = resolveSafeFile(dir, VERSION_FILE_NAME) ?: return
            val current = if (versionFile.isFile) {
                runCatching { versionFile.readText(StandardCharsets.UTF_8).trim() }.getOrNull()
            } else {
                null
            }
            if (current != versionTag) {
                if (dir.exists()) {
                    removeManifestEntriesWithPrefixLocked("chapters/$safeChapter/")
                    dir.deleteRecursively()
                }
                dir.mkdirs()
                runCatching { versionFile.writeText(versionTag, StandardCharsets.UTF_8) }
                persistManifestLocked()
            }
        }
    }

    fun getPage(chapterId: String, pageIndex: Int, imageName: String, versionTag: String): ByteArray? {
        val safeChapter = sanitizeSegment(chapterId)
        if (safeChapter.isEmpty()) return null
        ensureChapterVersion(safeChapter, versionTag)
        val rel = pageRelativePath(safeChapter, pageIndex, imageName)
        return readEntry(rel)
    }

    fun putPage(
        chapterId: String,
        pageIndex: Int,
        imageName: String,
        versionTag: String,
        bytes: ByteArray,
    ) {
        val safeChapter = sanitizeSegment(chapterId)
        if (safeChapter.isEmpty() || bytes.isEmpty()) return
        ensureChapterVersion(safeChapter, versionTag)
        val rel = pageRelativePath(safeChapter, pageIndex, imageName)
        writeEntry(rel, bytes)
    }

    fun removePage(chapterId: String, pageIndex: Int, imageName: String) {
        val safeChapter = sanitizeSegment(chapterId)
        if (safeChapter.isEmpty()) return
        val rel = pageRelativePath(safeChapter, pageIndex, imageName)
        removeEntry(rel)
    }

    override fun isExcludedFromCacheAccounting(file: File): Boolean =
        super.isExcludedFromCacheAccounting(file) || file.name == VERSION_FILE_NAME

    override fun onEntryFileDeleted(file: File) {
        // 清理空章节目录（不含有效图片时顺带删除 .v）
        val parent = file.parentFile ?: return
        if (parent != rootDir && parent != coversDir && parent != chaptersDir) {
            val remainingImages = parent.listFiles()?.count { it.name != VERSION_FILE_NAME } ?: 0
            if (remainingImages == 0) {
                parent.deleteRecursively()
            }
        }
    }

    private fun pageRelativePath(safeChapter: String, pageIndex: Int, imageName: String): String {
        val safeName = sanitizeSegment(JmScramble.stripExtension(imageName)).ifEmpty { "p" }
        return "chapters/$safeChapter/${pageIndex}_$safeName.img"
    }

    internal fun sanitizeSegment(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed == "." || trimmed == "..") return ""
        val cleaned = trimmed.replace(Regex("[^A-Za-z0-9_-]"), "_").take(64)
        if (cleaned.isEmpty() || cleaned == "." || cleaned == "..") return ""
        return cleaned
    }

    companion object {
        const val CACHE_DIR_NAME = "manga"
        const val VERSION_FILE_NAME = ".v"
        const val BYTES_PER_MB = 1024L * 1024L
    }
}
