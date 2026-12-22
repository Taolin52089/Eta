package io.github.qilaiwing.eta.agent.manga

import android.app.Application
import android.content.Context
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class MangaMetadataCacheTest {

    private class TestCipher : MangaSecretCipher {
        override fun encrypt(plaintext: ByteArray): ByteArray = plaintext
        override fun decrypt(ciphertext: ByteArray): ByteArray = ciphertext
    }

    private lateinit var server: MockWebServer
    private val fixedTs = 1764654000L
    private var nowMs = 1_700_000_000_000L

    @Before
    fun setUp() {
        MangaConfigStore.resetForTesting(RuntimeEnvironment.getApplication())
        server = MockWebServer().apply { start() }
    }

    @After
    fun tearDown() {
        MangaConfigStore.resetForTesting(RuntimeEnvironment.getApplication())
        runCatching { server.shutdown() }
    }

    @Test
    fun albumAndChapterMetadataCachesExpireAfterTtlAndExplicitRefreshBypassesCache() = runBlocking {
        val app = RuntimeEnvironment.getApplication()
        val albumCalls = AtomicInteger(0)
        val chapterCalls = AtomicInteger(0)
        val origin = server.url("/").toString().trimEnd('/')
        fun envelope(inner: String): String {
            val enc = JmCrypto.encryptData(inner, fixedTs, JmCrypto.APP_DATA_SECRET)
            return JSONObject().put("code", 200).put("data", enc).toString()
        }
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/setting") -> MockResponse().setResponseCode(200).setBody(
                        envelope("""{"img_host":"$origin","jm3_version":"1.8.0"}"""),
                    )
                    path.startsWith("/album") -> {
                        val count = albumCalls.incrementAndGet()
                        MockResponse().setResponseCode(200).setBody(
                            envelope(
                                """{"id":"1494553","name":"Album v$count","series":[{"id":"1494553","name":"第1话","sort":"1"}]}""",
                            ),
                        )
                    }
                    path.startsWith("/chapter_view_template") -> MockResponse()
                        .setResponseCode(200)
                        .setBody("var scramble_id = 220980;")
                    path.startsWith("/chapter?") -> {
                        val count = chapterCalls.incrementAndGet()
                        MockResponse().setResponseCode(200).setBody(
                            envelope(
                                """{"id":"1494553","name":"Chapter v$count","images":["00001.jpg"],"addtime":"1764600000","series":[]}""",
                            ),
                        )
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        val prefs = app.getSharedPreferences("manga_metadata_cache_test", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val accountStore = MangaAccountStore(prefs = prefs, cipher = TestCipher())
        val jar = JmCookieJar()
        val client = JmClient(
            httpClient = OkHttpClient.Builder().cookieJar(jar).build(),
            apiPool = JmDomainPool(listOf(origin)),
            imagePool = JmDomainPool(listOf(origin)),
            timestampSecProvider = { fixedTs },
            cookieJar = jar,
        )
        val cacheDir = File(app.cacheDir, "manga_metadata_cache_test").apply {
            deleteRecursively()
            mkdirs()
        }
        val diskCache = MangaDiskCache(rootDir = cacheDir, maxBytesProvider = { 10L * 1024L * 1024L })
        val repo = MangaRepository(
            context = app,
            client = client,
            diskCache = diskCache,
            pageLoader = MangaPageLoader(client, diskCache),
            coverLoader = MangaCoverLoader(client, diskCache),
            accountStore = accountStore,
            cookieJar = jar,
            clockMs = { nowMs },
        )

        // 5 分钟 TTL 内命中内存缓存
        assertEquals("Album v1", repo.fetchAlbum("1494553").title)
        assertEquals("Album v1", repo.fetchAlbum("1494553").title)
        assertEquals(1, albumCalls.get())

        // 超过 TTL 后重新拉取
        nowMs += MangaRepository.META_CACHE_TTL_MS + 1
        assertEquals("Album v2", repo.fetchAlbum("1494553").title)
        assertEquals(2, albumCalls.get())

        // 显式强制刷新立即绕过内存缓存
        assertEquals("Album v3", repo.refreshAlbum("1494553").title)
        assertEquals(3, albumCalls.get())
        assertEquals("Album v3", repo.fetchAlbum("1494553").title)
        assertEquals(3, albumCalls.get())

        assertEquals("Chapter v1", repo.fetchChapter("1494553", "1494553").title)
        assertEquals("Chapter v1", repo.fetchChapter("1494553", "1494553").title)
        assertEquals(1, chapterCalls.get())

        nowMs += MangaRepository.META_CACHE_TTL_MS + 1
        assertEquals("Chapter v2", repo.fetchChapter("1494553", "1494553").title)
        assertEquals(2, chapterCalls.get())

        assertEquals("Chapter v3", repo.refreshChapter("1494553", "1494553").title)
        assertEquals(3, chapterCalls.get())
        assertEquals("Chapter v3", repo.fetchChapter("1494553", "1494553").title)
        assertEquals(3, chapterCalls.get())
    }
}
