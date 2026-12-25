package io.github.qilaiwing.eta.ui.app

import android.content.Context
import android.content.res.Configuration
import io.github.qilaiwing.eta.R
import java.io.File
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppInspectLocaleTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    @Test
    fun appInspectStringsFollowEnglishSimplifiedAndTraditionalLocales() {
        assertEquals("App Inspector", localizedString("en-US", R.string.tool_app_inspect))
        assertEquals("应用透视", localizedString("zh-CN", R.string.tool_app_inspect))
        assertEquals("應用透視", localizedString("zh-TW", R.string.tool_app_inspect))

        assertEquals("App Inspector", localizedString("en-US", R.string.app_inspect_settings_title))
        assertEquals("应用透视", localizedString("zh-CN", R.string.app_inspect_settings_title))
        assertEquals("應用透視", localizedString("zh-TW", R.string.app_inspect_settings_title))

        assertEquals("Off", localizedString("en-US", R.string.app_inspect_status_disabled))
        assertEquals("已关闭", localizedString("zh-CN", R.string.app_inspect_status_disabled))
        assertEquals("已關閉", localizedString("zh-TW", R.string.app_inspect_status_disabled))

        assertEquals("On · Standard mode", localizedString("en-US", R.string.app_inspect_status_enabled_standard))
        assertEquals("已开启 · 标准模式", localizedString("zh-CN", R.string.app_inspect_status_enabled_standard))
        assertEquals("已開啟 · 標準模式", localizedString("zh-TW", R.string.app_inspect_status_enabled_standard))

        assertEquals("On · Advanced mode", localizedString("en-US", R.string.app_inspect_status_enabled_advanced))
        assertEquals("已开启 · 高级模式", localizedString("zh-CN", R.string.app_inspect_status_enabled_advanced))
        assertEquals("已開啟 · 高級模式", localizedString("zh-TW", R.string.app_inspect_status_enabled_advanced))

        assertEquals("Root required", localizedString("en-US", R.string.app_inspect_status_root_required))
        assertEquals("需要 Root", localizedString("zh-CN", R.string.app_inspect_status_root_required))
        assertEquals("需要 Root", localizedString("zh-TW", R.string.app_inspect_status_root_required))

        assertEquals("Mode", localizedString("en-US", R.string.app_inspect_group_tier))
        assertEquals("模式选择", localizedString("zh-CN", R.string.app_inspect_group_tier))
        assertEquals("模式選擇", localizedString("zh-TW", R.string.app_inspect_group_tier))

        assertEquals("Standard mode", localizedString("en-US", R.string.app_inspect_tier_standard_title))
        assertEquals("标准模式", localizedString("zh-CN", R.string.app_inspect_tier_standard_title))
        assertEquals("標準模式", localizedString("zh-TW", R.string.app_inspect_tier_standard_title))
        assertEquals("Advanced mode", localizedString("en-US", R.string.app_inspect_tier_advanced_title))
        assertEquals("高级模式", localizedString("zh-CN", R.string.app_inspect_tier_advanced_title))
        assertEquals("高級模式", localizedString("zh-TW", R.string.app_inspect_tier_advanced_title))

        assertEquals("Turn on Advanced mode?", localizedString("en-US", R.string.app_inspect_risk_dialog_title))
        assertEquals("开启高级模式？", localizedString("zh-CN", R.string.app_inspect_risk_dialog_title))
        assertEquals("開啟高級模式？", localizedString("zh-TW", R.string.app_inspect_risk_dialog_title))

        assertEquals("Agree", localizedString("en-US", R.string.app_inspect_risk_dialog_confirm))
        assertEquals("同意", localizedString("zh-CN", R.string.app_inspect_risk_dialog_confirm))
        assertEquals("同意", localizedString("zh-TW", R.string.app_inspect_risk_dialog_confirm))

        assertEquals("Read current page", localizedString("en-US", R.string.trace_arg_app_inspect_view_tree))
        assertEquals("读取当前页面", localizedString("zh-CN", R.string.trace_arg_app_inspect_view_tree))
        assertEquals("讀取目前頁面", localizedString("zh-TW", R.string.trace_arg_app_inspect_view_tree))

        assertEquals(
            "Found 2 matches",
            localizedFormattedString("en-US", R.string.trace_res_app_inspect_instances, 2),
        )
        assertEquals(
            "已找到 2 个匹配项",
            localizedFormattedString("zh-CN", R.string.trace_res_app_inspect_instances, 2),
        )
        assertEquals(
            "已找到 2 個符合項目",
            localizedFormattedString("zh-TW", R.string.trace_res_app_inspect_instances, 2),
        )

        assertEquals("Allowlist (apps allowed to inspect)", localizedString("en-US", R.string.app_inspect_allowlist_label))
        assertEquals("放行名单（允许透视的应用）", localizedString("zh-CN", R.string.app_inspect_allowlist_label))
        assertEquals("放行名單（允許透視的應用程式）", localizedString("zh-TW", R.string.app_inspect_allowlist_label))
        assertEquals(
            "All apps are blocked by default. Only apps on the allowlist can be inspected.",
            localizedString("en-US", R.string.app_inspect_allowlist_summary),
        )
        assertEquals(
            "默认禁止所有应用，只有加入放行名单的应用才可以透视。",
            localizedString("zh-CN", R.string.app_inspect_allowlist_summary),
        )
        assertEquals(
            "預設禁止所有應用程式，只有加入放行名單的應用程式才可以透視。",
            localizedString("zh-TW", R.string.app_inspect_allowlist_summary),
        )
        assertEquals(
            "Allowlist is empty. No apps will be inspected.",
            localizedString("en-US", R.string.app_inspect_allowlist_empty_warning),
        )
        assertEquals(
            "放行名单为空，当前不会透视任何应用。",
            localizedString("zh-CN", R.string.app_inspect_allowlist_empty_warning),
        )
        assertEquals(
            "放行名單為空，目前不會透視任何應用程式。",
            localizedString("zh-TW", R.string.app_inspect_allowlist_empty_warning),
        )

        assertEquals("Choose allowed apps", localizedString("en-US", R.string.app_inspect_picker_title))
        assertEquals("选择放行应用", localizedString("zh-CN", R.string.app_inspect_picker_title))
        assertEquals("選擇放行應用", localizedString("zh-TW", R.string.app_inspect_picker_title))
        assertEquals(
            "Select apps allowed to be inspected (all others are blocked by default)",
            localizedString("en-US", R.string.app_inspect_picker_desc),
        )
        assertEquals(
            "勾选允许透视的应用（默认全部禁止）",
            localizedString("zh-CN", R.string.app_inspect_picker_desc),
        )
        assertEquals(
            "勾選允許透視的應用程式（預設全部禁止）",
            localizedString("zh-TW", R.string.app_inspect_picker_desc),
        )
        assertEquals("More actions", localizedString("en-US", R.string.app_inspect_picker_actions_button))
        assertEquals("更多操作", localizedString("zh-CN", R.string.app_inspect_picker_actions_button))
        assertEquals("更多操作", localizedString("zh-TW", R.string.app_inspect_picker_actions_button))
        assertEquals("Select visible", localizedString("en-US", R.string.app_inspect_picker_select_all_visible))
        assertEquals("全选当前", localizedString("zh-CN", R.string.app_inspect_picker_select_all_visible))
        assertEquals("全選目前", localizedString("zh-TW", R.string.app_inspect_picker_select_all_visible))
        assertEquals("Invert visible", localizedString("en-US", R.string.app_inspect_picker_invert_visible))
        assertEquals("反选当前", localizedString("zh-CN", R.string.app_inspect_picker_invert_visible))
        assertEquals("反選目前", localizedString("zh-TW", R.string.app_inspect_picker_invert_visible))
        assertEquals("Clear", localizedString("en-US", R.string.app_inspect_picker_clear_selection))
        assertEquals("清空", localizedString("zh-CN", R.string.app_inspect_picker_clear_selection))
        assertEquals("清空", localizedString("zh-TW", R.string.app_inspect_picker_clear_selection))
        assertEquals("Confirm (3)", localizedFormattedString("en-US", R.string.app_inspect_picker_confirm_count, 3))
        assertEquals("确认（3）", localizedFormattedString("zh-CN", R.string.app_inspect_picker_confirm_count, 3))
        assertEquals("確認（3）", localizedFormattedString("zh-TW", R.string.app_inspect_picker_confirm_count, 3))

        assertEquals("Allow secure windows", localizedString("en-US", R.string.app_inspect_allow_secure_title))
        assertEquals("允许读取安全窗口", localizedString("zh-CN", R.string.app_inspect_allow_secure_title))
        assertEquals("允許讀取安全視窗", localizedString("zh-TW", R.string.app_inspect_allow_secure_title))
        assertEquals("Reader ready", localizedString("en-US", R.string.app_inspect_engine_ready))
        assertEquals("读取组件已就绪", localizedString("zh-CN", R.string.app_inspect_engine_ready))
        assertEquals("讀取元件已就緒", localizedString("zh-TW", R.string.app_inspect_engine_ready))
        assertEquals("Reader missing", localizedString("en-US", R.string.app_inspect_engine_missing))
        assertEquals("读取组件缺失", localizedString("zh-CN", R.string.app_inspect_engine_missing))
        assertEquals("讀取元件缺失", localizedString("zh-TW", R.string.app_inspect_engine_missing))
        assertEquals("Compatibility check ready", localizedString("en-US", R.string.app_inspect_calibration_cached))
        assertEquals("兼容性检查已就绪", localizedString("zh-CN", R.string.app_inspect_calibration_cached))
        assertEquals("相容性檢查已就緒", localizedString("zh-TW", R.string.app_inspect_calibration_cached))
        assertEquals("Check passed. Ready to use.", localizedString("en-US", R.string.app_inspect_calibration_success))
        assertEquals("检查通过，可以正常使用", localizedString("zh-CN", R.string.app_inspect_calibration_success))
        assertEquals("檢查通過，可以正常使用", localizedString("zh-TW", R.string.app_inspect_calibration_success))
        assertEquals(
            "Check failed: E1: bad",
            localizedFormattedString("en-US", R.string.app_inspect_calibration_failed, "E1: bad"),
        )
        assertEquals(
            "检查未通过：E1: bad",
            localizedFormattedString("zh-CN", R.string.app_inspect_calibration_failed, "E1: bad"),
        )
        assertEquals(
            "檢查未通過：E1: bad",
            localizedFormattedString("zh-TW", R.string.app_inspect_calibration_failed, "E1: bad"),
        )

        for (locale in listOf("en-US", "zh-CN", "zh-TW")) {
            val footer = localizedString(locale, R.string.app_inspect_privacy_footer)
            assertTrue(footer.contains("Password") || footer.contains("密码") || footer.contains("密碼"))
            assertTrue(footer.contains("Standard") || footer.contains("标准") || footer.contains("標準"))
            val secureTitle = localizedString(locale, R.string.app_inspect_allow_secure_title)
            assertFalse(secureTitle.contains("FLAG_SECURE"))
            assertTrue(localizedString(locale, R.string.app_inspect_allow_secure_summary_std).contains("FLAG_SECURE"))
            assertTrue(localizedString(locale, R.string.app_inspect_allow_secure_summary_adv).contains("FLAG_SECURE"))
            val toolDescription = localizedString(locale, R.string.tool_app_inspect_description)
            assertTrue(
                toolDescription.contains("allowlist", ignoreCase = true) ||
                    toolDescription.contains("放行名单") ||
                    toolDescription.contains("放行名單"),
            )
        }
    }

    @Test
    fun threeLocaleStringFilesShareExactKeySetAndAllValuesAreNonBlank() {
        val resDir = listOf(File("src/main/res"), File("app/src/main/res")).firstOrNull { it.isDirectory }
            ?: error("Cannot locate app res directory from ${File(".").absolutePath}")
        val files = resDir.walkTopDown().filter { it.isFile && it.name == "strings_app_inspect.xml" }.toList()
        assertEquals(3, files.size)
        val keySets = files.map { file ->
            val raw = file.readText(Charsets.UTF_8)
            val matches = Regex("""<string name="([^"]+)">(.*?)</string>""", RegexOption.DOT_MATCHES_ALL)
                .findAll(raw).toList()
            assertEquals("${file.path} key count", 77, matches.size)
            matches.forEach { match ->
                val body = match.groupValues[2]
                assertTrue("${file.path}:${match.groupValues[1]} is blank", body.isNotBlank())
            }
            assertFalse("${file.path} still mentions old Chinese tier wording", raw.contains("档位") || raw.contains("标准档") || raw.contains("高级档"))
            assertFalse("${file.path} still mentions old Chinese title", raw.contains("应用运行时透视") || raw.contains("應用程式執行時透視"))
            assertFalse("${file.path} still mentions old English title", raw.contains("App Runtime Inspect"))
            assertFalse("${file.path} still mentions calibration wording", raw.contains("校准") || raw.contains("校準"))
            assertFalse(
                "${file.path} still mentions blacklist wording",
                raw.contains("黑名单") || raw.contains("黑名單") || raw.contains("blacklist", ignoreCase = true),
            )
            assertFalse(
                "${file.path} still mentions whitelist wording",
                raw.contains("白名单") || raw.contains("白名單") || raw.contains("whitelist", ignoreCase = true),
            )
            assertFalse(
                "${file.path} still mentions built-in protected wording",
                raw.contains("内置保护") ||
                    raw.contains("內建保護") ||
                    raw.contains("Built-in protected") ||
                    raw.contains("protected apps") ||
                    raw.contains("受保护应用") ||
                    raw.contains("受保護應用程式"),
            )
            assertFalse(
                "${file.path} still mentions exemption wording",
                raw.contains("豁免") || raw.contains("exempt", ignoreCase = true),
            )
            assertFalse(
                "${file.path} still mentions advanced-only editing wording",
                raw.contains("仅高级模式") ||
                    raw.contains("僅高級模式") ||
                    raw.contains("Advanced mode only") ||
                    raw.contains("only editable in Advanced mode"),
            )
            assertFalse(
                "${file.path} still mentions normal-apps-already-allowed wording",
                raw.contains("普通应用默认") ||
                    raw.contains("一般應用程式預設") ||
                    raw.contains("already allowed by default") ||
                    raw.contains("already work by default"),
            )
            assertTrue(
                "${file.path} must mention allowlist",
                raw.contains("放行名单") || raw.contains("放行名單") || raw.contains("allowlist", ignoreCase = true),
            )
            assertTrue(
                "${file.path} must mention default-deny policy",
                raw.contains("blocked by default") ||
                    raw.contains("默认禁止所有应用") ||
                    raw.contains("預設禁止所有應用程式"),
            )
            matches.map { it.groupValues[1] }.sorted()
        }
        assertEquals(keySets[0], keySets[1])
        assertEquals(keySets[1], keySets[2])
        assertEquals(expectedKeys().sorted(), keySets[0])
        assertFalse("app_inspect_android13_notice" in keySets[0])
        for (removed in listOf(
            "app_inspect_list_selected_count",
            "app_inspect_list_empty",
            "app_inspect_list_more",
        )) {
            assertFalse("unused legacy key $removed", removed in keySets[0])
        }
    }

    private fun expectedKeys(): List<String> = listOf(
        "tool_app_inspect",
        "tool_app_inspect_description",
        "trace_arg_app_inspect_view_tree",
        "trace_arg_app_inspect_extract_list",
        "trace_arg_app_inspect_object",
        "trace_arg_app_inspect_find",
        "trace_res_app_inspect_list",
        "trace_res_app_inspect_tree",
        "trace_res_app_inspect_instances",
        "trace_res_app_inspect_object",
        "app_inspect_settings_title",
        "app_inspect_status_disabled",
        "app_inspect_status_enabled_standard",
        "app_inspect_status_enabled_advanced",
        "app_inspect_status_root_required",
        "app_inspect_group_general",
        "app_inspect_enable_title",
        "app_inspect_enable_summary",
        "app_inspect_root_required_toast",
        "app_inspect_root_missing_notice",
        "app_inspect_root_ready_notice",
        "app_inspect_engine_ready",
        "app_inspect_engine_missing",
        "app_inspect_group_tier",
        "app_inspect_tier_standard_title",
        "app_inspect_tier_standard_summary",
        "app_inspect_tier_advanced_title",
        "app_inspect_tier_advanced_summary",
        "app_inspect_advanced_risk_hint",
        "app_inspect_advanced_active_notice",
        "app_inspect_group_privacy",
        "app_inspect_redact_sensitive_title",
        "app_inspect_redact_sensitive_summary_std",
        "app_inspect_redact_sensitive_summary_adv",
        "app_inspect_allow_secure_title",
        "app_inspect_allow_secure_summary_std",
        "app_inspect_allow_secure_summary_adv",
        "app_inspect_allowlist_label",
        "app_inspect_packages_saved",
        "app_inspect_privacy_footer",
        "app_inspect_privacy_footer_advanced",
        "app_inspect_group_calibration",
        "app_inspect_calibration_cached",
        "app_inspect_calibration_not_run",
        "app_inspect_calibrating",
        "app_inspect_run_calibration",
        "app_inspect_calibration_success",
        "app_inspect_calibration_failed",
        "app_inspect_risk_dialog_title",
        "app_inspect_risk_dialog_summary",
        "app_inspect_risk_dialog_bullets",
        "app_inspect_risk_dialog_confirm",
        "app_inspect_allowlist_summary",
        "app_inspect_allowlist_empty_warning",
        "app_inspect_list_choose",
        "app_inspect_list_clear",
        "app_inspect_picker_title",
        "app_inspect_picker_desc",
        "app_inspect_picker_search_hint",
        "app_inspect_picker_clear_search",
        "app_inspect_picker_filter_all",
        "app_inspect_picker_filter_user",
        "app_inspect_picker_filter_system",
        "app_inspect_picker_filter_selected",
        "app_inspect_picker_actions_button",
        "app_inspect_picker_select_all_visible",
        "app_inspect_picker_invert_visible",
        "app_inspect_picker_clear_selection",
        "app_inspect_picker_selected_count",
        "app_inspect_picker_scope_hint",
        "app_inspect_picker_loading",
        "app_inspect_picker_empty",
        "app_inspect_picker_empty_all",
        "app_inspect_picker_load_failed",
        "app_inspect_picker_retry",
        "app_inspect_picker_confirm_count",
        "app_inspect_picker_cancel",
    )

    @Suppress("DEPRECATION")
    private fun applyLocale(languageTag: String) {
        val resources = context.resources
        val configuration = Configuration(resources.configuration).apply {
            setLocale(Locale.forLanguageTag(languageTag))
        }
        resources.updateConfiguration(configuration, resources.displayMetrics)
    }

    private fun localizedString(languageTag: String, resourceId: Int): String {
        applyLocale(languageTag)
        return context.resources.getString(resourceId)
    }

    private fun localizedFormattedString(languageTag: String, resourceId: Int, vararg formatArgs: Any): String {
        applyLocale(languageTag)
        return context.resources.getString(resourceId, *formatArgs)
    }
}
