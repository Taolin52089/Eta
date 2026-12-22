package io.github.qilaiwing.eta.agent.manga

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json

internal object MangaConfigStore {
    const val PREFS_NAME = "eta_manga_config"
    const val KEY_CONFIG = "config_v1"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val lock = Any()

    @Volatile
    private var initialized = false

    private val _configFlow = MutableStateFlow(MangaConfig())

    fun configFlow(context: Context): StateFlow<MangaConfig> {
        ensureLoaded(context)
        return _configFlow.asStateFlow()
    }

    fun snapshot(context: Context): MangaConfig {
        ensureLoaded(context)
        return _configFlow.value
    }

    fun isEnabled(context: Context): Boolean = snapshot(context).enabled

    fun update(context: Context, transform: (MangaConfig) -> MangaConfig): MangaConfig {
        val prefs = prefs(context)
        return synchronized(lock) {
            ensureLoadedLocked(prefs)
            val updated = transform(_configFlow.value).normalized()
            val encoded = json.encodeToString(updated)
            prefs.edit().putString(KEY_CONFIG, encoded).apply()
            _configFlow.value = updated
            updated
        }
    }

    fun save(context: Context, config: MangaConfig): MangaConfig = update(context) { config }

    internal fun resetForTesting(context: Context? = null) {
        synchronized(lock) {
            context?.let { prefs(it).edit().clear().commit() }
            initialized = false
            _configFlow.value = MangaConfig()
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
        val raw = prefs.getString(KEY_CONFIG, null)
        val parsed = if (raw.isNullOrBlank()) {
            MangaConfig()
        } else {
            runCatching { json.decodeFromString<MangaConfig>(raw).normalized() }
                .getOrDefault(MangaConfig())
        }
        _configFlow.value = parsed
        initialized = true
    }

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
