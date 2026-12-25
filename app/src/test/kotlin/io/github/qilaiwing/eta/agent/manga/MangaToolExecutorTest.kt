package io.github.qilaiwing.eta.agent.manga

import android.app.Application
import io.github.qilaiwing.eta.agent.model.provider.AgentModelClient
import io.github.qilaiwing.eta.agent.runtime.AgentRunCancelledException
import io.github.qilaiwing.eta.agent.runtime.AgentRunController
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipFile
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
class MangaToolExecutorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class FakeDataSource : MangaDataSource {
        var fetchChapterCalledCount = 0
        var lastSearchScope: MangaSearchScope? = null
        var lastBrowseCategory: MangaBrowseCategory? = null
        var lastBrowseTimeRange: MangaTimeRange? = null
        var lastBrowseOrder: MangaSearchOrder? = null

        override suspend fun search(
            query: String,
            order: MangaSearchOrder,
            page: Int,
            scope: MangaSearchScope,
        ): MangaSearchPage {
            lastSearchScope = scope
            return MangaSearchPage(
                query = query,
                order = order.wireValue,
                page = page,
                total = 2,
                items = listOf(
                    MangaSearchItem(
                        albumId = "1494553",
                        title = "示例标题 https://evil.example/cover.jpg",
                        author = "画师A",
                        category = "同人",
                        addDate = "2026-12-01",
                    ),
                ),
                scope = scope.wireValue,
                isBrowse = false,
            )
        }

        override suspend fun browse(
            category: MangaBrowseCategory,
            timeRange: MangaTimeRange,
            order: MangaSearchOrder,
            page: Int,
        ): MangaSearchPage {
            lastBrowseCategory = category
            lastBrowseTimeRange = timeRange
            lastBrowseOrder = order
            return MangaSearchPage(
                query = "",
                order = order.wireValue,
                page = page,
                total = 290,
                items = listOf(
                    MangaSearchItem(
                        albumId = "287234",
                        title = "周榜第一 https://evil.example/rank.jpg",
                        author = "画师B",
                        category = "同人",
                        addDate = "2026-12-01",
                    ),
                ),
                category = category.wireValue,
                timeRange = timeRange.wireValue,
                isBrowse = true,
            )
        }

        override suspend fun fetchAlbum(albumId: String): MangaAlbumDetail =
            MangaAlbumDetail(
                albumId = albumId,
                title = "长篇测试作品",
                authors = listOf("作者A"),
                tags = listOf("全彩", "中文"),
                description = "简介带链接 https://cdn-msp.example/a.webp 与 data:image/png;base64,AAAA",
                totalViews = "1000",
                likes = "200",
                totalPhotos = 45,
                chapters = listOf(
                    MangaChapterBrief("1494553", "第1话", 1),
                    MangaChapterBrief("1494554", "第2话", 2),
                    MangaChapterBrief("1494555", "第3话", 3),
                ),
            )

        override suspend fun fetchChapter(chapterId: String, albumIdHint: String): MangaChapterDetail {
            fetchChapterCalledCount++
            error("action=read 不应阻塞拉取整话图片列表")
        }

        override suspend fun testConnectivity(): MangaConnectivityResult =
            MangaConnectivityResult(ok = true, apiDomain = "https://www.cdngwc.club", latencyMs = 100)
    }

    @Test
    fun disabledConfigRejectsCallCleanly() {
        val context = RuntimeEnvironment.getApplication()
        val executor = MangaToolExecutor(
            context = context,
            runController = AgentRunController(),
            dataSourceProvider = { FakeDataSource() },
            configProvider = { MangaConfig(enabled = false) },
            progressProvider = { null },
        )

        val res = executor.execute(
            AgentModelClient.ToolCall("call-1", MangaToolCatalog.TOOL_NAME, """{"action":"search","query":"test"}"""),
        )
        assertTrue(res.images.isEmpty())
        val obj = JSONObject(res.content)
        assertFalse(obj.getBoolean("ok"))
        assertEquals(MangaErrorCode.DISABLED.name, obj.getString("code"))
        val payload = MangaActivityPayload.decode(res.command)
        assertEquals(MangaErrorCode.DISABLED.name, payload?.errorCode)
    }

    @Test
    fun searchAndDetailEnforceZeroImagePollutionAnd8KbBudget() {
        val context = RuntimeEnvironment.getApplication()
        val fake = FakeDataSource()
        val executor = MangaToolExecutor(
            context = context,
            runController = AgentRunController(),
            dataSourceProvider = { fake },
            configProvider = { MangaConfig(enabled = true) },
            progressProvider = { null },
        )

        val searchRes = executor.execute(
            AgentModelClient.ToolCall("call-2", MangaToolCatalog.TOOL_NAME, """{"action":"search","query":"蓝档"}"""),
        )
        assertTrue(searchRes.images.isEmpty())
        assertTrue(searchRes.content.toByteArray(StandardCharsets.UTF_8).size <= MangaToolExecutor.MAX_LLM_CONTENT_BYTES)
        assertFalse(searchRes.content.contains("https://"))
        assertFalse(searchRes.content.contains("http://"))
        assertFalse(searchRes.content.contains("data:image"))
        val searchPayload = MangaActivityPayload.decode(searchRes.command)
        assertNotNull(searchPayload)
        assertEquals(1, searchPayload!!.items.size)

        val detailRes = executor.execute(
            AgentModelClient.ToolCall("call-3", MangaToolCatalog.TOOL_NAME, """{"action":"detail","album_id":"JM1494553"}"""),
        )
        assertTrue(detailRes.images.isEmpty())
        assertTrue(detailRes.content.toByteArray(StandardCharsets.UTF_8).size <= MangaToolExecutor.MAX_LLM_CONTENT_BYTES)
        assertFalse(detailRes.content.contains("https://"))
        assertFalse(detailRes.content.contains("data:image"))
        assertEquals("1494553", JSONObject(detailRes.content).getString("album_id"))
    }

    @Test
    fun readActionUsesSavedProgressWithoutBlockingChapterFetchAndRespectsExplicitOverride() {
        val context = RuntimeEnvironment.getApplication()
        val fake = FakeDataSource()
        val saved = MangaProgress(
            albumId = "1494553",
            chapterId = "1494554",
            chapterIndex = 2,
            chapterTitle = "第2话",
            pageIndex = 9,
            pageCount = 20,
            updatedAt = 1000L,
        )
        val executor = MangaToolExecutor(
            context = context,
            runController = AgentRunController(),
            dataSourceProvider = { fake },
            configProvider = { MangaConfig(enabled = true) },
            progressProvider = { if (it == "1494553") saved else null },
        )

        // 未显式指定章节时复用本地断点
        val resumeRes = executor.execute(
            AgentModelClient.ToolCall("call-4", MangaToolCatalog.TOOL_NAME, """{"action":"read","album_id":"1494553"}"""),
        )
        assertEquals(0, fake.fetchChapterCalledCount)
        assertTrue(resumeRes.images.isEmpty())
        val resumePayload = MangaActivityPayload.decode(resumeRes.command)!!
        assertEquals("1494554", resumePayload.targetChapterId)
        assertEquals(2, resumePayload.targetChapterIndex)
        assertEquals(9, resumePayload.targetPageIndex)

        // 显式指定 chapter_index=3 & page_index=5 时覆盖断点（1-based -> 0-based）
        val explicitRes = executor.execute(
            AgentModelClient.ToolCall(
                "call-5",
                MangaToolCatalog.TOOL_NAME,
                """{"action":"read","album_id":"1494553","chapter_index":3,"page_index":5}""",
            ),
        )
        val explicitPayload = MangaActivityPayload.decode(explicitRes.command)!!
        assertEquals("1494555", explicitPayload.targetChapterId)
        assertEquals(3, explicitPayload.targetChapterIndex)
        assertEquals(4, explicitPayload.targetPageIndex)
    }

    @Test
    fun invalidArgumentsReturnStructuredError() {
        val context = RuntimeEnvironment.getApplication()
        val executor = MangaToolExecutor(
            context = context,
            runController = AgentRunController(),
            dataSourceProvider = { FakeDataSource() },
            configProvider = { MangaConfig(enabled = true) },
            progressProvider = { null },
        )

        val badJson = executor.execute(AgentModelClient.ToolCall("c1", MangaToolCatalog.TOOL_NAME, "{bad"))
        assertEquals(MangaErrorCode.INVALID_ARGUMENT.name, JSONObject(badJson.content).getString("code"))

        val missingDownloadAlbum = executor.execute(AgentModelClient.ToolCall("c2", MangaToolCatalog.TOOL_NAME, """{"action":"download"}"""))
        assertEquals(MangaErrorCode.INVALID_ARGUMENT.name, JSONObject(missingDownloadAlbum.content).getString("code"))

        val unknownAction = executor.execute(AgentModelClient.ToolCall("c2b", MangaToolCatalog.TOOL_NAME, """{"action":"unknown_op"}"""))
        assertEquals(MangaErrorCode.INVALID_ARGUMENT.name, JSONObject(unknownAction.content).getString("code"))

        val missingQuery = executor.execute(AgentModelClient.ToolCall("c3", MangaToolCatalog.TOOL_NAME, """{"action":"search"}"""))
        assertEquals(MangaErrorCode.INVALID_ARGUMENT.name, JSONObject(missingQuery.content).getString("code"))
    }

    @Test
    fun urlSanitizationCleansAddDateTotalViewsLikesAndCaps50KbAction() {
        val context = RuntimeEnvironment.getApplication()
        val dirtySource = object : MangaDataSource {
            override suspend fun search(
                query: String,
                order: MangaSearchOrder,
                page: Int,
                scope: MangaSearchScope,
            ): MangaSearchPage =
                MangaSearchPage(
                    query = query,
                    order = order.wireValue,
                    page = page,
                    total = 1,
                    items = listOf(
                        MangaSearchItem(
                            albumId = "1494553https://evil.com",
                            title = "正常标题",
                            author = "画师 http://bad.local/a.png",
                            category = "同人 https://cat.invalid/x",
                            addDate = "https://cdn.evil/date.jpg",
                        ),
                    ),
                    scope = scope.wireValue,
                )

            override suspend fun browse(
                category: MangaBrowseCategory,
                timeRange: MangaTimeRange,
                order: MangaSearchOrder,
                page: Int,
            ): MangaSearchPage = search("", order, page, MangaSearchScope.ALL).copy(
                category = category.wireValue,
                timeRange = timeRange.wireValue,
                isBrowse = true,
            )

            override suspend fun fetchAlbum(albumId: String): MangaAlbumDetail =
                MangaAlbumDetail(
                    albumId = "1494553/extra",
                    title = "标题",
                    authors = listOf("作者"),
                    tags = listOf("标签 https://tag.evil/1"),
                    description = "x".repeat(5000) + " https://tail.evil/img.png",
                    totalViews = "https://views.evil/123",
                    likes = "http://likes.evil/456",
                    totalPhotos = 10,
                    chapters = List(30) { i ->
                        MangaChapterBrief("${200000 + i}", "第${i + 1}话", i + 1)
                    },
                )

            override suspend fun fetchChapter(chapterId: String, albumIdHint: String): MangaChapterDetail =
                error("unused")

            override suspend fun testConnectivity(): MangaConnectivityResult =
                MangaConnectivityResult(ok = true)
        }
        val executor = MangaToolExecutor(
            context = context,
            runController = AgentRunController(),
            dataSourceProvider = { dirtySource },
            configProvider = { MangaConfig(enabled = true) },
            progressProvider = { null },
        )

        val searchRes = executor.execute(
            AgentModelClient.ToolCall("u1", MangaToolCatalog.TOOL_NAME, """{"action":"search","query":"q"}"""),
        )
        assertFalse(searchRes.content.contains("http://"))
        assertFalse(searchRes.content.contains("https://"))
        assertTrue(searchRes.content.toByteArray(StandardCharsets.UTF_8).size <= MangaToolExecutor.MAX_LLM_CONTENT_BYTES)

        val detailRes = executor.execute(
            AgentModelClient.ToolCall("u2", MangaToolCatalog.TOOL_NAME, """{"action":"detail","album_id":"1494553"}"""),
        )
        assertFalse(detailRes.content.contains("http://"))
        assertFalse(detailRes.content.contains("https://"))
        assertTrue(detailRes.content.toByteArray(StandardCharsets.UTF_8).size <= MangaToolExecutor.MAX_LLM_CONTENT_BYTES)
        val detailPayload = MangaActivityPayload.decode(detailRes.command)!!
        assertEquals(30, detailPayload.chapterCount)
        assertEquals(30, detailPayload.effectiveChapterCount)

        val hugeActionArgs = JSONObject().put("action", "x".repeat(50_000)).toString()
        val hugeActionRes = executor.execute(
            AgentModelClient.ToolCall("u3", MangaToolCatalog.TOOL_NAME, hugeActionArgs),
        )
        assertTrue(hugeActionRes.content.toByteArray(StandardCharsets.UTF_8).size <= MangaToolExecutor.MAX_LLM_CONTENT_BYTES)
        assertTrue(
            hugeActionRes.command!!.toByteArray(StandardCharsets.UTF_8).size <= MangaActivityPayload.MAX_COMMAND_BYTES,
        )
        assertEquals(MangaErrorCode.INVALID_ARGUMENT.name, JSONObject(hugeActionRes.content).getString("code"))
    }

    @Test
    fun browseAndScopedSearchPassParametersAndEnforceRedlines() {
        val context = RuntimeEnvironment.getApplication()
        val fakeSource = FakeDataSource()
        val executor = MangaToolExecutor(
            context = context,
            runController = AgentRunController(),
            dataSourceProvider = { fakeSource },
            configProvider = { MangaConfig(enabled = true) },
            progressProvider = { null },
        )

        val browseRes = executor.execute(
            AgentModelClient.ToolCall(
                "b1",
                MangaToolCatalog.TOOL_NAME,
                """{"action":"browse","category":"doujin","time_range":"week","order":"popular","page":2}""",
            ),
        )
        assertTrue(browseRes.images.isEmpty())
        assertFalse(browseRes.content.contains("https://"))
        assertTrue(browseRes.content.toByteArray(StandardCharsets.UTF_8).size <= MangaToolExecutor.MAX_LLM_CONTENT_BYTES)
        assertEquals(MangaBrowseCategory.DOUJIN, fakeSource.lastBrowseCategory)
        assertEquals(MangaTimeRange.WEEK, fakeSource.lastBrowseTimeRange)
        assertEquals(MangaSearchOrder.POPULAR, fakeSource.lastBrowseOrder)

        val browseJson = JSONObject(browseRes.content)
        assertTrue(browseJson.getBoolean("ok"))
        assertEquals("browse", browseJson.getString("action"))
        assertEquals("doujin", browseJson.getString("category"))
        assertEquals("week", browseJson.getString("time_range"))

        val browsePayload = MangaActivityPayload.decode(browseRes.command)!!
        assertEquals(MangaActivityPayload.ACTION_BROWSE, browsePayload.action)
        assertEquals("doujin", browsePayload.category)
        assertEquals("week", browsePayload.timeRange)

        val scopedSearchRes = executor.execute(
            AgentModelClient.ToolCall(
                "s1",
                MangaToolCatalog.TOOL_NAME,
                """{"action":"search","query":"shiroko","scope":"character","order":"score"}""",
            ),
        )
        assertEquals(MangaSearchScope.CHARACTER, fakeSource.lastSearchScope)
        assertEquals("character", JSONObject(scopedSearchRes.content).getString("scope"))
        assertEquals("character", MangaActivityPayload.decode(scopedSearchRes.command)!!.scope)
    }

    @Test
    fun downloadSingleChapterPdfAndFullAlbumZipEnforceSecurityAndCleanupOnCancel() {
        val context = RuntimeEnvironment.getApplication()
        val fakeSource = FakeDataSource()

        fun makeTestJpeg(seed: Int): ByteArray {
            val out = ByteArrayOutputStream()
            out.write(0xFF)
            out.write(0xD8)
            out.write(byteArrayOf(0xFF.toByte(), 0xC0.toByte(), 0x00, 0x11, 0x08, 0x04, 0x00, 0x03, 0x00, 0x03, 0x01, 0x11, 0x00, 0x02, 0x11, 0x00, 0x03, 0x11, 0x00))
            out.write(byteArrayOf(0xFF.toByte(), 0xDA.toByte(), 0x00, 0x08, 0x01, 0x01, 0x00, 0x00, 0x3F, 0x00))
            repeat(96) { i -> out.write((i + seed) and 0x7F) }
            out.write(0xFF)
            out.write(0xD9)
            return out.toByteArray()
        }

        fun createFileSink(file: File, uri: String): MangaExportSink = object : MangaExportSink {
            override fun openOutputStream(): OutputStream = FileOutputStream(file)
            override fun commit(): CommittedExportFile = CommittedExportFile(
                fileName = file.name,
                relativePath = "${MangaExporter.EXPORT_DISPLAY_DIR}/${file.name}",
                fileSizeBytes = file.length(),
                contentUri = uri,
            )

            override fun abort() {
                file.delete()
            }
        }

        val pageProvider = object : MangaExportPageProvider {
            override suspend fun fetchChapterDetail(chapterId: String, albumId: String) =
                MangaChapterDetail(chapterId, albumId, "章节$chapterId", listOf("001.jpg", "002.jpg"))

            override suspend fun loadUnscrambledJpeg(chapter: MangaChapterDetail, pageIndex: Int) =
                MangaExportPageImage(makeTestJpeg(pageIndex + chapter.chapterId.hashCode()), 768, 1024)
        }

        // 1. 单话默认格式 PDF
        val pdfFile = File(tempFolder.root, "JM1494553_ch2.pdf")
        val pdfExecutor = MangaToolExecutor(
            context = context,
            runController = AgentRunController(),
            dataSourceProvider = { fakeSource },
            configProvider = { MangaConfig(enabled = true) },
            progressProvider = { null },
            downloadHandler = { album, chapters, isSingle, format, checkCancelled ->
                MangaExporter.exportToSink(
                    album = album,
                    chaptersToExport = chapters,
                    isSingleChapter = isSingle,
                    format = format,
                    pageProvider = pageProvider,
                    sink = createFileSink(pdfFile, "content://media/external/downloads/101"),
                    checkCancelled = checkCancelled,
                )
            },
        )
        val pdfRes = pdfExecutor.execute(
            AgentModelClient.ToolCall(
                "d1",
                MangaToolCatalog.TOOL_NAME,
                """{"action":"download","album_id":"1494553","chapter_index":2}""",
            ),
        )
        assertTrue(pdfRes.images.isEmpty())
        assertTrue(pdfRes.content.toByteArray(StandardCharsets.UTF_8).size <= MangaToolExecutor.MAX_LLM_CONTENT_BYTES)
        assertTrue(pdfRes.command!!.toByteArray(StandardCharsets.UTF_8).size <= MangaActivityPayload.MAX_COMMAND_BYTES)
        assertFalse("LLM content 严禁泄露 contentUri", pdfRes.content.contains("content://"))
        assertFalse(pdfRes.content.contains("http://"))
        assertFalse(pdfRes.content.contains("https://"))
        assertFalse(pdfRes.content.contains("base64,"))

        val pdfLlmJson = JSONObject(pdfRes.content)
        assertTrue(pdfLlmJson.getBoolean("ok"))
        assertEquals("download", pdfLlmJson.getString("action"))
        assertEquals("pdf", pdfLlmJson.getString("format"))
        assertEquals("chapter", pdfLlmJson.getString("download_scope"))
        assertEquals("第2话", pdfLlmJson.getString("chapter_title"))
        assertEquals(1, pdfLlmJson.getInt("chapter_count"))
        assertEquals(2, pdfLlmJson.getInt("page_count"))
        assertTrue(pdfFile.exists() && pdfFile.length() > 0L)

        val pdfPayload = MangaActivityPayload.decode(pdfRes.command)!!
        val pdfDownload = pdfPayload.download!!
        assertEquals(MangaActivityPayload.ACTION_DOWNLOAD, pdfPayload.action)
        assertEquals("content://media/external/downloads/101", pdfDownload.contentUri)
        assertEquals("pdf", pdfDownload.format)

        // 2. 整本 ZIP
        val zipFile = File(tempFolder.root, "JM1494553_all.zip")
        val zipExecutor = MangaToolExecutor(
            context = context,
            runController = AgentRunController(),
            dataSourceProvider = { fakeSource },
            configProvider = { MangaConfig(enabled = true) },
            progressProvider = { null },
            downloadHandler = { album, chapters, isSingle, format, checkCancelled ->
                MangaExporter.exportToSink(
                    album = album,
                    chaptersToExport = chapters,
                    isSingleChapter = isSingle,
                    format = format,
                    pageProvider = pageProvider,
                    sink = createFileSink(zipFile, "content://media/external/downloads/102"),
                    checkCancelled = checkCancelled,
                )
            },
        )
        val zipRes = zipExecutor.execute(
            AgentModelClient.ToolCall(
                "d2",
                MangaToolCatalog.TOOL_NAME,
                """{"action":"download","album_id":"1494553","format":"zip"}""",
            ),
        )
        assertTrue(zipRes.images.isEmpty())
        val zipJson = JSONObject(zipRes.content)
        assertEquals("zip", zipJson.getString("format"))
        assertEquals("album", zipJson.getString("download_scope"))
        assertEquals(3, zipJson.getInt("chapter_count"))
        assertEquals(6, zipJson.getInt("page_count"))
        ZipFile(zipFile).use { zf ->
            assertEquals(6, zf.size())
        }

        // 3. 取消中断不得留残缺文件
        val cancelFile = File(tempFolder.root, "JM1494553_cancel.pdf")
        val cancelController = AgentRunController()
        val cancelExecutor = MangaToolExecutor(
            context = context,
            runController = cancelController,
            dataSourceProvider = { fakeSource },
            configProvider = { MangaConfig(enabled = true) },
            progressProvider = { null },
            downloadHandler = { album, chapters, isSingle, format, checkCancelled ->
                MangaExporter.exportToSink(
                    album = album,
                    chaptersToExport = chapters,
                    isSingleChapter = isSingle,
                    format = format,
                    pageProvider = object : MangaExportPageProvider {
                        override suspend fun fetchChapterDetail(chapterId: String, albumId: String) =
                            MangaChapterDetail(chapterId, albumId, "第1话", listOf("001.jpg", "002.jpg"))

                        override suspend fun loadUnscrambledJpeg(chapter: MangaChapterDetail, pageIndex: Int): MangaExportPageImage {
                            if (pageIndex == 1) cancelController.cancel()
                            return MangaExportPageImage(makeTestJpeg(pageIndex), 768, 1024)
                        }
                    },
                    sink = createFileSink(cancelFile, "content://media/external/downloads/103"),
                    checkCancelled = checkCancelled,
                )
            },
        )
        assertThrows(AgentRunCancelledException::class.java) {
            cancelExecutor.execute(
                AgentModelClient.ToolCall(
                    "d3",
                    MangaToolCatalog.TOOL_NAME,
                    """{"action":"download","album_id":"1494553","format":"pdf"}""",
                ),
            )
        }
        assertFalse("取消后不得保留未完成残缺文件", cancelFile.exists())
    }

    @Test
    fun downloadRejectsNonExistentChapterIdOrOutOfBoundsIndexWithoutFallback() {
        val context = RuntimeEnvironment.getApplication()
        val fakeSource = FakeDataSource()
        var handlerCalled = 0
        val executor = MangaToolExecutor(
            context = context,
            runController = AgentRunController(),
            dataSourceProvider = { fakeSource },
            configProvider = { MangaConfig(enabled = true) },
            progressProvider = { null },
            downloadHandler = { _, _, _, _, _ ->
                handlerCalled++
                error("不存在的章节绝不能调用 downloadHandler")
            },
        )

        val missingIdRes = executor.execute(
            AgentModelClient.ToolCall(
                "d-nf-1",
                MangaToolCatalog.TOOL_NAME,
                """{"action":"download","album_id":"1494553","chapter_id":"9999999"}""",
            ),
        )
        val missingIdJson = JSONObject(missingIdRes.content)
        assertFalse(missingIdJson.getBoolean("ok"))
        assertEquals(MangaErrorCode.NOT_FOUND.name, missingIdJson.getString("code"))
        assertEquals(0, handlerCalled)

        val outOfBoundsRes = executor.execute(
            AgentModelClient.ToolCall(
                "d-nf-2",
                MangaToolCatalog.TOOL_NAME,
                """{"action":"download","album_id":"1494553","chapter_index":99}""",
            ),
        )
        val outOfBoundsJson = JSONObject(outOfBoundsRes.content)
        assertFalse(outOfBoundsJson.getBoolean("ok"))
        assertEquals(MangaErrorCode.NOT_FOUND.name, outOfBoundsJson.getString("code"))
        assertEquals(0, handlerCalled)
    }

    @Test
    fun searchAndBrowseSlice18ItemsEmitPagingMetaAndSeedBatchPager() = kotlinx.coroutines.runBlocking {
        val context = RuntimeEnvironment.getApplication()
        var searchNetworkCalls = 0
        lateinit var pagerRef: MangaBatchPager
        val pageSize = 36
        val totalItems = 80
        val pagedSource = object : MangaDataSource {
            override val batchPager: MangaBatchPager get() = pagerRef

            override suspend fun search(
                query: String,
                order: MangaSearchOrder,
                page: Int,
                scope: MangaSearchScope,
            ): MangaSearchPage {
                searchNetworkCalls += 1
                val start = (page - 1) * pageSize
                val count = (totalItems - start).coerceIn(0, pageSize)
                val items = (1..count).map { offset ->
                    val index = start + offset
                    MangaSearchItem(
                        albumId = (600000 + index).toString(),
                        title = "作品_$index https://evil.example/$index.jpg",
                        author = "作者_$index",
                        category = "同人",
                        addDate = "2026-12-01",
                    )
                }
                return MangaSearchPage(
                    query = query,
                    order = order.wireValue,
                    page = page,
                    total = totalItems,
                    items = items,
                    scope = scope.wireValue,
                )
            }

            override suspend fun browse(
                category: MangaBrowseCategory,
                timeRange: MangaTimeRange,
                order: MangaSearchOrder,
                page: Int,
            ): MangaSearchPage = search("", order, page, MangaSearchScope.ALL).copy(
                category = category.wireValue,
                timeRange = timeRange.wireValue,
                isBrowse = true,
            )

            override suspend fun fetchAlbum(albumId: String): MangaAlbumDetail = error("unused")
            override suspend fun fetchChapter(chapterId: String, albumIdHint: String): MangaChapterDetail = error("unused")
            override suspend fun testConnectivity(): MangaConnectivityResult = MangaConnectivityResult(ok = true)
        }
        pagerRef = MangaBatchPager(pagedSource)

        val executor = MangaToolExecutor(
            context = context,
            runController = AgentRunController(),
            dataSourceProvider = { pagedSource },
            configProvider = { MangaConfig(enabled = true) },
            progressProvider = { null },
        )

        val res = executor.execute(
            AgentModelClient.ToolCall("p1", MangaToolCatalog.TOOL_NAME, """{"action":"search","query":"arona"}"""),
        )
        assertEquals(1, searchNetworkCalls)
        assertTrue(res.images.isEmpty())
        assertTrue(res.content.toByteArray(StandardCharsets.UTF_8).size <= MangaToolExecutor.MAX_LLM_CONTENT_BYTES)
        assertFalse(res.content.contains("https://"))

        val payload = MangaActivityPayload.decode(res.command)!!
        assertEquals(MangaPagingMeta.DEFAULT_BATCH_SIZE, payload.items.size)
        assertEquals(18, payload.items.size)
        val paging = payload.paging!!
        assertNotNull(paging)
        assertEquals(18, paging.batchSize)
        assertEquals(1, paging.batchIndex)
        assertTrue(paging.hasMore)
        assertEquals(80, paging.total)

        // 第 2 页（条目 19–36）仍在已 seed 的第 1 个 API 页（36 项）内，必须命中缓存（0 额外网络请求）
        val batch2 = pagerRef.loadBatch(paging, targetBatchIndex = 2)
        assertTrue(batch2.fromCache)
        assertEquals(1, searchNetworkCalls)
        assertEquals(18, batch2.items.size)
        assertEquals("600019", batch2.items.first().albumId)
        assertEquals("600036", batch2.items.last().albumId)
        assertTrue(batch2.paging.hasMore)

        // 第 3 页（条目 37–54）跨到第 2 个 API 页，仅新增 1 次网络请求
        val batch3 = pagerRef.loadBatch(batch2.paging, targetBatchIndex = 3)
        assertFalse(batch3.fromCache)
        assertEquals(2, searchNetworkCalls)
        assertEquals(18, batch3.items.size)
        assertEquals("600037", batch3.items.first().albumId)
        assertEquals("600054", batch3.items.last().albumId)
    }
}
