package io.github.qilaiwing.eta.agent.manga

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class JmClientAccountMockServerTest {

    private lateinit var apiServer: MockWebServer
    private lateinit var backupApiServer: MockWebServer
    private lateinit var imageServer: MockWebServer

    private val fixedTs = 1764654000L
    private val validJpeg = byteArrayOf(
        0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(),
        0x00, 0x10, 0x4A, 0x46, 0x49, 0x46, 0x00, 0x01, 0x01, 0x00,
    )

    @Before
    fun setUp() {
        apiServer = MockWebServer()
        backupApiServer = MockWebServer()
        imageServer = MockWebServer()
        apiServer.start()
        backupApiServer.start()
        imageServer.start()
    }

    @After
    fun tearDown() {
        apiServer.shutdown()
        backupApiServer.shutdown()
        imageServer.shutdown()
    }

    private fun originOf(server: MockWebServer): String =
        server.url("/").toString().trimEnd('/')

    private fun encryptedEnvelope(innerJson: String): String {
        val enc = JmCrypto.encryptData(innerJson, fixedTs, JmCrypto.APP_DATA_SECRET)
        return JSONObject().put("code", 200).put("data", enc).toString()
    }

    private fun buildClient(
        includeBackup: Boolean = true,
    ): Pair<JmClient, JmCookieJar> {
        val trustedOrigins = buildSet {
            add(originOf(apiServer))
            if (includeBackup) add(originOf(backupApiServer))
        }
        val jar = JmCookieJar(
            isTrustedApiUrl = { url ->
                trustedOrigins.any { origin -> JmCookieJar.isTrustedApiUrl(url, origin) }
            },
        )
        val okHttp = OkHttpClient.Builder().cookieJar(jar).build()
        val apiDomains = if (includeBackup) {
            listOf(originOf(apiServer), originOf(backupApiServer))
        } else {
            listOf(originOf(apiServer))
        }
        val client = JmClient(
            httpClient = okHttp,
            apiPool = JmDomainPool(apiDomains),
            imagePool = JmDomainPool(listOf(originOf(imageServer))),
            timestampSecProvider = { fixedTs },
            cookieJar = jar,
        )
        return client to jar
    }

    @Test
    fun loginParsesProfileAndSetCookieFallbackAndProtectsImageHost() = runBlocking {
        var lastFavoriteCookie: String? = null
        var lastImageCookie: String? = null

        apiServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/login") -> {
                        val body = request.body.readUtf8()
                        assertTrue(body.contains("username=sensei"))
                        assertTrue(body.contains("password=my_secret_pw"))
                        val json = """
                            {
                              "uid":"12345",
                              "username":"sensei",
                              "level":6,
                              "level_name":"禁漫大师",
                              "coin":888,
                              "album_favorites":23,
                              "album_favorites_max":500,
                              "exp":4200,
                              "expPercent":68
                            }
                        """.trimIndent()
                        MockResponse()
                            .setResponseCode(200)
                            .addHeader("Set-Cookie", "AVS=cookie_from_header_777; Path=/")
                            .setBody(encryptedEnvelope(json))
                    }
                    path.startsWith("/favorite") -> {
                        lastFavoriteCookie = request.getHeader("Cookie")
                        val json = """
                            {
                              "total":"2",
                              "folder_list":[{"FID":"10","name":"精选","count":2}],
                              "list":[
                                {"id":"1494553","name":"测试漫画A","author":"画师甲","category":{"title":"同人"},"adddate":"2026-01-01"}
                              ]
                            }
                        """.trimIndent()
                        MockResponse().setResponseCode(200).setBody(encryptedEnvelope(json))
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        imageServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                lastImageCookie = request.getHeader("Cookie")
                return MockResponse().setResponseCode(200).setBody(Buffer().write(validJpeg))
            }
        }

        // 注意：apiServer 与 imageServer 都在 localhost，使用精确 origin（含端口）校验隔离
        val jar = JmCookieJar(
            isTrustedApiUrl = { url -> url.host == "trusted-only.invalid" },
        )
        assertFalse(jar.hasAuthenticatedSession())

        val (client, apiJar) = buildClient(includeBackup = false)
        val loginRes = client.login("sensei", "my_secret_pw")
        val account = loginRes.account
        val avs = loginRes.avs
        assertEquals("12345", account.uid)
        assertEquals("sensei", account.username)
        assertEquals(6, account.level)
        assertEquals(888, account.coin)
        assertEquals(23, account.albumFavorites)
        assertEquals(500, account.albumFavoritesMax)
        assertEquals("cookie_from_header_777", avs)
        assertEquals(originOf(apiServer), loginRes.domain)
        assertTrue(apiJar.hasAuthenticatedSession())

        val favPage = client.fetchFavorites(page = 1, folderId = "0", order = MangaFavoriteOrder.FAVORITED)
        assertTrue(lastFavoriteCookie.orEmpty().contains("AVS=cookie_from_header_777"))
        assertEquals(2, favPage.total)
        assertEquals(1, favPage.folders.size)
        assertEquals("10", favPage.folders.first().folderId)
        assertEquals("精选", favPage.folders.first().name)
        assertEquals(1, favPage.items.size)
        assertEquals("1494553", favPage.items.first().albumId)

        // 当图床 origin（不同端口）不在可信 API 域中时，下载封面绝不携带 AVS
        val coverBytes = client.fetchCoverImageBytes("1494553")
        assertTrue(coverBytes.isNotEmpty())
        assertNull(lastImageCookie)
    }

    @Test
    fun loginFailsImmediatelyOnRedirectAndNeverRetriesOn401() = runBlocking {
        val primaryCalls = AtomicInteger(0)
        val backupCalls = AtomicInteger(0)

        apiServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                primaryCalls.incrementAndGet()
                return MockResponse()
                    .setResponseCode(302)
                    .addHeader("Location", "${originOf(backupApiServer)}/steal")
            }
        }
        backupApiServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                backupCalls.incrementAndGet()
                return MockResponse().setResponseCode(200).setBody("""{"code":200}""")
            }
        }

        val (client, _) = buildClient(includeBackup = true)
        try {
            client.login("user1", "secret1")
            fail("Expected AUTH_ERROR on 302 redirect")
        } catch (e: MangaException) {
            assertEquals(MangaErrorCode.AUTH_ERROR, e.code)
        }
        assertEquals(1, primaryCalls.get())
        assertEquals(0, backupCalls.get())

        // 401 密码错误：也必须立即失败且不自动重试其他域名
        primaryCalls.set(0)
        backupCalls.set(0)
        apiServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                primaryCalls.incrementAndGet()
                return MockResponse().setResponseCode(401).setBody("""{"code":401,"errorMsg":"帳號或密碼錯誤"}""")
            }
        }
        try {
            client.login("user1", "wrong_pw")
            fail("Expected AUTH_ERROR on 401")
        } catch (e: MangaException) {
            assertEquals(MangaErrorCode.AUTH_ERROR, e.code)
            assertFalse(e.message.contains("wrong_pw"))
        }
        assertEquals(1, primaryCalls.get())
        assertEquals(0, backupCalls.get())
    }

    @Test
    fun singleMirrorAuthRejectionFailsOverToHealthyMirrorWithoutWipingCookie() = runBlocking {
        val primaryCalls = AtomicInteger(0)
        val backupCalls = AtomicInteger(0)

        // R1: 主镜像返回 401 或「請先登入」，客户端绝不清空 Cookie，直接切备用镜像成功
        apiServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                primaryCalls.incrementAndGet()
                val json = """{"code":200,"data":${JSONObject.quote(JmCrypto.encryptData("""{"msg":"請先登入"}""", fixedTs, JmCrypto.APP_DATA_SECRET))}}"""
                return MockResponse().setResponseCode(200).setBody(json)
            }
        }
        backupApiServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                backupCalls.incrementAndGet()
                assertTrue(request.getHeader("Cookie").orEmpty().contains("AVS=still_valid_avs"))
                val favJson = """{"total":"1","folder_list":[],"list":[{"id":"5001","name":"备用镜像作品","author":"A"}]}"""
                return MockResponse().setResponseCode(200).setBody(encryptedEnvelope(favJson))
            }
        }

        val (client, jar) = buildClient(includeBackup = true)
        jar.setAuthenticatedAvs("still_valid_avs")

        val fav = client.fetchFavorites()
        assertEquals(1, primaryCalls.get())
        assertEquals(1, backupCalls.get())
        assertEquals(1, fav.items.size)
        assertEquals("5001", fav.items.first().albumId)
        assertTrue("Cookie must remain intact after mirror failover", jar.hasAuthenticatedSession())
        assertEquals("still_valid_avs", jar.currentAuthenticatedAvs())
    }

    @Test
    fun allMirrorsRejectingAuthConfirmsWithLoginProbeWithoutWipingCookie() = runBlocking {
        val loginProbeCalls = AtomicInteger(0)
        apiServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.path.orEmpty().startsWith("/login")) {
                    loginProbeCalls.incrementAndGet()
                }
                return MockResponse().setResponseCode(401).setBody("""{"code":401,"errorMsg":"請先登入"}""")
            }
        }
        backupApiServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.path.orEmpty().startsWith("/login")) {
                    loginProbeCalls.incrementAndGet()
                }
                val json = """{"code":200,"data":${JSONObject.quote(JmCrypto.encryptData("""{"msg":"請先登入"}""", fixedTs, JmCrypto.APP_DATA_SECRET))}}"""
                return MockResponse().setResponseCode(200).setBody(json)
            }
        }

        val (client, jar) = buildClient(includeBackup = true)
        jar.setAuthenticatedAvs("maybe_expired_avs")

        try {
            client.fetchFavorites()
            fail("Expected AUTH_REQUIRED")
        } catch (e: MangaException) {
            assertEquals(MangaErrorCode.AUTH_REQUIRED, e.code)
        }
        // R1: 经过跨镜像 + POST /login 探针二次确认后才抛 AUTH_REQUIRED，且 JmClient 自身不静默清空 CookieJar
        assertTrue("Expected POST /login probe to run", loginProbeCalls.get() >= 1)
        assertTrue(jar.hasAuthenticatedSession())
        assertEquals("maybe_expired_avs", jar.currentAuthenticatedAvs())
    }

    @Test
    fun anonymousEndpointsNeverOverwriteAuthenticatedAvs() = runBlocking {
        apiServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/setting") -> MockResponse()
                        .setResponseCode(200)
                        .addHeader("Set-Cookie", "AVS=guest_override_attempt; Path=/")
                        .setBody(encryptedEnvelope("""{"img_host":"${originOf(imageServer)}","version":"1.8.0"}"""))
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val (client, jar) = buildClient(includeBackup = false)
        jar.setAuthenticatedAvs("real_user_avs_888")

        client.fetchSetting()
        assertEquals("real_user_avs_888", jar.currentAuthenticatedAvs())
        assertTrue(jar.hasAuthenticatedSession())
    }

    @Test
    fun loginFailsOverOnNonJsonWaf403AndPreservesWinningOrigin() = runBlocking {
        val primaryCalls = AtomicInteger(0)
        val backupCalls = AtomicInteger(0)

        // R8: 主镜像返回非 JSON HTML 403 WAF 页时应切换备用镜像并登录成功
        apiServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                primaryCalls.incrementAndGet()
                return MockResponse()
                    .setResponseCode(403)
                    .addHeader("Content-Type", "text/html")
                    .setBody("<html><body>Cloudflare Access Denied</body></html>")
            }
        }
        backupApiServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                backupCalls.incrementAndGet()
                val json = """{"uid":"777","username":"sensei","s":"backup_login_avs_999"}"""
                return MockResponse().setResponseCode(200).setBody(encryptedEnvelope(json))
            }
        }

        val (client, _) = buildClient(includeBackup = true)
        val res = client.login("sensei", "good_pw")
        assertEquals(1, primaryCalls.get())
        assertEquals(1, backupCalls.get())
        assertEquals("777", res.account.uid)
        assertEquals("backup_login_avs_999", res.avs)
        assertEquals(originOf(backupApiServer), res.domain)
    }

    @Test
    fun businessAuthRejectionWithHealthyOr503LoginProbeDoesNotReportAuthRequired() = runBlocking {
        val (client, jar) = buildClient(includeBackup = false)
        jar.setAuthenticatedAvs("probe_avs_1")
        var observedRotated: String? = null
        var probeMode = "alive"

        apiServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/favorite") ->
                        MockResponse().setResponseCode(401).setBody("""{"code":401,"errorMsg":"請先登入"}""")
                    path.startsWith("/login") -> when (probeMode) {
                        "alive" -> {
                            val json = """{"uid":"101","username":"sensei","coin":520,"s":"probe_avs_rotated_2"}"""
                            MockResponse().setResponseCode(200).setBody(encryptedEnvelope(json))
                        }
                        else -> MockResponse().setResponseCode(503).setBody("Service Unavailable")
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        // 1. 业务接口 401，但 /login 探针返回 200 且带回新 AVS -> 不抛 AUTH_REQUIRED，改为 DOMAIN_UNAVAILABLE 并回调新 AVS
        try {
            client.fetchFavorites(onAuthObserved = { _, rotated -> observedRotated = rotated })
            fail("Expected DOMAIN_UNAVAILABLE")
        } catch (e: MangaException) {
            assertEquals(MangaErrorCode.DOMAIN_UNAVAILABLE, e.code)
        }
        assertEquals("probe_avs_rotated_2", observedRotated)
        assertTrue(jar.hasAuthenticatedSession())

        // 2. 业务接口 401，但 /login 探针遭遇 503 抖动 -> 抛出非 AUTH_REQUIRED 异常，绝不误判过期
        probeMode = "503"
        try {
            client.fetchFavorites()
            fail("Expected non-auth MangaException")
        } catch (e: MangaException) {
            assertTrue("Expected non-AUTH_REQUIRED, got ${e.code}", e.code != MangaErrorCode.AUTH_REQUIRED)
        }
        assertTrue(jar.hasAuthenticatedSession())
    }

    @Test
    fun setFavoriteRollsBackOnUnexpectedToggleAndReportsMismatchWhenRollbackFails() = runBlocking {
        val callCount = AtomicInteger(0)
        apiServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val idx = callCount.incrementAndGet()
                val body = request.body.readUtf8()
                assertEquals("aid=422866", body)
                val responseType = if (idx == 1) "remove" else "add"
                val inner = """{"status":"ok","msg":"操作成功","type":"$responseType"}"""
                return MockResponse().setResponseCode(200).setBody(encryptedEnvelope(inner))
            }
        }

        val (client, jar) = buildClient(includeBackup = false)
        jar.setAuthenticatedAvs("live_avs")

        // 想要 add，但服务端第 1 次返回 remove（说明原本已收藏），客户端自动二次调用回滚为 add
        val res = client.setFavorite("422866", desiredAdded = true)
        assertEquals(2, callCount.get())
        assertTrue(res.alreadyInTargetState)
        assertEquals("add", res.appliedType)

        // 回滚失败时必须报 FAVORITE_STATE_MISMATCH
        callCount.set(0)
        apiServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val idx = callCount.incrementAndGet()
                return if (idx == 1) {
                    MockResponse().setResponseCode(200).setBody(
                        encryptedEnvelope("""{"status":"ok","msg":"已取消收藏","type":"remove"}"""),
                    )
                } else {
                    MockResponse().setResponseCode(500).setBody("server error")
                }
            }
        }
        try {
            client.setFavorite("422866", desiredAdded = true)
            fail("Expected FAVORITE_STATE_MISMATCH")
        } catch (e: MangaException) {
            assertEquals(MangaErrorCode.FAVORITE_STATE_MISMATCH, e.code)
        }
    }

    @Test
    fun folderCrudAndDailyCheckinUseExactJmProtocolParameters() = runBlocking {
        val recordedBodies = mutableListOf<String>()
        val recordedPaths = mutableListOf<String>()

        apiServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                val body = request.body.readUtf8()
                recordedPaths.add(path)
                if (body.isNotEmpty()) recordedBodies.add(body)
                return when {
                    path.startsWith("/favorite_folder") -> MockResponse().setResponseCode(200).setBody(
                        encryptedEnvelope("""{"status":"ok","msg":"完成"}"""),
                    )
                    path.startsWith("/daily?user_id=9988") -> MockResponse().setResponseCode(200).setBody(
                        encryptedEnvelope("""{"daily_id":"20261202"}"""),
                    )
                    path.startsWith("/daily_chk") -> MockResponse().setResponseCode(200).setBody(
                        encryptedEnvelope("""{"msg":"簽到成功 +10 金幣"}"""),
                    )
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val (client, jar) = buildClient(includeBackup = false)
        jar.setAuthenticatedAvs("live_avs")

        client.createFavoriteFolder("神作")
        client.moveFavoriteToFolder(albumId = "1494553", folderId = "10")
        client.deleteFavoriteFolder(folderId = "10")
        val chk = client.dailyCheckin(userId = "9988")

        assertFalse(chk.alreadyCheckedIn)
        assertTrue(chk.message.contains("簽到成功"))
        assertEquals("20261202", chk.dailyId)

        assertTrue(recordedBodies.any { it.contains("type=add") && it.contains("folder_name=") })
        assertTrue(recordedBodies.any { it == "type=move&folder_id=10&aid=1494553" })
        assertTrue(recordedBodies.any { it == "type=del&folder_id=10" })
        assertTrue(recordedBodies.any { it == "user_id=9988&daily_id=20261202" })
        assertTrue(recordedPaths.any { it == "/daily?user_id=9988" })
    }

    @Test
    fun createFavoriteFolderNeverRetriesBackupDomainOn502GatewayError() = runBlocking {
        val primaryCalls = AtomicInteger(0)
        val backupCalls = AtomicInteger(0)

        apiServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                primaryCalls.incrementAndGet()
                return MockResponse().setResponseCode(502).setBody("bad gateway")
            }
        }
        backupApiServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                backupCalls.incrementAndGet()
                return MockResponse().setResponseCode(200).setBody(
                    encryptedEnvelope("""{"status":"ok","msg":"完成"}"""),
                )
            }
        }

        val (client, jar) = buildClient(includeBackup = true)
        jar.setAuthenticatedAvs("live_avs")

        try {
            client.createFavoriteFolder("不该重复建的夹")
            fail("Expected HTTP_ERROR on 502")
        } catch (e: MangaException) {
            assertEquals(MangaErrorCode.HTTP_ERROR, e.code)
        }
        assertEquals(1, primaryCalls.get())
        assertEquals(0, backupCalls.get())
    }
}
