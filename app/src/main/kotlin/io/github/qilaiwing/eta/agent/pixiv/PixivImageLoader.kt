package io.github.qilaiwing.eta.agent.pixiv

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import java.io.BufferedInputStream
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * Pixiv 缩略图与高清展示图加载器：
 * - 24MB 内存 LRU + 独立磁盘缓存 [PixivDiskCache]；
 * - 同一 `(url, maxDimensionPx)` 的并发请求通过 in-flight [Deferred] 合并，避免预取、卡片与缩略条重复下载/解码；
 * - 所有图片拉取经由 [PixivClient.downloadImageBytes]（强带 `Referer: https://app-api.pixiv.net/`，支持取消与 64MB 上限）；
 * - 磁盘缓存命中时优先按文件流采样解码（避免整块 ByteArray + Bitmap 双重驻留），网络新图仍按魔数与采样规则解码；
 * - 高清展示解码通过 `Semaphore(3)` 限制并发数并在解码/写入 LRU 前检查协程活性，杜绝多页快滑并发解码 OOM；
 * - 校验图片魔数，若磁盘缓存损坏则自动驱逐并重试一次网络。
 */
internal class PixivImageLoader(
    private val fetchImageBytes: suspend (String) -> ByteArray,
    private val diskCache: PixivDiskCache,
    memoryCacheBytes: Int = DEFAULT_MEMORY_CACHE_BYTES,
    private val decodeBytes: (ByteArray, Int) -> Bitmap? = ::decodeSampledBitmap,
) {
    constructor(
        client: PixivClient,
        diskCache: PixivDiskCache,
        memoryCacheBytes: Int = DEFAULT_MEMORY_CACHE_BYTES,
    ) : this(
        fetchImageBytes = { url -> client.downloadImageBytes(url) },
        diskCache = diskCache,
        memoryCacheBytes = memoryCacheBytes,
    )

    private val memoryCache = object : LruCache<String, Bitmap>(memoryCacheBytes) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            value.allocationByteCount.coerceAtLeast(1)
    }

    private val thumbDecodeSemaphore = Semaphore(MAX_CONCURRENT_THUMB_DECODES)
    private val displayDecodeSemaphore = Semaphore(MAX_CONCURRENT_DISPLAY_DECODES)
    private val inFlight = ConcurrentHashMap<String, Deferred<Bitmap?>>()
    private val loaderScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun getCachedThumb(url: String, maxDimPx: Int = THUMB_MAX_DIM_PX): Bitmap? =
        memoryCache.get(cacheKey(url, maxDimPx.coerceIn(128, 2048)))?.takeUnless { it.isRecycled }

    fun getCachedDisplay(url: String, maxWidthPx: Int = DEFAULT_DISPLAY_MAX_PX): Bitmap? =
        memoryCache.get(cacheKey(url, maxWidthPx))?.takeUnless { it.isRecycled }

    suspend fun loadThumb(
        url: String,
        maxDimPx: Int = THUMB_MAX_DIM_PX,
    ): Bitmap? = loadScaled(
        url = url,
        maxDimensionPx = maxDimPx.coerceIn(128, 2048),
        semaphore = thumbDecodeSemaphore,
    )

    suspend fun loadDisplay(
        url: String,
        maxWidthPx: Int = DEFAULT_DISPLAY_MAX_PX,
    ): Bitmap? = loadScaled(
        url = url,
        maxDimensionPx = maxWidthPx.coerceIn(512, 4096),
        semaphore = displayDecodeSemaphore,
    )

    /** 清理内存缓存，并取消/移除所有在途加载任务（登出、清缓存时调用）。 */
    fun clearMemory() {
        val pending = inFlight.values.toList()
        inFlight.clear()
        pending.forEach { runCatching { it.cancel() } }
        memoryCache.evictAll()
    }

    private suspend fun loadScaled(
        url: String,
        maxDimensionPx: Int,
        semaphore: Semaphore,
    ): Bitmap? {
        val cleanUrl = url.trim()
        if (cleanUrl.isEmpty()) return null
        val key = cacheKey(cleanUrl, maxDimensionPx)
        memoryCache.get(key)?.takeUnless { it.isRecycled }?.let { return it }

        while (true) {
            val existing = inFlight[key]
            if (existing != null) {
                if (existing.isActive) {
                    return existing.await()
                }
                inFlight.remove(key, existing)
            }
            val created = loaderScope.async(start = CoroutineStart.LAZY) {
                loadScaledInternal(
                    cleanUrl = cleanUrl,
                    maxDimensionPx = maxDimensionPx,
                    key = key,
                    semaphore = semaphore,
                )
            }
            created.invokeOnCompletion {
                inFlight.remove(key, created)
            }
            val previous = inFlight.putIfAbsent(key, created)
            if (previous == null) {
                created.start()
                return created.await()
            }
            created.cancel()
            if (previous.isActive) {
                return previous.await()
            }
            inFlight.remove(key, previous)
        }
    }

    private suspend fun loadScaledInternal(
        cleanUrl: String,
        maxDimensionPx: Int,
        key: String,
        semaphore: Semaphore,
    ): Bitmap? = withContext(Dispatchers.IO) {
        semaphore.withPermit {
            currentCoroutineContext().ensureActive()
            memoryCache.get(key)?.takeUnless { it.isRecycled }?.let { return@withPermit it }

            val cachedBitmap = decodeFromDiskCache(cleanUrl, maxDimensionPx)
            if (cachedBitmap != null) {
                currentCoroutineContext().ensureActive()
                memoryCache.put(key, cachedBitmap)
                return@withPermit cachedBitmap
            }

            currentCoroutineContext().ensureActive()
            val networkBytes = try {
                fetchImageBytes(cleanUrl)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                return@withPermit null
            }

            currentCoroutineContext().ensureActive()
            val decoded = decodeBytes(networkBytes, maxDimensionPx) ?: return@withPermit null
            diskCache.put(cleanUrl, networkBytes)
            currentCoroutineContext().ensureActive()
            memoryCache.put(key, decoded)
            decoded
        }
    }

    /**
     * 磁盘缓存按文件流读取：先校验 12 字节魔数，再通过 `decodeStream` 分两次打开文件完成
     * bounds 采样与实际解码，避免把整张原图字节与 Bitmap 同时留在堆上。
     */
    private fun decodeFromDiskCache(url: String, maxDimensionPx: Int): Bitmap? {
        val header = runCatching {
            diskCache.openInputStream(url)?.use { input ->
                val bytes = ByteArray(IMAGE_MAGIC_HEADER_BYTES)
                var offset = 0
                while (offset < bytes.size) {
                    val read = input.read(bytes, offset, bytes.size - offset)
                    if (read == -1) break
                    offset += read
                }
                if (offset == bytes.size) bytes else bytes.copyOf(offset)
            }
        }.getOrNull() ?: return null
        if (PixivProtocol.detectImageMime(header) == null) {
            diskCache.remove(url)
            return null
        }
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            val boundsStream = diskCache.openInputStream(url) ?: run {
                diskCache.remove(url)
                return null
            }
            BufferedInputStream(boundsStream).use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                diskCache.remove(url)
                return null
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, maxDimensionPx)
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decodeStream = diskCache.openInputStream(url) ?: run {
                diskCache.remove(url)
                return null
            }
            val decoded = BufferedInputStream(decodeStream).use { stream ->
                BitmapFactory.decodeStream(stream, null, opts)
            }
            if (decoded == null) {
                diskCache.remove(url)
            }
            decoded
        } catch (_: Throwable) {
            diskCache.remove(url)
            null
        }
    }

    private fun cacheKey(url: String, maxDim: Int): String = "$maxDim|${url.trim()}"

    companion object {
        const val DEFAULT_MEMORY_CACHE_BYTES = 24 * 1024 * 1024
        const val THUMB_MAX_DIM_PX = 1080
        const val DEFAULT_DISPLAY_MAX_PX = 2400
        const val MAX_CONCURRENT_THUMB_DECODES = 4
        const val MAX_CONCURRENT_DISPLAY_DECODES = 3
        private const val IMAGE_MAGIC_HEADER_BYTES = 12
    }
}

/** 采样率计算：确保解码后的最长边不超过 maxDimensionPx，且保持 2 的幂次。 */
internal fun computeInSampleSize(width: Int, height: Int, maxDimensionPx: Int): Int {
    if (width <= 0 || height <= 0 || maxDimensionPx <= 0) return 1
    val maxSide = maxOf(width, height)
    var sample = 1
    while (maxSide / sample > maxDimensionPx) {
        sample *= 2
    }
    return sample
}

private fun decodeSampledBitmap(bytes: ByteArray, maxDimensionPx: Int): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    val width = bounds.outWidth
    val height = bounds.outHeight
    if (width <= 0 || height <= 0) return null
    val opts = BitmapFactory.Options().apply {
        inSampleSize = computeInSampleSize(width, height, maxDimensionPx)
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
}.getOrNull()
