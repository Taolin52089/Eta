package io.github.qilaiwing.eta.ui.screens.tools

import android.content.Context
import android.graphics.Bitmap
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.AnnotatedString
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.inspect.AppInspectAppEntry
import io.github.qilaiwing.eta.agent.inspect.AppInspectConfig
import io.github.qilaiwing.eta.agent.inspect.AppInspectPreferences
import io.github.qilaiwing.eta.agent.inspect.AppInspectTier
import io.github.qilaiwing.eta.data.model.AppearanceSettings
import io.github.qilaiwing.eta.data.model.AppearanceThemeMode
import io.github.qilaiwing.eta.ui.app.AgentAppTheme
import io.github.qilaiwing.eta.ui.coui.ComposeTestHarness
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "zh-rCN-w411dp-h891dp-xxhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
class AppInspectSettingsUiTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    private val sampleApps = listOf(
        loadedApp("com.demo.alpha", "Alpha 笔记", isSystem = false),
        loadedApp("com.demo.beta", "Beta 阅读", isSystem = false),
        loadedApp("com.android.demo.system", "System Core", isSystem = true),
    )

    @Test
    fun rendersCoreSectionsAndRootGuardPreventsEnabling() {
        val prefs = cleanPrefs()
        ComposeTestHarness().use { h ->
            renderScreen(h, loader = { _, _ -> Result.success(sampleApps) })
            h.pump(frames = 8, settleMs = 200)

            for (res in listOf(
                R.string.app_inspect_settings_title,
                R.string.app_inspect_group_general,
                R.string.app_inspect_enable_title,
                R.string.app_inspect_root_missing_notice,
                R.string.app_inspect_group_tier,
                R.string.app_inspect_tier_standard_title,
                R.string.app_inspect_tier_advanced_title,
                R.string.app_inspect_group_privacy,
                R.string.app_inspect_redact_sensitive_title,
                R.string.app_inspect_allow_secure_title,
                R.string.app_inspect_allowlist_label,
                R.string.app_inspect_list_choose,
            )) {
                val text = context.getString(res)
                assertTrue("Expected '$text' in semantics, got ${h.allTexts}", text in h.allTexts)
            }

            // 未授予 Root 时点击启用开关只弹提示，不写入 enabled=true。
            clickRowContaining(h, context.getString(R.string.app_inspect_enable_title))
            h.pump(frames = 6, settleMs = 100)
            assertFalse(AppInspectConfig.fromPreferences(prefs).enabled)

            // 标准模式下隐私开关禁用（带 Disabled 语义）。
            val switches = switchNodes(h)
            assertTrue("expected switches on page", switches.size >= 3)
            assertTrue("standard mode redact switch should be disabled", switches[1].hasDisabledSemantics())
            assertTrue("standard mode allow-secure switch should be disabled", switches[2].hasDisabledSemantics())
        }
    }

    @Test
    fun advancedModeRiskDialogConfirmAndStandardResetPersistExpectedFlags() {
        val prefs = cleanPrefs()
        ComposeTestHarness().use { h ->
            renderScreen(h, loader = { _, _ -> Result.success(sampleApps) })
            h.pump(frames = 8, settleMs = 200)

            clickRowContaining(h, context.getString(R.string.app_inspect_tier_advanced_title))
            h.pump(frames = 8, settleMs = 200)
            val riskTitle = context.getString(R.string.app_inspect_risk_dialog_title)
            assertTrue("risk dialog should open: ${h.allTexts}", riskTitle in h.allTexts)

            // 取消确认不开启高级模式。
            h.clickByText(context.getString(R.string.action_cancel))
            h.pump(frames = 6)
            h.settle()
            assertFalse(AppInspectConfig.fromPreferences(prefs).advancedRiskAccepted)

            // 再次进入并同意风险确认。
            clickRowContaining(h, context.getString(R.string.app_inspect_tier_advanced_title))
            h.pump(frames = 8, settleMs = 200)
            h.clickByText(context.getString(R.string.app_inspect_risk_dialog_confirm))
            h.pump(frames = 8)
            h.settle()

            val adv = AppInspectConfig.fromPreferences(prefs)
            assertEquals(AppInspectTier.ADVANCED, adv.effectiveTier)
            assertTrue(adv.advancedRiskAccepted)
            assertTrue(context.getString(R.string.app_inspect_advanced_active_notice) in h.allTexts)

            // 高级模式下隐藏敏感字段开关已启用且为开启态，切换后写入 false。
            val redactSwitch = switchNodes(h).getOrNull(1)
            assertNotNull("redact switch should exist after advanced tier active: ${switchNodes(h).size}", redactSwitch)
            assertFalse(redactSwitch!!.hasDisabledSemantics())
            assertEquals(true, h.onClick(redactSwitch))
            h.pump(frames = 6, settleMs = 50)
            assertFalse(AppInspectConfig.fromPreferences(prefs).redactSensitiveFields)

            // 切回标准模式重置高级开关。
            clickRowContaining(h, context.getString(R.string.app_inspect_tier_standard_title))
            h.pump(frames = 6, settleMs = 100)
            val std = AppInspectConfig.fromPreferences(prefs)
            assertEquals(AppInspectTier.STANDARD, std.effectiveTier)
            assertFalse(std.advancedRiskAccepted)
            assertTrue(std.redactSensitiveFields)
        }
    }

    @Test
    fun pickerSheetOpensSearchesTogglesBatchesAndConfirmsOrCancels() {
        val prefs = cleanPrefs()
        prefs.edit()
            .putString(AppInspectPreferences.KEY_ALLOWLIST_PACKAGES_JSON, """["com.demo.alpha"]""")
            .commit()

        ComposeTestHarness().use { h ->
            renderScreen(h, loader = { _, _ -> Result.success(sampleApps) })
            h.pump(frames = 8, settleMs = 200)

            clickInMain(h, context.getString(R.string.app_inspect_list_choose))
            h.pump(frames = 6, settleMs = 100)
            layoutAllWindows(h)
            h.pump(frames = 4)
            val sheetTitle = context.getString(R.string.app_inspect_picker_title)
            assertTrue("sheet title should show", sheetTitle in h.allTexts)
            waitUntil(h) { rowWithLabel(h, "Beta 阅读") != null }
            assertNotNull(rowWithLabel(h, "Alpha 笔记"))
            assertEquals(true, rowWithLabel(h, "Alpha 笔记")!!.isChecked())
            assertEquals(false, rowWithLabel(h, "Beta 阅读")!!.isChecked())

            // 勾选 Beta 行。
            h.onClick(rowWithLabel(h, "Beta 阅读")!!)
            h.pump(frames = 4)
            assertEquals(true, rowWithLabel(h, "Beta 阅读")!!.isChecked())

            // 搜索 Beta 后反选当前仅影响可见结果（Beta 被取消）。
            setSearchQuery(h, "Beta")
            h.pump(frames = 4)
            assertEquals(null, rowWithLabel(h, "Alpha 笔记"))
            assertNotNull(rowWithLabel(h, "Beta 阅读"))

            clickInSheet(h, context.getString(R.string.app_inspect_picker_invert_visible))
            h.pump(frames = 4)
            assertEquals(false, rowWithLabel(h, "Beta 阅读")!!.isChecked())
            clickInSheet(h, context.getString(R.string.app_inspect_picker_select_all_visible))
            h.pump(frames = 4)
            assertEquals(true, rowWithLabel(h, "Beta 阅读")!!.isChecked())

            // 清空当前移除可见 Beta，Alpha 保持勾选（Alpha 计数恢复为 1）。
            clickInSheet(h, context.getString(R.string.app_inspect_picker_clear_selection))
            h.pump(frames = 4)
            assertEquals(false, rowWithLabel(h, "Beta 阅读")!!.isChecked())

            // 清空搜索后确认保存：Alpha 在名单，Beta 不在。
            setSearchQuery(h, "")
            h.pump(frames = 4)
            clickInSheet(h, context.getString(R.string.app_inspect_picker_confirm_count, 1))
            h.pump(frames = 6)
            h.settle()
            assertFalse(sheetTitle in h.allTexts)
            assertEquals(setOf("com.demo.alpha"), AppInspectConfig.fromPreferences(prefs).allowedPackages)

            // 再次打开勾选 Beta 后取消：不修改已保存名单。
            clickInMain(h, context.getString(R.string.app_inspect_list_choose))
            h.pump(frames = 6, settleMs = 100)
            layoutAllWindows(h)
            waitUntil(h) { rowWithLabel(h, "Beta 阅读") != null }
            h.onClick(rowWithLabel(h, "Beta 阅读")!!)
            h.pump(frames = 4)
            assertEquals(true, rowWithLabel(h, "Beta 阅读")!!.isChecked())
            clickInSheet(h, context.getString(R.string.app_inspect_picker_cancel))
            h.pump(frames = 6)
            h.settle()
            assertFalse(sheetTitle in h.allTexts)
            assertEquals(setOf("com.demo.alpha"), AppInspectConfig.fromPreferences(prefs).allowedPackages)

            // 主页放行名单非空后 Clear 按钮可用，点击直接清空名单。
            clickInMain(h, context.getString(R.string.app_inspect_list_clear))
            h.pump(frames = 6, settleMs = 100)
            assertTrue(AppInspectConfig.fromPreferences(prefs).allowedPackages.isEmpty())
        }
    }

    @Test
    fun pickerLoadingFailureAndRetryRecoverWithoutCrashing() {
        cleanPrefs()
        val gate = CompletableDeferred<Unit>()
        val attempts = AtomicInteger(0)
        ComposeTestHarness().use { h ->
            renderScreen(
                h,
                loader = { _, _ ->
                    if (attempts.getAndIncrement() == 0) {
                        gate.await()
                        // 模拟 ROM PackageManager 直接抛异常而非返回 Result.failure。
                        throw SecurityException("simulated package manager failure")
                    }
                    Result.success(sampleApps)
                },
            )
            h.pump(frames = 8, settleMs = 200)
            clickInMain(h, context.getString(R.string.app_inspect_list_choose))
            h.pump(frames = 6, settleMs = 50)

            val loadingText = context.getString(R.string.app_inspect_picker_loading)
            assertTrue("loading state should render: ${sheetTexts(h)}", loadingText in sheetTexts(h))
            gate.complete(Unit)

            val failedText = context.getString(R.string.app_inspect_picker_load_failed)
            waitUntil(h) { failedText in sheetTexts(h) }
            assertTrue(sheetTexts(h).contains(failedText))

            clickInSheet(h, context.getString(R.string.app_inspect_picker_retry))
            h.pump(frames = 4)
            waitUntil(h) { rowWithLabel(h, "Beta 阅读") != null }
            assertNotNull(rowWithLabel(h, "Beta 阅读"))
            assertFalse(failedText in sheetTexts(h))

            clickInSheet(h, context.getString(R.string.app_inspect_picker_cancel))
            h.pump(frames = 6)
            h.settle()
            assertFalse(context.getString(R.string.app_inspect_picker_title) in h.allTexts)
        }
    }

    @Test
    fun darkThemeRendersMainPageAndPickerWithoutIssues() {
        cleanPrefs()
        ComposeTestHarness().use { h ->
            h.setContent {
                AgentAppTheme(
                    appearance = AppearanceSettings(themeMode = AppearanceThemeMode.DARK, monetEnabled = false),
                    provideGlassHost = true,
                ) {
                    AppInspectSettingsScreen(
                        onBack = {},
                        loadInstalledApps = { _, _ -> Result.success(sampleApps) },
                    )
                }
            }
            h.pump(frames = 8, settleMs = 200)
            assertTrue(context.getString(R.string.app_inspect_settings_title) in h.allTexts)
            clickInMain(h, context.getString(R.string.app_inspect_list_choose))
            h.pump(frames = 6, settleMs = 100)
            layoutAllWindows(h)
            waitUntil(h) { rowWithLabel(h, "Beta 阅读") != null }
            assertNotNull(rowWithLabel(h, "Alpha 笔记"))
        }
    }

    private fun renderScreen(
        h: ComposeTestHarness,
        loader: suspend (Context, Set<String>) -> Result<List<AppInspectLoadedApp>>,
    ) {
        h.setContent {
            AgentAppTheme(
                appearance = AppearanceSettings(
                    themeMode = AppearanceThemeMode.LIGHT,
                    monetEnabled = false,
                ),
                provideGlassHost = true,
            ) {
                AppInspectSettingsScreen(onBack = {}, loadInstalledApps = loader)
            }
        }
    }

    private fun cleanPrefs() = AppInspectPreferences.preferences(context).apply {
        edit().clear().commit()
    }

    private fun waitUntil(h: ComposeTestHarness, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 8_000L
        while (System.currentTimeMillis() < deadline) {
            h.pump(frames = 3, settleMs = 80)
            layoutAllWindows(h)
            h.pump(frames = 3, settleMs = 40)
            layoutAllWindows(h)
            if (condition()) return
            Thread.sleep(60L)
        }
        h.pump(frames = 4, settleMs = 100)
        layoutAllWindows(h)
        assertTrue("Timed out waiting for condition. Sheet texts: ${sheetTexts(h)}", condition())
    }

    /** ComposeTestHarness 只测量 Activity 窗口；补充测量 Dialog 窗口让 LazyColumn 获得真实视口高度。 */
    private fun layoutAllWindows(h: ComposeTestHarness) {
        val widthSpec = View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY)
        val heightSpec = View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY)
        for (dialog in h.shownDialogs()) {
            val decor = dialog.window?.decorView ?: continue
            forceLayoutTree(decor)
            decor.measure(widthSpec, heightSpec)
            decor.layout(0, 0, 1080, 2400)
        }
    }

    private fun forceLayoutTree(view: View) {
        view.forceLayout()
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) forceLayoutTree(view.getChildAt(index))
        }
    }

    private fun clickRowContaining(h: ComposeTestHarness, text: String) {
        val node = h.allNodes.firstOrNull { n ->
            n.config.contains(SemanticsActions.OnClick) &&
                n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == text }
        } ?: error("Expected clickable row with text '$text', got ${h.allTexts}")
        assertEquals(true, h.onClick(node))
    }

    private fun clickInMain(h: ComposeTestHarness, text: String) {
        val node = mainNodes(h).firstOrNull { n ->
            n.config.contains(SemanticsActions.OnClick) &&
                n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == text }
        } ?: error("Expected main page clickable node '$text'")
        assertEquals(true, h.onClick(node))
    }

    private fun clickInSheet(h: ComposeTestHarness, text: String) {
        val node = sheetNodes(h).firstOrNull { n ->
            n.config.contains(SemanticsActions.OnClick) &&
                n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == text }
        } ?: error("Expected sheet clickable node '$text', got ${sheetTexts(h)}")
        assertEquals(true, h.onClick(node))
    }

    private fun rowWithLabel(h: ComposeTestHarness, label: String): SemanticsNode? =
        sheetNodes(h).firstOrNull { node ->
            (node.config.getOrNull(SemanticsProperties.Role) == Role.Checkbox ||
                node.config.contains(SemanticsProperties.ToggleableState)) &&
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label }
        }

    private fun sheetTexts(h: ComposeTestHarness): List<String> = sheetNodes(h).flatMap { node ->
        node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
            node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
    }

    private fun switchNodes(h: ComposeTestHarness): List<SemanticsNode> =
        mainNodes(h).filter { node ->
            node.config.contains(SemanticsProperties.ToggleableState) &&
                (node.config.contains(SemanticsActions.OnClick) || node.hasDisabledSemantics())
        }.sortedBy { it.boundsInRoot.top }
            .distinctBy { "${it.boundsInRoot.top},${it.boundsInRoot.left},${it.config.getOrNull(SemanticsProperties.ToggleableState)}" }

    private fun SemanticsNode.isChecked(): Boolean =
        config.getOrNull(SemanticsProperties.ToggleableState) == ToggleableState.On

    private fun SemanticsNode.hasDisabledSemantics(): Boolean =
        config.contains(SemanticsProperties.Disabled)

    private fun setSearchQuery(h: ComposeTestHarness, query: String) {
        fun findInput(): SemanticsNode? = sheetNodes(h).firstOrNull { node ->
            node.config.contains(SemanticsActions.SetText)
        }
        if (findInput() == null) {
            val hint = context.getString(R.string.app_inspect_picker_search_hint)
            val expand = sheetNodes(h).firstOrNull { node ->
                node.config.contains(SemanticsActions.OnClick) &&
                    (node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == hint } ||
                        node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it == hint })
            } ?: error("Expected collapsed search bar to expand, texts=${sheetTexts(h)}")
            assertEquals(true, h.onClick(expand))
            h.pump(frames = 4, settleMs = 50)
            layoutAllWindows(h)
            h.pump(frames = 3)
        }
        val input = findInput() ?: error("Expected editable search input with SetText semantics, texts=${sheetTexts(h)}")
        val setText = input.config.getOrNull(SemanticsActions.SetText)?.action
        assertNotNull(setText)
        assertEquals(true, setText!!.invoke(AnnotatedString(query)))
    }

    private fun mainNodes(h: ComposeTestHarness): List<SemanticsNode> {
        val result = mutableListOf<SemanticsNode>()
        visitSemanticsViews(h.activity.window.decorView, result)
        return result
    }

    private fun sheetNodes(h: ComposeTestHarness): List<SemanticsNode> {
        val dialog = h.latestDialog() ?: return emptyList()
        val root = dialog.window?.decorView ?: return emptyList()
        val result = mutableListOf<SemanticsNode>()
        visitSemanticsViews(root, result)
        return result
    }

    private fun visitSemanticsViews(view: View, out: MutableList<SemanticsNode>) {
        if (view is AbstractComposeView) {
            val child = view.getChildAt(0)
            if (child != null) {
                try {
                    val owner = child.javaClass.getMethod("getSemanticsOwner").invoke(child)
                    val rootNode = owner.javaClass.getMethod("getRootSemanticsNode").invoke(owner) as SemanticsNode
                    fun collect(node: SemanticsNode) {
                        out += node
                        node.children.forEach(::collect)
                    }
                    collect(rootNode)
                } catch (_: Throwable) {
                    // 跳过尚未完成布局的 Compose 子树。
                }
            }
        }
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) visitSemanticsViews(view.getChildAt(index), out)
        }
    }

    private fun loadedApp(pkg: String, label: String, isSystem: Boolean): AppInspectLoadedApp {
        val bitmap = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.Blue.toArgb())
        return AppInspectLoadedApp(
            entry = AppInspectAppEntry(
                packageName = pkg,
                label = label,
                isSystem = isSystem,
            ),
            icon = bitmap,
        )
    }
}
