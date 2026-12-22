package io.github.qilaiwing.eta.agent.manga

import org.json.JSONArray
import org.json.JSONObject

/**
 * JM API 协议编解码与响应解析器。
 *
 * 严格兼容：
 * - `/setting` 同时支持明文 JSONObject `data` 与 AES 加密 Base64 字符串 `data`；
 * - `/search` 与 `/categories/filter` 共用列表条目解析，优雅容忍缺省/null 字段；
 * - `/album` 单话 `series` 为空时自动补全 `[MangaChapterBrief(albumId, title, 1)]`；
 * - `/chapter_view_template` 正则提取 `scramble_id`，缺失时回退 [JmScramble.DEFAULT_SCRAMBLE_ID]。
 */
internal object JmProtocol {
    private val SCRAMBLE_ID_REGEX = Regex("""scramble_id\s*=\s*(\d+)""")

    /**
     * 计算 `/categories/filter` 的 `o` 排序参数。
     *
     * Phase 0 实测真值（2026-12-02）：
     * - 仅 `mv`（热门浏览）真实支持 `_t`/`_w`/`_m` 日/周/月排行；
     * - 其他排序拼接 `_t`/`_w`/`_m` 时服务端会静默回退到最新 `mr`，故其余排序保持原参数不拼接后缀。
     */
    fun resolveBrowseOrderParam(
        order: MangaSearchOrder,
        timeRange: MangaTimeRange,
    ): String {
        if (order == MangaSearchOrder.POPULAR && timeRange != MangaTimeRange.ALL && timeRange.apiSuffix.isNotEmpty()) {
            return "${order.apiParam}_${timeRange.apiSuffix}"
        }
        return order.apiParam
    }

    /**
     * 解包 JM 外层响应 `{"code": 200, "data": ...}`：
     * - `data` 为字符串时，走 [JmCrypto.decryptJsonData] 解密并解析为 `JSONObject`；
     * - `data` 为明文 JSONObject 时，直接返回；
     * - `code != 200` 或缺失有效 `data` 时抛出明确 [MangaException]。
     */
    fun unwrapObjectEnvelope(
        rawBody: String,
        timestampSec: Long,
        candidateSecrets: List<String> = JmCrypto.DEFAULT_DATA_SECRETS,
    ): JSONObject {
        val trimmed = rawBody.trim()
        if (trimmed.isEmpty() || !trimmed.startsWith("{")) {
            throw MangaException(MangaErrorCode.PARSE_ERROR, "服务端返回非 JSON 响应")
        }
        val envelope = runCatching { JSONObject(trimmed) }.getOrElse {
            throw MangaException(MangaErrorCode.PARSE_ERROR, "无法解析响应外层 JSON", it)
        }
        val code = envelope.optInt("code", 200)
        if (code != 200) {
            val errMsg = envelope.optCleanString("errorMsg").ifBlank {
                envelope.optCleanString("msg").ifBlank { "服务端返回错误码 $code" }
            }.take(300)
            val mappedCode = when {
                code == 401 || isAuthRequiredMessage(errMsg) -> MangaErrorCode.AUTH_REQUIRED
                code == 404 -> MangaErrorCode.NOT_FOUND
                else -> MangaErrorCode.HTTP_ERROR
            }
            throw MangaException(mappedCode, errMsg)
        }
        val dataAny: Any? = envelope.opt("data")
        return when (dataAny) {
            null -> throw MangaException(MangaErrorCode.PARSE_ERROR, "响应缺少有效 data 字段")
            is JSONObject -> dataAny
            is String -> {
                if (dataAny.isBlank()) {
                    throw MangaException(MangaErrorCode.PARSE_ERROR, "服务端响应 data 为空")
                }
                val decrypted = JmCrypto.decryptJsonData(dataAny, timestampSec, candidateSecrets)
                runCatching { JSONObject(decrypted) }.getOrElse {
                    throw MangaException(MangaErrorCode.PARSE_ERROR, "解密后的 JSON 解析失败", it)
                }
            }
            else -> throw MangaException(MangaErrorCode.PARSE_ERROR, "响应缺少有效 data 字段")
        }
    }

    fun parseSetting(
        rawBody: String,
        timestampSec: Long,
        candidateSecrets: List<String> = JmCrypto.DEFAULT_DATA_SECRETS,
    ): JmSettingInfo {
        val obj = unwrapObjectEnvelope(rawBody, timestampSec, candidateSecrets)
        val imgHost = obj.optCleanString("img_host").trimEnd('/').takeIf { it.isNotEmpty() }
        val version = obj.optCleanString("jm3_version").takeIf { it.isNotEmpty() }
            ?: obj.optCleanString("version").takeIf { it.isNotEmpty() }
        val baseUrl = obj.optCleanString("base_url").trimEnd('/').takeIf { it.isNotEmpty() }
        return JmSettingInfo(
            imgHost = imgHost,
            version = version,
            baseUrl = baseUrl,
        )
    }

    fun parseSearch(
        rawBody: String,
        timestampSec: Long,
        query: String,
        order: MangaSearchOrder,
        page: Int,
        scope: MangaSearchScope = MangaSearchScope.ALL,
        candidateSecrets: List<String> = JmCrypto.DEFAULT_DATA_SECRETS,
    ): MangaSearchPage {
        val obj = unwrapObjectEnvelope(rawBody, timestampSec, candidateSecrets)
        val (total, items) = parseListContent(obj)
        return MangaSearchPage(
            query = query,
            order = order.wireValue,
            page = page.coerceAtLeast(1),
            total = total.coerceAtLeast(items.size),
            items = items,
            scope = scope.wireValue,
            isBrowse = false,
        )
    }

    fun parseBrowse(
        rawBody: String,
        timestampSec: Long,
        category: MangaBrowseCategory,
        timeRange: MangaTimeRange,
        order: MangaSearchOrder,
        page: Int,
        candidateSecrets: List<String> = JmCrypto.DEFAULT_DATA_SECRETS,
    ): MangaSearchPage {
        val obj = unwrapObjectEnvelope(rawBody, timestampSec, candidateSecrets)
        val (total, items) = parseListContent(obj)
        return MangaSearchPage(
            query = "",
            order = order.wireValue,
            page = page.coerceAtLeast(1),
            total = total.coerceAtLeast(items.size),
            items = items,
            scope = "",
            category = category.wireValue,
            timeRange = timeRange.wireValue,
            isBrowse = true,
        )
    }

    fun parseAlbum(
        rawBody: String,
        timestampSec: Long,
        requestedAlbumId: String = "",
        candidateSecrets: List<String> = JmCrypto.DEFAULT_DATA_SECRETS,
    ): MangaAlbumDetail {
        val obj = unwrapObjectEnvelope(rawBody, timestampSec, candidateSecrets)
        val albumId = obj.optCleanString("id").ifEmpty { requestedAlbumId.trim() }.take(32)
        val title = obj.optCleanString("name")
        if (albumId.isEmpty() || title.isEmpty()) {
            throw MangaException(MangaErrorCode.NOT_FOUND, "未找到对应的漫画详情（id=${requestedAlbumId.take(32)}）")
        }
        val authors = readStringList(obj.opt("author"))
        val tags = readStringList(obj.opt("tags"))
        val works = readStringList(obj.opt("works"))
        val actors = readStringList(obj.opt("actors"))
        val description = obj.optCleanString("description")
        val totalViews = obj.optCleanString("total_views").take(24)
        val likes = obj.optCleanString("likes").take(24)
        val totalPhotos = obj.optString("total_photos").toIntOrNull() ?: obj.optInt("total_photos", 0)
        val addTime = obj.optString("addtime").toLongOrNull() ?: obj.optLong("addtime", 0L)

        val parsedChapters = parseSeriesArray(obj.optJSONArray("series"))
        val chapters = if (parsedChapters.isNotEmpty()) {
            parsedChapters
        } else {
            listOf(
                MangaChapterBrief(
                    chapterId = albumId,
                    title = "第1话",
                    sort = 1,
                ),
            )
        }

        return MangaAlbumDetail(
            albumId = albumId,
            title = title,
            authors = authors,
            tags = tags,
            works = works,
            actors = actors,
            description = description,
            totalViews = totalViews,
            likes = likes,
            totalPhotos = totalPhotos.coerceAtLeast(0),
            addTime = addTime,
            chapters = chapters,
        )
    }

    fun parseChapter(
        rawBody: String,
        timestampSec: Long,
        requestedChapterId: String = "",
        albumIdHint: String = "",
        scrambleId: Int = JmScramble.DEFAULT_SCRAMBLE_ID,
        candidateSecrets: List<String> = JmCrypto.DEFAULT_DATA_SECRETS,
    ): MangaChapterDetail {
        val obj = unwrapObjectEnvelope(rawBody, timestampSec, candidateSecrets)
        val chapterId = sanitizeNumericId(obj.optCleanString("id"))
            .ifEmpty { sanitizeNumericId(requestedChapterId) }
        val title = obj.optCleanString("name")
        if (chapterId.isEmpty()) {
            throw MangaException(MangaErrorCode.NOT_FOUND, "未找到章节数据（章节 ID 格式不正确）")
        }
        val imagesArr = obj.optJSONArray("images") ?: JSONArray()
        val images = ArrayList<String>(imagesArr.length())
        for (i in 0 until imagesArr.length()) {
            val name = imagesArr.optString(i).takeUnless { it == "null" }.orEmpty().trim()
            if (name.isNotEmpty()) images.add(name)
        }
        val addTime = obj.optString("addtime").toLongOrNull() ?: obj.optLong("addtime", 0L)
        val series = parseSeriesArray(obj.optJSONArray("series"))
        val resolvedAlbumId = sanitizeNumericId(albumIdHint).ifEmpty { chapterId }
        return MangaChapterDetail(
            chapterId = chapterId,
            albumId = resolvedAlbumId,
            title = title,
            images = images,
            scrambleId = if (scrambleId > 0) scrambleId else JmScramble.DEFAULT_SCRAMBLE_ID,
            addTime = addTime,
            series = series,
        )
    }

    fun parseScrambleIdFromTemplate(html: String?): Int {
        if (html.isNullOrBlank()) return JmScramble.DEFAULT_SCRAMBLE_ID
        val match = SCRAMBLE_ID_REGEX.find(html) ?: return JmScramble.DEFAULT_SCRAMBLE_ID
        return match.groupValues.getOrNull(1)?.toIntOrNull()?.takeIf { it > 0 }
            ?: JmScramble.DEFAULT_SCRAMBLE_ID
    }

    internal fun parseSeriesArray(seriesArr: JSONArray?): List<MangaChapterBrief> {
        if (seriesArr == null || seriesArr.length() == 0) return emptyList()
        val list = ArrayList<MangaChapterBrief>(seriesArr.length())
        for (i in 0 until seriesArr.length()) {
            val item = seriesArr.optJSONObject(i) ?: continue
            val cid = sanitizeNumericId(item.optCleanString("id"))
            if (cid.isEmpty()) continue
            val sort = item.optString("sort").toIntOrNull()
                ?: item.optInt("sort", i + 1)
            val rawName = item.optCleanString("name")
            val title = rawName.ifEmpty { "第${sort}话" }
            list.add(
                MangaChapterBrief(
                    chapterId = cid,
                    title = title,
                    sort = sort,
                ),
            )
        }
        return list.sortedBy { it.sort }.distinctBy { it.chapterId }
    }

    private fun parseListContent(obj: JSONObject): Pair<Int, List<MangaSearchItem>> {
        val total = obj.optFlexibleInt("total")
        val content = obj.optJSONArray("content") ?: JSONArray()
        return total to parseAlbumItemsArray(content)
    }

    internal data class JmFavoriteRawResult(
        val status: String,
        val msg: String,
        val type: String,
    )

    internal fun sanitizeNumericId(raw: String?): String {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed.length > 32) return ""
        return if (trimmed.all { it.isDigit() }) trimmed else ""
    }

    internal fun isAuthRequiredMessage(msg: String?): Boolean {
        if (msg.isNullOrBlank()) return false
        val lower = msg.lowercase()
        return AUTH_REQUIRED_MARKERS.any { lower.contains(it) }
    }

    internal fun isCredentialErrorMessage(msg: String?): Boolean {
        if (msg.isNullOrBlank()) return false
        val lower = msg.lowercase()
        return CREDENTIAL_ERROR_MARKERS.any { lower.contains(it) }
    }

    internal fun isNotFavoritedMessage(msg: String?): Boolean {
        if (msg.isNullOrBlank()) return false
        val lower = msg.lowercase()
        return NOT_FAVORITED_MARKERS.any { lower.contains(it) }
    }

    fun parseLogin(
        rawBody: String,
        timestampSec: Long,
        fallbackAvs: String? = null,
        nowMs: Long = System.currentTimeMillis(),
        candidateSecrets: List<String> = JmCrypto.DEFAULT_DATA_SECRETS,
    ): Pair<MangaAccount, String> {
        val obj = try {
            unwrapObjectEnvelope(rawBody, timestampSec, candidateSecrets)
        } catch (e: MangaException) {
            if (e.code == MangaErrorCode.HTTP_ERROR && isCredentialErrorMessage(e.message)) {
                throw MangaException(MangaErrorCode.AUTH_ERROR, e.message, e)
            }
            throw e
        }
        val errMsg = obj.optCleanString("errorMsg").ifBlank { obj.optCleanString("msg") }
        if (isAuthRequiredMessage(errMsg)) {
            throw MangaException(MangaErrorCode.AUTH_REQUIRED, errMsg)
        }
        if (isCredentialErrorMessage(errMsg)) {
            throw MangaException(MangaErrorCode.AUTH_ERROR, errMsg)
        }

        val uid = obj.optCleanString("uid").ifEmpty { obj.optCleanString("id") }.take(64)
        val username = obj.optCleanString("username").ifEmpty { obj.optCleanString("uname") }.take(64)
        if (uid.isEmpty() && username.isEmpty()) {
            throw MangaException(
                MangaErrorCode.AUTH_ERROR,
                errMsg.ifBlank { "登录失败，请检查账号和密码是否正确" },
            )
        }
        val avs = obj.optCleanString("s").ifEmpty { fallbackAvs?.trim().orEmpty() }
        if (avs.isEmpty()) {
            throw MangaException(MangaErrorCode.AUTH_ERROR, "登录成功但未获取到有效会话凭据（AVS）")
        }

        val account = MangaAccount(
            uid = uid,
            username = username.ifEmpty { "JM#$uid" },
            level = obj.optFlexibleInt("level"),
            levelName = obj.optCleanString("level_name").take(32),
            coin = obj.optFlexibleInt("coin"),
            albumFavorites = obj.optFlexibleInt("album_favorites"),
            albumFavoritesMax = obj.optFlexibleInt("album_favorites_max"),
            exp = obj.optFlexibleLong("exp"),
            expPercent = obj.optFlexibleInt("expPercent").coerceIn(0, 100),
            expired = false,
            updatedAt = nowMs,
        )
        return account to avs
    }

    fun parseFavorites(
        rawBody: String,
        timestampSec: Long,
        folderId: String = "0",
        order: MangaFavoriteOrder = MangaFavoriteOrder.FAVORITED,
        page: Int = 1,
        candidateSecrets: List<String> = JmCrypto.DEFAULT_DATA_SECRETS,
    ): MangaFavoritesPage {
        val obj = unwrapObjectEnvelope(rawBody, timestampSec, candidateSecrets)
        val msg = obj.optCleanString("msg").ifEmpty { obj.optCleanString("errorMsg") }
        if (isAuthRequiredMessage(msg)) {
            throw MangaException(MangaErrorCode.AUTH_REQUIRED, msg)
        }
        val total = obj.optFlexibleInt("total")
        val folders = parseFolderList(obj.optJSONArray("folder_list"))
        val listArray = obj.optJSONArray("list") ?: obj.optJSONArray("content") ?: JSONArray()
        val items = parseAlbumItemsArray(listArray)
        val normalizedFolderId = folderId.trim().ifEmpty { "0" }
        val selectedName = if (normalizedFolderId == "0") {
            ""
        } else {
            folders.firstOrNull { it.folderId == normalizedFolderId }?.name.orEmpty()
        }
        return MangaFavoritesPage(
            folderId = normalizedFolderId,
            folderName = selectedName,
            order = order.wireValue,
            page = page.coerceAtLeast(1),
            total = total.coerceAtLeast(items.size),
            folders = folders,
            items = items,
        )
    }

    fun parseFavoriteMutation(
        rawBody: String,
        timestampSec: Long,
        candidateSecrets: List<String> = JmCrypto.DEFAULT_DATA_SECRETS,
    ): JmFavoriteRawResult {
        val obj = unwrapObjectEnvelope(rawBody, timestampSec, candidateSecrets)
        val status = obj.optCleanString("status").lowercase()
        val msg = obj.optCleanString("msg").ifEmpty { obj.optCleanString("message") }
        val type = obj.optCleanString("type").lowercase()
        if (isAuthRequiredMessage(msg)) {
            throw MangaException(MangaErrorCode.AUTH_REQUIRED, msg)
        }
        if ((status == "fail" || status == "error") && type.isEmpty()) {
            throw MangaException(MangaErrorCode.HTTP_ERROR, msg.ifBlank { "收藏操作失败" })
        }
        return JmFavoriteRawResult(
            status = status,
            msg = msg,
            type = type,
        )
    }

    fun parseFavoriteFolderMutation(
        rawBody: String,
        timestampSec: Long,
        candidateSecrets: List<String> = JmCrypto.DEFAULT_DATA_SECRETS,
    ): Pair<String, String> {
        val obj = unwrapObjectEnvelope(rawBody, timestampSec, candidateSecrets)
        val status = obj.optCleanString("status").lowercase()
        val msg = obj.optCleanString("msg").ifEmpty { obj.optCleanString("message") }
        if (isAuthRequiredMessage(msg)) {
            throw MangaException(MangaErrorCode.AUTH_REQUIRED, msg)
        }
        if (status == "fail" || status == "error") {
            throw MangaException(MangaErrorCode.HTTP_ERROR, msg.ifBlank { "收藏夹操作失败" })
        }
        return status to msg
    }

    fun parseDailyInfo(
        rawBody: String,
        timestampSec: Long,
        candidateSecrets: List<String> = JmCrypto.DEFAULT_DATA_SECRETS,
    ): String {
        val obj = unwrapObjectEnvelope(rawBody, timestampSec, candidateSecrets)
        val msg = obj.optCleanString("msg").ifEmpty { obj.optCleanString("errorMsg") }
        if (isAuthRequiredMessage(msg)) {
            throw MangaException(MangaErrorCode.AUTH_REQUIRED, msg)
        }
        val directId = obj.optCleanString("daily_id")
            .ifEmpty { obj.optCleanString("dailyId") }
        if (directId.isNotEmpty()) return directId

        val arrays = listOfNotNull(
            obj.optJSONArray("record"),
            obj.optJSONArray("list"),
            obj.optJSONArray("daily_list"),
        )
        for (arr in arrays) {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val id = item.optCleanString("daily_id")
                    .ifEmpty { item.optCleanString("id") }
                if (id.isNotEmpty()) return id
            }
        }
        throw MangaException(
            MangaErrorCode.PARSE_ERROR,
            msg.ifBlank { "未获取到今日签到任务编号（daily_id）" },
        )
    }

    fun parseDailyCheckin(
        rawBody: String,
        timestampSec: Long,
        dailyId: String = "",
        candidateSecrets: List<String> = JmCrypto.DEFAULT_DATA_SECRETS,
    ): MangaCheckinResult {
        val trimmed = rawBody.trim()
        val envelope = runCatching { JSONObject(trimmed) }.getOrElse {
            throw MangaException(MangaErrorCode.PARSE_ERROR, "无法解析签到响应 JSON", it)
        }
        val code = envelope.optInt("code", 200)
        if (code != 200) {
            val errMsg = envelope.optCleanString("errorMsg").ifBlank {
                envelope.optCleanString("msg").ifBlank { "签到失败（错误码 $code）" }
            }.take(300)
            if (code == 401 || isAuthRequiredMessage(errMsg)) {
                throw MangaException(MangaErrorCode.AUTH_REQUIRED, errMsg)
            }
            if (isAlreadyCheckedInMessage(errMsg)) {
                return MangaCheckinResult(
                    alreadyCheckedIn = true,
                    message = errMsg,
                    dailyId = dailyId,
                )
            }
            throw MangaException(MangaErrorCode.HTTP_ERROR, errMsg)
        }

        val dataAny: Any? = envelope.opt("data")
        val msg = when (dataAny) {
            null -> envelope.optCleanString("msg")
            is JSONObject -> {
                dataAny.optCleanString("msg")
                    .ifEmpty { dataAny.optCleanString("message") }
                    .ifEmpty { dataAny.optCleanString("status") }
            }
            is String -> {
                if (dataAny.isBlank()) {
                    ""
                } else {
                    val decrypted = JmCrypto.decryptJsonData(dataAny, timestampSec, candidateSecrets).trim()
                    if (decrypted.startsWith("{")) {
                        val obj = runCatching { JSONObject(decrypted) }.getOrNull()
                        obj?.optCleanString("msg")
                            ?.ifEmpty { obj.optCleanString("message") }
                            ?.ifEmpty { obj.optCleanString("status") }
                            .orEmpty()
                    } else {
                        decrypted.trim('"')
                    }
                }
            }
            else -> envelope.optCleanString("msg")
        }
        if (isAuthRequiredMessage(msg)) {
            throw MangaException(MangaErrorCode.AUTH_REQUIRED, msg)
        }
        val already = isAlreadyCheckedInMessage(msg)
        return MangaCheckinResult(
            alreadyCheckedIn = already,
            message = msg.ifBlank { if (already) "今日已签到" else "签到成功" },
            dailyId = dailyId,
        )
    }

    private fun isAlreadyCheckedInMessage(msg: String): Boolean {
        if (msg.isBlank()) return false
        val lower = msg.lowercase()
        return ALREADY_CHECKIN_MARKERS.any { lower.contains(it) }
    }

    private fun parseFolderList(arr: JSONArray?): List<MangaFolderBrief> {
        if (arr == null || arr.length() == 0) return emptyList()
        val seen = LinkedHashSet<String>()
        val result = ArrayList<MangaFolderBrief>(arr.length())
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val fid = item.optCleanString("FID")
                .ifEmpty { item.optCleanString("fid") }
                .ifEmpty { item.optCleanString("id") }
                .take(32)
            val name = item.optCleanString("name")
                .ifEmpty { item.optCleanString("folder_name") }
                .take(48)
            if (fid.isEmpty() || fid == "0" || name.isEmpty()) continue
            if (!seen.add(fid)) continue
            val count = item.optNullableInt("count")
                ?: item.optNullableInt("total")
                ?: item.optNullableInt("num")
            result.add(MangaFolderBrief(folderId = fid, name = name, count = count))
        }
        return result
    }

    private fun parseAlbumItemsArray(array: JSONArray): List<MangaSearchItem> {
        val items = ArrayList<MangaSearchItem>(array.length())
        for (i in 0 until array.length()) {
            val itemObj = array.optJSONObject(i) ?: continue
            val albumId = itemObj.optCleanString("id").take(32)
            val title = itemObj.optCleanString("name")
            if (albumId.isEmpty() || title.isEmpty()) continue
            val author = itemObj.optCleanString("author")
            val categoryRaw: Any? = itemObj.opt("category")
            val categoryTitle = when (categoryRaw) {
                null -> ""
                is JSONObject -> categoryRaw.optCleanString("title")
                is String -> categoryRaw.takeUnless { it.equals("null", ignoreCase = true) }.orEmpty().trim()
                else -> ""
            }
            val subRaw: Any? = itemObj.opt("category_sub")
            val subTitle = when (subRaw) {
                null -> ""
                is JSONObject -> subRaw.optCleanString("title")
                is String -> subRaw.takeUnless { it.equals("null", ignoreCase = true) }.orEmpty().trim()
                else -> ""
            }
            val category = when {
                categoryTitle.isNotEmpty() && subTitle.isNotEmpty() && categoryTitle != subTitle ->
                    "$categoryTitle · $subTitle"
                categoryTitle.isNotEmpty() -> categoryTitle
                else -> subTitle
            }
            val addDate = itemObj.optCleanString("adddate").take(24)
            items.add(
                MangaSearchItem(
                    albumId = albumId,
                    title = title,
                    author = author,
                    category = category,
                    addDate = addDate,
                ),
            )
        }
        return items
    }

    private fun JSONObject.optFlexibleInt(key: String, default: Int = 0): Int {
        if (isNull(key)) return default
        return optCleanString(key).toIntOrNull() ?: optInt(key, default)
    }

    private fun JSONObject.optNullableInt(key: String): Int? {
        if (!has(key) || isNull(key)) return null
        val str = optCleanString(key)
        if (str.isNotEmpty()) return str.toIntOrNull()
        return runCatching { getInt(key) }.getOrNull()
    }

    private fun JSONObject.optFlexibleLong(key: String, default: Long = 0L): Long {
        if (isNull(key)) return default
        return optCleanString(key).toLongOrNull() ?: optLong(key, default)
    }

    private val AUTH_REQUIRED_MARKERS = listOf(
        "請先登入",
        "请先登录",
        "尚未登入",
        "尚未登录",
        "未登入",
        "未登录",
        "please login",
        "not logged in",
        "login required",
    )

    private val CREDENTIAL_ERROR_MARKERS = listOf(
        "帳號或密碼錯誤",
        "账号或密码错误",
        "密碼錯誤",
        "密码错误",
        "帳號不存在",
        "账号不存在",
        "無效的使用者",
        "无效的用户名",
        "登入失敗",
        "登录失败",
        "invalid username",
        "invalid password",
        "wrong password",
    )

    private val NOT_FAVORITED_MARKERS = listOf(
        "請先收藏",
        "请先收藏",
        "尚未收藏",
        "未收藏",
        "not in favorite",
        "not favorite",
    )

    private val ALREADY_CHECKIN_MARKERS = listOf(
        "已簽到",
        "已签到",
        "已經簽到",
        "已经签到",
        "今日已簽",
        "今日已签",
        "重複簽到",
        "重复签到",
        "already checked",
        "already sign",
    )

    private fun JSONObject.optCleanString(key: String): String {
        if (isNull(key)) return ""
        val raw = optString(key, "").trim()
        return if (raw.equals("null", ignoreCase = true)) "" else raw
    }

    private fun readStringList(value: Any?): List<String> = when (value) {
        is JSONArray -> buildList {
            for (i in 0 until value.length()) {
                val s = value.optString(i).takeUnless { it == "null" }.orEmpty().trim()
                if (s.isNotEmpty()) add(s)
            }
        }
        is String -> value.takeUnless { it.equals("null", ignoreCase = true) }
            .orEmpty()
            .split(' ', ',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        else -> emptyList()
    }
}
