package io.github.qilaiwing.eta.agent.pixiv

import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import org.json.JSONArray
import org.json.JSONObject

internal data class PixivAuthTokenResponse(
    val accessToken: String,
    val refreshToken: String,
    val expiresInSec: Long,
    val account: PixivAccount,
    val hasUserProfile: Boolean = true,
)

/**
 * Pixiv Android App API 协议常量、签名头计算与无副作用 JSON 解析器。
 */
internal object PixivProtocol {
    const val DEFAULT_API_BASE_URL = "https://app-api.pixiv.net"
    const val DEFAULT_OAUTH_BASE_URL = "https://oauth.secure.pixiv.net"
    const val REDIRECT_URI = "https://app-api.pixiv.net/web/v1/users/auth/pixiv/callback"
    const val CLIENT_ID = "MOBrBDS8blbauoSck0ZfDbtuzpyT"
    const val CLIENT_SECRET = "lsACyCD94FhDUtGTXi3QzcFE2uU1hqtDaKeqrdwj"
    const val HASH_SECRET = "28c1fdd170a5204386cb1313c7077b34f83e4aaf4aa829ce78c231e05b0bae2c"
    const val APP_OS = "android"
    const val APP_OS_VERSION = "14"
    const val APP_USER_AGENT = "PixivAndroidApp/5.0.234 (Android 14; Pixel 8)"
    const val IMAGE_REFERER = "https://app-api.pixiv.net/"
    const val ACCEPT_LANGUAGE = "zh-CN"

    private val ISO_UTC_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'+00:00'").withZone(ZoneOffset.UTC)
    private val HTML_BR_REGEX = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)
    private val HTML_TAG_REGEX = Regex("""<[^>]+>""")
    private val MULTI_NEWLINE_REGEX = Regex("""\n{3,}""")

    fun clientTimeUtc(epochMs: Long = System.currentTimeMillis()): String =
        ISO_UTC_FORMATTER.format(Instant.ofEpochMilli(epochMs))

    fun clientHash(clientTime: String): String {
        val input = (clientTime + HASH_SECRET).toByteArray(StandardCharsets.UTF_8)
        val digest = MessageDigest.getInstance("MD5").digest(input)
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            sb.append(String.format("%02x", b.toInt() and 0xFF))
        }
        return sb.toString()
    }

    fun parseAuthTokenResponse(
        body: String,
        nowMs: Long = System.currentTimeMillis(),
        fallbackRefreshToken: String? = null,
    ): PixivAuthTokenResponse {
        val root = runCatching { JSONObject(body) }.getOrElse {
            throw PixivException(PixivErrorCode.PARSE_ERROR, "无法解析 Pixiv OAuth 响应", cause = it)
        }
        val payload = root.optJSONObject("response") ?: root
        val accessToken = payload.optString("access_token").trim()
        val refreshToken = payload.optString("refresh_token").trim()
            .ifEmpty { fallbackRefreshToken?.trim().orEmpty() }
        if (accessToken.isEmpty() || refreshToken.isEmpty()) {
            throw PixivException(PixivErrorCode.PARSE_ERROR, "Pixiv OAuth 响应缺少访问令牌")
        }
        val expiresInSec = payload.optLong("expires_in", 3600L).coerceAtLeast(60L)
        val userObj = payload.optJSONObject("user")
        val userId = userObj?.optString("id")?.trim().orEmpty()
        val name = userObj?.optString("name")?.trim().orEmpty()
        val accountName = userObj?.optString("account")?.trim().orEmpty()
        val hasUserProfile = userId.isNotEmpty() || name.isNotEmpty() || accountName.isNotEmpty()
        val account = PixivAccount(
            userId = userId,
            name = name,
            account = accountName,
            isPremium = userObj?.optBoolean("is_premium", false) ?: false,
            expired = false,
            updatedAt = nowMs,
        )
        return PixivAuthTokenResponse(
            accessToken = accessToken,
            refreshToken = refreshToken,
            expiresInSec = expiresInSec,
            account = account,
            hasUserProfile = hasUserProfile,
        )
    }

    fun parseErrorMessage(body: String): String {
        val root = runCatching { JSONObject(body) }.getOrNull() ?: return ""
        val errObj = root.optJSONObject("error")
        if (errObj != null) {
            val userMsg = errObj.optString("user_message").trim()
            if (userMsg.isNotEmpty()) return userMsg
            val msg = errObj.optString("message").trim()
            if (msg.isNotEmpty()) return msg
        }
        val errorsObj = root.optJSONObject("errors")?.optJSONObject("system")
        if (errorsObj != null) {
            val msg = errorsObj.optString("message").trim()
            if (msg.isNotEmpty()) return msg
        }
        return root.optString("error_description").trim()
            .ifEmpty { root.optString("message").trim() }
    }

    fun isInvalidGrantBody(body: String): Boolean {
        val lower = body.lowercase()
        return lower.contains("invalid_grant") ||
            lower.contains("invalid_refresh_token")
    }

    fun parseIllust(obj: JSONObject?): PixivIllust? {
        if (obj == null) return null
        val id = optFlexibleString(obj, "id")
        if (id.isEmpty()) return null
        val userObj = obj.optJSONObject("user") ?: JSONObject()
        val tagsArray = obj.optJSONArray("tags") ?: JSONArray()
        val tags = buildList {
            for (i in 0 until tagsArray.length()) {
                val tagObj = tagsArray.optJSONObject(i) ?: continue
                val translated = tagObj.optString("translated_name").trim()
                val raw = tagObj.optString("name").trim()
                val picked = when {
                    translated.isNotEmpty() && translated != raw -> "$raw ($translated)"
                    raw.isNotEmpty() -> raw
                    else -> ""
                }
                if (picked.isNotEmpty()) add(picked)
            }
        }
        val pages = parseImagePages(obj)
        val pageCount = obj.optInt("page_count", pages.size.coerceAtLeast(1)).coerceAtLeast(1)
        val aiType = obj.optInt("illust_ai_type", 0)
        return PixivIllust(
            id = id,
            title = obj.optString("title").trim(),
            caption = stripHtmlCaption(obj.optString("caption")),
            userId = optFlexibleString(userObj, "id"),
            userName = userObj.optString("name").trim(),
            userAccount = userObj.optString("account").trim(),
            pageCount = pageCount,
            totalBookmarks = obj.optInt("total_bookmarks", 0).coerceAtLeast(0),
            totalView = obj.optInt("total_view", 0).coerceAtLeast(0),
            createDate = obj.optString("create_date").trim(),
            tags = tags,
            isBookmarked = obj.optBoolean("is_bookmarked", false),
            xRestrict = obj.optInt("x_restrict", 0).coerceAtLeast(0),
            isAiGenerated = aiType == 2,
            type = obj.optString("type", "illust").trim().ifEmpty { "illust" },
            width = obj.optInt("width", 0).coerceAtLeast(0),
            height = obj.optInt("height", 0).coerceAtLeast(0),
            pages = pages,
        )
    }

    fun parseIllustList(body: String): Pair<List<PixivIllust>, String?> {
        val root = runCatching { JSONObject(body) }.getOrElse {
            throw PixivException(PixivErrorCode.PARSE_ERROR, "无法解析 Pixiv 作品列表响应", cause = it)
        }
        val arr = root.optJSONArray("illusts") ?: JSONArray()
        val items = buildList {
            for (i in 0 until arr.length()) {
                val parsed = parseIllust(arr.optJSONObject(i)) ?: continue
                // 跳过已删除或不可见占位作品（Pixiv 返回 visible=false 且无图）
                if (parsed.pages.isEmpty() && parsed.title.isEmpty()) continue
                add(parsed)
            }
        }
        val nextUrl = root.optString("next_url").trim().takeIf {
            it.isNotEmpty() && !it.equals("null", ignoreCase = true)
        }
        return items to nextUrl
    }

    fun parseIllustDetailResponse(body: String): PixivIllust {
        val root = runCatching { JSONObject(body) }.getOrElse {
            throw PixivException(PixivErrorCode.PARSE_ERROR, "无法解析 Pixiv 作品详情响应", cause = it)
        }
        val illustObj = root.optJSONObject("illust") ?: root
        return parseIllust(illustObj)
            ?: throw PixivException(PixivErrorCode.NOT_FOUND, "未找到该 Pixiv 作品")
    }

    fun parseUserDetailResponse(body: String): PixivUserDetail {
        val root = runCatching { JSONObject(body) }.getOrElse {
            throw PixivException(PixivErrorCode.PARSE_ERROR, "无法解析 Pixiv 画师详情响应", cause = it)
        }
        val userObj = root.optJSONObject("user") ?: root
        val profileObj = root.optJSONObject("profile") ?: JSONObject()
        val profileImages = userObj.optJSONObject("profile_image_urls") ?: JSONObject()
        val userId = optFlexibleString(userObj, "id")
        if (userId.isEmpty()) {
            throw PixivException(PixivErrorCode.NOT_FOUND, "未找到该 Pixiv 画师")
        }
        return PixivUserDetail(
            userId = userId,
            name = userObj.optString("name").trim(),
            account = userObj.optString("account").trim(),
            comment = stripHtmlCaption(userObj.optString("comment")),
            isFollowed = userObj.optBoolean("is_followed", false),
            totalIllusts = profileObj.optInt("total_illusts", 0).coerceAtLeast(0),
            totalManga = profileObj.optInt("total_manga", 0).coerceAtLeast(0),
            totalIllustBookmarksPublic = profileObj.optInt("total_illust_bookmarks_public", 0).coerceAtLeast(0),
            profileImageUrl = profileImages.optString("medium").trim(),
        )
    }

    fun parseUserSearchResponse(body: String): List<PixivUserDetail> {
        val root = runCatching { JSONObject(body) }.getOrElse {
            throw PixivException(PixivErrorCode.PARSE_ERROR, "无法解析 Pixiv 画师搜索响应", cause = it)
        }
        val arr = root.optJSONArray("user_previews") ?: JSONArray()
        return buildList {
            for (i in 0 until arr.length()) {
                val preview = arr.optJSONObject(i) ?: continue
                if (preview.optBoolean("is_muted", false)) continue
                val userObj = preview.optJSONObject("user") ?: continue
                val userId = optFlexibleString(userObj, "id")
                if (userId.isEmpty()) continue
                val profileImages = userObj.optJSONObject("profile_image_urls") ?: JSONObject()
                add(
                    PixivUserDetail(
                        userId = userId,
                        name = userObj.optString("name").trim(),
                        account = userObj.optString("account").trim(),
                        comment = stripHtmlCaption(userObj.optString("comment")),
                        isFollowed = userObj.optBoolean("is_followed", false),
                        profileImageUrl = profileImages.optString("medium").trim(),
                    ),
                )
            }
        }
    }

    private fun parseImagePages(obj: JSONObject): List<PixivImagePage> {
        val metaPages = obj.optJSONArray("meta_pages")
        if (metaPages != null && metaPages.length() > 0) {
            val pages = buildList {
                for (i in 0 until metaPages.length()) {
                    val urls = metaPages.optJSONObject(i)?.optJSONObject("image_urls") ?: continue
                    val page = PixivImagePage(
                        squareMediumUrl = urls.optString("square_medium").trim(),
                        mediumUrl = urls.optString("medium").trim(),
                        largeUrl = urls.optString("large").trim(),
                        originalUrl = urls.optString("original").trim(),
                    )
                    if (page.thumbUrl().isNotEmpty()) add(page)
                }
            }
            if (pages.isNotEmpty()) return pages
        }

        val imageUrls = obj.optJSONObject("image_urls") ?: return emptyList()
        val metaSingle = obj.optJSONObject("meta_single_page")
        val original = metaSingle?.optString("original_image_url")?.trim().orEmpty()
        val single = PixivImagePage(
            squareMediumUrl = imageUrls.optString("square_medium").trim(),
            mediumUrl = imageUrls.optString("medium").trim(),
            largeUrl = imageUrls.optString("large").trim(),
            originalUrl = original,
        )
        return if (single.thumbUrl().isNotEmpty()) listOf(single) else emptyList()
    }

    fun stripHtmlCaption(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val withNewlines = HTML_BR_REGEX.replace(raw, "\n")
        val noTags = HTML_TAG_REGEX.replace(withNewlines, "")
        val decoded = noTags
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&nbsp;", " ")
        return MULTI_NEWLINE_REGEX.replace(decoded, "\n\n").trim()
    }

    /**
     * 校验图片文件魔数（JPEG / PNG / WEBP / GIF），拒绝 HTML 错误页或损坏流。
     */
    fun detectImageMime(bytes: ByteArray): String? {
        if (bytes.size < 12) return null
        // JPEG: FF D8 FF
        if ((bytes[0].toInt() and 0xFF) == 0xFF &&
            (bytes[1].toInt() and 0xFF) == 0xD8 &&
            (bytes[2].toInt() and 0xFF) == 0xFF
        ) {
            return "image/jpeg"
        }
        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if ((bytes[0].toInt() and 0xFF) == 0x89 &&
            bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() &&
            bytes[3] == 0x47.toByte() &&
            bytes[4] == 0x0D.toByte() &&
            bytes[5] == 0x0A.toByte() &&
            bytes[6] == 0x1A.toByte() &&
            bytes[7] == 0x0A.toByte()
        ) {
            return "image/png"
        }
        // WEBP: RIFF....WEBP
        if (bytes[0] == 'R'.code.toByte() &&
            bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() &&
            bytes[3] == 'F'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() &&
            bytes[9] == 'E'.code.toByte() &&
            bytes[10] == 'B'.code.toByte() &&
            bytes[11] == 'P'.code.toByte()
        ) {
            return "image/webp"
        }
        // GIF: GIF87a / GIF89a
        if (bytes[0] == 'G'.code.toByte() &&
            bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() &&
            bytes[3] == '8'.code.toByte() &&
            (bytes[4] == '7'.code.toByte() || bytes[4] == '9'.code.toByte()) &&
            bytes[5] == 'a'.code.toByte()
        ) {
            return "image/gif"
        }
        return null
    }

    fun extensionForMime(mime: String?): String = when (mime?.lowercase()) {
        "image/png" -> "png"
        "image/webp" -> "webp"
        "image/gif" -> "gif"
        else -> "jpg"
    }

    private fun optFlexibleString(obj: JSONObject, key: String): String {
        val raw = obj.opt(key) ?: return ""
        if (raw == JSONObject.NULL) return ""
        return raw.toString().trim()
    }
}
