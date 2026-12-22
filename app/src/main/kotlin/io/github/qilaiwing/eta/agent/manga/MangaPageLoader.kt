package io.github.qilaiwing.eta.agent.manga

import android.graphics.Bitmap
import android.util.LruCache
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * 原生漫画页加载与预取引擎：
 * - 独立阅读器内存 [LruCache]（`min(64MB, maxMemory / 6)`），绝不复用聊天图片 LRU；
 * - 三级命中：内存 LRU -> 磁盘缓存 -> 网络拉取 + 反混淆重组；
 * - **先解码验证成功，再落盘**：防止坏图/损坏字节永久污染磁盘缓存；若旧缓存解码失败，自动清除并回退重拉一次；
 * - **共享请求独立作用域**：`inFlight` 挂载在独立的 [loaderScope] 上，取消预取协程或单个调用者时，绝不打死正在等待同一页的可见页请求；
 * - 预取通过 `Semaphore(3)` 限流，切章时调用 [cancelPrefetch] 立即取消旧预取调度。
 */
internal class MangaPageLoader(
    private val fetchPageBytes: suspend (chapterId: String, imageName: String) -> ByteArray,
    private val diskCache: MangaDiskCache,
    private val decoder: (bytes: ByteArray, scrambleNum: Int, maxOutputWidthPx: Int) -> Bitmap =
        JmScramble::decodeAndRecombine,
) {
    constructor(
        client: JmClient,
        diskCache: MangaDiskCache,
    ) : this(
        fetchPageBytes = { chapterId, imageName ->
            client.fetchPageImageBytes(chapterId, imageName)
        },
        diskCache = diskCache,
    )

    private val maxCacheBytes: Int = run {
        val runtimeLimit = (Runtime.getRuntime().maxMemory() / 6L)
            .coerceAtMost(Int.MAX_VALUE.toLong())
            .toInt()
        minOf(MAX_MEMORY_CACHE_BYTES, runtimeLimit).coerceAtLeast(MIN_MEMORY_CACHE_BYTES)
    }

    private val memoryCache = object : LruCache<String, Bitmap>(maxCacheBytes) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            value.allocationByteCount.coerceAtLeast(1)
    }

    private val inFlight = ConcurrentHashMap<String, Deferred<Bitmap>>()
    private val prefetchSemaphore = Semaphore(PREFETCH_CONCURRENCY)

    /** 独立加载作用域：隔离单个调用者/预取取消，防止共享 Deferred 被连带取消导致可见页卡死。 */
    private val loaderScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefetchScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var activePrefetchJob: Job? = null

    fun getCachedBitmap(chapterId: String, pageIndex: Int, versionTag: String): Bitmap? {
        val key = cacheKey(chapterId, pageIndex, versionTag)
        val bmp = memoryCache.get(key)
        return if (bmp != null && !bmp.isRecycled) bmp else null
    }

    suspend fun loadPage(
        chapter: MangaChapterDetail,
        pageIndex: Int,
        maxOutputWidthPx: Int = DEFAULT_MAX_WIDTH_PX,
        forceReload: Boolean = false,
    ): Bitmap {
        val imageName = chapter.images.getOrNull(pageIndex)
            ?: throw MangaException(MangaErrorCode.NOT_FOUND, "页码越界：$pageIndex")
        val versionTag = versionTagFor(chapter)
        val key = cacheKey(chapter.chapterId, pageIndex, versionTag)

        if (!forceReload) {
            getCachedBitmap(chapter.chapterId, pageIndex, versionTag)?.let { return it }
            val existing = inFlight[key]
            if (existing != null && existing.isActive) {
                return existing.await()
            }
        } else {
            memoryCache.remove(key)
        }

        val created = loaderScope.async(start = CoroutineStart.LAZY) {
            loadPageInternal(
                chapter = chapter,
                pageIndex = pageIndex,
                imageName = imageName,
                versionTag = versionTag,
                key = key,
                maxOutputWidthPx = maxOutputWidthPx,
                forceReload = forceReload,
            )
        }
        created.invokeOnCompletion {
            inFlight.remove(key, created)
        }

        val deferred = if (forceReload) {
            inFlight[key] = created
            created
        } else {
            val existing = inFlight.putIfAbsent(key, created)
            when {
                existing == null || existing === created -> created
                existing.isActive -> {
                    created.cancel()
                    existing
                }
                else -> {
                    inFlight.replace(key, existing, created)
                    created
                }
            }
        }
        deferred.start()
        return deferred.await()
    }

    fun prefetchAround(
        chapter: MangaChapterDetail,
        centerIndex: Int,
        radius: Int = PREFETCH_RADIUS,
        maxOutputWidthPx: Int = DEFAULT_MAX_WIDTH_PX,
    ) {
        val total = chapter.images.size
        if (total == 0) return
        val targets = buildList {
            for (offset in 1..radius) {
                val next = centerIndex + offset
                if (next in 0 until total) add(next)
            }
            for (offset in 1..minOf(radius, 2)) {
                val prev = centerIndex - offset
                if (prev in 0 until total) add(prev)
            }
        }
        if (targets.isEmpty()) return

        activePrefetchJob?.cancel()
        val versionTag = versionTagFor(chapter)
        activePrefetchJob = prefetchScope.launch {
            for (idx in targets) {
                if (getCachedBitmap(chapter.chapterId, idx, versionTag) != null) continue
                launch {
                    prefetchSemaphore.withPermit {
                        runCatching {
                            loadPage(
                                chapter = chapter,
                                pageIndex = idx,
                                maxOutputWidthPx = maxOutputWidthPx,
                                forceReload = false,
                            )
                        }
                    }
                }
            }
        }
    }

    fun cancelPrefetch() {
        activePrefetchJob?.cancel()
        activePrefetchJob = null
    }

    fun clearMemoryCache() {
        cancelPrefetch()
        inFlight.values.forEach { it.cancel() }
        inFlight.clear()
        memoryCache.evictAll()
    }

    private suspend fun loadPageInternal(
        chapter: MangaChapterDetail,
        pageIndex: Int,
        imageName: String,
        versionTag: String,
        key: String,
        maxOutputWidthPx: Int,
        forceReload: Boolean,
    ): Bitmap {
        val aid = chapter.chapterId.toIntOrNull() ?: 0
        val scrambleNum = JmScramble.getNum(
            scrambleId = chapter.scrambleId,
            aid = aid,
            filename = imageName,
        )

        // 1. 优先尝试磁盘缓存；若旧缓存损坏导致解码失败，立刻删除坏条目并回退网络重拉一次
        if (!forceReload) {
            val cachedBytes = diskCache.getPage(chapter.chapterId, pageIndex, imageName, versionTag)
            if (cachedBytes != null) {
                val decodedFromCache = try {
                    decoder(cachedBytes, scrambleNum, maxOutputWidthPx)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    diskCache.removePage(chapter.chapterId, pageIndex, imageName)
                    null
                }
                if (decodedFromCache != null) {
                    memoryCache.put(key, decodedFromCache)
                    return decodedFromCache
                }
            }
        }

        // 2. 网络拉取 -> 先验证解码成功 -> 再写入磁盘缓存，避免坏图污染磁盘
        val fetched = fetchPageBytes(chapter.chapterId, imageName)
        val bitmap = decoder(fetched, scrambleNum, maxOutputWidthPx)
        diskCache.putPage(chapter.chapterId, pageIndex, imageName, versionTag, fetched)
        memoryCache.put(key, bitmap)
        return bitmap
    }

    private fun versionTagFor(chapter: MangaChapterDetail): String =
        "s${chapter.scrambleId}_t${chapter.addTime}"

    private fun cacheKey(chapterId: String, pageIndex: Int, versionTag: String): String =
        "$chapterId#$versionTag#$pageIndex"

    companion object {
        private const val MAX_MEMORY_CACHE_BYTES = 64 * 1024 * 1024
        private const val MIN_MEMORY_CACHE_BYTES = 8 * 1024 * 1024
        private const val PREFETCH_CONCURRENCY = 3
        private const val PREFETCH_RADIUS = 3
        const val DEFAULT_MAX_WIDTH_PX = 1440
    }
}
