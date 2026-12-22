package io.github.qilaiwing.eta.agent.common.cache

import java.io.File
import java.nio.charset.StandardCharsets
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ManifestLruDiskCacheTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class ProbeDiskCache(
        rootDir: File,
        maxBytesProvider: () -> Long,
        clockMs: () -> Long = { 1_000L },
    ) : ManifestLruDiskCache(rootDir, maxBytesProvider, clockMs) {
        val deletedPaths = mutableListOf<String>()

        override fun isExcludedFromCacheAccounting(file: File): Boolean =
            super.isExcludedFromCacheAccounting(file) || file.name == ".marker"

        override fun onEntryFileDeleted(file: File) {
            deletedPaths += file.name
        }

        fun put(relativePath: String, bytes: ByteArray) = writeEntry(relativePath, bytes)
        fun read(relativePath: String): ByteArray? = readEntry(relativePath)
        fun remove(relativePath: String) = removeEntry(relativePath)
        fun safeResolve(relativePath: String): File? = resolveSafeFile(rootDir, relativePath)
    }

    @Test
    fun safePathResolutionRejectsTraversalRootAndBlankPaths() {
        val root = File(tempFolder.root, "cache").apply { mkdirs() }
        val cache = ProbeDiskCache(rootDir = root, maxBytesProvider = { 1024L })

        assertNull(cache.safeResolve(""))
        assertNull(cache.safeResolve("  "))
        assertNull(cache.safeResolve("."))
        assertNull(cache.safeResolve("../outside.txt"))
        assertNull(cache.safeResolve("dir/../../outside.txt"))
        assertNotNull(cache.safeResolve("images/aa/file.img"))
    }

    @Test
    fun manifestPersistsSameJsonShapeAndExcludesConfiguredFilesFromAccounting() {
        var now = 1_000L
        val root = File(tempFolder.root, "accounting")
        val cache = ProbeDiskCache(
            rootDir = root,
            maxBytesProvider = { 1024L * 1024L },
            clockMs = { now.also { now += 10L } },
        )
        cache.put("images/aa/a.img", byteArrayOf(1, 2, 3))
        File(root, ".marker").writeText("marker")
        File(root, "other.tmp").writeText("tmp")

        assertEquals(3L + 3L, cache.usedBytes())
        val manifestText = File(root, "manifest.json").readText(StandardCharsets.UTF_8)
        assertTrue(manifestText.contains(""""version":1"""))
        assertTrue(manifestText.contains(""""relativePath":"images/aa/a.img""""))
        assertTrue(manifestText.contains(""""sizeBytes":3"""))
        assertTrue(manifestText.contains(""""lastAccessMs":"""))
    }

    @Test
    fun lruEvictsOldestEntryAndInvokesDeletionHook() {
        var now = 10_000L
        val root = File(tempFolder.root, "lru")
        val cache = ProbeDiskCache(
            rootDir = root,
            maxBytesProvider = { 2_500L },
            clockMs = { now.also { now += 100L } },
        )
        val block = ByteArray(1_000) { 0x2A }
        cache.put("images/aa/a.img", block)
        cache.put("images/bb/b.img", block)
        assertNotNull(cache.read("images/aa/a.img"))
        cache.put("images/cc/c.img", block)

        assertNotNull(cache.read("images/aa/a.img"))
        assertNull(cache.read("images/bb/b.img"))
        assertNotNull(cache.read("images/cc/c.img"))
        assertTrue(cache.usedBytes() <= 2_500L)
        assertTrue(cache.deletedPaths.contains("b.img"))

        cache.remove("images/aa/a.img")
        assertFalse(File(root, "images/aa/a.img").exists())
        cache.clearAll()
        assertEquals(0L, cache.usedBytes())
    }

    @Test
    fun malformedManifestRebuildsFromDiskAndRejectsMaliciousEntryDeletion() {
        val parent = File(tempFolder.root, "malicious_parent").apply { mkdirs() }
        val outside = File(parent, "outside.txt").apply { writeText("keep-outside") }
        val root = File(parent, "cache")
        val cache = ProbeDiskCache(rootDir = root, maxBytesProvider = { 1024L })
        cache.put("images/aa/a.img", byteArrayOf(1, 2, 3))
        File(root, "manifest.json").writeText(
            """{"version":1,"entries":{"../outside.txt":{"relativePath":"../outside.txt","sizeBytes":99999,"lastAccessMs":1}}}""",
            StandardCharsets.UTF_8,
        )
        val fresh = ProbeDiskCache(rootDir = root, maxBytesProvider = { 1024L })
        fresh.evictToLimit()

        assertTrue(outside.isFile)
        assertEquals("keep-outside", outside.readText())
        assertArrayEquals(byteArrayOf(1, 2, 3), fresh.read("images/aa/a.img"))
    }
}
