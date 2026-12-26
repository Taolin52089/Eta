package io.github.qilaiwing.eta.agent.manga

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Cookie
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.Response
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal data class JmLoginResult(
    val account: MangaAccount,
    val avs: String,
    val domain: String,
    val companionCookies: List<MangaStoredCookie> = emptyList(),
)

/**
 * JM 移动端 API 与图床 HTTP 客户端。
 *
 * - 默认走系统代理/VPN，绝不硬编码任何本机代理；
 * - 使用 [suspendCancellableCoroutine] 联动 OkHttp `call.cancel()`；
 * - 遇到 401/403 时自动刷新 `/setting`（Cookie + 版本）并支持跨域名故障转移；
 * - 认证请求不直接抹除本地会话或 CookieJar，只在跨镜像与探针确认后才抛出 [MangaErrorCode.AUTH_REQUIRED]；
 * - 图片下载严格验证魔数，屏蔽 CDN 返回的 HTML/错误文本页。
 */
internal class JmClient(
    private val httpClient: OkHttpClient = defaultHttpClient(JmCookieJar()),
    private val apiPool: JmDomainPool = JmDomainPool(JmDomains.DEFAULT_API_DOMAINS),
    private val imagePool: JmDomainPool = JmDomainPool(JmDomains.DEFAULT_IMAGE_HOSTS),
    private val timestampSecProvider: () -> Long = { System.currentTimeMillis() / 1000L },
    private val candidateDataSecrets: List<String> = JmCrypto.DEFAULT_DATA_SECRETS,
    private val cookieJar: JmCookieJar? = null,
) {
    private val noRedirectHttpClient: OkHttpClient by lazy {
        httpClient.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .build()
    }
    /** 登录专用客户端：不跟随重定向，且隔离旧账号 CookieJar（避免换号登录携带或残留旧 Cookie）。 */
    private val loginHttpClient: OkHttpClient by lazy {
        httpClient.newBuilder()
            .cookieJar(okhttp3.CookieJar.NO_COOKIES)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .build()
    }
    @Volatile
    private var negotiatedVersion: String = JmCrypto.APP_VERSION

    /** 会话受控探针专用客户端：不使用 OkHttp CookieJar 自动拼头，改由调用方按白名单显式构造同源 Cookie 头，防重防漏。 */
    private val sessionProbeHttpClient: OkHttpClient by lazy {
        httpClient.newBuilder()
            .cookieJar(okhttp3.CookieJar.NO_COOKIES)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .build()
    }

    @Volatile
    private var settingInitialized: Boolean = false

    fun applyConfig(config: MangaConfig) {
        apiPool.setCustomOverride(config.customApiDomain)
        imagePool.setCustomOverride(config.customImageHost)
    }

    fun pinPreferredApiOrigin(origin: String?) {
        val clean = origin?.let { MangaConfig.normalizeOptionalOrigin(it) }
        apiPool.setDynamicPreferred(clean)
    }

    suspend fun fetchSetting(forceRefresh: Boolean = false): Pair<String, JmSettingInfo> {
        val (domain, ts, body) = executeApiWithFailover(
            path = "/setting",
            isSettingCall = true,
            allowRetryWithSettingRefresh = false,
        )
        val info = JmProtocol.parseSetting(body, ts, candidateDataSecrets)
        info.version?.takeIf { it.isNotBlank() }?.let { negotiatedVersion = it }
        info.imgHost?.let { host ->
            MangaConfig.normalizeOptionalOrigin(host)?.let { validHost ->
                imagePool.setDynamicPreferred(validHost)
            }
        }
        if (forceRefresh || !settingInitialized) {
            settingInitialized = true
        }
        return domain to info
    }

    suspend fun search(
        query: String,
        order: MangaSearchOrder = MangaSearchOrder.LATEST,
        page: Int = 1,
        scope: MangaSearchScope = MangaSearchScope.ALL,
    ): MangaSearchPage {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            throw MangaException(MangaErrorCode.INVALID_ARGUMENT, "搜索关键词不能为空")
        }
        ensureSettingInitializedBestEffort()
        val encodedQuery = withContext(Dispatchers.IO) {
            URLEncoder.encode(trimmed, StandardCharsets.UTF_8.name())
        }
        val safePage = page.coerceAtLeast(1)
        val primaryPath =
            "/search?search_query=$encodedQuery&o=${order.apiParam}&page=$safePage&main_tag=${scope.mainTag}"
        return try {
            val (_, ts, body) = executeApiWithFailover(primaryPath)
            JmProtocol.parseSearch(body, ts, trimmed, order, safePage, scope, candidateDataSecrets)
        } catch (primaryErr: MangaException) {
            if (primaryErr.code == MangaErrorCode.CANCELLED || primaryErr.code == MangaErrorCode.NETWORK) {
                throw primaryErr
            }
            val fallbackPath =
                "/search/photos?search_query=$encodedQuery&o=${order.apiParam}&page=$safePage&main_tag=${scope.mainTag}"
            val (_, ts, body) = executeApiWithFailover(fallbackPath)
            JmProtocol.parseSearch(body, ts, trimmed, order, safePage, scope, candidateDataSecrets)
        }
    }

    suspend fun browse(
        category: MangaBrowseCategory = MangaBrowseCategory.ALL,
        timeRange: MangaTimeRange = MangaTimeRange.ALL,
        order: MangaSearchOrder = MangaSearchOrder.POPULAR,
        page: Int = 1,
    ): MangaSearchPage {
        ensureSettingInitializedBestEffort()
        val safePage = page.coerceAtLeast(1)
        val encodedCategory = withContext(Dispatchers.IO) {
            URLEncoder.encode(category.apiSlug, StandardCharsets.UTF_8.name())
        }
        val orderParam = JmProtocol.resolveBrowseOrderParam(order, timeRange)
        val path = "/categories/filter?page=$safePage&order=&c=$encodedCategory&o=$orderParam"
        val (_, ts, body) = executeApiWithFailover(path)
        return JmProtocol.parseBrowse(
            rawBody = body,
            timestampSec = ts,
            category = category,
            timeRange = timeRange,
            order = order,
            page = safePage,
            candidateSecrets = candidateDataSecrets,
        )
    }

    suspend fun fetchAlbum(albumId: String): MangaAlbumDetail {
        val cleanId = albumId.trim()
        if (cleanId.isEmpty() || !cleanId.all { it.isDigit() }) {
            throw MangaException(MangaErrorCode.INVALID_ARGUMENT, "无效的漫画 ID：$albumId")
        }
        ensureSettingInitializedBestEffort()
        val (_, ts, body) = executeApiWithFailover("/album?id=$cleanId")
        return JmProtocol.parseAlbum(body, ts, cleanId, candidateDataSecrets)
    }

    suspend fun fetchChapter(
        chapterId: String,
        albumIdHint: String = "",
    ): MangaChapterDetail {
        val cleanId = chapterId.trim()
        if (cleanId.isEmpty() || !cleanId.all { it.isDigit() }) {
            throw MangaException(MangaErrorCode.INVALID_ARGUMENT, "无效的章节 ID：$chapterId")
        }
        ensureSettingInitializedBestEffort()
        val (_, ts, body) = executeApiWithFailover("/chapter?id=$cleanId")
        val scrambleId = fetchScrambleIdBestEffort(cleanId)
        return JmProtocol.parseChapter(
            rawBody = body,
            timestampSec = ts,
            requestedChapterId = cleanId,
            albumIdHint = albumIdHint,
            scrambleId = scrambleId,
            candidateSecrets = candidateDataSecrets,
        )
    }

    suspend fun fetchScrambleIdBestEffort(chapterId: String): Int {
        val path = "/chapter_view_template?id=$chapterId&mode=vertical&page=0&app_img_shunt=1&express=off"
        return try {
            val (_, _, html) = executeApiWithFailover(
                path = path,
                secret = JmCrypto.APP_TOKEN_SECRET,
                allowRetryWithSettingRefresh = false,
                expectJsonCode200 = false,
            )
            JmProtocol.parseScrambleIdFromTemplate(html)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            JmScramble.DEFAULT_SCRAMBLE_ID
        }
    }

    suspend fun fetchPageImageBytes(
        chapterId: String,
        imageName: String,
    ): ByteArray {
        ensureSettingInitializedBestEffort()
        val cleanChapter = chapterId.trim()
        val cleanName = imageName.trim().removePrefix("/")
        return fetchBinaryWithImageHostFailover(
            paths = listOf("/media/photos/$cleanChapter/$cleanName"),
        )
    }

    suspend fun fetchCoverImageBytes(albumId: String): ByteArray {
        ensureSettingInitializedBestEffort()
        val cleanId = albumId.trim()
        return fetchBinaryWithImageHostFailover(
            paths = listOf(
                "/media/albums/${cleanId}_3x4.jpg",
                "/media/albums/$cleanId.jpg",
            ),
        )
    }

    suspend fun testConnectivity(): MangaConnectivityResult {
        val started = System.currentTimeMillis()
        return try {
            val (domain, info) = fetchSetting(forceRefresh = true)
            val latency = (System.currentTimeMillis() - started).coerceAtLeast(1L)
            MangaConnectivityResult(
                ok = true,
                apiDomain = domain,
                imageHost = imagePool.orderedCandidates().firstOrNull().orEmpty(),
                serverVersion = info.version ?: negotiatedVersion,
                latencyMs = latency,
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: MangaException) {
            MangaConnectivityResult(
                ok = false,
                latencyMs = (System.currentTimeMillis() - started).coerceAtLeast(0L),
                errorCode = e.code,
                errorMessage = e.message,
            )
        } catch (e: Throwable) {
            MangaConnectivityResult(
                ok = false,
                latencyMs = (System.currentTimeMillis() - started).coerceAtLeast(0L),
                errorCode = MangaErrorCode.NETWORK,
                errorMessage = e.message ?: "连接失败",
            )
        }
    }

    /**
     * 登录禁漫账号：
     * - 严格使用 `followRedirects(false)` 客户端，遇到 3xx 立即中止报 [MangaErrorCode.AUTH_ERROR]；
     * - 遇到 JSON 级 401/403（明确凭据错误）立即停止，绝不自动重试以防触发账号锁定；
     * - 遇到非 JSON 的 401/403（如 WAF/CDN 拦截 HTML 页）视为节点故障并自动切换备用镜像；
     * - 密码绝不记录日志或出现在异常文案中。
     */
    suspend fun login(
        username: String,
        password: String,
    ): JmLoginResult {
        val cleanUser = username.trim()
        if (cleanUser.isEmpty() || password.isEmpty()) {
            throw MangaException(MangaErrorCode.INVALID_ARGUMENT, "用户名和密码不能为空")
        }
        val candidates = apiPool.orderedCandidates().take(MAX_LOGIN_DOMAIN_ATTEMPTS)
        if (candidates.isEmpty()) {
            throw MangaException(MangaErrorCode.DOMAIN_UNAVAILABLE, "没有可用的 API 域名，请检查设置")
        }
        var lastError: MangaException? = null
        for (domain in candidates) {
            val ts = timestampSecProvider()
            val headers = JmCrypto.buildHeaders(ts, negotiatedVersion, JmCrypto.APP_TOKEN_SECRET)
            val formBody = FormBody.Builder()
                .add("username", cleanUser)
                .add("password", password)
                .build()
            val reqBuilder = Request.Builder()
                .url("$domain/login")
                .post(formBody)
                .header("User-Agent", MOBILE_USER_AGENT)
            headers.forEach { (k, v) -> reqBuilder.header(k, v) }

            try {
                val respWithCookies = executeStringRequestWithCookies(
                    client = loginHttpClient,
                    request = reqBuilder.build(),
                )
                val code = respWithCookies.code
                val body = respWithCookies.body
                val responseAvs = respWithCookies.avs
                if (code in 300..399) {
                    throw MangaException(
                        MangaErrorCode.AUTH_ERROR,
                        "登录请求被异常重定向（HTTP $code），已中止以保护账号安全",
                    )
                }
                if (code == 401 || code == 403) {
                    if (body.trimStart().startsWith("{")) {
                        throw MangaException(
                            MangaErrorCode.AUTH_ERROR,
                            "登录被拒绝（HTTP $code），请检查账号密码是否正确",
                        )
                    }
                    apiPool.reportFailure(domain)
                    lastError = MangaException(
                        MangaErrorCode.DOMAIN_UNAVAILABLE,
                        "节点 $domain 登录被拦截（HTTP $code），正在切换备用节点",
                    )
                    continue
                }
                if (code !in 200..299) {
                    apiPool.reportFailure(domain)
                    lastError = MangaException(
                        MangaErrorCode.HTTP_ERROR,
                        "节点 $domain 登录请求返回 HTTP $code",
                    )
                    continue
                }
                if (!body.trimStart().startsWith("{")) {
                    apiPool.reportFailure(domain)
                    lastError = MangaException(
                        MangaErrorCode.DOMAIN_UNAVAILABLE,
                        "节点 $domain 返回了非 API 页面（可能被拦截）",
                    )
                    continue
                }
                val (account, avs) = JmProtocol.parseLogin(
                    rawBody = body,
                    timestampSec = ts,
                    fallbackAvs = responseAvs,
                    candidateSecrets = candidateDataSecrets,
                )
                val companions = cookieJar?.extractResponseCompanionCookies(domain, respWithCookies.cookies)
                    ?: JmCookieJar.extractCompanionCookiesFromOkHttp(
                        origin = domain,
                        cookies = respWithCookies.cookies,
                        isTrustedUrl = JmCookieJar::isDefaultTrustedApiUrl,
                    )
                apiPool.reportSuccess(domain)
                apiPool.setDynamicPreferred(domain)
                // 换号登录时彻底清空旧号 CookieJar 后再写入新号 AVS 与本次响应伴随 Cookie
                cookieJar?.clear()
                cookieJar?.setAuthenticatedAvs(avs)
                if (companions.isNotEmpty()) {
                    cookieJar?.restoreCompanionCookies(companions, expectedOrigin = domain)
                }
                return JmLoginResult(
                    account = account,
                    avs = avs,
                    domain = domain,
                    companionCookies = companions,
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: MangaException) {
                // 明确的认证/凭据/3xx 错误绝不重试，防止账号锁定或泄露
                if (e.code == MangaErrorCode.AUTH_ERROR || e.code == MangaErrorCode.AUTH_REQUIRED) {
                    throw e
                }
                apiPool.reportFailure(domain)
                lastError = e
            } catch (e: IOException) {
                apiPool.reportFailure(domain)
                lastError = mapNetworkException(domain, e)
            }
        }
        throw lastError ?: MangaException(
            MangaErrorCode.DOMAIN_UNAVAILABLE,
            "所有 API 域名均不可用，请检查网络或系统代理/VPN 设置",
        )
    }

    /**
     * 校验/刷新当前已登录账号资料（`POST /login` 空表单 + 已有 `AVS`）。
     */
    suspend fun refreshAccount(
        existingAvs: String? = null,
        updateCookieJar: Boolean = false,
        onAuthObserved: ((domain: String, rotatedAvs: String?) -> Unit)? = null,
    ): JmLoginResult {
        val result = executeAuthenticatedApiAndParse(
            path = "/login",
            method = "POST",
            body = FormBody.Builder().build(),
            isWriteOperation = false,
            isAuthProbe = true,
            onAuthObserved = null,
            parser = { resp ->
                val (account, avs) = JmProtocol.parseLogin(
                    rawBody = resp.body,
                    timestampSec = resp.timestampSec,
                    fallbackAvs = resp.responseAvs ?: existingAvs,
                    candidateSecrets = candidateDataSecrets,
                )
                JmLoginResult(account = account, avs = avs, domain = resp.domain)
            },
        )
        apiPool.setDynamicPreferred(result.domain)
        if (updateCookieJar) {
            cookieJar?.setAuthenticatedAvs(result.avs)
        }
        onAuthObserved?.invoke(result.domain, result.avs)
        return result
    }

    /**
     * 受控会话校验（独立于业务请求重试链）：
     * - 优先在已登录权威域 `session.apiOrigin` 发起轻量 `POST /login` 空表单探针，必要时跨内置/自定义可信 API 域重试；
     * - 请求显式携带 AVS 与该 origin 同源匹配的伴随 Cookie，仅发往通过 [JmCookieJar] 白名单的可信 API origin；
     * - 仅当服务端以 API JSON 明确返回未登录且满足 [MangaSessionPolicy.isConfirmedExpired] 时才返回
     *   [JmSessionVerification.ConfirmedExpired]；网络/5xx/WAF/超时/解析异常一律返回 [JmSessionVerification.Inconclusive]；
     * - 校验成功时同步轮换 CookieJar 内 AVS 并持久化候选所需的资料与伴随 Cookie 到返回值。
     */
    suspend fun verifySession(session: MangaSessionSnapshot): JmSessionVerification {
        val candidates = MangaSessionPolicy.candidateOrigins(
            authoritativeOrigin = session.apiOrigin,
            poolOrigins = apiPool.knownOrigins(),
            isTrustedOrigin = ::isSessionProbeOriginTrusted,
        )
        if (candidates.isEmpty()) {
            return JmSessionVerification.Inconclusive(
                MangaException(MangaErrorCode.DOMAIN_UNAVAILABLE, "没有可用于校验会话的可信 API 域"),
            )
        }

        val explicitRejects = LinkedHashSet<String>()
        var inconclusiveCount = 0
        var lastError: MangaException? = null

        for (origin in candidates) {
            val originUrl = origin.toHttpUrlOrNull() ?: continue
            val cookieHeader = buildSessionProbeCookieHeader(originUrl, session)
            val ts = timestampSecProvider()
            val headers = JmCrypto.buildHeaders(ts, negotiatedVersion, JmCrypto.APP_TOKEN_SECRET)
            val reqBuilder = Request.Builder()
                .url("$origin/login")
                .post(FormBody.Builder().build())
                .header("User-Agent", MOBILE_USER_AGENT)
            headers.forEach { (k, v) -> reqBuilder.header(k, v) }
            if (cookieHeader.isNotEmpty()) {
                reqBuilder.header("Cookie", cookieHeader)
            }

            try {
                val resp = executeStringRequestWithCookies(
                    client = sessionProbeHttpClient,
                    request = reqBuilder.build(),
                )
                val code = resp.code
                val body = resp.body
                val isJson = body.trimStart().startsWith("{")
                if (code in 200..299 && isJson) {
                    val parsed = runCatching {
                        JmProtocol.parseLogin(
                            rawBody = body,
                            timestampSec = ts,
                            fallbackAvs = resp.avs ?: session.avsCookie,
                            candidateSecrets = candidateDataSecrets,
                        )
                    }
                    val failure = parsed.exceptionOrNull()
                    if (parsed.isSuccess) {
                        val (account, avs) = parsed.getOrThrow()
                        val mergedCompanions = mergeSessionProbeCompanions(session, origin, resp.cookies)
                        apiPool.reportSuccess(origin)
                        // CookieJar 的 AVS/伴随 Cookie 更新与首选域钉选由仓库在 epoch 校验通过后统一执行，
                        // 避免在途校验跨越显式登出/换号时污染新会话的内存 CookieJar 或域名池。
                        return JmSessionVerification.Valid(
                            JmLoginResult(
                                account = account,
                                avs = avs,
                                domain = origin,
                                companionCookies = mergedCompanions,
                            ),
                        )
                    }
                    if (failure is MangaException && failure.code == MangaErrorCode.AUTH_REQUIRED) {
                        explicitRejects.add(origin)
                        apiPool.reportFailure(origin)
                        lastError = failure
                        continue
                    }
                    inconclusiveCount++
                    apiPool.reportFailure(origin)
                    lastError = failure as? MangaException
                        ?: MangaException(MangaErrorCode.PARSE_ERROR, "节点 $origin 会话校验响应解析失败", failure)
                    continue
                }

                // 仅 HTTP 401 JSON 或非 3xx/5xx 的明确 JSON 未登录拒绝才计入显式拒绝；
                // 5xx/3xx 即便响应体带 JSON 错误或类似未登录文案也一律视为不可判定（Inconclusive）。
                val explicitJsonReject = isJson &&
                    code !in 300..399 &&
                    code !in 500..599 &&
                    (code == 401 || isExplicitJsonAuthRejection(body))
                if (explicitJsonReject) {
                    explicitRejects.add(origin)
                    apiPool.reportFailure(origin)
                    lastError = MangaException(MangaErrorCode.AUTH_REQUIRED, "节点 $origin 明确返回未登录")
                } else {
                    inconclusiveCount++
                    lastError = MangaException(
                        if (code in 300..399) MangaErrorCode.HTTP_ERROR else MangaErrorCode.DOMAIN_UNAVAILABLE,
                        "节点 $origin 会话校验返回无法确认的结果（HTTP $code）",
                    )
                    if (code !in 200..299) apiPool.reportFailure(origin)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: IOException) {
                inconclusiveCount++
                apiPool.reportFailure(origin)
                lastError = mapNetworkException(origin, e)
            }
        }

        return if (
            MangaSessionPolicy.isConfirmedExpired(
                authoritativeOrigin = session.apiOrigin,
                explicitRejectingOrigins = explicitRejects,
                inconclusiveCount = inconclusiveCount,
            )
        ) {
            JmSessionVerification.ConfirmedExpired(
                rejectingOrigins = explicitRejects.toList(),
                reason = if (session.apiOrigin.trim() in explicitRejects) {
                    "权威节点 $session.apiOrigin 确认会话未登录（共 ${explicitRejects.size} 个可信节点拒绝）"
                } else {
                    "多个独立可信节点一致确认会话未登录（${explicitRejects.joinToString()}）"
                },
            )
        } else {
            JmSessionVerification.Inconclusive(
                lastError ?: MangaException(MangaErrorCode.DOMAIN_UNAVAILABLE, "会话状态暂未确认，请稍后重试"),
            )
        }
    }

    private fun isSessionProbeOriginTrusted(origin: String): Boolean {
        val normalized = MangaConfig.normalizeOptionalOrigin(origin) ?: return false
        val url = normalized.toHttpUrlOrNull() ?: return false
        return isSessionProbeUrlTrusted(url)
    }

    private fun isSessionProbeUrlTrusted(url: okhttp3.HttpUrl): Boolean =
        cookieJar?.isTrustedUrl(url) ?: JmCookieJar.isDefaultTrustedApiUrl(url)

    private fun isExplicitJsonAuthRejection(body: String): Boolean {
        val obj = runCatching { JSONObject(body) }.getOrNull() ?: return false
        if (obj.optInt("code", -1) == 401) return true
        val msg = obj.optString("errorMsg").ifBlank { obj.optString("msg") }
        return JmProtocol.isAuthRequiredMessage(msg)
    }

    private fun buildSessionProbeCookieHeader(
        originUrl: okhttp3.HttpUrl,
        session: MangaSessionSnapshot,
    ): String {
        if (!isSessionProbeUrlTrusted(originUrl)) return ""
        val byName = LinkedHashMap<String, Cookie>()
        for (stored in session.companionCookies) {
            if (stored.name.equals(JmCookieJar.AVS_COOKIE_NAME, ignoreCase = true)) continue
            val built = JmCookieJar.buildOkHttpCookieOrNull(stored) ?: continue
            if (built.matches(originUrl)) {
                byName[built.name.lowercase()] = built
            }
        }
        val avsBuilder = Cookie.Builder()
            .name(JmCookieJar.AVS_COOKIE_NAME)
            .value(session.avsCookie.trim())
            .hostOnlyDomain(originUrl.host)
            .path("/")
        if (originUrl.isHttps) avsBuilder.secure()
        byName.remove(JmCookieJar.AVS_COOKIE_NAME.lowercase())
        byName[JmCookieJar.AVS_COOKIE_NAME.lowercase()] = avsBuilder.build()
        return byName.values.joinToString("; ") { "${it.name}=${it.value}" }
    }

    private fun mergeSessionProbeCompanions(
        session: MangaSessionSnapshot,
        origin: String,
        responseCookies: List<Cookie>,
    ): List<MangaStoredCookie> {
        val originUrl = origin.toHttpUrlOrNull() ?: return emptyList()
        val combined = ArrayList<Cookie>()
        for (stored in session.companionCookies) {
            val built = JmCookieJar.buildOkHttpCookieOrNull(stored) ?: continue
            if (built.matches(originUrl)) combined.add(built)
        }
        combined.addAll(responseCookies)
        return JmCookieJar.extractCompanionCookiesFromOkHttp(
            origin = origin,
            cookies = combined,
            isTrustedUrl = ::isSessionProbeUrlTrusted,
        )
    }

    suspend fun fetchFavorites(
        page: Int = 1,
        folderId: String = "0",
        order: MangaFavoriteOrder = MangaFavoriteOrder.FAVORITED,
        onAuthObserved: ((domain: String, rotatedAvs: String?) -> Unit)? = null,
    ): MangaFavoritesPage {
        val safePage = page.coerceAtLeast(1)
        val cleanFolder = folderId.trim().ifEmpty { "0" }
        val encodedFolder = withContext(Dispatchers.IO) {
            URLEncoder.encode(cleanFolder, StandardCharsets.UTF_8.name())
        }
        val path = "/favorite?page=$safePage&folder_id=$encodedFolder&o=${order.apiParam}"
        return executeAuthenticatedApiAndParse(
            path = path,
            method = "GET",
            body = null,
            isWriteOperation = false,
            onAuthObserved = onAuthObserved,
            parser = { resp ->
                JmProtocol.parseFavorites(
                    rawBody = resp.body,
                    timestampSec = resp.timestampSec,
                    folderId = cleanFolder,
                    order = order,
                    page = safePage,
                    candidateSecrets = candidateDataSecrets,
                )
            },
        )
    }

    /**
     * 幂等设置收藏状态（内置 Toggle 防误切自动回滚保护）：
     * - JM 服务端 `POST /favorite` 为 toggle 接口；
     * - 若返回 `type` 与期望相反（说明原本已处于目标状态，这次调用反切了），立即再调用一次 `POST /favorite` 恢复原状态。
     */
    suspend fun setFavorite(
        albumId: String,
        desiredAdded: Boolean,
        onAuthObserved: ((domain: String, rotatedAvs: String?) -> Unit)? = null,
    ): MangaFavoriteMutationResult {
        val cleanId = albumId.trim()
        if (cleanId.isEmpty() || !cleanId.all { it.isDigit() }) {
            throw MangaException(MangaErrorCode.INVALID_ARGUMENT, "无效的漫画 ID：$albumId")
        }
        val expectedType = if (desiredAdded) "add" else "remove"
        val oppositeType = if (desiredAdded) "remove" else "add"

        val first = toggleFavoriteOnce(cleanId, onAuthObserved)
        if (first.type == expectedType) {
            return MangaFavoriteMutationResult(
                albumId = cleanId,
                desiredAdded = desiredAdded,
                appliedType = expectedType,
                alreadyInTargetState = false,
                message = first.msg.ifBlank { if (desiredAdded) "已加入收藏" else "已取消收藏" },
            )
        }
        if (first.type == oppositeType) {
            // 原状态已符合目标，刚才 toggle 发生了反切：立即二次调用回滚恢复！
            val rollback = try {
                toggleFavoriteOnce(cleanId, onAuthObserved)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Throwable) {
                throw MangaException(
                    MangaErrorCode.FAVORITE_STATE_MISMATCH,
                    "收藏状态出现反切且自动恢复失败，请手动在收藏夹中核对 JM$cleanId 的收藏状态",
                    e,
                )
            }
            if (rollback.type == expectedType) {
                return MangaFavoriteMutationResult(
                    albumId = cleanId,
                    desiredAdded = desiredAdded,
                    appliedType = expectedType,
                    alreadyInTargetState = true,
                    message = if (desiredAdded) "该漫画原本已在收藏夹中" else "该漫画原本未在收藏夹中",
                )
            }
            throw MangaException(
                MangaErrorCode.FAVORITE_STATE_MISMATCH,
                "收藏状态自动恢复结果未确认（返回 ${rollback.type.ifBlank { "未知" }}），请手动核对 JM$cleanId",
            )
        }
        throw MangaException(
            MangaErrorCode.FAVORITE_STATE_MISMATCH,
            first.msg.ifBlank { "服务端未返回明确的收藏状态变更结果，请稍后核对" },
        )
    }

    private suspend fun toggleFavoriteOnce(
        cleanAlbumId: String,
        onAuthObserved: ((domain: String, rotatedAvs: String?) -> Unit)? = null,
    ): JmProtocol.JmFavoriteRawResult {
        return executeAuthenticatedApiAndParse(
            path = "/favorite",
            method = "POST",
            body = FormBody.Builder().add("aid", cleanAlbumId).build(),
            isWriteOperation = true,
            onAuthObserved = onAuthObserved,
            parser = { resp ->
                JmProtocol.parseFavoriteMutation(
                    rawBody = resp.body,
                    timestampSec = resp.timestampSec,
                    candidateSecrets = candidateDataSecrets,
                )
            },
        )
    }

    suspend fun createFavoriteFolder(
        folderName: String,
        onAuthObserved: ((domain: String, rotatedAvs: String?) -> Unit)? = null,
    ): MangaFolderMutationResult {
        val cleanName = folderName.trim()
        if (cleanName.isEmpty() || cleanName.length > MAX_FOLDER_NAME_LEN) {
            throw MangaException(
                MangaErrorCode.INVALID_ARGUMENT,
                "收藏夹名称长度需在 1 到 $MAX_FOLDER_NAME_LEN 个字符之间",
            )
        }
        val (_, msg) = executeAuthenticatedApiAndParse(
            path = "/favorite_folder",
            method = "POST",
            body = FormBody.Builder()
                .add("type", "add")
                .add("folder_name", cleanName)
                .build(),
            isWriteOperation = true,
            retryOnGatewayError = false,
            onAuthObserved = onAuthObserved,
            parser = { resp ->
                JmProtocol.parseFavoriteFolderMutation(
                    rawBody = resp.body,
                    timestampSec = resp.timestampSec,
                    candidateSecrets = candidateDataSecrets,
                )
            },
        )
        return MangaFolderMutationResult(
            action = "create",
            folderName = cleanName,
            message = msg.ifBlank { "已新建收藏夹「$cleanName」" },
        )
    }

    suspend fun moveFavoriteToFolder(
        albumId: String,
        folderId: String,
        onAuthObserved: ((domain: String, rotatedAvs: String?) -> Unit)? = null,
    ): MangaFolderMutationResult {
        val cleanAlbum = albumId.trim()
        val cleanFolder = folderId.trim()
        if (cleanAlbum.isEmpty() || !cleanAlbum.all { it.isDigit() }) {
            throw MangaException(MangaErrorCode.INVALID_ARGUMENT, "无效的漫画 ID：$albumId")
        }
        if (cleanFolder.isEmpty() || !cleanFolder.all { it.isDigit() }) {
            throw MangaException(MangaErrorCode.INVALID_ARGUMENT, "无效的收藏夹 ID：$folderId")
        }
        val (_, msg) = executeAuthenticatedApiAndParse(
            path = "/favorite_folder",
            method = "POST",
            body = FormBody.Builder()
                .add("type", "move")
                .add("folder_id", cleanFolder)
                .add("aid", cleanAlbum)
                .build(),
            isWriteOperation = true,
            onAuthObserved = onAuthObserved,
            parser = { resp ->
                JmProtocol.parseFavoriteFolderMutation(
                    rawBody = resp.body,
                    timestampSec = resp.timestampSec,
                    candidateSecrets = candidateDataSecrets,
                )
            },
        )
        return MangaFolderMutationResult(
            action = "move",
            folderId = cleanFolder,
            albumId = cleanAlbum,
            message = msg.ifBlank { "已将 JM$cleanAlbum 移入目标收藏夹" },
        )
    }

    suspend fun deleteFavoriteFolder(
        folderId: String,
        onAuthObserved: ((domain: String, rotatedAvs: String?) -> Unit)? = null,
    ): MangaFolderMutationResult {
        val cleanFolder = folderId.trim()
        if (cleanFolder.isEmpty() || !cleanFolder.all { it.isDigit() }) {
            throw MangaException(MangaErrorCode.INVALID_ARGUMENT, "无效的收藏夹 ID：$folderId")
        }
        if (cleanFolder == "0") {
            throw MangaException(MangaErrorCode.INVALID_ARGUMENT, "默认「全部收藏」夹不可删除")
        }
        val (_, msg) = executeAuthenticatedApiAndParse(
            path = "/favorite_folder",
            method = "POST",
            body = FormBody.Builder()
                .add("type", "del")
                .add("folder_id", cleanFolder)
                .build(),
            isWriteOperation = true,
            onAuthObserved = onAuthObserved,
            parser = { resp ->
                JmProtocol.parseFavoriteFolderMutation(
                    rawBody = resp.body,
                    timestampSec = resp.timestampSec,
                    candidateSecrets = candidateDataSecrets,
                )
            },
        )
        return MangaFolderMutationResult(
            action = "delete",
            folderId = cleanFolder,
            message = msg.ifBlank { "已删除收藏夹" },
        )
    }

    suspend fun dailyCheckin(
        userId: String,
        onAuthObserved: ((domain: String, rotatedAvs: String?) -> Unit)? = null,
    ): MangaCheckinResult {
        val cleanUid = userId.trim()
        if (cleanUid.isEmpty()) {
            throw MangaException(MangaErrorCode.AUTH_REQUIRED, "缺少用户 UID，请重新登录禁漫账号")
        }
        val encodedUid = withContext(Dispatchers.IO) {
            URLEncoder.encode(cleanUid, StandardCharsets.UTF_8.name())
        }
        val dailyId = executeAuthenticatedApiAndParse(
            path = "/daily?user_id=$encodedUid",
            method = "GET",
            body = null,
            isWriteOperation = false,
            onAuthObserved = onAuthObserved,
            parser = { infoResp ->
                JmProtocol.parseDailyInfo(
                    rawBody = infoResp.body,
                    timestampSec = infoResp.timestampSec,
                    candidateSecrets = candidateDataSecrets,
                )
            },
        )

        return executeAuthenticatedApiAndParse(
            path = "/daily_chk",
            method = "POST",
            body = FormBody.Builder()
                .add("user_id", cleanUid)
                .add("daily_id", dailyId)
                .build(),
            isWriteOperation = true,
            onAuthObserved = onAuthObserved,
            parser = { chkResp ->
                JmProtocol.parseDailyCheckin(
                    rawBody = chkResp.body,
                    timestampSec = chkResp.timestampSec,
                    dailyId = dailyId,
                    candidateSecrets = candidateDataSecrets,
                )
            },
        )
    }

    private data class AuthApiResponse(
        val domain: String,
        val timestampSec: Long,
        val body: String,
        val responseAvs: String?,
    )

    /**
     * 认证 API 统一执行与解析器（R1）：
     * - 单镜像 HTTP 401 或 JSON 级 `請先登入` 绝不立即清空本地 AVS；
     * - 非 JSON 的 401 视为镜像拦截故障并切换备用镜像；
     * - 仅在解析成功且确认非 `AUTH_REQUIRED` 后才调用 `apiPool.reportSuccess(domain)`；
     * - 若读接口在所有镜像均失败且出现 JSON 级 `AUTH_REQUIRED`（或写接口遇 `AUTH_REQUIRED`），
     *   自动发起一次 `POST /login` 空表单探针二次确认会话是否真正失效，避免单镜像会话不同步误踢登录。
     */
    private suspend fun <T> executeAuthenticatedApiAndParse(
        path: String,
        method: String,
        body: RequestBody?,
        isWriteOperation: Boolean,
        retryOnGatewayError: Boolean = true,
        isAuthProbe: Boolean = false,
        onAuthObserved: ((domain: String, rotatedAvs: String?) -> Unit)? = null,
        parser: (AuthApiResponse) -> T,
    ): T {
        val allCandidates = apiPool.orderedCandidates()
        if (allCandidates.isEmpty()) {
            throw MangaException(MangaErrorCode.DOMAIN_UNAVAILABLE, "没有可用的 API 域名，请检查设置")
        }
        val candidates = if (isWriteOperation) {
            val limit = if (retryOnGatewayError) MAX_WRITE_DOMAIN_ATTEMPTS else 1
            allCandidates.take(limit)
        } else {
            allCandidates
        }
        var lastError: MangaException? = null
        var lastNonAuthError: MangaException? = null
        var authRequiredError: MangaException? = null
        var jsonAuthRequiredCount = 0

        for (domain in candidates) {
            val ts = timestampSecProvider()
            val headers = JmCrypto.buildHeaders(ts, negotiatedVersion, JmCrypto.APP_TOKEN_SECRET)
            val reqBuilder = Request.Builder()
                .url("$domain$path")
                .header("User-Agent", MOBILE_USER_AGENT)
            headers.forEach { (k, v) -> reqBuilder.header(k, v) }
            if (method == "POST") {
                reqBuilder.post(body ?: FormBody.Builder().build())
            } else {
                reqBuilder.get()
            }

            try {
                val respWithCookies = executeStringRequestWithCookies(
                    client = noRedirectHttpClient,
                    request = reqBuilder.build(),
                )
                val code = respWithCookies.code
                val respBody = respWithCookies.body
                val respAvs = respWithCookies.avs
                if (code == 401) {
                    apiPool.reportFailure(domain)
                    if (respBody.trimStart().startsWith("{")) {
                        jsonAuthRequiredCount += 1
                        val authErr = MangaException(
                            MangaErrorCode.AUTH_REQUIRED,
                            "禁漫登录状态已过期，请前往「设置 → Magic Room → 禁漫阅读器」重新登录",
                        )
                        authRequiredError = authErr
                        lastError = authErr
                        if (isWriteOperation) break
                        continue
                    }
                    val mirrorErr = MangaException(
                        MangaErrorCode.DOMAIN_UNAVAILABLE,
                        "节点 $domain 返回非 API 401 响应（可能被拦截）",
                    )
                    lastNonAuthError = mirrorErr
                    lastError = mirrorErr
                    if (isWriteOperation) break
                    continue
                }
                if (code in 300..399) {
                    val redirectErr = MangaException(
                        MangaErrorCode.HTTP_ERROR,
                        "认证请求被异常重定向（HTTP $code），已中止以保护登录会话",
                    )
                    lastNonAuthError = redirectErr
                    throw redirectErr
                }
                if (code == 403) {
                    apiPool.reportFailure(domain)
                    val err403 = MangaException(
                        MangaErrorCode.HTTP_ERROR,
                        "节点 $domain 拒绝访问（HTTP 403），请检查代理或切换域名",
                    )
                    lastNonAuthError = err403
                    lastError = err403
                    if (isWriteOperation) break
                    continue
                }
                if (code !in 200..299) {
                    apiPool.reportFailure(domain)
                    val errHttp = MangaException(
                        MangaErrorCode.HTTP_ERROR,
                        "节点 $domain 返回 HTTP $code",
                    )
                    lastNonAuthError = errHttp
                    lastError = errHttp
                    // 写操作仅在允许且为明确网关故障（502/503/504）时才尝试备用节点；非幂等建夹直接中止防重
                    if (isWriteOperation && (!retryOnGatewayError || code !in setOf(502, 503, 504))) break
                    continue
                }
                if (!respBody.trimStart().startsWith("{")) {
                    apiPool.reportFailure(domain)
                    val nonJsonErr = MangaException(
                        MangaErrorCode.DOMAIN_UNAVAILABLE,
                        "节点 $domain 返回了非 API 页面（可能被拦截）",
                    )
                    lastNonAuthError = nonJsonErr
                    lastError = nonJsonErr
                    if (isWriteOperation) break
                    continue
                }

                val authResp = AuthApiResponse(domain, ts, respBody, respAvs)
                val parsed = try {
                    parser(authResp)
                } catch (e: MangaException) {
                    if (e.code == MangaErrorCode.AUTH_REQUIRED) {
                        apiPool.reportFailure(domain)
                        jsonAuthRequiredCount += 1
                        authRequiredError = e
                        lastError = e
                        if (isWriteOperation) break
                        continue
                    }
                    throw e
                }
                // 确认响应解析成功且非 AUTH_REQUIRED 才标记节点健康并回调观察到的会话信息
                apiPool.reportSuccess(domain)
                onAuthObserved?.invoke(domain, respAvs)
                return parsed
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: MangaException) {
                if (e.code == MangaErrorCode.AUTH_ERROR || e.code == MangaErrorCode.INVALID_ARGUMENT) {
                    throw e
                }
                if (e.code == MangaErrorCode.HTTP_ERROR && e.message.contains("重定向")) {
                    throw e
                }
                apiPool.reportFailure(domain)
                lastNonAuthError = e
                lastError = e
                if (isWriteOperation) break
            } catch (e: IOException) {
                apiPool.reportFailure(domain)
                val netErr = mapNetworkException(domain, e)
                lastNonAuthError = netErr
                lastError = netErr
                // 连接级超时/中断时写操作不再重放，避免服务端已收到却重复 toggle
                if (isWriteOperation && e is SocketTimeoutException) break
            }
        }

        if (jsonAuthRequiredCount > 0) {
            val confirmedAuthErr = authRequiredError ?: MangaException(
                MangaErrorCode.AUTH_REQUIRED,
                "禁漫登录状态已过期，请前往「设置 → Magic Room → 禁漫阅读器」重新登录",
            )
            if (isAuthProbe) {
                // 探针本身：单候选节点或 >=2 个候选节点确认过期，或者没有其他节点因网络故障未验证，才确认真正过期
                val confirmedAcrossPool = candidates.size == 1 ||
                    jsonAuthRequiredCount >= 2 ||
                    lastNonAuthError == null
                if (confirmedAcrossPool) {
                    throw confirmedAuthErr
                }
                throw lastNonAuthError
            }
            // 普通业务接口遇到 JSON 级 AUTH_REQUIRED：执行 POST /login 探针二次确认
            val probeAlive = probeSessionAliveWithLogin(onAuthObserved)
            if (probeAlive) {
                throw MangaException(
                    MangaErrorCode.DOMAIN_UNAVAILABLE,
                    "当前节点会话暂未同步，登录仍然有效，请稍后重试",
                )
            }
            throw confirmedAuthErr
        }

        throw lastError ?: MangaException(
            MangaErrorCode.DOMAIN_UNAVAILABLE,
            "所有 API 域名均不可用，请检查网络或系统代理/VPN 设置",
        )
    }

    /**
     * 使用当前 AVS 发起 `POST /login` 空表单探针：
     * - 返回 `true`：至少有一个镜像确认当前会话仍然有效（并同步最新 AVS/首选域）；
     * - 返回 `false`：探针明确确认会话已过期（`AUTH_REQUIRED`）；
     * - 若探针遭遇网络/5xx/非JSON 等无法确认的故障，直接抛出该非认证异常，绝不误判过期。
     */
    private suspend fun probeSessionAliveWithLogin(
        onAuthObserved: ((domain: String, rotatedAvs: String?) -> Unit)? = null,
    ): Boolean {
        return try {
            val res = refreshAccount(
                existingAvs = cookieJar?.currentAuthenticatedAvs(),
                updateCookieJar = false,
                onAuthObserved = onAuthObserved,
            )
            res.avs.isNotBlank()
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: MangaException) {
            if (e.code == MangaErrorCode.AUTH_REQUIRED) {
                false
            } else {
                throw e
            }
        }
    }

    private suspend fun ensureSettingInitializedBestEffort() {
        if (settingInitialized) return
        try {
            fetchSetting(forceRefresh = false)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            // 不阻塞首次调用，让主请求按域名池继续尝试
        }
    }

    private data class ApiResponseTriple(
        val domain: String,
        val timestampSec: Long,
        val body: String,
    )

    private suspend fun executeApiWithFailover(
        path: String,
        secret: String = JmCrypto.APP_TOKEN_SECRET,
        isSettingCall: Boolean = false,
        allowRetryWithSettingRefresh: Boolean = true,
        expectJsonCode200: Boolean = true,
    ): ApiResponseTriple {
        val candidates = apiPool.orderedCandidates()
        if (candidates.isEmpty()) {
            throw MangaException(MangaErrorCode.DOMAIN_UNAVAILABLE, "没有可用的 API 域名，请检查设置")
        }
        var lastError: MangaException? = null
        var refreshedSettingOnce = false

        for (domain in candidates) {
            var attemptOnDomain = 0
            while (attemptOnDomain < 2) {
                attemptOnDomain++
                val ts = timestampSecProvider()
                val headers = JmCrypto.buildHeaders(ts, negotiatedVersion, secret)
                val reqBuilder = Request.Builder()
                    .url("$domain$path")
                    .header("User-Agent", MOBILE_USER_AGENT)
                headers.forEach { (k, v) -> reqBuilder.header(k, v) }

                try {
                    val (code, body) = executeStringRequest(reqBuilder.build())
                    if (code == 401 || code == 403) {
                        if (allowRetryWithSettingRefresh && !isSettingCall && !refreshedSettingOnce && attemptOnDomain == 1) {
                            refreshedSettingOnce = true
                            runCatching { refreshSettingOnDomain(domain) }
                            continue
                        }
                        apiPool.reportFailure(domain)
                        lastError = MangaException(
                            MangaErrorCode.HTTP_ERROR,
                            "节点 $domain 拒绝访问（HTTP $code），请检查代理或切换域名",
                        )
                        break
                    }
                    if (code !in 200..299) {
                        apiPool.reportFailure(domain)
                        lastError = MangaException(
                            MangaErrorCode.HTTP_ERROR,
                            "节点 $domain 返回 HTTP $code",
                        )
                        break
                    }
                    if (expectJsonCode200 && !body.trimStart().startsWith("{")) {
                        apiPool.reportFailure(domain)
                        lastError = MangaException(
                            MangaErrorCode.DOMAIN_UNAVAILABLE,
                            "节点 $domain 返回了非 API 页面（可能被拦截）",
                        )
                        break
                    }
                    apiPool.reportSuccess(domain)
                    return ApiResponseTriple(domain, ts, body)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: MangaException) {
                    apiPool.reportFailure(domain)
                    lastError = e
                    break
                } catch (e: IOException) {
                    apiPool.reportFailure(domain)
                    lastError = mapNetworkException(domain, e)
                    break
                }
            }
        }
        throw lastError ?: MangaException(
            MangaErrorCode.DOMAIN_UNAVAILABLE,
            "所有 API 域名均不可用，请检查网络或系统代理/VPN 设置",
        )
    }

    private suspend fun refreshSettingOnDomain(domain: String) {
        val ts = timestampSecProvider()
        val headers = JmCrypto.buildHeaders(ts, negotiatedVersion, JmCrypto.APP_TOKEN_SECRET)
        val reqBuilder = Request.Builder()
            .url("$domain/setting")
            .header("User-Agent", MOBILE_USER_AGENT)
        headers.forEach { (k, v) -> reqBuilder.header(k, v) }
        val (code, body) = executeStringRequest(reqBuilder.build())
        if (code in 200..299) {
            val info = JmProtocol.parseSetting(body, ts, candidateDataSecrets)
            info.version?.takeIf { it.isNotBlank() }?.let { negotiatedVersion = it }
            info.imgHost?.let { host ->
                MangaConfig.normalizeOptionalOrigin(host)?.let { imagePool.setDynamicPreferred(it) }
            }
            settingInitialized = true
        }
    }

    private suspend fun fetchBinaryWithImageHostFailover(paths: List<String>): ByteArray {
        val hosts = imagePool.orderedCandidates()
        if (hosts.isEmpty()) {
            throw MangaException(MangaErrorCode.DOMAIN_UNAVAILABLE, "没有可用的图床域名")
        }
        var lastError: MangaException? = null
        for (host in hosts) {
            var hostFailed = false
            for (path in paths) {
                val request = Request.Builder()
                    .url("$host$path")
                    .header("User-Agent", MOBILE_USER_AGENT)
                    .header("Accept", "image/webp,image/jpeg,image/png,image/*,*/*;q=0.8")
                    .build()
                try {
                    val (code, bytes) = executeBytesRequest(request)
                    if (code in 200..299 && JmScramble.detectImageMime(bytes) != null) {
                        imagePool.reportSuccess(host)
                        return bytes
                    }
                    if (code == 404 && paths.size > 1) {
                        // 尝试下一个备选路径（如 _3x4.jpg -> .jpg）
                        lastError = MangaException(MangaErrorCode.NOT_FOUND, "图片不存在（HTTP 404）")
                        continue
                    }
                    hostFailed = true
                    lastError = MangaException(
                        MangaErrorCode.IMAGE_DECODE,
                        if (code in 200..299) "图床返回了无效图片内容" else "图床返回 HTTP $code",
                    )
                    break
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: MangaException) {
                    hostFailed = true
                    lastError = e
                    break
                } catch (e: IOException) {
                    hostFailed = true
                    lastError = mapNetworkException(host, e)
                    break
                }
            }
            if (hostFailed) {
                imagePool.reportFailure(host)
            }
        }
        throw lastError ?: MangaException(
            MangaErrorCode.NETWORK,
            "图片下载失败，请检查网络连接或系统代理/VPN",
        )
    }

    private suspend fun executeStringRequest(request: Request): Pair<Int, String> =
        withContext(Dispatchers.IO) {
            executeCall(httpClient, request) { response ->
                val code = response.code
                val bytes = readBoundedBytes(response, MAX_TEXT_RESPONSE_BYTES)
                val charset = response.body.contentType()?.charset(StandardCharsets.UTF_8)
                    ?: StandardCharsets.UTF_8
                code to String(bytes, charset)
            }
        }

    private data class HttpResponseWithCookies(
        val code: Int,
        val body: String,
        val avs: String?,
        val cookies: List<Cookie>,
    )

    private suspend fun executeStringRequestWithCookies(
        client: OkHttpClient,
        request: Request,
    ): HttpResponseWithCookies =
        withContext(Dispatchers.IO) {
            executeCall(client, request) { response ->
                val code = response.code
                val bytes = readBoundedBytes(response, MAX_TEXT_RESPONSE_BYTES)
                val charset = response.body.contentType()?.charset(StandardCharsets.UTF_8)
                    ?: StandardCharsets.UTF_8
                val parsedCookies = Cookie.parseAll(request.url, response.headers)
                val avs = parsedCookies
                    .firstOrNull { it.name.equals(JmCookieJar.AVS_COOKIE_NAME, ignoreCase = true) }
                    ?.value
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                HttpResponseWithCookies(
                    code = code,
                    body = String(bytes, charset),
                    avs = avs,
                    cookies = parsedCookies,
                )
            }
        }

    private suspend fun executeBytesRequest(request: Request): Pair<Int, ByteArray> =
        withContext(Dispatchers.IO) {
            executeCall(httpClient, request) { response ->
                val code = response.code
                val bytes = readBoundedBytes(response, MAX_IMAGE_RESPONSE_BYTES)
                code to bytes
            }
        }

    private fun readBoundedBytes(response: Response, maxBytes: Int): ByteArray {
        val body = response.body
        val declaredLen = body.contentLength()
        if (declaredLen > maxBytes) {
            throw MangaException(
                MangaErrorCode.HTTP_ERROR,
                "服务端响应体积超出安全上限（$declaredLen > $maxBytes 字节）",
            )
        }
        val input = body.byteStream()
        val out = ByteArrayOutputStream(
            if (declaredLen in 1..maxBytes) declaredLen.toInt() else 8192,
        )
        val buffer = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            total += read
            if (total > maxBytes) {
                throw MangaException(
                    MangaErrorCode.HTTP_ERROR,
                    "服务端响应体积超出安全上限（>$maxBytes 字节）",
                )
            }
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private suspend fun <T> executeCall(
        client: OkHttpClient,
        request: Request,
        mapper: (Response) -> T,
    ): T = suspendCancellableCoroutine { cont ->
        val call = client.newCall(request)
        cont.invokeOnCancellation {
            runCatching { call.cancel() }
        }
        call.enqueue(
            object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) {
                        cont.resumeWithException(e)
                    }
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use { resp ->
                        try {
                            val mapped = mapper(resp)
                            if (cont.isActive) {
                                cont.resume(mapped)
                            }
                        } catch (t: Throwable) {
                            if (cont.isActive) {
                                cont.resumeWithException(t)
                            }
                        }
                    }
                }
            },
        )
    }

    private fun mapNetworkException(domain: String, e: IOException): MangaException {
        val hint = when (e) {
            is SocketTimeoutException -> "连接超时（$domain），请检查网络或系统代理/VPN"
            is SSLException -> "TLS 握手失败（$domain），请检查网络或代理设置"
            else -> "网络请求失败（$domain）：${e.message ?: e.javaClass.simpleName}，请检查网络或 VPN/代理"
        }
        return MangaException(MangaErrorCode.NETWORK, hint, e)
    }

    companion object {
        const val MAX_TEXT_RESPONSE_BYTES = 2 * 1024 * 1024
        const val MAX_IMAGE_RESPONSE_BYTES = 32 * 1024 * 1024
        const val MAX_FOLDER_NAME_LEN = 40
        private const val MAX_LOGIN_DOMAIN_ATTEMPTS = 2
        private const val MAX_WRITE_DOMAIN_ATTEMPTS = 2
        const val MOBILE_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

        fun defaultHttpClient(cookieJar: JmCookieJar): OkHttpClient = OkHttpClient.Builder()
            .cookieJar(cookieJar)
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }
}
