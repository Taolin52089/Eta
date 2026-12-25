package io.github.qilaiwing.eta.agent.pixiv

import androidx.compose.runtime.Immutable
import java.nio.charset.StandardCharsets
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Immutable
@Serializable
internal data class PixivCardIllust(
    val id: String = "",
    val title: String = "",
    val caption: String = "",
    val userId: String = "",
    val userName: String = "",
    val pageCount: Int = 1,
    val totalBookmarks: Int = 0,
    val totalView: Int = 0,
    val createDate: String = "",
    val tags: List<String> = emptyList(),
    val isBookmarked: Boolean = false,
    val isR18: Boolean = false,
    val isAiGenerated: Boolean = false,
    val thumbUrl: String = "",
    val previewUrl: String = "",
) {
    companion object {
        fun from(illust: PixivIllust, includeCaption: Boolean = false): PixivCardIllust = PixivCardIllust(
            id = illust.id,
            title = illust.title.take(120),
            caption = if (includeCaption) illust.caption.take(360) else "",
            userId = illust.userId,
            userName = illust.userName.take(64),
            pageCount = illust.effectivePageCount,
            totalBookmarks = illust.totalBookmarks,
            totalView = illust.totalView,
            createDate = illust.createDate.take(32),
            tags = illust.tags.take(8).map { it.take(36) },
            isBookmarked = illust.isBookmarked,
            isR18 = illust.isR18,
            isAiGenerated = illust.isAiGenerated,
            thumbUrl = illust.thumbUrl().take(320),
            previewUrl = if (includeCaption) illust.previewUrl().take(320) else "",
        )
    }
}

@Immutable
@Serializable
internal data class PixivCardArtist(
    val userId: String = "",
    val name: String = "",
    val account: String = "",
    val comment: String = "",
    val isFollowed: Boolean = false,
    val totalIllusts: Int = 0,
    val totalManga: Int = 0,
) {
    companion object {
        fun from(user: PixivUserDetail): PixivCardArtist = PixivCardArtist(
            userId = user.userId,
            name = user.name.take(64),
            account = user.account.take(48),
            comment = user.comment.take(240),
            isFollowed = user.isFollowed,
            totalIllusts = user.totalIllusts,
            totalManga = user.totalManga,
        )
    }
}

@Immutable
@Serializable
internal data class PixivCardDownload(
    val illustId: String = "",
    val title: String = "",
    val artistName: String = "",
    val pageCount: Int = 0,
    val totalBytes: Long = 0L,
    val relativeDir: String = PixivDownloader.DOWNLOAD_DISPLAY_DIR,
    val firstFileName: String = "",
    val firstContentUri: String = "",
    val firstMimeType: String = "image/jpeg",
) {
    companion object {
        fun from(result: PixivDownloadResult): PixivCardDownload = PixivCardDownload(
            illustId = result.illustId,
            title = result.title.take(120),
            artistName = result.artistName.take(64),
            pageCount = result.pageCount,
            totalBytes = result.totalBytes,
            relativeDir = result.relativeDir.take(120),
            firstFileName = result.firstFileName.take(140),
            firstContentUri = result.firstContentUri.take(280),
            firstMimeType = result.firstMimeType.take(48),
        )
    }
}

@Immutable
@Serializable
internal data class PixivCardBookmark(
    val bookmarkAction: String = "",
    val illustId: String = "",
    val title: String = "",
    val artistName: String = "",
    val restrict: String = PixivBookmarkRestrict.PRIVATE.wireValue,
    val confirmed: Boolean = false,
    val message: String = "",
    val accountUserId: String = "",
) {
    /**
     * 校验当前已登录账号与生成确认卡时的账号一致，防止退出/换号后误操作旧卡片。
     */
    fun validateAccountMatch(currentAccount: PixivAccount?) {
        val expected = accountUserId.trim()
        if (expected.isEmpty()) return
        val current = currentAccount?.takeUnless { it.expired }?.userId?.trim().orEmpty()
        if (current != expected) {
            throw PixivException(
                PixivErrorCode.INVALID_ARGUMENT,
                ACCOUNT_MISMATCH_MESSAGE,
            )
        }
    }

    companion object {
        const val ACCOUNT_MISMATCH_MESSAGE = "登录账号已变更，无法操作旧卡片"
    }
}

@Immutable
@Serializable
internal data class PixivPagingMeta(
    val action: String = PixivActivityPayload.ACTION_SEARCH,
    val query: String = "",
    val target: String = "",
    val sort: String = "",
    val duration: String = "",
    val minBookmarks: Int? = null,
    val hideAi: Boolean = true,
    val mode: String = "",
    val date: String = "",
    val artistId: String = "",
    val sourceIllustId: String = "",
    val restrict: String = "",
    val tag: String = "",
    val baseApiPage: Int = 1,
    val apiPage: Int = 1,
    val pageOffset: Int = 0,
    val batchIndex: Int = 1,
    val batchSize: Int = DEFAULT_BATCH_SIZE,
    val hasMore: Boolean = false,
    val hasNextApiPage: Boolean = false,
    val estimatedTotal: Int = 0,
    val nextBookmarkCursor: String = "",
) {
    fun normalized(): PixivPagingMeta = copy(
        action = action.take(32),
        query = query.take(80),
        target = target.take(32),
        sort = sort.take(24),
        duration = duration.take(24),
        mode = mode.take(24),
        date = date.take(16),
        artistId = artistId.take(24),
        sourceIllustId = sourceIllustId.take(24),
        restrict = restrict.take(16),
        tag = tag.take(48),
        baseApiPage = baseApiPage.coerceIn(1, 20),
        apiPage = apiPage.coerceIn(1, 20),
        pageOffset = pageOffset.coerceAtLeast(0),
        batchIndex = batchIndex.coerceAtLeast(1),
        batchSize = batchSize.coerceIn(1, 20),
        estimatedTotal = estimatedTotal.coerceAtLeast(0),
        nextBookmarkCursor = nextBookmarkCursor.filter { it.isDigit() }.take(32),
    )

    companion object {
        const val DEFAULT_BATCH_SIZE = 18
    }
}

/**
 * 通过既有 `ToolActivityMessageUi.command` / `AgentEvent.ToolFinished.command` 通道传输的
 * Pixiv 聊天卡片结构化展示负载，零 Room/IPC Schema 变更。
 *
 * 安全与预算契约：
 * - 严禁携带任何 `refresh_token` / `access_token` / 密码；
 * - [enforceBudget] 数学保障任意输入编码后 UTF-8 <= 12KB。
 */
@Immutable
@Serializable
internal data class PixivActivityPayload(
    val version: Int = VERSION,
    val action: String = ACTION_SEARCH,
    val query: String = "",
    val mode: String = "",
    val date: String = "",
    val sort: String = "",
    val restrict: String = "",
    val tag: String = "",
    val page: Int = 1,
    val total: Int = 0,
    val hiddenR18Count: Int = 0,
    val isPopularPreview: Boolean = false,
    val items: List<PixivCardIllust> = emptyList(),
    val artist: PixivCardArtist? = null,
    val detail: PixivCardIllust? = null,
    val download: PixivCardDownload? = null,
    val bookmark: PixivCardBookmark? = null,
    val authRequired: Boolean = false,
    val confirmRequired: Boolean = false,
    val errorCode: String = "",
    val errorMessage: String = "",
    val paging: PixivPagingMeta? = null,
) {
    fun encode(): String = json.encodeToString(this)

    fun enforceBudget(maxBytes: Int = MAX_ENCODED_BYTES): PixivActivityPayload {
        var current = copy(paging = paging?.normalized())
        if (current.encodedByteSize() <= maxBytes) return current

        // 第 1 步：裁减列表项标签、标题长度与简介（列表牌堆仅展示标题/作者/缩略图/角标，优先保住 18 张牌面）
        current = current.copy(
            items = current.items.map { item ->
                item.copy(
                    title = item.title.take(48),
                    userName = item.userName.take(24),
                    caption = "",
                    tags = emptyList(),
                    previewUrl = "",
                )
            },
            detail = current.detail?.let { d ->
                d.copy(
                    title = d.title.take(96),
                    caption = d.caption.take(180),
                    tags = d.tags.take(6).map { it.take(28) },
                )
            },
            artist = current.artist?.let { a ->
                a.copy(comment = a.comment.take(120))
            },
            errorMessage = current.errorMessage.take(200),
        )
        if (current.encodedByteSize() <= maxBytes) return current

        // 第 2 步：逐条减少卡片列表项数量（保留最多 DEFAULT_BATCH_SIZE 条逐步递减）
        var keepCount = minOf(current.items.size, PixivPagingMeta.DEFAULT_BATCH_SIZE)
        while (keepCount > 0 && current.encodedByteSize() > maxBytes) {
            keepCount -= 1
            current = current.copy(items = current.items.take(keepCount))
        }
        if (current.encodedByteSize() <= maxBytes) return current

        // 第 3 步：进一步裁剪详情简介/标签
        current = current.copy(
            detail = current.detail?.copy(caption = "", tags = emptyList()),
            artist = current.artist?.copy(comment = ""),
            query = current.query.take(80),
            errorMessage = current.errorMessage.take(120),
        )
        if (current.encodedByteSize() <= maxBytes) return current

        // 兜底：清空列表保留最小可渲染摘要
        return PixivActivityPayload(
            version = VERSION,
            action = current.action,
            query = current.query.take(60),
            mode = current.mode.take(24),
            page = current.page,
            total = current.total,
            hiddenR18Count = current.hiddenR18Count,
            authRequired = current.authRequired,
            confirmRequired = current.confirmRequired,
            errorCode = current.errorCode.take(40),
            errorMessage = current.errorMessage.take(100),
            bookmark = current.bookmark?.copy(title = current.bookmark.title.take(48), message = current.bookmark.message.take(80)),
            download = current.download?.copy(title = current.download.title.take(48), firstFileName = current.download.firstFileName.take(64)),
            paging = current.paging?.normalized(),
        ).let { fallback ->
            if (fallback.encodedByteSize() <= maxBytes) fallback else fallback.copy(paging = null)
        }
    }

    private fun encodedByteSize(): Int = encode().toByteArray(StandardCharsets.UTF_8).size

    companion object {
        const val VERSION = 1
        const val MAX_ENCODED_BYTES = 12 * 1024

        const val ACTION_RESOLVE = "resolve"
        const val ACTION_SEARCH = "search"
        const val ACTION_RANKING = "ranking"
        const val ACTION_ILLUST = "illust"
        const val ACTION_ARTIST = "artist"
        const val ACTION_RELATED = "related"
        const val ACTION_BOOKMARKS = "bookmarks"
        const val ACTION_BOOKMARK = "bookmark"
        const val ACTION_DOWNLOAD = "download"

        private val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = false
        }

        fun decodeOrNull(raw: String?): PixivActivityPayload? {
            if (raw.isNullOrBlank()) return null
            val trimmed = raw.trim()
            if (!trimmed.startsWith("{")) return null
            return runCatching { json.decodeFromString<PixivActivityPayload>(trimmed) }.getOrNull()
        }
    }
}
