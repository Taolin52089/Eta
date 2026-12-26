package io.github.qilaiwing.eta.agent.pixiv

import android.content.Context
import android.graphics.Bitmap
import io.github.qilaiwing.eta.ui.components.chat.DimensionCardStateStore
import java.io.BufferedInputStream
import java.io.InputStream
import java.util.Collections
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

/**
 * Pixiv 数据访问与业务操作抽象接口，便于单测注入 Mock 实现。
 */
internal interface PixivDataSource {
    val accountFlow: StateFlow<PixivAccount?>
    val confirmActionStore: PixivConfirmActionStore
    val batchPager: PixivBatchPager? get() = null

    fun currentAccount(): PixivAccount?
    fun getCachedIllust(illustId: String): PixivIllust?
    fun cacheIllusts(illusts: Collection<PixivIllust>)

    suspend fun searchIllust(
        word: String,
        target: PixivSearchTarget = PixivSearchTarget.PARTIAL_TAG,
        sort: PixivSearchSort = PixivSearchSort.POPULAR_DESC,
        duration: String? = null,
        minBookmarks: Int? = null,
        hideAi: Boolean = true,
        page: Int = 1,
    ): PixivIllustListResult

    suspend fun fetchRanking(
        mode: PixivRankingMode = PixivRankingMode.DAY,
        date: String? = null,
        page: Int = 1,
    ): PixivIllustListResult

    suspend fun fetchIllustDetail(illustId: String): PixivIllust

    suspend fun searchUsers(word: String): List<PixivUserDetail> = emptyList()

    suspend fun fetchArtist(
        userId: String,
        page: Int = 1,
    ): PixivArtistResult

    suspend fun fetchRelated(
        illustId: String,
        page: Int = 1,
    ): PixivIllustListResult

    suspend fun fetchBookmarks(
        restrict: PixivBookmarkRestrict = PixivBookmarkRestrict.PRIVATE,
        tag: String? = null,
        maxBookmarkId: String? = null,
        page: Int = 1,
    ): PixivIllustListResult

    suspend fun addBookmark(
        illustId: String,
        restrict: PixivBookmarkRestrict = PixivBookmarkRestrict.PRIVATE,
        tags: List<String> = emptyList(),
    )

    suspend fun deleteBookmark(illustId: String)

    suspend fun followUser(
        userId: String,
        restrict: PixivBookmarkRestrict = PixivBookmarkRestrict.PUBLIC,
    )

    suspend fun unfollowUser(userId: String)

    suspend fun downloadIllust(
        illust: PixivIllust,
        pageIndices: List<Int>? = null,
        quality: PixivImageQuality? = null,
        checkCancelled: () -> Unit = {},
        onProgress: (PixivDownloadProgress) -> Unit = {},
    ): PixivDownloadResult

    suspend fun testConnection(): PixivConnectivityResult
}

/**
 * Pixiv 模块核心仓库：
 * - 统一管理 OAuth2 登录/登出、API 客户端、客户端 R-18 过滤、图片加载器与磁盘缓存；
 * - 内存保留最近访问的 128 条 [PixivIllust] 元数据，供 [PixivViewerActivity] 秒开与收藏状态同步。
 */
internal class PixivRepository(
    context: Context,
    val accountStore: PixivAccountStore = PixivAccountStore.default(context),
    val authApi: PixivAuthApi = PixivAuthApi(),
    val authManager: PixivAuthManager = PixivAuthManager(accountStore = accountStore, authApi = authApi),
    val client: PixivClient = PixivClient(authManager = authManager),
    val diskCache: PixivDiskCache = PixivDiskCache(context),
    val imageLoader: PixivImageLoader = PixivImageLoader(client = client, diskCache = diskCache),
    override val confirmActionStore: PixivConfirmActionStore = PixivConfirmActionStore(),
) : PixivDataSource {

    private val appContext: Context = context.applicationContext

    override val batchPager: PixivBatchPager = PixivBatchPager(
        dataSource = this,
        hideR18Provider = { PixivConfigStore.snapshot(appContext).hideR18 },
    )

    private val illustMemoryCache: MutableMap<String, PixivIllust> = Collections.synchronizedMap(
        object : LinkedHashMap<String, PixivIllust>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, PixivIllust>?): Boolean =
                size > MAX_CACHED_ILLUSTS
        },
    )

    override val accountFlow: StateFlow<PixivAccount?>
        get() = accountStore.accountFlow

    override fun currentAccount(): PixivAccount? = accountStore.currentAccount()

    override fun getCachedIllust(illustId: String): PixivIllust? {
        val clean = illustId.trim()
        if (clean.isEmpty()) return null
        return illustMemoryCache[clean]
    }

    override fun cacheIllusts(illusts: Collection<PixivIllust>) {
        illusts.forEach { item ->
            if (item.id.isNotBlank()) {
                illustMemoryCache[item.id] = item
            }
        }
    }

    suspend fun loginWithAuthCode(code: String, codeVerifier: String): PixivAccount {
        val prevUserId = currentAccount()?.userId
        return authManager.loginWithAuthCode(code = code, codeVerifier = codeVerifier).also { next ->
            if (prevUserId != null && prevUserId != next.userId) {
                DimensionCardStateStore.clearPixivSession()
            }
        }
    }

    suspend fun loginWithRefreshToken(refreshToken: String): PixivAccount {
        val prevUserId = currentAccount()?.userId
        return authManager.loginWithRefreshToken(refreshToken = refreshToken).also { next ->
            if (prevUserId != null && prevUserId != next.userId) {
                DimensionCardStateStore.clearPixivSession()
            }
        }
    }

    suspend fun logout() {
        DimensionCardStateStore.clearPixivSession()
        try {
            authManager.logout()
        } finally {
            confirmActionStore.clear()
            illustMemoryCache.clear()
            batchPager.clear()
            clearImageCaches()
        }
    }

    override suspend fun searchIllust(
        word: String,
        target: PixivSearchTarget,
        sort: PixivSearchSort,
        duration: String?,
        minBookmarks: Int?,
        hideAi: Boolean,
        page: Int,
    ): PixivIllustListResult {
        val raw = client.searchIllust(
            word = word,
            target = target,
            sort = sort,
            duration = duration,
            minBookmarks = minBookmarks,
            hideAi = hideAi,
            page = page,
        )
        return applyR18Filter(raw).also { cacheIllusts(it.items) }
    }

    override suspend fun fetchRanking(
        mode: PixivRankingMode,
        date: String?,
        page: Int,
    ): PixivIllustListResult {
        val cfg = PixivConfigStore.snapshot(appContext)
        if (cfg.hideR18 && mode.isR18) {
            throw PixivException(
                PixivErrorCode.INVALID_ARGUMENT,
                "当前已开启「隐藏 R-18 作品」，无法查看 R-18 榜单；如需查看请前往「设置 → Magic Room → Pixiv 画廊」调整。",
            )
        }
        val raw = client.fetchRanking(mode = mode, date = date, page = page)
        return applyR18Filter(raw).also { cacheIllusts(it.items) }
    }

    override suspend fun fetchIllustDetail(illustId: String): PixivIllust {
        val item = client.fetchIllustDetail(illustId)
        val cfg = PixivConfigStore.snapshot(appContext)
        if (cfg.hideR18 && item.isR18) {
            throw PixivException(
                PixivErrorCode.INVALID_ARGUMENT,
                "该作品为 R-18 分级，当前已开启「隐藏 R-18 作品」。如需查看请前往「设置 → Magic Room → Pixiv 画廊」关闭隐藏开关。",
            )
        }
        illustMemoryCache[item.id] = item
        return item
    }

    override suspend fun searchUsers(word: String): List<PixivUserDetail> =
        client.searchUsers(word)

    override suspend fun fetchArtist(
        userId: String,
        page: Int,
    ): PixivArtistResult {
        val raw = client.fetchArtist(userId = userId, page = page)
        val hideR18 = PixivConfigStore.snapshot(appContext).hideR18
        val filtered = filterIllustsForR18(raw.illusts, hideR18)
        cacheIllusts(filtered.first)
        return raw.copy(
            illusts = filtered.first,
            hiddenR18Count = filtered.second,
        )
    }

    override suspend fun fetchRelated(
        illustId: String,
        page: Int,
    ): PixivIllustListResult {
        val raw = client.fetchRelated(illustId = illustId, page = page)
        return applyR18Filter(raw).also { cacheIllusts(it.items) }
    }

    override suspend fun fetchBookmarks(
        restrict: PixivBookmarkRestrict,
        tag: String?,
        maxBookmarkId: String?,
        page: Int,
    ): PixivIllustListResult {
        val raw = client.fetchBookmarks(
            restrict = restrict,
            tag = tag,
            maxBookmarkId = maxBookmarkId,
            page = page,
        )
        return applyR18Filter(raw).also { cacheIllusts(it.items) }
    }

    override suspend fun addBookmark(
        illustId: String,
        restrict: PixivBookmarkRestrict,
        tags: List<String>,
    ) {
        client.addBookmark(illustId = illustId, restrict = restrict, tags = tags)
        updateCachedBookmarkState(illustId, bookmarked = true)
    }

    override suspend fun deleteBookmark(illustId: String) {
        client.deleteBookmark(illustId = illustId)
        updateCachedBookmarkState(illustId, bookmarked = false)
    }

    override suspend fun followUser(
        userId: String,
        restrict: PixivBookmarkRestrict,
    ) {
        client.followUser(userId = userId, restrict = restrict)
    }

    override suspend fun unfollowUser(userId: String) {
        client.unfollowUser(userId = userId)
    }

    override suspend fun downloadIllust(
        illust: PixivIllust,
        pageIndices: List<Int>?,
        quality: PixivImageQuality?,
        checkCancelled: () -> Unit,
        onProgress: (PixivDownloadProgress) -> Unit,
    ): PixivDownloadResult {
        val resolvedQuality = quality ?: PixivConfigStore.snapshot(appContext).imageQuality
        return PixivDownloader.downloadIllust(
            context = appContext,
            repository = this,
            illust = illust,
            pageIndices = pageIndices,
            quality = resolvedQuality,
            checkCancelled = checkCancelled,
            onProgress = onProgress,
        )
    }

    override suspend fun testConnection(): PixivConnectivityResult = client.testConnection()

    /**
     * 供下载器流式读取图片原数据：优先以文件流命中磁盘缓存（校验魔数），未命中时直接从图床流式下载，
     * 避免大尺寸原图整块驻留堆内存，且**不回写**浏览磁盘缓存以避免把缩略图缓存刷爆。
     */
    suspend fun <T> withImageStreamForDownload(
        url: String,
        consumer: suspend (InputStream) -> T,
    ): T = withContext(Dispatchers.IO) {
        val cleanUrl = url.trim()
        val cachedStream = diskCache.openInputStream(cleanUrl)
        if (cachedStream != null) {
            val buffered = BufferedInputStream(cachedStream)
            var validCached = false
            try {
                buffered.mark(16)
                val header = ByteArray(12)
                var offset = 0
                while (offset < header.size) {
                    val n = buffered.read(header, offset, header.size - offset)
                    if (n == -1) break
                    offset += n
                }
                val slice = if (offset == header.size) header else header.copyOf(offset)
                if (PixivProtocol.detectImageMime(slice) != null) {
                    buffered.reset()
                    validCached = true
                }
            } catch (_: Throwable) {
                validCached = false
            }
            if (validCached) {
                return@withContext buffered.use { consumer(it) }
            }
            runCatching { buffered.close() }
            diskCache.remove(cleanUrl)
        }
        client.withImageStream(cleanUrl, consumer)
    }

    suspend fun loadThumb(
        url: String,
        maxDimPx: Int = PixivImageLoader.THUMB_MAX_DIM_PX,
    ): Bitmap? = imageLoader.loadThumb(url = url, maxDimPx = maxDimPx)

    suspend fun loadDisplay(url: String, maxWidthPx: Int = PixivImageLoader.DEFAULT_DISPLAY_MAX_PX): Bitmap? =
        imageLoader.loadDisplay(url = url, maxWidthPx = maxWidthPx)

    fun clearImageCaches() {
        imageLoader.clearMemory()
        diskCache.clearAll()
    }

    fun cacheUsageBytes(): Long = diskCache.usedBytes()

    private fun applyR18Filter(result: PixivIllustListResult): PixivIllustListResult {
        val hideR18 = PixivConfigStore.snapshot(appContext).hideR18
        val (kept, hidden) = filterIllustsForR18(result.items, hideR18)
        return result.copy(
            items = kept,
            total = kept.size,
            hiddenR18Count = hidden,
        )
    }

    private fun updateCachedBookmarkState(illustId: String, bookmarked: Boolean) {
        val clean = illustId.trim()
        val existing = illustMemoryCache[clean] ?: return
        illustMemoryCache[clean] = existing.copy(isBookmarked = bookmarked)
    }

    companion object {
        private const val MAX_CACHED_ILLUSTS = 128

        fun filterIllustsForR18(
            items: List<PixivIllust>,
            hideR18: Boolean,
        ): Pair<List<PixivIllust>, Int> {
            if (!hideR18) return items to 0
            val kept = ArrayList<PixivIllust>(items.size)
            var hidden = 0
            for (item in items) {
                if (item.isR18) {
                    hidden += 1
                } else {
                    kept.add(item)
                }
            }
            return kept to hidden
        }
    }
}

/**
 * 应用级懒加载 Pixiv 运行时单例。
 * 模块未启用时不触发构造，零启动开销。
 */
internal object PixivRuntime {
    private val lock = Any()

    @Volatile
    private var instance: PixivRepository? = null

    fun get(context: Context): PixivRepository {
        instance?.let { return it }
        return synchronized(lock) {
            instance?.let { return it }
            PixivRepository(context.applicationContext).also { instance = it }
        }
    }

    internal fun resetForTesting() {
        synchronized(lock) {
            instance = null
        }
    }
}
