package io.github.qilaiwing.eta.agent.manga

import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MangaDiskCacheTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun coverAndChapterVersionInvalidationWorkCorrectly() {
        var now = 1_000L
        val root = File(tempFolder.root, "manga")
        val cache = MangaDiskCache(
            rootDir = root,
            maxBytesProvider = { 10 * 1024 * 1024L },
            clockMs = { now.also { now += 10L } },
        )

        val coverBytes = byteArrayOf(1, 2, 3, 4, 5)
        cache.putCover("1494553", coverBytes)
        assertArrayEquals(coverBytes, cache.getCover("1494553"))

        val page0 = ByteArray(256) { 0x11 }
        cache.putPage("1494553", 0, "00001.webp", "s220980_t100", page0)
        assertArrayEquals(page0, cache.getPage("1494553", 0, "00001.webp", "s220980_t100"))

        // 章节版本标记变更后，旧页文件应自动失效并被清理
        assertNull(cache.getPage("1494553", 0, "00001.webp", "s220980_t200"))
        assertEquals(coverBytes.size.toLong(), cache.usedBytes())
    }

    @Test
    fun lruEvictsOldestEntriesWhenExceedingLimit() {
        var now = 10_000L
        val root = File(tempFolder.root, "manga_lru")
        // 上限 2500 字节
        val cache = MangaDiskCache(
            rootDir = root,
            maxBytesProvider = { 2_500L },
            clockMs = { now.also { now += 100L } },
        )

        val block = ByteArray(1_000) { 0x2A }
        cache.putPage("100", 0, "00001.webp", "v1", block) // t=10000
        cache.putPage("100", 1, "00002.webp", "v1", block) // t=10100
        // 访问第 0 页刷新其 LRU 时间戳
        assertNotNull(cache.getPage("100", 0, "00001.webp", "v1")) // t=10200
        // 再写入 1000 字节，总计 3000 > 2500，应淘汰最久未用的第 1 页
        cache.putPage("100", 2, "00003.webp", "v1", block) // t=10300

        assertNotNull(cache.getPage("100", 0, "00001.webp", "v1"))
        assertNull(cache.getPage("100", 1, "00002.webp", "v1"))
        assertNotNull(cache.getPage("100", 2, "00003.webp", "v1"))
        assertTrue(cache.usedBytes() <= 2_500L)

        cache.clearAll()
        assertEquals(0L, cache.usedBytes())
    }

    @Test
    fun sanitizeSegmentRejectsTraversalAndRestrictsToSafeCharacters() {
        val cache = MangaDiskCache(
            rootDir = File(tempFolder.root, "manga_safe_segments"),
            maxBytesProvider = { 10 * 1024 * 1024L },
        )
        assertEquals("", cache.sanitizeSegment(""))
        assertEquals("", cache.sanitizeSegment("   "))
        assertEquals("", cache.sanitizeSegment("."))
        assertEquals("", cache.sanitizeSegment(".."))
        assertEquals("a_b", cache.sanitizeSegment("a/b"))
        assertEquals("a_b", cache.sanitizeSegment("a\\b"))
        val traversal = cache.sanitizeSegment("../evil")
        assertEquals("___evil", traversal)
        assertTrue(traversal.all { it.isLetterOrDigit() || it == '_' || it == '-' })
    }

    @Test
    fun malformedIdsCannotEscapeCacheRootOrDeleteParentDirectories() {
        val parent = File(tempFolder.root, "manga_path_safety_parent")
        parent.mkdirs()
        val sentinel = File(parent, "keep.txt").apply { writeText("keep") }
        val root = File(parent, "manga")
        val cache = MangaDiskCache(
            rootDir = root,
            maxBytesProvider = { 1024L },
        )

        cache.putCover("..", byteArrayOf(1, 2, 3))
        cache.putPage("..", 0, "00001.jpg", "v1", byteArrayOf(1, 2, 3))
        cache.putPage("../escape", 0, "00001.jpg", "v1", byteArrayOf(1, 2, 3))
        cache.ensureChapterVersion("..", "v1")
        cache.ensureChapterVersion("../escape", "v1")

        assertTrue(sentinel.isFile)
        assertEquals("keep", sentinel.readText())
        assertNull(cache.getCover(".."))
        assertNull(cache.getPage("..", 0, "00001.jpg", "v1"))

        // 构造恶意 manifest 路径，驱逐时也不能删除根目录外的文件
        val outside = File(parent, "outside.txt").apply { writeText("keep-outside") }
        val manifest = File(root, "manifest.json").apply {
            parentFile?.mkdirs()
            writeText(
                """{"version":1,"entries":{"../outside.txt":{"relativePath":"../outside.txt","sizeBytes":99999,"lastAccessMs":1}}}""",
            )
        }
        assertTrue(manifest.isFile)
        val freshCache = MangaDiskCache(
            rootDir = root,
            maxBytesProvider = { 1024L },
        )
        freshCache.evictToLimit()
        assertTrue(outside.isFile)
        assertEquals("keep-outside", outside.readText())
    }

    @Test
    fun legacyManifestCanBeReadAndEvictedWithoutClearingExistingCache() {
        val root = File(tempFolder.root, "manga_legacy")
        val oldBytes = ByteArray(1_000) { 0x11 }
        val keepBytes = ByteArray(1_000) { 0x22 }
        File(root, "covers/111.img").apply {
            parentFile?.mkdirs()
            writeBytes(oldBytes)
        }
        File(root, "covers/333.img").apply {
            parentFile?.mkdirs()
            writeBytes(keepBytes)
        }
        val legacyManifest = """
            {"version":1,"entries":{
              "covers/111.img":{"relativePath":"covers/111.img","sizeBytes":1000,"lastAccessMs":100},
              "covers/333.img":{"relativePath":"covers/333.img","sizeBytes":1000,"lastAccessMs":200}
            }}
        """.trimIndent()
        File(root, "manifest.json").writeText(legacyManifest)

        val cache = MangaDiskCache(
            rootDir = root,
            maxBytesProvider = { 1_500L },
        )
        cache.evictToLimit()

        assertFalse(File(root, "covers/111.img").isFile)
        assertTrue(File(root, "covers/333.img").isFile)
        assertNull(cache.getCover("111"))
        assertArrayEquals(keepBytes, cache.getCover("333"))
        assertEquals(1_000L, cache.usedBytes())
    }
}
