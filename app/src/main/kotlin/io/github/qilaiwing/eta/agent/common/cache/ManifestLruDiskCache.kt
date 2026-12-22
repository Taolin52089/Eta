package io.github.qilaiwing.eta.agent.common.cache

import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.nio.charset.StandardCharsets
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 将相对路径解析到指定缓存根目录内，拒绝空路径、根目录自身与任何越界路径。
 */
internal object CachePathSafety {
    fun resolveWithin(baseDir: File, relativePath: String): File? {
        if (relativePath.isBlank()) return null
        return runCatching {
            val base = baseDir.canonicalFile
            val target = File(baseDir, relativePath).canonicalFile
            val basePath = base.toPath()
            val targetPath = target.toPath()
            if (targetPath == basePath || !targetPath.startsWith(basePath)) null else target
        }.getOrNull()
    }
}

@Serializable
internal data class CacheEntryMeta(
    val relativePath: String,
    val sizeBytes: Long,
    val lastAccessMs: Long,
)

@Serializable
internal data class CacheManifest(
    val version: Int = 1,
    val entries: MutableMap<String, CacheEntryMeta> = LinkedHashMap(),
)

/**
 * 基于 `manifest.json` 的通用 LRU 磁盘缓存核心：
 * - 维护相对路径 -> 字节数 / 最近访问时间的索引；
 * - 写入使用临时文件原子替换；
 * - 读取刷新内存中的访问时间，写入或显式驱逐时按 [maxBytesProvider] 清理最旧条目；
 * - 路径必须位于 [rootDir] 内，恶意或越界 manifest 条目会被清理而不会触碰根目录外文件。
 *
 * 具体缓存目录布局、文件命名、忽略文件与删除后清理策略由子类决定。
 */
internal open class ManifestLruDiskCache(
    protected val rootDir: File,
    private val maxBytesProvider: () -> Long,
    protected val clockMs: () -> Long = System::currentTimeMillis,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    protected val lock = Any()
    private val manifestFile: File get() = File(rootDir, MANIFEST_FILE_NAME)

    private var manifestLoaded = false
    private var manifest = CacheManifest()

    /**
     * 统计已用空间与从磁盘重建 manifest 时忽略的文件。
     * 默认忽略 manifest 自身，子类可叠加模块特有的版本文件或临时文件规则。
     */
    protected open fun isExcludedFromCacheAccounting(file: File): Boolean =
        file.name == MANIFEST_FILE_NAME

    /**
     * 条目文件被删除后的回调，供子类清理空目录或附属版本标记。
     */
    protected open fun onEntryFileDeleted(file: File) {}

    protected fun resolveSafeFile(baseDir: File, relativePath: String): File? =
        CachePathSafety.resolveWithin(baseDir, relativePath)

    protected fun readEntry(relativePath: String, maxBytes: Long? = null): ByteArray? = synchronized(lock) {
        ensureManifestLocked()
        val file = resolveSafeFile(rootDir, relativePath)
        if (file == null || !file.isFile) {
            if (manifest.entries.remove(relativePath) != null) {
                persistManifestLocked()
            }
            return null
        }
        if (maxBytes != null && file.length() > maxBytes) {
            file.delete()
            onEntryFileDeleted(file)
            if (manifest.entries.remove(relativePath) != null) {
                persistManifestLocked()
            }
            return null
        }
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: return null
        // 仅在内存中刷新 LRU 访问时间，避免每次读取触发全量 manifest.json 写盘
        manifest.entries[relativePath] = CacheEntryMeta(
            relativePath = relativePath,
            sizeBytes = bytes.size.toLong(),
            lastAccessMs = clockMs(),
        )
        bytes
    }

    protected fun openEntryStream(relativePath: String, maxBytes: Long? = null): InputStream? {
        val file = synchronized(lock) {
            ensureManifestLocked()
            val candidate = resolveSafeFile(rootDir, relativePath)
            if (candidate == null || !candidate.isFile) {
                if (manifest.entries.remove(relativePath) != null) {
                    persistManifestLocked()
                }
                return@synchronized null
            }
            val length = candidate.length()
            if (maxBytes != null && length > maxBytes) {
                candidate.delete()
                onEntryFileDeleted(candidate)
                if (manifest.entries.remove(relativePath) != null) {
                    persistManifestLocked()
                }
                return@synchronized null
            }
            manifest.entries[relativePath] = CacheEntryMeta(
                relativePath = relativePath,
                sizeBytes = length,
                lastAccessMs = clockMs(),
            )
            candidate
        } ?: return null
        return runCatching { FileInputStream(file) }.getOrNull()
    }

    protected fun writeEntry(relativePath: String, bytes: ByteArray) {
        synchronized(lock) {
            ensureManifestLocked()
            val file = resolveSafeFile(rootDir, relativePath) ?: return
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, "${file.name}.tmp")
            runCatching {
                tmp.writeBytes(bytes)
                if (!tmp.renameTo(file)) {
                    file.writeBytes(bytes)
                    tmp.delete()
                }
            }.onFailure {
                tmp.delete()
                return
            }
            manifest.entries[relativePath] = CacheEntryMeta(
                relativePath = relativePath,
                sizeBytes = bytes.size.toLong(),
                lastAccessMs = clockMs(),
            )
            evictLocked(maxBytesProvider().coerceAtLeast(MIN_LIMIT_BYTES))
            persistManifestLocked()
        }
    }

    protected fun removeEntry(relativePath: String) {
        synchronized(lock) {
            ensureManifestLocked()
            val file = resolveSafeFile(rootDir, relativePath)
            val existedOnDisk = file != null && file.exists()
            if (file != null && existedOnDisk) {
                file.delete()
                onEntryFileDeleted(file)
            }
            val removedMeta = manifest.entries.remove(relativePath) != null
            if (existedOnDisk || removedMeta) {
                persistManifestLocked()
            }
        }
    }

    fun usedBytes(): Long = synchronized(lock) {
        if (!rootDir.exists()) return 0L
        var total = 0L
        rootDir.walkTopDown().forEach { file ->
            if (file.isFile && !isExcludedFromCacheAccounting(file)) {
                total += file.length()
            }
        }
        total
    }

    fun clearAll() {
        synchronized(lock) {
            if (rootDir.exists()) {
                rootDir.deleteRecursively()
            }
            manifest = CacheManifest()
            manifestLoaded = true
        }
    }

    fun evictToLimit() {
        synchronized(lock) {
            ensureManifestLocked()
            evictLocked(maxBytesProvider().coerceAtLeast(MIN_LIMIT_BYTES))
            persistManifestLocked()
        }
    }

    protected fun ensureManifestLocked() {
        if (manifestLoaded) return
        rootDir.mkdirs()
        manifest = if (manifestFile.isFile) {
            runCatching {
                json.decodeFromString<CacheManifest>(manifestFile.readText(StandardCharsets.UTF_8))
            }.getOrElse { rebuildManifestFromDiskLocked() }
        } else {
            rebuildManifestFromDiskLocked()
        }
        manifestLoaded = true
    }

    protected fun removeManifestEntriesWithPrefixLocked(prefix: String) {
        manifest.entries.keys.removeAll { it.startsWith(prefix) }
    }

    protected fun persistManifestLocked() {
        rootDir.mkdirs()
        val tmp = File(rootDir, MANIFEST_FILE_NAME_TMP)
        runCatching {
            tmp.writeText(json.encodeToString(manifest), StandardCharsets.UTF_8)
            if (!tmp.renameTo(manifestFile)) {
                manifestFile.writeText(json.encodeToString(manifest), StandardCharsets.UTF_8)
                tmp.delete()
            }
        }.onFailure {
            tmp.delete()
        }
    }

    private fun evictLocked(limitBytes: Long) {
        // 移除磁盘上已不存在的幽灵索引或越界索引
        val iter = manifest.entries.iterator()
        while (iter.hasNext()) {
            val entry = iter.next()
            val f = resolveSafeFile(rootDir, entry.key)
            if (f == null || !f.isFile) {
                iter.remove()
            }
        }
        var total = manifest.entries.values.sumOf { it.sizeBytes }
        if (total <= limitBytes) return

        val ordered = manifest.entries.values.sortedBy { it.lastAccessMs }
        for (item in ordered) {
            if (total <= limitBytes) break
            val file = resolveSafeFile(rootDir, item.relativePath)
            if (file != null) {
                file.delete()
                onEntryFileDeleted(file)
            }
            manifest.entries.remove(item.relativePath)
            total -= item.sizeBytes
        }
    }

    private fun rebuildManifestFromDiskLocked(): CacheManifest {
        val rebuilt = CacheManifest()
        if (!rootDir.exists()) return rebuilt
        val rootPath = rootDir.toPath()
        rootDir.walkTopDown().forEach { file ->
            if (file.isFile && !isExcludedFromCacheAccounting(file)) {
                val rel = rootPath.relativize(file.toPath()).toString().replace('\\', '/')
                rebuilt.entries[rel] = CacheEntryMeta(
                    relativePath = rel,
                    sizeBytes = file.length(),
                    lastAccessMs = file.lastModified(),
                )
            }
        }
        return rebuilt
    }

    companion object {
        const val MANIFEST_FILE_NAME = "manifest.json"
        const val MANIFEST_FILE_NAME_TMP = "manifest.json.tmp"
        private const val MIN_LIMIT_BYTES = 1024L
    }
}
