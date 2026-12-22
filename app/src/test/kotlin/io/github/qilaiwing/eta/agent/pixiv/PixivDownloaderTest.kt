package io.github.qilaiwing.eta.agent.pixiv

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PixivDownloaderTest {

    private val jpegBytes = byteArrayOf(
        0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(),
        0x00, 0x10, 0x4A, 0x46, 0x49, 0x46, 0x00, 0x01, 0x01, 0x00,
    )
    private val pngBytes = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
        0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52,
    )

    private class MemorySink(
        val desiredName: String,
        val mime: String,
        val failOnCommit: Boolean = false,
    ) : PixivDownloadSink {
        val buffer = ByteArrayOutputStream()
        var committed = false
        var aborted = false

        override fun openOutputStream(): OutputStream = buffer

        override fun commit(): CommittedPixivFile {
            if (failOnCommit) throw PixivException(PixivErrorCode.EXPORT_ERROR, "commit failed")
            committed = true
            return CommittedPixivFile(
                fileName = desiredName,
                relativePath = "${PixivDownloader.DOWNLOAD_DISPLAY_DIR}/$desiredName",
                fileSizeBytes = buffer.size().toLong(),
                contentUri = "content://downloads/public_downloads/$desiredName",
            )
        }

        override fun abort() {
            aborted = true
        }
    }

    private fun multiPageIllust(): PixivIllust = PixivIllust(
        id = "556677",
        title = "Summer/Beach:Part*1",
        userId = "101",
        userName = "Sensei?Art",
        pageCount = 2,
        pages = listOf(
            PixivImagePage(largeUrl = "https://img.test/p0_l.jpg", originalUrl = "https://img.test/p0_orig.png"),
            PixivImagePage(largeUrl = "https://img.test/p1_l.jpg", originalUrl = "https://img.test/p1_orig.jpg"),
        ),
    )

    @Test
    fun downloadsMultiPageIllustWithSanitizedFileNamesAndMimeExtensions() = runBlocking {
        val sinks = mutableListOf<MemorySink>()
        val progressEvents = mutableListOf<PixivDownloadProgress>()

        val result = PixivDownloader.downloadToSinks(
            illust = multiPageIllust(),
            pageIndices = null,
            quality = PixivImageQuality.ORIGINAL,
            bytesProvider = { url -> if (url.endsWith(".png")) pngBytes else jpegBytes },
            sinkFactory = { name, mime -> MemorySink(name, mime).also { sinks.add(it) } },
            onProgress = { progressEvents.add(it) },
        )

        assertEquals(2, result.pageCount)
        assertEquals(2, sinks.size)
        assertTrue(sinks.all { it.committed && !it.aborted })
        assertTrue(result.savedFiles[0].fileName.endsWith("_556677_p0.png"))
        assertTrue(result.savedFiles[1].fileName.endsWith("_556677_p1.jpg"))
        assertTrue(!result.savedFiles[0].fileName.contains('/'))
        assertTrue(!result.savedFiles[0].fileName.contains('*'))
        assertArrayEquals(pngBytes, sinks[0].buffer.toByteArray())
        assertArrayEquals(jpegBytes, sinks[1].buffer.toByteArray())
        assertEquals(2, progressEvents.size)
        assertEquals(2, progressEvents.last().completedPages)
    }

    @Test
    fun abortsPendingSinkOnCancellationOrCommitFailure() = runBlocking {
        val sinks = mutableListOf<MemorySink>()
        val callCount = AtomicInteger(0)

        val err = runCatching {
            PixivDownloader.downloadToSinks(
                illust = multiPageIllust(),
                pageIndices = listOf(0),
                quality = PixivImageQuality.LARGE,
                bytesProvider = { jpegBytes },
                sinkFactory = { name, mime ->
                    MemorySink(name, mime, failOnCommit = true).also { sinks.add(it) }
                },
            )
        }.exceptionOrNull()

        assertTrue(err is PixivException)
        assertEquals(1, sinks.size)
        assertTrue("commit 失败后必须 abort 删除残缺 IS_PENDING 记录", sinks[0].aborted)

        // 中途取消同样触发 abort
        val cancelSinks = mutableListOf<MemorySink>()
        val cancelErr = runCatching {
            PixivDownloader.downloadToSinks(
                illust = multiPageIllust(),
                pageIndices = listOf(0),
                quality = PixivImageQuality.LARGE,
                bytesProvider = { jpegBytes },
                sinkFactory = { name, mime -> MemorySink(name, mime).also { cancelSinks.add(it) } },
                checkCancelled = {
                    if (callCount.incrementAndGet() >= 3) {
                        throw CancellationException("user cancelled")
                    }
                },
            )
        }.exceptionOrNull()
        assertTrue(cancelErr is CancellationException)
        assertEquals(1, cancelSinks.size)
        assertTrue(cancelSinks[0].aborted)
    }

    @Test
    fun rejectsOutOfRangePageIndex() = runBlocking {
        val err = runCatching {
            PixivDownloader.downloadToSinks(
                illust = multiPageIllust(),
                pageIndices = listOf(5),
                quality = PixivImageQuality.LARGE,
                bytesProvider = { jpegBytes },
                sinkFactory = { name, mime -> MemorySink(name, mime) },
            )
        }.exceptionOrNull() as? PixivException
        assertEquals(PixivErrorCode.INVALID_ARGUMENT, err?.code)
    }

    @Test
    fun stripsBidiControlCharsAndTruncatesCjkFileNameByUtf8Bytes() {
        val tricky = "Art\u202Egpj.exe\u2066\u200F\uFEFF_正常名"
        val sanitized = PixivDownloader.sanitizeFileName(tricky)
        assertFalse(sanitized.contains('\u202E'))
        assertFalse(sanitized.contains('\u2066'))
        assertFalse(sanitized.contains('\u200F'))
        assertFalse(sanitized.contains('\uFEFF'))
        assertTrue(sanitized.contains("正常名"))

        val longCjkIllust = PixivIllust(
            id = "1234567890",
            title = "蔚蓝档案超长标题测试✨".repeat(30),
            userName = "超级阿罗娜画师名🎀".repeat(20),
            pageCount = 1,
            pages = listOf(PixivImagePage(originalUrl = "https://img.test/p0.png")),
        )
        val built = PixivDownloader.buildPageFileName(longCjkIllust, pageIndex = 0, extension = "png")
        val utf8Size = built.toByteArray(StandardCharsets.UTF_8).size
        assertTrue("文件名 UTF-8 字节数必须安全低于 255，实际=$utf8Size", utf8Size <= 200)
        assertTrue(built.endsWith("_1234567890_p0.png"))
    }

    @Test
    fun streamsDirectlyToSinkAndRejectsInvalidMagicBeforeCreatingSink() = runBlocking {
        val chunkedPayload = pngBytes + ByteArray(32 * 1024) { (it % 251).toByte() }
        val sinks = mutableListOf<MemorySink>()
        val streamProvider = object : PixivImageStreamProvider {
            override suspend fun <T> withStream(url: String, consumer: suspend (InputStream) -> T): T {
                return ByteArrayInputStream(chunkedPayload).use { consumer(it) }
            }
        }
        val res = PixivDownloader.downloadToSinksFromStreams(
            illust = multiPageIllust(),
            pageIndices = listOf(0),
            quality = PixivImageQuality.ORIGINAL,
            streamProvider = streamProvider,
            sinkFactory = { name, mime -> MemorySink(name, mime).also { sinks.add(it) } },
        )
        assertEquals(1, res.pageCount)
        assertArrayEquals(chunkedPayload, sinks[0].buffer.toByteArray())

        // 非法魔数必须在创建 sink 前直接拒绝
        val badSinks = mutableListOf<MemorySink>()
        val badStreamProvider = object : PixivImageStreamProvider {
            override suspend fun <T> withStream(url: String, consumer: suspend (InputStream) -> T): T {
                return ByteArrayInputStream("not-an-image-payload".toByteArray()).use { consumer(it) }
            }
        }
        val err = runCatching {
            PixivDownloader.downloadToSinksFromStreams(
                illust = multiPageIllust(),
                pageIndices = listOf(0),
                quality = PixivImageQuality.ORIGINAL,
                streamProvider = badStreamProvider,
                sinkFactory = { name, mime -> MemorySink(name, mime).also { badSinks.add(it) } },
            )
        }.exceptionOrNull() as? PixivException
        assertEquals(PixivErrorCode.PARSE_ERROR, err?.code)
        assertEquals("魔数校验失败时不应创建 MediaStore sink", 0, badSinks.size)
    }
}
