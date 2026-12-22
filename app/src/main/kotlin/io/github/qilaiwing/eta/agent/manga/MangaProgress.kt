package io.github.qilaiwing.eta.agent.manga

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

@Immutable
@Serializable
internal data class MangaProgress(
    val albumId: String,
    val chapterId: String,
    val chapterIndex: Int = 1,
    val chapterTitle: String = "",
    val pageIndex: Int = 0,
    val pageCount: Int = 0,
    val updatedAt: Long = 0L,
) {
    val displayPageNumber: Int
        get() = (pageIndex + 1).coerceAtLeast(1)
}
