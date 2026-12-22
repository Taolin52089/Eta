package io.github.qilaiwing.eta.agent.pixiv

import android.app.Application
import android.content.Context
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class PixivClientMockServerTest {

    private lateinit var oauthServer: MockWebServer
    private lateinit var apiServer: MockWebServer
    private lateinit var imgServer: MockWebServer

    private val fixedNowMs = 1_765_000_000_000L
    private val validPng = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
        0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52,
    )

    private class PlainTestCipher : PixivSecretCipher {
        override fun encrypt(plaintext: ByteArray): ByteArray = plaintext.reversedArray()
        override fun decrypt(ciphertext: ByteArray): ByteArray = ciphertext.reversedArray()
    }

    @Before
    fun setUp() {
        oauthServer = MockWebServer().apply { start() }
        apiServer = MockWebServer().apply { start() }
        imgServer = MockWebServer().apply { start() }
    }

    @After
    fun tearDown() {
        runCatching { oauthServer.shutdown() }
        runCatching { apiServer.shutdown() }
        runCatching { imgServer.shutdown() }
    }

    private fun newAccountStore(name: String, isPremium: Boolean = false, withAccessToken: Boolean = true): PixivAccountStore {
        val prefs = RuntimeEnvironment.getApplication().getSharedPreferences(name, Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val store = PixivAccountStore(prefs = prefs, cipher = PlainTestCipher(), clockMs = { fixedNowMs })
        store.saveSession(
            account = PixivAccount(userId = "777", name = "Sensei", account = "sensei", isPremium = isPremium),
            refreshToken = "init_refresh_token",
            accessToken = if (withAccessToken) "init_access_token" else null,
            accessTokenExpiresAtMs = if (withAccessToken) fixedNowMs + 3_600_000L else 0L,
        )
        return store
    }

    private fun sampleIllustJson(
        id: String = "10001",
        title: String = "Starlight",
        xRestrict: Int = 0,
        aiType: Int = 1,
    ): String = """
        {
          "id": $id,
          "title": "$title",
          "type": "illust",
          "caption": "Hello<br />Pixiv",
          "page_count": 1,
          "total_bookmarks": 1234,
          "total_view": 5678,
          "create_date": "2026-12-01T10:00:00+09:00",
          "is_bookmarked": false,
          "x_restrict": $xRestrict,
          "illust_ai_type": $aiType,
          "width": 1200,
          "height": 1600,
          "user": { "id": 888, "name": "ArtistA", "account": "artist_a" },
          "tags": [ { "name": "オリジナル", "translated_name": "原创" } ],
          "image_urls": {
            "square_medium": "https://i.pximg.net/c/360x360/img-master/${id}_sq.jpg",
            "medium": "https://i.pximg.net/c/540x540/img-master/${id}_m.jpg",
            "large": "https://i.pximg.net/img-master/${id}_l.jpg"
          },
          "meta_single_page": {
            "original_image_url": "https://i.pximg.net/img-original/${id}_p0.png"
          }
        }
    """.trimIndent()

    @Test
    fun signsClientHashSingleFlightRefreshesOn401AndReplaysOnce() = runBlocking {
        val refreshCalls = AtomicInteger(0)
        val rankingCalls = AtomicInteger(0)

        oauthServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val clientTime = request.getHeader("X-Client-Time").orEmpty()
                val clientHash = request.getHeader("X-Client-Hash").orEmpty()
                assertEquals(PixivProtocol.clientHash(clientTime), clientHash)
                refreshCalls.incrementAndGet()
                return MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "access_token": "fresh_access_token",
                      "refresh_token": "fresh_refresh_token",
                      "expires_in": 3600,
                      "user": { "id": "777", "name": "Sensei", "account": "sensei", "is_premium": false }
                    }
                    """.trimIndent(),
                )
            }
        }

        apiServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                rankingCalls.incrementAndGet()
                val auth = request.getHeader("Authorization")
                if (auth == "Bearer init_access_token") {
                    return MockResponse().setResponseCode(401).setBody("""{"error":{"message":"invalid_token"}}""")
                }
                assertEquals("Bearer fresh_access_token", auth)
                return MockResponse().setResponseCode(200).setBody(
                    """{"illusts":[${sampleIllustJson("10001")}],"next_url":null}""",
                )
            }
        }

        val store = newAccountStore("test_client_401")
        val authApi = PixivAuthApi(
            httpClient = OkHttpClient(),
            oauthBaseUrl = oauthServer.url("/").toString(),
            clockMs = { fixedNowMs },
        )
        val authManager = PixivAuthManager(store, authApi, clockMs = { fixedNowMs })
        val client = PixivClient(
            httpClient = OkHttpClient(),
            authManager = authManager,
            apiBaseUrl = apiServer.url("/").toString(),
            clockMs = { fixedNowMs },
        )

        val results = listOf(
            async { client.fetchRanking(PixivRankingMode.DAY) },
            async { client.fetchRanking(PixivRankingMode.DAY) },
            async { client.fetchRanking(PixivRankingMode.DAY) },
        ).awaitAll()

        assertEquals(3, results.size)
        results.forEach { assertEquals("10001", it.items.first().id) }
        assertEquals("并发 401 必须单飞只刷新一次 token", 1, refreshCalls.get())
        assertTrue(rankingCalls.get() >= 4)
        assertEquals("fresh_refresh_token", store.currentRefreshToken())
    }

    @Test
    fun onlyExplicitInvalidGrantExpiresAccountOnRefreshFailure() = runBlocking {
        val store = newAccountStore("test_client_refresh_errors", withAccessToken = false)
        val authApi = PixivAuthApi(
            httpClient = OkHttpClient(),
            oauthBaseUrl = oauthServer.url("/").toString(),
            clockMs = { fixedNowMs },
        )
        val authManager = PixivAuthManager(store, authApi, clockMs = { fixedNowMs })
        val client = PixivClient(OkHttpClient(), authManager, apiServer.url("/").toString(), clockMs = { fixedNowMs })

        // 400 invalid_request / 401 非 invalid_grant / 403 WAF 等临时或非明确失效响应不得清账号
        val nonAuthResponses = listOf(
            MockResponse().setResponseCode(400).setBody("""{"error":"invalid_request"}"""),
            MockResponse().setResponseCode(401).setBody("""{"error":"unauthorized"}"""),
            MockResponse().setResponseCode(403).setBody("""{"error":"forbidden"}"""),
        )
        for (response in nonAuthResponses) {
            oauthServer.enqueue(response)
            val err = runCatching { client.fetchIllustDetail("10001") }.exceptionOrNull() as? PixivException
            assertNotNull(err)
            assertEquals(PixivErrorCode.HTTP_ERROR, err!!.code)
            assertFalse("非 invalid_grant 失败不得标记过期", store.currentAccount()!!.expired)
            assertEquals("init_refresh_token", store.currentRefreshToken())
        }

        // 仅明确的 invalid_grant 才标记过期并清除 refresh_token
        oauthServer.enqueue(
            MockResponse().setResponseCode(400).setBody("""{"errors":{"system":{"message":"invalid_grant"}}}"""),
        )
        val authErr = runCatching { client.fetchIllustDetail("10001") }.exceptionOrNull() as? PixivException
        assertNotNull(authErr)
        assertEquals(PixivErrorCode.AUTH_REQUIRED, authErr!!.code)
        assertTrue(store.currentAccount()!!.expired)
        assertNull(store.currentRefreshToken())
    }

    @Test
    fun cancelledRefreshStillPersistsRotatedToken() = runBlocking {
        val requestStarted = CountDownLatch(1)
        val releaseResponse = CountDownLatch(1)
        oauthServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requestStarted.countDown()
                releaseResponse.await(5, TimeUnit.SECONDS)
                return MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "access_token": "rotated_access_token",
                      "refresh_token": "rotated_refresh_token",
                      "expires_in": 3600,
                      "user": { "id": "777", "name": "Sensei", "account": "sensei", "is_premium": false }
                    }
                    """.trimIndent(),
                )
            }
        }
        val store = newAccountStore("test_client_refresh_cancel", withAccessToken = false)
        val authManager = PixivAuthManager(
            store,
            PixivAuthApi(OkHttpClient(), oauthServer.url("/").toString(), clockMs = { fixedNowMs }),
            clockMs = { fixedNowMs },
        )
        val job = launch(Dispatchers.Default) {
            runCatching { authManager.getValidAccessToken() }
        }
        assertTrue(requestStarted.await(5, TimeUnit.SECONDS))
        job.cancel()
        releaseResponse.countDown()
        job.join()
        withTimeout(5_000L) {
            while (store.currentRefreshToken() != "rotated_refresh_token") {
                delay(10L)
            }
        }
        assertEquals("rotated_refresh_token", store.currentRefreshToken())
        assertFalse(store.currentAccount()!!.expired)
        assertEquals("777", store.currentAccount()?.userId)
    }

    @Test
    fun refreshResponseWithoutUserPreservesStoredAccountIdentity() = runBlocking {
        oauthServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "access_token": "fresh_access_no_user",
                      "refresh_token": "fresh_refresh_no_user",
                      "expires_in": 3600
                    }
                    """.trimIndent(),
                )
        }
        apiServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse().setResponseCode(200).setBody(
                    """{"illusts":[${sampleIllustJson("10001")}],"next_url":null}""",
                )
        }
        val store = newAccountStore("test_client_refresh_no_user", withAccessToken = false)
        val authManager = PixivAuthManager(
            store,
            PixivAuthApi(OkHttpClient(), oauthServer.url("/").toString(), clockMs = { fixedNowMs }),
            clockMs = { fixedNowMs },
        )
        val client = PixivClient(OkHttpClient(), authManager, apiServer.url("/").toString(), clockMs = { fixedNowMs })
        val result = client.fetchRanking(PixivRankingMode.DAY)
        assertEquals("10001", result.items.first().id)
        assertEquals("777", store.currentAccount()?.userId)
        assertEquals("Sensei", store.currentAccount()?.name)
        assertEquals("sensei", store.currentAccount()?.account)
        assertEquals("fresh_refresh_no_user", store.currentRefreshToken())
    }

    @Test
    fun invalidGrantMarksAccountExpiredAnd429ThrowsRateLimitedWithoutRetry() = runBlocking {
        oauthServer.enqueue(
            MockResponse().setResponseCode(400).setBody("""{"errors":{"system":{"message":"invalid_grant"}}}"""),
        )
        val store = newAccountStore("test_client_invalid_grant", withAccessToken = false)
        val authManager = PixivAuthManager(
            store,
            PixivAuthApi(OkHttpClient(), oauthServer.url("/").toString(), clockMs = { fixedNowMs }),
            clockMs = { fixedNowMs },
        )
        val client = PixivClient(OkHttpClient(), authManager, apiServer.url("/").toString(), clockMs = { fixedNowMs })

        val authErr = runCatching { client.fetchIllustDetail("10001") }.exceptionOrNull() as? PixivException
        assertNotNull(authErr)
        assertEquals(PixivErrorCode.AUTH_REQUIRED, authErr!!.code)
        assertTrue(store.currentAccount()!!.expired)

        // 测试 429 直接抛 RATE_LIMITED 且不重试
        val store2 = newAccountStore("test_client_429")
        val apiCalls = AtomicInteger(0)
        apiServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                apiCalls.incrementAndGet()
                return MockResponse().setResponseCode(429).setBody("""{"error":{"message":"Rate Limit"}}""")
            }
        }
        val client2 = PixivClient(
            OkHttpClient(),
            PixivAuthManager(store2, PixivAuthApi(OkHttpClient(), oauthServer.url("/").toString()), clockMs = { fixedNowMs }),
            apiServer.url("/").toString(),
            clockMs = { fixedNowMs },
        )
        val rateErr = runCatching { client2.fetchIllustDetail("10001") }.exceptionOrNull() as? PixivException
        assertNotNull(rateErr)
        assertEquals(PixivErrorCode.RATE_LIMITED, rateErr!!.code)
        assertEquals(1, apiCalls.get())
    }

    @Test
    fun nonPremiumPopularSearchFallsBackToPopularPreviewWithUsersIriAndAiType() = runBlocking {
        var capturedPathAndQuery = ""
        apiServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                capturedPathAndQuery = request.path.orEmpty()
                return MockResponse().setResponseCode(200).setBody(
                    """{"illusts":[${sampleIllustJson("20002", "BlueSky", aiType = 1)},${sampleIllustJson("20003", "AiArt", aiType = 2)}],"next_url":null}""",
                )
            }
        }
        val store = newAccountStore("test_client_search", isPremium = false)
        val client = PixivClient(
            OkHttpClient(),
            PixivAuthManager(store, PixivAuthApi(OkHttpClient(), oauthServer.url("/").toString()), clockMs = { fixedNowMs }),
            apiServer.url("/").toString(),
            clockMs = { fixedNowMs },
        )

        // hideAi = true：发 search_ai_type=1 且客户端兜底过滤 illust_ai_type=2
        val res = client.searchIllust(
            word = "アリス",
            sort = PixivSearchSort.POPULAR_DESC,
            minBookmarks = 5000,
            hideAi = true,
            page = 1,
        )
        assertTrue(res.isPopularPreview)
        assertEquals(PixivSearchSort.POPULAR_DESC, res.effectiveSort)
        assertTrue(capturedPathAndQuery.startsWith("/v1/search/popular-preview/illust"))
        assertTrue(capturedPathAndQuery.contains("search_ai_type=1"))
        assertTrue(capturedPathAndQuery.contains("5000users"))
        assertEquals(1, res.items.size)
        assertEquals("20002", res.items.first().id)

        // hideAi = false 时必须发 search_ai_type=0 且保留 AI 作品
        val resWithAi = client.searchIllust(
            word = "test",
            sort = PixivSearchSort.DATE_DESC,
            hideAi = false,
            page = 1,
        )
        assertTrue(capturedPathAndQuery.startsWith("/v1/search/illust"))
        assertTrue(capturedPathAndQuery.contains("search_ai_type=0"))
        assertEquals(2, resWithAi.items.size)

        // 非会员请求 popular_desc 且 page > 1 时降级为 date_desc，并在 effectiveSort 与 note 中诚实标注
        val page2Res = client.searchIllust(
            word = "test",
            sort = PixivSearchSort.POPULAR_DESC,
            hideAi = true,
            page = 2,
        )
        assertTrue(capturedPathAndQuery.startsWith("/v1/search/illust"))
        assertTrue(capturedPathAndQuery.contains("sort=date_desc"))
        assertTrue(capturedPathAndQuery.contains("offset=30"))
        assertEquals(PixivSearchSort.DATE_DESC, page2Res.effectiveSort)
        assertTrue(page2Res.note.orEmpty().contains("date_desc"))
        assertEquals(1, page2Res.items.size)
    }

    @Test
    fun downloadImageSendsPixivRefererRejectsHtmlAndEnforcesSizeLimit() = runBlocking {
        var capturedReferer: String? = null
        val largePng = validPng + ByteArray(2048) { 0x11 }
        imgServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                capturedReferer = request.getHeader("Referer")
                return when (request.path) {
                    "/good.png" -> MockResponse().setResponseCode(200).setBody(Buffer().write(validPng))
                    "/large.png" -> MockResponse().setResponseCode(200).setBody(Buffer().write(largePng))
                    else -> MockResponse().setResponseCode(200).setBody("<html>403 Forbidden</html>")
                }
            }
        }

        val store = newAccountStore("test_client_img")
        val client = PixivClient(
            OkHttpClient(),
            PixivAuthManager(store, PixivAuthApi(OkHttpClient(), oauthServer.url("/").toString()), clockMs = { fixedNowMs }),
            apiServer.url("/").toString(),
            clockMs = { fixedNowMs },
        )

        val bytes = client.downloadImageBytes(imgServer.url("/good.png").toString())
        assertEquals(PixivProtocol.IMAGE_REFERER, capturedReferer)
        assertArrayEquals(validPng, bytes)

        val badErr = runCatching {
            client.downloadImageBytes(imgServer.url("/bad.html").toString())
        }.exceptionOrNull() as? PixivException
        assertNotNull(badErr)
        assertEquals(PixivErrorCode.PARSE_ERROR, badErr!!.code)

        val sizeErr = runCatching {
            client.downloadImageBytes(imgServer.url("/large.png").toString(), maxBytes = 512)
        }.exceptionOrNull() as? PixivException
        assertNotNull(sizeErr)
        assertEquals(PixivErrorCode.EXPORT_ERROR, sizeErr!!.code)
    }

    @Test
    fun searchUsersQueriesForAndroidAndParsesUserPreviewsSkippingMuted() = runBlocking {
        apiServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val url = request.requestUrl!!
                assertEquals("/v1/search/user", url.encodedPath)
                assertEquals("wlop", url.queryParameter("word"))
                assertEquals("for_android", url.queryParameter("filter"))
                return MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "user_previews": [
                        {
                          "user": { "id": 111, "name": "MutedUser", "account": "muted" },
                          "is_muted": true
                        },
                        {
                          "user": {
                            "id": 21848,
                            "name": "wlop",
                            "account": "wlop",
                            "comment": "Hello<br />Art",
                            "is_followed": true,
                            "profile_image_urls": { "medium": "https://i.pximg.net/user/21848.jpg" }
                          },
                          "is_muted": false
                        }
                      ]
                    }
                    """.trimIndent(),
                )
            }
        }

        val store = newAccountStore("test_user_search")
        val authApi = PixivAuthApi(httpClient = OkHttpClient(), oauthBaseUrl = oauthServer.url("/").toString(), clockMs = { fixedNowMs })
        val authManager = PixivAuthManager(store, authApi, clockMs = { fixedNowMs })
        val client = PixivClient(
            httpClient = OkHttpClient(),
            authManager = authManager,
            apiBaseUrl = apiServer.url("/").toString(),
            clockMs = { fixedNowMs },
        )

        val users = client.searchUsers("wlop")
        assertEquals(1, users.size)
        assertEquals("21848", users[0].userId)
        assertEquals("wlop", users[0].name)
        assertEquals("Hello\nArt", users[0].comment)
        assertTrue(users[0].isFollowed)
    }

    @Test
    fun thumbUrlPrefersMediumThenSquareThenLargeThenOriginalWhilePreviewStaysLarge() {
        val all = PixivImagePage(
            squareMediumUrl = "https://i.pximg.net/c/360/a.jpg",
            mediumUrl = "https://i.pximg.net/c/540/a.jpg",
            largeUrl = "https://i.pximg.net/img-master/a_l.jpg",
            originalUrl = "https://i.pximg.net/img-original/a.png",
        )
        assertEquals("https://i.pximg.net/c/540/a.jpg", all.thumbUrl())

        val noMedium = all.copy(mediumUrl = "")
        assertEquals("https://i.pximg.net/c/360/a.jpg", noMedium.thumbUrl())

        val onlyLargeAndOrig = all.copy(mediumUrl = "", squareMediumUrl = "")
        assertEquals("https://i.pximg.net/img-master/a_l.jpg", onlyLargeAndOrig.thumbUrl())

        val onlyOrig = all.copy(largeUrl = "", mediumUrl = "", squareMediumUrl = "")
        assertEquals("https://i.pximg.net/img-original/a.png", onlyOrig.thumbUrl())

        val illust = PixivIllust(id = "10001", pages = listOf(all))
        assertEquals("列表/牌堆缩略图应使用中等尺寸而不是 large", "https://i.pximg.net/c/540/a.jpg", illust.thumbUrl())
        assertEquals("单作品详情预览仍使用 large 大图", "https://i.pximg.net/img-master/a_l.jpg", illust.previewUrl())
    }

    @Test
    fun cancellingApiRequestCancelsInFlightCallInsteadOfWaitingForSlowResponse() = runBlocking {
        val requestStarted = CountDownLatch(1)
        val releaseServer = CountDownLatch(1)
        apiServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requestStarted.countDown()
                releaseServer.await(5, TimeUnit.SECONDS)
                return MockResponse().setResponseCode(200).setBody("""{"illusts":[],"next_url":null}""")
            }
        }
        val store = newAccountStore("test_client_cancel_api")
        val authManager = PixivAuthManager(
            store,
            PixivAuthApi(OkHttpClient(), oauthServer.url("/").toString(), clockMs = { fixedNowMs }),
            clockMs = { fixedNowMs },
        )
        val client = PixivClient(
            httpClient = OkHttpClient.Builder().readTimeout(30, TimeUnit.SECONDS).build(),
            authManager = authManager,
            apiBaseUrl = apiServer.url("/").toString(),
            clockMs = { fixedNowMs },
        )
        val job = launch(Dispatchers.Default) {
            runCatching { client.fetchIllustDetail("10001") }
        }
        try {
            assertTrue("请求应已到达 MockServer", requestStarted.await(3, TimeUnit.SECONDS))
            withTimeout(1_500L) {
                job.cancel()
                job.join()
            }
            assertTrue("协程取消后不应继续等待慢响应", job.isCancelled)
        } finally {
            releaseServer.countDown()
        }
    }

    @Test
    fun cancellingAuthTokenRequestCancelsInFlightCallInsteadOfWaitingForSlowResponse() = runBlocking {
        val requestStarted = CountDownLatch(1)
        val releaseServer = CountDownLatch(1)
        oauthServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requestStarted.countDown()
                releaseServer.await(5, TimeUnit.SECONDS)
                return MockResponse().setResponseCode(200).setBody(
                    """{"access_token":"a","refresh_token":"r","expires_in":3600}""",
                )
            }
        }
        val authApi = PixivAuthApi(
            httpClient = OkHttpClient.Builder().readTimeout(30, TimeUnit.SECONDS).build(),
            oauthBaseUrl = oauthServer.url("/").toString(),
            clockMs = { fixedNowMs },
        )
        val job = launch(Dispatchers.Default) {
            runCatching { authApi.refreshToken("init_refresh_token") }
        }
        try {
            assertTrue("认证请求应已到达 MockServer", requestStarted.await(3, TimeUnit.SECONDS))
            withTimeout(1_500L) {
                job.cancel()
                job.join()
            }
            assertTrue("协程取消后认证请求不应继续等待慢响应", job.isCancelled)
        } finally {
            releaseServer.countDown()
        }
    }

    @Test
    fun second401ClearsAccessTokenWithoutClearingRefreshTokenOrMarkingExpired() = runBlocking {
        val refreshCalls = AtomicInteger(0)
        val apiCalls = AtomicInteger(0)
        oauthServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                refreshCalls.incrementAndGet()
                return MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "access_token": "fresh_access_token",
                      "refresh_token": "rotated_refresh_token",
                      "expires_in": 3600,
                      "user": { "id": "777", "name": "Sensei", "account": "sensei", "is_premium": false }
                    }
                    """.trimIndent(),
                )
            }
        }
        apiServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                apiCalls.incrementAndGet()
                return MockResponse().setResponseCode(401).setBody("""{"error":{"message":"invalid_token"}}""")
            }
        }
        val store = newAccountStore("test_client_second_401")
        val authManager = PixivAuthManager(
            store,
            PixivAuthApi(OkHttpClient(), oauthServer.url("/").toString(), clockMs = { fixedNowMs }),
            clockMs = { fixedNowMs },
        )
        val client = PixivClient(
            OkHttpClient(),
            authManager,
            apiServer.url("/").toString(),
            clockMs = { fixedNowMs },
        )

        val firstErr = runCatching { client.fetchIllustDetail("10001") }.exceptionOrNull() as? PixivException
        assertNotNull(firstErr)
        assertEquals(PixivErrorCode.AUTH_REQUIRED, firstErr!!.code)
        assertEquals(401, firstErr.httpStatus)
        assertEquals("首次请求只应触发一次单飞刷新并重放一次", 1, refreshCalls.get())
        assertEquals(2, apiCalls.get())
        assertFalse("二次 401 不得误清 refresh_token 或标记账号过期", store.currentAccount()!!.expired)
        assertEquals("rotated_refresh_token", store.currentRefreshToken())
        assertNull("二次 401 后必须清除坏 access_token", store.currentAccessToken())

        // 后续请求不得继续复用坏 access_token；仍只做有界刷新与重放，不无限刷新、不丢 refresh_token
        val secondErr = runCatching { client.fetchIllustDetail("10001") }.exceptionOrNull() as? PixivException
        assertNotNull(secondErr)
        assertEquals(PixivErrorCode.AUTH_REQUIRED, secondErr!!.code)
        assertFalse(store.currentAccount()!!.expired)
        assertEquals("rotated_refresh_token", store.currentRefreshToken())
        assertNull(store.currentAccessToken())
        assertTrue("后续请求刷新次数必须有界", refreshCalls.get() in 2..3)
        assertEquals(4, apiCalls.get())
    }
}
