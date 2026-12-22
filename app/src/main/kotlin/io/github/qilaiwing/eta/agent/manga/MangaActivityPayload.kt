package io.github.qilaiwing.eta.agent.manga

import androidx.compose.runtime.Immutable
import java.nio.charset.StandardCharsets
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Immutable
@Serializable
internal data class MangaPagingMeta(
    val action: String = MangaActivityPayload.ACTION_SEARCH,
    val query: String = "",
    val scope: String = "",
    val category: String = "",
    val timeRange: String = "",
    val order: String = MangaSearchOrder.LATEST.wireValue,
    val folderId: String = "",
    val baseApiPage: Int = 1,
    val apiPage: Int = 1,
    val pageOffset: Int = 0,
    val batchIndex: Int = 1,
    val batchSize: Int = DEFAULT_BATCH_SIZE,
    val hasMore: Boolean = false,
    val total: Int = 0,
) {
    fun normalized(): MangaPagingMeta = copy(
        action = action.take(32),
        query = query.take(80),
        scope = scope.take(24),
        category = category.take(32),
        timeRange = timeRange.take(24),
        order = order.take(24),
        folderId = folderId.take(32),
        baseApiPage = baseApiPage.coerceAtLeast(1),
        apiPage = apiPage.coerceAtLeast(1),
        pageOffset = pageOffset.coerceAtLeast(0),
        batchIndex = batchIndex.coerceAtLeast(1),
        batchSize = batchSize.coerceIn(1, 20),
        total = total.coerceAtLeast(0),
    )

    companion object {
        const val DEFAULT_BATCH_SIZE = 10
    }
}

/**
 * 通过既有 `ToolActivityMessageUi.command` / `AgentEvent.ToolFinished.command` 通道传输的
 * 漫画卡片结构化展示负载，零协议破坏、零数据库迁移。
 *
 * 严格遵循 `AgentRuntimeWire` 16KB 截断上限，[enforceBudget] 数学保障任何输入编码后 UTF-8 <= 12KB。
 */
@Immutable
@Serializable
internal data class MangaActivityPayload(
    val version: Int = VERSION,
    val action: String = ACTION_SEARCH,
    val query: String = "",
    val scope: String = "",
    val category: String = "",
    val timeRange: String = "",
    val order: String = MangaSearchOrder.LATEST.wireValue,
    val page: Int = 1,
    val total: Int = 0,
    val items: List<MangaSearchItem> = emptyList(),
    val album: MangaAlbumDetail? = null,
    val download: MangaDownloadSummary? = null,
    val chapterCount: Int = 0,
    val targetChapterId: String = "",
    val targetChapterIndex: Int = 1,
    val targetPageIndex: Int = 0,
    val errorCode: String? = null,
    val errorMessage: String? = null,
    val loginRequired: Boolean = false,
    val confirmRequired: Boolean = false,
    val folders: List<MangaFolderBrief> = emptyList(),
    val selectedFolderId: String = "",
    val selectedFolderName: String = "",
    val favoriteAction: MangaFavoriteActionPayload? = null,
    val checkin: MangaCheckinPayload? = null,
    val paging: MangaPagingMeta? = null,
) {
    val effectiveChapterCount: Int
        get() = maxOf(chapterCount, album?.chapters?.size ?: 0)

    /**
     * 按 `folders & items -> chapters -> description -> tags -> download/favoriteAction 规整 -> 标量极限兜底`
     * 顺序分级裁剪，硬保障编码后的 UTF-8 字节长度不超过 [maxBytes]（默认 12KB）。
     */
    fun enforceBudget(maxBytes: Int = MAX_COMMAND_BYTES): MangaActivityPayload {
        var current = copy(
            action = action.take(32),
            scope = scope.take(24),
            category = category.take(32),
            timeRange = timeRange.take(24),
            order = order.take(24),
            targetChapterId = targetChapterId.take(32),
            errorCode = errorCode?.take(32),
            selectedFolderId = selectedFolderId.take(32),
            selectedFolderName = selectedFolderName.take(48),
            folders = folders.map { f ->
                f.copy(folderId = f.folderId.take(32), name = f.name.take(40))
            },
            favoriteAction = favoriteAction?.let { fa ->
                fa.copy(
                    albumId = fa.albumId.take(32),
                    albumTitle = fa.albumTitle.take(140),
                    action = fa.action.take(24),
                    folderId = fa.folderId.take(32),
                    folderName = fa.folderName.take(48),
                    message = fa.message.take(220),
                    accountUid = fa.accountUid.take(64),
                )
            },
            checkin = checkin?.let { ck ->
                ck.copy(message = ck.message.take(220))
            },
            paging = paging?.normalized(),
            download = download?.let { d ->
                d.copy(
                    albumId = d.albumId.take(32),
                    albumTitle = d.albumTitle.take(140),
                    format = d.format.take(12),
                    downloadScope = d.downloadScope.take(16),
                    chapterTitle = d.chapterTitle.take(64),
                    fileName = d.fileName.take(120),
                    relativePath = d.relativePath.take(180),
                    contentUri = d.contentUri.take(256),
                )
            },
        )
        if (current.encodedByteSize() <= maxBytes) return current

        // 阶段 0.5：裁剪 folders 列表（保留当前选中文件夹）
        if (current.folders.size > 12) {
            var trimmedFolders = trimFoldersPreservingSelected(
                folders = current.folders,
                selectedFolderId = current.selectedFolderId,
                maxCount = 24,
            )
            current = current.copy(folders = trimmedFolders)
            while (current.encodedByteSize() > maxBytes && trimmedFolders.size > 4) {
                val nextSize = (trimmedFolders.size * 2 / 3).coerceAtLeast(4)
                trimmedFolders = trimFoldersPreservingSelected(
                    folders = trimmedFolders,
                    selectedFolderId = current.selectedFolderId,
                    maxCount = nextSize,
                )
                current = current.copy(folders = trimmedFolders)
            }
        }
        if (current.encodedByteSize() <= maxBytes) return current

        // 阶段 1：裁剪搜索/榜单/收藏列表（从多到少，并截短单条字段）
        if (current.items.isNotEmpty()) {
            var trimmedItems = current.items.map {
                it.copy(
                    albumId = it.albumId.take(32),
                    title = it.title.take(120),
                    author = it.author.take(48),
                    category = it.category.take(32),
                    addDate = it.addDate.take(24),
                )
            }
            current = current.copy(items = trimmedItems)
            while (current.encodedByteSize() > maxBytes && trimmedItems.size > 1) {
                val nextSize = (trimmedItems.size * 3 / 4).coerceAtLeast(1)
                trimmedItems = trimmedItems.take(nextSize)
                current = current.copy(items = trimmedItems)
            }
            if (current.encodedByteSize() > maxBytes && trimmedItems.isNotEmpty()) {
                trimmedItems = trimmedItems.take(1).map {
                    it.copy(title = it.title.take(60), author = it.author.take(24))
                }
                current = current.copy(items = trimmedItems)
            }
        }
        if (current.encodedByteSize() <= maxBytes) return current

        // 阶段 2：裁剪章节列表（保留目标章节与首尾邻近章节，同时规整标量）
        val albumDetail = current.album
        if (albumDetail != null) {
            var workingAlbum = albumDetail.copy(
                albumId = albumDetail.albumId.take(32),
                title = albumDetail.title.take(160),
                authors = albumDetail.authors.take(5).map { it.take(40) },
                works = albumDetail.works.take(4).map { it.take(40) },
                actors = albumDetail.actors.take(4).map { it.take(40) },
                totalViews = albumDetail.totalViews.take(24),
                likes = albumDetail.likes.take(24),
            )
            current = current.copy(album = workingAlbum)

            if (current.encodedByteSize() > maxBytes && workingAlbum.chapters.size > 24) {
                workingAlbum = workingAlbum.copy(
                    chapters = trimChaptersPreservingTarget(
                        chapters = workingAlbum.chapters,
                        targetChapterId = current.targetChapterId,
                        maxCount = 24,
                    ),
                )
                current = current.copy(album = workingAlbum)
            }
            if (current.encodedByteSize() > maxBytes && workingAlbum.chapters.size > 8) {
                workingAlbum = workingAlbum.copy(
                    chapters = trimChaptersPreservingTarget(
                        chapters = workingAlbum.chapters,
                        targetChapterId = current.targetChapterId,
                        maxCount = 8,
                    ),
                )
                current = current.copy(album = workingAlbum)
            }
            if (current.encodedByteSize() > maxBytes && workingAlbum.chapters.size > 1) {
                workingAlbum = workingAlbum.copy(
                    chapters = trimChaptersPreservingTarget(
                        chapters = workingAlbum.chapters,
                        targetChapterId = current.targetChapterId,
                        maxCount = 1,
                    ),
                )
                current = current.copy(album = workingAlbum)
            }

            // 阶段 3：裁剪简介
            if (current.encodedByteSize() > maxBytes && workingAlbum.description.length > 200) {
                workingAlbum = workingAlbum.copy(description = workingAlbum.description.take(200) + "…")
                current = current.copy(album = workingAlbum)
            }
            if (current.encodedByteSize() > maxBytes && workingAlbum.description.isNotEmpty()) {
                workingAlbum = workingAlbum.copy(description = "")
                current = current.copy(album = workingAlbum)
            }

            // 阶段 4：裁剪标签与关联作品/角色
            if (current.encodedByteSize() > maxBytes && workingAlbum.tags.size > 8) {
                workingAlbum = workingAlbum.copy(tags = workingAlbum.tags.take(8).map { it.take(24) })
                current = current.copy(album = workingAlbum)
            }
            if (current.encodedByteSize() > maxBytes) {
                workingAlbum = workingAlbum.copy(
                    tags = emptyList(),
                    works = emptyList(),
                    actors = emptyList(),
                    authors = workingAlbum.authors.take(2).map { it.take(24) },
                    title = workingAlbum.title.take(80),
                    chapters = workingAlbum.chapters.take(1).map {
                        it.copy(chapterId = it.chapterId.take(32), title = it.title.take(32))
                    },
                )
                current = current.copy(album = workingAlbum)
            }
        }

        // 阶段 5：收紧外层字段与 album/download/folders/favoriteAction/checkin 标量
        if (current.encodedByteSize() > maxBytes) {
            current = current.copy(
                action = current.action.take(32),
                query = current.query.take(64),
                scope = current.scope.take(16),
                category = current.category.take(24),
                timeRange = current.timeRange.take(16),
                targetChapterId = current.targetChapterId.take(32),
                errorCode = current.errorCode?.take(32),
                errorMessage = current.errorMessage?.take(200),
                selectedFolderId = current.selectedFolderId.take(24),
                selectedFolderName = current.selectedFolderName.take(32),
                folders = emptyList(),
                items = emptyList(),
                favoriteAction = current.favoriteAction?.copy(
                    albumTitle = current.favoriteAction.albumTitle.take(60),
                    folderName = current.favoriteAction.folderName.take(32),
                    message = current.favoriteAction.message.take(120),
                ),
                checkin = current.checkin?.copy(
                    message = current.checkin.message.take(120),
                ),
                album = current.album?.copy(
                    albumId = current.album.albumId.take(32),
                    title = current.album.title.take(48),
                    authors = emptyList(),
                    tags = emptyList(),
                    works = emptyList(),
                    actors = emptyList(),
                    description = "",
                    totalViews = "",
                    likes = "",
                    chapters = emptyList(),
                ),
                download = current.download?.copy(
                    albumTitle = current.download.albumTitle.take(60),
                    chapterTitle = current.download.chapterTitle.take(32),
                    fileName = current.download.fileName.take(64),
                    relativePath = current.download.relativePath.take(96),
                    contentUri = current.download.contentUri.take(128),
                ),
            )
        }

        // 阶段 6：极限兜底——剥离 album/download 并截短残余字符串，数学保证绝不超限
        if (current.encodedByteSize() > maxBytes) {
            current = current.copy(
                album = null,
                download = current.download?.copy(
                    albumTitle = current.download.albumTitle.take(32),
                    chapterTitle = "",
                    fileName = current.download.fileName.take(32),
                    relativePath = current.download.relativePath.take(48),
                    contentUri = "",
                ),
                favoriteAction = current.favoriteAction?.copy(
                    albumTitle = current.favoriteAction.albumTitle.take(32),
                    folderName = current.favoriteAction.folderName.take(24),
                    message = current.favoriteAction.message.take(64),
                ),
                checkin = current.checkin?.copy(
                    message = current.checkin.message.take(64),
                ),
                folders = emptyList(),
                items = emptyList(),
                query = current.query.take(32),
                errorMessage = current.errorMessage?.take(120),
            )
        }
        if (current.encodedByteSize() > maxBytes) {
            current = current.copy(
                action = current.action.take(16),
                query = "",
                scope = "",
                category = "",
                timeRange = "",
                order = "",
                selectedFolderId = "",
                selectedFolderName = "",
                download = null,
                favoriteAction = null,
                checkin = null,
                paging = null,
                targetChapterId = current.targetChapterId.take(16),
                errorCode = current.errorCode?.take(16),
                errorMessage = current.errorMessage?.take(48),
            )
        }
        return current
    }

    fun encode(): String = json.encodeToString(enforceBudget())

    internal fun encodedByteSize(): Int =
        json.encodeToString(this).toByteArray(StandardCharsets.UTF_8).size

    companion object {
        const val VERSION = 1
        const val MAX_COMMAND_BYTES = 12 * 1024
        const val ACTION_SEARCH = "search"
        const val ACTION_BROWSE = "browse"
        const val ACTION_DETAIL = "detail"
        const val ACTION_READ = "read"
        const val ACTION_DOWNLOAD = "download"
        const val ACTION_FAVORITES = "favorites"
        const val ACTION_FAVORITE = "favorite"
        const val ACTION_FAVORITE_FOLDER = "favorite_folder"
        const val ACTION_CHECKIN = "checkin"

        private val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

        fun decode(raw: String?): MangaActivityPayload? {
            if (raw.isNullOrBlank()) return null
            val trimmed = raw.trim()
            if (!trimmed.startsWith("{")) return null
            return runCatching {
                json.decodeFromString<MangaActivityPayload>(trimmed)
            }.getOrNull()
        }

        private fun trimFoldersPreservingSelected(
            folders: List<MangaFolderBrief>,
            selectedFolderId: String,
            maxCount: Int,
        ): List<MangaFolderBrief> {
            if (folders.size <= maxCount) return folders
            val safeMax = maxCount.coerceAtLeast(1)
            val picked = LinkedHashSet<MangaFolderBrief>()
            if (selectedFolderId.isNotBlank()) {
                folders.firstOrNull { it.folderId == selectedFolderId }?.let { picked.add(it) }
            }
            for (folder in folders) {
                if (picked.size >= safeMax) break
                picked.add(folder)
            }
            return picked.map { it.copy(folderId = it.folderId.take(32), name = it.name.take(32)) }
        }

        private fun trimChaptersPreservingTarget(
            chapters: List<MangaChapterBrief>,
            targetChapterId: String,
            maxCount: Int,
        ): List<MangaChapterBrief> {
            if (chapters.size <= maxCount) return chapters
            val safeMax = maxCount.coerceAtLeast(1)
            val targetIdx = chapters.indexOfFirst { it.chapterId == targetChapterId }
                .takeIf { it >= 0 } ?: 0
            if (safeMax == 1) {
                val target = chapters[targetIdx]
                return listOf(
                    target.copy(
                        chapterId = target.chapterId.take(32),
                        title = target.title.take(40),
                    ),
                )
            }
            val picked = LinkedHashSet<MangaChapterBrief>()
            picked.add(chapters.first())
            picked.add(chapters[targetIdx])
            if (targetIdx - 1 >= 0 && picked.size < safeMax) picked.add(chapters[targetIdx - 1])
            if (targetIdx + 1 < chapters.size && picked.size < safeMax) picked.add(chapters[targetIdx + 1])
            for (chapter in chapters) {
                if (picked.size >= safeMax) break
                picked.add(chapter)
            }
            return picked
                .sortedBy { it.sort }
                .map { it.copy(chapterId = it.chapterId.take(32), title = it.title.take(48)) }
        }
    }
}
