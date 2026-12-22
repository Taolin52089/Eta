package io.github.qilaiwing.eta.agent.pixiv

import android.content.Context
import io.github.qilaiwing.eta.agent.common.cache.ManifestLruDiskCache
import java.io.File
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

/**
 * Pixiv 独立磁盘图片缓存（位于 `context.cacheDir/pixiv`），受 `cacheLimitMb` LRU 上限管理。
 */
internal class PixivDiskCache(
    rootDir: File,
    maxBytesProvider: () -> Long,
    clockMs: () -> Long = System::currentTimeMillis,
) : ManifestLruDiskCache(rootDir, maxBytesProvider, clockMs) {
    constructor(
        context: Context,
        maxBytesProvider: () -> Long = {
            PixivConfigStore.snapshot(context).cacheLimitMb.toLong() * BYTES_PER_MB
        },
    ) : this(
        rootDir = File(context.applicationContext.cacheDir, CACHE_DIR_NAME),
        maxBytesProvider = maxBytesProvider,
    )

    fun get(url: String): ByteArray? {
        val rel = relativePathForUrl(url) ?: return null
        return readEntry(rel, maxBytes = PixivClient.MAX_IMAGE_BYTES.toLong())
    }

    fun openInputStream(url: String): InputStream? {
        val rel = relativePathForUrl(url) ?: return null
        return openEntryStream(rel, maxBytes = PixivClient.MAX_IMAGE_BYTES.toLong())
    }

    fun put(url: String, bytes: ByteArray) {
        if (bytes.isEmpty()) return
        val rel = relativePathForUrl(url) ?: return
        writeEntry(rel, bytes)
    }

    fun remove(url: String) {
        val rel = relativePathForUrl(url) ?: return
        removeEntry(rel)
    }

    override fun isExcludedFromCacheAccounting(file: File): Boolean =
        super.isExcludedFromCacheAccounting(file) || file.name.endsWith(".tmp")

    private fun relativePathForUrl(url: String): String? {
        val clean = url.trim()
        if (clean.isEmpty()) return null
        val digest = MessageDigest.getInstance("SHA-256").digest(clean.toByteArray(StandardCharsets.UTF_8))
        val hex = buildString(digest.size * 2) {
            for (b in digest) {
                append(String.format("%02x", b.toInt() and 0xFF))
            }
        }
        return "images/${hex.substring(0, 2)}/$hex.img"
    }

    companion object {
        const val CACHE_DIR_NAME = "pixiv"
        const val BYTES_PER_MB = 1024L * 1024L
    }
}
