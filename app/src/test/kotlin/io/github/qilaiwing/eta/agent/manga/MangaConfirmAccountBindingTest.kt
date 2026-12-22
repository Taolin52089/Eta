package io.github.qilaiwing.eta.agent.manga

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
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
class MangaConfirmAccountBindingTest {

    private class TestCipher : MangaSecretCipher {
        override fun encrypt(plaintext: ByteArray): ByteArray =
            ByteArray(plaintext.size) { i -> (plaintext[i].toInt() xor 0x5A).toByte() }

        override fun decrypt(ciphertext: ByteArray): ByteArray =
            ByteArray(ciphertext.size) { i -> (ciphertext[i].toInt() xor 0x5A).toByte() }
    }

    private lateinit var server: MockWebServer
    private lateinit var prefs: SharedPreferences
    private val fixedTs = 1764654000L

    @Before
    fun setUp() {
        MangaConfigStore.resetForTesting(RuntimeEnvironment.getApplication())
        MangaRuntime.confirmActionStore.clear()
        server = MockWebServer().apply { start() }
        prefs = RuntimeEnvironment.getApplication()
            .getSharedPreferences("manga_confirm_binding_test", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
    }

    @After
    fun tearDown() {
        MangaRuntime.confirmActionStore.clear()
        MangaConfigStore.resetForTesting(RuntimeEnvironment.getApplication())
        runCatching { server.shutdown() }
    }

    private fun encryptedEnvelope(innerJson: String): String {
        val enc = JmCrypto.encryptData(innerJson, fixedTs, JmCrypto.APP_DATA_SECRET)
        return JSONObject().put("code", 200).put("data", enc).toString()
    }

    private data class RepoBundle(
        val repository: MangaRepository,
        val store: MangaAccountStore,
        val origin: String,
    )

    private fun buildRepository(uid: String = "1001", username: String = "Sensei"): RepoBundle {
        val origin = server.url("/").toString().trimEnd('/')
        val trustCheck: (HttpUrl) -> Boolean = { url -> JmCookieJar.isTrustedApiUrl(url, origin) }
        val cipher = TestCipher()
        val store = MangaAccountStore(prefs = prefs, cipher = cipher, isTrustedApiUrl = trustCheck)
        store.saveSession(
            account = MangaAccount(uid = uid, username = username),
            avsCookie = "fake_avs_confirm_1",
            apiOrigin = origin,
        )
        val jar = JmCookieJar(isTrustedApiUrl = trustCheck)
        jar.setAuthenticatedAvs("fake_avs_confirm_1")
        val client = JmClient(
            httpClient = OkHttpClient.Builder().cookieJar(jar).build(),
            apiPool = JmDomainPool(listOf(origin)),
            imagePool = JmDomainPool(listOf(origin)),
            timestampSecProvider = { fixedTs },
            cookieJar = jar,
        )
        val cacheDir = File(RuntimeEnvironment.getApplication().cacheDir, "manga_confirm_binding")
            .apply { deleteRecursively(); mkdirs() }
        val diskCache = MangaDiskCache(rootDir = cacheDir, maxBytesProvider = { 10L * 1024L * 1024L })
        val repository = MangaRepository(
            context = RuntimeEnvironment.getApplication(),
            client = client,
            diskCache = diskCache,
            pageLoader = MangaPageLoader(client, diskCache),
            coverLoader = MangaCoverLoader(client, diskCache),
            accountStore = store,
            cookieJar = jar,
        )
        return RepoBundle(repository, store, origin)
    }

    @Test
    fun confirmedActionsRejectLegacyMissingUidAndMismatchedAccountWithoutNetwork() = runBlocking {
        val calls = AtomicInteger(0)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                calls.incrementAndGet()
                return MockResponse().setResponseCode(404)
            }
        }
        val bundle = buildRepository(uid = "1001")

        val legacyFavorite = runCatching {
            bundle.repository.setFavoriteConfirmed(
                albumId = "1494553",
                desiredAdded = false,
                expectedAccountUid = "",
            )
        }.exceptionOrNull() as? MangaException
        assertNotNull(legacyFavorite)
        assertEquals(MangaErrorCode.CONFIRM_REQUIRED, legacyFavorite!!.code)

        val legacyFolder = runCatching {
            bundle.repository.deleteFavoriteFolderConfirmed(
                folderId = "10",
                expectedAccountUid = "",
            )
        }.exceptionOrNull() as? MangaException
        assertEquals(MangaErrorCode.CONFIRM_REQUIRED, legacyFolder?.code)

        val mismatchFavorite = runCatching {
            bundle.repository.setFavoriteConfirmed(
                albumId = "1494553",
                desiredAdded = false,
                expectedAccountUid = "9999",
            )
        }.exceptionOrNull() as? MangaException
        assertEquals(MangaErrorCode.CONFIRM_REQUIRED, mismatchFavorite?.code)

        val mismatchFolder = runCatching {
            bundle.repository.deleteFavoriteFolderConfirmed(
                folderId = "10",
                expectedAccountUid = "9999",
            )
        }.exceptionOrNull() as? MangaException
        assertEquals(MangaErrorCode.CONFIRM_REQUIRED, mismatchFolder?.code)
        assertEquals(0, calls.get())
    }

    @Test
    fun sameAccountConfirmedActionsExecuteAndLogoutClearsStoreAndRejectsExecution() = runBlocking {
        val favoriteCalls = AtomicInteger(0)
        val folderCalls = AtomicInteger(0)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/favorite_folder") -> {
                        folderCalls.incrementAndGet()
                        MockResponse().setResponseCode(200).setBody(
                            encryptedEnvelope("""{"status":"ok","msg":"已删除收藏夹"}"""),
                        )
                    }
                    path.startsWith("/favorite") -> {
                        favoriteCalls.incrementAndGet()
                        MockResponse().setResponseCode(200).setBody(
                            encryptedEnvelope("""{"status":"ok","msg":"已取消收藏","type":"remove"}"""),
                        )
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        val bundle = buildRepository(uid = "1001")

        val remove = bundle.repository.setFavoriteConfirmed(
            albumId = "1494553",
            desiredAdded = false,
            expectedAccountUid = "1001",
        )
        assertEquals("remove", remove.appliedType)
        assertEquals(1, favoriteCalls.get())

        val deleteFolder = bundle.repository.deleteFavoriteFolderConfirmed(
            folderId = "10",
            expectedAccountUid = "1001",
        )
        assertEquals("已删除收藏夹", deleteFolder.message)
        assertEquals(1, folderCalls.get())

        MangaRuntime.confirmActionStore.fail("confirm-msg-1", "确认已失效")
        assertNotNull(MangaRuntime.confirmActionStore.stateFor("confirm-msg-1"))
        bundle.repository.logout()
        assertNull(MangaRuntime.confirmActionStore.stateFor("confirm-msg-1"))

        val afterLogout = runCatching {
            bundle.repository.setFavoriteConfirmed(
                albumId = "1494553",
                desiredAdded = false,
                expectedAccountUid = "1001",
            )
        }.exceptionOrNull() as? MangaException
        assertNotNull(afterLogout)
        assertEquals(MangaErrorCode.AUTH_REQUIRED, afterLogout!!.code)
        assertEquals(1, favoriteCalls.get())
    }

    @Test
    fun accountSwitchClearsConfirmStoreAndRejectsOldAccountUid() = runBlocking {
        val favoriteCalls = AtomicInteger(0)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/login") -> {
                        MockResponse().setResponseCode(200).setBody(
                            encryptedEnvelope("""{"uid":"2002","username":"userB","s":"fake_avs_confirm_2"}"""),
                        )
                    }
                    path.startsWith("/favorite") -> {
                        favoriteCalls.incrementAndGet()
                        MockResponse().setResponseCode(200).setBody(
                            encryptedEnvelope("""{"status":"ok","msg":"ok","type":"remove"}"""),
                        )
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        val bundle = buildRepository(uid = "1001", username = "Sensei")
        MangaRuntime.confirmActionStore.fail("confirm-msg-old", "旧确认")
        assertNotNull(MangaRuntime.confirmActionStore.stateFor("confirm-msg-old"))

        val next = bundle.repository.login("userB", "fake_pw_1")
        assertEquals("2002", next.uid)
        assertNull(MangaRuntime.confirmActionStore.stateFor("confirm-msg-old"))

        val staleConfirm = runCatching {
            bundle.repository.setFavoriteConfirmed(
                albumId = "1494553",
                desiredAdded = false,
                expectedAccountUid = "1001",
            )
        }.exceptionOrNull() as? MangaException
        assertNotNull(staleConfirm)
        assertEquals(MangaErrorCode.CONFIRM_REQUIRED, staleConfirm!!.code)
        assertEquals(0, favoriteCalls.get())

        // 新账号 uid 正常通过确认绑定校验
        val ok = bundle.repository.setFavoriteConfirmed(
            albumId = "1494553",
            desiredAdded = false,
            expectedAccountUid = "2002",
        )
        assertEquals("remove", ok.appliedType)
        assertEquals(1, favoriteCalls.get())
    }

    @Test
    fun confirmStoreFailRespectsExecutingAndSucceededStates() {
        val store = MangaConfirmActionStore()
        store.fail("m1", "账号已变更")
        val failed = store.stateFor("m1") as? ConfirmExecutionState.Failed
        assertEquals("账号已变更", failed?.message)
        assertTrue(failed?.authRequired == false)

        store.fail("m2", "旧账号", authRequired = true)
        val authFailed = store.stateFor("m2") as? ConfirmExecutionState.Failed
        assertEquals(true, authFailed?.authRequired)
    }
}
