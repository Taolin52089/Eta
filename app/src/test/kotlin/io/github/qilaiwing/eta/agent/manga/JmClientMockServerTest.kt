package io.github.qilaiwing.eta.agent.manga

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class JmClientMockServerTest {

    private lateinit var primaryApi: MockWebServer
    private lateinit var backupApi: MockWebServer
    private lateinit var badImgHost: MockWebServer
    private lateinit var goodImgHost: MockWebServer

    private val fixedTs = 1764654000L
    private val validJpeg = byteArrayOf(
        0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(),
        0x00, 0x10, 0x4A, 0x46, 0x49, 0x46, 0x00, 0x01, 0x01, 0x00,
    )

    @Before
    fun setUp() {
        primaryApi = MockWebServer()
        backupApi = MockWebServer()
        badImgHost = MockWebServer()
        goodImgHost = MockWebServer()
        primaryApi.start()
        backupApi.start()
        badImgHost.start()
        goodImgHost.start()
    }

    @After
    fun tearDown() {
        primaryApi.shutdown()
        backupApi.shutdown()
        badImgHost.shutdown()
        goodImgHost.shutdown()
    }

    private fun encryptedEnvelope(innerJson: String): String =
        JSONObject()
            .put("code", 200)
            .put("data", JmCrypto.encryptData(innerJson, fixedTs, JmCrypto.APP_DATA_SECRET))
            .toString()

    @Test
    fun failoverFromFailingPrimaryToBackupAndSearchFallback() = runBlocking {
        // primaryApi 始终 500
        primaryApi.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse().setResponseCode(500).setBody("upstream down")
        }

        // backupApi 支持 /setting、/search 404 回退 /search/photos、/album、/chapter、/chapter_view_template
        val goodImgOrigin = goodImgHost.url("/").toString().trimEnd('/')
        backupApi.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/setting") -> MockResponse()
                        .setResponseCode(200)
                        .addHeader("Set-Cookie", "AVS=mock_session; Path=/")
                        .setBody(
                            encryptedEnvelope(
                                """{"img_host":"$goodImgOrigin","jm3_version":"2.1.14","base_url":"https://backup.local"}""",
                            ),
                        )

                    path.startsWith("/search?") -> MockResponse().setResponseCode(404).setBody("not found")
                    path.startsWith("/search/photos") -> MockResponse()
                        .setResponseCode(200)
                        .setBody(
                            encryptedEnvelope(
                                """{"search_query":"test","total":"1","content":[{"id":"1494553","author":"作者","name":"测试本","category":{"title":"同人"},"adddate":"2026-12-01"}]}""",
                            ),
                        )

                    path.startsWith("/album") -> MockResponse()
                        .setResponseCode(200)
                        .setBody(
                            encryptedEnvelope(
                                """{"id":"1494553","name":"测试本","author":["作者"],"tags":["全彩"],"description":"简介","total_photos":"2","series":[]}""",
                            ),
                        )

                    path.startsWith("/chapter_view_template") -> MockResponse()
                        .setResponseCode(200)
                        .setBody("<script>var scramble_id = 220980;</script>")

                    path.startsWith("/chapter") -> MockResponse()
                        .setResponseCode(200)
                        .setBody(
                            encryptedEnvelope(
                                """{"id":"1494553","name":"测试本","images":["00001.webp","00002.webp"],"addtime":"1764600000","series":[]}""",
                            ),
                        )

                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val client = JmClient(
            httpClient = OkHttpClient.Builder().cookieJar(JmCookieJar()).build(),
            apiPool = JmDomainPool(
                listOf(
                    primaryApi.url("/").toString().trimEnd('/'),
                    backupApi.url("/").toString().trimEnd('/'),
                ),
            ),
            imagePool = JmDomainPool(
                listOf(
                    badImgHost.url("/").toString().trimEnd('/'),
                    goodImgOrigin,
                ),
            ),
            timestampSecProvider = { fixedTs },
        )

        val testResult = client.testConnectivity()
        assertTrue(testResult.ok)
        assertEquals("2.1.14", testResult.serverVersion)

        val searchPage = client.search("test")
        assertEquals(1, searchPage.items.size)
        assertEquals("1494553", searchPage.items[0].albumId)

        val album = client.fetchAlbum("1494553")
        assertEquals("测试本", album.title)
        assertEquals(1, album.chapters.size)

        val chapter = client.fetchChapter("1494553", "1494553")
        assertEquals(220980, chapter.scrambleId)
        assertEquals(listOf("00001.webp", "00002.webp"), chapter.images)
    }

    @Test
    fun imageHostSkipsHtmlChallengeAndCoverFallsBackFrom3x4ToDefault() = runBlocking {
        // badImgHost 返回 HTML 伪装页
        badImgHost.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse().setResponseCode(200).setBody("<html>Access Denied</html>")
        }

        // goodImgHost：_3x4.jpg 返回 404，.jpg 返回真 JPEG
        goodImgHost.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return if (path.endsWith("_3x4.jpg")) {
                    MockResponse().setResponseCode(404)
                } else {
                    MockResponse().setResponseCode(200).setBody(Buffer().write(validJpeg))
                }
            }
        }

        val client = JmClient(
            httpClient = OkHttpClient.Builder().cookieJar(JmCookieJar()).build(),
            apiPool = JmDomainPool(listOf(primaryApi.url("/").toString().trimEnd('/'))),
            imagePool = JmDomainPool(
                listOf(
                    badImgHost.url("/").toString().trimEnd('/'),
                    goodImgHost.url("/").toString().trimEnd('/'),
                ),
            ),
            timestampSecProvider = { fixedTs },
        )

        // 先让 /setting 返回 404 不阻塞（best-effort）
        primaryApi.enqueue(MockResponse().setResponseCode(404))
        val cover = client.fetchCoverImageBytes("1494553")
        assertArrayEquals(validJpeg, cover)
    }

    @Test
    fun unauthorizedTriggersSettingRefreshAndRetriesOnce() = runBlocking {
        var albumHits = 0
        primaryApi.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/setting") -> MockResponse()
                        .setResponseCode(200)
                        .addHeader("Set-Cookie", "AVS=refreshed_cookie; Path=/")
                        .setBody(encryptedEnvelope("""{"jm3_version":"2.1.14"}"""))

                    path.startsWith("/album") -> {
                        albumHits++
                        if (albumHits == 1) {
                            MockResponse().setResponseCode(403).setBody("expired")
                        } else {
                            MockResponse()
                                .setResponseCode(200)
                                .setBody(
                                    encryptedEnvelope(
                                        """{"id":"999","name":"重试成功本","author":["甲"],"tags":[],"series":[]}""",
                                    ),
                                )
                        }
                    }

                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val client = JmClient(
            httpClient = OkHttpClient.Builder().cookieJar(JmCookieJar()).build(),
            apiPool = JmDomainPool(listOf(primaryApi.url("/").toString().trimEnd('/'))),
            imagePool = JmDomainPool(listOf(goodImgHost.url("/").toString().trimEnd('/'))),
            timestampSecProvider = { fixedTs },
        )

        val detail = client.fetchAlbum("999")
        assertEquals("重试成功本", detail.title)
        assertEquals(2, albumHits)
    }

    @Test
    fun browseAndScopedSearchSendExpectedQueryParams() = runBlocking {
        val recordedPaths = mutableListOf<String>()
        primaryApi.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                recordedPaths.add(path)
                return when {
                    path.startsWith("/setting") -> MockResponse()
                        .setResponseCode(200)
                        .setBody(encryptedEnvelope("""{"jm3_version":"2.1.14"}"""))

                    path.startsWith("/categories/filter") -> MockResponse()
                        .setResponseCode(200)
                        .setBody(
                            encryptedEnvelope(
                                """{"total":500,"content":[{"id":"501001","name":"周榜第一","author":"画师甲","category":{"title":"同人"},"category_sub":{"id":null,"title":null},"adddate":"2026-12-01"}]}""",
                            ),
                        )

                    path.startsWith("/search") -> MockResponse()
                        .setResponseCode(200)
                        .setBody(
                            encryptedEnvelope(
                                """{"total":"12","content":[{"id":"501002","name":"白子同人","author":"画师乙","category":{"title":"同人"},"category_sub":{"title":"汉化"}}]}""",
                            ),
                        )

                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val client = JmClient(
            httpClient = OkHttpClient.Builder().cookieJar(JmCookieJar()).build(),
            apiPool = JmDomainPool(listOf(primaryApi.url("/").toString().trimEnd('/'))),
            imagePool = JmDomainPool(listOf(goodImgHost.url("/").toString().trimEnd('/'))),
            timestampSecProvider = { fixedTs },
        )

        val browsePage = client.browse(
            category = MangaBrowseCategory.DOUJIN,
            timeRange = MangaTimeRange.WEEK,
            order = MangaSearchOrder.POPULAR,
            page = 2,
        )
        assertTrue(browsePage.isBrowse)
        assertEquals("501001", browsePage.items.first().albumId)
        assertTrue(recordedPaths.any { it == "/categories/filter?page=2&order=&c=doujin&o=mv_w" })

        val searchPage = client.search(
            query = "shiroko",
            order = MangaSearchOrder.SCORE,
            page = 1,
            scope = MangaSearchScope.CHARACTER,
        )
        assertEquals("character", searchPage.scope)
        assertEquals("501002", searchPage.items.first().albumId)
        assertTrue(
            recordedPaths.any {
                it.startsWith("/search?") &&
                    it.contains("o=tr") &&
                    it.contains("main_tag=4")
            },
        )
    }
}
