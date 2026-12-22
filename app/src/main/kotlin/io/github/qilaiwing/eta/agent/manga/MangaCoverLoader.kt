package io.github.qilaiwing.eta.agent.manga

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async

/**
 * 漫画封面加载器：独立 16MB 内存 LRU + 磁盘缓存 + 独立作用域请求去重。
 *
 * - 先解码成功再写磁盘缓存，防止损坏字节污染封面缓存；
 * - 旧磁盘缓存解码失败自动删除并回退重拉一次；
 * - `inFlight` 挂在独立 [loaderScope]，单个卡片取消不打死其他卡片共享等待的加载任务。
 */
internal class MangaCoverLoader(
    private val fetchCoverBytes: suspend (albumId: String) -> ByteArray,
    private val diskCache: MangaDiskCache,
    private val decoder: (ByteArray) -> Bitmap? = ::defaultDecodeCoverBitmap,
) {
    constructor(
        client: JmClient,
        diskCache: MangaDiskCache,
    ) : this(
        fetchCoverBytes = { albumId -> client.fetchCoverImageBytes(albumId) },
        diskCache = diskCache,
    )

    private val memoryCache = object : LruCache<String, Bitmap>(MAX_COVER_MEMORY_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            value.allocationByteCount.coerceAtLeast(1)
    }

    private val inFlight = ConcurrentHashMap<String, Deferred<Bitmap?>>()
    private val loaderScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun getCached(albumId: String): Bitmap? {
        val bmp = memoryCache.get(albumId)
        return if (bmp != null && !bmp.isRecycled) bmp else null
    }

    suspend fun loadCover(albumId: String): Bitmap? {
        val cleanId = albumId.trim()
        if (cleanId.isEmpty()) return null
        getCached(cleanId)?.let { return it }

        inFlight[cleanId]?.takeIf { it.isActive }?.let { return it.await() }

        val created = loaderScope.async(start = CoroutineStart.LAZY) {
            loadCoverInternal(cleanId)
        }
        created.invokeOnCompletion {
            inFlight.remove(cleanId, created)
        }
        val existing = inFlight.putIfAbsent(cleanId, created)
        val deferred = when {
            existing == null || existing === created -> created
            existing.isActive -> {
                created.cancel()
                existing
            }
            else -> {
                inFlight.replace(cleanId, existing, created)
                created
            }
        }
        deferred.start()
        return deferred.await()
    }

    fun clearMemoryCache() {
        inFlight.values.forEach { it.cancel() }
        inFlight.clear()
        memoryCache.evictAll()
    }

    private suspend fun loadCoverInternal(cleanId: String): Bitmap? {
        // 1. 尝试磁盘缓存；若损坏则清理并回退重拉一次
        val cachedBytes = diskCache.getCover(cleanId)
        if (cachedBytes != null) {
            val cachedBmp = runCatching { decoder(cachedBytes) }.getOrNull()
            if (cachedBmp != null) {
                memoryCache.put(cleanId, cachedBmp)
                return cachedBmp
            }
            diskCache.removeCover(cleanId)
        }

        // 2. 网络拉取 -> 先解码成功 -> 再写盘
        return try {
            val fetched = fetchCoverBytes(cleanId)
            val decoded = decoder(fetched) ?: return null
            diskCache.putCover(cleanId, fetched)
            memoryCache.put(cleanId, decoded)
            decoded
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            null
        }
    }

    companion object {
        private const val MAX_COVER_MEMORY_BYTES = 16 * 1024 * 1024
        private const val MAX_COVER_DIM_PX = 960

        internal fun defaultDecodeCoverBitmap(bytes: ByteArray): Bitmap? {
            if (JmScramble.detectImageMime(bytes) == null) return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val w = bounds.outWidth
            val h = bounds.outHeight
            if (w <= 0 || h <= 0) return null
            var sample = 1
            while (w / sample > MAX_COVER_DIM_PX || h / sample > MAX_COVER_DIM_PX) {
                sample *= 2
            }
            return try {
                BitmapFactory.decodeByteArray(
                    bytes,
                    0,
                    bytes.size,
                    BitmapFactory.Options().apply {
                        inSampleSize = sample
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                    },
                )
            } catch (_: OutOfMemoryError) {
                null
            }
        }
    }
}
