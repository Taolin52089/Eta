package io.github.qilaiwing.eta.agent.manga

import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * 轻量线程安全内存 CookieJar：
 * - 保留按 host 分桶保存 `/setting` 下发的访客 Cookie 能力；
 * - 登录后仅向可信 API origin（内置 HTTPS API 域名池，或用户显式配置的自定义 API 完整 scheme+host+port）注入认证 `AVS`；
 * - 严禁向非 HTTPS 默认域、不同端口自定义域、图床域名或任意第三方/重定向域注入认证 `AVS`；
 * - `sessionAuthoritative == true` 时拒绝被匿名 `/setting` 下发的 `AVS` 覆盖。
 */
internal class JmCookieJar(
    private val isTrustedApiUrl: (HttpUrl) -> Boolean = { url ->
        isDefaultTrustedApiUrl(url)
    },
) : CookieJar {
    private val lock = Any()
    private val store = LinkedHashMap<String, MutableList<Cookie>>()
    private val companionStore = LinkedHashMap<String, MutableList<Cookie>>()
    private var authenticatedAvs: String? = null
    private var sessionAuthoritative: Boolean = false

    fun setAuthenticatedAvs(avs: String) {
        val clean = avs.trim()
        if (clean.isEmpty()) {
            clearAuthenticatedAvs()
            return
        }
        synchronized(lock) {
            authenticatedAvs = clean
            sessionAuthoritative = true
            // 移除各桶中旧的匿名 AVS，避免与已登录会话冲突
            store.values.forEach { cookies ->
                cookies.removeAll { it.name.equals(AVS_COOKIE_NAME, ignoreCase = true) }
            }
        }
    }

    fun clearAuthenticatedAvs() {
        synchronized(lock) {
            authenticatedAvs = null
            sessionAuthoritative = false
            companionStore.clear()
            store.values.forEach { cookies ->
                cookies.removeAll { it.name.equals(AVS_COOKIE_NAME, ignoreCase = true) }
            }
        }
    }

    internal fun isTrustedUrl(url: HttpUrl): Boolean =
        runCatching { isTrustedApiUrl(url) }.getOrDefault(false)

    internal fun isTrustedOrigin(origin: String?): Boolean {
        val normalized = origin?.let { MangaConfig.normalizeOptionalOrigin(it) } ?: return false
        val url = normalized.toHttpUrlOrNull() ?: return false
        return isTrustedUrl(url)
    }

    fun hasAuthenticatedSession(): Boolean = synchronized(lock) {
        sessionAuthoritative && !authenticatedAvs.isNullOrBlank()
    }

    fun currentAuthenticatedAvs(): String? = synchronized(lock) {
        if (sessionAuthoritative) authenticatedAvs?.takeIf { it.isNotBlank() } else null
    }

    fun extractResponseCompanionCookies(
        origin: String,
        cookies: List<Cookie>,
    ): List<MangaStoredCookie> = extractCompanionCookiesFromOkHttp(
        origin = origin,
        cookies = cookies,
        isTrustedUrl = isTrustedApiUrl,
    )

    /**
     * 导出指定可信 API origin 下的非 AVS 伴随会话 Cookie（供加密 Vault 持久化，冷启动恢复）。
     *
     * 严格要求 [origin] 通过 [MangaConfig.normalizeOptionalOrigin] 与 [isTrustedApiUrl] 白名单校验；
     * 解析失败或不可信直接返回空列表，严禁回退扫描全部 host。
     */
    fun exportCompanionCookies(origin: String?): List<MangaStoredCookie> {
        val now = System.currentTimeMillis()
        val normalizedOrigin = normalizeTrustedOrigin(origin, isTrustedApiUrl)
        if (normalizedOrigin.isEmpty()) return emptyList()
        val originUrl = normalizedOrigin.toHttpUrlOrNull() ?: return emptyList()
        val rawCandidates = synchronized(lock) {
            val collected = ArrayList<MangaStoredCookie>()
            fun collectFrom(buckets: LinkedHashMap<String, MutableList<Cookie>>) {
                for (list in buckets.values) {
                    list.removeAll { it.expiresAt <= now }
                    for (cookie in list) {
                        if (cookie.name.equals(AVS_COOKIE_NAME, ignoreCase = true)) continue
                        if (!cookie.matches(originUrl)) continue
                        collected.add(
                            MangaStoredCookie(
                                name = cookie.name,
                                value = cookie.value,
                                domain = cookie.domain,
                                path = cookie.path,
                                expiresAt = cookie.expiresAt,
                                secure = cookie.secure,
                                httpOnly = cookie.httpOnly,
                                hostOnly = cookie.hostOnly,
                            ),
                        )
                    }
                }
            }
            collectFrom(companionStore)
            collectFrom(store)
            collected
        }
        return sanitizeCompanionCookies(
            cookies = rawCandidates,
            isTrustedUrl = isTrustedApiUrl,
            origin = normalizedOrigin,
            nowMs = now,
        )
    }

    /**
     * 冷启动或换号登录时恢复非 AVS 同源伴随 Cookie，仅允许可信 API 域且符合长度/总量上限的条目，
     * 严禁借此注入或覆盖 AVS。
     */
    fun restoreCompanionCookies(
        cookies: List<MangaStoredCookie>,
        expectedOrigin: String? = null,
    ) {
        if (cookies.isEmpty()) return
        val now = System.currentTimeMillis()
        val normalizedExpectedOrigin = if (expectedOrigin.isNullOrBlank()) {
            null
        } else {
            normalizeTrustedOrigin(expectedOrigin, isTrustedApiUrl).takeIf { it.isNotEmpty() }
                ?: return
        }
        val sanitized = sanitizeCompanionCookies(
            cookies = cookies,
            isTrustedUrl = isTrustedApiUrl,
            origin = normalizedExpectedOrigin,
            nowMs = now,
        )
        if (sanitized.isEmpty()) return
        synchronized(lock) {
            for (stored in sanitized) {
                val built = buildOkHttpCookieOrNull(stored) ?: continue
                val hostKey = stored.domain.trimStart('.').lowercase()
                val list = companionStore.getOrPut(hostKey) { mutableListOf() }
                list.removeAll { existing ->
                    existing.name.equals(built.name, ignoreCase = true) &&
                        existing.domain.equals(built.domain, ignoreCase = true) &&
                        existing.path == built.path
                }
                list.add(built)
            }
        }
    }

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (cookies.isEmpty()) return
        val host = url.host.lowercase()
        val now = System.currentTimeMillis()
        synchronized(lock) {
            val list = store.getOrPut(host) { mutableListOf() }
            for (incoming in cookies) {
                if (sessionAuthoritative && incoming.name.equals(AVS_COOKIE_NAME, ignoreCase = true)) {
                    // 已认证状态下忽略服务端匿名/普通响应自动下发的 AVS，统一由认证成功路径显式按 epoch 轮换
                    continue
                }
                list.removeAll { existing ->
                    existing.name.equals(incoming.name, ignoreCase = true) &&
                        existing.domain.equals(incoming.domain, ignoreCase = true) &&
                        existing.path == incoming.path
                }
                if (incoming.expiresAt > now) {
                    list.add(incoming)
                }
            }
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val host = url.host.lowercase()
        val now = System.currentTimeMillis()
        val trusted = runCatching { isTrustedApiUrl(url) }.getOrDefault(false)
        synchronized(lock) {
            val list = store[host]
            val result = if (list != null) {
                list.removeAll { it.expiresAt <= now }
                list.filter { it.matches(url) }.toMutableList()
            } else {
                mutableListOf()
            }
            if (trusted) {
                for (companions in companionStore.values) {
                    companions.removeAll { it.expiresAt <= now }
                    for (c in companions) {
                        if (!c.matches(url)) continue
                        if (result.none { it.name.equals(c.name, ignoreCase = true) }) {
                            result.add(c)
                        }
                    }
                }
            }
            val authAvs = authenticatedAvs
            if (sessionAuthoritative && !authAvs.isNullOrBlank() && trusted) {
                result.removeAll { it.name.equals(AVS_COOKIE_NAME, ignoreCase = true) }
                val builder = Cookie.Builder()
                    .name(AVS_COOKIE_NAME)
                    .value(authAvs)
                    .hostOnlyDomain(url.host)
                    .path("/")
                if (url.isHttps) {
                    builder.secure()
                }
                result.add(builder.build())
            }
            return result
        }
    }

    fun clear() {
        synchronized(lock) {
            store.clear()
            companionStore.clear()
            authenticatedAvs = null
            sessionAuthoritative = false
        }
    }

    private data class TrustedOrigin(
        val scheme: String,
        val host: String,
        val port: Int,
    )

    companion object {
        const val AVS_COOKIE_NAME = "AVS"
        const val MAX_PERSISTED_COMPANION_COOKIES = 16
        const val MAX_COOKIE_NAME_LENGTH = 64
        const val MAX_COOKIE_VALUE_LENGTH = 1024
        const val MAX_COOKIE_DOMAIN_LENGTH = 253
        const val MAX_COOKIE_PATH_LENGTH = 128
        const val MAX_COMPANION_TOTAL_CHARS = 8192

        private val DEFAULT_API_ORIGINS: Set<TrustedOrigin> = JmDomains.DEFAULT_API_DOMAINS
            .mapNotNull(::parseOrigin)
            .filter { it.scheme == "https" }
            .toSet()

        fun isDefaultTrustedApiUrl(url: HttpUrl): Boolean {
            if (!url.isHttps) return false
            val target = TrustedOrigin(
                scheme = url.scheme.lowercase(),
                host = url.host.lowercase(),
                port = url.port,
            )
            return target in DEFAULT_API_ORIGINS
        }

        fun isTrustedApiUrl(url: HttpUrl, customApiDomain: String?): Boolean {
            if (isDefaultTrustedApiUrl(url)) return true
            val customOrigin = customApiDomain
                ?.let { MangaConfig.normalizeOptionalOrigin(it) }
                ?.let(::parseOrigin)
                ?: return false
            return url.scheme.equals(customOrigin.scheme, ignoreCase = true) &&
                url.host.equals(customOrigin.host, ignoreCase = true) &&
                url.port == customOrigin.port
        }

        fun normalizeTrustedOrigin(
            origin: String?,
            isTrustedUrl: (HttpUrl) -> Boolean,
        ): String {
            val normalized = origin?.let { MangaConfig.normalizeOptionalOrigin(it) } ?: return ""
            val url = normalized.toHttpUrlOrNull() ?: return ""
            return if (runCatching { isTrustedUrl(url) }.getOrDefault(false)) normalized else ""
        }

        fun extractCompanionCookiesFromOkHttp(
            origin: String,
            cookies: List<Cookie>,
            isTrustedUrl: (HttpUrl) -> Boolean,
            nowMs: Long = System.currentTimeMillis(),
        ): List<MangaStoredCookie> {
            val normalizedOrigin = normalizeTrustedOrigin(origin, isTrustedUrl)
            if (normalizedOrigin.isEmpty() || cookies.isEmpty()) return emptyList()
            val stored = cookies.mapNotNull { cookie ->
                if (cookie.name.equals(AVS_COOKIE_NAME, ignoreCase = true)) return@mapNotNull null
                MangaStoredCookie(
                    name = cookie.name,
                    value = cookie.value,
                    domain = cookie.domain,
                    path = cookie.path,
                    expiresAt = cookie.expiresAt,
                    secure = cookie.secure,
                    httpOnly = cookie.httpOnly,
                    hostOnly = cookie.hostOnly,
                )
            }
            return sanitizeCompanionCookies(
                cookies = stored,
                isTrustedUrl = isTrustedUrl,
                origin = normalizedOrigin,
                nowMs = nowMs,
            )
        }

        fun sanitizeCompanionCookies(
            cookies: List<MangaStoredCookie>,
            isTrustedUrl: (HttpUrl) -> Boolean,
            origin: String? = null,
            nowMs: Long = System.currentTimeMillis(),
        ): List<MangaStoredCookie> {
            if (cookies.isEmpty()) return emptyList()
            val originUrl = if (origin.isNullOrBlank()) {
                null
            } else {
                val trustedOrigin = normalizeTrustedOrigin(origin, isTrustedUrl)
                if (trustedOrigin.isEmpty()) return emptyList()
                trustedOrigin.toHttpUrlOrNull() ?: return emptyList()
            }
            val dedup = LinkedHashMap<String, MangaStoredCookie>()
            for (raw in cookies) {
                val name = raw.name.trim()
                val value = raw.value
                val domain = raw.domain.trim()
                val path = raw.path.trim().ifEmpty { "/" }
                if (name.isEmpty() || name.equals(AVS_COOKIE_NAME, ignoreCase = true)) continue
                if (domain.isEmpty() || raw.expiresAt <= nowMs) continue
                if (name.length > MAX_COOKIE_NAME_LENGTH) continue
                if (value.length > MAX_COOKIE_VALUE_LENGTH) continue
                if (domain.length > MAX_COOKIE_DOMAIN_LENGTH) continue
                if (path.length > MAX_COOKIE_PATH_LENGTH) continue

                val candidate = raw.copy(
                    name = name,
                    value = value,
                    domain = domain,
                    path = path,
                )
                val built = buildOkHttpCookieOrNull(candidate) ?: continue
                if (originUrl != null) {
                    if (!built.matches(originUrl)) continue
                } else {
                    if (!isStoredCookieTrusted(candidate, built, isTrustedUrl)) continue
                }
                val key = "${candidate.domain.lowercase()}|${candidate.path}|${candidate.name.lowercase()}"
                dedup[key] = candidate
            }

            val bounded = ArrayList<MangaStoredCookie>(minOf(dedup.size, MAX_PERSISTED_COMPANION_COOKIES))
            var totalSize = 0
            for (item in dedup.values) {
                if (bounded.size >= MAX_PERSISTED_COMPANION_COOKIES) break
                val itemWeight = estimateStoredCookieSize(item)
                if (totalSize + itemWeight > MAX_COMPANION_TOTAL_CHARS) continue
                bounded.add(item)
                totalSize += itemWeight
            }
            return bounded
        }

        internal fun buildOkHttpCookieOrNull(stored: MangaStoredCookie): Cookie? = runCatching {
            Cookie.Builder()
                .name(stored.name)
                .value(stored.value)
                .apply {
                    if (stored.hostOnly) hostOnlyDomain(stored.domain) else domain(stored.domain)
                    path(stored.path.ifBlank { "/" })
                    expiresAt(stored.expiresAt)
                    if (stored.secure) secure()
                    if (stored.httpOnly) httpOnly()
                }
                .build()
        }.getOrNull()

        private fun estimateStoredCookieSize(cookie: MangaStoredCookie): Int {
            val charSum = cookie.name.length + cookie.value.length + cookie.domain.length + cookie.path.length
            val utf8Bytes = cookie.name.toByteArray(Charsets.UTF_8).size +
                cookie.value.toByteArray(Charsets.UTF_8).size +
                cookie.domain.toByteArray(Charsets.UTF_8).size +
                cookie.path.toByteArray(Charsets.UTF_8).size
            return maxOf(charSum, utf8Bytes)
        }

        private fun isStoredCookieTrusted(
            stored: MangaStoredCookie,
            built: Cookie,
            isTrustedUrl: (HttpUrl) -> Boolean,
        ): Boolean {
            val cleanHost = stored.domain.trimStart('.').lowercase()
            if (cleanHost.isEmpty() || cleanHost.any { it == '/' || it == '@' || it == ':' || it.isWhitespace() }) {
                return false
            }
            val httpsProbe = "https://$cleanHost${stored.path.ifBlank { "/" }}".toHttpUrlOrNull()
            if (httpsProbe != null && built.matches(httpsProbe) && runCatching { isTrustedUrl(httpsProbe) }.getOrDefault(false)) {
                return true
            }
            if (!stored.secure) {
                val httpProbe = "http://$cleanHost${stored.path.ifBlank { "/" }}".toHttpUrlOrNull()
                if (httpProbe != null && built.matches(httpProbe) && runCatching { isTrustedUrl(httpProbe) }.getOrDefault(false)) {
                    return true
                }
            }
            return false
        }

        private fun parseOrigin(origin: String): TrustedOrigin? {
            val parsed = origin.trim().toHttpUrlOrNull() ?: return null
            return TrustedOrigin(
                scheme = parsed.scheme.lowercase(),
                host = parsed.host.lowercase(),
                port = parsed.port,
            )
        }
    }
}
