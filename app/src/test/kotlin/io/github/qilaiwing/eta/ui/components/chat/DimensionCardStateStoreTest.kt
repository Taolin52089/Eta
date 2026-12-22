package io.github.qilaiwing.eta.ui.components.chat

import io.github.qilaiwing.eta.agent.manga.MangaActivityPayload
import io.github.qilaiwing.eta.agent.manga.MangaAlbumDetail
import io.github.qilaiwing.eta.agent.manga.MangaBatchResult
import io.github.qilaiwing.eta.agent.manga.MangaChapterBrief
import io.github.qilaiwing.eta.agent.manga.MangaFavoriteOrder
import io.github.qilaiwing.eta.agent.manga.MangaFolderBrief
import io.github.qilaiwing.eta.agent.manga.MangaPagingMeta
import io.github.qilaiwing.eta.agent.manga.MangaSearchItem
import io.github.qilaiwing.eta.agent.pixiv.PixivActivityPayload
import io.github.qilaiwing.eta.agent.pixiv.PixivBatchResult
import io.github.qilaiwing.eta.agent.pixiv.PixivCardIllust
import io.github.qilaiwing.eta.agent.pixiv.PixivPagingMeta
import java.util.Collections
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DimensionCardStateStoreTest {

    private val testScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @After
    fun tearDown() {
        testScope.cancel()
        DimensionCardStateStore.clearAllForTesting()
    }

    private fun sampleMangaPayload(
        action: String = MangaActivityPayload.ACTION_SEARCH,
        count: Int = 4,
    ): MangaActivityPayload = MangaActivityPayload(
        action = action,
        query = "test",
        page = 1,
        total = 12,
        items = (1..count).map { idx ->
            MangaSearchItem(
                albumId = "100$idx",
                title = "Manga $idx",
                author = "Author $idx",
            )
        },
        paging = MangaPagingMeta(
            action = action,
            query = "test",
            baseApiPage = 1,
            apiPage = 1,
            pageOffset = 0,
            batchIndex = 1,
            batchSize = 4,
            hasMore = true,
            total = 12,
        ),
    )

    private fun sampleFavoritesPayload(): MangaActivityPayload = MangaActivityPayload(
        action = MangaActivityPayload.ACTION_FAVORITES,
        selectedFolderId = "0",
        order = MangaFavoriteOrder.FAVORITED.wireValue,
        page = 1,
        total = 8,
        folders = listOf(MangaFolderBrief(folderId = "9", name = "Folder9", count = 3)),
        items = listOf(
            MangaSearchItem(albumId = "2001", title = "Fav 1"),
            MangaSearchItem(albumId = "2002", title = "Fav 2"),
        ),
        paging = MangaPagingMeta(
            action = MangaActivityPayload.ACTION_FAVORITES,
            folderId = "0",
            order = MangaFavoriteOrder.FAVORITED.wireValue,
            baseApiPage = 1,
            apiPage = 1,
            pageOffset = 0,
            batchIndex = 1,
            batchSize = 4,
            hasMore = true,
            total = 8,
        ),
    )

    private fun samplePixivPayload(): PixivActivityPayload = PixivActivityPayload(
        action = PixivActivityPayload.ACTION_SEARCH,
        query = "blue archive",
        page = 1,
        total = 20,
        hiddenR18Count = 1,
        items = listOf(
            PixivCardIllust(id = "9001", title = "Illust 1", userName = "Artist A", thumbUrl = "https://example.com/1.jpg"),
            PixivCardIllust(id = "9002", title = "Illust 2", userName = "Artist B", thumbUrl = "https://example.com/2.jpg"),
        ),
        paging = PixivPagingMeta(
            action = PixivActivityPayload.ACTION_SEARCH,
            query = "blue archive",
            baseApiPage = 1,
            apiPage = 1,
            pageOffset = 0,
            batchIndex = 1,
            batchSize = 4,
            hasMore = true,
            estimatedTotal = 20,
        ),
    )

    @Test
    fun deckStatePersistsAcrossScrollOffAndResetsOnBatchChange() {
        val store = DimensionCardStateStoreInstance(scope = testScope, maxEntries = 120)
        val initial = store.observeDeckUiState("msg-1", batchIndex = 1, itemCount = 4, module = DimensionCardModule.MANGA)
        assertEquals(0, initial.value.currentIndex)

        store.updateDeckIndex("msg-1", index = 2, batchIndex = 1, module = DimensionCardModule.MANGA)

        // Simulate LazyColumn re-attach on same batch
        val reattached = store.observeDeckUiState("msg-1", batchIndex = 1, itemCount = 4, module = DimensionCardModule.MANGA)
        assertEquals(2, reattached.value.currentIndex)

        // Batch change resets index
        val nextBatch = store.observeDeckUiState("msg-1", batchIndex = 2, itemCount = 4, module = DimensionCardModule.MANGA)
        assertEquals(0, nextBatch.value.currentIndex)
    }

    @Test
    fun mangaSearchBatchAndDetailSurviveInBackgroundAndPreloadTopTwoCovers() = runBlocking {
        val store = DimensionCardStateStoreInstance(scope = testScope, maxEntries = 120)
        val payload = sampleMangaPayload()
        val storeKey = store.mangaPayloadKey("msg-jm-1", payload)

        val stateFlow = store.observeMangaSearchState(storeKey, payload)
        store.updateDeckIndex("msg-jm-1", index = 3, batchIndex = 1, module = DimensionCardModule.MANGA)

        val preloaded = Collections.synchronizedList(mutableListOf<String>())
        val preloadDone = CompletableDeferred<Unit>()
        val batchGate = CompletableDeferred<Unit>()

        val batchJob = store.loadMangaSearchBatch(
            storeKey = storeKey,
            deckKey = "msg-jm-1",
            payload = payload,
            targetBatch = 2,
            errorFallback = "err",
            loader = { meta, target ->
                batchGate.await()
                MangaBatchResult(
                    items = listOf(
                        MangaSearchItem(albumId = "201", title = "Next 1"),
                        MangaSearchItem(albumId = "202", title = "Next 2"),
                        MangaSearchItem(albumId = "203", title = "Next 3"),
                    ),
                    paging = meta.copy(batchIndex = target, apiPage = 1, pageOffset = 4),
                    fromCache = false,
                )
            },
            preloadCover = { albumId ->
                preloaded.add(albumId)
                if (preloaded.size >= 2) preloadDone.complete(Unit)
            },
        )
        assertNotNull(batchJob)
        assertTrue(stateFlow.value.batchLoading)

        batchGate.complete(Unit)
        batchJob!!.join()
        preloadDone.await()

        assertFalse(stateFlow.value.batchLoading)
        assertEquals(2, stateFlow.value.pagingMeta?.batchIndex)
        assertEquals(listOf("201", "202", "203"), stateFlow.value.batchItems.map { it.albumId })
        assertEquals(setOf("201", "202"), preloaded.toSet())
        // Deck index reset to 0 when new batch arrived
        assertEquals(0, store.observeDeckUiState("msg-jm-1", batchIndex = 2, itemCount = 3, module = DimensionCardModule.MANGA).value.currentIndex)

        // Deck state stays stationary while detail drawer UI state (description/chapters expansion) persists independently
        store.updateDeckIndex("msg-jm-1", index = 1, batchIndex = 2, module = DimensionCardModule.MANGA)
        store.updateMangaDetailUiState("msg-jm-1_detail_202", descExpanded = true, inlineChaptersExpanded = true)
        val detailUi = store.observeMangaDetailUiState("msg-jm-1_detail_202").value
        assertTrue(detailUi.descExpanded)
        assertTrue(detailUi.inlineChaptersExpanded)
        val deckAfterDetail = store.observeDeckUiState("msg-jm-1", batchIndex = 2, itemCount = 3, module = DimensionCardModule.MANGA).value
        assertEquals(1, deckAfterDetail.currentIndex)
    }

    @Test
    fun mangaFavoritesFolderBatchAndDetailPersist() = runBlocking {
        val store = DimensionCardStateStoreInstance(scope = testScope, maxEntries = 120)
        val payload = sampleFavoritesPayload()
        val storeKey = store.mangaPayloadKey("msg-fav-1", payload)
        val flow = store.observeMangaFavoritesState(storeKey, payload)

        val folderJob = store.loadMangaFavoritesFolder(
            storeKey = storeKey,
            messageId = "msg-fav-1",
            payload = payload,
            targetFolderId = "9",
            errorFallback = "fav err",
            loader = { folderId ->
                MangaFavoritesFolderLoadResult(
                    folderId = folderId,
                    page = 1,
                    total = 3,
                    items = listOf(
                        MangaSearchItem(albumId = "901", title = "F9-1"),
                        MangaSearchItem(albumId = "902", title = "F9-2"),
                    ),
                    folders = payload.folders,
                    paging = payload.paging!!.copy(folderId = folderId, batchIndex = 1, total = 3, hasMore = false),
                )
            },
        )
        folderJob!!.join()

        assertEquals("9", flow.value.currentFolderId)
        assertEquals(listOf("901", "902"), flow.value.items.map { it.albumId })

        val folderDeckKey = store.favoritesDeckKey("msg-fav-1", "9")
        store.updateDeckIndex(folderDeckKey, index = 1, batchIndex = 1, module = DimensionCardModule.MANGA)

        val favBatchJob = store.loadMangaFavoritesBatch(
            storeKey = storeKey,
            messageId = "msg-fav-1",
            payload = payload,
            targetBatch = 2,
            errorFallback = "fav batch err",
            loader = { meta, target ->
                MangaBatchResult(
                    items = listOf(MangaSearchItem(albumId = "903", title = "F9-3")),
                    paging = meta.copy(batchIndex = target, total = 3, hasMore = false),
                    fromCache = false,
                )
            },
        )
        favBatchJob!!.join()

        val afterBatchDeck = store.observeDeckUiState(folderDeckKey, batchIndex = 2, itemCount = 1, module = DimensionCardModule.MANGA).value
        assertEquals(0, afterBatchDeck.currentIndex)

        // Favorites folder & items remain intact while detail drawer UI state updates independently
        store.updateMangaDetailUiState("msg-fav-1_fav_9_detail_903", descExpanded = true)
        assertTrue(store.observeMangaDetailUiState("msg-fav-1_fav_9_detail_903").value.descExpanded)
        assertEquals("9", flow.value.currentFolderId)
        assertEquals(listOf("903"), flow.value.items.map { it.albumId })
    }

    @Test
    fun pixivGridBatchPersistsAndPreloadsTopTwoThumbs() = runBlocking {
        val store = DimensionCardStateStoreInstance(scope = testScope, maxEntries = 120)
        val payload = samplePixivPayload()
        val storeKey = store.pixivPayloadKey("msg-px-1", payload)
        val flow = store.observePixivGridState(storeKey, payload)

        val preloaded = Collections.synchronizedList(mutableListOf<String>())
        val preloadDone = CompletableDeferred<Unit>()
        val job = store.loadPixivGridBatch(
            storeKey = storeKey,
            deckKey = "msg-px-1",
            payload = payload,
            targetBatch = 2,
            errorFallback = "px err",
            loader = { meta, target ->
                PixivBatchResult(
                    items = listOf(
                        PixivCardIllust(id = "9101", title = "P1", thumbUrl = "https://example.com/p1.jpg"),
                        PixivCardIllust(id = "9102", title = "P2", thumbUrl = "https://example.com/p2.jpg"),
                        PixivCardIllust(id = "9103", title = "P3", thumbUrl = "https://example.com/p3.jpg"),
                    ),
                    paging = meta.copy(batchIndex = target, pageOffset = 4),
                    hiddenR18Count = 2,
                    fromCache = false,
                )
            },
            preloadThumb = { url ->
                preloaded.add(url)
                if (preloaded.size >= 2) preloadDone.complete(Unit)
            },
        )
        job!!.join()
        preloadDone.await()

        assertEquals(2, flow.value.pagingMeta?.batchIndex)
        assertEquals(2, flow.value.hiddenR18Count)
        assertEquals(listOf("9101", "9102", "9103"), flow.value.batchItems.map { it.id })
        assertEquals(setOf("https://example.com/p1.jpg", "https://example.com/p2.jpg"), preloaded.toSet())
    }

    @Test
    fun logoutClearsOnlyTargetModuleAndDropsInFlightStaleResults() = runBlocking {
        val store = DimensionCardStateStoreInstance(scope = testScope, maxEntries = 120)
        val mangaPayload = sampleFavoritesPayload()
        val mangaKey = store.mangaPayloadKey("msg-jm-logout", mangaPayload)
        val pixivPayload = samplePixivPayload()
        val pixivKey = store.pixivPayloadKey("msg-px-keep", pixivPayload)

        val mangaFlowBefore = store.observeMangaFavoritesState(mangaKey, mangaPayload)
        store.observeDeckUiState("msg-jm-logout_fav_0", batchIndex = 1, itemCount = 2, module = DimensionCardModule.MANGA)
        store.updateDeckIndex("msg-jm-logout_fav_0", index = 1, batchIndex = 1, module = DimensionCardModule.MANGA)

        val pixivFlowBefore = store.observePixivGridState(pixivKey, pixivPayload)
        store.observeDeckUiState("msg-px-keep", batchIndex = 1, itemCount = 2, module = DimensionCardModule.PIXIV)
        store.updateDeckIndex("msg-px-keep", index = 1, batchIndex = 1, module = DimensionCardModule.PIXIV)

        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val inFlightJob = store.loadMangaFavoritesFolder(
            storeKey = mangaKey,
            messageId = "msg-jm-logout",
            payload = mangaPayload,
            targetFolderId = "9",
            errorFallback = "err",
            loader = {
                started.complete(Unit)
                release.await()
                MangaFavoritesFolderLoadResult(
                    folderId = "9",
                    page = 1,
                    total = 1,
                    items = listOf(MangaSearchItem(albumId = "old-secret", title = "Old Account Secret")),
                    folders = emptyList(),
                    paging = mangaPayload.paging!!.copy(folderId = "9"),
                )
            },
        )
        started.await()

        // Synchronous logout isolation for JM only
        store.clearMangaSession()
        release.complete(Unit)
        inFlightJob?.join()

        assertEquals(1L, store.currentMangaEpoch())
        assertEquals(0L, store.currentPixivEpoch())

        // Old JM entry cleared; newly observed entry starts clean from payload, not old folder "9"
        val mangaFlowAfter = store.observeMangaFavoritesState(mangaKey, mangaPayload)
        assertEquals("0", mangaFlowAfter.value.currentFolderId)
        assertFalse(mangaFlowAfter.value.items.any { it.albumId == "old-secret" })
        assertFalse(mangaFlowBefore === mangaFlowAfter)

        // Pixiv state remained untouched
        val pixivFlowAfter = store.observePixivGridState(pixivKey, pixivPayload)
        assertTrue(pixivFlowBefore === pixivFlowAfter)
        assertEquals(1, store.observeDeckUiState("msg-px-keep", batchIndex = 1, itemCount = 2, module = DimensionCardModule.PIXIV).value.currentIndex)

        // Now clear Pixiv session too
        store.clearPixivSession()
        assertEquals(1L, store.currentPixivEpoch())
        assertEquals(0, store.observeDeckUiState("msg-px-keep", batchIndex = 1, itemCount = 2, module = DimensionCardModule.PIXIV).value.currentIndex)
    }

    @Test
    fun lruCacheCapsEntriesAtConfiguredLimit() {
        val store = DimensionCardStateStoreInstance(scope = testScope, maxEntries = 3)
        repeat(5) { idx ->
            store.observeDeckUiState("deck-$idx", batchIndex = 1, itemCount = 2, module = DimensionCardModule.MANGA)
        }
        assertEquals(3, store.snapshotCountsForTesting().deck)
    }
}
