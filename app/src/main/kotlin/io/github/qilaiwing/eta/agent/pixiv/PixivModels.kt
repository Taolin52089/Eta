package io.github.qilaiwing.eta.agent.pixiv

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

@Immutable
@Serializable
internal data class PixivImagePage(
    val squareMediumUrl: String = "",
    val mediumUrl: String = "",
    val largeUrl: String = "",
    val originalUrl: String = "",
) {
    /** 列表/牌堆/缩略条优先使用 medium/squareMedium，避免缩略图直接下载超大 large 原图。 */
    fun thumbUrl(): String =
        mediumUrl.ifBlank { squareMediumUrl.ifBlank { largeUrl.ifBlank { originalUrl } } }

    fun displayUrl(quality: PixivImageQuality): String = when (quality) {
        PixivImageQuality.ORIGINAL ->
            originalUrl.ifBlank { largeUrl.ifBlank { mediumUrl.ifBlank { squareMediumUrl } } }
        PixivImageQuality.LARGE ->
            largeUrl.ifBlank { mediumUrl.ifBlank { originalUrl.ifBlank { squareMediumUrl } } }
    }
}

@Immutable
@Serializable
internal data class PixivIllust(
    val id: String = "",
    val title: String = "",
    val caption: String = "",
    val userId: String = "",
    val userName: String = "",
    val userAccount: String = "",
    val pageCount: Int = 1,
    val totalBookmarks: Int = 0,
    val totalView: Int = 0,
    val createDate: String = "",
    val tags: List<String> = emptyList(),
    val isBookmarked: Boolean = false,
    val xRestrict: Int = 0,
    val isAiGenerated: Boolean = false,
    val type: String = "illust",
    val width: Int = 0,
    val height: Int = 0,
    val pages: List<PixivImagePage> = emptyList(),
) {
    val isR18: Boolean
        get() = xRestrict > 0

    val effectivePageCount: Int
        get() = maxOf(pageCount, pages.size).coerceAtLeast(1)

    fun thumbUrl(): String = pages.firstOrNull()?.thumbUrl().orEmpty()

    /** 单作品详情预览卡仍使用大图；列表缩略图使用 [thumbUrl]。 */
    fun previewUrl(): String = pages.firstOrNull()?.displayUrl(PixivImageQuality.LARGE).orEmpty()

    fun pageUrl(pageIndex: Int, quality: PixivImageQuality): String {
        val page = pages.getOrNull(pageIndex) ?: pages.firstOrNull() ?: return ""
        return page.displayUrl(quality)
    }
}

@Immutable
@Serializable
internal data class PixivUserDetail(
    val userId: String = "",
    val name: String = "",
    val account: String = "",
    val comment: String = "",
    val isFollowed: Boolean = false,
    val totalIllusts: Int = 0,
    val totalManga: Int = 0,
    val totalIllustBookmarksPublic: Int = 0,
    val profileImageUrl: String = "",
)

@Immutable
internal data class PixivIllustListResult(
    val items: List<PixivIllust>,
    val nextUrl: String? = null,
    val page: Int = 1,
    val total: Int = items.size,
    val hiddenR18Count: Int = 0,
    val isPopularPreview: Boolean = false,
    val effectiveSort: PixivSearchSort? = null,
    val note: String? = null,
)

@Immutable
internal data class PixivArtistResult(
    val user: PixivUserDetail,
    val illusts: List<PixivIllust>,
    val nextUrl: String? = null,
    val page: Int = 1,
    val hiddenR18Count: Int = 0,
)

@Immutable
internal data class PixivConnectivityResult(
    val ok: Boolean,
    val latencyMs: Long = 0L,
    val accountName: String = "",
    val isPremium: Boolean = false,
    val errorMessage: String? = null,
)

internal enum class PixivRankingMode(
    val wireValue: String,
    val isR18: Boolean = false,
) {
    DAY("day"),
    WEEK("week"),
    MONTH("month"),
    DAY_MALE("day_male"),
    DAY_FEMALE("day_female"),
    WEEK_ORIGINAL("week_original"),
    WEEK_ROOKIE("week_rookie"),
    DAY_MANGA("day_manga"),
    DAY_R18("day_r18", isR18 = true),
    WEEK_R18("week_r18", isR18 = true),
    ;

    companion object {
        fun fromWireValue(raw: String?): PixivRankingMode {
            val normalized = raw?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.wireValue == normalized } ?: DAY
        }
    }
}

internal enum class PixivSearchTarget(
    val wireValue: String,
    val apiValue: String,
) {
    PARTIAL_TAG("partial_tag", "partial_match_for_tags"),
    EXACT_TAG("exact_tag", "exact_match_for_tags"),
    TITLE_AND_CAPTION("title_and_caption", "title_and_caption"),
    ;

    companion object {
        fun fromWireValue(raw: String?): PixivSearchTarget {
            val normalized = raw?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull {
                it.wireValue == normalized || it.apiValue == normalized
            } ?: PARTIAL_TAG
        }
    }
}

internal enum class PixivSearchSort(
    val wireValue: String,
) {
    POPULAR_DESC("popular_desc"),
    DATE_DESC("date_desc"),
    DATE_ASC("date_asc"),
    ;

    companion object {
        fun fromWireValue(raw: String?): PixivSearchSort {
            val normalized = raw?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.wireValue == normalized } ?: POPULAR_DESC
        }
    }
}

@Serializable
internal enum class PixivImageQuality(
    val wireValue: String,
) {
    LARGE("large"),
    ORIGINAL("original"),
    ;

    companion object {
        fun fromWireValue(raw: String?): PixivImageQuality {
            val normalized = raw?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.wireValue == normalized } ?: LARGE
        }
    }
}

@Serializable
internal enum class PixivBookmarkRestrict(
    val wireValue: String,
) {
    PRIVATE("private"),
    PUBLIC("public"),
    ;

    companion object {
        fun fromWireValue(
            raw: String?,
            defaultValue: PixivBookmarkRestrict = PRIVATE,
        ): PixivBookmarkRestrict {
            val normalized = raw?.trim()?.lowercase().orEmpty()
            if (normalized.isEmpty()) return defaultValue
            return entries.firstOrNull { it.wireValue == normalized } ?: defaultValue
        }
    }
}

internal enum class PixivErrorCode {
    DISABLED,
    AUTH_REQUIRED,
    INVALID_ARGUMENT,
    NETWORK,
    HTTP_ERROR,
    RATE_LIMITED,
    NOT_FOUND,
    PARSE_ERROR,
    CONFIRM_REQUIRED,
    EXPORT_ERROR,
    CANCELLED,
}

internal class PixivException(
    val code: PixivErrorCode,
    override val message: String,
    val httpStatus: Int? = null,
    cause: Throwable? = null,
) : RuntimeException(message, cause)
