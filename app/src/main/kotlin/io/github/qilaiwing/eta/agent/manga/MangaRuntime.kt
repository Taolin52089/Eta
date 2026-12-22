package io.github.qilaiwing.eta.agent.manga

import android.content.Context
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * 主进程漫画子系统轻量单例容器。
 *
 * 延迟初始化，不占用冷启动耗时，不改动 Application.onCreate。
 */
internal object MangaRuntime {
    private val lock = Any()

    @Volatile
    private var instance: MangaRepository? = null

    val confirmActionStore: MangaConfirmActionStore = MangaConfirmActionStore()

    fun get(context: Context): MangaRepository {
        instance?.let { return it }
        return synchronized(lock) {
            instance?.let { return it }
            val appContext = context.applicationContext
            val accountStore = MangaAccountStore.default(appContext)
            val initialConfig = MangaConfigStore.snapshot(appContext)
            val cookieJar = JmCookieJar(
                isTrustedApiUrl = { url ->
                    val customApi = MangaConfigStore.snapshot(appContext).customApiDomain
                    JmCookieJar.isTrustedApiUrl(url, customApi)
                },
            )
            // 启动时将已加密持久化的有效 AVS、同源伴随 Cookie 与登录来源域同步恢复
            val initialSession = accountStore.currentSession()
            if (initialSession != null) {
                cookieJar.setAuthenticatedAvs(initialSession.avsCookie)
                if (initialSession.companionCookies.isNotEmpty()) {
                    cookieJar.restoreCompanionCookies(
                        cookies = initialSession.companionCookies,
                        expectedOrigin = initialSession.apiOrigin.ifBlank { null },
                    )
                }
            }
            val httpClient = JmClient.defaultHttpClient(cookieJar)
            val apiPool = JmDomainPool(JmDomains.DEFAULT_API_DOMAINS)
            val imagePool = JmDomainPool(JmDomains.DEFAULT_IMAGE_HOSTS)
            val client = JmClient(
                httpClient = httpClient,
                apiPool = apiPool,
                imagePool = imagePool,
                cookieJar = cookieJar,
            )
            client.applyConfig(initialConfig)
            val savedOrigin = initialSession?.apiOrigin.orEmpty().trim()
            if (savedOrigin.isNotEmpty()) {
                val parsedOrigin = savedOrigin.toHttpUrlOrNull()
                if (parsedOrigin != null && JmCookieJar.isTrustedApiUrl(parsedOrigin, initialConfig.customApiDomain)) {
                    client.pinPreferredApiOrigin(savedOrigin)
                }
            }
            val diskCache = MangaDiskCache(appContext)
            val pageLoader = MangaPageLoader(client = client, diskCache = diskCache)
            val coverLoader = MangaCoverLoader(client = client, diskCache = diskCache)
            MangaRepository(
                context = appContext,
                client = client,
                diskCache = diskCache,
                pageLoader = pageLoader,
                coverLoader = coverLoader,
                accountStore = accountStore,
                cookieJar = cookieJar,
            ).also { instance = it }
        }
    }

    internal fun resetForTesting() {
        synchronized(lock) {
            instance?.cancelPrefetch()
            instance = null
            confirmActionStore.clear()
        }
    }
}
