package io.github.qilaiwing.eta.agent.manga

import androidx.compose.runtime.Immutable
import java.net.URI
import kotlinx.serialization.Serializable

@Immutable
@Serializable
internal data class MangaConfig(
    val enabled: Boolean = false,
    val customApiDomain: String = "",
    val customImageHost: String = "",
    val maxDiskCacheMb: Int = DEFAULT_DISK_CACHE_MB,
    val defaultReadingMode: String = MangaReadingMode.VERTICAL.wireValue,
    val lastTestOk: Boolean? = null,
    val lastTestLatencyMs: Long = 0L,
    val lastTestMessage: String = "",
    val lastTestTimestamp: Long = 0L,
) {
    fun normalized(): MangaConfig = copy(
        customApiDomain = normalizeOptionalOrigin(customApiDomain).orEmpty(),
        customImageHost = normalizeOptionalOrigin(customImageHost).orEmpty(),
        maxDiskCacheMb = maxDiskCacheMb.coerceIn(MIN_DISK_CACHE_MB, MAX_DISK_CACHE_MB),
        defaultReadingMode = MangaReadingMode.fromWireValue(defaultReadingMode).wireValue,
    )

    val readingModeEnum: MangaReadingMode
        get() = MangaReadingMode.fromWireValue(defaultReadingMode)

    companion object {
        const val MIN_DISK_CACHE_MB = 128
        const val MAX_DISK_CACHE_MB = 4096
        const val DEFAULT_DISK_CACHE_MB = 512

        val CACHE_LIMIT_OPTIONS_MB: List<Int> = listOf(128, 256, 512, 1024, 2048, 4096)

        /**
         * 校验并规范化自定义源站 origin：
         * - 留空表示恢复默认，返回成功 `""`；
         * - 仅允许 `scheme://host[:port]`，拒绝路径、查询参数、片段、userinfo；
         * - 公网域名强制 `https`；仅 `localhost` / `127.0.0.1` / `::1` / RFC1918 私有网段允许 `http`。
         */
        fun validateOrigin(raw: String): Result<String> {
            val trimmed = raw.trim().trimEnd('/')
            if (trimmed.isEmpty()) return Result.success("")
            if (trimmed.any { it.isWhitespace() }) {
                return Result.failure(IllegalArgumentException("域名不能包含空白字符"))
            }
            val uri = runCatching { URI(trimmed) }.getOrElse {
                return Result.failure(IllegalArgumentException("域名格式不合法"))
            }
            val scheme = uri.scheme?.lowercase().orEmpty()
            if (scheme != "https" && scheme != "http") {
                return Result.failure(IllegalArgumentException("仅支持 https://（本机或局域网允许 http://）"))
            }
            if (!uri.rawUserInfo.isNullOrEmpty()) {
                return Result.failure(IllegalArgumentException("域名不允许包含认证信息"))
            }
            if (!uri.rawPath.isNullOrEmpty() && uri.rawPath != "/") {
                return Result.failure(IllegalArgumentException("请仅填写协议与主机名，不要包含路径"))
            }
            if (!uri.rawQuery.isNullOrEmpty() || !uri.rawFragment.isNullOrEmpty()) {
                return Result.failure(IllegalArgumentException("域名不允许包含查询参数或锚点"))
            }
            val host = uri.host?.lowercase()?.takeIf { it.isNotBlank() }
                ?: return Result.failure(IllegalArgumentException("缺少有效主机名"))
            if (uri.port != -1 && (uri.port < 1 || uri.port > 65535)) {
                return Result.failure(IllegalArgumentException("端口号无效"))
            }
            if (scheme == "http" && !isPrivateOrLocalHost(host)) {
                return Result.failure(IllegalArgumentException("公网域名必须使用 https://"))
            }
            val portPart = if (uri.port == -1 || (scheme == "https" && uri.port == 443) || (scheme == "http" && uri.port == 80)) {
                ""
            } else {
                ":${uri.port}"
            }
            val formattedHost = if (host.contains(':') && !host.startsWith("[")) "[$host]" else host
            return Result.success("$scheme://$formattedHost$portPart")
        }

        internal fun normalizeOptionalOrigin(raw: String): String? =
            validateOrigin(raw).getOrNull()?.takeIf { it.isNotEmpty() }

        internal fun isPrivateOrLocalHost(rawHost: String): Boolean {
            val host = rawHost.trim().lowercase().removePrefix("[").removeSuffix("]")
            if (host == "localhost" || host == "::1" || host.endsWith(".local")) {
                return true
            }
            val octets = parseIpv4Octets(host) ?: return false
            val a = octets[0]
            val b = octets[1]
            return when {
                a == 127 -> true
                a == 10 -> true
                a == 192 && b == 168 -> true
                a == 172 && b in 16..31 -> true
                else -> false
            }
        }

        private fun parseIpv4Octets(host: String): IntArray? {
            val parts = host.split('.')
            if (parts.size != 4) return null
            val out = IntArray(4)
            for (i in 0 until 4) {
                val seg = parts[i]
                if (seg.isEmpty() || seg.length > 3 || !seg.all { it.isDigit() }) return null
                val v = seg.toIntOrNull() ?: return null
                if (v !in 0..255) return null
                out[i] = v
            }
            return out
        }
    }
}
