package io.github.qilaiwing.eta.agent.pixiv

import android.app.Application
import io.github.qilaiwing.eta.agent.runtime.AgentRunController
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class PixivToolExecutorAndPayloadTest {

    private class FakePixivDataSource(
        var account: PixivAccount? = PixivAccount(userId = "100", name = "Sensei", account = "sensei"),
        var userSearchHandler: suspend (String) -> List<PixivUserDetail> = { emptyList() },
        var searchIllustOverride: (suspend (String) -> PixivIllustListResult)? = null,
    ) : PixivDataSource {
        override val accountFlow: StateFlow<PixivAccount?> = MutableStateFlow(account)
        override val confirmActionStore: PixivConfirmActionStore = PixivConfirmActionStore()
        val addBookmarkCalls = AtomicInteger(0)
        val deleteBookmarkCalls = AtomicInteger(0)
        val downloadCalls = AtomicInteger(0)
        val searchUsersCalls = AtomicInteger(0)
        val searchIllustCalls = AtomicInteger(0)
        val fetchArtistIds = mutableListOf<String>()

        private val sampleIllust = PixivIllust(
            id = "998877",
            title = "Blue Archive https://i.pximg.net/secret/test.jpg",
            caption = "Visit https://www.pixiv.net/artworks/998877 data:image/png;base64,AAAA content://downloads/1",
            userId = "42",
            userName = "Arona",
            pageCount = 3,
            totalBookmarks = 8888,
            totalView = 12345,
            createDate = "2026-12-01",
            tags = listOf("BlueArchive", "Original"),
            pages = List(3) { i ->
                PixivImagePage(
                    squareMediumUrl = "https://i.pximg.net/c/360/998877_p$i.jpg",
                    largeUrl = "https://i.pximg.net/img-master/998877_p$i.jpg",
                    originalUrl = "https://i.pximg.net/img-original/998877_p$i.png",
                )
            },
        )

        override fun currentAccount(): PixivAccount? = account
        override fun getCachedIllust(illustId: String): PixivIllust? = sampleIllust.takeIf { it.id == illustId }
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
            searchIllustCalls.incrementAndGet()
            searchIllustOverride?.let { return it(word) }
            return if (sort == PixivSearchSort.POPULAR_DESC && page > 1) {
                PixivIllustListResult(
                    items = listOf(sampleIllust),
                    page = page,
                    total = 1,
                    hiddenR18Count = 0,
                    isPopularPreview = false,
                    effectiveSort = PixivSearchSort.DATE_DESC,
                    note = "非 Pixiv 会员第 ${page} 页起不支持热门翻页，已自动降级为按最新排序（date_desc）。",
                )
            } else {
                PixivIllustListResult(
                    items = listOf(sampleIllust),
                    page = page,
                    total = 1,
                    hiddenR18Count = 2,
                    isPopularPreview = true,
                    effectiveSort = sort,
                )
            }
        }

        override suspend fun searchUsers(word: String): List<PixivUserDetail> {
            searchUsersCalls.incrementAndGet()
            return userSearchHandler(word)
        }

        override suspend fun fetchRanking(mode: PixivRankingMode, date: String?, page: Int): PixivIllustListResult =
            PixivIllustListResult(items = listOf(sampleIllust), page = page, total = 1)

        override suspend fun fetchIllustDetail(illustId: String): PixivIllust = sampleIllust.copy(id = illustId)

        override suspend fun fetchArtist(userId: String, page: Int): PixivArtistResult {
            fetchArtistIds.add(userId)
            return PixivArtistResult(
                user = PixivUserDetail(userId = userId, name = "Arona", account = "arona", totalIllusts = 12),
                illusts = listOf(sampleIllust),
                page = page,
            )
        }

        override suspend fun fetchRelated(illustId: String, page: Int): PixivIllustListResult =
            PixivIllustListResult(items = listOf(sampleIllust), page = page, total = 1)

        override suspend fun fetchBookmarks(
            restrict: PixivBookmarkRestrict,
            tag: String?,
            maxBookmarkId: String?,
            page: Int,
        ): PixivIllustListResult = PixivIllustListResult(items = listOf(sampleIllust), page = page, total = 1)

        override suspend fun addBookmark(illustId: String, restrict: PixivBookmarkRestrict, tags: List<String>) {
            addBookmarkCalls.incrementAndGet()
        }

        override suspend fun deleteBookmark(illustId: String) {
            deleteBookmarkCalls.incrementAndGet()
        }

        override suspend fun followUser(userId: String, restrict: PixivBookmarkRestrict) {}
        override suspend fun unfollowUser(userId: String) {}

        override suspend fun downloadIllust(
            illust: PixivIllust,
            pageIndices: List<Int>?,
            quality: PixivImageQuality?,
            checkCancelled: () -> Unit,
            onProgress: (PixivDownloadProgress) -> Unit,
        ): PixivDownloadResult {
            downloadCalls.incrementAndGet()
            val count = pageIndices?.size ?: illust.pages.size
            return PixivDownloadResult(
                illustId = illust.id,
                title = illust.title,
                artistName = illust.userName,
                savedFiles = List(count) { idx ->
                    PixivSavedFile(
                        pageIndex = idx,
                        fileName = "Arona_${illust.id}_p$idx.png",
                        relativePath = "Download/Eta/Pixiv/Arona_${illust.id}_p$idx.png",
                        fileSizeBytes = 2048L,
                        contentUri = "content://downloads/public_downloads/$idx",
                        mimeType = "image/png",
                    )
                },
                totalBytes = count * 2048L,
            )
        }

        override suspend fun testConnection(): PixivConnectivityResult = PixivConnectivityResult(ok = true, latencyMs = 20L)
    }

    @Test
    fun toolCatalogExcludesAnyCredentialOrLoginParameters() {
        val arr = JSONArray()
        PixivToolCatalog.appendTo(arr)
        val raw = arr.toString().lowercase()
        val func = arr.getJSONObject(0).getJSONObject("function")
        assertEquals("pixiv", func.getString("name"))
        val props = func.getJSONObject("parameters").getJSONObject("properties")
        assertFalse(props.has("login"))
        assertFalse(props.has("password"))
        assertFalse(props.has("refresh_token"))
        assertFalse(props.has("access_token"))
        assertFalse(props.has("cookie"))
        val actions = props.getJSONObject("action").getJSONArray("enum").toString()
        assertFalse(actions.contains("\"login\""))
        assertTrue(raw.contains("\"resolve\""))
        assertTrue(raw.contains("\"download\""))
        assertTrue(props.has("artist_name"))
        val description = func.getString("description")
        assertFalse("工具描述不得再包含已移除的展开画廊", description.contains("展开画廊"))
        assertTrue("工具描述应说明牌堆水平滑切", description.contains("水平滑切"))
    }

    @Test
    fun blocksSensitiveKeysAndDoesNotEchoSecretValue() {
        val app = RuntimeEnvironment.getApplication()
        val executor = PixivToolExecutor(
            context = app,
            runController = AgentRunController(),
            dataSourceProvider = { FakePixivDataSource() },
            isEnabledProvider = { true },
        )

        val secretValue = "MY_SUPER_SECRET_TOKEN_987654321"
        val res = executor.execute(
            JSONObject()
                .put("action", "search")
                .put("query", "cat")
                .put("refresh_token", secretValue)
                .toString(),
        )
        assertTrue(res.images.isEmpty())
        assertFalse(res.content.contains(secretValue))
        assertFalse(res.command.orEmpty().contains(secretValue))
        val parsed = JSONObject(res.content)
        assertFalse(parsed.getBoolean("ok"))
        assertEquals(PixivErrorCode.INVALID_ARGUMENT.name, parsed.getString("code"))
    }

    @Test
    fun stripsAllUrlsAndContentUrisFromLlmContentAndKeepsEmptyImages() {
        val app = RuntimeEnvironment.getApplication()
        val fake = FakePixivDataSource()
        val executor = PixivToolExecutor(
            context = app,
            runController = AgentRunController(),
            dataSourceProvider = { fake },
            isEnabledProvider = { true },
        )

        val illustRes = executor.execute("""{"action":"illust","illust_id":"998877"}""")
        assertTrue("ToolResult.images 必须恒为空", illustRes.images.isEmpty())
        assertTrue(illustRes.content.toByteArray(StandardCharsets.UTF_8).size <= PixivToolExecutor.MAX_LLM_CONTENT_BYTES)
        assertFalse(illustRes.content.contains("pximg.net"))
        assertFalse(illustRes.content.contains("pixiv.net"))
        assertFalse(illustRes.content.contains("http://"))
        assertFalse(illustRes.content.contains("https://"))
        assertFalse(illustRes.content.contains("data:"))
        assertFalse(illustRes.content.contains("content://"))

        val dlRes = executor.execute("""{"action":"download","illust_id":"998877","page":1}""")
        assertEquals(1, fake.downloadCalls.get())
        assertTrue(dlRes.images.isEmpty())
        assertFalse("content:// URI 绝不能泄露到 LLM content", dlRes.content.contains("content://"))
        val dlPayload = PixivActivityPayload.decodeOrNull(dlRes.command)
        assertNotNull(dlPayload?.download)
        assertEquals(1, dlPayload!!.download!!.pageCount)
    }

    @Test
    fun bookmarkRemoveNeverDeletesDirectlyAndReturnsConfirmCard() = runBlocking {
        val app = RuntimeEnvironment.getApplication()
        val fake = FakePixivDataSource()
        val executor = PixivToolExecutor(
            context = app,
            runController = AgentRunController(),
            dataSourceProvider = { fake },
            isEnabledProvider = { true },
        )

        val res = executor.execute("""{"action":"bookmark","bookmark_action":"remove","illust_id":"998877"}""")
        assertEquals("取消收藏严禁由 LLM 直接调用 deleteBookmark", 0, fake.deleteBookmarkCalls.get())
        val llm = JSONObject(res.content)
        assertFalse(llm.getBoolean("ok"))
        assertEquals(PixivErrorCode.CONFIRM_REQUIRED.name, llm.getString("code"))
        assertTrue(llm.getBoolean("confirm_required"))
        assertFalse(llm.getBoolean("executed"))

        val payload = PixivActivityPayload.decodeOrNull(res.command)
        assertNotNull(payload)
        assertTrue(payload!!.confirmRequired)
        assertEquals("remove", payload.bookmark?.bookmarkAction)
        assertEquals("100", payload.bookmark?.accountUserId)

        // 切号后点击旧卡片必须被拒绝且不触发 deleteBookmark
        fake.account = PixivAccount(userId = "200", name = "OtherUser", account = "other")
        val mismatchJob = fake.confirmActionStore.submit("msg_mismatch") {
            payload.bookmark!!.validateAccountMatch(fake.currentAccount())
            fake.deleteBookmark("998877")
            "已取消收藏 #998877"
        }
        mismatchJob?.join()
        assertEquals(0, fake.deleteBookmarkCalls.get())
        val mismatchState = fake.confirmActionStore.stateFor("msg_mismatch") as? PixivConfirmExecutionState.Failed
        assertNotNull(mismatchState)
        assertEquals(PixivCardBookmark.ACCOUNT_MISMATCH_MESSAGE, mismatchState!!.message)

        // 切回原账号后点击卡片确认方可执行
        fake.account = PixivAccount(userId = "100", name = "Sensei", account = "sensei")
        val job = fake.confirmActionStore.submit("msg_1") {
            payload.bookmark!!.validateAccountMatch(fake.currentAccount())
            fake.deleteBookmark("998877")
            "已取消收藏 #998877"
        }
        job?.join()
        assertEquals(1, fake.deleteBookmarkCalls.get())
        assertTrue(fake.confirmActionStore.stateFor("msg_1") is PixivConfirmExecutionState.Succeeded)
    }

    @Test
    fun searchHonestReportsDowngradedSortAndNoteOnNonPremiumPage2() {
        val app = RuntimeEnvironment.getApplication()
        val fake = FakePixivDataSource()
        val executor = PixivToolExecutor(
            context = app,
            runController = AgentRunController(),
            dataSourceProvider = { fake },
            isEnabledProvider = { true },
        )
        val res = executor.execute("""{"action":"search","query":"arona","sort":"popular_desc","page":2}""")
        val llm = JSONObject(res.content)
        assertTrue(llm.getBoolean("ok"))
        assertEquals("date_desc", llm.getString("sort"))
        assertTrue(llm.optString("note").contains("date_desc"))
        val payload = PixivActivityPayload.decodeOrNull(res.command)
        assertEquals("date_desc", payload?.sort)
    }

    @Test
    fun activityPayloadEnforces12KbBudgetAndR18FilterCountsHidden() {
        val hugeItems = List(30) { idx ->
            PixivCardIllust(
                id = "${10000 + idx}",
                title = "VeryLongTitle_".repeat(20),
                caption = "Caption_".repeat(60),
                userId = "$idx",
                userName = "Artist_".repeat(10),
                tags = List(15) { "Tag_${idx}_$it".repeat(4) },
                thumbUrl = "https://i.pximg.net/c/360x360/img-master/${10000 + idx}_p0.jpg",
                previewUrl = "https://i.pximg.net/img-master/${10000 + idx}_p0.jpg",
            )
        }
        val budgeted = PixivActivityPayload(
            action = PixivActivityPayload.ACTION_SEARCH,
            query = "test",
            items = hugeItems,
        ).enforceBudget()
        val size = budgeted.encode().toByteArray(StandardCharsets.UTF_8).size
        assertTrue("编码后大小必须 <= 12KB，实际=$size", size <= PixivActivityPayload.MAX_ENCODED_BYTES)

        // 18 张牌面 + 较长日文标题/作者/标签时，应先裁掉列表不使用的标签等字段，而不是丢掉牌面导致分页错位。
        val verbose18 = List(18) { idx ->
            PixivCardIllust(
                id = "${20000 + idx}",
                title = "長いタイトル".repeat(12).take(120),
                userId = "${100 + idx}",
                userName = "作家名".repeat(10).take(64),
                pageCount = 2,
                totalBookmarks = 1234 + idx,
                tags = List(8) { "タグ名".repeat(6).take(36) },
                thumbUrl = "https://i.pximg.net/c/540x540_70/img-master/img/2026/12/23/12/34/56/${20000 + idx}_p0_master1200.jpg",
                previewUrl = "https://i.pximg.net/img-master/img/2026/12/23/12/34/56/${20000 + idx}_p0_master1200.jpg",
            )
        }
        val kept18 = PixivActivityPayload(
            action = PixivActivityPayload.ACTION_SEARCH,
            query = "test",
            items = verbose18,
            paging = PixivPagingMeta(
                action = PixivActivityPayload.ACTION_SEARCH,
                query = "test",
                batchIndex = 1,
                batchSize = PixivPagingMeta.DEFAULT_BATCH_SIZE,
                hasMore = true,
                estimatedTotal = 54,
            ),
        ).enforceBudget()
        assertEquals(18, kept18.items.size)
        assertTrue(kept18.items.all { it.title.isNotBlank() && it.thumbUrl.isNotBlank() })
        assertTrue(kept18.encode().toByteArray(StandardCharsets.UTF_8).size <= PixivActivityPayload.MAX_ENCODED_BYTES)

        val mixed = listOf(
            PixivIllust(id = "1", xRestrict = 0),
            PixivIllust(id = "2", xRestrict = 1),
            PixivIllust(id = "3", xRestrict = 2),
        )
        val (kept, hidden) = PixivRepository.filterIllustsForR18(mixed, hideR18 = true)
        assertEquals(1, kept.size)
        assertEquals(2, hidden)

        val legacyJson = """{"version":1,"action":"search","query":"legacy","page":1,"total":1,"items":[]}"""
        val legacyDecoded = PixivActivityPayload.decodeOrNull(legacyJson)
        assertNotNull(legacyDecoded)
        assertEquals(null, legacyDecoded!!.paging)
    }

    @Test
    fun listExecutorsSlice18ItemsEmitPagingMetaAndSeedBatchPager() = runBlocking {
        val app = RuntimeEnvironment.getApplication()
        val searchCalls = AtomicInteger(0)
        lateinit var pagerRef: PixivBatchPager
        val pagedFake = object : PixivDataSource {
            override val accountFlow: StateFlow<PixivAccount?> = MutableStateFlow(
                PixivAccount(userId = "100", name = "Sensei", account = "sensei"),
            )
            override val confirmActionStore: PixivConfirmActionStore = PixivConfirmActionStore()
            override val batchPager: PixivBatchPager get() = pagerRef

            // 模拟 Pixiv App API 每页 30 项
            private fun makeList(prefix: Int, page: Int) = (1..30).map { idx ->
                val id = prefix * 1000 + (page - 1) * 30 + idx
                PixivIllust(
                    id = "$id",
                    title = "Illust_${prefix}_${page}_$idx https://i.pximg.net/img/$id.jpg",
                    userId = "42",
                    userName = "Arona",
                    pageCount = 1,
                    totalBookmarks = 100 + idx,
                    pages = listOf(
                        PixivImagePage(
                            squareMediumUrl = "https://i.pximg.net/c/360/${id}_p0.jpg",
                            largeUrl = "https://i.pximg.net/img-master/${id}_p0.jpg",
                        ),
                    ),
                )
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
                searchCalls.incrementAndGet()
                return PixivIllustListResult(
                    items = makeList(1, page),
                    page = page,
                    total = 90,
                    nextUrl = if (page < 3) "https://app-api.pixiv.net/v1/search/illust?offset=${page * 30}" else null,
                )
            }

            override suspend fun fetchRanking(mode: PixivRankingMode, date: String?, page: Int) =
                PixivIllustListResult(
                    items = makeList(2, page),
                    page = page,
                    total = 90,
                    nextUrl = if (page < 3) "https://app-api.pixiv.net/next" else null,
                )

            override suspend fun fetchIllustDetail(illustId: String) = error("unused")
            override suspend fun fetchArtist(userId: String, page: Int) = PixivArtistResult(
                user = PixivUserDetail(userId = userId, name = "Arona", account = "arona", totalIllusts = 40),
                illusts = makeList(3, page),
                page = page,
                nextUrl = if (page < 3) "https://app-api.pixiv.net/next" else null,
            )

            override suspend fun fetchRelated(illustId: String, page: Int) =
                PixivIllustListResult(
                    items = makeList(4, page),
                    page = page,
                    total = 90,
                    nextUrl = if (page < 3) "https://app-api.pixiv.net/next" else null,
                )

            override suspend fun fetchBookmarks(
                restrict: PixivBookmarkRestrict,
                tag: String?,
                maxBookmarkId: String?,
                page: Int,
            ) = PixivIllustListResult(
                items = makeList(5, page),
                page = page,
                total = 90,
                nextUrl = if (page < 3) {
                    "https://app-api.pixiv.net/v1/user/bookmarks/illust?max_bookmark_id=${778898 + page}"
                } else {
                    null
                },
            )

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
            ) = error("unused")
            override suspend fun testConnection() = PixivConnectivityResult(ok = true, latencyMs = 10L)
        }
        pagerRef = PixivBatchPager(pagedFake, hideR18Provider = { true })

        val executor = PixivToolExecutor(
            context = app,
            runController = AgentRunController(),
            dataSourceProvider = { pagedFake },
            isEnabledProvider = { true },
        )

        val searchRes = executor.execute("""{"action":"search","query":"arona"}""")
        assertTrue(searchRes.images.isEmpty())
        assertTrue(searchRes.content.toByteArray(StandardCharsets.UTF_8).size <= PixivToolExecutor.MAX_LLM_CONTENT_BYTES)
        assertFalse(searchRes.content.contains("pximg.net"))
        assertFalse(searchRes.content.contains("https://"))
        val searchPayload = PixivActivityPayload.decodeOrNull(searchRes.command)!!
        assertEquals(18, searchPayload.items.size)
        val paging = searchPayload.paging!!
        assertNotNull(paging)
        assertEquals(18, paging.batchSize)
        assertTrue(paging.hasMore)
        assertTrue(searchRes.command!!.toByteArray(StandardCharsets.UTF_8).size <= PixivActivityPayload.MAX_ENCODED_BYTES)

        // 第 2 页（条目 19–36）跨越 30 项的 API 页：第 1 个 API 页尾部 12 项 + 第 2 个 API 页前 6 项
        val batch2 = pagerRef.loadBatch(paging, targetBatchIndex = 2)
        assertFalse(batch2.fromCache)
        assertEquals(2, searchCalls.get())
        assertEquals(18, batch2.items.size)
        assertEquals("1019", batch2.items.first().id)
        assertEquals("1036", batch2.items.last().id)

        val rankingPayload = PixivActivityPayload.decodeOrNull(
            executor.execute("""{"action":"ranking","mode":"day"}""").command,
        )!!
        assertEquals(18, rankingPayload.items.size)
        assertTrue(rankingPayload.paging!!.hasMore)

        val artistPayload = PixivActivityPayload.decodeOrNull(
            executor.execute("""{"action":"artist","artist_id":"42"}""").command,
        )!!
        assertEquals(18, artistPayload.items.size)
        assertEquals(40, artistPayload.paging!!.estimatedTotal)

        val relatedPayload = PixivActivityPayload.decodeOrNull(
            executor.execute("""{"action":"related","illust_id":"998877"}""").command,
        )!!
        assertEquals(18, relatedPayload.items.size)
        assertTrue(relatedPayload.paging!!.hasMore)

        val bookmarksPayload = PixivActivityPayload.decodeOrNull(
            executor.execute("""{"action":"bookmarks"}""").command,
        )!!
        assertEquals(18, bookmarksPayload.items.size)
        assertEquals("778899", bookmarksPayload.paging!!.nextBookmarkCursor)
    }

    @Test
    fun artistActionResolvesArtistNameViaSearchUsersAndFallsBackToIllustSearch() = runBlocking {
        val app = RuntimeEnvironment.getApplication()
        val exactFake = FakePixivDataSource(
            userSearchHandler = {
                listOf(
                    PixivUserDetail(userId = "1001", name = "OtherArtist", account = "other"),
                    PixivUserDetail(userId = "21848", name = "wlop", account = "wlop"),
                )
            },
        )
        val executor1 = PixivToolExecutor(
            context = app,
            runController = AgentRunController(),
            dataSourceProvider = { exactFake },
            isEnabledProvider = { true },
        )
        val res1 = executor1.execute("""{"action":"artist","artist_name":"wlop"}""")
        assertTrue(JSONObject(res1.content).getBoolean("ok"))
        assertEquals(listOf("21848"), exactFake.fetchArtistIds)
        assertEquals(0, exactFake.searchIllustCalls.get())

        // 非数字 artist_id 且 searchUsers 为空时，降级通过 searchIllust 反查画师 UID
        val fallbackFake = FakePixivDataSource(
            userSearchHandler = { emptyList() },
            searchIllustOverride = {
                PixivIllustListResult(
                    items = listOf(
                        PixivIllust(
                            id = "777001",
                            title = "Fanart",
                            userId = "999",
                            userName = "Fan",
                            pages = listOf(PixivImagePage(largeUrl = "https://i.pximg.net/l1.jpg")),
                        ),
                        PixivIllust(
                            id = "777002",
                            title = "GhostBlade",
                            userId = "21848",
                            userName = "wlop",
                            pages = listOf(PixivImagePage(largeUrl = "https://i.pximg.net/l2.jpg")),
                        ),
                    ),
                    page = 1,
                    total = 2,
                )
            },
        )
        val executor2 = PixivToolExecutor(
            context = app,
            runController = AgentRunController(),
            dataSourceProvider = { fallbackFake },
            isEnabledProvider = { true },
        )
        val res2 = executor2.execute("""{"action":"artist","artist_id":"wlop"}""")
        assertTrue(JSONObject(res2.content).getBoolean("ok"))
        assertEquals(1, fallbackFake.searchUsersCalls.get())
        assertEquals(1, fallbackFake.searchIllustCalls.get())
        assertEquals(listOf("21848"), fallbackFake.fetchArtistIds)

        // 双方均无命中时返回 NOT_FOUND
        val emptyFake = FakePixivDataSource(
            userSearchHandler = { emptyList() },
            searchIllustOverride = { PixivIllustListResult(items = emptyList(), page = 1, total = 0) },
        )
        val executor3 = PixivToolExecutor(
            context = app,
            runController = AgentRunController(),
            dataSourceProvider = { emptyFake },
            isEnabledProvider = { true },
        )
        val res3 = executor3.execute("""{"action":"artist","artist_name":"nonexistent_artist"}""")
        val errJson = JSONObject(res3.content)
        assertFalse(errJson.getBoolean("ok"))
        assertEquals(PixivErrorCode.NOT_FOUND.name, errJson.getString("code"))
    }

    @Test
    fun artistNameDoesNotBlindPickUnrelatedUsersAndValidatesNumericOrUrlInput() = runBlocking {
        val app = RuntimeEnvironment.getApplication()

        // 1. 无精确/包含命中时绝不盲选第一个 user 或最高频陌生作者，必须返回 NOT_FOUND 并附带最多 3 个脱敏候选
        val unrelatedFake = FakePixivDataSource(
            userSearchHandler = {
                listOf(
                    PixivUserDetail(userId = "1001", name = "Alpha https://pixiv.net/u/1001", account = "alpha"),
                    PixivUserDetail(userId = "1002", name = "Beta", account = "beta"),
                )
            },
            searchIllustOverride = {
                PixivIllustListResult(
                    items = listOf(
                        PixivIllust(
                            id = "8001",
                            title = "Work1",
                            userId = "2001",
                            userName = "Gamma",
                            pages = listOf(PixivImagePage(largeUrl = "https://i.pximg.net/g1.jpg")),
                        ),
                        PixivIllust(
                            id = "8002",
                            title = "Work2",
                            userId = "2001",
                            userName = "Gamma",
                            pages = listOf(PixivImagePage(largeUrl = "https://i.pximg.net/g2.jpg")),
                        ),
                        PixivIllust(
                            id = "8003",
                            title = "Work3",
                            userId = "2002",
                            userName = "Delta",
                            pages = listOf(PixivImagePage(largeUrl = "https://i.pximg.net/d1.jpg")),
                        ),
                    ),
                    page = 1,
                    total = 3,
                )
            },
        )
        val executor1 = PixivToolExecutor(
            context = app,
            runController = AgentRunController(),
            dataSourceProvider = { unrelatedFake },
            isEnabledProvider = { true },
        )
        val notFoundRes = executor1.execute("""{"action":"artist","artist_name":"wlop"}""")
        val notFoundJson = JSONObject(notFoundRes.content)
        assertFalse(notFoundJson.getBoolean("ok"))
        assertEquals(PixivErrorCode.NOT_FOUND.name, notFoundJson.getString("code"))
        assertTrue(unrelatedFake.fetchArtistIds.isEmpty())
        assertFalse(notFoundRes.content.contains("pixiv.net"))
        assertFalse(notFoundRes.content.contains("http"))
        val candidates = notFoundJson.getJSONArray("candidates")
        assertEquals(3, candidates.length())
        assertEquals("1001", candidates.getJSONObject(0).getString("artist_id"))

        // 2. 查询词长度 < 2 时不做子串 contains 匹配
        val shortQueryFake = FakePixivDataSource(
            userSearchHandler = { listOf(PixivUserDetail(userId = "3001", name = "AB_Artist", account = "ab")) },
            searchIllustOverride = {
                PixivIllustListResult(
                    items = listOf(
                        PixivIllust(
                            id = "8004",
                            title = "Short",
                            userId = "3002",
                            userName = "A_Illustrator",
                            pages = listOf(PixivImagePage(largeUrl = "https://i.pximg.net/s1.jpg")),
                        ),
                    ),
                    page = 1,
                    total = 1,
                )
            },
        )
        val executor2 = PixivToolExecutor(
            context = app,
            runController = AgentRunController(),
            dataSourceProvider = { shortQueryFake },
            isEnabledProvider = { true },
        )
        val shortRes = executor2.execute("""{"action":"artist","artist_name":"A"}""")
        assertEquals(PixivErrorCode.NOT_FOUND.name, JSONObject(shortRes.content).getString("code"))
        assertTrue(shortQueryFake.fetchArtistIds.isEmpty())

        // 3. 纯数字 artist_name 直接当作 UID 查询，不额外搜人/搜图
        val numericNameFake = FakePixivDataSource()
        val executor3 = PixivToolExecutor(
            context = app,
            runController = AgentRunController(),
            dataSourceProvider = { numericNameFake },
            isEnabledProvider = { true },
        )
        val numericRes = executor3.execute("""{"action":"artist","artist_name":"21848"}""")
        assertTrue(JSONObject(numericRes.content).getBoolean("ok"))
        assertEquals(listOf("21848"), numericNameFake.fetchArtistIds)
        assertEquals(0, numericNameFake.searchUsersCalls.get())
        assertEquals(0, numericNameFake.searchIllustCalls.get())

        // 4. URL 形态 artist_name 直接拒绝
        val urlFake = FakePixivDataSource()
        val executor4 = PixivToolExecutor(
            context = app,
            runController = AgentRunController(),
            dataSourceProvider = { urlFake },
            isEnabledProvider = { true },
        )
        val urlRes1 = executor4.execute("""{"action":"artist","artist_name":"https://www.pixiv.net/users/21848"}""")
        assertEquals(PixivErrorCode.INVALID_ARGUMENT.name, JSONObject(urlRes1.content).getString("code"))
        val urlRes2 = executor4.execute("""{"action":"artist","artist_name":"https://example.com/wlop"}""")
        assertEquals(PixivErrorCode.INVALID_ARGUMENT.name, JSONObject(urlRes2.content).getString("code"))
        assertTrue(urlFake.fetchArtistIds.isEmpty())
    }
}
