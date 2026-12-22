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
    fun intraPageSwitchIsZeroNetworkAndBookmarksPassMaxBookmarkIdCursor() = runBlocking {
        val fake = PagingFakePixivDataSource(perPage = 20, totalPages = 3)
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

        // 批内切换到第 2 批：0 网络
        val batch2 = pager.loadBatch(meta, targetBatchIndex = 2)
        assertTrue(batch2.fromCache)
        assertEquals(1, fake.bookmarkCalls.get())
        assertEquals(10, batch2.items.size)
        assertEquals("50011", batch2.items.first().id)

        // 跨页第 3 批：自动把 max_bookmark_id=99001 传给第 2 页 API
        val batch3 = pager.loadBatch(batch2.paging, targetBatchIndex = 3)
        assertFalse(batch3.fromCache)
        assertEquals(2, fake.bookmarkCalls.get())
        assertEquals(listOf(null, "99001"), fake.observedBookmarkCursors)
        assertEquals(
            listOf(
                "50021", "50022", "50023", "50024", "50025",
                "50026", "50027", "50028", "50029", "50030",
            ),
            batch3.items.map { it.id },
        )
        assertEquals("99002", batch3.paging.nextBookmarkCursor)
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
            batchSize = 10,
        )

        // 第 1 页全部是 AI 作品且被过滤，pager 应自动跨过第 1 页去第 2 页与第 3 页凑齐 10 条非 R-18 非 AI 作品
        val batch1 = pager.loadBatch(meta, targetBatchIndex = 1)
        assertEquals(3, fake.searchCalls.get())
        assertEquals(10, batch1.items.size)
        assertTrue(batch1.items.none { it.isR18 })
        assertTrue(batch1.items.all { (it.id.toInt() % 2) == 1 })
        assertTrue(batch1.hiddenR18Count > 0)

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
        val fake = PagingFakePixivDataSource(perPage = 10, totalPages = 4)
        val pager = PixivBatchPager(dataSource = fake, hideR18Provider = { true }, maxCachedPages = 2)
        val meta1 = PixivPagingMeta(action = PixivActivityPayload.ACTION_RANKING, mode = PixivRankingMode.DAY.wireValue, batchSize = 10)
        val meta2 = PixivPagingMeta(action = PixivActivityPayload.ACTION_RANKING, mode = PixivRankingMode.WEEK.wireValue, batchSize = 10)
        val meta3 = PixivPagingMeta(action = PixivActivityPayload.ACTION_RANKING, mode = PixivRankingMode.MONTH.wireValue, batchSize = 10)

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
