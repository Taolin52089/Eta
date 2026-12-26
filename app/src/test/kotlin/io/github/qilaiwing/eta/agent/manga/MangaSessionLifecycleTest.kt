package io.github.qilaiwing.eta.agent.manga

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.json.JSONObject
import org.junit.After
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

/**
 * 禁漫会话生命周期重设计回归测试：
 * - 冷启动 AES 加密恢复（AVS + 同源伴随 Cookie）与可信域注入；
 * - 单域 401 / 5xx / 网络故障不误删/误标过期；
 * - 仅权威域 + 跨可信域明确 JSON 拒绝才确认过期，且过期仅翻转状态、保留加密凭据，显式退出才清空；
 * - Set-Cookie 轮换 AVS 按 epoch 原子持久化；
 * - 自定义域不匹配时回退已验证可信域、注入 Cookie 并记录原因；
 * - 并发单飞（single-flight）、登出/换号期间在途校验不复活旧会话；
 * - 静默重验证 5 分钟成功节流 / 60 秒失败冷却。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class MangaSessionLifecycleTest {

    private class XorTestCipher(private val mask: Byte = 0x5A) : MangaSecretCipher {
        override fun encrypt(plaintext: ByteArray): ByteArray =
            ByteArray(plaintext.size) { i -> (plaintext[i].toInt() xor mask.toInt()).toByte() }

        override fun decrypt(ciphertext: ByteArray): ByteArray =
            ByteArray(ciphertext.size) { i -> (ciphertext[i].toInt() xor mask.toInt()).toByte() }
    }

    private lateinit var appContext: Application
    private lateinit var prefs: SharedPreferences
    private lateinit var serverA: MockWebServer
    private lateinit var serverB: MockWebServer
    private lateinit var imageServer: MockWebServer

    private val fixedTs = 1764654000L
    private val baseNow = 1_700_000_000_000L

    private data class TestEnv(
        val store: MangaAccountStore,
        val jar: JmCookieJar,
        val client: JmClient,
        val repo: MangaRepository,
        val clock: AtomicLong,
    )

    @Before
    fun setUp() {
        appContext = RuntimeEnvironment.getApplication()
        MangaConfigStore.resetForTesting(appContext)
        prefs = appContext.getSharedPreferences("eta_manga_secrets_lifecycle_test", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        serverA = MockWebServer()
        serverB = MockWebServer()
        imageServer = MockWebServer()
        serverA.start()
        serverB.start()
        imageServer.start()
    }

    @After
    fun tearDown() {
        runCatching { serverA.shutdown() }
        runCatching { serverB.shutdown() }
        runCatching { imageServer.shutdown() }
        MangaConfigStore.resetForTesting(appContext)
    }

    private fun originOf(server: MockWebServer): String =
        server.url("/").toString().trimEnd('/')

    private fun hostOf(origin: String): String =
        origin.removePrefix("https://")
            .removePrefix("http://")
            .substringBefore('/')
            .substringBefore(':')

    private fun encryptedEnvelope(innerJson: String): String {
        val enc = JmCrypto.encryptData(innerJson, fixedTs, JmCrypto.APP_DATA_SECRET)
        return JSONObject().put("code", 200).put("data", enc).toString()
    }

    private fun validLoginResponse(
        uid: String = "100",
        username: String = "Sensei",
        coin: Int = 500,
        rotatedAvs: String? = null,
        companions: List<Pair<String, String>> = emptyList(),
    ): MockResponse {
        val inner = JSONObject()
            .put("uid", uid)
            .put("username", username)
            .put("coin", coin)
            .toString()
        val response = MockResponse().setResponseCode(200).setBody(encryptedEnvelope(inner))
        rotatedAvs?.let { response.addHeader("Set-Cookie", "AVS=$it; Path=/; Max-Age=3600") }
        companions.forEach { (name, value) ->
            response.addHeader("Set-Cookie", "$name=$value; Path=/; Max-Age=3600")
        }
        return response
    }

    private fun jsonAuthRejected(): MockResponse =
        MockResponse().setResponseCode(401).setBody("""{"code":401,"errorMsg":"請先登入"}""")

    private fun favoritesResponse(): MockResponse =
        MockResponse().setResponseCode(200).setBody(
            encryptedEnvelope("""{"total":"0","folder_list":[],"list":[]}"""),
        )

    private fun buildEnv(
        trustedOrigins: List<String>,
        poolOrigins: List<String> = trustedOrigins,
        customConfigOrigin: String? = null,
        existingStore: MangaAccountStore? = null,
        clock: AtomicLong = AtomicLong(baseNow),
        cipher: MangaSecretCipher = XorTestCipher(),
    ): TestEnv {
        val trustCheck: (okhttp3.HttpUrl) -> Boolean = { url ->
            trustedOrigins.any { origin -> JmCookieJar.isTrustedApiUrl(url, origin) }
        }
        MangaConfigStore.update(appContext) {
            it.copy(customApiDomain = customConfigOrigin.orEmpty(), customImageHost = "")
        }
        val store = existingStore ?: MangaAccountStore(
            prefs = prefs,
            cipher = cipher,
            clockMs = { clock.get() },
            isTrustedApiUrl = trustCheck,
        )
        val jar = JmCookieJar(isTrustedApiUrl = trustCheck)
        val client = JmClient(
            httpClient = OkHttpClient.Builder().cookieJar(jar).build(),
            apiPool = JmDomainPool(poolOrigins),
            imagePool = JmDomainPool(listOf(originOf(imageServer))),
            timestampSecProvider = { fixedTs },
            cookieJar = jar,
        )
        val diskCache = MangaDiskCache(appContext)
        val repo = MangaRepository(
            context = appContext,
            client = client,
            diskCache = diskCache,
            pageLoader = MangaPageLoader(client, diskCache),
            coverLoader = MangaCoverLoader(client, diskCache),
            accountStore = store,
            cookieJar = jar,
            clockMs = { clock.get() },
        )
        return TestEnv(store = store, jar = jar, client = client, repo = repo, clock = clock)
    }

    // ---------------------------------------------------------------------
    // 纯策略单测
    // ---------------------------------------------------------------------

    @Test
    fun policyCandidateOriginsDeduplicatesFiltersUntrustedAndCaps() {
        val trusted = setOf(
            "https://a.example",
            "https://b.example",
            "https://c.example",
            "https://d.example",
            "https://e.example",
        )
        val candidates = MangaSessionPolicy.candidateOrigins(
            authoritativeOrigin = "https://a.example/",
            poolOrigins = listOf(
                "https://a.example",
                "https://evil.example",
                "https://b.example",
                "http://insecure.example",
                "https://c.example",
                "https://d.example",
                "https://e.example",
            ),
            isTrustedOrigin = { it in trusted },
        )
        assertEquals(
            listOf(
                "https://a.example",
                "https://b.example",
                "https://c.example",
                "https://d.example",
            ),
            candidates,
        )
    }

    @Test
    fun policyConfirmedExpiredRequiresExplicitServerRejectionAcrossTrustedDomains() {
        val auth = "https://a.example"
        // 单域明确拒绝（非权威域）不确认
        assertFalse(
            MangaSessionPolicy.isConfirmedExpired(
                authoritativeOrigin = auth,
                explicitRejectingOrigins = setOf("https://b.example"),
                inconclusiveCount = 0,
            ),
        )
        // 权威域明确拒绝且无其它噪音 -> 确认
        assertTrue(
            MangaSessionPolicy.isConfirmedExpired(
                authoritativeOrigin = auth,
                explicitRejectingOrigins = setOf(auth),
                inconclusiveCount = 0,
            ),
        )
        // 权威域拒绝 + 另一域网络/5xx 噪音 -> 不确认（避免网络抖动误杀）
        assertFalse(
            MangaSessionPolicy.isConfirmedExpired(
                authoritativeOrigin = auth,
                explicitRejectingOrigins = setOf(auth),
                inconclusiveCount = 1,
            ),
        )
        // 两个独立可信域一致明确拒绝 -> 确认（即使第三域噪音）
        assertTrue(
            MangaSessionPolicy.isConfirmedExpired(
                authoritativeOrigin = auth,
                explicitRejectingOrigins = setOf(auth, "https://b.example"),
                inconclusiveCount = 2,
            ),
        )
        // 非权威域 + 权威域都拒绝 -> 确认
        assertTrue(
            MangaSessionPolicy.isConfirmedExpired(
                authoritativeOrigin = auth,
                explicitRejectingOrigins = setOf("https://b.example", auth),
                inconclusiveCount = 1,
            ),
        )
        // 没有任何明确拒绝 -> 不确认
        assertFalse(
            MangaSessionPolicy.isConfirmedExpired(
                authoritativeOrigin = auth,
                explicitRejectingOrigins = emptySet(),
                inconclusiveCount = 3,
            ),
        )
    }

    @Test
    fun policyThrottleHonorsSuccessWindowFailureCooldownAndForce() {
        val now = 10_000_000L
        assertFalse(MangaSessionPolicy.isWithinThrottle(now, lastAttemptMs = 0L, lastSuccessMs = 0L, force = false))
        assertFalse(
            MangaSessionPolicy.isWithinThrottle(
                now,
                lastAttemptMs = now - 1_000L,
                lastSuccessMs = now - 1_000L,
                force = true,
            ),
        )
        assertTrue(
            MangaSessionPolicy.isWithinThrottle(
                now,
                lastAttemptMs = now - MangaSessionPolicy.VERIFY_THROTTLE_MS + 1L,
                lastSuccessMs = now - MangaSessionPolicy.VERIFY_THROTTLE_MS + 1L,
                force = false,
            ),
        )
        assertFalse(
            MangaSessionPolicy.isWithinThrottle(
                now,
                lastAttemptMs = now - MangaSessionPolicy.VERIFY_THROTTLE_MS,
                lastSuccessMs = now - MangaSessionPolicy.VERIFY_THROTTLE_MS,
                force = false,
            ),
        )
        // 上次尝试失败（lastSuccess < lastAttempt）走 60s 冷却
        assertTrue(
            MangaSessionPolicy.isWithinThrottle(
                now,
                lastAttemptMs = now - 30_000L,
                lastSuccessMs = now - 10 * 60_000L,
                force = false,
            ),
        )
        assertFalse(
            MangaSessionPolicy.isWithinThrottle(
                now,
                lastAttemptMs = now - MangaSessionPolicy.VERIFY_RETRY_COOLDOWN_MS,
                lastSuccessMs = now - 10 * 60_000L,
                force = false,
            ),
        )
    }

    // ---------------------------------------------------------------------
    // 冷启动恢复 + 可信域注入
    // ---------------------------------------------------------------------

    @Test
    fun coldStartRestoresEncryptedAvsAndCompanionCookiesAndInjectsIntoTrustedOrigin() = runBlocking {
        val originA = originOf(serverA)
        val clock = AtomicLong(baseNow)
        val cipher = XorTestCipher()
        val seedTrust: (okhttp3.HttpUrl) -> Boolean = { url -> JmCookieJar.isTrustedApiUrl(url, originA) }
        val seedStore = MangaAccountStore(
            prefs = prefs,
            cipher = cipher,
            clockMs = { clock.get() },
            isTrustedApiUrl = seedTrust,
        )
        seedStore.saveSession(
            account = MangaAccount(uid = "100", username = "ColdStart", coin = 321),
            avsCookie = "avs_cold_start_secret",
            apiOrigin = originA,
            companionCookies = listOf(
                MangaStoredCookie(
                    name = "shunt",
                    value = "cold_shunt_value",
                    domain = hostOf(originA),
                    expiresAt = System.currentTimeMillis() + 86_400_000L,
                    secure = false,
                    hostOnly = true,
                ),
            ),
        )
        // 明文凭据绝不落盘
        val rawVault = prefs.getString(MangaAccountStore.KEY_ACCOUNT_VAULT, null)
        assertNotNull(rawVault)
        assertFalse(rawVault!!.contains("avs_cold_start_secret"))
        assertFalse(rawVault.contains("cold_shunt_value"))

        var seenCookie: String? = null
        serverA.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                return when {
                    request.path.orEmpty().startsWith("/favorite") -> {
                        seenCookie = request.getHeader("Cookie")
                        favoritesResponse()
                    }
                    request.path.orEmpty().startsWith("/login") -> validLoginResponse(username = "ColdStart")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        // 模拟冷启动：新的 Store 实例从同一加密 Vault 解密恢复
        val coldStore = MangaAccountStore(
            prefs = prefs,
            cipher = cipher,
            clockMs = { clock.get() },
            isTrustedApiUrl = seedTrust,
        )
        val env = buildEnv(trustedOrigins = listOf(originA), existingStore = coldStore, clock = clock)
        val restored = coldStore.currentAccount()
        assertNotNull(restored)
        assertFalse(restored!!.expired)
        assertEquals("ColdStart", restored.username)
        assertEquals("avs_cold_start_secret", coldStore.currentAvsCookie())
        assertEquals(originA, coldStore.currentApiOrigin())
        assertEquals(listOf("shunt"), coldStore.currentCompanionCookies().map { it.name })

        env.repo.fetchFavorites()

        val cookieHeader = seenCookie.orEmpty()
        assertTrue("Expected AVS in Cookie header: $cookieHeader", cookieHeader.contains("avs_cold_start_secret"))
        assertTrue("Expected companion cookie: $cookieHeader", cookieHeader.contains("shunt=cold_shunt_value"))
        assertTrue(env.jar.hasAuthenticatedSession())
        assertFalse(coldStore.currentAccount()!!.expired)
    }

    // ---------------------------------------------------------------------
    // 不误删 / 不误标过期
    // ---------------------------------------------------------------------

    @Test
    fun business401WithInconclusiveProbeKeepsSessionAndEncryptedCredentials() = runBlocking {
        val originA = originOf(serverA)
        val clock = AtomicLong(baseNow)
        val env = buildEnv(trustedOrigins = listOf(originA), clock = clock)
        env.store.saveSession(
            account = MangaAccount(uid = "100", username = "KeepMe"),
            avsCookie = "avs_keep_me",
            apiOrigin = originA,
        )
        serverA.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                return when {
                    request.path.orEmpty().startsWith("/favorite") -> jsonAuthRejected()
                    // 会话探针返回 5xx：不可判定，绝不确认过期
                    request.path.orEmpty().startsWith("/login") -> MockResponse().setResponseCode(503).setBody("upstream down")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val failure = runCatching { env.repo.fetchFavorites() }.exceptionOrNull()
        assertNotNull("Expected failure on 401 + 503 probe", failure)
        val account = env.store.currentAccount()
        assertNotNull(account)
        assertFalse("Inconclusive verification must not mark session expired", account!!.expired)
        assertEquals("avs_keep_me", env.store.currentAvsCookie())
        assertNotNull(env.store.currentSession())
        assertNotNull(env.store.storedSessionSnapshot())
        assertNotNull(prefs.getString(MangaAccountStore.KEY_ACCOUNT_VAULT, null))
        assertTrue("In-memory AVS must remain injected", env.jar.hasAuthenticatedSession())
    }

    @Test
    fun server5xxAndNetworkErrorsNeverMarkExpiredOrDeleteCredentials() = runBlocking {
        val originA = originOf(serverA)
        val clock = AtomicLong(baseNow)
        val env = buildEnv(trustedOrigins = listOf(originA), clock = clock)
        env.store.saveSession(
            account = MangaAccount(uid = "100", username = "Stable"),
            avsCookie = "avs_stable_5xx",
            apiOrigin = originA,
        )
        var mode = "5xx"
        serverA.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                return if (mode == "5xx") {
                    MockResponse().setResponseCode(502).setBody("bad gateway")
                } else {
                    MockResponse().setResponseCode(200).setBody("ok")
                }
            }
        }
        // 5xx 故障
        assertTrue(runCatching { env.repo.fetchFavorites() }.isFailure)
        assertFalse(env.store.currentAccount()!!.expired)
        assertEquals("avs_stable_5xx", env.store.currentAvsCookie())
        assertNotNull(prefs.getString(MangaAccountStore.KEY_ACCOUNT_VAULT, null))

        // 网络中断：直接关闭服务
        mode = "ok"
        serverA.shutdown()
        val netFailure = runCatching { env.repo.fetchFavorites() }.exceptionOrNull()
        assertNotNull(netFailure)
        assertFalse(env.store.currentAccount()!!.expired)
        assertEquals("avs_stable_5xx", env.store.currentAvsCookie())
        assertNotNull(env.store.storedSessionSnapshot())
        assertTrue(env.jar.hasAuthenticatedSession())
    }

    @Test
    fun nonJson5xxAndRedirectBodiesAreInconclusiveAndNeverExpireSession() = runBlocking {
        val originA = originOf(serverA)
        val clock = AtomicLong(baseNow)
        val env = buildEnv(trustedOrigins = listOf(originA), clock = clock)
        env.store.saveSession(
            account = MangaAccount(uid = "100", username = "Stable"),
            avsCookie = "avs_stable_inconclusive",
            apiOrigin = originA,
        )
        val authLikeJson = """{"code":401,"errorMsg":"请先登录"}"""
        var response: MockResponse = MockResponse().setResponseCode(503).setBody(authLikeJson)
        val loginCalls = AtomicInteger(0)
        serverA.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.path.orEmpty().startsWith("/login")) loginCalls.incrementAndGet()
                return response
            }
        }

        val scenarios = listOf(
            "5xx-json-auth-like" to MockResponse().setResponseCode(503).setBody(authLikeJson),
            "5xx-json-msg-auth" to MockResponse().setResponseCode(502)
                .setBody("""{"msg":"请先登录","code":500}"""),
            "401-html-waf" to MockResponse().setResponseCode(401)
                .setHeader("Content-Type", "text/html").setBody("<html><body>WAF</body></html>"),
            "200-html-login-page" to MockResponse().setResponseCode(200)
                .setHeader("Content-Type", "text/html").setBody("<!DOCTYPE html><html>login</html>"),
            "302-json-auth-like" to MockResponse().setResponseCode(302)
                .setHeader("Location", "https://example.invalid/login")
                .setBody(authLikeJson),
            "200-empty-json" to MockResponse().setResponseCode(200).setBody("{}"),
            "200-json-missing-data" to MockResponse().setResponseCode(200)
                .setBody("""{"code":200,"errorMsg":"请先登录"}"""),
        )
        for ((name, mockResponse) in scenarios) {
            response = mockResponse
            val stored = env.store.storedSessionSnapshot()
            assertNotNull(name, stored)
            val verification = env.client.verifySession(stored!!)
            assertTrue(
                "$name must be Inconclusive but was $verification",
                verification is JmSessionVerification.Inconclusive,
            )
            val stillActive = env.repo.verifySessionNow(force = true)
            assertTrue("$name must not mark session expired", stillActive)
            assertFalse("$name must keep expired=false", env.store.currentAccount()!!.expired)
            assertEquals("$name must keep AVS", "avs_stable_inconclusive", env.store.currentAvsCookie())
            assertNotNull(
                "$name must keep encrypted vault",
                prefs.getString(MangaAccountStore.KEY_ACCOUNT_VAULT, null),
            )
        }
        assertTrue("Probe must have been attempted", loginCalls.get() >= scenarios.size)
    }

    @Test
    fun confirmedExpiredSessionRecoversThroughExplicitRelogin() = runBlocking {
        val originA = originOf(serverA)
        val clock = AtomicLong(baseNow)
        val env = buildEnv(trustedOrigins = listOf(originA), clock = clock)
        env.store.saveSession(
            account = MangaAccount(uid = "100", username = "ExpiredUser"),
            avsCookie = "avs_expired_old",
            apiOrigin = originA,
            companionCookies = listOf(
                MangaStoredCookie(
                    name = "shunt",
                    value = "old_shunt",
                    domain = hostOf(originA),
                    expiresAt = System.currentTimeMillis() + 86_400_000L,
                    secure = false,
                    hostOnly = true,
                ),
            ),
        )
        var acceptRelogin = false
        serverA.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                val body = request.body.readUtf8()
                return when {
                    path.startsWith("/login") && body.contains("username=ReloginUser") -> validLoginResponse(
                        uid = "300",
                        username = "ReloginUser",
                        rotatedAvs = "avs_relogin_new",
                        companions = listOf("shunt" to "new_shunt"),
                    )
                    path.startsWith("/login") && acceptRelogin -> validLoginResponse(
                        uid = "300",
                        username = "ReloginUser",
                        rotatedAvs = "avs_relogin_new",
                    )
                    path.startsWith("/login") -> MockResponse().setResponseCode(200)
                        .setBody("""{"code":401,"errorMsg":"请先登录"}""")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        // 1) 权威域 HTTP 200 JSON 明确未登录 -> ConfirmedExpired，仅翻转状态并保留加密 Vault
        assertFalse(env.repo.verifySessionNow(force = true))
        assertTrue(env.store.currentAccount()!!.expired)
        assertNull(env.store.currentAvsCookie())
        val kept = env.store.storedSessionSnapshot()
        assertNotNull("Expired flag must retain encrypted vault for recovery", kept)
        assertEquals("avs_expired_old", kept!!.avsCookie)

        // 2) 重新登录恢复：新 AVS/伴随 Cookie 落盘，expired 复位，CookieJar 同步
        val relogged = env.repo.login("ReloginUser", "pw_new")
        assertFalse(relogged.expired)
        assertFalse(env.store.currentAccount()!!.expired)
        assertEquals("300", env.store.currentAccount()!!.uid)
        assertEquals("avs_relogin_new", env.store.currentAvsCookie())
        assertEquals("avs_relogin_new", env.jar.currentAuthenticatedAvs())
        val recovered = env.store.storedSessionSnapshot()
        assertNotNull(recovered)
        assertEquals("avs_relogin_new", recovered!!.avsCookie)
        assertEquals(listOf("new_shunt"), recovered.companionCookies.map { it.value })
        assertEquals(listOf("new_shunt"), env.store.currentCompanionCookies().map { it.value })

        // 3) 登录后受控校验直接 Valid，无需再次登录
        acceptRelogin = true
        assertTrue(env.repo.verifySessionNow(force = true))
        assertFalse(env.store.currentAccount()!!.expired)
        assertEquals("avs_relogin_new", env.store.currentAvsCookie())
    }

    @Test
    fun authoritativeExplicitRejectionMarksExpiredButRetainsVaultUntilExplicitLogout() = runBlocking {
        val originA = originOf(serverA)
        val clock = AtomicLong(baseNow)
        val env = buildEnv(trustedOrigins = listOf(originA), clock = clock)
        env.store.saveSession(
            account = MangaAccount(uid = "100", username = "Rejected"),
            avsCookie = "avs_rejected_but_kept",
            apiOrigin = originA,
            companionCookies = listOf(
                MangaStoredCookie(
                    name = "shunt",
                    value = "kept_shunt",
                    domain = hostOf(originA),
                    expiresAt = System.currentTimeMillis() + 86_400_000L,
                    secure = false,
                    hostOnly = true,
                ),
            ),
        )
        val loginCalls = AtomicInteger(0)
        serverA.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                return when {
                    request.path.orEmpty().startsWith("/favorite") -> jsonAuthRejected()
                    request.path.orEmpty().startsWith("/login") -> {
                        loginCalls.incrementAndGet()
                        jsonAuthRejected()
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val failure = runCatching { env.repo.fetchFavorites() }.exceptionOrNull()
        assertTrue(failure is MangaException)
        assertEquals(MangaErrorCode.AUTH_REQUIRED, (failure as MangaException).code)
        assertTrue("Server explicitly rejected on authoritative origin", loginCalls.get() >= 1)

        // 公开状态：已过期，业务侧不可再用
        val expiredAccount = env.store.currentAccount()
        assertNotNull(expiredAccount)
        assertTrue(expiredAccount!!.expired)
        assertNull(env.store.currentAvsCookie())
        assertNull(env.store.currentSession())
        assertFalse(env.jar.hasAuthenticatedSession())
        assertNotNull(env.repo.sessionNoticeFlow.value)

        // 但加密 Vault 中仍保留 AVS 与伴随 Cookie，可恢复，不物理删除
        val stored = env.store.storedSessionSnapshot()
        assertNotNull(stored)
        assertEquals("avs_rejected_but_kept", stored!!.avsCookie)
        assertEquals(originA, stored.apiOrigin)
        assertEquals(listOf("shunt"), stored.companionCookies.map { it.name })
        assertNotNull("Expired flag must keep encrypted vault on disk", prefs.getString(MangaAccountStore.KEY_ACCOUNT_VAULT, null))
        val reloaded = MangaAccountStore(
            prefs = prefs,
            cipher = XorTestCipher(),
            clockMs = { clock.get() },
            isTrustedApiUrl = { url -> JmCookieJar.isTrustedApiUrl(url, originA) },
        )
        assertTrue(reloaded.currentAccount()!!.expired)
        assertEquals("avs_rejected_but_kept", reloaded.storedSessionSnapshot()!!.avsCookie)

        // 显式退出才清空全部凭据（含加密 Vault）
        env.repo.logout()
        assertNull(env.store.currentAccount())
        assertNull(env.store.storedSessionSnapshot())
        assertNull(prefs.getString(MangaAccountStore.KEY_ACCOUNT_VAULT, null))
        assertFalse(env.jar.hasAuthenticatedSession())
    }

    @Test
    fun twoTrustedOriginsMustAgreeBeforeMarkingExpired() = runBlocking {
        val originA = originOf(serverA)
        val originB = originOf(serverB)
        val clock = AtomicLong(baseNow)
        val env = buildEnv(trustedOrigins = listOf(originA, originB), clock = clock)
        env.store.saveSession(
            account = MangaAccount(uid = "100", username = "DualDomain"),
            avsCookie = "avs_dual",
            apiOrigin = originA,
        )
        var bMode = "5xx"
        serverA.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = jsonAuthRejected()
        }
        serverB.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                return if (bMode == "5xx") {
                    MockResponse().setResponseCode(500).setBody("boom")
                } else {
                    jsonAuthRejected()
                }
            }
        }

        // 权威域明确拒绝，但第二域 5xx 不可判定 -> 不确认过期（会话保持有效）
        assertTrue(env.repo.verifySessionNow(force = true))
        assertFalse(env.store.currentAccount()!!.expired)
        assertEquals("avs_dual", env.store.currentAvsCookie())
        assertNotNull(env.store.currentSession())

        // 第二域也明确 JSON 拒绝 -> 确认过期（仍保留 Vault）
        bMode = "reject"
        assertFalse(env.repo.verifySessionNow(force = true))
        assertTrue(env.store.currentAccount()!!.expired)
        assertNull(env.store.currentSession())
        assertEquals("avs_dual", env.store.storedSessionSnapshot()!!.avsCookie)
    }

    // ---------------------------------------------------------------------
    // Set-Cookie 轮换持久化
    // ---------------------------------------------------------------------

    @Test
    fun setCookieRotationPersistsNewAvsAndCompanionsAcrossStoreReload() = runBlocking {
        val originA = originOf(serverA)
        val clock = AtomicLong(baseNow)
        val env = buildEnv(trustedOrigins = listOf(originA), clock = clock)
        env.store.saveSession(
            account = MangaAccount(uid = "100", username = "Rotator"),
            avsCookie = "avs_old",
            apiOrigin = originA,
        )
        var probeCookie: String? = null
        serverA.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.path.orEmpty().startsWith("/login")) {
                    probeCookie = request.getHeader("Cookie")
                    return validLoginResponse(
                        username = "Rotator",
                        coin = 777,
                        rotatedAvs = "avs_rotated_999",
                        companions = listOf("JM_ROUTE" to "route_new"),
                    )
                }
                return MockResponse().setResponseCode(404)
            }
        }

        assertTrue(env.repo.verifySessionNow(force = true))
        assertTrue(probeCookie.orEmpty().contains("AVS=avs_old"))
        assertEquals("avs_rotated_999", env.store.currentAvsCookie())
        assertEquals("avs_rotated_999", env.jar.currentAuthenticatedAvs())
        assertEquals(777, env.store.currentAccount()!!.coin)
        assertEquals(listOf("JM_ROUTE"), env.store.currentCompanionCookies().map { it.name })
        assertEquals("route_new", env.store.currentCompanionCookies().first().value)

        val rawVault = prefs.getString(MangaAccountStore.KEY_ACCOUNT_VAULT, null).orEmpty()
        assertFalse("Rotated AVS must never be stored in plaintext", rawVault.contains("avs_rotated_999"))
        assertFalse(rawVault.contains("avs_old"))

        // 冷启动重新解密后仍为轮换后的 AVS 与伴随 Cookie
        val reloaded = MangaAccountStore(
            prefs = prefs,
            cipher = XorTestCipher(),
            clockMs = { clock.get() },
            isTrustedApiUrl = { url -> JmCookieJar.isTrustedApiUrl(url, originA) },
        )
        assertEquals("avs_rotated_999", reloaded.currentAvsCookie())
        assertEquals(originA, reloaded.currentApiOrigin())
        assertEquals("route_new", reloaded.currentCompanionCookies().first().value)
    }

    @Test
    fun expiredSessionSilentlyRecoversWhenServerStillAcceptsVaultAvs() = runBlocking {
        val originA = originOf(serverA)
        val clock = AtomicLong(baseNow)
        val env = buildEnv(trustedOrigins = listOf(originA), clock = clock)
        env.store.saveSession(
            account = MangaAccount(uid = "100", username = "Recoverable"),
            avsCookie = "avs_recoverable",
            apiOrigin = originA,
        )
        env.store.markExpired()
        assertTrue(env.store.currentAccount()!!.expired)
        assertNull(env.store.currentSession())

        var probeCookie: String? = null
        serverA.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.path.orEmpty().startsWith("/login")) {
                    probeCookie = request.getHeader("Cookie")
                    return validLoginResponse(username = "Recoverable", coin = 999)
                }
                return MockResponse().setResponseCode(404)
            }
        }

        assertTrue(env.repo.verifySessionNow(force = true))
        assertFalse(env.store.currentAccount()!!.expired)
        assertEquals("avs_recoverable", env.store.currentAvsCookie())
        assertEquals("avs_recoverable", env.jar.currentAuthenticatedAvs())
        assertEquals(999, env.store.currentAccount()!!.coin)
        assertTrue(probeCookie.orEmpty().contains("AVS=avs_recoverable"))
        assertTrue(
            env.repo.sessionNoticeFlow.value.orEmpty().contains("恢复登录会话"),
        )
    }

    // ---------------------------------------------------------------------
    // 跨可信域回退与 Cookie 注入
    // ---------------------------------------------------------------------

    @Test
    fun customDomainMismatchFallsBackToVerifiedTrustedDomainAndInjectsCookies() = runBlocking {
        val originA = originOf(serverA)
        val originB = originOf(serverB)
        val clock = AtomicLong(baseNow)
        val env = buildEnv(
            trustedOrigins = listOf(originA, originB),
            poolOrigins = listOf(originA, originB),
            customConfigOrigin = originA,
            clock = clock,
        )
        env.store.saveSession(
            account = MangaAccount(uid = "100", username = "Fallback"),
            avsCookie = "avs_old_a",
            apiOrigin = originA,
            companionCookies = listOf(
                MangaStoredCookie(
                    name = "shunt",
                    value = "a_only_cookie",
                    domain = hostOf(originA),
                    expiresAt = System.currentTimeMillis() + 86_400_000L,
                    secure = false,
                    hostOnly = true,
                ),
            ),
        )
        val callsA = AtomicInteger(0)
        var favoriteCookieOnB: String? = null
        serverA.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                callsA.incrementAndGet()
                return jsonAuthRejected()
            }
        }
        serverB.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                return when {
                    request.path.orEmpty().startsWith("/login") -> validLoginResponse(
                        username = "Fallback",
                        rotatedAvs = "avs_on_b",
                        companions = listOf("shunt" to "b_cookie"),
                    )
                    request.path.orEmpty().startsWith("/favorite") -> {
                        favoriteCookieOnB = request.getHeader("Cookie")
                        favoritesResponse()
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        assertTrue(env.repo.verifySessionNow(force = true))

        // 会话恢复到已验证可信域 B，并记录原因
        assertFalse(env.store.currentAccount()!!.expired)
        assertEquals("avs_on_b", env.store.currentAvsCookie())
        assertEquals(originB, env.store.currentApiOrigin())
        assertEquals("avs_on_b", env.jar.currentAuthenticatedAvs())
        assertEquals("b_cookie", env.store.currentCompanionCookies().first().value)
        assertEquals(hostOf(originB), env.store.currentCompanionCookies().first().domain)
        val notice = env.repo.sessionNoticeFlow.value.orEmpty()
        assertTrue("Expected fallback notice mentioning $originB, got: $notice", notice.contains(originB))

        // 后续业务请求走已验证域 B，且注入新 AVS 与同源伴随 Cookie（不携带 A 的旧伴随 Cookie）
        val callsABeforeBusiness = callsA.get()
        env.repo.fetchFavorites()
        assertEquals("Business request should stay on verified domain B", callsABeforeBusiness, callsA.get())
        val cookieOnB = favoriteCookieOnB.orEmpty()
        assertTrue("Expected rotated AVS on B: $cookieOnB", cookieOnB.contains("AVS=avs_on_b"))
        assertTrue("Expected B companion cookie: $cookieOnB", cookieOnB.contains("shunt=b_cookie"))
        assertFalse("Old domain cookie must not leak to B: $cookieOnB", cookieOnB.contains("a_only_cookie"))
    }

    // ---------------------------------------------------------------------
    // 单飞 / 并发 epoch
    // ---------------------------------------------------------------------

    @Test
    fun concurrentForcedVerificationsAreSingleFlight() = runBlocking {
        val originA = originOf(serverA)
        val clock = AtomicLong(baseNow)
        val env = buildEnv(trustedOrigins = listOf(originA), clock = clock)
        env.store.saveSession(
            account = MangaAccount(uid = "100", username = "SingleFlight"),
            avsCookie = "avs_sf",
            apiOrigin = originA,
        )
        val requestStarted = CountDownLatch(1)
        val release = CountDownLatch(1)
        val loginCalls = AtomicInteger(0)
        serverA.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.path.orEmpty().startsWith("/login")) {
                    loginCalls.incrementAndGet()
                    requestStarted.countDown()
                    release.await(5, TimeUnit.SECONDS)
                    return validLoginResponse(username = "SingleFlight")
                }
                return MockResponse().setResponseCode(404)
            }
        }

        val jobs = List(3) { async(Dispatchers.IO) { env.repo.verifySessionNow(force = true) } }
        assertTrue(requestStarted.await(5, TimeUnit.SECONDS))
        // 给其余协程时间抵达 join 点
        Thread.sleep(150L)
        assertEquals("Concurrent verifications must merge into one probe", 1, loginCalls.get())
        release.countDown()
        assertTrue(jobs.awaitAll().all { it })
        assertEquals(1, loginCalls.get())
    }

    @Test
    fun logoutDuringInFlightVerificationPreventsSessionResurrection() = runBlocking {
        val originA = originOf(serverA)
        val clock = AtomicLong(baseNow)
        val env = buildEnv(trustedOrigins = listOf(originA), clock = clock)
        env.store.saveSession(
            account = MangaAccount(uid = "100", username = "OldAccount"),
            avsCookie = "avs_old_account",
            apiOrigin = originA,
        )
        val requestStarted = CountDownLatch(1)
        val release = CountDownLatch(1)
        serverA.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.path.orEmpty().startsWith("/login")) {
                    requestStarted.countDown()
                    release.await(5, TimeUnit.SECONDS)
                    return validLoginResponse(username = "OldAccount", rotatedAvs = "avs_stale_rotation")
                }
                return MockResponse().setResponseCode(404)
            }
        }

        val verifyJob = async(Dispatchers.IO) { env.repo.verifySessionNow(force = true) }
        assertTrue(requestStarted.await(5, TimeUnit.SECONDS))
        env.repo.logout()
        release.countDown()

        assertFalse(verifyJob.await())
        assertNull(env.store.currentAccount())
        assertNull(env.store.storedSessionSnapshot())
        assertNull(prefs.getString(MangaAccountStore.KEY_ACCOUNT_VAULT, null))
        assertFalse(env.jar.hasAuthenticatedSession())
    }

    @Test
    fun accountSwitchDuringInFlightVerificationDoesNotOverwriteNewSession() = runBlocking {
        val originA = originOf(serverA)
        val clock = AtomicLong(baseNow)
        val env = buildEnv(trustedOrigins = listOf(originA), clock = clock)
        env.store.saveSession(
            account = MangaAccount(uid = "100", username = "OldAccount"),
            avsCookie = "avs_old_account",
            apiOrigin = originA,
        )
        val probeStarted = CountDownLatch(1)
        val releaseProbe = CountDownLatch(1)
        serverA.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                val body = request.body.readUtf8()
                return when {
                    path.startsWith("/login") && body.contains("username=NewAccount") -> validLoginResponse(
                        uid = "200",
                        username = "NewAccount",
                        rotatedAvs = "avs_new_account",
                    )
                    path.startsWith("/login") -> {
                        probeStarted.countDown()
                        releaseProbe.await(5, TimeUnit.SECONDS)
                        validLoginResponse(
                            uid = "100",
                            username = "OldAccount",
                            rotatedAvs = "avs_old_rotated",
                        )
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val verifyJob = async(Dispatchers.IO) { env.repo.verifySessionNow(force = true) }
        assertTrue(probeStarted.await(5, TimeUnit.SECONDS))
        env.repo.login("NewAccount", "pw_new")
        releaseProbe.countDown()

        // 旧在途校验不得覆盖新账号；当前会话有效，因此返回 true
        assertTrue(verifyJob.await())
        val account = env.store.currentAccount()
        assertNotNull(account)
        assertEquals("200", account!!.uid)
        assertEquals("NewAccount", account.username)
        assertEquals("avs_new_account", env.store.currentAvsCookie())
        assertEquals("avs_new_account", env.jar.currentAuthenticatedAvs())
    }

    // ---------------------------------------------------------------------
    // 节流重验证
    // ---------------------------------------------------------------------

    @Test
    fun revalidationThrottlesForFiveMinutesAfterSuccess() = runBlocking {
        val originA = originOf(serverA)
        val clock = AtomicLong(baseNow)
        val env = buildEnv(trustedOrigins = listOf(originA), clock = clock)
        env.store.saveSession(
            account = MangaAccount(uid = "100", username = "Throttled"),
            avsCookie = "avs_throttle",
            apiOrigin = originA,
        )
        val loginCalls = AtomicInteger(0)
        serverA.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.path.orEmpty().startsWith("/login")) {
                    loginCalls.incrementAndGet()
                    return validLoginResponse(username = "Throttled")
                }
                return MockResponse().setResponseCode(404)
            }
        }

        assertTrue(env.repo.verifySessionNow(force = false))
        assertEquals(1, loginCalls.get())

        // 1 分钟后非强制校验被 5 分钟节流窗口拦截
        clock.addAndGet(60_000L)
        assertTrue(env.repo.verifySessionNow(force = false))
        assertEquals(1, loginCalls.get())

        // 超过 5 分钟窗口后重新校验
        clock.addAndGet(MangaSessionPolicy.VERIFY_THROTTLE_MS)
        assertTrue(env.repo.verifySessionNow(force = false))
        assertEquals(2, loginCalls.get())
    }

    @Test
    fun inconclusiveVerificationUsesSixtySecondRetryCooldown() = runBlocking {
        val originA = originOf(serverA)
        val clock = AtomicLong(baseNow)
        val env = buildEnv(trustedOrigins = listOf(originA), clock = clock)
        env.store.saveSession(
            account = MangaAccount(uid = "100", username = "CoolDown"),
            avsCookie = "avs_cooldown",
            apiOrigin = originA,
        )
        val loginCalls = AtomicInteger(0)
        serverA.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.path.orEmpty().startsWith("/login")) {
                    loginCalls.incrementAndGet()
                    return MockResponse().setResponseCode(500).setBody("upstream down")
                }
                return MockResponse().setResponseCode(404)
            }
        }

        // 不可判定失败：会话保持有效，进入 60 秒冷却
        assertTrue(env.repo.verifySessionNow(force = true))
        assertEquals(1, loginCalls.get())
        assertFalse(env.store.currentAccount()!!.expired)
        assertEquals("avs_cooldown", env.store.currentAvsCookie())

        clock.addAndGet(30_000L)
        assertTrue(env.repo.verifySessionNow(force = false))
        assertEquals("Within 60s cooldown, no new probe", 1, loginCalls.get())

        clock.addAndGet(31_000L)
        assertTrue(env.repo.verifySessionNow(force = false))
        assertEquals("After 60s cooldown, probe again", 2, loginCalls.get())
    }
}
