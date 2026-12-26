package io.github.qilaiwing.eta.agent.manga

import android.app.Application
import android.content.Context
import java.security.ProviderException
import java.util.Base64
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class MangaAccountStoreTest {

    private class XorTestCipher(private val mask: Byte = 0x5A) : MangaSecretCipher {
        var failDecrypt: Boolean = false
        var decryptException: (() -> Throwable)? = null

        override fun encrypt(plaintext: ByteArray): ByteArray =
            ByteArray(plaintext.size) { i -> (plaintext[i].toInt() xor mask.toInt()).toByte() }

        override fun decrypt(ciphertext: ByteArray): ByteArray {
            decryptException?.let { throw it() }
            if (failDecrypt) throw IllegalStateException("Keystore key invalidated")
            return ByteArray(ciphertext.size) { i -> (ciphertext[i].toInt() xor mask.toInt()).toByte() }
        }
    }

    private lateinit var prefs: android.content.SharedPreferences

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication()
        MangaConfigStore.resetForTesting(context)
        prefs = context.getSharedPreferences("eta_manga_secrets_test", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
    }

    @After
    fun tearDown() {
        MangaConfigStore.resetForTesting(RuntimeEnvironment.getApplication())
    }

    @Test
    fun saveSessionEncryptsVaultAndExcludesCookieFromPublicAccount() {
        val cipher = XorTestCipher()
        val store = MangaAccountStore(prefs = prefs, cipher = cipher, clockMs = { 1_700_000_000_000L })

        val saved = store.saveSession(
            account = MangaAccount(
                uid = "10086",
                username = "SenseiReader",
                level = 5,
                levelName = "Lv5",
                coin = 250,
                albumFavorites = 12,
                albumFavoritesMax = 200,
                exp = 1234L,
                expPercent = 45,
            ),
            avsCookie = "secret_avs_token_999",
        )

        assertEquals("10086", saved.uid)
        assertEquals("SenseiReader", saved.username)
        assertFalse(saved.expired)
        assertEquals("secret_avs_token_999", store.currentAvsCookie())

        // SharedPreferences 中绝不能出现明文 AVS 或明文用户名
        val rawStored = prefs.getString(MangaAccountStore.KEY_ACCOUNT_VAULT, null)
        assertNotNull(rawStored)
        assertFalse(rawStored!!.contains("secret_avs_token_999"))
        assertFalse(rawStored.contains("SenseiReader"))

        // 公开数据类不得暴露敏感字段
        val publicString = saved.toString()
        assertFalse(publicString.contains("secret_avs_token_999"))
        assertFalse(publicString.contains("avs", ignoreCase = true))

        // 重新实例化 Store 后能正确解密恢复
        val reloaded = MangaAccountStore(prefs = prefs, cipher = cipher)
        val restored = reloaded.currentAccount()
        assertNotNull(restored)
        assertEquals("10086", restored!!.uid)
        assertEquals(250, restored.coin)
        assertEquals("secret_avs_token_999", reloaded.currentAvsCookie())
    }

    @Test
    fun markExpiredHidesAvsPubliclyWhileRetainingEncryptedVaultForRecovery() {
        val cipher = XorTestCipher()
        val store = MangaAccountStore(prefs = prefs, cipher = cipher, clockMs = { 1_700_000_000_000L })
        store.saveSession(
            account = MangaAccount(uid = "42", username = "AronaFan"),
            avsCookie = "avs_live_123",
        )

        store.markExpired()

        val acc = store.currentAccount()
        assertNotNull(acc)
        assertTrue(acc!!.expired)
        assertEquals("AronaFan", acc.username)
        // 公开业务视图立即失效，但加密 Vault 保留 AVS 以便受控验证后恢复，仅显式 clear() 才物理删除
        assertNull(store.currentAvsCookie())
        val retained = store.storedSessionSnapshot()
        assertNotNull(retained)
        assertEquals("avs_live_123", retained!!.avsCookie)
        assertNotNull(prefs.getString(MangaAccountStore.KEY_ACCOUNT_VAULT, null))

        val reloaded = MangaAccountStore(prefs = prefs, cipher = cipher)
        assertTrue(reloaded.currentAccount()!!.expired)
        assertNull(reloaded.currentAvsCookie())
        assertEquals("avs_live_123", reloaded.storedSessionSnapshot()!!.avsCookie)
    }

    @Test
    fun corruptedCiphertextOrDecryptionFailureSafelyClearsVault() {
        val cipher = XorTestCipher()
        val store = MangaAccountStore(prefs = prefs, cipher = cipher)
        store.saveSession(
            account = MangaAccount(uid = "7", username = "TestUser"),
            avsCookie = "avs_abc",
        )

        cipher.failDecrypt = true
        val failingStore = MangaAccountStore(prefs = prefs, cipher = cipher)
        assertNull(failingStore.currentAccount())
        assertNull(failingStore.currentAvsCookie())
        assertNull(prefs.getString(MangaAccountStore.KEY_ACCOUNT_VAULT, null))

        // 写入非法 Base64 垃圾数据也应安全回落
        prefs.edit().putString(MangaAccountStore.KEY_ACCOUNT_VAULT, "!!!not-base64!!!").commit()
        cipher.failDecrypt = false
        val corruptedStore = MangaAccountStore(prefs = prefs, cipher = cipher)
        assertNull(corruptedStore.currentAccount())
        assertNull(prefs.getString(MangaAccountStore.KEY_ACCOUNT_VAULT, null))
    }

    @Test
    fun clearRemovesStoredVaultAndUpdatesFlow() {
        val cipher = XorTestCipher()
        val store = MangaAccountStore(prefs = prefs, cipher = cipher)
        store.saveSession(
            account = MangaAccount(uid = "99", username = "Demo"),
            avsCookie = "avs_xyz",
        )
        assertNotNull(store.accountFlow.value)

        store.clear()

        assertNull(store.currentAccount())
        assertNull(store.currentAvsCookie())
        assertNull(store.accountFlow.value)
        assertNull(prefs.getString(MangaAccountStore.KEY_ACCOUNT_VAULT, null))
    }

    @Test
    fun saveSessionIfEpochRejectsStaleWriteAfterLogoutOrSessionSwitch() {
        val cipher = XorTestCipher()
        val store = MangaAccountStore(prefs = prefs, cipher = cipher)
        store.saveSession(MangaAccount(uid = "1", username = "OldUser"), "old_avs")
        val epochBeforeLogout = store.currentEpoch()

        // 模拟登出导致 epoch 递增
        store.clear()
        assertTrue(store.currentEpoch() > epochBeforeLogout)

        // 过期的 epoch 尝试写回必须被拒绝
        val accepted = store.saveSessionIfEpoch(
            expectedEpoch = epochBeforeLogout,
            account = MangaAccount(uid = "1", username = "OldUser", coin = 999),
            avsCookie = "stale_avs",
        )
        assertFalse(accepted)
        assertNull(store.currentAccount())
        assertNull(store.currentAvsCookie())
    }

    @Test
    fun concurrentLogoutDuringInFlightRefreshPreventsSessionResurrection() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        MangaConfigStore.resetForTesting(context)
        val server = MockWebServer()
        val requestStarted = CountDownLatch(1)
        val releaseResponse = CountDownLatch(1)
        val fixedTs = 1764654000L

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requestStarted.countDown()
                releaseResponse.await(5, TimeUnit.SECONDS)
                val inner = """{"uid":"100","username":"Sensei","coin":500,"s":"refreshed_avs_999"}"""
                val enc = JmCrypto.encryptData(inner, fixedTs, JmCrypto.APP_DATA_SECRET)
                return MockResponse()
                    .setResponseCode(200)
                    .setBody(JSONObject().put("code", 200).put("data", enc).toString())
            }
        }
        server.start()
        try {
            val origin = server.url("/").toString().trimEnd('/')
            MangaConfigStore.update(context) { it.copy(customApiDomain = origin) }
            val cipher = XorTestCipher()
            val store = MangaAccountStore(prefs = prefs, cipher = cipher)
            val jar = JmCookieJar(isTrustedApiUrl = { url -> JmCookieJar.isTrustedApiUrl(url, origin) })
            store.saveSession(MangaAccount(uid = "100", username = "Sensei"), "initial_avs")
            jar.setAuthenticatedAvs("initial_avs")

            val client = JmClient(
                httpClient = OkHttpClient.Builder().cookieJar(jar).build(),
                apiPool = JmDomainPool(listOf(origin)),
                imagePool = JmDomainPool(listOf(origin)),
                timestampSecProvider = { fixedTs },
                cookieJar = jar,
            )
            val diskCache = MangaDiskCache(context)
            val repo = MangaRepository(
                context = context,
                client = client,
                diskCache = diskCache,
                pageLoader = MangaPageLoader(client, diskCache),
                coverLoader = MangaCoverLoader(client, diskCache),
                accountStore = store,
                cookieJar = jar,
            )

            val refreshDeferred = async(Dispatchers.IO) {
                runCatching { repo.refreshAccount() }
            }
            assertTrue("refreshAccount should reach server", requestStarted.await(5, TimeUnit.SECONDS))

            // 并发登出（在 refreshAccount 返回之前）
            repo.logout()
            releaseResponse.countDown()

            val refreshResult = refreshDeferred.await()
            assertTrue("Expected failure when logout happened during in-flight refreshAccount", refreshResult.isFailure)
            val err = refreshResult.exceptionOrNull() as? MangaException
            assertNotNull("Expected MangaException", err)
            assertEquals(MangaErrorCode.AUTH_REQUIRED, err!!.code)

            // 账号与 CookieJar 必须严格保持已登出态，绝不复活
            assertNull(store.currentAccount())
            assertNull(store.currentAvsCookie())
            assertFalse(jar.hasAuthenticatedSession())
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun confirmActionStoreSurvivesCallerScopeCancellationAndDeduplicatesSubmit() = runBlocking {
        val repoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val store = MangaConfirmActionStore(scope = repoScope)
        val started = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        val executions = AtomicInteger(0)

        try {
            // 模拟卡片所属短生命周期协程：点击后立刻离屏被取消
            val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            val submitJob = uiScope.launch {
                store.submit("msg-confirm-1") {
                    executions.incrementAndGet()
                    started.complete(Unit)
                    gate.await()
                    "已取消收藏"
                }
            }
            started.await()
            assertEquals(ConfirmExecutionState.Executing, store.stateFor("msg-confirm-1"))

            // 执行中重复点击应被去重忽略
            assertNull(store.submit("msg-confirm-1") { "duplicate" })

            // 销毁 UI 作用域（模拟 LazyColumn 滚出屏幕）
            submitJob.join()
            uiScope.cancel()

            // 放行仓库级任务，等待完成
            gate.complete(Unit)
            val deadline = System.currentTimeMillis() + 3000L
            while (store.stateFor("msg-confirm-1") is ConfirmExecutionState.Executing &&
                System.currentTimeMillis() < deadline
            ) {
                Thread.sleep(20L)
            }

            val finalState = store.stateFor("msg-confirm-1")
            assertTrue("Expected Succeeded, got $finalState", finalState is ConfirmExecutionState.Succeeded)
            assertEquals("已取消收藏", (finalState as ConfirmExecutionState.Succeeded).message)
            assertEquals(1, executions.get())

            // 已完成后再次点击也不应重复执行
            assertNull(store.submit("msg-confirm-1") { "again" })
        } finally {
            repoScope.cancel()
        }
    }

    @Test
    fun epochGuardedUpdateAvsAndMarkExpiredAndAtomicSnapshotWorkCorrectly() {
        var nowMs = 1_700_000_000_000L
        val cipher = XorTestCipher()
        val originA = JmDomains.DEFAULT_API_DOMAINS[0]
        val originB = JmDomains.DEFAULT_API_DOMAINS[1]
        val hostA = originA.removePrefix("https://")
        val hostB = originB.removePrefix("https://")
        val store = MangaAccountStore(prefs = prefs, cipher = cipher, clockMs = { nowMs })
        val companionsA = listOf(
            MangaStoredCookie(
                name = "shunt",
                value = "2",
                domain = hostA,
                expiresAt = nowMs + 60_000L,
            ),
            // 不可信域和超长 value 必须在第二道闸落盘前被过滤掉
            MangaStoredCookie(
                name = "evil_leak",
                value = "bad",
                domain = "evil.invalid",
                expiresAt = nowMs + 60_000L,
            ),
            MangaStoredCookie(
                name = "too_long",
                value = "x".repeat(JmCookieJar.MAX_COOKIE_VALUE_LENGTH + 10),
                domain = hostA,
                expiresAt = nowMs + 60_000L,
            ),
        )

        // 非法 apiOrigin 必须被第二道闸清空为 ""
        store.saveSession(
            account = MangaAccount(uid = "199", username = "InvalidOriginUser"),
            avsCookie = "avs_tmp",
            apiOrigin = "https://untrusted.evil.example",
            companionCookies = companionsA,
        )
        assertEquals("", store.currentApiOrigin())

        store.saveSession(
            account = MangaAccount(uid = "200", username = "UserA"),
            avsCookie = "avs_v1",
            apiOrigin = originA,
            companionCookies = companionsA,
        )
        val snap1 = store.currentSession()
        assertNotNull(snap1)
        assertEquals("avs_v1", snap1!!.avsCookie)
        assertEquals(originA, snap1.apiOrigin)
        assertEquals(listOf("shunt"), snap1.companionCookies.map { it.name })

        // R2: updateAvsIfEpoch 轮换 AVS 且严格不递增 epoch
        nowMs += 5_000L
        val companionsB = listOf(
            MangaStoredCookie(
                name = "JM_ROUTE",
                value = "b1",
                domain = hostB,
                expiresAt = nowMs + 60_000L,
            ),
        )
        assertTrue(
            store.updateAvsIfEpoch(
                expectedEpoch = snap1.epoch,
                newAvs = "avs_v2",
                apiOrigin = originB,
                companionCookies = companionsB,
            ),
        )
        val snap2 = store.currentSession()
        assertNotNull(snap2)
        assertEquals(snap1.epoch, snap2!!.epoch)
        assertEquals("avs_v2", snap2.avsCookie)
        assertEquals(originB, snap2.apiOrigin)
        assertEquals(listOf("JM_ROUTE"), snap2.companionCookies.map { it.name })

        // 模拟重新登录新账号，epoch 递增；旧 epoch 的 markExpiredIfEpoch 绝不能误杀新会话
        store.saveSession(
            account = MangaAccount(uid = "201", username = "UserB"),
            avsCookie = "avs_new_user",
            apiOrigin = originA,
            companionCookies = listOf(
                MangaStoredCookie(name = "shunt", value = "3", domain = hostA, expiresAt = nowMs + 60_000L),
            ),
        )
        val newSnap = store.currentSession()!!
        assertTrue(newSnap.epoch > snap1.epoch)
        assertFalse(store.markExpiredIfEpoch(snap1.epoch))
        assertEquals("avs_new_user", store.currentAvsCookie())
        assertFalse(store.currentAccount()!!.expired)

        // 匹配当前 epoch 的 markExpiredIfEpoch 正常生效：公开业务视图失效并递增 epoch，
        // 但加密 Vault 内保留 AVS/apiOrigin/伴随 Cookie 供受控验证恢复
        assertTrue(store.markExpiredIfEpoch(newSnap.epoch))
        assertTrue(store.currentAccount()!!.expired)
        assertEquals("", store.currentApiOrigin())
        assertTrue(store.currentCompanionCookies().isEmpty())
        assertNull(store.currentSession())
        assertTrue(store.currentEpoch() > newSnap.epoch)
        val retainedSnapshot = store.storedSessionSnapshot()
        assertNotNull(retainedSnapshot)
        assertEquals("avs_new_user", retainedSnapshot!!.avsCookie)
        assertEquals(originA, retainedSnapshot.apiOrigin)
        assertEquals(listOf("shunt"), retainedSnapshot.companionCookies.map { it.name })

        // 已过期后再次 markExpiredIfEpoch(currentEpoch) 返回 false（避免重复清理）
        assertFalse(store.markExpiredIfEpoch(store.currentEpoch()))
    }

    @Test
    fun transientKeystoreFailurePreservesVaultAndRecoversOnRetry() {
        val cipher = XorTestCipher()
        val pinnedOrigin = JmDomains.DEFAULT_API_DOMAINS.first()
        val store = MangaAccountStore(prefs = prefs, cipher = cipher)
        store.saveSession(
            account = MangaAccount(uid = "88", username = "TransientSafe"),
            avsCookie = "avs_keep_me",
            apiOrigin = pinnedOrigin,
        )

        // R6: 瞬态 Keystore ProviderException 时不得删除加密密文
        cipher.decryptException = { ProviderException("Keystore daemon temporarily unavailable") }
        val transientStore = MangaAccountStore(prefs = prefs, cipher = cipher)
        assertNull(transientStore.currentAccount())
        assertEquals(MangaVaultLoadFailure.TRANSIENT_KEYSTORE_ERROR, transientStore.lastLoadFailure)
        assertEquals(MangaVaultLoadFailure.TRANSIENT_KEYSTORE_ERROR, transientStore.loadFailureFlow.value)
        assertNotNull(
            "Encrypted vault must stay on disk for transient Keystore error",
            prefs.getString(MangaAccountStore.KEY_ACCOUNT_VAULT, null),
        )

        // Keystore 恢复后，retryReloadFromDisk 能够无缝找回原会话
        cipher.decryptException = null
        assertTrue(transientStore.retryReloadFromDisk())
        assertEquals(MangaVaultLoadFailure.NONE, transientStore.lastLoadFailure)
        assertEquals(MangaVaultLoadFailure.NONE, transientStore.loadFailureFlow.value)
        assertEquals("TransientSafe", transientStore.currentAccount()?.username)
        assertEquals("avs_keep_me", transientStore.currentAvsCookie())
        assertEquals(pinnedOrigin, transientStore.currentApiOrigin())
    }

    @Test
    fun genericKeystoreExceptionPreservesVaultInsteadOfDeletingIt() {
        val cipher = XorTestCipher()
        val store = MangaAccountStore(prefs = prefs, cipher = cipher)
        store.saveSession(
            account = MangaAccount(uid = "88", username = "TransientSafe"),
            avsCookie = "avs_keep_generic",
        )

        cipher.decryptException = { java.security.KeyStoreException("Keystore temporarily unavailable") }
        val reopened = MangaAccountStore(prefs = prefs, cipher = cipher)
        assertNull(reopened.currentAccount())
        assertEquals(MangaVaultLoadFailure.TRANSIENT_KEYSTORE_ERROR, reopened.lastLoadFailure)
        assertNotNull(prefs.getString(MangaAccountStore.KEY_ACCOUNT_VAULT, null))

        cipher.decryptException = null
        assertTrue(reopened.retryReloadFromDisk())
        assertEquals("avs_keep_generic", reopened.currentAvsCookie())
    }

    @Test
    fun repositoryAutoRecoversTransientKeystoreFailureOnNextAuthenticatedCall() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        MangaConfigStore.resetForTesting(context)
        val server = MockWebServer()
        val fixedTs = 1764654000L
        var seenCookie: String? = null
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                seenCookie = request.getHeader("Cookie")
                val favJson = """{"total":"0","folder_list":[],"list":[]}"""
                val enc = JmCrypto.encryptData(favJson, fixedTs, JmCrypto.APP_DATA_SECRET)
                return MockResponse().setResponseCode(200)
                    .setBody(JSONObject().put("code", 200).put("data", enc).toString())
            }
        }
        server.start()
        try {
            val origin = server.url("/").toString().trimEnd('/')
            MangaConfigStore.update(context) { it.copy(customApiDomain = origin) }
            val cipher = XorTestCipher()
            val trustCheck: (okhttp3.HttpUrl) -> Boolean = { url -> JmCookieJar.isTrustedApiUrl(url, origin) }
            val seedStore = MangaAccountStore(prefs = prefs, cipher = cipher, isTrustedApiUrl = trustCheck)
            seedStore.saveSession(
                account = MangaAccount(uid = "66", username = "AutoRecover"),
                avsCookie = "avs_auto_recover",
                apiOrigin = origin,
            )
            cipher.decryptException = { ProviderException("Keystore temporarily unavailable") }
            val store = MangaAccountStore(prefs = prefs, cipher = cipher, isTrustedApiUrl = trustCheck)
            val jar = JmCookieJar(isTrustedApiUrl = trustCheck)
            val client = JmClient(
                httpClient = OkHttpClient.Builder().cookieJar(jar).build(),
                apiPool = JmDomainPool(listOf(origin)),
                imagePool = JmDomainPool(listOf(origin)),
                timestampSecProvider = { fixedTs },
                cookieJar = jar,
            )
            val diskCache = MangaDiskCache(context)
            val repo = MangaRepository(
                context = context,
                client = client,
                diskCache = diskCache,
                pageLoader = MangaPageLoader(client, diskCache),
                coverLoader = MangaCoverLoader(client, diskCache),
                accountStore = store,
                cookieJar = jar,
            )

            // Keystore 暂时不可用时不能删库，后续调用失败但不标记过期
            assertTrue(runCatching { repo.fetchFavorites() }.isFailure)
            assertEquals(MangaVaultLoadFailure.TRANSIENT_KEYSTORE_ERROR, store.lastLoadFailure)
            assertNotNull(prefs.getString(MangaAccountStore.KEY_ACCOUNT_VAULT, null))

            // Keystore 恢复后下一次认证调用自动重试恢复并正常携带 AVS
            cipher.decryptException = null
            repo.fetchFavorites()
            assertEquals(MangaVaultLoadFailure.NONE, store.lastLoadFailure)
            assertEquals("avs_auto_recover", store.currentAvsCookie())
            assertTrue(seenCookie.orEmpty().contains("AVS=avs_auto_recover"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun concurrentResponsesCannotOverwriteNewerRotatedAvsWithStaleCookie() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        MangaConfigStore.resetForTesting(context)
        val server = MockWebServer()
        val fixedTs = 1764654000L
        val page1Started = CountDownLatch(1)
        val releasePage1 = CountDownLatch(1)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                if (path.startsWith("/favorite")) {
                    val page = request.requestUrl?.queryParameter("page") ?: "1"
                    if (page == "1") {
                        page1Started.countDown()
                        releasePage1.await(5, TimeUnit.SECONDS)
                    }
                    val avs = if (page == "1") "avs_stale_old" else "avs_newer_rotated"
                    val favJson = """{"total":"0","folder_list":[],"list":[]}"""
                    val enc = JmCrypto.encryptData(favJson, fixedTs, JmCrypto.APP_DATA_SECRET)
                    return MockResponse().setResponseCode(200)
                        .addHeader("Set-Cookie", "AVS=$avs; Path=/")
                        .setBody(JSONObject().put("code", 200).put("data", enc).toString())
                }
                return MockResponse().setResponseCode(404)
            }
        }
        server.start()
        try {
            val origin = server.url("/").toString().trimEnd('/')
            MangaConfigStore.update(context) { it.copy(customApiDomain = origin) }
            val trustCheck: (okhttp3.HttpUrl) -> Boolean = { url -> JmCookieJar.isTrustedApiUrl(url, origin) }
            val store = MangaAccountStore(prefs = prefs, cipher = XorTestCipher(), isTrustedApiUrl = trustCheck)
            val jar = JmCookieJar(isTrustedApiUrl = trustCheck)
            store.saveSession(
                account = MangaAccount(uid = "100", username = "Sensei"),
                avsCookie = "avs_initial",
                apiOrigin = origin,
            )
            jar.setAuthenticatedAvs("avs_initial")
            val client = JmClient(
                httpClient = OkHttpClient.Builder().cookieJar(jar).build(),
                apiPool = JmDomainPool(listOf(origin)),
                imagePool = JmDomainPool(listOf(origin)),
                timestampSecProvider = { fixedTs },
                cookieJar = jar,
            )
            val diskCache = MangaDiskCache(context)
            val repo = MangaRepository(
                context = context,
                client = client,
                diskCache = diskCache,
                pageLoader = MangaPageLoader(client, diskCache),
                coverLoader = MangaCoverLoader(client, diskCache),
                accountStore = store,
                cookieJar = jar,
            )

            val slowPage1 = async(Dispatchers.IO) { repo.fetchFavorites(page = 1) }
            assertTrue(page1Started.await(5, TimeUnit.SECONDS))
            repo.fetchFavorites(page = 2)
            assertEquals("avs_newer_rotated", store.currentAvsCookie())
            assertEquals("avs_newer_rotated", jar.currentAuthenticatedAvs())

            releasePage1.countDown()
            slowPage1.await()
            assertEquals("avs_newer_rotated", store.currentAvsCookie())
            assertEquals("avs_newer_rotated", jar.currentAuthenticatedAvs())
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun legacyVaultJsonWithoutOriginOrCompanionFieldsDeserializesCleanly() {
        val cipher = XorTestCipher()
        // 模拟老版本升级前落盘的真实 JSON（完全不含 apiOrigin 与 companionCookies 字段）
        val legacyJson = """{"uid":"4242","username":"LegacySensei","level":5,"levelName":"老司机","coin":120,"albumFavorites":10,"albumFavoritesMax":200,"exp":5000,"expPercent":50,"expired":false,"updatedAt":1700000000000,"avsCookie":"legacy_avs_token_999"}"""
        val encrypted = cipher.encrypt(legacyJson.toByteArray(Charsets.UTF_8))
        val encoded = Base64.getEncoder().encodeToString(encrypted)
        prefs.edit().putString(MangaAccountStore.KEY_ACCOUNT_VAULT, encoded).commit()

        val store = MangaAccountStore(prefs = prefs, cipher = cipher)
        val session = store.currentSession()
        assertNotNull(session)
        assertEquals("4242", session!!.account.uid)
        assertEquals("LegacySensei", session.account.username)
        assertEquals(5, session.account.level)
        assertEquals("legacy_avs_token_999", session.avsCookie)
        assertEquals("", session.apiOrigin)
        assertTrue(session.companionCookies.isEmpty())
        assertEquals(MangaVaultLoadFailure.NONE, store.lastLoadFailure)
    }

    @Test
    fun accountSwitchLoginDoesNotLeakPreviousAccountCompanionCookies() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        MangaConfigStore.resetForTesting(context)
        val server = MockWebServer()
        val fixedTs = 1764654000L
        var lastFavCookieHeader: String? = null
        val loginCookieHeaders = mutableListOf<String?>()

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                val body = request.body.readUtf8()
                return when {
                    path.startsWith("/login") -> {
                        loginCookieHeaders.add(request.getHeader("Cookie"))
                        if (body.contains("username=userA")) {
                            val inner = """{"uid":"1001","username":"userA","s":"avs_account_a"}"""
                            val enc = JmCrypto.encryptData(inner, fixedTs, JmCrypto.APP_DATA_SECRET)
                            MockResponse()
                                .setResponseCode(200)
                                .addHeader("Set-Cookie", "shunt=account_a_only; Path=/; Max-Age=3600")
                                .setBody(JSONObject().put("code", 200).put("data", enc).toString())
                        } else {
                            val inner = """{"uid":"2002","username":"userB","s":"avs_account_b"}"""
                            val enc = JmCrypto.encryptData(inner, fixedTs, JmCrypto.APP_DATA_SECRET)
                            MockResponse()
                                .setResponseCode(200)
                                .addHeader("Set-Cookie", "JM_ROUTE=account_b_only; Path=/; Max-Age=3600")
                                .setBody(JSONObject().put("code", 200).put("data", enc).toString())
                        }
                    }
                    path.startsWith("/favorite") -> {
                        lastFavCookieHeader = request.getHeader("Cookie")
                        val favJson = """{"total":"0","folder_list":[],"list":[]}"""
                        val enc = JmCrypto.encryptData(favJson, fixedTs, JmCrypto.APP_DATA_SECRET)
                        MockResponse().setResponseCode(200).setBody(JSONObject().put("code", 200).put("data", enc).toString())
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        try {
            val origin = server.url("/").toString().trimEnd('/')
            MangaConfigStore.update(context) { it.copy(customApiDomain = origin) }
            val cipher = XorTestCipher()
            val trustCheck: (okhttp3.HttpUrl) -> Boolean = { url -> JmCookieJar.isTrustedApiUrl(url, origin) }
            val store = MangaAccountStore(prefs = prefs, cipher = cipher, isTrustedApiUrl = trustCheck)
            val jar = JmCookieJar(isTrustedApiUrl = trustCheck)
            val client = JmClient(
                httpClient = OkHttpClient.Builder().cookieJar(jar).build(),
                apiPool = JmDomainPool(listOf(origin)),
                imagePool = JmDomainPool(listOf(origin)),
                timestampSecProvider = { fixedTs },
                cookieJar = jar,
            )
            val diskCache = MangaDiskCache(context)
            val repo = MangaRepository(
                context = context,
                client = client,
                diskCache = diskCache,
                pageLoader = MangaPageLoader(client, diskCache),
                coverLoader = MangaCoverLoader(client, diskCache),
                accountStore = store,
                cookieJar = jar,
            )

            // 1. 账号 A 登录，持久化并持有 shunt=account_a_only
            repo.login("userA", "passA")
            assertEquals(listOf("shunt"), store.currentCompanionCookies().map { it.name })
            assertEquals("account_a_only", store.currentCompanionCookies().first().value)

            // 2. 直接换号登录账号 B：请求中绝不携带账号 A 的旧 Cookie，登录后 Vault 和 CookieJar 也绝不残留 shunt=account_a_only
            repo.login("userB", "passB")
            assertNull("Switch login request must not send old account cookies", loginCookieHeaders.last())
            assertEquals("userB", store.currentAccount()?.username)
            assertEquals("avs_account_b", store.currentAvsCookie())
            assertEquals(listOf("JM_ROUTE"), store.currentCompanionCookies().map { it.name })
            assertEquals("account_b_only", store.currentCompanionCookies().first().value)
            assertEquals(listOf("JM_ROUTE"), jar.exportCompanionCookies(origin).map { it.name })

            // 3. 账号 B 发起认证请求时只带 avs_account_b 与 JM_ROUTE，不含 shunt
            repo.fetchFavorites()
            val sentCookie = lastFavCookieHeader.orEmpty()
            assertTrue("Expected AVS=avs_account_b in $sentCookie", sentCookie.contains("AVS=avs_account_b"))
            assertTrue("Expected JM_ROUTE=account_b_only in $sentCookie", sentCookie.contains("JM_ROUTE=account_b_only"))
            assertFalse("Old account cookie leaked into switched account request: $sentCookie", sentCookie.contains("account_a_only"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun confirmedExpirationClearsPreferredOriginCookiesAndMemoryCaches() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        MangaConfigStore.resetForTesting(context)
        val server = MockWebServer()
        val fixedTs = 1764654000L
        var expireNow = false

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/setting") -> {
                        val enc = JmCrypto.encryptData("""{"img_host":"${server.url("/").toString().trimEnd('/')}","version":"1.8.0"}""", fixedTs, JmCrypto.APP_DATA_SECRET)
                        MockResponse().setResponseCode(200).setBody(JSONObject().put("code", 200).put("data", enc).toString())
                    }
                    path.startsWith("/album") -> {
                        val albumJson = """{"id":"8888","name":"缓存作品","author":["画师A"],"tags":["测试"],"series":[]}"""
                        val enc = JmCrypto.encryptData(albumJson, fixedTs, JmCrypto.APP_DATA_SECRET)
                        MockResponse().setResponseCode(200).setBody(JSONObject().put("code", 200).put("data", enc).toString())
                    }
                    path.startsWith("/favorite") || path.startsWith("/login") -> {
                        if (expireNow) {
                            MockResponse().setResponseCode(401).setBody("""{"code":401,"errorMsg":"請先登入"}""")
                        } else {
                            val favJson = """{"total":"0","folder_list":[],"list":[]}"""
                            val enc = JmCrypto.encryptData(favJson, fixedTs, JmCrypto.APP_DATA_SECRET)
                            MockResponse().setResponseCode(200).setBody(JSONObject().put("code", 200).put("data", enc).toString())
                        }
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        try {
            val origin = server.url("/").toString().trimEnd('/')
            val fallbackDomain = "https://a-higher-success.example"
            val cipher = XorTestCipher()
            val trustCheck: (okhttp3.HttpUrl) -> Boolean = { url -> JmCookieJar.isTrustedApiUrl(url, origin) }
            val store = MangaAccountStore(prefs = prefs, cipher = cipher, isTrustedApiUrl = trustCheck)
            val jar = JmCookieJar(isTrustedApiUrl = trustCheck)
            val futureMs = System.currentTimeMillis() + 3_600_000L
            store.saveSession(
                account = MangaAccount(uid = "707", username = "ExpireTarget"),
                avsCookie = "avs_to_be_expired",
                apiOrigin = origin,
                companionCookies = listOf(
                    MangaStoredCookie(
                        name = "shunt",
                        value = "9",
                        domain = server.hostName,
                        secure = false,
                        expiresAt = futureMs,
                    ),
                ),
            )
            // 构造多域池：fallbackDomain 历史成功次数更高，origin 为 pinned dynamicPreferred
            val apiPool = JmDomainPool(listOf(fallbackDomain, origin))
            repeat(5) { apiPool.reportSuccess(fallbackDomain) }
            val client = JmClient(
                httpClient = OkHttpClient.Builder().cookieJar(jar).build(),
                apiPool = apiPool,
                imagePool = JmDomainPool(listOf(origin)),
                timestampSecProvider = { fixedTs },
                cookieJar = jar,
            )
            val diskCache = MangaDiskCache(context)
            val repo = MangaRepository(
                context = context,
                client = client,
                diskCache = diskCache,
                pageLoader = MangaPageLoader(client, diskCache),
                coverLoader = MangaCoverLoader(client, diskCache),
                accountStore = store,
                cookieJar = jar,
            )

            // 1. 先 pin 域、填充 albumMemoryCache 与 CookieJar 伴随 Cookie
            MangaConfigStore.update(context) { it.copy(customApiDomain = origin) }
            repo.fetchAlbum("8888")
            assertEquals(1 to 0, repo.cachedMetaCounts())
            // 清空 customApiDomain 以便观察 dynamicPreferred 在池中的排序变化
            MangaConfigStore.update(context) { it.copy(customApiDomain = "") }
            client.pinPreferredApiOrigin(origin)
            assertEquals(origin, apiPool.orderedCandidates().first())

            // 2. 触发确认过期（自定义域指向 mock server 以让 probe 命中确认 401）
            MangaConfigStore.update(context) { it.copy(customApiDomain = origin) }
            expireNow = true
            val res = runCatching { repo.fetchFavorites() }
            assertTrue(res.isFailure)

            // 3. 断言：账号标记过期但保留展示信息，apiOrigin/伴随 Cookie/CookieJar/dynamicPreferred/内存缓存全部清净
            assertTrue(store.currentAccount()!!.expired)
            assertEquals("ExpireTarget", store.currentAccount()!!.username)
            assertNull(store.currentAvsCookie())
            assertEquals("", store.currentApiOrigin())
            assertTrue(store.currentCompanionCookies().isEmpty())
            assertFalse(jar.hasAuthenticatedSession())
            assertTrue(jar.exportCompanionCookies(origin).isEmpty())
            assertEquals(0 to 0, repo.cachedMetaCounts())

            // dynamicPreferred 已清空，恢复常规按成功次数排序（fallbackDomain 排第一）
            apiPool.setCustomOverride("")
            assertEquals(fallbackDomain, apiPool.orderedCandidates().first())
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun repositoryConfirmsAuthFailureViaProbeAndSupportsRotationProactiveRefreshAndPostCheckinGuard() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        MangaConfigStore.resetForTesting(context)
        val server = MockWebServer()
        val fixedTs = 1764654000L
        var nowMs = 1_700_000_000_000L
        var mode = "inconclusive"
        val loginCalls = AtomicInteger(0)

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/favorite") -> {
                        val cookie = request.getHeader("Cookie").orEmpty()
                        if (mode == "rotate_then_ok" && cookie.contains("AVS=avs_rotated_fresh")) {
                            val favJson = """{"total":"1","folder_list":[],"list":[{"id":"3001","name":"续期成功作品","author":"A"}]}"""
                            val enc = JmCrypto.encryptData(favJson, fixedTs, JmCrypto.APP_DATA_SECRET)
                            MockResponse().setResponseCode(200).setBody(JSONObject().put("code", 200).put("data", enc).toString())
                        } else if (mode == "proactive_24h" && cookie.contains("AVS=avs_proactive_24h")) {
                            val favJson = """{"total":"1","folder_list":[],"list":[{"id":"3002","name":"主动续期作品","author":"B"}]}"""
                            val enc = JmCrypto.encryptData(favJson, fixedTs, JmCrypto.APP_DATA_SECRET)
                            MockResponse().setResponseCode(200).setBody(JSONObject().put("code", 200).put("data", enc).toString())
                        } else {
                            MockResponse().setResponseCode(401).setBody("""{"code":401,"errorMsg":"請先登入"}""")
                        }
                    }
                    path.startsWith("/login") -> {
                        loginCalls.incrementAndGet()
                        when (mode) {
                            "inconclusive" -> MockResponse().setResponseCode(503).setBody("Upstream Unavailable")
                            "rotate_then_ok" -> {
                                val inner = """{"uid":"555","username":"Sensei","coin":999,"s":"avs_rotated_fresh"}"""
                                val enc = JmCrypto.encryptData(inner, fixedTs, JmCrypto.APP_DATA_SECRET)
                                MockResponse().setResponseCode(200).setBody(JSONObject().put("code", 200).put("data", enc).toString())
                            }
                            "proactive_24h" -> {
                                val inner = """{"uid":"555","username":"Sensei","coin":1001,"s":"avs_proactive_24h"}"""
                                val enc = JmCrypto.encryptData(inner, fixedTs, JmCrypto.APP_DATA_SECRET)
                                MockResponse().setResponseCode(200).setBody(JSONObject().put("code", 200).put("data", enc).toString())
                            }
                            else -> MockResponse().setResponseCode(401).setBody("""{"code":401,"errorMsg":"請先登入"}""")
                        }
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        try {
            val origin = server.url("/").toString().trimEnd('/')
            MangaConfigStore.update(context) { it.copy(customApiDomain = origin) }
            val cipher = XorTestCipher()
            val trustCheck: (okhttp3.HttpUrl) -> Boolean = { url -> JmCookieJar.isTrustedApiUrl(url, origin) }
            val store = MangaAccountStore(
                prefs = prefs,
                cipher = cipher,
                clockMs = { nowMs },
                isTrustedApiUrl = trustCheck,
            )
            val jar = JmCookieJar(isTrustedApiUrl = trustCheck)
            store.saveSession(
                account = MangaAccount(uid = "555", username = "Sensei"),
                avsCookie = "avs_initial_token",
                apiOrigin = origin,
            )
            val apiPool = JmDomainPool(listOf("https://other.invalid", origin))
            val client = JmClient(
                httpClient = OkHttpClient.Builder().cookieJar(jar).build(),
                apiPool = apiPool,
                imagePool = JmDomainPool(listOf(origin)),
                timestampSecProvider = { fixedTs },
                cookieJar = jar,
            )
            val diskCache = MangaDiskCache(context)
            val repo = MangaRepository(
                context = context,
                client = client,
                diskCache = diskCache,
                pageLoader = MangaPageLoader(client, diskCache),
                coverLoader = MangaCoverLoader(client, diskCache),
                accountStore = store,
                cookieJar = jar,
                clockMs = { nowMs },
            )

            // Case 1: /favorite 401 但 probe 503 (Inconclusive) -> 绝不误标过期，保留 AVS，且延迟恢复了 CookieJar
            mode = "inconclusive"
            val r1 = runCatching { repo.fetchFavorites() }
            assertTrue(r1.isFailure)
            assertFalse(store.currentAccount()!!.expired)
            assertEquals("avs_initial_token", store.currentAvsCookie())
            assertEquals("avs_initial_token", jar.currentAuthenticatedAvs())

            // Case 2: /favorite 401 -> probe 返回新 AVS -> 不标过期，原地轮换 AVS（不递增 epoch），随后重试直接成功
            mode = "rotate_then_ok"
            val epochBeforeRotate = store.currentEpoch()
            val r2 = runCatching { repo.fetchFavorites() }
            assertTrue(r2.isFailure)
            val ex2 = r2.exceptionOrNull() as? MangaException
            assertEquals(MangaErrorCode.DOMAIN_UNAVAILABLE, ex2?.code)
            assertFalse(store.currentAccount()!!.expired)
            assertEquals("avs_rotated_fresh", store.currentAvsCookie())
            assertEquals("avs_rotated_fresh", jar.currentAuthenticatedAvs())
            assertEquals(epochBeforeRotate, store.currentEpoch())

            val fav = repo.fetchFavorites()
            assertEquals(1, fav.items.size)
            assertEquals("3001", fav.items.first().albumId)

            // Case 3: 超过 24 小时后发起认证请求，自动触发温和主动续期并无缝用新 AVS 完成请求
            mode = "proactive_24h"
            val loginsBeforeProactive = loginCalls.get()
            nowMs += 25L * 60L * 60L * 1000L
            val favAfter24h = repo.fetchFavorites()
            assertTrue("Expected proactive /login refresh after 24h", loginCalls.get() > loginsBeforeProactive)
            assertEquals("3002", favAfter24h.items.first().albumId)
            assertEquals("avs_proactive_24h", store.currentAvsCookie())

            // Case 4: 签到后 refreshAccount(markExpiredOnAuthFailure = false) 遇到 401 也不误标过期
            mode = "confirmed_expired"
            val r4 = runCatching { repo.refreshAccount(markExpiredOnAuthFailure = false) }
            assertTrue(r4.isFailure)
            assertFalse(store.currentAccount()!!.expired)
            assertEquals("avs_proactive_24h", store.currentAvsCookie())

            // Case 5: /favorite 401 且 probe 明确返回 401 (Expired) -> 确认标记过期并清空 AVS
            val r5 = runCatching { repo.fetchFavorites() }
            assertTrue(r5.isFailure)
            assertTrue(store.currentAccount()!!.expired)
            assertNull(store.currentAvsCookie())
            assertFalse(jar.hasAuthenticatedSession())
        } finally {
            server.shutdown()
        }
    }
}
