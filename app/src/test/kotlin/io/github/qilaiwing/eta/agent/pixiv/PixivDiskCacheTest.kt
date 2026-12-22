package io.github.qilaiwing.eta.agent.pixiv

import java.io.File
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PixivDiskCacheTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun putGetOpenInputStreamLruRemoveAndAccountingWorkCorrectly() {
        var now = 10_000L
        val root = File(tempFolder.root, "pixiv_lru")
        val cache = PixivDiskCache(
            rootDir = root,
            maxBytesProvider = { 2_500L },
            clockMs = { now.also { now += 100L } },
        )
        val block = ByteArray(1_000) { 0x2A }
        val url0 = "https://i.pximg.net/img-master/0.jpg"
        val url1 = "https://i.pximg.net/img-master/1.jpg"
        val url2 = "https://i.pximg.net/img-master/2.jpg"

        cache.put(url0, block)
        cache.put(url1, block)
        assertArrayEquals(block, cache.get(url0))
        val streamed = cache.openInputStream(url1)
        assertNotNull(streamed)
        streamed!!.use { assertArrayEquals(block, it.readBytes()) }

        // 写入第三个 1000 字节条目后，最久未访问的 url0 应被淘汰
        cache.put(url2, block)
        assertNull(cache.get(url0))
        assertArrayEquals(block, cache.get(url1))
        assertArrayEquals(block, cache.openInputStream(url2)?.use { it.readBytes() })
        assertTrue(cache.usedBytes() <= 2_500L)

        // manifest.json 与 .tmp 不计入已用空间
        File(root, "leftover.tmp").writeText("tmp")
        assertEquals(2_000L, cache.usedBytes())

        cache.remove(url1)
        assertNull(cache.get(url1))
        cache.clearAll()
        assertEquals(0L, cache.usedBytes())
    }

    @Test
    fun legacyManifestCanBeReadAndEvictedWithoutClearingExistingCache() {
        val root = File(tempFolder.root, "pixiv_legacy")
        val urlKeep = "https://i.pximg.net/img-master/keep.jpg"
        val urlEvict = "https://i.pximg.net/img-master/evict.jpg"
        val relKeep = relativePathForUrl(urlKeep)
        val relEvict = relativePathForUrl(urlEvict)
        val keepBytes = ByteArray(1_000) { 0x11 }
        val evictBytes = ByteArray(1_000) { 0x22 }
        File(root, relKeep).apply {
            parentFile?.mkdirs()
            writeBytes(keepBytes)
        }
        File(root, relEvict).apply {
            parentFile?.mkdirs()
            writeBytes(evictBytes)
        }
        val legacyManifest = """
            {"version":1,"entries":{
              "$relEvict":{"relativePath":"$relEvict","sizeBytes":1000,"lastAccessMs":100},
              "$relKeep":{"relativePath":"$relKeep","sizeBytes":1000,"lastAccessMs":200}
            }}
        """.trimIndent()
        File(root, "manifest.json").writeText(legacyManifest, StandardCharsets.UTF_8)

        val cache = PixivDiskCache(
            rootDir = root,
            maxBytesProvider = { 1_500L },
            clockMs = { 5_000L },
        )
        cache.evictToLimit()

        assertFalse("旧缓存中 LRU 最旧条目应被驱逐", File(root, relEvict).isFile)
        assertTrue("旧缓存中较新的条目不应被清空", File(root, relKeep).isFile)
        assertArrayEquals(keepBytes, cache.get(urlKeep))
        assertNull(cache.get(urlEvict))
        assertEquals(1_000L, cache.usedBytes())
    }

    private fun relativePathForUrl(url: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(url.trim().toByteArray(StandardCharsets.UTF_8))
        val hex = buildString(digest.size * 2) {
            for (b in digest) {
                append(String.format("%02x", b.toInt() and 0xFF))
            }
        }
        return "images/${hex.substring(0, 2)}/$hex.img"
    }
}
