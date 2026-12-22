package io.github.qilaiwing.eta.agent.pixiv

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Immutable
@Serializable
internal data class PixivConfig(
    val enabled: Boolean = false,
    val hideR18: Boolean = true,
    val imageQuality: PixivImageQuality = PixivImageQuality.LARGE,
    val bookmarkRestrict: PixivBookmarkRestrict = PixivBookmarkRestrict.PRIVATE,
    val cacheLimitMb: Int = DEFAULT_CACHE_LIMIT_MB,
    val lastTestOk: Boolean? = null,
    val lastTestLatencyMs: Long = 0L,
    val lastTestMessage: String = "",
) {
    fun normalized(): PixivConfig = copy(
        cacheLimitMb = cacheLimitMb.coerceIn(MIN_CACHE_LIMIT_MB, MAX_CACHE_LIMIT_MB),
        lastTestLatencyMs = lastTestLatencyMs.coerceAtLeast(0L),
        lastTestMessage = lastTestMessage.trim().take(200),
    )

    companion object {
        const val MIN_CACHE_LIMIT_MB = 64
        const val DEFAULT_CACHE_LIMIT_MB = 512
        const val MAX_CACHE_LIMIT_MB = 2048
        val CACHE_LIMIT_OPTIONS_MB: List<Int> = listOf(128, 256, 512, 1024, 2048)
    }
}

/**
 * Pixiv 模块独立配置存储（`eta_pixiv_config`），与主设置零耦合。
 */
internal object PixivConfigStore {
    const val PREFS_NAME = "eta_pixiv_config"
    const val KEY_CONFIG = "config_v1"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val lock = Any()

    @Volatile
    private var initialized = false

    private val _configFlow = MutableStateFlow(PixivConfig())

    fun configFlow(context: Context): StateFlow<PixivConfig> {
        ensureLoaded(context)
        return _configFlow.asStateFlow()
    }

    fun snapshot(context: Context): PixivConfig {
        ensureLoaded(context)
        return _configFlow.value
    }

    fun isEnabled(context: Context): Boolean = snapshot(context).enabled

    fun update(context: Context, transform: (PixivConfig) -> PixivConfig): PixivConfig {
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

    fun save(context: Context, config: PixivConfig): PixivConfig = update(context) { config }

    internal fun resetForTesting(context: Context? = null) {
        synchronized(lock) {
            context?.let { prefs(it).edit().clear().commit() }
            initialized = false
            _configFlow.value = PixivConfig()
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
            PixivConfig()
        } else {
            runCatching { json.decodeFromString<PixivConfig>(raw).normalized() }
                .getOrDefault(PixivConfig())
        }
        _configFlow.value = parsed
        initialized = true
    }

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
