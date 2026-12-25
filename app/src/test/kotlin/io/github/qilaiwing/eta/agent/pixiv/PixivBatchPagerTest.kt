package io.github.qilaiwing.eta.agent.pixiv

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PixivBatchPagerTest {

    private class PagingFakePixivDataSource(
        private val perPage: Int = 20,
        private val totalPages: Int = 3,
        private val includeR18OnEvenIds: Boolean = false,
        private val includeAiOnPage1Only: Boolean = false,
        private val cancelOnPage: Int? = null,
    ) : PixivDataSource {
        override val accountFlow: StateFlow<PixivAccount?> = MutableStateFlow(
            PixivAccount(userId = "100", name = "Sensei", account = "sensei"),
        )
        override val confirmActionStore: PixivConfirmActionStore = PixivConfirmActionStore()
        val searchCalls = AtomicInteger(0)
        val rankingCalls = AtomicInteger(0)
        val bookmarkCalls = AtomicInteger(0)
        val observedBookmarkCursors = mutableListOf<String?>()

        private fun makeIllusts(page: Int): List<PixivIllust> {
            if (page > totalPages) return emptyList()
            val start = (page - 1) * perPage + 1
            val end = page * perPage
            return (start..end).map { idx ->
                val isR18 = includeR18OnEvenIds && idx % 2 == 0
                val isAi = includeAiOnPage1Only && page == 1
                PixivIllust(
                    id = (50000 + idx).toString(),
                    title = "Illust_$idx",
                    userId = "10",
                    userName = "Artist",
                    xRestrict = if (isR18) 1 else 0,
                    isAiGenerated = isAi,
                    tags = if (isAi) listOf("AI") else listOf("Original"),
                    pages = listOf(
                        PixivImagePage(
                            squareMediumUrl = "https://i.pximg.net/c/360/${50000 + idx}_p0.jpg",
                            largeUrl = "https://i.pximg.net/img-master/${50000 + idx}_p0.jpg",
                        ),
                    ),
                )
            }
        }

        override fun currentAccount(): PixivAccount? = accountFlow.value
        override fun getCachedIllust(illustId: String): PixivIllust? = null
        override fun cacheIllusts(illusts: Collection<PixivIllust>) {}

        override suspend fun searchIllust(
            word: String,
            target: PixivSearchTarget,
            sort: PixivSearchSort,
            duration: String?,
            minBookmarks: Int?,
            hideAi: Boolean,
            page: Int,
        ): PixivIllustListResult {
            if (cancelOnPage == page) throw CancellationException("cancelled")
            searchCalls.incrementAndGet()
            val items = makeIllusts(page)
            val nextUrl = if (page < totalPages) "https://app-api.pixiv.net/v1/search/illust?offset=${page * perPage}" else null
            return PixivIllustListResult(
                items = items,
                page = page,
                total = items.size,
                nextUrl = nextUrl,
            )
        }

        override suspend fun fetchRanking(
            mode: PixivRankingMode,
            date: String?,
            page: Int,
        ): PixivIllustListResult {
            rankingCalls.incrementAndGet()
            val items = makeIllusts(page)
            val nextUrl = if (page < totalPages) "https://app-api.pixiv.net/v1/illust/ranking?offset=${page * perPage}" else null
            return PixivIllustListResult(items = items, page = page, total = items.size, nextUrl = nextUrl)
        }

        override suspend fun fetchIllustDetail(illustId: String): PixivIllust = error("unused")
        override suspend fun fetchArtist(userId: String, page: Int): PixivArtistResult = error("unused")
        override suspend fun fetchRelated(illustId: String, page: Int): PixivIllustListResult = error("unused")

        override suspend fun fetchBookmarks(
            restrict: PixivBookmarkRestrict,
            tag: String?,
            maxBookmarkId: String?,
            page: Int,
        ): PixivIllustListResult {
            bookmarkCalls.incrementAndGet()
            observedBookmarkCursors.add(maxBookmarkId)
            val items = makeIllusts(page)
            val nextUrl = if (page < totalPages) {
                "https://app-api.pixiv.net/v1/user/bookmarks/illust?max_bookmark_id=9900$page"
            } else {
                null
            }
            return PixivIllustListResult(items = items, page = page, total = items.size, nextUrl = nextUrl)
        }

        override suspend fun addBookmark(illustId: String, restrict: PixivBookmarkRestrict, tags: List<String>) {}
        override suspend fun deleteBookmark(illustId: String) {}
        override suspend fun followUser(userId: String, restrict: PixivBookmarkRestrict) {}
        override suspend fun unfollowUser(userId: String) {}
        override suspend fun downloadIllust(
            illust: PixivIllust,
            pageIndices: List<Int>?,
            quality: PixivImageQuality?,
            checkCancelled: () -> Unit,
            onProgress: (PixivDownloadProgress) -> Unit,
        ): PixivDownloadResult = error("unused")
        override suspend fun testConnection(): PixivConnectivityResult = PixivConnectivityResult(ok = true, latencyMs = 10L)
    }

    @Test
    fun batchSwitchAggregatesAcrossApiPagesAndBookmarksPassMaxBookmarkIdCursor() = runBlocking {
        // 真实 Pixiv API 每页 30 项；每页 18 项时第 2 页跨越 2 个 API 页，第 4/5 页切分第 2/3 个 API 页。
        val fake = PagingFakePixivDataSource(perPage = 30, totalPages = 3)
        val pager = PixivBatchPager(dataSource = fake, hideR18Provider = { true })

        val page1 = fake.fetchBookmarks(restrict = PixivBookmarkRestrict.PRIVATE, maxBookmarkId = null, page = 1)
        assertEquals(1, fake.bookmarkCalls.get())
        val meta = PixivPagingMeta(
            action = PixivActivityPayload.ACTION_BOOKMARKS,
            restrict = "private",
            baseApiPage = 1,
            apiPage = 1,
            batchIndex = 1,
            batchSize = PixivPagingMeta.DEFAULT_BATCH_SIZE,
            hasMore = true,
            hasNextApiPage = true,
            nextBookmarkCursor = "99001",
        )
        pager.seedPage(meta = meta, apiPage = 1, rawItems = page1.items, nextUrl = page1.nextUrl)

        // 第 2 页（条目 19–36）：第 1 个 API 页尾部 12 项 + 第 2 个 API 页前 6 项，携带 cursor=99001 拉取第 2 页
        val batch2 = pager.loadBatch(meta, targetBatchIndex = 2)
        assertFalse(batch2.fromCache)
        assertEquals(2, fake.bookmarkCalls.get())
        assertEquals(listOf(null, "99001"), fake.observedBookmarkCursors)
        assertEquals(18, batch2.items.size)
        assertEquals("50019", batch2.items.first().id)
        assertEquals("50036", batch2.items.last().id)
        assertTrue(batch2.paging.hasMore)
        assertEquals("99002", batch2.paging.nextBookmarkCursor)

        // 第 3 页（条目 37–54）完全落在已缓存的第 2 个 API 页内：0 网络
        val batch3 = pager.loadBatch(batch2.paging, targetBatchIndex = 3)
        assertTrue(batch3.fromCache)
        assertEquals(2, fake.bookmarkCalls.get())
        assertEquals(18, batch3.items.size)
        assertEquals("50037", batch3.items.first().id)
        assertEquals("50054", batch3.items.last().id)

        // 第 4 页（条目 55–72）：第 2 个 API 页尾部 6 项 + 第 3 个 API 页前 12 项，携带 cursor=99002
        val batch4 = pager.loadBatch(batch3.paging, targetBatchIndex = 4)
        assertFalse(batch4.fromCache)
        assertEquals(3, fake.bookmarkCalls.get())
        assertEquals(listOf(null, "99001", "99002"), fake.observedBookmarkCursors)
        assertEquals(18, batch4.items.size)
        assertEquals("50055", batch4.items.first().id)
        assertEquals("50072", batch4.items.last().id)
        assertTrue(batch4.paging.hasMore)

        // 第 5 页（条目 73–90）收尾：命中缓存，18 项，hasMore=false
        val batch5 = pager.loadBatch(batch4.paging, targetBatchIndex = 5)
        assertTrue(batch5.fromCache)
        assertEquals(3, fake.bookmarkCalls.get())
        assertEquals(18, batch5.items.size)
        assertEquals("50073", batch5.items.first().id)
        assertEquals("50090", batch5.items.last().id)
        assertFalse(batch5.paging.hasMore)
    }

    @Test
    fun enforcesHideR18AndHideAiDoubleFilteringAndSkipsFullyFilteredPage() = runBlocking {
        val fake = PagingFakePixivDataSource(
            perPage = 12,
            totalPages = 3,
            includeR18OnEvenIds = true,
            includeAiOnPage1Only = true,
        )
        var hideR18 = true
        val pager = PixivBatchPager(dataSource = fake, hideR18Provider = { hideR18 })
        val meta = PixivPagingMeta(
            action = PixivActivityPayload.ACTION_SEARCH,
            query = "arona",
            hideAi = true,
            baseApiPage = 1,
            batchSize = PixivPagingMeta.DEFAULT_BATCH_SIZE,
        )

        // 第 1 个 API 页全部是 AI 作品且被过滤，pager 应自动跨页收集后续页面中的非 R-18 非 AI 作品；
        // 3 个 API 页共 36 项，过滤后剩余 12 项（不足 18 项即到底）。
        val batch1 = pager.loadBatch(meta, targetBatchIndex = 1)
        assertEquals(3, fake.searchCalls.get())
        assertEquals(12, batch1.items.size)
        assertTrue(batch1.items.none { it.isR18 })
        assertTrue(batch1.items.all { (it.id.toInt() % 2) == 1 })
        assertTrue(batch1.hiddenR18Count > 0)
        assertFalse(batch1.paging.hasMore)

        // R-18 榜单在 hideR18=true 时必须被拒绝
        val r18RankingMeta = PixivPagingMeta(
            action = PixivActivityPayload.ACTION_RANKING,
            mode = PixivRankingMode.DAY_R18.wireValue,
        )
        var threw = false
        try {
            pager.loadBatch(r18RankingMeta, targetBatchIndex = 1)
        } catch (e: PixivException) {
            threw = e.code == PixivErrorCode.INVALID_ARGUMENT
        }
        assertTrue(threw)
    }

    @Test
    fun lruEvictsOldestCachedApiPages() = runBlocking {
        // 每个 API 页 30 项、每页 18 项：每个查询只缓存 1 个 API 页，便于验证 LRU 上限 2。
        val fake = PagingFakePixivDataSource(perPage = 30, totalPages = 3)
        val pager = PixivBatchPager(dataSource = fake, hideR18Provider = { true }, maxCachedPages = 2)
        val meta1 = PixivPagingMeta(
            action = PixivActivityPayload.ACTION_RANKING,
            mode = PixivRankingMode.DAY.wireValue,
            batchSize = PixivPagingMeta.DEFAULT_BATCH_SIZE,
        )
        val meta2 = PixivPagingMeta(
            action = PixivActivityPayload.ACTION_RANKING,
            mode = PixivRankingMode.WEEK.wireValue,
            batchSize = PixivPagingMeta.DEFAULT_BATCH_SIZE,
        )
        val meta3 = PixivPagingMeta(
            action = PixivActivityPayload.ACTION_RANKING,
            mode = PixivRankingMode.MONTH.wireValue,
            batchSize = PixivPagingMeta.DEFAULT_BATCH_SIZE,
        )

        pager.loadBatch(meta1, targetBatchIndex = 1)
        pager.loadBatch(meta2, targetBatchIndex = 1)
        pager.loadBatch(meta3, targetBatchIndex = 1)
        assertEquals(2, pager.cachedPageCount())
        assertEquals(3, fake.rankingCalls.get())

        val m2Cached = pager.loadBatch(meta2, targetBatchIndex = 1)
        assertTrue(m2Cached.fromCache)
        assertEquals(3, fake.rankingCalls.get())

        val m1Evicted = pager.loadBatch(meta1, targetBatchIndex = 1)
        assertFalse(m1Evicted.fromCache)
        assertEquals(4, fake.rankingCalls.get())
    }

    @Test(expected = CancellationException::class)
    fun cancellationExceptionIsPropagated() {
        runBlocking {
            val fake = PagingFakePixivDataSource(cancelOnPage = 1)
            val pager = PixivBatchPager(dataSource = fake, hideR18Provider = { true })
            pager.loadBatch(
                meta = PixivPagingMeta(action = PixivActivityPayload.ACTION_SEARCH, query = "test"),
                targetBatchIndex = 1,
            )
        }
    }
}
