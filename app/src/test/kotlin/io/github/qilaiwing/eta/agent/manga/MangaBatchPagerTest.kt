package io.github.qilaiwing.eta.agent.manga

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MangaBatchPagerTest {

    private class PagingFakeDataSource(
        private val pageSize: Int = 20,
        private val totalItems: Int = 45,
        private val overlapTailOnPage2: Boolean = false,
        private val failWithCancellationOnPage: Int? = null,
    ) : MangaDataSource {
        val searchCalls = AtomicInteger(0)
        val browseCalls = AtomicInteger(0)
        val favoritesCalls = AtomicInteger(0)

        private fun makeItems(page: Int): List<MangaSearchItem> {
            val start = (page - 1) * pageSize + 1
            if (start > totalItems) return emptyList()
            val end = (start + pageSize - 1).coerceAtMost(totalItems)
            val list = (start..end).map { idx ->
                MangaSearchItem(
                    albumId = (100000 + idx).toString(),
                    title = "Manga_$idx",
                    author = "Author_$idx",
                    category = "同人",
                    addDate = "2026-12-01",
                )
            }
            if (overlapTailOnPage2 && page == 2) {
                val duplicateFromPage1 = MangaSearchItem(
                    albumId = (100000 + pageSize).toString(),
                    title = "Manga_$pageSize",
                    author = "Author_$pageSize",
                    category = "同人",
                    addDate = "2026-12-01",
                )
                return listOf(duplicateFromPage1) + list
            }
            return list
        }

        override suspend fun search(
            query: String,
            order: MangaSearchOrder,
            page: Int,
            scope: MangaSearchScope,
        ): MangaSearchPage {
            if (failWithCancellationOnPage == page) {
                throw CancellationException("cancelled")
            }
            searchCalls.incrementAndGet()
            return MangaSearchPage(
                query = query,
                order = order.wireValue,
                page = page,
                total = totalItems,
                items = makeItems(page),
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
            browseCalls.incrementAndGet()
            return MangaSearchPage(
                query = "",
                order = order.wireValue,
                page = page,
                total = totalItems,
                items = makeItems(page),
                category = category.wireValue,
                timeRange = timeRange.wireValue,
                isBrowse = true,
            )
        }

        override suspend fun fetchFavorites(
            page: Int,
            folderId: String,
            order: MangaFavoriteOrder,
        ): MangaFavoritesPage {
            favoritesCalls.incrementAndGet()
            return MangaFavoritesPage(
                folderId = folderId,
                order = order.wireValue,
                page = page,
                total = totalItems,
                items = makeItems(page),
            )
        }

        override suspend fun fetchAlbum(albumId: String): MangaAlbumDetail = error("unused")
        override suspend fun fetchChapter(chapterId: String, albumIdHint: String): MangaChapterDetail = error("unused")
        override suspend fun testConnectivity(): MangaConnectivityResult = MangaConnectivityResult(ok = true)
    }

    @Test
    fun batchSwitchAggregatesAcrossApiPagesAndDeduplicates() = runBlocking {
        val fake = PagingFakeDataSource(pageSize = 20, totalItems = 45, overlapTailOnPage2 = true)
        val pager = MangaBatchPager(dataSource = fake)

        val meta = MangaPagingMeta(
            action = MangaActivityPayload.ACTION_SEARCH,
            query = "arona",
            baseApiPage = 1,
            apiPage = 1,
            batchIndex = 1,
            batchSize = MangaPagingMeta.DEFAULT_BATCH_SIZE,
            hasMore = true,
            total = 45,
        )
        val page1 = fake.search(query = "arona", page = 1)
        assertEquals(1, fake.searchCalls.get())
        pager.seedPage(meta = meta, apiPage = 1, items = page1.items, total = page1.total)

        // 每页 18 项且 API 页为 20 项：第 2 页需由第 1 个 API 页尾部 2 项 + 第 2 个 API 页前 16 项聚合，
        // 第 2 个 API 页开头的重复项必须去重。
        val batch2 = pager.loadBatch(meta, targetBatchIndex = 2)
        assertFalse(batch2.fromCache)
        assertEquals(2, fake.searchCalls.get())
        assertEquals(18, batch2.items.size)
        assertEquals("100019", batch2.items.first().albumId)
        assertEquals("100020", batch2.items[1].albumId)
        assertEquals("100021", batch2.items[2].albumId)
        assertEquals("100036", batch2.items.last().albumId)
        assertEquals(2, batch2.paging.batchIndex)
        assertTrue(batch2.paging.hasMore)

        // 第 3 页：第 2 个 API 页剩余 4 项（37–40）+ 第 3 个 API 页 5 项（41–45）
        val batch3 = pager.loadBatch(batch2.paging, targetBatchIndex = 3)
        assertFalse(batch3.fromCache)
        assertEquals(3, fake.searchCalls.get())
        assertEquals(9, batch3.items.size)
        assertEquals("100037", batch3.items.first().albumId)
        assertEquals("100045", batch3.items.last().albumId)
        assertEquals(3, batch3.paging.batchIndex)
        assertFalse(batch3.paging.hasMore)

        // 切回第 2 页命中已缓存的两个 API 页（0 网络请求）
        val backTo2 = pager.loadBatch(batch3.paging, targetBatchIndex = 2)
        assertTrue(backTo2.fromCache)
        assertEquals(3, fake.searchCalls.get())
        assertEquals(18, backTo2.items.size)
        assertEquals("100019", backTo2.items.first().albumId)
    }

    @Test
    fun coldPagerRecoversFromPersistedPagingMetaAfterProcessRestart() = runBlocking {
        val fake = PagingFakeDataSource(pageSize = 20, totalItems = 25)
        val coldPager = MangaBatchPager(dataSource = fake)
        val persistedMeta = MangaPagingMeta(
            action = MangaActivityPayload.ACTION_BROWSE,
            category = MangaBrowseCategory.DOUJIN.wireValue,
            timeRange = MangaTimeRange.WEEK.wireValue,
            order = MangaSearchOrder.POPULAR.wireValue,
            baseApiPage = 1,
            apiPage = 1,
            batchIndex = 1,
            batchSize = MangaPagingMeta.DEFAULT_BATCH_SIZE,
            hasMore = true,
            total = 25,
        )

        val batch2 = coldPager.loadBatch(persistedMeta, targetBatchIndex = 2)
        assertFalse(batch2.fromCache)
        assertEquals(2, fake.browseCalls.get())
        assertEquals(7, batch2.items.size)
        assertEquals("100019", batch2.items.first().albumId)
        assertEquals("100025", batch2.items.last().albumId)
        assertFalse(batch2.paging.hasMore)
    }

    @Test
    fun lruEvictsOldestPagesWhenExceedingMaxCachedPages() = runBlocking {
        val fake = PagingFakeDataSource(pageSize = 20, totalItems = 40)
        val pager = MangaBatchPager(dataSource = fake, maxCachedPages = 2)
        val meta1 = MangaPagingMeta(
            action = MangaActivityPayload.ACTION_SEARCH,
            query = "q1",
            batchSize = MangaPagingMeta.DEFAULT_BATCH_SIZE,
            total = 18,
        )
        val meta2 = MangaPagingMeta(
            action = MangaActivityPayload.ACTION_SEARCH,
            query = "q2",
            batchSize = MangaPagingMeta.DEFAULT_BATCH_SIZE,
            total = 18,
        )
        val meta3 = MangaPagingMeta(
            action = MangaActivityPayload.ACTION_SEARCH,
            query = "q3",
            batchSize = MangaPagingMeta.DEFAULT_BATCH_SIZE,
            total = 18,
        )

        pager.loadBatch(meta1, targetBatchIndex = 1) // caches q1
        pager.loadBatch(meta2, targetBatchIndex = 1) // caches q2
        assertEquals(2, pager.cachedPageCount())
        pager.loadBatch(meta3, targetBatchIndex = 1) // fetches q3, evicts q1
        assertEquals(2, pager.cachedPageCount())
        assertEquals(3, fake.searchCalls.get())

        // q2 仍在缓存（0 网络），q1 已被淘汰（重新访问需重新请求）
        val q2Again = pager.loadBatch(meta2, targetBatchIndex = 1)
        assertTrue(q2Again.fromCache)
        assertEquals(3, fake.searchCalls.get())

        val q1Again = pager.loadBatch(meta1, targetBatchIndex = 1)
        assertFalse(q1Again.fromCache)
        assertEquals(4, fake.searchCalls.get())
    }

    @Test(expected = CancellationException::class)
    fun cancellationExceptionIsPropagatedWithoutSwallowing() {
        runBlocking {
            val fake = PagingFakeDataSource(failWithCancellationOnPage = 1)
            val pager = MangaBatchPager(dataSource = fake)
            pager.loadBatch(
                meta = MangaPagingMeta(
                    action = MangaActivityPayload.ACTION_SEARCH,
                    query = "test",
                ),
                targetBatchIndex = 1,
            )
        }
    }
}
