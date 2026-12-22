package io.github.qilaiwing.eta.agent.pixiv

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/**
 * Pixiv Android App API 与 pximg 图床客户端：
 * - 统一注入官方移动端请求头与 `X-Client-Time` / `X-Client-Hash`；
 * - 遇到 401 时触发一次单飞强制 refresh 并重放请求；
 * - 遇到 429 直接抛 `RATE_LIMITED`，绝不死循环重试；
 * - 图片下载强制携带 `Referer: https://app-api.pixiv.net/` 并校验魔数。
 */
internal class PixivClient(
    private val httpClient: OkHttpClient = defaultHttpClient(),
    private val authManager: PixivAuthManager,
    private val apiBaseUrl: String = PixivProtocol.DEFAULT_API_BASE_URL,
    private val clockMs: () -> Long = System::currentTimeMillis,
) {
    private val baseHttpUrl: HttpUrl = apiBaseUrl.trimEnd('/').toHttpUrl()

    suspend fun searchIllust(
        word: String,
        target: PixivSearchTarget = PixivSearchTarget.PARTIAL_TAG,
        sort: PixivSearchSort = PixivSearchSort.POPULAR_DESC,
        duration: String? = null,
        minBookmarks: Int? = null,
        hideAi: Boolean = true,
        page: Int = 1,
        allowPopularPreviewFallback: Boolean = true,
    ): PixivIllustListResult {
        val effectiveWord = applyMinBookmarksSuffix(word.trim(), minBookmarks)
        if (effectiveWord.isEmpty()) {
            throw PixivException(PixivErrorCode.INVALID_ARGUMENT, "搜索关键词不能为空")
        }
        val safePage = page.coerceIn(1, 20)
        val isPremium = authManager.currentAccount()?.isPremium == true

        if (sort == PixivSearchSort.POPULAR_DESC && !isPremium && allowPopularPreviewFallback && safePage == 1) {
            return try {
                fetchPopularPreview(
                    word = effectiveWord,
                    target = target,
                    duration = duration,
                    hideAi = hideAi,
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Throwable) {
                // 若 popular-preview 失败（非认证/限流错误），回退到 date_desc 正常搜索并诚实标注排序
                if (err is PixivException && (err.code == PixivErrorCode.AUTH_REQUIRED || err.code == PixivErrorCode.RATE_LIMITED)) {
                    throw err
                }
                executeStandardSearch(
                    word = effectiveWord,
                    target = target,
                    sort = PixivSearchSort.DATE_DESC,
                    duration = duration,
                    hideAi = hideAi,
                    page = safePage,
                    sortDowngradeNote = "热门预览接口暂不可用，已自动降级为按最新排序（date_desc）。",
                )
            }
        }

        val downgradedNonPremiumPopular = sort == PixivSearchSort.POPULAR_DESC && !isPremium
        val resolvedSort = if (downgradedNonPremiumPopular) {
            PixivSearchSort.DATE_DESC
        } else {
            sort
        }
        val downgradeNote = if (downgradedNonPremiumPopular) {
            "非 Pixiv 会员第 ${safePage} 页起不支持热门翻页，已自动降级为按最新排序（date_desc）。"
        } else {
            null
        }
        return try {
            executeStandardSearch(
                word = effectiveWord,
                target = target,
                sort = resolvedSort,
                duration = duration,
                hideAi = hideAi,
                page = safePage,
                sortDowngradeNote = downgradeNote,
            )
        } catch (e: PixivException) {
            if (sort == PixivSearchSort.POPULAR_DESC &&
                allowPopularPreviewFallback &&
                safePage == 1 &&
                (e.httpStatus == 400 || e.httpStatus == 403)
            ) {
                fetchPopularPreview(
                    word = effectiveWord,
                    target = target,
                    duration = duration,
                    hideAi = hideAi,
                )
            } else {
                throw e
            }
        }
    }

    private suspend fun executeStandardSearch(
        word: String,
        target: PixivSearchTarget,
        sort: PixivSearchSort,
        duration: String?,
        hideAi: Boolean,
        page: Int,
        sortDowngradeNote: String? = null,
    ): PixivIllustListResult {
        // Pixiv App API 实测语义：search_ai_type=1 表示隐藏 AI 生成作品，0 表示显示 AI 作品
        val urlBuilder = baseHttpUrl.newBuilder()
            .addPathSegments("v1/search/illust")
            .addQueryParameter("word", word)
            .addQueryParameter("search_target", target.apiValue)
            .addQueryParameter("sort", sort.wireValue)
            .addQueryParameter("filter", "for_android")
            .addQueryParameter("search_ai_type", if (hideAi) "1" else "0")
        duration?.trim()?.takeIf { it.isNotEmpty() }?.let {
            urlBuilder.addQueryParameter("duration", it)
        }
        if (page > 1) {
            urlBuilder.addQueryParameter("offset", ((page - 1) * PAGE_SIZE).toString())
        }
        val body = executeAuthorizedGet(urlBuilder.build())
        val (rawItems, nextUrl) = PixivProtocol.parseIllustList(body)
        val items = if (hideAi) rawItems.filterNot { it.isAiGenerated } else rawItems
        return PixivIllustListResult(
            items = items,
            nextUrl = nextUrl,
            page = page,
            total = items.size,
            isPopularPreview = false,
            effectiveSort = sort,
            note = sortDowngradeNote,
        )
    }

    private suspend fun fetchPopularPreview(
        word: String,
        target: PixivSearchTarget,
        duration: String?,
        hideAi: Boolean,
    ): PixivIllustListResult {
        val urlBuilder = baseHttpUrl.newBuilder()
            .addPathSegments("v1/search/popular-preview/illust")
            .addQueryParameter("word", word)
            .addQueryParameter("search_target", target.apiValue)
            .addQueryParameter("filter", "for_android")
            .addQueryParameter("search_ai_type", if (hideAi) "1" else "0")
        duration?.trim()?.takeIf { it.isNotEmpty() }?.let {
            urlBuilder.addQueryParameter("duration", it)
        }
        val body = executeAuthorizedGet(urlBuilder.build())
        val (rawItems, nextUrl) = PixivProtocol.parseIllustList(body)
        val items = if (hideAi) rawItems.filterNot { it.isAiGenerated } else rawItems
        return PixivIllustListResult(
            items = items,
            nextUrl = nextUrl,
            page = 1,
            total = items.size,
            isPopularPreview = true,
            effectiveSort = PixivSearchSort.POPULAR_DESC,
        )
    }

    suspend fun fetchRanking(
        mode: PixivRankingMode = PixivRankingMode.DAY,
        date: String? = null,
        page: Int = 1,
    ): PixivIllustListResult {
        val safePage = page.coerceIn(1, 20)
        val urlBuilder = baseHttpUrl.newBuilder()
            .addPathSegments("v1/illust/ranking")
            .addQueryParameter("mode", mode.wireValue)
            .addQueryParameter("filter", "for_android")
        date?.trim()?.takeIf { it.isNotEmpty() }?.let {
            urlBuilder.addQueryParameter("date", it)
        }
        if (safePage > 1) {
            urlBuilder.addQueryParameter("offset", ((safePage - 1) * PAGE_SIZE).toString())
        }
        val body = executeAuthorizedGet(urlBuilder.build())
        val (items, nextUrl) = PixivProtocol.parseIllustList(body)
        return PixivIllustListResult(
            items = items,
            nextUrl = nextUrl,
            page = safePage,
            total = items.size,
        )
    }

    suspend fun fetchIllustDetail(illustId: String): PixivIllust {
        val cleanId = PixivUrlParser.parseIllustId(illustId)
            ?: throw PixivException(PixivErrorCode.INVALID_ARGUMENT, "作品 ID 格式不正确")
        val url = baseHttpUrl.newBuilder()
            .addPathSegments("v1/illust/detail")
            .addQueryParameter("illust_id", cleanId)
            .build()
        val body = executeAuthorizedGet(url)
        return PixivProtocol.parseIllustDetailResponse(body)
    }

    suspend fun fetchUserDetail(userId: String): PixivUserDetail {
        val cleanId = PixivUrlParser.parseArtistId(userId)
            ?: throw PixivException(PixivErrorCode.INVALID_ARGUMENT, "画师 ID 格式不正确")
        val url = baseHttpUrl.newBuilder()
            .addPathSegments("v1/user/detail")
            .addQueryParameter("user_id", cleanId)
            .addQueryParameter("filter", "for_android")
            .build()
        val body = executeAuthorizedGet(url)
        return PixivProtocol.parseUserDetailResponse(body)
    }

    suspend fun searchUsers(word: String): List<PixivUserDetail> {
        val cleanWord = word.trim()
        if (cleanWord.isEmpty()) {
            throw PixivException(PixivErrorCode.INVALID_ARGUMENT, "画师名称不能为空")
        }
        val url = baseHttpUrl.newBuilder()
            .addPathSegments("v1/search/user")
            .addQueryParameter("word", cleanWord)
            .addQueryParameter("filter", "for_android")
            .build()
        val body = executeAuthorizedGet(url)
        return PixivProtocol.parseUserSearchResponse(body)
    }

    suspend fun fetchArtist(
        userId: String,
        page: Int = 1,
    ): PixivArtistResult {
        val cleanId = PixivUrlParser.parseArtistId(userId)
            ?: throw PixivException(PixivErrorCode.INVALID_ARGUMENT, "画师 ID 格式不正确")
        val safePage = page.coerceIn(1, 20)
        val userDetail = fetchUserDetail(cleanId)
        val urlBuilder = baseHttpUrl.newBuilder()
            .addPathSegments("v1/user/illusts")
            .addQueryParameter("user_id", cleanId)
            .addQueryParameter("type", "illust")
            .addQueryParameter("filter", "for_android")
        if (safePage > 1) {
            urlBuilder.addQueryParameter("offset", ((safePage - 1) * PAGE_SIZE).toString())
        }
        val body = executeAuthorizedGet(urlBuilder.build())
        val (illusts, nextUrl) = PixivProtocol.parseIllustList(body)
        return PixivArtistResult(
            user = userDetail,
            illusts = illusts,
            nextUrl = nextUrl,
            page = safePage,
        )
    }

    suspend fun fetchRelated(
        illustId: String,
        page: Int = 1,
    ): PixivIllustListResult {
        val cleanId = PixivUrlParser.parseIllustId(illustId)
            ?: throw PixivException(PixivErrorCode.INVALID_ARGUMENT, "作品 ID 格式不正确")
        val safePage = page.coerceIn(1, 20)
        val urlBuilder = baseHttpUrl.newBuilder()
            .addPathSegments("v2/illust/related")
            .addQueryParameter("illust_id", cleanId)
            .addQueryParameter("filter", "for_android")
        if (safePage > 1) {
            urlBuilder.addQueryParameter("offset", ((safePage - 1) * PAGE_SIZE).toString())
        }
        val body = executeAuthorizedGet(urlBuilder.build())
        val (items, nextUrl) = PixivProtocol.parseIllustList(body)
        return PixivIllustListResult(
            items = items,
            nextUrl = nextUrl,
            page = safePage,
            total = items.size,
        )
    }

    suspend fun fetchBookmarks(
        userId: String? = null,
        restrict: PixivBookmarkRestrict = PixivBookmarkRestrict.PRIVATE,
        tag: String? = null,
        maxBookmarkId: String? = null,
        page: Int = 1,
    ): PixivIllustListResult {
        val resolvedUserId = userId?.trim()?.takeIf { it.isNotEmpty() }
            ?: authManager.currentAccount()?.userId?.takeIf { it.isNotEmpty() }
            ?: throw PixivException(PixivErrorCode.AUTH_REQUIRED, PixivAuthManager.AUTH_REQUIRED_MESSAGE)
        val safePage = page.coerceIn(1, 10)
        var cursor = maxBookmarkId?.trim()?.takeIf { it.isNotEmpty() }
        var currentPage = 1
        var lastItems: List<PixivIllust> = emptyList()
        var lastNextUrl: String? = null

        val targetHops = if (cursor != null) 1 else safePage
        while (currentPage <= targetHops) {
            val urlBuilder = baseHttpUrl.newBuilder()
                .addPathSegments("v1/user/bookmarks/illust")
                .addQueryParameter("user_id", resolvedUserId)
                .addQueryParameter("restrict", restrict.wireValue)
                .addQueryParameter("filter", "for_android")
            tag?.trim()?.takeIf { it.isNotEmpty() }?.let {
                urlBuilder.addQueryParameter("tag", it)
            }
            cursor?.let {
                urlBuilder.addQueryParameter("max_bookmark_id", it)
            }
            val body = executeAuthorizedGet(urlBuilder.build())
            val (items, nextUrl) = PixivProtocol.parseIllustList(body)
            lastItems = items
            lastNextUrl = nextUrl
            if (currentPage >= targetHops || nextUrl.isNullOrBlank()) {
                break
            }
            cursor = extractQueryParam(nextUrl, "max_bookmark_id")
            if (cursor.isNullOrBlank()) break
            currentPage += 1
        }
        return PixivIllustListResult(
            items = lastItems,
            nextUrl = lastNextUrl,
            page = safePage,
            total = lastItems.size,
        )
    }

    suspend fun addBookmark(
        illustId: String,
        restrict: PixivBookmarkRestrict = PixivBookmarkRestrict.PRIVATE,
        tags: List<String> = emptyList(),
    ) {
        val cleanId = PixivUrlParser.parseIllustId(illustId)
            ?: throw PixivException(PixivErrorCode.INVALID_ARGUMENT, "作品 ID 格式不正确")
        val form = FormBody.Builder()
            .add("illust_id", cleanId)
            .add("restrict", restrict.wireValue)
        tags.map { it.trim() }.filter { it.isNotEmpty() }.take(10).forEach { tag ->
            form.add("tags[]", tag)
        }
        val url = baseHttpUrl.newBuilder()
            .addPathSegments("v2/illust/bookmark/add")
            .build()
        executeAuthorizedPost(url, form.build())
    }

    suspend fun deleteBookmark(illustId: String) {
        val cleanId = PixivUrlParser.parseIllustId(illustId)
            ?: throw PixivException(PixivErrorCode.INVALID_ARGUMENT, "作品 ID 格式不正确")
        val form = FormBody.Builder()
            .add("illust_id", cleanId)
            .build()
        val url = baseHttpUrl.newBuilder()
            .addPathSegments("v1/illust/bookmark/delete")
            .build()
        executeAuthorizedPost(url, form)
    }

    suspend fun followUser(
        userId: String,
        restrict: PixivBookmarkRestrict = PixivBookmarkRestrict.PUBLIC,
    ) {
        val cleanId = PixivUrlParser.parseArtistId(userId)
            ?: throw PixivException(PixivErrorCode.INVALID_ARGUMENT, "画师 ID 格式不正确")
        val form = FormBody.Builder()
            .add("user_id", cleanId)
            .add("restrict", restrict.wireValue)
            .build()
        val url = baseHttpUrl.newBuilder()
            .addPathSegments("v1/user/follow/add")
            .build()
        executeAuthorizedPost(url, form)
    }

    suspend fun unfollowUser(userId: String) {
        val cleanId = PixivUrlParser.parseArtistId(userId)
            ?: throw PixivException(PixivErrorCode.INVALID_ARGUMENT, "画师 ID 格式不正确")
        val form = FormBody.Builder()
            .add("user_id", cleanId)
            .build()
        val url = baseHttpUrl.newBuilder()
            .addPathSegments("v1/user/follow/delete")
            .build()
        executeAuthorizedPost(url, form)
    }

    suspend fun testConnection(): PixivConnectivityResult {
        val start = clockMs()
        return try {
            val account = authManager.currentAccount()
            if (account == null || account.expired) {
                return PixivConnectivityResult(
                    ok = false,
                    latencyMs = (clockMs() - start).coerceAtLeast(0L),
                    errorMessage = PixivAuthManager.AUTH_REQUIRED_MESSAGE,
                )
            }
            if (account.userId.isNotBlank()) {
                val detail = fetchUserDetail(account.userId)
                PixivConnectivityResult(
                    ok = true,
                    latencyMs = (clockMs() - start).coerceAtLeast(0L),
                    accountName = detail.name.ifBlank { account.name },
                    isPremium = account.isPremium,
                )
            } else {
                fetchRanking(mode = PixivRankingMode.DAY, page = 1)
                PixivConnectivityResult(
                    ok = true,
                    latencyMs = (clockMs() - start).coerceAtLeast(0L),
                    accountName = account.name,
                    isPremium = account.isPremium,
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: PixivException) {
            PixivConnectivityResult(
                ok = false,
                latencyMs = (clockMs() - start).coerceAtLeast(0L),
                errorMessage = e.message,
            )
        } catch (t: Throwable) {
            PixivConnectivityResult(
                ok = false,
                latencyMs = (clockMs() - start).coerceAtLeast(0L),
                errorMessage = t.message ?: "连接 Pixiv 失败",
            )
        }
    }

    /**
     * 从 `i.pximg.net`（或测试图床）下载图片字节：
     * - 支持协程取消（立即 cancel OkHttp Call）；
     * - 强制带 `Referer: https://app-api.pixiv.net/`；
     * - 限制单图最大 [MAX_IMAGE_BYTES]（64MB）并校验图片魔数。
     */
    suspend fun downloadImageBytes(
        imageUrl: String,
        maxBytes: Int = MAX_IMAGE_BYTES,
    ): ByteArray = withImageStream(imageUrl) { input ->
        val buffer = ByteArray(16 * 1024)
        val out = ByteArrayOutputStream()
        var total = 0L
        while (true) {
            currentCoroutineContext().ensureActive()
            val read = input.read(buffer)
            if (read == -1) break
            total += read
            if (total > maxBytes) {
                throw PixivException(
                    PixivErrorCode.EXPORT_ERROR,
                    "目标图片体积超过单图上限（${maxBytes / (1024 * 1024)} MB）",
                )
            }
            out.write(buffer, 0, read)
        }
        val bytes = out.toByteArray()
        if (bytes.isEmpty()) {
            throw PixivException(PixivErrorCode.PARSE_ERROR, "图片响应内容为空")
        }
        if (PixivProtocol.detectImageMime(bytes) == null) {
            throw PixivException(PixivErrorCode.PARSE_ERROR, "返回内容不是有效的图片格式")
        }
        bytes
    }

    /**
     * 以流式方式打开 `i.pximg.net` 图片响应（支持协程取消，避免超大原图整块驻留堆内存）。
     */
    suspend fun <T> withImageStream(
        imageUrl: String,
        consumer: suspend (InputStream) -> T,
    ): T = withContext(Dispatchers.IO) {
        val cleanUrl = imageUrl.trim()
        if (cleanUrl.isEmpty()) {
            throw PixivException(PixivErrorCode.INVALID_ARGUMENT, "图片地址为空")
        }
        val request = Request.Builder()
            .url(cleanUrl)
            .get()
            .header("Referer", PixivProtocol.IMAGE_REFERER)
            .header("User-Agent", PixivProtocol.APP_USER_AGENT)
            .build()
        val response = try {
            executeCancellableCall(request)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: IOException) {
            throw PixivException(PixivErrorCode.NETWORK, "下载 Pixiv 图片失败，请检查网络连接", cause = e)
        }
        response.use { res ->
            if (res.code == 429) {
                throw PixivException(PixivErrorCode.RATE_LIMITED, "图片请求过于频繁，请稍后重试", httpStatus = 429)
            }
            if (res.code == 404) {
                throw PixivException(PixivErrorCode.NOT_FOUND, "目标图片不存在或已被画师删除", httpStatus = 404)
            }
            if (!res.isSuccessful) {
                throw PixivException(PixivErrorCode.HTTP_ERROR, "图片加载失败（HTTP ${res.code}）", httpStatus = res.code)
            }
            val contentLength = res.body.contentLength()
            if (contentLength > MAX_IMAGE_BYTES) {
                throw PixivException(
                    PixivErrorCode.EXPORT_ERROR,
                    "目标图片体积超过单图上限（${MAX_IMAGE_BYTES / (1024 * 1024)} MB）",
                )
            }
            consumer(res.body.byteStream())
        }
    }

    private suspend fun executeCancellableCall(request: Request): Response =
        suspendCancellableCoroutine { cont ->
            val call = httpClient.newCall(request)
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(
                object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        if (cont.isActive) {
                            cont.resumeWithException(e)
                        }
                    }

                    override fun onResponse(call: Call, response: Response) {
                        if (cont.isActive) {
                            cont.resume(response)
                        } else {
                            response.close()
                        }
                    }
                },
            )
        }

    private suspend fun executeAuthorizedGet(url: HttpUrl): String =
        executeAuthorizedRequest { accessToken ->
            newAuthorizedRequestBuilder(url, accessToken).get().build()
        }

    private suspend fun executeAuthorizedPost(url: HttpUrl, formBody: FormBody): String =
        executeAuthorizedRequest { accessToken ->
            newAuthorizedRequestBuilder(url, accessToken).post(formBody).build()
        }

    private suspend fun executeAuthorizedRequest(
        buildRequest: (accessToken: String) -> Request,
    ): String {
        val token1 = authManager.getValidAccessToken(forceRefresh = false)
        val first = runRawRequest(buildRequest(token1))
        if (first.code != 401) {
            return handleApiResponse(first)
        }
        // 401 时触发一次单飞强制 refresh，并用新令牌重放一次
        val token2 = authManager.getValidAccessToken(forceRefresh = true, failedAccessToken = token1)
        val second = runRawRequest(buildRequest(token2))
        if (second.code == 401) {
            // 仅使当前 access_token 失效（按 epoch 校验，避免误伤并发刷新出的新 token）；
            // refresh_token 仅在 OAuth 明确 invalid_grant 时由认证层清除，避免误清可续期会话。
            authManager.invalidateAccessTokenIfCurrent(token2)
            throw PixivException(PixivErrorCode.AUTH_REQUIRED, "Pixiv 登录凭据已失效，请重新登录", httpStatus = 401)
        }
        return handleApiResponse(second)
    }

    private fun newAuthorizedRequestBuilder(url: HttpUrl, accessToken: String): Request.Builder {
        val clientTime = PixivProtocol.clientTimeUtc(clockMs())
        val clientHash = PixivProtocol.clientHash(clientTime)
        return Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .header("App-OS", PixivProtocol.APP_OS)
            .header("App-OS-Version", PixivProtocol.APP_OS_VERSION)
            .header("User-Agent", PixivProtocol.APP_USER_AGENT)
            .header("Accept-Language", PixivProtocol.ACCEPT_LANGUAGE)
            .header("X-Client-Time", clientTime)
            .header("X-Client-Hash", clientHash)
    }

    private data class RawApiResponse(
        val code: Int,
        val body: String,
    )

    private suspend fun runRawRequest(request: Request): RawApiResponse {
        return try {
            executeCancellableOkHttpCall(httpClient, request) { res ->
                RawApiResponse(
                    code = res.code,
                    body = res.readBoundedBodyString(MAX_PIXIV_API_RESPONSE_BYTES, "Pixiv 接口"),
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: PixivException) {
            throw e
        } catch (e: IOException) {
            throw PixivException(PixivErrorCode.NETWORK, "无法连接 Pixiv 服务，请检查网络或代理设置", cause = e)
        }
    }

    private fun handleApiResponse(res: RawApiResponse): String {
        val status = res.code
        if (status == 429) {
            throw PixivException(PixivErrorCode.RATE_LIMITED, "Pixiv 请求过于频繁（429），请稍后再试", httpStatus = 429)
        }
        if (status == 404) {
            val msg = PixivProtocol.parseErrorMessage(res.body)
            throw PixivException(PixivErrorCode.NOT_FOUND, msg.ifEmpty { "目标内容不存在或已被删除" }, httpStatus = 404)
        }
        if (status !in 200..299) {
            val msg = PixivProtocol.parseErrorMessage(res.body)
            throw PixivException(
                code = PixivErrorCode.HTTP_ERROR,
                message = msg.ifEmpty { "Pixiv 接口返回异常（HTTP $status）" },
                httpStatus = status,
            )
        }
        return res.body
    }

    private fun extractQueryParam(url: String, key: String): String? = runCatching {
        url.toHttpUrl().queryParameter(key)
    }.getOrNull()

    companion object {
        const val PAGE_SIZE = 30
        const val MAX_IMAGE_BYTES = 64 * 1024 * 1024

        fun applyMinBookmarksSuffix(word: String, minBookmarks: Int?): String {
            val clean = word.trim()
            if (clean.isEmpty() || minBookmarks == null || minBookmarks <= 0) return clean
            if (clean.contains("users入り", ignoreCase = true)) return clean
            return "$clean ${minBookmarks}users入り"
        }

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()
    }
}
