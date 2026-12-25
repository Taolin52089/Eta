/*
 * Eta addition for App Inspector allowlist picker (2026-12-25).
 * Pure Kotlin selection/filter/search model, independent of Android UI so it can be unit tested on JVM.
 */
package io.github.qilaiwing.eta.agent.inspect

import java.util.Locale

internal enum class AppInspectAppFilter {
    ALL,
    USER,
    SYSTEM,
    SELECTED,
}

internal data class AppInspectAppEntry(
    val packageName: String,
    val label: String,
    val isSystem: Boolean,
)

internal object AppInspectAppPickerModel {
    fun normalizeEntries(
        entries: List<AppInspectAppEntry>,
        configuredPackages: Set<String> = emptySet(),
    ): List<AppInspectAppEntry> {
        val byPackage = LinkedHashMap<String, AppInspectAppEntry>()
        for (entry in entries) {
            val pkg = entry.packageName.trim()
            if (pkg.isEmpty()) continue
            val label = entry.label.trim().ifEmpty { pkg }
            val normalized = entry.copy(packageName = pkg, label = label)
            val existing = byPackage[pkg]
            if (existing == null || (existing.label == pkg && label != pkg)) {
                byPackage[pkg] = normalized
            }
        }
        for (raw in configuredPackages) {
            val pkg = raw.trim()
            if (pkg.isEmpty() || pkg in byPackage) continue
            byPackage[pkg] = AppInspectAppEntry(
                packageName = pkg,
                label = pkg,
                isSystem = false,
            )
        }
        return byPackage.values.sortedWith(
            compareBy({ it.label.lowercase(Locale.ROOT) }, { it.packageName }),
        )
    }

    fun matchesQuery(entry: AppInspectAppEntry, query: String): Boolean {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return true
        return entry.label.contains(trimmed, ignoreCase = true) ||
            entry.packageName.contains(trimmed, ignoreCase = true)
    }

    fun filterEntries(
        entries: List<AppInspectAppEntry>,
        query: String,
        filter: AppInspectAppFilter,
        selected: Set<String>,
    ): List<AppInspectAppEntry> = entries.filter { entry ->
        if (!matchesQuery(entry, query)) return@filter false
        when (filter) {
            AppInspectAppFilter.ALL -> true
            AppInspectAppFilter.USER -> !entry.isSystem
            AppInspectAppFilter.SYSTEM -> entry.isSystem
            AppInspectAppFilter.SELECTED -> entry.packageName in selected
        }
    }

    fun toggle(selected: Set<String>, packageName: String): Set<String> =
        if (packageName in selected) selected - packageName else selected + packageName

    fun selectAllVisible(selected: Set<String>, visiblePackages: Collection<String>): Set<String> =
        selected + visiblePackages.filter { it.isNotBlank() }

    fun invertVisible(selected: Set<String>, visiblePackages: Collection<String>): Set<String> {
        if (visiblePackages.isEmpty()) return selected
        val result = selected.toMutableSet()
        for (pkg in visiblePackages) {
            if (pkg.isBlank()) continue
            if (!result.add(pkg)) result.remove(pkg)
        }
        return result
    }

    /** 清空操作只移除当前搜索+筛选可见的应用，隐藏的已选应用保持不变。 */
    fun clearVisible(selected: Set<String>, visiblePackages: Collection<String>): Set<String> =
        selected - visiblePackages.filter { it.isNotBlank() }.toSet()

    /** 确认选择时替换唯一的放行名单。 */
    fun applySelectionToConfig(
        config: AppInspectConfig,
        selected: Set<String>,
    ): AppInspectConfig {
        val cleaned = selected.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        return config.copy(allowedPackages = cleaned)
    }
}
