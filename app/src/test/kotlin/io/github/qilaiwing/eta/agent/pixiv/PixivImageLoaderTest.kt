package io.github.qilaiwing.eta.agent.pixiv

import android.app.Application
import android.graphics.Bitmap
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class PixivImageLoaderTest {

    private val validPngHeader = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
        0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52,
    )

    @Test
    fun computeInSampleSizeUsesPowerOfTwoAndCapsLongestSide() {
        assertEquals(1, computeInSampleSize(500, 300, 1000))
        assertEquals(1, computeInSampleSize(1000, 1000, 1000))
        assertEquals(2, computeInSampleSize(1001, 1000, 1000))
        assertEquals(4, computeInSampleSize(4000, 3000, 1000))
        assertEquals(2, computeInSampleSize(4000, 4000, 2400))
        assertEquals(1, computeInSampleSize(0, 300, 1000))
        assertEquals(1, computeInSampleSize(300, -1, 1000))
        assertEquals(1, computeInSampleSize(300, 300, 0))
    }

    @Test
    fun concurrentLoadsForSameUrlAndMaxDimensionShareSingleFetchAndCleanupAfterCompletion() = runBlocking {
        val tempDir = Files.createTempDirectory("pixiv-image-loader-test").toFile()
        try {
            val diskCache = PixivDiskCache(rootDir = tempDir, maxBytesProvider = { 8L * 1024 * 1024 })
            val fetchStarted = CompletableDeferred<Unit>()
            val releaseFetch = CompletableDeferred<Unit>()
            val fetchCalls = AtomicInteger(0)
            val decoded = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
            val loader = PixivImageLoader(
                fetchImageBytes = {
                    fetchCalls.incrementAndGet()
                    fetchStarted.complete(Unit)
                    releaseFetch.await()
                    validPngHeader
                },
                diskCache = diskCache,
                decodeBytes = { _, _ -> decoded },
            )

            val jobs = (1..4).map {
                async(Dispatchers.Default) {
                    loader.loadThumb("https://i.pximg.net/test/a.jpg")
                }
            }
            withTimeout(3_000L) { fetchStarted.await() }
            delay(100)
            releaseFetch.complete(Unit)
            val results = withTimeout(3_000L) { jobs.awaitAll() }
            assertEquals("相同 (url,maxDim) 并发请求必须合并为一次拉取", 1, fetchCalls.get())
            assertTrue(results.all { it != null && !it.isRecycled })

            // 清内存并移除已缓存文件后再次加载，必须重新拉取，证明完成后的 in-flight 条目已清理
            loader.clearMemory()
            diskCache.clearAll()
            val again = withTimeout(3_000L) {
                loader.loadThumb("https://i.pximg.net/test/a.jpg")
            }
            assertNotNull(again)
            assertEquals(2, fetchCalls.get())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun failedFetchReturnsNullAndRemovesInFlightEntryForRetry() = runBlocking {
        val tempDir = Files.createTempDirectory("pixiv-image-loader-failure-test").toFile()
        try {
            val diskCache = PixivDiskCache(rootDir = tempDir, maxBytesProvider = { 8L * 1024 * 1024 })
            val fetchCalls = AtomicInteger(0)
            val loader = PixivImageLoader(
                fetchImageBytes = {
                    fetchCalls.incrementAndGet()
                    throw PixivException(PixivErrorCode.NETWORK, "simulated network failure")
                },
                diskCache = diskCache,
                decodeBytes = { _, _ -> Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888) },
            )
            assertNull(loader.loadThumb("https://i.pximg.net/test/b.jpg"))
            assertNull(loader.loadThumb("https://i.pximg.net/test/b.jpg"))
            assertEquals("失败后 in-flight 条目应清理，允许后续重试", 2, fetchCalls.get())
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
