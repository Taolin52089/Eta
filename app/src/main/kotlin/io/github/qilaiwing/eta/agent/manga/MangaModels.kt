package io.github.qilaiwing.eta.agent.manga

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

internal enum class MangaErrorCode {
    DISABLED,
    INVALID_ARGUMENT,
    AUTH_REQUIRED,
    AUTH_ERROR,
    FAVORITE_STATE_MISMATCH,
    CONFIRM_REQUIRED,
    NETWORK,
    DOMAIN_UNAVAILABLE,
    HTTP_ERROR,
    DECRYPT_ERROR,
    PARSE_ERROR,
    IMAGE_DECODE,
    NOT_FOUND,
    EXPORT_ERROR,
    CANCELLED,
}

internal class MangaException(
    val code: MangaErrorCode,
    override val message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

internal enum class MangaSearchOrder(val wireValue: String, val apiParam: String) {
    LATEST("latest", "mr"),
    POPULAR("popular", "mv"),
    PICTURES("pictures", "mp"),
    LIKES("likes", "tf"),
    SCORE("score", "tr"),
    ;

    companion object {
        fun fromWireValue(raw: String?, defaultOrder: MangaSearchOrder = LATEST): MangaSearchOrder =
            when (raw?.trim()?.lowercase()) {
                "latest", "mr" -> LATEST
                "popular", "mv" -> POPULAR
                "pictures", "mp" -> PICTURES
                "likes", "tf" -> LIKES
                "score", "rating", "tr" -> SCORE
                else -> defaultOrder
            }
    }
}

internal enum class MangaSearchScope(val wireValue: String, val mainTag: Int) {
    ALL("all", 0),
    WORK("work", 1),
    AUTHOR("author", 2),
    TAG("tag", 3),
    CHARACTER("character", 4),
    ;

    companion object {
        fun fromWireValue(raw: String?): MangaSearchScope =
            when (raw?.trim()?.lowercase()) {
                "work", "works", "1" -> WORK
                "author", "artist", "2" -> AUTHOR
                "tag", "tags", "3" -> TAG
                "character", "actor", "actors", "4" -> CHARACTER
                else -> ALL
            }
    }
}

/**
 * 经 Phase 0 `/categories` & `/categories/filter` 实测验证的有效分类映射。
 */
internal enum class MangaBrowseCategory(val wireValue: String, val apiSlug: String) {
    ALL("all", "0"),
    DOUJIN("doujin", "doujin"),
    SINGLE("single", "single"),
    SHORT("short", "short"),
    HANMAN("hanman", "hanman"),
    MEIMAN("meiman", "meiman"),
    COSPLAY("cosplay", "another_cosplay"),
    THREE_D("3d", "3D"),
    ANOTHER("another", "another"),
    ;

    companion object {
        fun fromWireValue(raw: String?): MangaBrowseCategory =
            when (raw?.trim()?.lowercase()) {
                "doujin", "同人" -> DOUJIN
                "single", "单本", "單本" -> SINGLE
                "short", "短篇" -> SHORT
                "hanman", "韩漫", "韓漫" -> HANMAN
                "meiman", "english", "美漫" -> MEIMAN
                "cosplay", "another_cosplay", "doujin_cosplay" -> COSPLAY
                "3d" -> THREE_D
                "another", "other", "其他" -> ANOTHER
                else -> ALL
            }
    }
}

internal enum class MangaTimeRange(val wireValue: String, val apiSuffix: String) {
    ALL("all", ""),
    TODAY("today", "t"),
    WEEK("week", "w"),
    MONTH("month", "m"),
    ;

    companion object {
        fun fromWireValue(raw: String?): MangaTimeRange =
            when (raw?.trim()?.lowercase()) {
                "today", "day", "daily", "t" -> TODAY
                "week", "weekly", "w" -> WEEK
                "month", "monthly", "m" -> MONTH
                else -> ALL
            }
    }
}

internal enum class MangaExportFormat(
    val wireValue: String,
    val extension: String,
    val mimeType: String,
) {
    PDF("pdf", "pdf", "application/pdf"),
    ZIP("zip", "zip", "application/zip"),
    ;

    companion object {
        fun fromWireValue(raw: String?): MangaExportFormat =
            when (raw?.trim()?.lowercase()) {
                "zip", "cbz" -> ZIP
                else -> PDF
            }
    }
}

internal enum class MangaReadingMode(val wireValue: String) {
    VERTICAL("vertical"),
    LTR("ltr"),
    RTL("rtl"),
    ;

    companion object {
        fun fromWireValue(raw: String?): MangaReadingMode =
            when (raw?.trim()?.lowercase()) {
                "ltr" -> LTR
                "rtl" -> RTL
                else -> VERTICAL
            }
    }
}

@Immutable
@Serializable
internal data class MangaSearchItem(
    val albumId: String,
    val title: String,
    val author: String = "",
    val category: String = "",
    val addDate: String = "",
)

@Immutable
@Serializable
internal data class MangaSearchPage(
    val query: String,
    val order: String = MangaSearchOrder.LATEST.wireValue,
    val page: Int = 1,
    val total: Int = 0,
    val items: List<MangaSearchItem> = emptyList(),
    val scope: String = MangaSearchScope.ALL.wireValue,
    val category: String = "",
    val timeRange: String = "",
    val isBrowse: Boolean = false,
)

@Immutable
@Serializable
internal data class MangaChapterBrief(
    val chapterId: String,
    val title: String,
    val sort: Int,
)

@Immutable
@Serializable
internal data class MangaAlbumDetail(
    val albumId: String,
    val title: String,
    val authors: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val works: List<String> = emptyList(),
    val actors: List<String> = emptyList(),
    val description: String = "",
    val totalViews: String = "",
    val likes: String = "",
    val totalPhotos: Int = 0,
    val addTime: Long = 0L,
    val chapters: List<MangaChapterBrief> = emptyList(),
)

@Immutable
@Serializable
internal data class MangaChapterDetail(
    val chapterId: String,
    val albumId: String,
    val title: String,
    val images: List<String>,
    val scrambleId: Int = JmScramble.DEFAULT_SCRAMBLE_ID,
    val addTime: Long = 0L,
    val series: List<MangaChapterBrief> = emptyList(),
)

/**
 * 会话内下载完成卡片展示摘要（仅存在于 UI payload，绝不直接暴露 `contentUri` 给 LLM 上下文）。
 */
@Immutable
@Serializable
internal data class MangaDownloadSummary(
    val albumId: String,
    val albumTitle: String,
    val format: String = MangaExportFormat.PDF.wireValue,
    val downloadScope: String = SCOPE_ALBUM,
    val chapterTitle: String = "",
    val chapterCount: Int = 1,
    val pageCount: Int = 0,
    val fileName: String = "",
    val relativePath: String = "",
    val fileSizeBytes: Long = 0L,
    val contentUri: String = "",
) {
    companion object {
        const val SCOPE_ALBUM = "album"
        const val SCOPE_CHAPTER = "chapter"
    }
}

@Immutable
internal data class JmSettingInfo(
    val imgHost: String? = null,
    val version: String? = null,
    val baseUrl: String? = null,
)

@Immutable
internal data class MangaConnectivityResult(
    val ok: Boolean,
    val apiDomain: String = "",
    val imageHost: String = "",
    val serverVersion: String = "",
    val latencyMs: Long = 0L,
    val errorCode: MangaErrorCode? = null,
    val errorMessage: String? = null,
)

internal enum class MangaFavoriteOrder(val wireValue: String, val apiParam: String) {
    FAVORITED("favorited", "mr"),
    UPDATED("updated", "mp"),
    ;

    companion object {
        fun fromWireValue(raw: String?): MangaFavoriteOrder =
            when (raw?.trim()?.lowercase()) {
                "updated", "mp" -> UPDATED
                else -> FAVORITED
            }
    }
}

@Immutable
@Serializable
internal data class MangaFolderBrief(
    val folderId: String = "",
    val name: String = "",
    val count: Int? = null,
)

@Immutable
@Serializable
internal data class MangaFavoritesPage(
    val folderId: String = "0",
    val folderName: String = "",
    val order: String = MangaFavoriteOrder.FAVORITED.wireValue,
    val page: Int = 1,
    val total: Int = 0,
    val folders: List<MangaFolderBrief> = emptyList(),
    val items: List<MangaSearchItem> = emptyList(),
)

@Immutable
internal data class MangaFavoriteMutationResult(
    val albumId: String,
    val desiredAdded: Boolean,
    val appliedType: String,
    val alreadyInTargetState: Boolean = false,
    val message: String = "",
)

@Immutable
internal data class MangaFolderMutationResult(
    val action: String,
    val folderId: String = "",
    val folderName: String = "",
    val albumId: String = "",
    val message: String = "",
)

@Immutable
internal data class MangaCheckinResult(
    val alreadyCheckedIn: Boolean = false,
    val message: String = "",
    val dailyId: String = "",
)

@Immutable
@Serializable
internal data class MangaFavoriteActionPayload(
    val albumId: String = "",
    val albumTitle: String = "",
    val action: String = "",
    val confirmed: Boolean = false,
    val alreadyInState: Boolean = false,
    val folderId: String = "",
    val folderName: String = "",
    val message: String = "",
    val accountUid: String = "",
)

@Immutable
@Serializable
internal data class MangaCheckinPayload(
    val alreadyCheckedIn: Boolean = false,
    val message: String = "",
)
