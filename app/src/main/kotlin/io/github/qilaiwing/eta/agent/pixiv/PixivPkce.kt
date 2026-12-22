package io.github.qilaiwing.eta.agent.pixiv

import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

internal data class PixivPkceSession(
    val codeVerifier: String,
    val codeChallenge: String,
    val loginUrl: String,
)

/**
 * Pixiv OAuth2 PKCE (S256) 生成器与回调授权码提取器。
 *
 * 说明：Pixiv 官方 Android App OAuth 回调不回传 `state` 参数，
 * 登录会话的安全绑定由 PKCE `S256`（`code_challenge` / `code_verifier`）保障。
 */
internal object PixivPkce {
    const val LOGIN_BASE_URL = "https://app-api.pixiv.net/web/v1/login"
    const val CALLBACK_SCHEME_PREFIX = "pixiv://account/login"
    const val CALLBACK_HTTPS_HOST = "app-api.pixiv.net"
    const val CALLBACK_HTTPS_PATH = "/web/v1/users/auth/pixiv/callback"

    private val secureRandom = SecureRandom()

    fun createSession(): PixivPkceSession {
        val verifier = generateCodeVerifier()
        val challenge = computeCodeChallenge(verifier)
        val loginUrl = buildLoginUrl(challenge)
        return PixivPkceSession(
            codeVerifier = verifier,
            codeChallenge = challenge,
            loginUrl = loginUrl,
        )
    }

    fun generateCodeVerifier(): String {
        val bytes = ByteArray(32)
        secureRandom.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    fun computeCodeChallenge(codeVerifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(codeVerifier.toByteArray(StandardCharsets.US_ASCII))
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
    }

    fun buildLoginUrl(codeChallenge: String): String {
        val encodedChallenge = URLEncoder.encode(codeChallenge, StandardCharsets.UTF_8.name())
        return "$LOGIN_BASE_URL?code_challenge=$encodedChallenge&code_challenge_method=S256&client=pixiv-android"
    }

    /**
     * 从官方两种回调形态中提取 OAuth2 `code`：
     * 1. `pixiv://account/login?code=...`
     * 2. `https://app-api.pixiv.net/web/v1/users/auth/pixiv/callback?...code=...`
     */
    fun extractAuthCode(callbackUrl: String?): String? {
        val raw = callbackUrl?.trim().orEmpty()
        if (raw.isEmpty()) return null
        val uri = runCatching { URI(raw) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase().orEmpty()
        val host = uri.host?.lowercase().orEmpty()
        val path = uri.rawPath.orEmpty()

        val isOfficialCallback = when (scheme) {
            "pixiv" -> host == "account" && (path == "/login" || path == "/login/")
            "https" -> host == CALLBACK_HTTPS_HOST && path == CALLBACK_HTTPS_PATH
            else -> false
        }
        if (!isOfficialCallback) return null

        val query = uri.rawQuery.orEmpty()
        if (query.isEmpty()) return null
        for (pair in query.split('&')) {
            val idx = pair.indexOf('=')
            if (idx <= 0) continue
            val key = pair.substring(0, idx).trim()
            if (key == "code") {
                val decoded = runCatching {
                    URLDecoder.decode(pair.substring(idx + 1), StandardCharsets.UTF_8.name())
                }.getOrNull()?.trim().orEmpty()
                if (decoded.isNotEmpty()) return decoded
            }
        }
        return null
    }

    /**
     * 判断 WebView 导航 URL 是否在 Pixiv 官方登录允许域内（支持 Pixiv 登录与官方验证码/社交认证跳转）。
     */
    fun isAllowedLoginNavigationUrl(url: String?): Boolean {
        val raw = url?.trim().orEmpty()
        if (raw.isEmpty()) return false
        if (extractAuthCode(raw) != null) return true
        val uri = runCatching { URI(raw) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase().orEmpty()
        if (scheme != "https") return false
        val host = uri.host?.lowercase().orEmpty()
        if (host.isEmpty()) return false
        return host == "pixiv.net" ||
            host.endsWith(".pixiv.net") ||
            host == "pixiv.org" ||
            host.endsWith(".pixiv.org") ||
            host == "pximg.net" ||
            host.endsWith(".pximg.net") ||
            host == "recaptcha.net" ||
            host.endsWith(".recaptcha.net") ||
            host == "gstatic.com" ||
            host.endsWith(".gstatic.com") ||
            host == "google.com" ||
            host.endsWith(".google.com") ||
            host == "accounts.google.com" ||
            host == "appleid.apple.com" ||
            host == "challenges.cloudflare.com"
    }
}
