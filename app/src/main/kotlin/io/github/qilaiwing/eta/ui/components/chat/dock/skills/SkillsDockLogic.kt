package io.github.qilaiwing.eta.ui.components.chat.dock.skills

import io.github.qilaiwing.eta.ui.model.SkillItemUi

/**
 * 技能快捷箱的纯数据逻辑：过滤、排序、搜索与收藏/最近使用列表维护。
 * 不依赖 Android，便于用 JVM 单测覆盖“已移除/已停用/不存在”等边界。
 */
internal fun dockTextMatchesQuery(text: String, query: String): Boolean {
    val tokens = query.trim().lowercase().split(WHITESPACE).filter(String::isNotEmpty)
    if (tokens.isEmpty()) return true
    val haystack = text.lowercase()
    return tokens.all(haystack::contains)
}

internal fun dockSkillMatchesQuery(skill: SkillItemUi, query: String): Boolean =
    dockTextMatchesQuery(
        listOf(skill.name, skill.id, skill.description).joinToString(" "),
        query,
    )

/**
 * 将实时技能索引解析为快捷箱行：
 * - 全部：只列已安装技能，可调用的排在前面；已停用的保留并标记，已移除的不进入快捷箱。
 * - 收藏：按收藏顺序解析，保留已停用和已移除的技能，让用户知道它为什么不能插入。
 * - 最近：只保留当前仍可调用的技能；停用、移除或已删除的自动隐藏。
 */
internal fun resolveDockSkills(
    skills: List<SkillItemUi>,
    favoriteIds: List<String>,
    recentIds: List<String>,
    filter: SkillsDockFilter,
    query: String,
): List<SkillsDockSkillItem> {
    val byId = LinkedHashMap<String, SkillItemUi>()
    skills.forEach { skill ->
        val existing = byId[skill.id]
        // 同一 id 同时出现已安装与已移除占位时，始终以可用的已安装条目为准。
        if (existing == null || (!existing.installed && skill.installed)) {
            byId[skill.id] = skill
        }
    }
    val favoriteSet = favoriteIds.toHashSet()

    val selected = when (filter) {
        SkillsDockFilter.All -> byId.values
            .filter { it.installed }
            .sortedWith(
                compareBy<SkillItemUi>(
                    { if (it.enabled) 0 else 1 },
                    { it.name.lowercase() },
                    { it.id },
                ),
            )

        SkillsDockFilter.Favorites -> favoriteIds
            .distinct()
            .mapNotNull(byId::get)

        SkillsDockFilter.Recent -> recentIds
            .distinct()
            .mapNotNull(byId::get)
            .filter { it.installed && it.enabled }
    }

    return selected
        .asSequence()
        .filter { dockSkillMatchesQuery(it, query) }
        .map { skill ->
            SkillsDockSkillItem(
                skill = skill,
                favorite = skill.id in favoriteSet,
            )
        }
        .toList()
}

/** 收藏切换：新收藏置顶，取消收藏移除；重复 id 只保留一份。 */
internal fun dockFavoriteIdsAfterToggle(
    current: List<String>,
    skillId: String,
    favorite: Boolean,
): List<String> {
    if (skillId.isBlank()) return current.distinct()
    val rest = current.filterNot { it == skillId }.distinct()
    return if (favorite) listOf(skillId) + rest else rest
}

/** 最近使用：去重后置顶，并限制条数，避免无限增长。 */
internal fun dockRecentIdsAfterUse(
    current: List<String>,
    skillId: String,
    limit: Int = DEFAULT_DOCK_RECENT_LIMIT,
): List<String> {
    if (skillId.isBlank()) return current.distinct()
    val safeLimit = limit.coerceAtLeast(1)
    return (listOf(skillId) + current.filterNot { it == skillId })
        .distinct()
        .take(safeLimit)
}

internal const val DEFAULT_DOCK_RECENT_LIMIT = 8
internal const val MAX_DOCK_FAVORITES = 100

private val WHITESPACE = Regex("\\s+")
