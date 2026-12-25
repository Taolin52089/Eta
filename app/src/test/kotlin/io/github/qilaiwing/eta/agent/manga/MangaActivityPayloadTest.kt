package io.github.qilaiwing.eta.agent.manga

import java.nio.charset.StandardCharsets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MangaActivityPayloadTest {

    @Test
    fun encodeAndDecodeRoundTripPreservesFields() {
        val original = MangaActivityPayload(
            action = MangaActivityPayload.ACTION_READ,
            album = MangaAlbumDetail(
                albumId = "1494553",
                title = "测试标题",
                authors = listOf("画师甲"),
                tags = listOf("全彩", "中文"),
                description = "一段简短简介",
                totalViews = "999",
                likes = "88",
                totalPhotos = 30,
                chapters = listOf(
                    MangaChapterBrief("1494553", "第1话", 1),
                    MangaChapterBrief("1494554", "第2话", 2),
                ),
            ),
            targetChapterId = "1494554",
            targetChapterIndex = 2,
            targetPageIndex = 7,
        )
        val encoded = original.encode()
        assertTrue(encoded.toByteArray(StandardCharsets.UTF_8).size <= MangaActivityPayload.MAX_COMMAND_BYTES)

        val decoded = MangaActivityPayload.decode(encoded)
        assertNotNull(decoded)
        assertEquals("1494554", decoded!!.targetChapterId)
        assertEquals(2, decoded.targetChapterIndex)
        assertEquals(7, decoded.targetPageIndex)
        assertEquals(2, decoded.album?.chapters?.size)
    }

    @Test
    fun enforceBudgetCapsOversizedAlbumPayloadTo12KbAndPreservesTargetChapter() {
        val hugeChapters = (1..250).map { i ->
            MangaChapterBrief(
                chapterId = (300000 + i).toString(),
                title = "第${i}话 超长章节副标题内容用于压力测试预算裁剪逻辑",
                sort = i,
            )
        }
        val hugeAlbum = MangaAlbumDetail(
            albumId = "300001",
            title = "超长标题".repeat(40),
            authors = List(10) { "作者$it" },
            tags = List(60) { "标签名超长测试$it" },
            description = "非常长的漫画简介内容".repeat(400),
            totalPhotos = 5000,
            chapters = hugeChapters,
        )
        val oversized = MangaActivityPayload(
            action = MangaActivityPayload.ACTION_READ,
            album = hugeAlbum,
            targetChapterId = "300180",
            targetChapterIndex = 180,
            targetPageIndex = 15,
        )
        assertTrue(oversized.encodedByteSize() > MangaActivityPayload.MAX_COMMAND_BYTES)

        val encoded = oversized.encode()
        val byteLen = encoded.toByteArray(StandardCharsets.UTF_8).size
        assertTrue("Expected <= 12KB, got $byteLen", byteLen <= MangaActivityPayload.MAX_COMMAND_BYTES)

        val decoded = MangaActivityPayload.decode(encoded)!!
        assertEquals("300180", decoded.targetChapterId)
        assertEquals(180, decoded.targetChapterIndex)
        assertEquals(15, decoded.targetPageIndex)
        assertTrue(decoded.album!!.chapters.any { it.chapterId == "300180" })
    }

    @Test
    fun enforceBudgetCapsOversizedSearchListTo12Kb() {
        val hugeItems = (1..120).map { i ->
            MangaSearchItem(
                albumId = (500000 + i).toString(),
                title = "搜索结果条目$i " + "这是一段非常非常长的标题用于撑大体积".repeat(5),
                author = "画师名称$i",
                category = "同人 · 汉化",
                addDate = "2026-12-01",
            )
        }
        val oversized = MangaActivityPayload(
            action = MangaActivityPayload.ACTION_SEARCH,
            query = "测试",
            total = 120,
            items = hugeItems,
        )
        assertTrue(oversized.encodedByteSize() > MangaActivityPayload.MAX_COMMAND_BYTES)

        val encoded = oversized.encode()
        assertTrue(encoded.toByteArray(StandardCharsets.UTF_8).size <= MangaActivityPayload.MAX_COMMAND_BYTES)
        val decoded = MangaActivityPayload.decode(encoded)!!
        assertTrue(decoded.items.isNotEmpty())
    }

    @Test
    fun enforceBudgetCapsExtremeOversizedActionAndScalarFuzzTo12Kb() {
        val fuzzPayload = MangaActivityPayload(
            action = "a".repeat(50_000),
            query = "q".repeat(25_000),
            order = "o".repeat(10_000),
            chapterCount = 250,
            targetChapterId = "9".repeat(20_000),
            targetChapterIndex = 123,
            targetPageIndex = 4,
            errorCode = "E".repeat(10_000),
            errorMessage = "坏错误".repeat(10_000),
            album = MangaAlbumDetail(
                albumId = "1".repeat(20_000),
                title = "标".repeat(20_000),
                authors = List(100) { "作者".repeat(200) },
                tags = List(100) { "标签".repeat(200) },
                works = List(50) { "作品".repeat(200) },
                actors = List(50) { "角色".repeat(200) },
                description = "简介".repeat(20_000),
                totalViews = "9".repeat(10_000),
                likes = "8".repeat(10_000),
                chapters = List(50) { i ->
                    MangaChapterBrief("7".repeat(500) + i, "话".repeat(500), i + 1)
                },
            ),
        )
        assertTrue(fuzzPayload.encodedByteSize() > MangaActivityPayload.MAX_COMMAND_BYTES)

        val encoded = fuzzPayload.encode()
        val byteLen = encoded.toByteArray(StandardCharsets.UTF_8).size
        assertTrue("Expected <= 12KB under fuzz input, got $byteLen", byteLen <= MangaActivityPayload.MAX_COMMAND_BYTES)

        val decoded = MangaActivityPayload.decode(encoded)
        assertNotNull(decoded)
        assertEquals(250, decoded!!.effectiveChapterCount)
        assertTrue(decoded.action.length <= 32)
    }

    @Test
    fun browseAndDownloadPayloadsRoundTripAndRespect12KbBudget() {
        val browsePayload = MangaActivityPayload(
            action = MangaActivityPayload.ACTION_BROWSE,
            category = MangaBrowseCategory.DOUJIN.wireValue,
            timeRange = MangaTimeRange.WEEK.wireValue,
            order = MangaSearchOrder.POPULAR.wireValue,
            page = 1,
            total = 290,
            items = listOf(MangaSearchItem("287234", "周榜标题", "画师", "同人", "2026-12-01")),
        )
        val browseDecoded = MangaActivityPayload.decode(browsePayload.encode())
        assertNotNull(browseDecoded)
        assertEquals(MangaActivityPayload.ACTION_BROWSE, browseDecoded!!.action)
        assertEquals("doujin", browseDecoded.category)
        assertEquals("week", browseDecoded.timeRange)

        val downloadPayload = MangaActivityPayload(
            action = MangaActivityPayload.ACTION_DOWNLOAD,
            chapterCount = 2,
            download = MangaDownloadSummary(
                albumId = "1494553",
                albumTitle = "标".repeat(5000),
                format = MangaExportFormat.PDF.wireValue,
                downloadScope = MangaDownloadSummary.SCOPE_ALBUM,
                chapterTitle = "",
                chapterCount = 2,
                pageCount = 48,
                fileName = "f".repeat(1000) + ".pdf",
                relativePath = "Download/Eta/JMComic/" + "p".repeat(1000) + ".pdf",
                fileSizeBytes = 9_437_184L,
                contentUri = "content://media/external/downloads/12345",
            ),
        )
        val encoded = downloadPayload.encode()
        assertTrue(encoded.toByteArray(StandardCharsets.UTF_8).size <= MangaActivityPayload.MAX_COMMAND_BYTES)
        val decoded = MangaActivityPayload.decode(encoded)
        assertNotNull(decoded)
        val dl = decoded!!.download!!
        assertEquals(MangaActivityPayload.ACTION_DOWNLOAD, decoded.action)
        assertEquals("1494553", dl.albumId)
        assertEquals(48, dl.pageCount)
        assertEquals("content://media/external/downloads/12345", dl.contentUri)
    }

    @Test
    fun legacyPayloadJsonDecodesWithBackwardCompatibleDefaults() {
        val legacyJson = """{"version":1,"action":"search","query":"旧版","page":1,"total":3,"items":[{"albumId":"123","title":"旧条目"}]}"""
        val decoded = MangaActivityPayload.decode(legacyJson)
        assertNotNull(decoded)
        assertEquals("search", decoded!!.action)
        assertEquals("旧版", decoded.query)
        assertEquals(false, decoded.loginRequired)
        assertEquals(false, decoded.confirmRequired)
        assertTrue(decoded.folders.isEmpty())
        assertEquals(null, decoded.favoriteAction)
        assertEquals(null, decoded.checkin)
        assertEquals(null, decoded.paging)
    }

    @Test
    fun pagingMetaRoundTripsAndStaysWithin12KbBudget() {
        val items = (1..18).map { i ->
            MangaSearchItem(
                albumId = (700000 + i).toString(),
                title = "分批测试条目_$i",
                author = "作者_$i",
                category = "同人",
                addDate = "2026-12-01",
            )
        }
        val payload = MangaActivityPayload(
            action = MangaActivityPayload.ACTION_SEARCH,
            query = "蓝档",
            page = 1,
            total = 80,
            items = items,
            paging = MangaPagingMeta(
                action = MangaActivityPayload.ACTION_SEARCH,
                query = "蓝档",
                baseApiPage = 1,
                apiPage = 1,
                pageOffset = 0,
                batchIndex = 1,
                batchSize = MangaPagingMeta.DEFAULT_BATCH_SIZE,
                hasMore = true,
                total = 80,
            ),
        ).enforceBudget()
        val encoded = payload.encode()
        assertTrue(encoded.toByteArray(StandardCharsets.UTF_8).size <= MangaActivityPayload.MAX_COMMAND_BYTES)
        val decoded = MangaActivityPayload.decode(encoded)!!
        val paging = decoded.paging!!
        assertEquals(18, decoded.items.size)
        assertNotNull(paging)
        assertEquals(1, paging.batchIndex)
        assertEquals(18, paging.batchSize)
        assertTrue(paging.hasMore)
        assertEquals(80, paging.total)
    }

    @Test
    fun pagingMetaWith18LongItemsKeepsAllCardsWithin12KbBudget() {
        val items = (1..18).map { i ->
            MangaSearchItem(
                albumId = (710000 + i).toString(),
                title = "很长的漫画标题用于验证十八张牌面预算_$i" + "长".repeat(40),
                author = "画师名称_$i" + "作".repeat(10),
                category = "同人 · 汉化 · 分类_$i",
                addDate = "2026-12-01",
            )
        }
        val payload = MangaActivityPayload(
            action = MangaActivityPayload.ACTION_SEARCH,
            query = "测试",
            page = 1,
            total = 54,
            items = items,
            paging = MangaPagingMeta(
                action = MangaActivityPayload.ACTION_SEARCH,
                query = "测试",
                baseApiPage = 1,
                apiPage = 1,
                pageOffset = 0,
                batchIndex = 1,
                batchSize = MangaPagingMeta.DEFAULT_BATCH_SIZE,
                hasMore = true,
                total = 54,
            ),
        ).enforceBudget()
        assertEquals(18, payload.items.size)
        assertTrue(payload.items.all { it.title.isNotBlank() })
        assertTrue(payload.encodedByteSize() <= MangaActivityPayload.MAX_COMMAND_BYTES)
    }

    @Test
    fun favoritesAndConfirmPayloadsRoundTripAndEnforce12KbBudget() {
        val oversizedFavorites = MangaActivityPayload(
            action = MangaActivityPayload.ACTION_FAVORITES,
            selectedFolderId = "99",
            selectedFolderName = "核心收藏",
            folders = (1..120).map { i ->
                MangaFolderBrief(folderId = i.toString(), name = "文件夹名称_$i" + "夹".repeat(25), count = i)
            },
            items = (1..40).map { i ->
                MangaSearchItem(
                    albumId = (100000 + i).toString(),
                    title = "收藏标题_$i" + "漫".repeat(80),
                    author = "画师_$i",
                    category = "同人",
                    addDate = "2026-12-01",
                )
            },
            total = 200,
            page = 1,
        )
        val encoded = oversizedFavorites.encode()
        val byteLen = encoded.toByteArray(StandardCharsets.UTF_8).size
        assertTrue("Expected <= 12KB, got $byteLen", byteLen <= MangaActivityPayload.MAX_COMMAND_BYTES)
        val decoded = MangaActivityPayload.decode(encoded)
        assertNotNull(decoded)
        assertEquals("99", decoded!!.selectedFolderId)
        assertTrue(decoded.folders.any { it.folderId == "99" })

        val confirm = MangaActivityPayload(
            action = MangaActivityPayload.ACTION_FAVORITE,
            confirmRequired = true,
            favoriteAction = MangaFavoriteActionPayload(
                albumId = "1494553",
                action = "remove",
                confirmed = false,
                message = "确认取消收藏 JM1494553？",
            ),
        )
        val confirmDecoded = MangaActivityPayload.decode(confirm.encode())
        assertNotNull(confirmDecoded)
        assertTrue(confirmDecoded!!.confirmRequired)
        assertEquals("1494553", confirmDecoded.favoriteAction?.albumId)
        assertEquals("remove", confirmDecoded.favoriteAction?.action)
    }
}
