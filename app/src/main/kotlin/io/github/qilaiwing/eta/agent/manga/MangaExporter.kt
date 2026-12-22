package io.github.qilaiwing.eta.agent.manga

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import io.github.qilaiwing.eta.agent.runtime.AgentRunCancelledException
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.util.Locale
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal data class MangaExportPageImage(
    val jpegBytes: ByteArray,
    val width: Int,
    val height: Int,
)

internal data class MangaExportProgress(
    val completedPages: Int,
    val totalPages: Int,
    val currentChapterTitle: String,
)

internal data class MangaExportResult(
    val albumId: String,
    val albumTitle: String,
    val format: MangaExportFormat,
    val downloadScope: String,
    val chapterTitle: String,
    val chapterCount: Int,
    val pageCount: Int,
    val fileName: String,
    val relativePath: String,
    val fileSizeBytes: Long,
    val contentUri: String,
)

internal interface MangaExportPageProvider {
    suspend fun fetchChapterDetail(chapterId: String, albumId: String): MangaChapterDetail
    suspend fun loadUnscrambledJpeg(chapter: MangaChapterDetail, pageIndex: Int): MangaExportPageImage
}

internal interface MangaExportSink {
    fun openOutputStream(): OutputStream
    fun commit(): CommittedExportFile
    fun abort()
}

internal data class CommittedExportFile(
    val fileName: String,
    val relativePath: String,
    val fileSizeBytes: Long,
    val contentUri: String,
)

/**
 * 零第三方依赖、零存储权限的漫画导出打包引擎：
 * - PDF：使用 [JmPdfWriter] 直接流式写入 `/DCTDecode` JPEG 页，峰值仅占单页临时 Bitmap 内存并即时 `recycle()`；
 * - ZIP：使用 JDK `ZipOutputStream` + `STORED` 零膨胀打包，单章扁平 `001.jpg`，多章按 `01_第1话/001.jpg` 分目录；
 * - 磁盘缓存复用：优先命中 [MangaDiskCache]，默认不写回缓存以避免长连载导出污染阅读 LRU 与锁竞争；
 * - 按需逐章拉取：不在导出前全章节预扫，减少首字节等待与长连载前置网络请求；
 * - 取消与异常安全：每章/每页检查协作取消与 [checkCancelled]，中断时自动删除 `MediaStore` 未完成残缺条目。
 */
internal object MangaExporter {
    const val EXPORT_SUBDIR = "Eta/JMComic"
    const val EXPORT_DISPLAY_DIR = "Download/$EXPORT_SUBDIR"
    const val EXPORT_MAX_WIDTH_PX = 2048
    internal const val EXPORT_JPEG_QUALITY = 90
    private val INVALID_FILENAME_CHARS = Regex("""[\\/:*?"<>|\u0000-\u001F\u007F]""")
    private val WHITESPACE_COLLAPSE = Regex("""\s+""")

    suspend fun exportToDownloads(
        context: Context,
        repository: MangaRepository,
        album: MangaAlbumDetail,
        chaptersToExport: List<MangaChapterBrief>,
        isSingleChapter: Boolean,
        format: MangaExportFormat,
        writeBackToCache: Boolean = false,
        checkCancelled: () -> Unit = {},
        onProgress: (MangaExportProgress) -> Unit = {},
    ): MangaExportResult {
        val desiredFileName = buildDesiredFileName(
            album = album,
            singleChapter = if (isSingleChapter) chaptersToExport.firstOrNull() else null,
            format = format,
        )
        val sink = MediaStoreDownloadsSink(
            context = context.applicationContext,
            desiredFileName = desiredFileName,
            mimeType = format.mimeType,
        )
        val provider = RepositoryExportPageProvider(
            repository = repository,
            writeBackToCache = writeBackToCache,
        )
        return exportToSink(
            album = album,
            chaptersToExport = chaptersToExport,
            isSingleChapter = isSingleChapter,
            format = format,
            pageProvider = provider,
            sink = sink,
            checkCancelled = checkCancelled,
            onProgress = onProgress,
        )
    }

    internal suspend fun exportToSink(
        album: MangaAlbumDetail,
        chaptersToExport: List<MangaChapterBrief>,
        isSingleChapter: Boolean,
        format: MangaExportFormat,
        pageProvider: MangaExportPageProvider,
        sink: MangaExportSink,
        checkCancelled: () -> Unit = {},
        onProgress: (MangaExportProgress) -> Unit = {},
    ): MangaExportResult = withContext(Dispatchers.IO) {
        if (chaptersToExport.isEmpty()) {
            throw MangaException(MangaErrorCode.INVALID_ARGUMENT, "没有可导出的漫画章节")
        }
        checkCancelled()
        currentCoroutineContext().ensureActive()

        val multiChapterZip = !isSingleChapter && chaptersToExport.size > 1
        val chapterPadDigits = chaptersToExport.size.toString().length.coerceAtLeast(2)
        var estimatedTotalPages = if (isSingleChapter) 0 else album.totalPhotos.coerceAtLeast(0)

        var committed: CommittedExportFile? = null
        var completedPages = 0
        var writtenBytes = 0L
        try {
            val rawOut = sink.openOutputStream()
            val countingOut = CountingOutputStream(rawOut)
            countingOut.use { out ->
                when (format) {
                    MangaExportFormat.PDF -> {
                        val pdfWriter = JmPdfWriter(out)
                        for (brief in chaptersToExport) {
                            checkCancelled()
                            currentCoroutineContext().ensureActive()
                            val chapterDetail = pageProvider.fetchChapterDetail(brief.chapterId, album.albumId)
                            val chapterTitle = brief.title.ifBlank {
                                chapterDetail.title.ifBlank { "第${brief.sort}话" }
                            }
                            estimatedTotalPages = if (isSingleChapter) {
                                chapterDetail.images.size
                            } else {
                                maxOf(estimatedTotalPages, completedPages + chapterDetail.images.size)
                            }
                            for (pageIndex in chapterDetail.images.indices) {
                                checkCancelled()
                                currentCoroutineContext().ensureActive()
                                val page = loadPageWithContext(
                                    pageProvider = pageProvider,
                                    chapter = chapterDetail,
                                    chapterTitle = chapterTitle,
                                    pageIndex = pageIndex,
                                )
                                checkCancelled()
                                currentCoroutineContext().ensureActive()
                                pdfWriter.addJpegPage(
                                    jpegBytes = page.jpegBytes,
                                    pixelWidth = page.width,
                                    pixelHeight = page.height,
                                )
                                completedPages++
                                onProgress(
                                    MangaExportProgress(
                                        completedPages = completedPages,
                                        totalPages = maxOf(estimatedTotalPages, completedPages),
                                        currentChapterTitle = chapterTitle,
                                    ),
                                )
                            }
                        }
                        if (completedPages <= 0) {
                            throw MangaException(MangaErrorCode.NOT_FOUND, "所选章节没有可导出的图片页面")
                        }
                        pdfWriter.finish()
                    }

                    MangaExportFormat.ZIP -> {
                        ZipOutputStream(out).use { zos ->
                            for ((chapterIdx, brief) in chaptersToExport.withIndex()) {
                                checkCancelled()
                                currentCoroutineContext().ensureActive()
                                val chapterDetail = pageProvider.fetchChapterDetail(brief.chapterId, album.albumId)
                                val chapterTitle = brief.title.ifBlank {
                                    chapterDetail.title.ifBlank { "第${brief.sort}话" }
                                }
                                estimatedTotalPages = if (isSingleChapter) {
                                    chapterDetail.images.size
                                } else {
                                    maxOf(estimatedTotalPages, completedPages + chapterDetail.images.size)
                                }
                                val pagePadDigits = chapterDetail.images.size.toString().length.coerceAtLeast(3)
                                val folderPrefix = if (multiChapterZip) {
                                    val numPrefix = String.format(Locale.US, "%0${chapterPadDigits}d", chapterIdx + 1)
                                    val safeDir = sanitizeFileName(chapterTitle, maxLength = 40).ifBlank {
                                        "chapter_${chapterIdx + 1}"
                                    }
                                    "${numPrefix}_${safeDir}/"
                                } else {
                                    ""
                                }
                                for (pageIndex in chapterDetail.images.indices) {
                                    checkCancelled()
                                    currentCoroutineContext().ensureActive()
                                    val page = loadPageWithContext(
                                        pageProvider = pageProvider,
                                        chapter = chapterDetail,
                                        chapterTitle = chapterTitle,
                                        pageIndex = pageIndex,
                                    )
                                    checkCancelled()
                                    currentCoroutineContext().ensureActive()
                                    val entryName = folderPrefix +
                                        String.format(Locale.US, "%0${pagePadDigits}d.jpg", pageIndex + 1)
                                    writeStoredZipEntry(zos, entryName, page.jpegBytes)
                                    completedPages++
                                    onProgress(
                                        MangaExportProgress(
                                            completedPages = completedPages,
                                            totalPages = maxOf(estimatedTotalPages, completedPages),
                                            currentChapterTitle = chapterTitle,
                                        ),
                                    )
                                }
                            }
                            if (completedPages <= 0) {
                                throw MangaException(MangaErrorCode.NOT_FOUND, "所选章节没有可导出的图片页面")
                            }
                            zos.finish()
                        }
                    }
                }
            }
            writtenBytes = countingOut.bytesWritten
            checkCancelled()
            currentCoroutineContext().ensureActive()
            val fileInfo = sink.commit()
            committed = fileInfo
            val resolvedBytes = if (fileInfo.fileSizeBytes > 0L) fileInfo.fileSizeBytes else writtenBytes
            val scopeStr = if (isSingleChapter) {
                MangaDownloadSummary.SCOPE_CHAPTER
            } else {
                MangaDownloadSummary.SCOPE_ALBUM
            }
            val singleTitle = if (isSingleChapter) {
                chaptersToExport.first().title.ifBlank { "第${chaptersToExport.first().sort}话" }
            } else {
                ""
            }
            MangaExportResult(
                albumId = album.albumId,
                albumTitle = album.title,
                format = format,
                downloadScope = scopeStr,
                chapterTitle = singleTitle,
                chapterCount = chaptersToExport.size,
                pageCount = completedPages,
                fileName = fileInfo.fileName,
                relativePath = fileInfo.relativePath,
                fileSizeBytes = resolvedBytes,
                contentUri = fileInfo.contentUri,
            )
        } catch (ce: CancellationException) {
            if (committed == null) runCatching { sink.abort() }
            throw ce
        } catch (ace: AgentRunCancelledException) {
            if (committed == null) runCatching { sink.abort() }
            throw ace
        } catch (t: Throwable) {
            if (committed == null) runCatching { sink.abort() }
            if (t is MangaException) throw t
            throw MangaException(
                MangaErrorCode.EXPORT_ERROR,
                t.message?.take(240) ?: "导出打包漫画失败",
                t,
            )
        }
    }

    private suspend fun loadPageWithContext(
        pageProvider: MangaExportPageProvider,
        chapter: MangaChapterDetail,
        chapterTitle: String,
        pageIndex: Int,
    ): MangaExportPageImage = try {
        pageProvider.loadUnscrambledJpeg(chapter, pageIndex)
    } catch (ce: CancellationException) {
        throw ce
    } catch (ace: AgentRunCancelledException) {
        throw ace
    } catch (e: MangaException) {
        val pageNo = pageIndex + 1
        throw MangaException(
            code = e.code,
            message = "「$chapterTitle」第 $pageNo 页导出失败：${e.message}",
            cause = e,
        )
    } catch (t: Throwable) {
        val pageNo = pageIndex + 1
        throw MangaException(
            code = MangaErrorCode.EXPORT_ERROR,
            message = "「$chapterTitle」第 $pageNo 页导出失败：${t.message ?: "未知错误"}",
            cause = t,
        )
    }

    internal fun buildDesiredFileName(
        album: MangaAlbumDetail,
        singleChapter: MangaChapterBrief?,
        format: MangaExportFormat,
    ): String {
        val safeTitle = sanitizeFileName(album.title, maxLength = 48).ifBlank { "manga" }
        val base = if (singleChapter != null) {
            val safeChapter = sanitizeFileName(
                singleChapter.title.ifBlank { "第${singleChapter.sort}话" },
                maxLength = 24,
            )
            "JM${album.albumId}_${safeTitle}_$safeChapter"
        } else {
            "JM${album.albumId}_$safeTitle"
        }
        return "${sanitizeFileName(base, maxLength = 80)}.${format.extension}"
    }

    internal fun sanitizeFileName(raw: String, maxLength: Int = 64): String {
        val cleaned = raw
            .replace(INVALID_FILENAME_CHARS, "_")
            .replace(WHITESPACE_COLLAPSE, " ")
            .trim()
            .trim('.')
        return cleaned.take(maxLength).trim().trim('.')
    }

    private fun writeStoredZipEntry(
        zos: ZipOutputStream,
        entryName: String,
        bytes: ByteArray,
    ) {
        val crc = CRC32().apply { update(bytes) }.value
        val entry = ZipEntry(entryName).apply {
            method = ZipEntry.STORED
            size = bytes.size.toLong()
            compressedSize = bytes.size.toLong()
            this.crc = crc
        }
        zos.putNextEntry(entry)
        zos.write(bytes)
        zos.closeEntry()
    }

    private class CountingOutputStream(
        private val delegate: OutputStream,
    ) : OutputStream() {
        var bytesWritten: Long = 0L
            private set

        override fun write(b: Int) {
            delegate.write(b)
            bytesWritten++
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            delegate.write(b, off, len)
            bytesWritten += len
        }

        override fun flush() {
            delegate.flush()
        }

        override fun close() {
            delegate.close()
        }
    }
}

internal class RepositoryExportPageProvider(
    private val repository: MangaRepository,
    private val writeBackToCache: Boolean = false,
) : MangaExportPageProvider {
    override suspend fun fetchChapterDetail(chapterId: String, albumId: String): MangaChapterDetail =
        repository.fetchChapter(chapterId = chapterId, albumIdHint = albumId)

    override suspend fun loadUnscrambledJpeg(
        chapter: MangaChapterDetail,
        pageIndex: Int,
    ): MangaExportPageImage {
        val imageName = chapter.images.getOrNull(pageIndex)
            ?: throw MangaException(MangaErrorCode.NOT_FOUND, "页码越界：$pageIndex")
        val aid = chapter.chapterId.toIntOrNull() ?: 0
        val scrambleNum = JmScramble.getNum(
            scrambleId = chapter.scrambleId,
            aid = aid,
            filename = imageName,
        )

        val (rawBytes, fromCache) = repository.fetchPageImageBytesForExport(
            chapter = chapter,
            pageIndex = pageIndex,
            writeBackToCache = false,
        )
        return try {
            decodeOrPassthroughJpeg(rawBytes, scrambleNum).also {
                if (writeBackToCache && !fromCache) {
                    repository.cacheVerifiedPageBytes(chapter, pageIndex, rawBytes)
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (ace: AgentRunCancelledException) {
            throw ace
        } catch (firstErr: Throwable) {
            if (!fromCache) throw firstErr
            // 磁盘缓存损坏时删除并回退网络重拉一次
            repository.evictCorruptPageBytes(chapter, pageIndex)
            val (refetched, _) = repository.fetchPageImageBytesForExport(
                chapter = chapter,
                pageIndex = pageIndex,
                writeBackToCache = false,
            )
            decodeOrPassthroughJpeg(refetched, scrambleNum).also {
                if (writeBackToCache) {
                    repository.cacheVerifiedPageBytes(chapter, pageIndex, refetched)
                }
            }
        }
    }

    internal fun canPassthroughJpeg(
        rawBytes: ByteArray,
        scrambleNum: Int,
    ): JmPdfWriter.JpegHeader? {
        if (scrambleNum > 1) return null
        if (JmScramble.detectImageMime(rawBytes) != "image/jpeg") return null
        val header = JmPdfWriter.parseJpegHeader(rawBytes) ?: return null
        // 仅直接透传标准非渐进式灰度/RGB JPEG；渐进式（SOF2）与 CMYK 统一走重编码确保全 PDF 阅读器兼容
        if (header.isProgressive) return null
        if (header.components != 1 && header.components != 3) return null
        if (header.width <= 0 || header.height <= 0 || header.width > MangaExporter.EXPORT_MAX_WIDTH_PX) {
            return null
        }
        return header
    }

    private fun decodeOrPassthroughJpeg(
        rawBytes: ByteArray,
        scrambleNum: Int,
    ): MangaExportPageImage {
        canPassthroughJpeg(rawBytes, scrambleNum)?.let { header ->
            return MangaExportPageImage(
                jpegBytes = rawBytes,
                width = header.width,
                height = header.height,
            )
        }

        val bitmap = JmScramble.decodeAndRecombine(
            bytes = rawBytes,
            num = scrambleNum,
            maxOutputWidthPx = MangaExporter.EXPORT_MAX_WIDTH_PX,
        )
        return try {
            val width = bitmap.width
            val height = bitmap.height
            val baos = ByteArrayOutputStream(64 * 1024)
            val compressed = bitmap.compress(
                Bitmap.CompressFormat.JPEG,
                MangaExporter.EXPORT_JPEG_QUALITY,
                baos,
            )
            if (!compressed) {
                throw MangaException(MangaErrorCode.IMAGE_DECODE, "无法将漫画页编码为 JPEG")
            }
            MangaExportPageImage(
                jpegBytes = baos.toByteArray(),
                width = width,
                height = height,
            )
        } finally {
            if (!bitmap.isRecycled) {
                bitmap.recycle()
            }
        }
    }
}

/**
 * Android 10+ `MediaStore.Downloads` 零权限写入目标：
 * - 写入 `Download/Eta/JMComic/`；
 * - 写入前 `IS_PENDING = 1`，完成后切 `IS_PENDING = 0` 并校验更新行数 > 0；
 * - 取消或异常时自动删除未完成的残缺记录。
 */
internal class MediaStoreDownloadsSink(
    private val context: Context,
    private val desiredFileName: String,
    private val mimeType: String,
) : MangaExportSink {
    private val resolver = context.contentResolver
    private var pendingUri: Uri? = null

    override fun openOutputStream(): OutputStream {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, desiredFileName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(
                MediaStore.MediaColumns.RELATIVE_PATH,
                "${Environment.DIRECTORY_DOWNLOADS}/${MangaExporter.EXPORT_SUBDIR}",
            )
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw MangaException(MangaErrorCode.EXPORT_ERROR, "无法在下载目录创建导出文件")
        pendingUri = uri
        return resolver.openOutputStream(uri, "w") ?: run {
            abort()
            throw MangaException(MangaErrorCode.EXPORT_ERROR, "无法打开导出文件输出流")
        }
    }

    override fun commit(): CommittedExportFile {
        val uri = pendingUri ?: throw MangaException(MangaErrorCode.EXPORT_ERROR, "导出文件尚未创建")
        val doneValues = ContentValues().apply {
            put(MediaStore.MediaColumns.IS_PENDING, 0)
        }
        val updatedRows = resolver.update(uri, doneValues, null, null)
        if (updatedRows <= 0) {
            throw MangaException(MangaErrorCode.EXPORT_ERROR, "无法完成下载文件提交（MediaStore 状态更新失败）")
        }

        var resolvedName = desiredFileName
        var resolvedSize = 0L
        runCatching {
            resolver.query(
                uri,
                arrayOf(MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.SIZE),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                    if (nameIdx >= 0) {
                        cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { resolvedName = it }
                    }
                    val sizeIdx = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
                    if (sizeIdx >= 0) {
                        resolvedSize = cursor.getLong(sizeIdx).coerceAtLeast(0L)
                    }
                }
            }
        }
        pendingUri = null
        return CommittedExportFile(
            fileName = resolvedName,
            relativePath = "${MangaExporter.EXPORT_DISPLAY_DIR}/$resolvedName",
            fileSizeBytes = resolvedSize,
            contentUri = uri.toString(),
        )
    }

    override fun abort() {
        val uri = pendingUri ?: return
        pendingUri = null
        runCatching { resolver.delete(uri, null, null) }
    }
}
