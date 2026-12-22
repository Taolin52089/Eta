package io.github.qilaiwing.eta.ui.components.chat.dock.skills

import androidx.compose.runtime.Immutable
import io.github.qilaiwing.eta.ui.model.SkillItemUi

/** 技能快捷箱内的三个视图：全部（含快捷工具）、收藏、最近使用。 */
internal enum class SkillsDockFilter {
    All,
    Favorites,
    Recent,
}

/**
 * 快捷工具只负责插入一段可继续编辑的提示词，不直接调用工具。
 * 提示词明确写出 Eta 已注册的真实工具名，避免模型凭空猜测能力。
 */
internal enum class SkillsDockShortcut {
    Image,
    Document,
    Web,
}

/**
 * 收藏/最近使用的持久化快照；只存技能 id，展示时再与实时索引对齐。
 * 已删除技能的 id 不自动清理，避免在扫描未完成时误删收藏；找不到的 id 在渲染时直接忽略。
 */
@Immutable
internal data class SkillsDockPreferences(
    val favoriteIds: List<String> = emptyList(),
    val recentIds: List<String> = emptyList(),
)

/** 一行技能在快捷箱中的实时可用状态。 */
@Immutable
internal data class SkillsDockSkillItem(
    val skill: SkillItemUi,
    val favorite: Boolean,
) {
    val callable: Boolean get() = skill.installed && skill.enabled
    val disabled: Boolean get() = skill.installed && !skill.enabled
    val removed: Boolean get() = !skill.installed
}

/** 快捷工具在界面上的本地化投影。 */
@Immutable
internal data class SkillsDockShortcutPresentation(
    val shortcut: SkillsDockShortcut,
    val title: String,
    val summary: String,
    val prompt: String,
)
