package io.github.qilaiwing.eta.agent.manga

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json

internal object MangaProgressStore {
    const val PREFS_NAME = "eta_manga_progress"
    const val KEY_PREFIX = "p_"
    const val MAX_ENTRIES = 200

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val lock = Any()

    @Volatile
    private var initialized = false

    private val _progressFlow = MutableStateFlow<Map<String, MangaProgress>>(emptyMap())

    fun progressFlow(context: Context): StateFlow<Map<String, MangaProgress>> {
        ensureLoaded(context)
        return _progressFlow.asStateFlow()
    }

    fun get(context: Context, albumId: String): MangaProgress? {
        if (albumId.isBlank()) return null
        ensureLoaded(context)
        return _progressFlow.value[albumId]
    }

    fun all(context: Context): Map<String, MangaProgress> {
        ensureLoaded(context)
        return _progressFlow.value
    }

    fun save(
        context: Context,
        progress: MangaProgress,
        commitSync: Boolean = false,
    ): MangaProgress {
        val prefs = prefs(context)
        val normalized = progress.copy(
            albumId = progress.albumId.trim(),
            chapterId = progress.chapterId.trim(),
            chapterIndex = progress.chapterIndex.coerceAtLeast(1),
            pageIndex = progress.pageIndex.coerceAtLeast(0),
            pageCount = progress.pageCount.coerceAtLeast(0),
            updatedAt = if (progress.updatedAt > 0L) progress.updatedAt else System.currentTimeMillis(),
        )
        if (normalized.albumId.isEmpty() || normalized.chapterId.isEmpty()) return normalized

        return synchronized(lock) {
            ensureLoadedLocked(prefs)
            val next = LinkedHashMap(_progressFlow.value)
            next[normalized.albumId] = normalized

            val removedKeys = mutableListOf<String>()
            if (next.size > MAX_ENTRIES) {
                val sorted = next.values.sortedByDescending { it.updatedAt }
                val keepIds = sorted.take(MAX_ENTRIES).mapTo(HashSet(MAX_ENTRIES)) { it.albumId }
                val iter = next.entries.iterator()
                while (iter.hasNext()) {
                    val entry = iter.next()
                    if (entry.key !in keepIds) {
                        removedKeys.add(KEY_PREFIX + entry.key)
                        iter.remove()
                    }
                }
            }

            val editor = prefs.edit()
            editor.putString(KEY_PREFIX + normalized.albumId, json.encodeToString(normalized))
            removedKeys.forEach { editor.remove(it) }
            if (commitSync) {
                editor.commit()
            } else {
                editor.apply()
            }
            _progressFlow.value = next.toMap()
            normalized
        }
    }

    fun remove(context: Context, albumId: String, commitSync: Boolean = false) {
        if (albumId.isBlank()) return
        val prefs = prefs(context)
        synchronized(lock) {
            ensureLoadedLocked(prefs)
            if (albumId !in _progressFlow.value) return
            val next = _progressFlow.value - albumId
            val editor = prefs.edit().remove(KEY_PREFIX + albumId)
            if (commitSync) editor.commit() else editor.apply()
            _progressFlow.value = next
        }
    }

    fun clearAll(context: Context, commitSync: Boolean = false) {
        val prefs = prefs(context)
        synchronized(lock) {
            val editor = prefs.edit().clear()
            if (commitSync) editor.commit() else editor.apply()
            _progressFlow.value = emptyMap()
            initialized = true
        }
    }

    internal fun resetForTesting(context: Context? = null) {
        synchronized(lock) {
            context?.let { prefs(it).edit().clear().commit() }
            initialized = false
            _progressFlow.value = emptyMap()
        }
    }

    private fun ensureLoaded(context: Context) {
        if (initialized) return
        val prefs = prefs(context)
        synchronized(lock) {
            ensureLoadedLocked(prefs)
        }
    }

    private fun ensureLoadedLocked(prefs: SharedPreferences) {
        if (initialized) return
        val map = LinkedHashMap<String, MangaProgress>()
        for ((key, value) in prefs.all) {
            if (!key.startsWith(KEY_PREFIX)) continue
            val raw = value as? String ?: continue
            val parsed = runCatching { json.decodeFromString<MangaProgress>(raw) }.getOrNull() ?: continue
            if (parsed.albumId.isNotBlank() && parsed.chapterId.isNotBlank()) {
                map[parsed.albumId] = parsed
            }
        }
        val trimmed = if (map.size > MAX_ENTRIES) {
            map.values
                .sortedByDescending { it.updatedAt }
                .take(MAX_ENTRIES)
                .associateBy { it.albumId }
        } else {
            map.toMap()
        }
        _progressFlow.value = trimmed
        initialized = true
    }

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
