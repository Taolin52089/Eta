package io.github.qilaiwing.eta.agent.pixiv

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import io.github.qilaiwing.eta.agent.runtime.AgentRunCancelledException
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal data class PixivDownloadProgress(
    val completedPages: Int,
    val totalPages: Int,
    val currentFileName: String,
)

internal data class PixivSavedFile(
    val pageIndex: Int,
    val fileName: String,
    val relativePath: String,
    val fileSizeBytes: Long,
    val contentUri: String,
    val mimeType: String,
)

internal data class PixivDownloadResult(
    val illustId: String,
    val title: String,
    val artistName: String,
    val savedFiles: List<PixivSavedFile>,
    val totalBytes: Long,
    val relativeDir: String = PixivDownloader.DOWNLOAD_DISPLAY_DIR,
) {
    val pageCount: Int get() = savedFiles.size
    val firstFileName: String get() = savedFiles.firstOrNull()?.fileName.orEmpty()
    val firstContentUri: String get() = savedFiles.firstOrNull()?.contentUri.orEmpty()
    val firstMimeType: String get() = savedFiles.firstOrNull()?.mimeType ?: "image/jpeg"
}

internal interface PixivDownloadSink {
    fun openOutputStream(): OutputStream
    fun commit(): CommittedPixivFile
    fun abort()
}

internal data class CommittedPixivFile(
    val fileName: String,
    val relativePath: String,
    val fileSizeBytes: Long,
    val contentUri: String,
)

internal fun interface PixivDownloadSinkFactory {
    fun create(desiredFileName: String, mimeType: String): PixivDownloadSink
}

internal fun interface PixivImageBytesProvider {
    suspend fun fetchBytes(url: String): ByteArray
}

internal interface PixivImageStreamProvider {
    suspend fun <T> withStream(url: String, consumer: suspend (InputStream) -> T): T
}

/**
 * Pixiv 零存储权限下载引擎（写入 `MediaStore.Downloads` 的 `Download/Eta/Pixiv/`）：
 * - 同时服务对话 `pixiv(action=download)` 与画廊内直接下载按钮；
 * - 采用流式读取 + 12 字节头部魔数检测 + 流式写入，单图上限 64MB，避免 50MB+ 原图整块驻留堆内存；
 * - 文件名清洗剥离非法字符与 Unicode 双向/格式控制符，并按 UTF-8 字节上限截断防止超出 255 字节；
 * - 复用磁盘缓存但不回写污染浏览缓存；失败或取消立即 `abort()` 删除未完成 `IS_PENDING` 残缺记录。
 */
internal object PixivDownloader {
    const val DOWNLOAD_SUBDIR = "Eta/Pixiv"
    const val DOWNLOAD_DISPLAY_DIR = "Download/$DOWNLOAD_SUBDIR"
    const val MAX_DOWNLOAD_IMAGE_BYTES = PixivClient.MAX_IMAGE_BYTES
    const val MAX_FILENAME_STEM_UTF8_BYTES = 180

    private const val MAGIC_HEADER_BYTES = 12
    private const val STREAM_COPY_BUFFER_BYTES = 8 * 1024

    private val INVALID_FILENAME_CHARS = Regex("""[\\/:*?"<>|\u0000-\u001F\u007F]""")
    private val INVALID_BIDI_AND_FORMAT_CHARS = Regex("""[\u200E\u200F\u202A-\u202E\u2066-\u2069\uFEFF]""")
    private val WHITESPACE_COLLAPSE = Regex("""\s+""")

    suspend fun downloadSinglePage(
        context: Context,
        repository: PixivRepository,
        illust: PixivIllust,
        pageIndex: Int,
        quality: PixivImageQuality = PixivConfigStore.snapshot(context).imageQuality,
        checkCancelled: () -> Unit = {},
        onProgress: (PixivDownloadProgress) -> Unit = {},
    ): PixivDownloadResult = downloadIllust(
        context = context,
        repository = repository,
        illust = illust,
        pageIndices = listOf(pageIndex),
        quality = quality,
        checkCancelled = checkCancelled,
        onProgress = onProgress,
    )

    suspend fun downloadIllust(
        context: Context,
        repository: PixivRepository,
        illust: PixivIllust,
        pageIndices: List<Int>? = null,
        quality: PixivImageQuality = PixivConfigStore.snapshot(context).imageQuality,
        checkCancelled: () -> Unit = {},
        onProgress: (PixivDownloadProgress) -> Unit = {},
    ): PixivDownloadResult {
        val appContext = context.applicationContext
        val streamProvider = object : PixivImageStreamProvider {
            override suspend fun <T> withStream(url: String, consumer: suspend (InputStream) -> T): T =
                repository.withImageStreamForDownload(url, consumer)
        }
        val sinkFactory = PixivDownloadSinkFactory { fileName, mimeType ->
            MediaStorePixivSink(
                context = appContext,
                desiredFileName = fileName,
                mimeType = mimeType,
            )
        }
        return downloadToSinksFromStreams(
            illust = illust,
            pageIndices = pageIndices,
            quality = quality,
            streamProvider = streamProvider,
            sinkFactory = sinkFactory,
            checkCancelled = checkCancelled,
            onProgress = onProgress,
        )
    }

    internal suspend fun downloadToSinks(
        illust: PixivIllust,
        pageIndices: List<Int>?,
        quality: PixivImageQuality,
        bytesProvider: PixivImageBytesProvider,
        sinkFactory: PixivDownloadSinkFactory,
        checkCancelled: () -> Unit = {},
        onProgress: (PixivDownloadProgress) -> Unit = {},
    ): PixivDownloadResult {
        val streamProvider = object : PixivImageStreamProvider {
            override suspend fun <T> withStream(url: String, consumer: suspend (InputStream) -> T): T {
                val bytes = bytesProvider.fetchBytes(url)
                return ByteArrayInputStream(bytes).use { consumer(it) }
            }
        }
        return downloadToSinksFromStreams(
            illust = illust,
            pageIndices = pageIndices,
            quality = quality,
            streamProvider = streamProvider,
            sinkFactory = sinkFactory,
            checkCancelled = checkCancelled,
            onProgress = onProgress,
        )
    }

    internal suspend fun downloadToSinksFromStreams(
        illust: PixivIllust,
        pageIndices: List<Int>?,
        quality: PixivImageQuality,
        streamProvider: PixivImageStreamProvider,
        sinkFactory: PixivDownloadSinkFactory,
        checkCancelled: () -> Unit = {},
        onProgress: (PixivDownloadProgress) -> Unit = {},
    ): PixivDownloadResult = withContext(Dispatchers.IO) {
        if (illust.pages.isEmpty()) {
            throw PixivException(PixivErrorCode.NOT_FOUND, "该作品没有可下载的图片页面")
        }
        val targets = if (pageIndices == null) {
            illust.pages.indices.toList()
        } else {
            val distinct = pageIndices.distinct()
            if (distinct.isEmpty() || distinct.any { it !in illust.pages.indices }) {
                throw PixivException(
                    PixivErrorCode.INVALID_ARGUMENT,
                    "页码越界：该作品共 ${illust.pages.size} 页",
                )
            }
            distinct
        }

        val savedFiles = ArrayList<PixivSavedFile>(targets.size)
        var totalBytes = 0L

        for ((doneIndex, pageIndex) in targets.withIndex()) {
            checkCancelled()
            currentCoroutineContext().ensureActive()

            val imageUrl = illust.pageUrl(pageIndex, quality)
            if (imageUrl.isBlank()) {
                throw PixivException(PixivErrorCode.NOT_FOUND, "第 ${pageIndex + 1} 页缺少图片地址")
            }

            val savedFile = try {
                streamProvider.withStream(imageUrl) { input ->
                    checkCancelled()
                    currentCoroutineContext().ensureActive()

                    val header = readUpTo(input, MAGIC_HEADER_BYTES)
                    val mime = PixivProtocol.detectImageMime(header)
                        ?: throw PixivException(
                            PixivErrorCode.PARSE_ERROR,
                            "第 ${pageIndex + 1} 页不是有效的图片格式",
                        )
                    val ext = PixivProtocol.extensionForMime(mime)
                    val fileName = buildPageFileName(illust = illust, pageIndex = pageIndex, extension = ext)

                    val sink = sinkFactory.create(fileName, mime)
                    var committed: CommittedPixivFile? = null
                    try {
                        var writtenBytes = 0L
                        sink.openOutputStream().use { out ->
                            out.write(header)
                            writtenBytes += header.size
                            val buf = ByteArray(STREAM_COPY_BUFFER_BYTES)
                            while (true) {
                                checkCancelled()
                                currentCoroutineContext().ensureActive()
                                val read = input.read(buf)
                                if (read == -1) break
                                writtenBytes += read
                                if (writtenBytes > MAX_DOWNLOAD_IMAGE_BYTES) {
                                    throw PixivException(
                                        PixivErrorCode.EXPORT_ERROR,
                                        "第 ${pageIndex + 1} 页图片体积超过 ${MAX_DOWNLOAD_IMAGE_BYTES / (1024 * 1024)} MB 上限",
                                    )
                                }
                                out.write(buf, 0, read)
                            }
                            out.flush()
                        }
                        checkCancelled()
                        currentCoroutineContext().ensureActive()
                        val fileInfo = sink.commit()
                        committed = fileInfo
                        val resolvedSize = if (fileInfo.fileSizeBytes > 0L) fileInfo.fileSizeBytes else writtenBytes
                        PixivSavedFile(
                            pageIndex = pageIndex,
                            fileName = fileInfo.fileName,
                            relativePath = fileInfo.relativePath,
                            fileSizeBytes = resolvedSize,
                            contentUri = fileInfo.contentUri,
                            mimeType = mime,
                        )
                    } catch (ce: CancellationException) {
                        if (committed == null) runCatching { sink.abort() }
                        throw ce
                    } catch (ace: AgentRunCancelledException) {
                        if (committed == null) runCatching { sink.abort() }
                        throw ace
                    } catch (t: Throwable) {
                        if (committed == null) runCatching { sink.abort() }
                        if (t is PixivException) throw t
                        throw PixivException(
                            PixivErrorCode.EXPORT_ERROR,
                            t.message?.take(200) ?: "保存 Pixiv 图片失败",
                            cause = t,
                        )
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (ace: AgentRunCancelledException) {
                throw ace
            } catch (e: PixivException) {
                throw e
            } catch (t: Throwable) {
                throw PixivException(
                    PixivErrorCode.EXPORT_ERROR,
                    "第 ${pageIndex + 1} 页下载失败：${t.message ?: "未知错误"}",
                    cause = t,
                )
            }

            totalBytes += savedFile.fileSizeBytes
            savedFiles.add(savedFile)
            onProgress(
                PixivDownloadProgress(
                    completedPages = doneIndex + 1,
                    totalPages = targets.size,
                    currentFileName = savedFile.fileName,
                ),
            )
        }

        PixivDownloadResult(
            illustId = illust.id,
            title = illust.title,
            artistName = illust.userName,
            savedFiles = savedFiles,
            totalBytes = totalBytes,
            relativeDir = DOWNLOAD_DISPLAY_DIR,
        )
    }

    private fun readUpTo(input: InputStream, maxBytes: Int): ByteArray {
        val buf = ByteArray(maxBytes)
        var offset = 0
        while (offset < maxBytes) {
            val n = input.read(buf, offset, maxBytes - offset)
            if (n == -1) break
            offset += n
        }
        return if (offset == maxBytes) buf else buf.copyOf(offset)
    }

    internal fun buildPageFileName(
        illust: PixivIllust,
        pageIndex: Int,
        extension: String,
    ): String {
        val safeId = sanitizeFileName(illust.id, maxUtf8Bytes = 20).ifBlank { "0" }
        val cleanExt = sanitizeFileName(extension.trim().trimStart('.'), maxUtf8Bytes = 8)
            .ifBlank { "jpg" }
            .lowercase()
        val suffix = "_${safeId}_p$pageIndex"
        val suffixBytes = suffix.toByteArray(StandardCharsets.UTF_8).size
        val remainingBytes = (MAX_FILENAME_STEM_UTF8_BYTES - suffixBytes).coerceAtLeast(16)
        val artistBudget = minOf(60, remainingBytes / 3)
        val titleBudget = (remainingBytes - artistBudget - 1).coerceAtLeast(12)

        val safeArtist = sanitizeFileName(illust.userName, maxUtf8Bytes = artistBudget).ifBlank { "artist" }
        val safeTitle = sanitizeFileName(illust.title, maxUtf8Bytes = titleBudget).ifBlank { "illust" }
        val stem = truncateUtf8Bytes("${safeArtist}_${safeTitle}$suffix", MAX_FILENAME_STEM_UTF8_BYTES)
            .trim()
            .trim('.')
            .ifBlank { "pixiv$suffix" }
        return "$stem.$cleanExt"
    }

    internal fun sanitizeFileName(raw: String, maxUtf8Bytes: Int = 96): String {
        val cleaned = raw
            .replace(INVALID_BIDI_AND_FORMAT_CHARS, "")
            .replace(INVALID_FILENAME_CHARS, "_")
            .replace(WHITESPACE_COLLAPSE, " ")
            .trim()
            .trim('.')
        return truncateUtf8Bytes(cleaned, maxUtf8Bytes).trim().trim('.')
    }

    private fun truncateUtf8Bytes(text: String, maxBytes: Int): String {
        if (maxBytes <= 0 || text.isEmpty()) return ""
        if (text.toByteArray(StandardCharsets.UTF_8).size <= maxBytes) return text
        val sb = StringBuilder(text.length)
        var used = 0
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val charCount = Character.charCount(cp)
            val cpBytes = when {
                cp <= 0x7F -> 1
                cp <= 0x7FF -> 2
                cp <= 0xFFFF -> 3
                else -> 4
            }
            if (used + cpBytes > maxBytes) break
            sb.appendCodePoint(cp)
            used += cpBytes
            i += charCount
        }
        return sb.toString()
    }
}

/**
 * Android 10+ `MediaStore.Downloads` 零权限写入目标（`Download/Eta/Pixiv/`）。
 */
internal class MediaStorePixivSink(
    context: Context,
    private val desiredFileName: String,
    private val mimeType: String,
) : PixivDownloadSink {
    private val resolver = context.applicationContext.contentResolver
    private var pendingUri: Uri? = null

    override fun openOutputStream(): OutputStream {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, desiredFileName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(
                MediaStore.MediaColumns.RELATIVE_PATH,
                "${Environment.DIRECTORY_DOWNLOADS}/${PixivDownloader.DOWNLOAD_SUBDIR}",
            )
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw PixivException(PixivErrorCode.EXPORT_ERROR, "无法在下载目录创建图片文件")
        pendingUri = uri
        return resolver.openOutputStream(uri, "w") ?: run {
            abort()
            throw PixivException(PixivErrorCode.EXPORT_ERROR, "无法打开下载文件输出流")
        }
    }

    override fun commit(): CommittedPixivFile {
        val uri = pendingUri ?: throw PixivException(PixivErrorCode.EXPORT_ERROR, "下载文件尚未创建")
        val doneValues = ContentValues().apply {
            put(MediaStore.MediaColumns.IS_PENDING, 0)
        }
        val updatedRows = resolver.update(uri, doneValues, null, null)
        if (updatedRows <= 0) {
            throw PixivException(PixivErrorCode.EXPORT_ERROR, "无法提交下载文件（MediaStore 状态更新失败）")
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
        return CommittedPixivFile(
            fileName = resolvedName,
            relativePath = "${PixivDownloader.DOWNLOAD_DISPLAY_DIR}/$resolvedName",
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
