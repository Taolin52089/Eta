package io.github.qilaiwing.eta.ui.components.chat.dock.memory

import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.channels.FileLock
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import org.json.JSONArray
import org.json.JSONObject

/**
 * 记忆来源的最小持久化适配。
 *
 * MEMORY.md 本身没有“谁写的、什么时候写的”字段；这里用 App 私有目录下的
 * memory_dock/provenance.json 记录面板手动写入和（接入后）Agent memory_write
 * 的条目摘要。只保存内容哈希、来源类型、时间与会话标识，不复制记忆正文。
 *
 * 文件锁保证 App 进程与 Runtime 进程同时记录时不会互相覆盖；读取失败或文件
 * 损坏时返回空索引，不影响 MEMORY.md 的正常使用。
 */
internal class MemoryDockProvenanceStore(
    private val rootDir: File,
) {
    fun load(): MemoryDockProvenanceIndex = locked { readLocked() }

    fun recordManual(
        contentKey: String,
        operation: MemoryDockOperation,
        conversationId: String?,
        conversationTitle: String?,
        recordedAtMillis: Long,
    ) {
        recordManualBatch(
            contentKeys = listOf(contentKey),
            operation = operation,
            conversationId = conversationId,
            conversationTitle = conversationTitle,
            recordedAtMillis = recordedAtMillis,
        )
    }

    fun recordManualBatch(
        contentKeys: Collection<String>,
        operation: MemoryDockOperation,
        conversationId: String?,
        conversationTitle: String?,
        recordedAtMillis: Long,
    ) {
        val keys = contentKeys.filter { it.isNotBlank() }.distinct()
        if (keys.isEmpty() || recordedAtMillis <= 0L) return
        locked {
            val index = readLocked()
            val records = index.records.toMutableMap()
            keys.forEach { contentKey ->
                records[contentKey] = MemoryDockProvenanceRecord(
                    contentKey = contentKey,
                    source = MemoryDockSourceKind.Manual,
                    operation = operation,
                    recordedAtMillis = recordedAtMillis,
                    conversationId = conversationId?.take(MAX_TEXT_CHARS),
                    conversationTitle = conversationTitle?.take(MAX_TEXT_CHARS),
                    mode = null,
                )
            }
            saveLocked(index.copy(records = records))
        }
    }

    fun recordAgent(
        contentKey: String,
        mode: String,
        conversationId: String?,
        conversationTitle: String?,
        recordedAtMillis: Long,
    ) {
        if (contentKey.isBlank() || recordedAtMillis <= 0L) return
        locked {
            val index = readLocked()
            val records = index.records.toMutableMap()
            records[contentKey] = MemoryDockProvenanceRecord(
                contentKey = contentKey,
                source = MemoryDockSourceKind.Agent,
                operation = operationForMode(mode),
                recordedAtMillis = recordedAtMillis,
                conversationId = conversationId?.take(MAX_TEXT_CHARS),
                conversationTitle = conversationTitle?.take(MAX_TEXT_CHARS),
                mode = mode.takeIf { it.isNotBlank() },
            )
            saveLocked(index.copy(records = records))
        }
    }

    /**
     * 供 Runtime 的 memory_write 成功路径调用。传入本次写入正文，按条目哈希
     * 记录来源；clear 没有正文，因此不会生成条目来源。
     */
    fun recordAgentWrite(
        mode: String,
        content: String,
        conversationId: String?,
        conversationTitle: String?,
        recordedAtMillis: Long,
    ) {
        if (recordedAtMillis <= 0L) return
        val entries = MemoryDockDocumentParser.fragmentEntries(content)
        if (entries.isEmpty()) return
        locked {
            val index = readLocked()
            val records = index.records.toMutableMap()
            entries.forEach { entry ->
                records[entry.contentKey] = MemoryDockProvenanceRecord(
                    contentKey = entry.contentKey,
                    source = MemoryDockSourceKind.Agent,
                    operation = operationForMode(mode),
                    recordedAtMillis = recordedAtMillis,
                    conversationId = conversationId?.take(MAX_TEXT_CHARS),
                    conversationTitle = conversationTitle?.take(MAX_TEXT_CHARS),
                    mode = mode.takeIf { it.isNotBlank() },
                )
            }
            saveLocked(index.copy(records = records))
        }
    }

    fun recordPin(contentKey: String, originSection: String?) {
        if (contentKey.isBlank()) return
        locked {
            val index = readLocked()
            val pins = index.pinOrigins.toMutableMap()
            if (originSection.isNullOrBlank()) {
                pins.remove(contentKey)
            } else {
                pins[contentKey] = originSection.take(MAX_TEXT_CHARS)
            }
            saveLocked(index.copy(pinOrigins = pins))
        }
    }

    fun removePin(contentKey: String) {
        if (contentKey.isBlank()) return
        locked {
            val index = readLocked()
            if (contentKey !in index.pinOrigins) return@locked
            saveLocked(index.copy(pinOrigins = index.pinOrigins - contentKey))
        }
    }

    fun transferPin(oldKey: String, newKey: String) {
        if (oldKey.isBlank() || newKey.isBlank() || oldKey == newKey) return
        locked {
            val index = readLocked()
            val origin = index.pinOrigins[oldKey] ?: return@locked
            val pins = index.pinOrigins.toMutableMap()
            pins.remove(oldKey)
            pins[newKey] = origin
            saveLocked(index.copy(pinOrigins = pins))
        }
    }

    fun forget(contentKey: String) {
        if (contentKey.isBlank()) return
        locked {
            val index = readLocked()
            val records = index.records - contentKey
            val pins = index.pinOrigins - contentKey
            if (records.size == index.records.size && pins.size == index.pinOrigins.size) return@locked
            saveLocked(index.copy(records = records, pinOrigins = pins))
        }
    }

    private fun readLocked(): MemoryDockProvenanceIndex {
        val file = File(rootDir, FILE_NAME)
        if (!file.isFile || file.length() > MAX_FILE_BYTES) return MemoryDockProvenanceIndex.Empty
        val text = runCatching { file.readText(Charsets.UTF_8) }.getOrNull()
            ?: return MemoryDockProvenanceIndex.Empty
        return parse(text)
    }

    private fun parse(text: String): MemoryDockProvenanceIndex {
        val root = runCatching { JSONObject(text) }.getOrNull()
            ?: return MemoryDockProvenanceIndex.Empty
        val records = linkedMapOf<String, MemoryDockProvenanceRecord>()
        val array = root.optJSONArray("records") ?: JSONArray()
        for (index in 0 until array.length()) {
            val obj = array.optJSONObject(index) ?: continue
            val key = obj.optString("key")
            if (key.isBlank()) continue
            val source = when (obj.optString("source")) {
                "manual" -> MemoryDockSourceKind.Manual
                "agent" -> MemoryDockSourceKind.Agent
                else -> continue
            }
            val recordedAt = obj.optLong("at", 0L)
            if (recordedAt <= 0L) continue
            records[key] = MemoryDockProvenanceRecord(
                contentKey = key,
                source = source,
                operation = operationFromWire(obj.optString("operation")),
                recordedAtMillis = recordedAt,
                conversationId = optStringOrNull(obj, "conversationId"),
                conversationTitle = optStringOrNull(obj, "conversationTitle"),
                mode = optStringOrNull(obj, "mode"),
            )
        }
        val boundedRecords = if (records.size > MAX_RECORDS) {
            records.entries
                .sortedByDescending { it.value.recordedAtMillis }
                .take(MAX_RECORDS)
                .associate { it.key to it.value }
        } else {
            records
        }

        val pins = linkedMapOf<String, String>()
        val pinsObject = root.optJSONObject("pinOrigins")
        if (pinsObject != null) {
            val iterator = pinsObject.keys()
            while (iterator.hasNext()) {
                val key = iterator.next()
                val origin = optStringOrNull(pinsObject, key)
                if (key.isNotBlank() && origin != null) pins[key] = origin
                if (pins.size >= MAX_PINS) break
            }
        }
        return MemoryDockProvenanceIndex(records = boundedRecords, pinOrigins = pins)
    }

    private fun saveLocked(index: MemoryDockProvenanceIndex) {
        var records = index.records.values.sortedBy { it.recordedAtMillis }
        var bytes = encode(records, index.pinOrigins).toByteArray(Charsets.UTF_8)
        while (bytes.size > MAX_FILE_BYTES && records.isNotEmpty()) {
            records = records.drop(1)
            bytes = encode(records, index.pinOrigins).toByteArray(Charsets.UTF_8)
        }
        writeBytes(bytes)
    }

    private fun encode(
        records: List<MemoryDockProvenanceRecord>,
        pinOrigins: Map<String, String>,
    ): String {
        val root = JSONObject().put("version", 1)
        val array = JSONArray()
        records.forEach { record ->
            array.put(
                JSONObject()
                    .put("key", record.contentKey)
                    .put("source", record.source.wire())
                    .put("operation", record.operation.wire())
                    .put("at", record.recordedAtMillis)
                    .put("conversationId", record.conversationId ?: JSONObject.NULL)
                    .put("conversationTitle", record.conversationTitle ?: JSONObject.NULL)
                    .put("mode", record.mode ?: JSONObject.NULL),
            )
        }
        root.put("records", array)
        val pins = JSONObject()
        pinOrigins.forEach { (key, origin) -> pins.put(key, origin) }
        root.put("pinOrigins", pins)
        return root.toString()
    }

    private fun writeBytes(bytes: ByteArray) {
        if (!rootDir.isDirectory && !rootDir.mkdirs() && !rootDir.isDirectory) {
            throw java.io.IOException("memory dock provenance directory is unavailable")
        }
        val target = File(rootDir, FILE_NAME)
        val temp = File(rootDir, TEMP_FILE_NAME)
        FileOutputStream(temp).use { output ->
            output.write(bytes)
            output.flush()
            try {
                output.fd.sync()
            } catch (_: Exception) {
                // 同步失败不影响已写入的临时文件；后续 rename 仍会提交内容。
            }
        }
        try {
            Files.move(
                temp.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
        } catch (_: Exception) {
            if (!temp.renameTo(target)) {
                target.writeBytes(bytes)
                temp.delete()
            }
        }
    }

    private inline fun <T> locked(block: () -> T): T = synchronized(PROCESS_LOCK) {
        val dirReady = rootDir.isDirectory || rootDir.mkdirs() || rootDir.isDirectory
        if (!dirReady) return@synchronized block()
        var access: RandomAccessFile? = null
        var lock: FileLock? = null
        try {
            val opened = RandomAccessFile(File(rootDir, LOCK_FILE), "rw")
            access = opened
            lock = opened.channel.lock()
        } catch (_: Exception) {
            runCatching { lock?.release() }
            runCatching { access?.close() }
            lock = null
            access = null
        }
        try {
            block()
        } finally {
            runCatching { lock?.release() }
            runCatching { access?.close() }
        }
    }

    private fun operationForMode(mode: String): MemoryDockOperation = when (mode) {
        "append" -> MemoryDockOperation.Append
        "replace_range" -> MemoryDockOperation.Replace
        "clear" -> MemoryDockOperation.Clear
        else -> MemoryDockOperation.Unknown
    }

    private fun operationFromWire(value: String): MemoryDockOperation = when (value) {
        "add" -> MemoryDockOperation.Add
        "edit" -> MemoryDockOperation.Edit
        "append" -> MemoryDockOperation.Append
        "replace" -> MemoryDockOperation.Replace
        "clear" -> MemoryDockOperation.Clear
        else -> MemoryDockOperation.Unknown
    }

    private fun MemoryDockOperation.wire(): String = when (this) {
        MemoryDockOperation.Add -> "add"
        MemoryDockOperation.Edit -> "edit"
        MemoryDockOperation.Append -> "append"
        MemoryDockOperation.Replace -> "replace"
        MemoryDockOperation.Clear -> "clear"
        MemoryDockOperation.Unknown -> "unknown"
    }

    private fun MemoryDockSourceKind.wire(): String = when (this) {
        MemoryDockSourceKind.Manual -> "manual"
        MemoryDockSourceKind.Agent -> "agent"
    }

    private fun optStringOrNull(obj: JSONObject, key: String): String? =
        if (!obj.has(key) || obj.isNull(key)) null else obj.optString(key).takeIf { it.isNotBlank() }

    companion object {
        /** 面板与 Runtime 来源钩子共用的私有目录名。 */
        const val DIRECTORY_NAME = "memory_dock"

        private val PROCESS_LOCK = Any()
        private const val FILE_NAME = "provenance.json"
        private const val TEMP_FILE_NAME = "provenance.json.tmp"
        private const val LOCK_FILE = "provenance.lock"
        private const val MAX_RECORDS = 500
        private const val MAX_PINS = 500
        private const val MAX_FILE_BYTES = 256 * 1024
        private const val MAX_TEXT_CHARS = 120
    }
}
