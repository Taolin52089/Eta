package io.github.qilaiwing.eta.agent.manga

import android.app.Application
import io.github.qilaiwing.eta.agent.runtime.AgentRunCancelledException
import io.github.qilaiwing.eta.agent.runtime.AgentRunController
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class MangaExporterTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun makeJpeg(
        width: Int,
        height: Int,
        seed: Int,
        components: Int = 3,
        sofMarker: Int = 0xC0,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(0xFF)
        out.write(0xD8)
        val sofLen = 8 + 3 * components
        out.write(0xFF)
        out.write(sofMarker)
        out.write((sofLen shr 8) and 0xFF)
        out.write(sofLen and 0xFF)
        out.write(8)
        out.write((height shr 8) and 0xFF)
        out.write(height and 0xFF)
        out.write((width shr 8) and 0xFF)
        out.write(width and 0xFF)
        out.write(components)
        for (c in 1..components) {
            out.write(c)
            out.write(0x11)
            out.write(0x00)
        }
        out.write(byteArrayOf(0xFF.toByte(), 0xDA.toByte(), 0x00, 0x08, 0x01, 0x01, 0x00, 0x00, 0x3F, 0x00))
        repeat(128) { idx -> out.write((idx + seed) and 0x7F) }
        out.write(0xFF)
        out.write(0xD9)
        return out.toByteArray()
    }

    private class FileTestSink(
        private val targetFile: File,
        private val contentUri: String = "content://media/external/downloads/99",
    ) : MangaExportSink {
        var committed = false
            private set
        var aborted = false
            private set

        override fun openOutputStream(): OutputStream = FileOutputStream(targetFile)

        override fun commit(): CommittedExportFile {
            committed = true
            return CommittedExportFile(
                fileName = targetFile.name,
                relativePath = "${MangaExporter.EXPORT_DISPLAY_DIR}/${targetFile.name}",
                fileSizeBytes = targetFile.length(),
                contentUri = contentUri,
            )
        }

        override fun abort() {
            aborted = true
            targetFile.delete()
        }
    }

    @Test
    fun exportSingleChapterZipUsesFlatStoredEntries() = runBlocking {
        val img1 = makeJpeg(900, 1200, seed = 1)
        val img2 = makeJpeg(900, 1200, seed = 2)
        val album = MangaAlbumDetail(
            albumId = "1494553",
            title = "测试:非法/字符*标题",
            chapters = listOf(MangaChapterBrief("1494553", "第1话", 1)),
        )
        val outFile = File(tempFolder.root, "single.zip")
        val sink = FileTestSink(outFile)
        val provider = object : MangaExportPageProvider {
            override suspend fun fetchChapterDetail(chapterId: String, albumId: String) =
                MangaChapterDetail(chapterId, albumId, "第1话", listOf("00001.jpg", "00002.jpg"))

            override suspend fun loadUnscrambledJpeg(chapter: MangaChapterDetail, pageIndex: Int) =
                MangaExportPageImage(if (pageIndex == 0) img1 else img2, 900, 1200)
        }

        val progressEvents = mutableListOf<MangaExportProgress>()
        val result = MangaExporter.exportToSink(
            album = album,
            chaptersToExport = album.chapters,
            isSingleChapter = true,
            format = MangaExportFormat.ZIP,
            pageProvider = provider,
            sink = sink,
            onProgress = { progressEvents.add(it) },
        )

        assertTrue(sink.committed)
        assertFalse(sink.aborted)
        assertEquals(MangaExportFormat.ZIP, result.format)
        assertEquals(MangaDownloadSummary.SCOPE_CHAPTER, result.downloadScope)
        assertEquals(2, result.pageCount)
        assertEquals(listOf(1, 2), progressEvents.map { it.completedPages })

        ZipFile(outFile).use { zip ->
            val e1 = zip.getEntry("001.jpg")
            val e2 = zip.getEntry("002.jpg")
            assertEquals(ZipEntry.STORED, e1.method)
            assertEquals(ZipEntry.STORED, e2.method)
            assertArrayEquals(img1, zip.getInputStream(e1).readBytes())
            assertArrayEquals(img2, zip.getInputStream(e2).readBytes())
        }
    }

    @Test
    fun exportMultiChapterZipCreatesPerChapterSubfolders() = runBlocking {
        val imgA = makeJpeg(800, 1100, seed = 10)
        val imgB = makeJpeg(800, 1100, seed = 20)
        val album = MangaAlbumDetail(
            albumId = "555",
            title = "连载作品",
            chapters = listOf(
                MangaChapterBrief("5551", "第1话:序章", 1),
                MangaChapterBrief("5552", "第2话/展开", 2),
            ),
        )
        val outFile = File(tempFolder.root, "multi.zip")
        val sink = FileTestSink(outFile)
        val provider = object : MangaExportPageProvider {
            override suspend fun fetchChapterDetail(chapterId: String, albumId: String) =
                MangaChapterDetail(chapterId, albumId, chapterId, listOf("00001.jpg"))

            override suspend fun loadUnscrambledJpeg(chapter: MangaChapterDetail, pageIndex: Int) =
                MangaExportPageImage(if (chapter.chapterId == "5551") imgA else imgB, 800, 1100)
        }

        val result = MangaExporter.exportToSink(
            album = album,
            chaptersToExport = album.chapters,
            isSingleChapter = false,
            format = MangaExportFormat.ZIP,
            pageProvider = provider,
            sink = sink,
        )

        assertEquals(MangaDownloadSummary.SCOPE_ALBUM, result.downloadScope)
        assertEquals(2, result.chapterCount)
        assertEquals(2, result.pageCount)

        ZipFile(outFile).use { zip ->
            val names = zip.entries().toList().map { it.name }
            assertEquals(listOf("01_第1话_序章/001.jpg", "02_第2话_展开/001.jpg"), names)
        }
    }

    @Test
    fun exportPdfWritesValidStreamAndCancellationAbortsAndDeletesFile() {
        val img1 = makeJpeg(1000, 1400, seed = 3)
        val img2 = makeJpeg(1000, 1400, seed = 4)
        val album = MangaAlbumDetail(
            albumId = "777",
            title = "PDF测试本",
            chapters = listOf(MangaChapterBrief("777", "第1话", 1)),
        )

        // 1. 正常 PDF 导出
        val okFile = File(tempFolder.root, "ok.pdf")
        val okSink = FileTestSink(okFile)
        val okProvider = object : MangaExportPageProvider {
            override suspend fun fetchChapterDetail(chapterId: String, albumId: String) =
                MangaChapterDetail(chapterId, albumId, "第1话", listOf("001.jpg", "002.jpg"))

            override suspend fun loadUnscrambledJpeg(chapter: MangaChapterDetail, pageIndex: Int) =
                MangaExportPageImage(if (pageIndex == 0) img1 else img2, 1000, 1400)
        }
        val okResult = runBlocking {
            MangaExporter.exportToSink(
                album = album,
                chaptersToExport = album.chapters,
                isSingleChapter = false,
                format = MangaExportFormat.PDF,
                pageProvider = okProvider,
                sink = okSink,
            )
        }
        assertTrue(okSink.committed)
        assertEquals(2, okResult.pageCount)
        val pdfText = String(okFile.readBytes(), StandardCharsets.ISO_8859_1)
        assertTrue(pdfText.startsWith("%PDF-1.4\n"))
        assertTrue(pdfText.contains("/Count 2"))
        assertTrue(pdfText.endsWith("%%EOF\n"))

        // 2. 第 2 页加载期间取消 -> 立刻抛出 AgentRunCancelledException 并删除残缺文件
        val cancelFile = File(tempFolder.root, "cancelled.pdf")
        val cancelSink = FileTestSink(cancelFile)
        val controller = AgentRunController()
        val cancellingProvider = object : MangaExportPageProvider {
            override suspend fun fetchChapterDetail(chapterId: String, albumId: String) =
                MangaChapterDetail(chapterId, albumId, "第1话", listOf("001.jpg", "002.jpg"))

            override suspend fun loadUnscrambledJpeg(chapter: MangaChapterDetail, pageIndex: Int): MangaExportPageImage {
                if (pageIndex == 1) {
                    controller.cancel()
                }
                return MangaExportPageImage(if (pageIndex == 0) img1 else img2, 1000, 1400)
            }
        }
        assertThrows(AgentRunCancelledException::class.java) {
            runBlocking {
                MangaExporter.exportToSink(
                    album = album,
                    chaptersToExport = album.chapters,
                    isSingleChapter = false,
                    format = MangaExportFormat.PDF,
                    pageProvider = cancellingProvider,
                    sink = cancelSink,
                    checkCancelled = { controller.throwIfCancelled() },
                )
            }
        }
        assertFalse(cancelSink.committed)
        assertTrue(cancelSink.aborted)
        assertFalse("取消后不得残留未完成文件", cancelFile.exists())
    }

    @Test
    fun buildDesiredFileNameSanitizesIllegalCharacters() {
        val album = MangaAlbumDetail(albumId = "422866", title = "A/B:C*D?\"<E>|")
        val name = MangaExporter.buildDesiredFileName(
            album = album,
            singleChapter = MangaChapterBrief("422866", "第1话/前篇", 1),
            format = MangaExportFormat.PDF,
        )
        assertTrue(name.startsWith("JM422866_"))
        assertTrue(name.endsWith(".pdf"))
        assertFalse(name.contains("/"))
        assertFalse(name.contains(":"))
        assertFalse(name.contains("*"))
        assertFalse(name.contains("?"))
    }

    @Test
    fun exportReusesExistingDiskCacheWithoutWritingBackNewPages() = runBlocking {
        val app = RuntimeEnvironment.getApplication()
        val cacheDir = tempFolder.newFolder("export_disk_cache")
        val diskCache = MangaDiskCache(rootDir = cacheDir, maxBytesProvider = { 64L * 1024L * 1024L })

        val cachedPage0 = makeJpeg(800, 1200, seed = 11)
        val networkPage1 = makeJpeg(800, 1200, seed = 22)
        val chapter = MangaChapterDetail(
            chapterId = "100001", // < scrambleId(220980)，scrambleNum == 0 可直接走 baseline 透传
            albumId = "100001",
            title = "第1话",
            images = listOf("00001.jpg", "00002.jpg"),
            scrambleId = JmScramble.DEFAULT_SCRAMBLE_ID,
            addTime = 1700000000L,
        )
        val versionTag = "s${chapter.scrambleId}_t${chapter.addTime}"
        diskCache.putPage(chapter.chapterId, 0, "00001.jpg", versionTag, cachedPage0)

        val imgServer = MockWebServer()
        val requestedImgPaths = mutableListOf<String>()
        imgServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                if (path.startsWith("/media/photos/")) {
                    requestedImgPaths.add(path)
                }
                return if (path.endsWith("/00002.jpg")) {
                    MockResponse().setResponseCode(200).setBody(Buffer().write(networkPage1))
                } else {
                    MockResponse().setResponseCode(404)
                }
            }
        }
        imgServer.start()
        try {
            val origin = imgServer.url("/").toString().trimEnd('/')
            val client = JmClient(
                httpClient = OkHttpClient(),
                apiPool = JmDomainPool(listOf(origin)),
                imagePool = JmDomainPool(listOf(origin)),
            )
            val repo = MangaRepository(
                context = app,
                client = client,
                diskCache = diskCache,
                pageLoader = MangaPageLoader(client, diskCache),
                coverLoader = MangaCoverLoader(client, diskCache),
            )
            val provider = RepositoryExportPageProvider(repo, writeBackToCache = false)

            // 1. 渐进式 (SOF2) 与 CMYK (4 通道) 必须拒绝直透，仅放行 baseline RGB / Gray
            val baselineRgb = makeJpeg(800, 1200, seed = 1, components = 3, sofMarker = 0xC0)
            val baselineGray = makeJpeg(800, 1200, seed = 2, components = 1, sofMarker = 0xC0)
            val progressiveRgb = makeJpeg(800, 1200, seed = 3, components = 3, sofMarker = 0xC2)
            val cmykJpeg = makeJpeg(800, 1200, seed = 4, components = 4, sofMarker = 0xC0)
            assertNotNull(provider.canPassthroughJpeg(baselineRgb, scrambleNum = 0))
            assertNotNull(provider.canPassthroughJpeg(baselineGray, scrambleNum = 0))
            assertNull("渐进式 JPEG 不得直接透传", provider.canPassthroughJpeg(progressiveRgb, scrambleNum = 0))
            assertNull("CMYK JPEG 不得直接透传", provider.canPassthroughJpeg(cmykJpeg, scrambleNum = 0))

            // 2. 第 0 页命中磁盘缓存（零网络请求），第 1 页拉网络但不写回污染磁盘缓存
            val p0 = provider.loadUnscrambledJpeg(chapter, 0)
            assertArrayEquals(cachedPage0, p0.jpegBytes)
            assertTrue("已缓存页不得发网络请求", requestedImgPaths.isEmpty())

            val p1 = provider.loadUnscrambledJpeg(chapter, 1)
            assertArrayEquals(networkPage1, p1.jpegBytes)
            assertEquals(1, requestedImgPaths.size)
            assertNull(
                "默认导出不得写回未缓存页污染阅读磁盘缓存",
                diskCache.getPage(chapter.chapterId, 1, "00002.jpg", versionTag),
            )
            assertNotNull(
                "原有阅读缓存页应保持完好",
                diskCache.getPage(chapter.chapterId, 0, "00001.jpg", versionTag),
            )
        } finally {
            imgServer.shutdown()
        }
    }

    @Test
    fun exportFetchesChaptersOnDemandAndIncludesChapterPageInError() {
        val events = mutableListOf<String>()
        val img = makeJpeg(800, 1000, seed = 7)
        val album = MangaAlbumDetail(
            albumId = "888",
            title = "按需测试本",
            totalPhotos = 2,
            chapters = listOf(
                MangaChapterBrief("8881", "第1话", 1),
                MangaChapterBrief("8882", "第2话", 2),
            ),
        )

        val okFile = File(tempFolder.root, "ondemand.pdf")
        val okSink = FileTestSink(okFile)
        runBlocking {
            MangaExporter.exportToSink(
                album = album,
                chaptersToExport = album.chapters,
                isSingleChapter = false,
                format = MangaExportFormat.PDF,
                pageProvider = object : MangaExportPageProvider {
                    override suspend fun fetchChapterDetail(chapterId: String, albumId: String): MangaChapterDetail {
                        events.add("fetch:$chapterId")
                        return MangaChapterDetail(chapterId, albumId, chapterId, listOf("001.jpg"))
                    }

                    override suspend fun loadUnscrambledJpeg(chapter: MangaChapterDetail, pageIndex: Int): MangaExportPageImage {
                        events.add("page:${chapter.chapterId}:$pageIndex")
                        return MangaExportPageImage(img, 800, 1000)
                    }
                },
                sink = okSink,
            )
        }
        assertEquals(listOf("fetch:8881", "page:8881:0", "fetch:8882", "page:8882:0"), events)

        val failFile = File(tempFolder.root, "page_err.pdf")
        val failSink = FileTestSink(failFile)
        val err = assertThrows(MangaException::class.java) {
            runBlocking {
                MangaExporter.exportToSink(
                    album = album,
                    chaptersToExport = listOf(MangaChapterBrief("8882", "第2话", 2)),
                    isSingleChapter = true,
                    format = MangaExportFormat.PDF,
                    pageProvider = object : MangaExportPageProvider {
                        override suspend fun fetchChapterDetail(chapterId: String, albumId: String) =
                            MangaChapterDetail(chapterId, albumId, "第2话", listOf("001.jpg", "002.jpg"))

                        override suspend fun loadUnscrambledJpeg(chapter: MangaChapterDetail, pageIndex: Int): MangaExportPageImage {
                            if (pageIndex == 1) {
                                throw MangaException(MangaErrorCode.NETWORK, "连接超时")
                            }
                            return MangaExportPageImage(img, 800, 1000)
                        }
                    },
                    sink = failSink,
                )
            }
        }
        assertTrue(err.message.contains("第2话"))
        assertTrue(err.message.contains("第 2 页"))
        assertTrue(failSink.aborted)
        assertFalse(failFile.exists())
    }
}
