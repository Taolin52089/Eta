package io.github.qilaiwing.eta.agent.pixiv

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Pixiv OAuth2 令牌交换与刷新客户端（强制 `followRedirects(false)`）。
 */
internal class PixivAuthApi(
    private val httpClient: OkHttpClient = defaultAuthHttpClient(),
    private val oauthBaseUrl: String = PixivProtocol.DEFAULT_OAUTH_BASE_URL,
    private val clockMs: () -> Long = System::currentTimeMillis,
) {
    private val normalizedBaseUrl: String = oauthBaseUrl.trimEnd('/')

    suspend fun exchangeCode(
        code: String,
        codeVerifier: String,
    ): PixivAuthTokenResponse {
        val cleanCode = code.trim()
        val cleanVerifier = codeVerifier.trim()
        if (cleanCode.isEmpty() || cleanVerifier.isEmpty()) {
            throw PixivException(PixivErrorCode.INVALID_ARGUMENT, "缺少 OAuth 授权码或 PKCE 校验码")
        }
        val body = FormBody.Builder()
            .add("client_id", PixivProtocol.CLIENT_ID)
            .add("client_secret", PixivProtocol.CLIENT_SECRET)
            .add("grant_type", "authorization_code")
            .add("code", cleanCode)
            .add("code_verifier", cleanVerifier)
            .add("redirect_uri", PixivProtocol.REDIRECT_URI)
            .add("include_policy", "true")
            .build()
        return executeTokenRequest(body, isRefresh = false, fallbackRefreshToken = null)
    }

    suspend fun refreshToken(refreshToken: String): PixivAuthTokenResponse {
        val cleanRefresh = refreshToken.trim()
        if (cleanRefresh.isEmpty()) {
            throw PixivException(PixivErrorCode.AUTH_REQUIRED, "尚未登录 Pixiv 账号")
        }
        val body = FormBody.Builder()
            .add("client_id", PixivProtocol.CLIENT_ID)
            .add("client_secret", PixivProtocol.CLIENT_SECRET)
            .add("grant_type", "refresh_token")
            .add("refresh_token", cleanRefresh)
            .add("include_policy", "true")
            .build()
        return executeTokenRequest(body, isRefresh = true, fallbackRefreshToken = cleanRefresh)
    }

    private suspend fun executeTokenRequest(
        formBody: FormBody,
        isRefresh: Boolean,
        fallbackRefreshToken: String?,
    ): PixivAuthTokenResponse {
        val nowMs = clockMs()
        val clientTime = PixivProtocol.clientTimeUtc(nowMs)
        val clientHash = PixivProtocol.clientHash(clientTime)
        val request = Request.Builder()
            .url("$normalizedBaseUrl/auth/token")
            .post(formBody)
            .header("App-OS", PixivProtocol.APP_OS)
            .header("App-OS-Version", PixivProtocol.APP_OS_VERSION)
            .header("User-Agent", PixivProtocol.APP_USER_AGENT)
            .header("Accept-Language", PixivProtocol.ACCEPT_LANGUAGE)
            .header("X-Client-Time", clientTime)
            .header("X-Client-Hash", clientHash)
            .build()

        val result = try {
            executeCancellableOkHttpCall(httpClient, request) { res ->
                res.code to res.readBoundedBodyString(MAX_PIXIV_AUTH_RESPONSE_BYTES, "Pixiv 认证")
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: PixivException) {
            throw e
        } catch (e: IOException) {
            throw PixivException(PixivErrorCode.NETWORK, "无法连接 Pixiv 认证服务器，请检查网络或代理设置", cause = e)
        }
        val status = result.first
        val rawBody = result.second
        if (status == 429) {
            throw PixivException(PixivErrorCode.RATE_LIMITED, "Pixiv 认证请求过于频繁，请稍后重试", httpStatus = 429)
        }
        if (status == 400 || status == 401 || status == 403) {
            if (PixivProtocol.isInvalidGrantBody(rawBody)) {
                val msg = if (isRefresh) {
                    "Pixiv 登录已过期或 refresh_token 无效，请前往设置重新登录"
                } else {
                    "Pixiv 授权码无效或已过期，请重试登录"
                }
                throw PixivException(PixivErrorCode.AUTH_REQUIRED, msg, httpStatus = status)
            }
            val serverMsg = PixivProtocol.parseErrorMessage(rawBody)
            throw PixivException(
                code = PixivErrorCode.HTTP_ERROR,
                message = serverMsg.ifEmpty { "Pixiv 认证失败（HTTP $status）" },
                httpStatus = status,
            )
        }
        if (status !in 200..299) {
            val serverMsg = PixivProtocol.parseErrorMessage(rawBody)
            throw PixivException(
                code = PixivErrorCode.HTTP_ERROR,
                message = serverMsg.ifEmpty { "Pixiv 认证服务器返回异常（HTTP $status）" },
                httpStatus = status,
            )
        }
        return PixivProtocol.parseAuthTokenResponse(
            body = rawBody,
            nowMs = clockMs(),
            fallbackRefreshToken = fallbackRefreshToken,
        )
    }

    companion object {
        fun defaultAuthHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }
}

/**
 * 单飞 OAuth2 令牌管理器：
 * - 并发请求遇到即将过期（提前 5 分钟）或 401 时，使用 [Mutex] 保证只发一次 refresh 请求；
 * - 写回严格绑定 [PixivAccountStore.saveSessionIfEpoch]，杜绝在途刷新复活已退出会话；
 * - 退出登录在 [NonCancellable] 下原子清理。
 */
internal class PixivAuthManager(
    private val accountStore: PixivAccountStore,
    private val authApi: PixivAuthApi,
    private val clockMs: () -> Long = System::currentTimeMillis,
) {
    private val refreshMutex = Mutex()

    fun currentAccount(): PixivAccount? = accountStore.currentAccount()

    suspend fun loginWithAuthCode(
        code: String,
        codeVerifier: String,
    ): PixivAccount {
        return withContext(NonCancellable) {
            val resp = authApi.exchangeCode(code = code, codeVerifier = codeVerifier)
            val expiresAtMs = clockMs() + resp.expiresInSec * 1000L
            accountStore.saveSession(
                account = resp.account,
                refreshToken = resp.refreshToken,
                accessToken = resp.accessToken,
                accessTokenExpiresAtMs = expiresAtMs,
            )
        }
    }

    suspend fun loginWithRefreshToken(refreshToken: String): PixivAccount {
        val clean = refreshToken.trim()
        if (clean.isEmpty()) {
            throw PixivException(PixivErrorCode.INVALID_ARGUMENT, "请输入有效的 refresh_token")
        }
        return withContext(NonCancellable) {
            val resp = authApi.refreshToken(clean)
            val expiresAtMs = clockMs() + resp.expiresInSec * 1000L
            accountStore.saveSession(
                account = resp.account,
                refreshToken = resp.refreshToken,
                accessToken = resp.accessToken,
                accessTokenExpiresAtMs = expiresAtMs,
            )
        }
    }

    suspend fun getValidAccessToken(
        forceRefresh: Boolean = false,
        failedAccessToken: String? = null,
    ): String {
        val now = clockMs()
        if (!forceRefresh) {
            val fast = accountStore.snapshotForAuth()
            if (fast.account == null || fast.account.expired || fast.refreshToken == null) {
                throw PixivException(PixivErrorCode.AUTH_REQUIRED, AUTH_REQUIRED_MESSAGE)
            }
            if (fast.accessToken != null && now < fast.accessTokenExpiresAtMs - REFRESH_MARGIN_MS) {
                return fast.accessToken
            }
        }

        return refreshMutex.withLock {
            val snap = accountStore.snapshotForAuth()
            if (snap.account == null || snap.account.expired || snap.refreshToken == null) {
                throw PixivException(PixivErrorCode.AUTH_REQUIRED, AUTH_REQUIRED_MESSAGE)
            }
            val nowLocked = clockMs()
            val tokenFresh = snap.accessToken != null && nowLocked < snap.accessTokenExpiresAtMs - REFRESH_MARGIN_MS
            if (tokenFresh) {
                // 若其他并发协程已经刷新出不同于 failedAccessToken 的新令牌，直接复用
                if (!forceRefresh || (failedAccessToken != null && snap.accessToken != failedAccessToken)) {
                    return@withLock snap.accessToken
                }
            }

            val epochBefore = snap.epoch
            val previousAccount = snap.account
            val refreshed = try {
                // refresh_token 轮换后服务端旧 token 立即失效：即使调用方随后被取消，也必须完成响应落盘
                withContext(NonCancellable) {
                    val response = authApi.refreshToken(snap.refreshToken)
                    val expiresAtMs = clockMs() + response.expiresInSec * 1000L
                    val accountToSave = mergeRefreshedAccount(previousAccount, response)
                    val committed = accountStore.saveSessionIfEpoch(
                        expectedEpoch = epochBefore,
                        account = accountToSave,
                        refreshToken = response.refreshToken,
                        accessToken = response.accessToken,
                        accessTokenExpiresAtMs = expiresAtMs,
                    )
                    if (!committed) {
                        throw PixivException(PixivErrorCode.AUTH_REQUIRED, AUTH_REQUIRED_MESSAGE)
                    }
                    response
                }
            } catch (e: PixivException) {
                if (e.code == PixivErrorCode.AUTH_REQUIRED) {
                    accountStore.markExpiredIfEpoch(epochBefore)
                }
                throw e
            }
            currentCoroutineContext().ensureActive()
            refreshed.accessToken
        }
    }

    private fun mergeRefreshedAccount(
        previous: PixivAccount?,
        refreshed: PixivAuthTokenResponse,
    ): PixivAccount {
        val next = refreshed.account
        if (previous == null) return next
        if (!refreshed.hasUserProfile) {
            return previous.copy(updatedAt = next.updatedAt.takeIf { it > 0L } ?: previous.updatedAt)
        }
        return next.copy(
            userId = next.userId.ifBlank { previous.userId },
            name = next.name.ifBlank { previous.name },
            account = next.account.ifBlank { previous.account },
        )
    }

    /**
     * 二次 401 后仅清除当前 access_token（按当前 epoch + token 值匹配，避免误删并发刷新出的新 token）；
     * 保留 refresh_token 与账号未过期态，后续请求会重新走 refresh，只有 OAuth 明确 invalid_grant 才清账号。
     */
    fun invalidateAccessTokenIfCurrent(failedAccessToken: String): Boolean {
        val snapshot = accountStore.snapshotForAuth()
        val account = snapshot.account ?: return false
        if (account.expired) return false
        if (snapshot.accessToken != failedAccessToken) return false
        return accountStore.clearAccessTokenIfEpoch(
            expectedEpoch = snapshot.epoch,
            expectedAccessToken = failedAccessToken,
        )
    }

    suspend fun logout() {
        withContext(NonCancellable) {
            accountStore.clear()
        }
    }

    companion object {
        const val REFRESH_MARGIN_MS = 5L * 60L * 1000L
        const val AUTH_REQUIRED_MESSAGE = "请先前往「设置 → Magic Room → Pixiv 画廊」登录 Pixiv 账号"
    }
}
