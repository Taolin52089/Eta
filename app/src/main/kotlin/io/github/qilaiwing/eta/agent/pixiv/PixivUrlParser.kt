package io.github.qilaiwing.eta.agent.pixiv

import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

internal sealed interface ParsedPixivTarget {
    data class Illust(val illustId: String) : ParsedPixivTarget
    data class Artist(val artistId: String) : ParsedPixivTarget
    data class TagSearch(val tag: String) : ParsedPixivTarget
}

/**
 * 纯函数 Pixiv 链接与标识解析器：
 * - 支持 artworks / en/artworks / i / member_illust.php / pximg / pid= / pid: / pixiv:；
 * - 支持 users / en/users / u / member.php；
 * - 支持 tags/%XX/artworks 等标签页 URL（严格 URL 解码）；
 * - 严格拒绝脏字符串静默提取数字，纯数字校验遵循 `^\s*\d{1,16}\s*$`。
 */
internal object PixivUrlParser {
    private val STRICT_NUMERIC_ID = Regex("""^\s*(\d{1,16})\s*$""")
    private val PID_PREFIX_REGEX = Regex("""^\s*(?:pid|pixiv)\s*[:=]\s*(\d{1,16})\s*$""", RegexOption.IGNORE_CASE)
    private val UID_PREFIX_REGEX = Regex("""^\s*(?:uid|artist)\s*[:=]\s*(\d{1,16})\s*$""", RegexOption.IGNORE_CASE)
    private val PXIMG_ILLUST_FILE_REGEX = Regex("""^(\d{1,16})(?:_(?:p\d+|ugoira\d+|master\d+|square\d+|custom\d+))*\.[A-Za-z0-9]{2,5}$""")
    private val ARTWORKS_PATH_REGEX = Regex("""^/(?:[a-z]{2}/)?(?:artworks|i)/(\d{1,16})(?:/.*)?$""", RegexOption.IGNORE_CASE)
    private val USERS_PATH_REGEX = Regex("""^/(?:[a-z]{2}/)?(?:users|u)/(\d{1,16})(?:/.*)?$""", RegexOption.IGNORE_CASE)
    private val TAGS_PATH_REGEX = Regex("""^/(?:[a-z]{2}/)?tags/([^/]+)(?:/.*)?$""", RegexOption.IGNORE_CASE)

    fun parseStrictNumericId(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        return STRICT_NUMERIC_ID.matchEntire(trimmed)?.groupValues?.get(1)
    }

    /**
     * 仅从显式 `illust_id` 字段或 Pixiv 作品链接中解析作品 ID，绝不从任意脏串静默抽数字。
     */
    fun parseIllustId(raw: String?): String? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null
        parseStrictNumericId(text)?.let { return it }
        return (parse(text) as? ParsedPixivTarget.Illust)?.illustId
    }

    /**
     * 仅从显式 `artist_id` 字段或 Pixiv 画师链接中解析画师 ID，绝不从任意脏串静默抽数字。
     */
    fun parseArtistId(raw: String?): String? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null
        parseStrictNumericId(text)?.let { return it }
        return (parse(text) as? ParsedPixivTarget.Artist)?.artistId
    }

    fun parse(raw: String?): ParsedPixivTarget? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed.length > 2048) return null

        PID_PREFIX_REGEX.matchEntire(trimmed)?.let { m ->
            return ParsedPixivTarget.Illust(m.groupValues[1])
        }
        UID_PREFIX_REGEX.matchEntire(trimmed)?.let { m ->
            return ParsedPixivTarget.Artist(m.groupValues[1])
        }

        val normalizedUrl = normalizeCandidateUrl(trimmed) ?: return null
        val uri = runCatching { URI(normalizedUrl) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase().orEmpty()
        if (scheme != "http" && scheme != "https") return null
        val host = uri.host?.lowercase().orEmpty()
        if (host.isEmpty()) return null

        return when {
            isPximgHost(host) -> parsePximgUri(uri)
            isPixivHost(host) -> parsePixivWebUri(uri)
            else -> null
        }
    }

    private fun normalizeCandidateUrl(trimmed: String): String? {
        // 清理首尾包裹符号（例如用户从聊天粘贴带来的尖括号或句末标点）
        val cleaned = trimmed.trim('<', '>', '"', '\'', '(', ')', '（', '）')
        if (cleaned.isEmpty() || cleaned.any { it.isWhitespace() }) return null
        return when {
            cleaned.startsWith("http://", ignoreCase = true) ||
                cleaned.startsWith("https://", ignoreCase = true) -> cleaned
            cleaned.startsWith("pixiv.net/", ignoreCase = true) ||
                cleaned.startsWith("www.pixiv.net/", ignoreCase = true) ||
                cleaned.startsWith("touch.pixiv.net/", ignoreCase = true) ||
                cleaned.startsWith("i.pximg.net/", ignoreCase = true) ||
                cleaned.startsWith("i-cf.pximg.net/", ignoreCase = true) -> "https://$cleaned"
            else -> null
        }
    }

    private fun isPixivHost(host: String): Boolean =
        host == "pixiv.net" || host.endsWith(".pixiv.net")

    private fun isPximgHost(host: String): Boolean =
        host == "pximg.net" || host.endsWith(".pximg.net")

    private fun parsePximgUri(uri: URI): ParsedPixivTarget? {
        val path = uri.rawPath.orEmpty()
        val lastSegment = path.substringAfterLast('/').trim()
        if (lastSegment.isEmpty()) return null
        val match = PXIMG_ILLUST_FILE_REGEX.matchEntire(lastSegment) ?: return null
        return ParsedPixivTarget.Illust(match.groupValues[1])
    }

    private fun parsePixivWebUri(uri: URI): ParsedPixivTarget? {
        val rawPath = uri.rawPath.orEmpty()
        if (rawPath.isEmpty()) return null

        ARTWORKS_PATH_REGEX.matchEntire(rawPath)?.let { m ->
            return ParsedPixivTarget.Illust(m.groupValues[1])
        }
        USERS_PATH_REGEX.matchEntire(rawPath)?.let { m ->
            return ParsedPixivTarget.Artist(m.groupValues[1])
        }
        TAGS_PATH_REGEX.matchEntire(rawPath)?.let { m ->
            val decoded = decodePathSegment(m.groupValues[1])?.trim().orEmpty()
            if (decoded.isNotEmpty() && decoded.length <= 120) {
                return ParsedPixivTarget.TagSearch(decoded)
            }
            return null
        }

        val lowerPath = rawPath.lowercase()
        val queryParams = parseQueryParams(uri.rawQuery)
        if (lowerPath == "/member_illust.php" || lowerPath.endsWith("/member_illust.php")) {
            val illustId = parseStrictNumericId(queryParams["illust_id"])
            if (illustId != null) return ParsedPixivTarget.Illust(illustId)
            val memberId = parseStrictNumericId(queryParams["id"])
            if (memberId != null) return ParsedPixivTarget.Artist(memberId)
            return null
        }
        if (lowerPath == "/member.php" || lowerPath.endsWith("/member.php")) {
            val artistId = parseStrictNumericId(queryParams["id"])
            if (artistId != null) return ParsedPixivTarget.Artist(artistId)
            return null
        }
        return null
    }

    private fun parseQueryParams(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrBlank()) return emptyMap()
        val result = LinkedHashMap<String, String>()
        for (pair in rawQuery.split('&')) {
            if (pair.isEmpty()) continue
            val idx = pair.indexOf('=')
            val rawKey = if (idx >= 0) pair.substring(0, idx) else pair
            val rawVal = if (idx >= 0) pair.substring(idx + 1) else ""
            val key = decodeQueryComponent(rawKey)?.lowercase().orEmpty()
            val value = decodeQueryComponent(rawVal).orEmpty()
            if (key.isNotEmpty()) {
                result[key] = value
            }
        }
        return result
    }

    private fun decodePathSegment(raw: String): String? = runCatching {
        // RFC 3986 path 中 '+' 为字面字符，先转义再走 URLDecoder 避免被还原成空格
        URLDecoder.decode(raw.replace("+", "%2B"), StandardCharsets.UTF_8.name())
    }.getOrNull()

    private fun decodeQueryComponent(raw: String): String? = runCatching {
        URLDecoder.decode(raw, StandardCharsets.UTF_8.name())
    }.getOrNull()
}
