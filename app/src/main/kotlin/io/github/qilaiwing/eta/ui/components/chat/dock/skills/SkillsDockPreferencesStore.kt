package io.github.qilaiwing.eta.ui.components.chat.dock.skills

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * 技能快捷箱自己的持久化：收藏与最近使用只保存技能 id，绝不缓存正文或可用性。
 * 使用独立 DataStore 文件，避免改共享 SettingsDataStore；读取失败时退化为空列表。
 */
internal object SkillsDockPreferencesStore {
    private const val STORE_NAME = "eta_dock_skills"
    private val FAVORITE_IDS = stringPreferencesKey("favorite_skill_ids_v1")
    private val RECENT_IDS = stringPreferencesKey("recent_skill_ids_v1")

    private val json = Json { ignoreUnknownKeys = true }
    private val idsSerializer = ListSerializer(String.serializer())
    private val writeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = STORE_NAME)

    fun stateFlow(context: Context): Flow<SkillsDockPreferences> =
        context.applicationContext.dataStore.data
            .catch { cause ->
                if (cause is IOException) emit(emptyPreferences()) else throw cause
            }
            .map(::preferencesOf)

    fun toggleFavorite(context: Context, skillId: String) {
        writeScope.launch {
            runCatching {
                update(context) { current ->
                    val favorite = skillId !in current.favoriteIds
                    current.copy(
                        favoriteIds = dockFavoriteIdsAfterToggle(
                            current = current.favoriteIds,
                            skillId = skillId,
                            favorite = favorite,
                        ).take(MAX_DOCK_FAVORITES),
                    )
                }
            }
        }
    }

    fun recordUse(context: Context, skillId: String) {
        writeScope.launch {
            runCatching {
                update(context) { current ->
                    current.copy(
                        recentIds = dockRecentIdsAfterUse(current.recentIds, skillId),
                    )
                }
            }
        }
    }

    private suspend fun update(
        context: Context,
        transform: (SkillsDockPreferences) -> SkillsDockPreferences,
    ) {
        context.applicationContext.dataStore.edit { preferences ->
            val current = preferencesOf(preferences)
            val next = transform(current)
            if (next.favoriteIds != current.favoriteIds) {
                preferences[FAVORITE_IDS] = encode(next.favoriteIds)
            }
            if (next.recentIds != current.recentIds) {
                preferences[RECENT_IDS] = encode(next.recentIds)
            }
        }
    }

    private fun preferencesOf(preferences: Preferences): SkillsDockPreferences =
        SkillsDockPreferences(
            favoriteIds = decode(preferences[FAVORITE_IDS]),
            recentIds = decode(preferences[RECENT_IDS]),
        )

    private fun decode(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString(idsSerializer, raw) }
            .getOrDefault(emptyList())
            .map(String::trim)
            .filter(String::isNotEmpty)
            .distinct()
    }

    private fun encode(ids: List<String>): String = json.encodeToString(idsSerializer, ids)
}
