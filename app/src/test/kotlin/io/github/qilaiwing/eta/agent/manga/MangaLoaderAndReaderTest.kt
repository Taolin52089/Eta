package io.github.qilaiwing.eta.agent.manga

import android.app.Application
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.ui.screens.manga.MangaPageUiState
import io.github.qilaiwing.eta.ui.screens.manga.MangaReaderActivity
import io.github.qilaiwing.eta.ui.screens.manga.MangaReaderViewModel
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class MangaLoaderAndReaderTest {

    private lateinit var tempDir: File

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("manga_loader_test").toFile()
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    private fun createValidPngBytes(color: Int = Color.BLUE): ByteArray {
        val bmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(color)
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        return out.toByteArray()
    }

    private fun sampleChapter(): MangaChapterDetail = MangaChapterDetail(
        chapterId = "1494553",
        albumId = "1494553",
        title = "测试章节",
        images = listOf("00001.png", "00002.png"),
        scrambleId = 220980,
        addTime = 1764600000L,
    )

    @Test
    fun pageLoaderPrefetchCancellationDoesNotKillSharedInFlightLoad() = runBlocking {
        val diskCache = MangaDiskCache(tempDir, maxBytesProvider = { 10L * 1024 * 1024 })
        val fetchStarted = CompletableDeferred<Unit>()
        val releaseFetch = CompletableDeferred<Unit>()
        val fetchCalls = AtomicInteger(0)
        val validPng = createValidPngBytes(Color.GREEN)

        val loader = MangaPageLoader(
            fetchPageBytes = { _, _ ->
                fetchCalls.incrementAndGet()
                fetchStarted.complete(Unit)
                releaseFetch.await()
                validPng
            },
            diskCache = diskCache,
        )
        val chapter = sampleChapter()

        // 模拟预取协程先发起请求
        val prefetchJob = async { loader.loadPage(chapter, pageIndex = 0) }
        fetchStarted.await()

        // 可见页复用同一个 inFlight Deferred
        val visibleJob = async { loader.loadPage(chapter, pageIndex = 0) }

        // 取消预取协程，不应打死正在进行的共享加载
        prefetchJob.cancel()
        releaseFetch.complete(Unit)

        val bmp = visibleJob.await()
        assertEquals(16, bmp.width)
        assertEquals(16, bmp.height)
        assertEquals(1, fetchCalls.get())
    }

    @Test
    fun coverLoaderCallerCancellationDoesNotKillSharedInFlightLoad() = runBlocking {
        val diskCache = MangaDiskCache(tempDir, maxBytesProvider = { 10L * 1024 * 1024 })
        val fetchStarted = CompletableDeferred<Unit>()
        val releaseFetch = CompletableDeferred<Unit>()
        val fetchCalls = AtomicInteger(0)
        val validPng = createValidPngBytes(Color.RED)

        val loader = MangaCoverLoader(
            fetchCoverBytes = { _ ->
                fetchCalls.incrementAndGet()
                fetchStarted.complete(Unit)
                releaseFetch.await()
                validPng
            },
            diskCache = diskCache,
        )

        val firstCaller = async { loader.loadCover("1494553") }
        fetchStarted.await()
        val secondCaller = async { loader.loadCover("1494553") }

        firstCaller.cancel()
        releaseFetch.complete(Unit)

        val cover = secondCaller.await()
        assertNotNull(cover)
        assertEquals(1, fetchCalls.get())
    }

    @Test
    fun pageLoaderDoesNotWriteCorruptBytesAndEvictsBadOldDiskCache() = runBlocking {
        val diskCache = MangaDiskCache(tempDir, maxBytesProvider = { 10L * 1024 * 1024 })
        val chapter = sampleChapter()
        val versionTag = "s${chapter.scrambleId}_t${chapter.addTime}"

        // 1. 网络返回坏字节（解码失败），绝不写入磁盘缓存
        val badLoader = MangaPageLoader(
            fetchPageBytes = { _, _ -> "not-an-image".toByteArray() },
            diskCache = diskCache,
        )
        assertThrows(MangaException::class.java) {
            runBlocking { badLoader.loadPage(chapter, pageIndex = 0) }
        }
        assertNull(diskCache.getPage(chapter.chapterId, 0, "00001.png", versionTag))

        // 2. 预埋坏旧缓存 -> loadPage 解码旧缓存失败后应自动删除并回退网络重拉成功
        diskCache.putPage(chapter.chapterId, 0, "00001.png", versionTag, "corrupt-cache".toByteArray())
        assertNotNull(diskCache.getPage(chapter.chapterId, 0, "00001.png", versionTag))

        val validPng = createValidPngBytes(Color.CYAN)
        val fetchCalls = AtomicInteger(0)
        val recoveryLoader = MangaPageLoader(
            fetchPageBytes = { _, _ ->
                fetchCalls.incrementAndGet()
                validPng
            },
            diskCache = diskCache,
        )
        val recovered = recoveryLoader.loadPage(chapter, pageIndex = 0)
        assertEquals(16, recovered.width)
        assertEquals(1, fetchCalls.get())
        // 磁盘缓存已替换为合法字节
        val cachedAfter = diskCache.getPage(chapter.chapterId, 0, "00001.png", versionTag)
        assertNotNull(cachedAfter)
        assertEquals(validPng.size, cachedAfter!!.size)
    }

    @Test
    fun coverLoaderDoesNotWriteCorruptBytesAndEvictsBadOldDiskCache() = runBlocking {
        val diskCache = MangaDiskCache(tempDir, maxBytesProvider = { 10L * 1024 * 1024 })

        // 1. 网络返回坏封面 -> 返回 null 且不写盘
        val badLoader = MangaCoverLoader(
            fetchCoverBytes = { "<html>oops</html>".toByteArray() },
            diskCache = diskCache,
        )
        assertNull(badLoader.loadCover("1494553"))
        assertNull(diskCache.getCover("1494553"))

        // 2. 预埋坏旧封面 -> 自动清理并回退网络重拉成功
        diskCache.putCover("1494553", "corrupt".toByteArray())
        val validPng = createValidPngBytes(Color.YELLOW)
        val recoveryLoader = MangaCoverLoader(
            fetchCoverBytes = { validPng },
            diskCache = diskCache,
        )
        val bmp = recoveryLoader.loadCover("1494553")
        assertNotNull(bmp)
        assertEquals(Bitmap.Config.ARGB_8888, bmp!!.config)
        assertEquals(validPng.size, diskCache.getCover("1494553")?.size)
    }

    @Test
    fun readerViewModelPrunePageStateMapEvictsPagesOutsideWindow() {
        assertEquals(2, MangaReaderViewModel.PAGE_WINDOW_RADIUS)
        val dummyBmp = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        val states = (0 until 40).associateWith<Int, MangaPageUiState> {
            MangaPageUiState.Ready(dummyBmp)
        }

        val pruned = MangaReaderViewModel.prunePageStateMap(
            states = states,
            center = 20,
            radius = MangaReaderViewModel.PAGE_WINDOW_RADIUS,
        )
        assertEquals(5, pruned.size) // 18..22
        for (i in 0 until 40) {
            if (i in 18..22) {
                assertTrue("Expected page $i retained", pruned.containsKey(i))
            } else {
                assertTrue("Expected page $i evicted", !pruned.containsKey(i))
            }
        }
    }

    @Test
    fun readerViewModelPageJobsPruneAndIdentityRemovalAvoidDeletingReplacementJob() {
        val jobs = HashMap<Int, kotlinx.coroutines.Job>()
        val kept = kotlinx.coroutines.Job()
        val stale = kotlinx.coroutines.Job()
        jobs[20] = kept
        jobs[10] = stale

        val removed = MangaReaderViewModel.prunePageJobs(jobs, center = 20)
        assertEquals(listOf(stale), removed)
        assertEquals(mapOf(20 to kept), jobs)

        val replacement = kotlinx.coroutines.Job()
        jobs[20] = replacement
        // 旧任务完成时不能误删同页新任务
        MangaReaderViewModel.removePageJobIfCurrent(jobs, 20, kept)
        assertEquals(replacement, jobs[20])
        MangaReaderViewModel.removePageJobIfCurrent(jobs, 20, replacement)
        assertNull(jobs[20])
    }

    @Test
    fun readerViewModelWorkInfoForceRefreshReplacesSameCountChaptersAndKeepsCurrentChapter() {
        val oldChapters = listOf(
            MangaChapterBrief("101", "第1话", 1),
            MangaChapterBrief("102", "第2话", 2),
        )
        val refreshed = listOf(
            MangaChapterBrief("201", "新第1话", 1),
            MangaChapterBrief("102", "第2话 更新", 2),
        )

        // 非强制刷新且数量未增长：保留当前列表
        val (kept, keptIndex) = MangaReaderViewModel.mergeWorkInfoChapters(
            currentChapters = oldChapters,
            currentChapterIndex = 1,
            currentChapterId = "102",
            detailChapters = refreshed,
            forceRefresh = false,
        )
        assertEquals(oldChapters, kept)
        assertEquals(1, keptIndex)

        // 强制刷新：即使章节数量相同也用新数据替换，并按当前章节 ID 重新定位
        val (merged, mergedIndex) = MangaReaderViewModel.mergeWorkInfoChapters(
            currentChapters = oldChapters,
            currentChapterIndex = 1,
            currentChapterId = "102",
            detailChapters = refreshed,
            forceRefresh = true,
        )
        assertEquals(refreshed, merged)
        assertEquals(1, mergedIndex)
    }

    @Test
    fun backupRulesExcludeMangaAndPixivSecretPreferencesFromBackupAndTransfer() {
        val resRoot = listOf(File("src/main/res"), File("app/src/main/res"))
            .firstOrNull { File(it, "xml/data_extraction_rules.xml").isFile }
        assertNotNull(resRoot)
        val rulesFile = File(resRoot!!, "xml/data_extraction_rules.xml")
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(rulesFile)
        for (sectionName in listOf("cloud-backup", "device-transfer")) {
            val sections = doc.getElementsByTagName(sectionName)
            assertTrue("Expected $sectionName section", sections.length > 0)
            val section = sections.item(0) as org.w3c.dom.Element
            val excludes = section.getElementsByTagName("exclude")
            val paths = (0 until excludes.length).map { idx ->
                (excludes.item(idx) as org.w3c.dom.Element).getAttribute("path")
            }.toSet()
            assertTrue("$sectionName must exclude eta_manga_secrets.xml", "eta_manga_secrets.xml" in paths)
            assertTrue("$sectionName must exclude eta_pixiv_secrets.xml", "eta_pixiv_secrets.xml" in paths)
            assertTrue("$sectionName must keep eta_speech_secrets.xml", "eta_speech_secrets.xml" in paths)
        }
    }

    @Test
    fun readerViewModelWorkInfoSheetReusesPreloadedDetailAndIsMutuallyExclusiveWithChapterDrawer() {
        val app = RuntimeEnvironment.getApplication()
        val detail = MangaAlbumDetail(
            albumId = "1494668",
            title = "测试海报作品",
            authors = listOf("画师甲"),
            tags = listOf("同人", "纯爱", "汉化"),
            description = "这是一段用于测试阅读器作品信息抽屉的简介。",
            totalViews = "12.3K",
            likes = "980",
            totalPhotos = 24,
            chapters = listOf(
                MangaChapterBrief(chapterId = "1494668", title = "第1话", sort = 1),
            ),
        )
        val intent = MangaReaderActivity.createIntent(
            context = app,
            albumId = detail.albumId,
            albumTitle = detail.title,
            chapterId = "1494668",
            chapterSort = 1,
            pageIndex = 0,
            chapters = detail.chapters,
            albumDetail = detail,
        )
        assertTrue(intent.hasExtra("io.github.qilaiwing.eta.extra.MANGA_ALBUM_DETAIL_JSON"))

        val vm = MangaReaderViewModel(app)
        vm.initialize(
            albumId = detail.albumId,
            albumTitle = detail.title,
            initialChapterId = "1494668",
            initialChapterSort = 1,
            initialPageIndex = 0,
            initialChapters = detail.chapters,
            initialAlbumDetail = detail,
        )

        assertEquals(detail, vm.uiState.value.albumDetail)
        vm.setChapterDrawerVisible(true)
        assertTrue(vm.uiState.value.chapterDrawerVisible)
        assertFalse(vm.uiState.value.workInfoSheetVisible)

        // 打开作品信息抽屉时自动关闭章节抽屉，且直接复用已缓存的 albumDetail（不触发网络加载）
        vm.setWorkInfoSheetVisible(true)
        assertTrue(vm.uiState.value.workInfoSheetVisible)
        assertFalse(vm.uiState.value.chapterDrawerVisible)
        assertFalse(vm.uiState.value.isLoadingWorkInfo)
        assertEquals("测试海报作品", vm.uiState.value.albumDetail?.title)

        // 切回章节抽屉时自动关闭作品信息抽屉
        vm.setChapterDrawerVisible(true)
        assertTrue(vm.uiState.value.chapterDrawerVisible)
        assertFalse(vm.uiState.value.workInfoSheetVisible)
    }

    @Test
    fun mangaStringsXmlAllThreeLocalesHaveExactKeyAndFormatSpecifierParity() {
        val app = RuntimeEnvironment.getApplication()
        fun localized(tag: String, resId: Int, vararg args: Any): String {
            val cfg = Configuration(app.resources.configuration).apply {
                setLocale(Locale.forLanguageTag(tag))
            }
            val localizedRes = app.createConfigurationContext(cfg).resources
            return if (args.isEmpty()) localizedRes.getString(resId) else localizedRes.getString(resId, *args)
        }

        // 验证三套语言的新增 UI 文案解析
        assertEquals("Work Info", localized("en-US", R.string.manga_card_work_info))
        assertEquals("作品信息", localized("zh-CN", R.string.manga_card_work_info))
        assertEquals("作品資訊", localized("zh-TW", R.string.manga_card_work_info))

        assertEquals("Info", localized("en-US", R.string.manga_reader_work_info))
        assertEquals("作品信息", localized("zh-CN", R.string.manga_reader_work_info))
        assertEquals("作品資訊", localized("zh-TW", R.string.manga_reader_work_info))

        assertEquals("Resume Ch.2 P.5", localized("en-US", R.string.manga_card_continue_reading_compact, 2, 5))
        assertEquals("续读 第 2 话 第 5 页", localized("zh-CN", R.string.manga_card_continue_reading_compact, 2, 5))
        assertEquals("續讀 第 2 話 第 5 頁", localized("zh-TW", R.string.manga_card_continue_reading_compact, 2, 5))

        // 验证磁盘上三套 strings_manga.xml 的键集合与占位符完全一致
        val resRoot = listOf(
            File("src/main/res"),
            File("app/src/main/res"),
        ).firstOrNull { File(it, "values/strings_manga.xml").isFile }
        assertNotNull("Expected res root containing values/strings_manga.xml", resRoot)

        val fmtRegex = Regex("%\\d+\\$[sd]|%[sd]")
        fun parseStrings(file: File): Map<String, List<String>> {
            val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
            val nodes = doc.getElementsByTagName("string")
            val result = LinkedHashMap<String, List<String>>()
            for (i in 0 until nodes.length) {
                val el = nodes.item(i) as org.w3c.dom.Element
                val name = el.getAttribute("name")
                val text = el.textContent.orEmpty()
                result[name] = fmtRegex.findAll(text).map { it.value }.sorted().toList()
            }
            return result
        }

        val enMap = parseStrings(File(resRoot, "values/strings_manga.xml"))
        val hansMap = parseStrings(File(resRoot, "values-b+zh+Hans/strings_manga.xml"))
        val hantMap = parseStrings(File(resRoot, "values-b+zh+Hant/strings_manga.xml"))

        assertEquals("zh-Hans keys must match default values", enMap.keys, hansMap.keys)
        assertEquals("zh-Hant keys must match default values", enMap.keys, hantMap.keys)
        enMap.forEach { (key, expectedPlaceholders) ->
            assertEquals("Format specifiers mismatch in zh-Hans for $key", expectedPlaceholders, hansMap[key])
            assertEquals("Format specifiers mismatch in zh-Hant for $key", expectedPlaceholders, hantMap[key])
        }
    }
}
