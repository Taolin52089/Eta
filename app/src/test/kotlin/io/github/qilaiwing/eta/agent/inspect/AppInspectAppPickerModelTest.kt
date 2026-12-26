package io.github.qilaiwing.eta.agent.inspect

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppInspectAppPickerModelTest {
    private val entries = listOf(
        AppInspectAppEntry("com.example.bank", "Example Bank", isSystem = false),
        AppInspectAppEntry("com.android.settings", "Settings", isSystem = true),
        AppInspectAppEntry("com.example.chat", "Chat App", isSystem = false),
        AppInspectAppEntry("com.android.camera", "Camera", isSystem = true),
    )

    @Test
    fun normalizeAddsConfiguredPackagesMissingFromInstalledListAndSorts() {
        val normalized = AppInspectAppPickerModel.normalizeEntries(
            entries = listOf(
                AppInspectAppEntry("com.example.chat", "Chat App", isSystem = false),
                AppInspectAppEntry("com.example.bank", "Example Bank", isSystem = false),
            ),
            configuredPackages = setOf("com.legacy.saved", "com.example.bank"),
        )
        val names = normalized.map { it.label }
        assertEquals(listOf("Chat App", "com.legacy.saved", "Example Bank"), names)
        val legacy = normalized.single { it.packageName == "com.legacy.saved" }
        assertEquals("com.legacy.saved", legacy.label)
        assertFalse(legacy.isSystem)
        assertEquals("Example Bank", normalized.single { it.packageName == "com.example.bank" }.label)
    }

    @Test
    fun searchMatchesNameOrPackageCaseInsensitivelyAndIgnoresBlankQuery() {
        assertEquals(entries, AppInspectAppPickerModel.filterEntries(entries, "", AppInspectAppFilter.ALL, emptySet()))
        assertEquals(entries, AppInspectAppPickerModel.filterEntries(entries, "   ", AppInspectAppFilter.ALL, emptySet()))
        val byName = AppInspectAppPickerModel.filterEntries(entries, "cHaT", AppInspectAppFilter.ALL, emptySet())
        assertEquals(listOf("com.example.chat"), byName.map { it.packageName })
        val byPackage = AppInspectAppPickerModel.filterEntries(entries, "ANDROID.SET", AppInspectAppFilter.ALL, emptySet())
        assertEquals(listOf("com.android.settings"), byPackage.map { it.packageName })
        assertTrue(AppInspectAppPickerModel.filterEntries(entries, "missing", AppInspectAppFilter.ALL, emptySet()).isEmpty())
    }

    @Test
    fun filtersCoverAllUserSystemAndSelected() {
        assertEquals(
            entries,
            AppInspectAppPickerModel.filterEntries(entries, "", AppInspectAppFilter.ALL, emptySet()),
        )
        assertEquals(
            listOf("com.example.bank", "com.example.chat"),
            AppInspectAppPickerModel.filterEntries(entries, "", AppInspectAppFilter.USER, emptySet())
                .map { it.packageName },
        )
        assertEquals(
            listOf("com.android.settings", "com.android.camera"),
            AppInspectAppPickerModel.filterEntries(entries, "", AppInspectAppFilter.SYSTEM, emptySet())
                .map { it.packageName },
        )
        val selected = setOf("com.example.chat", "com.android.camera")
        assertEquals(
            listOf("com.example.chat", "com.android.camera"),
            AppInspectAppPickerModel.filterEntries(entries, "", AppInspectAppFilter.SELECTED, selected)
                .map { it.packageName },
        )
        // 搜索与过滤叠加，只返回同时满足两者的应用。
        assertEquals(
            emptyList<String>(),
            AppInspectAppPickerModel.filterEntries(entries, "camera", AppInspectAppFilter.USER, emptySet())
                .map { it.packageName },
        )
        assertEquals(
            listOf("com.example.chat"),
            AppInspectAppPickerModel.filterEntries(entries, "chat", AppInspectAppFilter.SELECTED, selected)
                .map { it.packageName },
        )
    }

    @Test
    fun selectAllInvertAndClearVisibleOnlyOperateOnVisiblePackages() {
        val existing = setOf("com.example.bank", "com.other.kept")
        val visible = listOf("com.example.chat", "com.android.settings", "com.example.bank")
        val selectedAll = AppInspectAppPickerModel.selectAllVisible(existing, visible)
        assertEquals(
            setOf("com.example.bank", "com.other.kept", "com.example.chat", "com.android.settings"),
            selectedAll,
        )
        val inverted = AppInspectAppPickerModel.invertVisible(existing, visible)
        assertEquals(setOf("com.other.kept", "com.example.chat", "com.android.settings"), inverted)
        // 对不可见应用不产生影响。
        assertTrue("com.other.kept" in inverted)
        assertFalse("com.example.bank" in inverted)
        // 清空只移除当前可见的已选应用，隐藏的已选应用保留。
        assertEquals(
            setOf("com.other.kept"),
            AppInspectAppPickerModel.clearVisible(existing, visible),
        )
        assertEquals(existing, AppInspectAppPickerModel.clearVisible(existing, emptyList()))
        assertEquals(existing, AppInspectAppPickerModel.invertVisible(existing, emptyList()))
        assertEquals(setOf("a", "b"), AppInspectAppPickerModel.toggle(setOf("a"), "b"))
        assertEquals(setOf("a"), AppInspectAppPickerModel.toggle(setOf("a", "b"), "b"))
    }

    @Test
    fun batchOperationsCombineWithSearchAndFilterCorrectly() {
        val selected = setOf("com.example.bank")
        // 筛选用户应用 + 搜索 "chat" 只可见 Chat App。
        val visible = AppInspectAppPickerModel.filterEntries(
            entries,
            query = "chat",
            filter = AppInspectAppFilter.USER,
            selected = selected,
        ).map { it.packageName }
        assertEquals(listOf("com.example.chat"), visible)
        val afterSelectAll = AppInspectAppPickerModel.selectAllVisible(selected, visible)
        assertEquals(setOf("com.example.bank", "com.example.chat"), afterSelectAll)
        val afterInvert = AppInspectAppPickerModel.invertVisible(afterSelectAll, visible)
        assertEquals(setOf("com.example.bank"), afterInvert)
        val afterClear = AppInspectAppPickerModel.clearVisible(
            setOf("com.example.bank", "com.example.chat"),
            visible,
        )
        assertEquals(setOf("com.example.bank"), afterClear)

        // 系统应用筛选：全选当前只增加系统应用。
        val systemVisible = AppInspectAppPickerModel.filterEntries(
            entries,
            query = "",
            filter = AppInspectAppFilter.SYSTEM,
            selected = emptySet(),
        ).map { it.packageName }
        assertEquals(
            setOf("com.android.settings", "com.android.camera"),
            AppInspectAppPickerModel.selectAllVisible(emptySet(), systemVisible),
        )
        // 已选筛选：反选当前只翻转已选应用。
        val selectedVisible = AppInspectAppPickerModel.filterEntries(
            entries,
            query = "",
            filter = AppInspectAppFilter.SELECTED,
            selected = setOf("com.example.chat"),
        ).map { it.packageName }
        assertEquals(listOf("com.example.chat"), selectedVisible)
        assertEquals(
            setOf("com.example.bank"),
            AppInspectAppPickerModel.invertVisible(setOf("com.example.chat", "com.example.bank"), selectedVisible),
        )
    }

    @Test
    fun confirmationOnlyReplacesAllowlist() {
        val base = AppInspectConfig(
            enabled = true,
            tier = AppInspectTier.STANDARD,
            advancedRiskAccepted = false,
            allowSecureWindow = false,
            redactSensitiveFields = true,
            allowedPackages = setOf("com.old.allowed"),
        )
        val updated = AppInspectAppPickerModel.applySelectionToConfig(
            base,
            setOf(" com.example.chat ", "com.example.bank", ""),
        )
        assertEquals(setOf("com.example.chat", "com.example.bank"), updated.allowedPackages)
        assertEquals(base.copy(allowedPackages = setOf("com.example.chat", "com.example.bank")), updated)

        // 确认清空同样只落到放行名单。
        val cleared = AppInspectAppPickerModel.applySelectionToConfig(updated, emptySet())
        assertEquals(emptySet<String>(), cleared.allowedPackages)
        assertEquals(updated.copy(allowedPackages = emptySet()), cleared)

        // 高级模式配置同样只修改放行名单，不影响模式/隐私选项。
        val advanced = base.copy(tier = AppInspectTier.ADVANCED, advancedRiskAccepted = true)
        val advancedUpdated = AppInspectAppPickerModel.applySelectionToConfig(advanced, setOf("com.icbc"))
        assertEquals(setOf("com.icbc"), advancedUpdated.allowedPackages)
        assertEquals(AppInspectTier.ADVANCED, advancedUpdated.effectiveTier)
    }

    @Test
    fun normalizeHandlesBlankLabelsDuplicatesAndBlankConfiguredPackages() {
        val normalized = AppInspectAppPickerModel.normalizeEntries(
            entries = listOf(
                AppInspectAppEntry("  com.dup  ", "com.dup", isSystem = false),
                AppInspectAppEntry("com.dup", "  Real Name  ", isSystem = true),
                AppInspectAppEntry("com.blanklabel", "   ", isSystem = false),
                AppInspectAppEntry("   ", "Blank package", isSystem = false),
            ),
            configuredPackages = setOf(" com.extra ", " ", "com.dup"),
        )
        assertEquals(3, normalized.size)
        assertEquals("Real Name", normalized.single { it.packageName == "com.dup" }.label)
        assertEquals("com.blanklabel", normalized.single { it.packageName == "com.blanklabel" }.label)
        assertEquals("com.extra", normalized.single { it.packageName == "com.extra" }.label)
    }

    @Test
    fun batchOperationsIgnoreBlankVisiblePackageTokens() {
        val selected = setOf("keep")
        val noisyVisible = listOf("a", " ", "", "b")
        assertEquals(setOf("keep", "a", "b"), AppInspectAppPickerModel.selectAllVisible(selected, noisyVisible))
        assertEquals(setOf("keep", "a", "b"), AppInspectAppPickerModel.invertVisible(selected, noisyVisible))
        assertEquals(setOf("keep"), AppInspectAppPickerModel.clearVisible(setOf("keep", "a"), noisyVisible))
        assertEquals(selected, AppInspectAppPickerModel.selectAllVisible(selected, listOf(" ", "")))
        assertEquals(selected, AppInspectAppPickerModel.invertVisible(selected, listOf(" ")))
    }
}
