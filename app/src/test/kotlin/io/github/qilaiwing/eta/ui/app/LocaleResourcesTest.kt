package io.github.qilaiwing.eta.ui.app

import android.content.Context
import android.content.res.Configuration
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.core.AppStrings
import io.github.qilaiwing.eta.data.provider.BuiltinProviders
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import io.github.qilaiwing.eta.ui.state.description

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LocaleResourcesTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    @After
    fun tearDown() {
        AppStrings.resetForTest()
    }

    @Test
    fun supportedLocalesSelectExpectedResourcesAndOthersFallBackToEnglish() {
        assertEquals("Settings", localizedString("en-US", R.string.route_settings))
        assertEquals("设置", localizedString("zh-CN", R.string.route_settings))
        assertEquals("设置", localizedString("zh-SG", R.string.route_settings))
        assertEquals("設定", localizedString("zh-TW", R.string.route_settings))
        assertEquals("設定", localizedString("zh-HK", R.string.route_settings))
        assertEquals("昨日", localizedString("zh-TW", R.string.time_yesterday))
        assertEquals("Settings", localizedString("fr-FR", R.string.route_settings))
        assertEquals("Appearance & theme", localizedString("en-US", R.string.appearance_title))
        assertEquals("外观与主题", localizedString("zh-CN", R.string.appearance_title))
        assertEquals("外觀與主題", localizedString("zh-TW", R.string.appearance_title))
        assertEquals("Appearance & theme", localizedString("fr-FR", R.string.appearance_title))
        assertEquals("1 model", localizedQuantity("en-US", R.plurals.provider_models_count, 1))
        assertEquals("2 models", localizedQuantity("en-US", R.plurals.provider_models_count, 2))
        assertEquals("Loading image...", localizedString("en-US", R.string.rich_image_loading))
        assertEquals("正在加载图片...", localizedString("zh-CN", R.string.rich_image_loading))
        assertEquals("正在載入圖片...", localizedString("zh-TW", R.string.rich_image_loading))
    }

    @Test
    fun conversationDisplayStringsFollowLocale() {
        assertEquals("Conversation Display", localizedString("en-US", R.string.appearance_group_conversation))
        assertEquals("会话显示", localizedString("zh-CN", R.string.appearance_group_conversation))
        assertEquals("對話顯示", localizedString("zh-TW", R.string.appearance_group_conversation))
        assertEquals("Conversation Display", localizedString("fr-FR", R.string.appearance_group_conversation))
        assertEquals("Reply Bubbles", localizedString("en-US", R.string.appearance_assistant_bubble))
        assertEquals("回复气泡", localizedString("zh-CN", R.string.appearance_assistant_bubble))
        assertEquals("回覆氣泡", localizedString("zh-TW", R.string.appearance_assistant_bubble))
        assertEquals(
            "Show a bubble background for assistant replies",
            localizedString("en-US", R.string.appearance_assistant_bubble_summary),
        )
        assertEquals(
            "为助手回复显示气泡背景",
            localizedString("zh-CN", R.string.appearance_assistant_bubble_summary),
        )
        assertEquals(
            "為助手回覆顯示氣泡背景",
            localizedString("zh-TW", R.string.appearance_assistant_bubble_summary),
        )
        assertEquals("Show Thinking Process", localizedString("en-US", R.string.appearance_thinking_process))
        assertEquals("显示思考过程", localizedString("zh-CN", R.string.appearance_thinking_process))
        assertEquals("顯示思考過程", localizedString("zh-TW", R.string.appearance_thinking_process))
        assertEquals(
            "Show the model’s thinking in the work process",
            localizedString("en-US", R.string.appearance_thinking_process_summary),
        )
        assertEquals(
            "在工作过程中显示模型的思考内容",
            localizedString("zh-CN", R.string.appearance_thinking_process_summary),
        )
        assertEquals(
            "在工作過程中顯示模型的思考內容",
            localizedString("zh-TW", R.string.appearance_thinking_process_summary),
        )
    }

    @Test
    fun newChatPromptUsesCialloGreetingAcrossLocales() {
        val expected = "𝑪𝒊𝒂𝒍𝒍𝒐～(∠・ω< )⌒☆"
        for (locale in listOf("en-US", "zh-CN", "zh-TW", "fr-FR")) {
            assertEquals(expected, localizedString(locale, R.string.ui_how_can_i_help_you_e75391))
        }
    }

    @Test
    fun conversationTimeSectionStringsFollowLocale() {
        assertEquals("Today", localizedString("en-US", R.string.conversation_section_today))
        assertEquals("Yesterday", localizedString("en-US", R.string.conversation_section_yesterday))
        assertEquals("Last 7 days", localizedString("en-US", R.string.conversation_section_last_7_days))
        assertEquals("Earlier", localizedString("en-US", R.string.conversation_section_earlier))

        assertEquals("今天", localizedString("zh-CN", R.string.conversation_section_today))
        assertEquals("昨天", localizedString("zh-CN", R.string.conversation_section_yesterday))
        assertEquals("近7天", localizedString("zh-CN", R.string.conversation_section_last_7_days))
        assertEquals("更早", localizedString("zh-CN", R.string.conversation_section_earlier))

        assertEquals("今天", localizedString("zh-TW", R.string.conversation_section_today))
        assertEquals("昨天", localizedString("zh-TW", R.string.conversation_section_yesterday))
        assertEquals("近7天", localizedString("zh-TW", R.string.conversation_section_last_7_days))
        assertEquals("更早", localizedString("zh-TW", R.string.conversation_section_earlier))

        assertEquals("Today", localizedString("fr-FR", R.string.conversation_section_today))
        assertEquals("Yesterday", localizedString("fr-FR", R.string.conversation_section_yesterday))
        assertEquals("Last 7 days", localizedString("fr-FR", R.string.conversation_section_last_7_days))
        assertEquals("Earlier", localizedString("fr-FR", R.string.conversation_section_earlier))
    }

    @Test
    fun richMermaidStringsFollowLocale() {
        assertEquals("Mermaid Diagram", localizedString("en-US", R.string.rich_mermaid_preview_title))
        assertEquals("Mermaid 图表", localizedString("zh-CN", R.string.rich_mermaid_preview_title))
        assertEquals("Mermaid 圖表", localizedString("zh-TW", R.string.rich_mermaid_preview_title))
        assertEquals("Generating diagram...", localizedString("en-US", R.string.rich_mermaid_streaming))
        assertEquals("正在生成图表...", localizedString("zh-CN", R.string.rich_mermaid_streaming))
        assertEquals("正在產生圖表...", localizedString("zh-TW", R.string.rich_mermaid_streaming))
        assertEquals("Rendering diagram...", localizedString("en-US", R.string.rich_mermaid_rendering))
        assertEquals("正在渲染图表...", localizedString("zh-CN", R.string.rich_mermaid_rendering))
        assertEquals("正在算繪圖表...", localizedString("zh-TW", R.string.rich_mermaid_rendering))
        assertEquals("Failed to render diagram", localizedString("en-US", R.string.rich_mermaid_render_failed))
        assertEquals("图表渲染失败", localizedString("zh-CN", R.string.rich_mermaid_render_failed))
        assertEquals("圖表算繪失敗", localizedString("zh-TW", R.string.rich_mermaid_render_failed))
        assertEquals("View source", localizedString("en-US", R.string.rich_mermaid_view_source))
        assertEquals("查看源码", localizedString("zh-CN", R.string.rich_mermaid_view_source))
        assertEquals("檢視原始碼", localizedString("zh-TW", R.string.rich_mermaid_view_source))
    }

    @Test
    fun richDocumentStringsFollowLocale() {
        assertEquals("Read mode", localizedString("en-US", R.string.rich_doc_mode_read))
        assertEquals("阅读模式", localizedString("zh-CN", R.string.rich_doc_mode_read))
        assertEquals("閱讀模式", localizedString("zh-TW", R.string.rich_doc_mode_read))
        applyLocale("en-US")
        assertEquals("12 chars", context.getString(R.string.rich_doc_char_count, 12))
        applyLocale("zh-CN")
        assertEquals("12 字", context.getString(R.string.rich_doc_char_count, 12))
        applyLocale("zh-TW")
        assertEquals("12 字", context.getString(R.string.rich_doc_char_count, 12))
    }

    @Test
    fun supplementalUiResourcesFollowLocaleWhileTechnicalTermsStayEnglish() {
        assertEquals("Current device", localizedString("en-US", R.string.capability_current_device))
        assertEquals("当前设备", localizedString("zh-CN", R.string.capability_current_device))
        assertEquals("目前裝置", localizedString("zh-TW", R.string.capability_current_device))
        assertEquals("Current device", localizedString("fr-FR", R.string.capability_current_device))
        assertEquals("Eta is running", localizedString("en-US", R.string.execution_title))
        assertEquals("Eta 正在运行", localizedString("zh-CN", R.string.execution_title))
        assertEquals("Eta 正在執行", localizedString("zh-TW", R.string.execution_title))
        assertEquals("Environment configuration", localizedString("en-US", R.string.linux_environment_configuration))
        assertEquals("环境配置", localizedString("zh-CN", R.string.linux_environment_configuration))
        assertEquals("環境設定", localizedString("zh-TW", R.string.linux_environment_configuration))
        assertEquals("View description", localizedString("en-US", R.string.ui_view_description))
        assertEquals("查看说明", localizedString("zh-CN", R.string.ui_view_description))
        assertEquals("查看說明", localizedString("zh-TW", R.string.ui_view_description))
        assertEquals("Retrying model request", localizedString("en-US", R.string.system_notice_model_retry))
        assertEquals("模型请求重试", localizedString("zh-CN", R.string.system_notice_model_retry))
        assertEquals("模型請求重試", localizedString("zh-TW", R.string.system_notice_model_retry))
        assertEquals("Auto-generate titles", localizedString("en-US", R.string.conversation_title_settings_title))
        assertEquals("自动生成对话标题", localizedString("zh-CN", R.string.conversation_title_settings_title))
        assertEquals("自動產生對話標題", localizedString("zh-TW", R.string.conversation_title_settings_title))
        assertEquals("Floating assistant", localizedString("en-US", R.string.assistant_overlay_settings_title))
        assertEquals("全局浮窗助手", localizedString("zh-CN", R.string.assistant_overlay_settings_title))
        assertEquals("全域浮窗助手", localizedString("zh-TW", R.string.assistant_overlay_settings_title))
        assertEquals(
            "1 task is running. Return to Eta to check progress.",
            localizedQuantity("en-US", R.plurals.execution_summary, 1),
        )
        assertEquals(
            "2 tasks are running. Return to Eta to check progress.",
            localizedQuantity("en-US", R.plurals.execution_summary, 2),
        )
        assertEquals(
            "已导入 1 个文件，其余文件无法读取或超过 32 MiB",
            localizedQuantity("zh-CN", R.plurals.capability_workspace_partial_import, 1),
        )
        assertEquals(
            "已匯入 2 個檔案，其餘檔案無法讀取或超過 32 MiB",
            localizedQuantity("zh-TW", R.plurals.capability_workspace_partial_import, 2),
        )
        for (locale in listOf("en-US", "zh-CN", "zh-TW", "fr-FR")) {
            assertEquals("Skills", localizedString(locale, R.string.route_skills))
            assertEquals("MCP", localizedString(locale, R.string.route_mcp_servers))
            assertEquals("API Key", localizedString(locale, R.string.speech_api_key))
        }
        assertEquals("Subagents", localizedString("en-US", R.string.ui_misc_route_subagents))
        assertEquals("Subagent", localizedString("zh-CN", R.string.ui_misc_route_subagents))
        assertEquals("Subagent", localizedString("zh-TW", R.string.ui_misc_route_subagents))
        assertEquals("Settings", localizedString("en-US", R.string.ui_set_up_7debf9))
        assertEquals("Tools", localizedString("en-US", R.string.ui_tool_a72ef1))
        assertEquals("About", localizedString("en-US", R.string.ui_about_bed172))
        assertEquals("Web search & reading", localizedString("en-US", R.string.web_tools_settings_title))
        assertEquals("Image generation", localizedString("en-US", R.string.image_gen_settings_title))
        assertEquals("Permissions", localizedString("en-US", R.string.ui_permission_health_3048bb))
        assertEquals("权限管理", localizedString("zh-CN", R.string.ui_permission_health_3048bb))
        assertEquals("權限管理", localizedString("zh-TW", R.string.ui_permission_health_3048bb))
        assertEquals("Notification access", localizedString("en-US", R.string.state_notice_of_use_rights_1ae29a))
        assertEquals("All files access", localizedString("en-US", R.string.permission_all_files_title))
        assertEquals("所有文件访问", localizedString("zh-CN", R.string.permission_all_files_title))
        assertEquals("所有檔案存取", localizedString("zh-TW", R.string.permission_all_files_title))
        assertEquals("Alarms & reminders", localizedString("en-US", R.string.permission_exact_alarm_title))
        assertEquals("精确闹钟", localizedString("zh-CN", R.string.permission_exact_alarm_title))
        assertEquals("精確鬧鐘", localizedString("zh-TW", R.string.permission_exact_alarm_title))
        assertEquals("Microphone", localizedString("en-US", R.string.permission_microphone_title))
        assertEquals("麦克风", localizedString("zh-CN", R.string.permission_microphone_title))
        assertEquals("麥克風", localizedString("zh-TW", R.string.permission_microphone_title))
        assertEquals("Breeno Memory", localizedString("en-US", R.string.capability_hook_breeno_memory))
        assertEquals("小布记忆", localizedString("zh-CN", R.string.capability_hook_breeno_memory))
        assertEquals("小布記憶", localizedString("zh-TW", R.string.capability_hook_breeno_memory))
        assertEquals("Host on device", localizedString("en-US", R.string.mcp_group_local_service))
        assertEquals("对外开放", localizedString("zh-CN", R.string.mcp_group_local_service))
        assertEquals("對外開放", localizedString("zh-TW", R.string.mcp_group_local_service))
        assertEquals("Local MCP server", localizedString("en-US", R.string.mcp_host_title))
        assertEquals("本地 MCP 服务", localizedString("zh-CN", R.string.mcp_host_title))
        assertEquals("本機 MCP 服務", localizedString("zh-TW", R.string.mcp_host_title))
        assertEquals("External servers", localizedString("en-US", R.string.mcp_group_external_servers))
        assertEquals("外部服务器", localizedString("zh-CN", R.string.mcp_group_external_servers))
        assertEquals("外部伺服器", localizedString("zh-TW", R.string.mcp_group_external_servers))
    }

    @Test
    fun externalizedModuleResourcesAndDynamicResolversFollowLocale() {
        AppStrings.init(context)

        assertEquals("Quick start", localizedString("en-US", R.string.scheduled_section_quick_start))
        assertEquals("快速开始", localizedString("zh-CN", R.string.scheduled_section_quick_start))
        assertEquals("快速開始", localizedString("zh-TW", R.string.scheduled_section_quick_start))

        assertEquals("Roleplay", localizedString("en-US", R.string.character_library_title))
        assertEquals("角色扮演", localizedString("zh-CN", R.string.character_library_title))
        assertEquals("角色扮演", localizedString("zh-TW", R.string.character_library_title))

        assertEquals("Add from models.dev", localizedString("en-US", R.string.catalog_i18n_title))
        assertEquals("从 models.dev 添加", localizedString("zh-CN", R.string.catalog_i18n_title))
        assertEquals("從 models.dev 新增", localizedString("zh-TW", R.string.catalog_i18n_title))

        assertEquals("Search the web", localizedString("en-US", R.string.trace_arg_web_search))
        assertEquals("搜索网页", localizedString("zh-CN", R.string.trace_arg_web_search))
        assertEquals("搜尋網頁", localizedString("zh-TW", R.string.trace_arg_web_search))

        assertEquals("Eta is listening", localizedString("en-US", R.string.voice_i18n_fg_listening))
        assertEquals("Eta 正在聆听", localizedString("zh-CN", R.string.voice_i18n_fg_listening))
        assertEquals("Eta 正在聆聽", localizedString("zh-TW", R.string.voice_i18n_fg_listening))

        assertEquals("Background command completed", localizedString("en-US", R.string.execution_bg_cmd_completed))
        assertEquals("后台命令已完成", localizedString("zh-CN", R.string.execution_bg_cmd_completed))
        assertEquals("背景指令已完成", localizedString("zh-TW", R.string.execution_bg_cmd_completed))

        // 验证动态解析器随语言切换实时更新，不在伴生对象或默认列表中静态固化。
        applyLocale("en-US")
        assertEquals("Queued…", AppStrings.get(R.string.subagent_status_queued, "排队等待执行…"))
        assertEquals("Max parallel subagents", context.getString(R.string.subagent_settings_max_concurrent))
        assertEquals("Alibaba Bailian", BuiltinProviders.localizedDisplayName(BuiltinProviders.BAILIAN_ID, "阿里百炼"))
        assertEquals("Custom Bailian", BuiltinProviders.localizedDisplayName(BuiltinProviders.BAILIAN_ID, "Custom Bailian"))

        applyLocale("zh-CN")
        assertEquals("排队等待执行…", AppStrings.get(R.string.subagent_status_queued, "Queued…"))
        assertEquals("最大并行数量", context.getString(R.string.subagent_settings_max_concurrent))
        assertEquals("阿里百炼", BuiltinProviders.localizedDisplayName(BuiltinProviders.BAILIAN_ID, "阿里百炼"))

        applyLocale("zh-TW")
        assertEquals("排隊等待執行…", AppStrings.get(R.string.subagent_status_queued, "排队等待执行…"))
        assertEquals("最大平行數量", context.getString(R.string.subagent_settings_max_concurrent))
        assertEquals(
            context.getString(R.string.provider_i18n_builtin_bailian),
            BuiltinProviders.localizedDisplayName(BuiltinProviders.BAILIAN_ID, "阿里百炼"),
        )
    }

    @Test
    fun comfyUiWorkflowPreviewStringsFollowLocale() {
        assertEquals("View nodes / mapping", localizedString("en-US", R.string.imagegen_action_preview_comfyui_workflow))
        assertEquals("查看节点/映射", localizedString("zh-CN", R.string.imagegen_action_preview_comfyui_workflow))
        assertEquals("檢視節點/映射", localizedString("zh-TW", R.string.imagegen_action_preview_comfyui_workflow))
        assertEquals("Workflow nodes & mapping", localizedString("en-US", R.string.imagegen_comfyui_preview_title))
        assertEquals("节点与映射预览", localizedString("zh-CN", R.string.imagegen_comfyui_preview_title))
        assertEquals("節點與映射預覽", localizedString("zh-TW", R.string.imagegen_comfyui_preview_title))
        assertEquals("Positive prompt", localizedString("en-US", R.string.imagegen_comfyui_role_positive))
        assertEquals("正向提示词", localizedString("zh-CN", R.string.imagegen_comfyui_role_positive))
        assertEquals("正向提示詞", localizedString("zh-TW", R.string.imagegen_comfyui_role_positive))
    }

    @Test
    fun userFormStringsFollowLocale() {
        assertEquals("Your input is needed", localizedString("en-US", R.string.user_form_title_default))
        assertEquals("需要你的选择", localizedString("zh-CN", R.string.user_form_title_default))
        assertEquals("需要你的選擇", localizedString("zh-TW", R.string.user_form_title_default))

        assertEquals("Submit", localizedString("en-US", R.string.user_form_submit))
        assertEquals("提交", localizedString("zh-CN", R.string.user_form_submit))
        assertEquals("提交", localizedString("zh-TW", R.string.user_form_submit))

        assertEquals("Skip", localizedString("en-US", R.string.user_form_skip))
        assertEquals("跳过", localizedString("zh-CN", R.string.user_form_skip))
        assertEquals("略過", localizedString("zh-TW", R.string.user_form_skip))

        assertEquals("Other", localizedString("en-US", R.string.user_form_other))
        assertEquals("其他", localizedString("zh-CN", R.string.user_form_other))
        assertEquals("其他", localizedString("zh-TW", R.string.user_form_other))

        assertEquals("Add note", localizedString("en-US", R.string.user_form_note_add))
        assertEquals("添加备注", localizedString("zh-CN", R.string.user_form_note_add))
        assertEquals("新增備註", localizedString("zh-TW", R.string.user_form_note_add))

        assertEquals("This question is required", localizedString("en-US", R.string.user_form_required_hint))
        assertEquals("此题为必填", localizedString("zh-CN", R.string.user_form_required_hint))
        assertEquals("此題為必填", localizedString("zh-TW", R.string.user_form_required_hint))

        assertEquals("2 selected", localizedFormattedString("en-US", R.string.user_form_selected_count, 2))
        assertEquals("已选 2 项", localizedFormattedString("zh-CN", R.string.user_form_selected_count, 2))
        assertEquals("已選 2 項", localizedFormattedString("zh-TW", R.string.user_form_selected_count, 2))

        assertEquals("Submitted", localizedString("en-US", R.string.user_form_state_answered))
        assertEquals("已提交", localizedString("zh-CN", R.string.user_form_state_answered))
        assertEquals("已提交", localizedString("zh-TW", R.string.user_form_state_answered))

        assertEquals("Question form waiting", localizedString("en-US", R.string.execution_form_waiting_title))
        assertEquals("需要填写候选表单", localizedString("zh-CN", R.string.execution_form_waiting_title))
        assertEquals("需要填寫候選表單", localizedString("zh-TW", R.string.execution_form_waiting_title))

        assertEquals(
            "Tap to view and fill in the question form",
            localizedString("en-US", R.string.execution_form_waiting_public_text),
        )
        assertEquals("点按查看并填写候选表单", localizedString("zh-CN", R.string.execution_form_waiting_public_text))
        assertEquals("點按查看並填寫候選表單", localizedString("zh-TW", R.string.execution_form_waiting_public_text))

        assertEquals("Form", localizedString("en-US", R.string.execution_chip_waiting_form))
        assertEquals("待填表", localizedString("zh-CN", R.string.execution_chip_waiting_form))
        assertEquals("待填表", localizedString("zh-TW", R.string.execution_chip_waiting_form))

        assertEquals("Ask user", localizedString("en-US", R.string.tool_ask_user_question))
        assertEquals("向你提问", localizedString("zh-CN", R.string.tool_ask_user_question))
        assertEquals("向你提問", localizedString("zh-TW", R.string.tool_ask_user_question))

        assertEquals("Waiting for input", localizedString("en-US", R.string.trace_arg_ask_user_question))
        assertEquals("等待选择", localizedString("zh-CN", R.string.trace_arg_ask_user_question))
        assertEquals("等待選擇", localizedString("zh-TW", R.string.trace_arg_ask_user_question))

        assertEquals(
            "2 questions",
            localizedQuantity("en-US", R.plurals.trace_arg_ask_user_question_questions, 2),
        )
        assertEquals(
            "2 个问题",
            localizedQuantity("zh-CN", R.plurals.trace_arg_ask_user_question_questions, 2),
        )
        assertEquals(
            "2 個問題",
            localizedQuantity("zh-TW", R.plurals.trace_arg_ask_user_question_questions, 2),
        )

        assertEquals("Skipped", localizedString("en-US", R.string.trace_res_user_form_skipped))
        assertEquals("已跳过", localizedString("zh-CN", R.string.trace_res_user_form_skipped))
        assertEquals("已跳過", localizedString("zh-TW", R.string.trace_res_user_form_skipped))

        assertEquals("Pending", localizedString("en-US", R.string.user_form_state_pending))
        assertEquals("待填写", localizedString("zh-CN", R.string.user_form_state_pending))
        assertEquals("待填寫", localizedString("zh-TW", R.string.user_form_state_pending))

        assertEquals("Drag to resize form", localizedString("en-US", R.string.user_form_resize_handle))
        assertEquals("拖动调整表单高度", localizedString("zh-CN", R.string.user_form_resize_handle))
        assertEquals("拖曳調整表單高度", localizedString("zh-TW", R.string.user_form_resize_handle))
        assertEquals(
            "Height 320 dp",
            localizedFormattedString("en-US", R.string.user_form_resize_state, 320),
        )
        assertEquals(
            "高度 320 dp",
            localizedFormattedString("zh-CN", R.string.user_form_resize_state, 320),
        )
        assertEquals(
            "高度 320 dp",
            localizedFormattedString("zh-TW", R.string.user_form_resize_state, 320),
        )

        assertEquals("Expand question form", localizedString("en-US", R.string.user_form_expand))
        assertEquals("展开候选表单", localizedString("zh-CN", R.string.user_form_expand))
        assertEquals("展開候選表單", localizedString("zh-TW", R.string.user_form_expand))
        assertEquals("Collapse question form", localizedString("en-US", R.string.user_form_collapse))
        assertEquals("收起候选表单", localizedString("zh-CN", R.string.user_form_collapse))
        assertEquals("收起候選表單", localizedString("zh-TW", R.string.user_form_collapse))

        assertEquals(
            "Question form · Submitted · 2 questions",
            localizedFormattedString("en-US", R.string.user_form_archived_summary, "Submitted", "2 questions"),
        )
        assertEquals(
            "候选表单 · 已提交 · 2 个问题",
            localizedFormattedString("zh-CN", R.string.user_form_archived_summary, "已提交", "2 个问题"),
        )
        assertEquals(
            "候選表單 · 已提交 · 2 個問題",
            localizedFormattedString("zh-TW", R.string.user_form_archived_summary, "已提交", "2 個問題"),
        )

        assertEquals("Awaiting user input", localizedString("en-US", R.string.trace_res_user_form_awaiting))
        assertEquals("等待填写", localizedString("zh-CN", R.string.trace_res_user_form_awaiting))
        assertEquals("等待填寫", localizedString("zh-TW", R.string.trace_res_user_form_awaiting))

        assertTrue(localizedString("en-US", R.string.user_form_msg_awaiting).contains("next user message"))
        assertTrue(localizedString("zh-CN", R.string.user_form_msg_awaiting).contains("下一条用户消息"))
        assertTrue(localizedString("zh-TW", R.string.user_form_msg_awaiting).contains("下一則使用者訊息"))

        assertEquals("Recommended", localizedString("en-US", R.string.user_form_recommended))
        assertEquals("推荐", localizedString("zh-CN", R.string.user_form_recommended))
        assertEquals("推薦", localizedString("zh-TW", R.string.user_form_recommended))
        assertEquals("Why recommended", localizedString("en-US", R.string.user_form_recommendation_reason))
        assertEquals("推荐理由", localizedString("zh-CN", R.string.user_form_recommendation_reason))
        assertEquals("推薦理由", localizedString("zh-TW", R.string.user_form_recommendation_reason))
        assertEquals(
            "Recommended: B · Option B",
            localizedFormattedString("en-US", R.string.user_form_recommendation_title, "B · Option B"),
        )
        assertEquals(
            "推荐：B · 方案 B",
            localizedFormattedString("zh-CN", R.string.user_form_recommendation_title, "B · 方案 B"),
        )
        assertEquals(
            "推薦：B · 方案 B",
            localizedFormattedString("zh-TW", R.string.user_form_recommendation_title, "B · 方案 B"),
        )
        assertEquals(
            "Why recommended: lower risk",
            localizedFormattedString(
                "en-US",
                R.string.user_form_recommendation_reason_value,
                "Why recommended",
                "lower risk",
            ),
        )
        assertEquals(
            "推荐理由：风险更低",
            localizedFormattedString(
                "zh-CN",
                R.string.user_form_recommendation_reason_value,
                "推荐理由",
                "风险更低",
            ),
        )
        assertEquals(
            "推薦理由：風險更低",
            localizedFormattedString(
                "zh-TW",
                R.string.user_form_recommendation_reason_value,
                "推薦理由",
                "風險更低",
            ),
        )
    }

    @Test
    fun deckPageControlsStringsFollowLocale() {
        assertEquals("1 / 2 pages", localizedFormattedString("en-US", R.string.dimension_deck_page_of_total, 1, 2))
        assertEquals("1 / 2 页", localizedFormattedString("zh-CN", R.string.dimension_deck_page_of_total, 1, 2))
        assertEquals("1 / 2 頁", localizedFormattedString("zh-TW", R.string.dimension_deck_page_of_total, 1, 2))

        assertEquals("Page 3", localizedFormattedString("en-US", R.string.dimension_deck_page_only, 3))
        assertEquals("3 页", localizedFormattedString("zh-CN", R.string.dimension_deck_page_only, 3))
        assertEquals("3 頁", localizedFormattedString("zh-TW", R.string.dimension_deck_page_only, 3))

        assertEquals("Previous page", localizedString("en-US", R.string.dimension_deck_prev_page))
        assertEquals("上一页", localizedString("zh-CN", R.string.dimension_deck_prev_page))
        assertEquals("上一頁", localizedString("zh-TW", R.string.dimension_deck_prev_page))
        assertEquals("Next page", localizedString("en-US", R.string.dimension_deck_next_page))
        assertEquals("下一页", localizedString("zh-CN", R.string.dimension_deck_next_page))
        assertEquals("下一頁", localizedString("zh-TW", R.string.dimension_deck_next_page))
    }

    @Test
    fun virtualDisplayPresentationAndStageStringsFollowLocale() {
        assertEquals("Virtual display display", localizedString("en-US", R.string.settings_virtual_display_mode_title))
        assertEquals("虚拟屏显示方式", localizedString("zh-CN", R.string.settings_virtual_display_mode_title))
        assertEquals("虛擬螢幕顯示方式", localizedString("zh-TW", R.string.settings_virtual_display_mode_title))
        assertEquals("Fluid cloud (recommended)", localizedString("en-US", R.string.settings_virtual_display_mode_fluid_cloud))
        assertEquals("流体云（推荐）", localizedString("zh-CN", R.string.settings_virtual_display_mode_fluid_cloud))
        assertEquals("流體雲（推薦）", localizedString("zh-TW", R.string.settings_virtual_display_mode_fluid_cloud))
        assertEquals("Floating window", localizedString("en-US", R.string.settings_virtual_display_mode_floating_overlay))
        assertEquals("悬浮窗", localizedString("zh-CN", R.string.settings_virtual_display_mode_floating_overlay))
        assertEquals("懸浮視窗", localizedString("zh-TW", R.string.settings_virtual_display_mode_floating_overlay))

        assertEquals("Virtual display running", localizedString("en-US", R.string.execution_virtual_display_title))
        assertEquals("虚拟屏运行中", localizedString("zh-CN", R.string.execution_virtual_display_title))
        assertEquals("虛擬螢幕執行中", localizedString("zh-TW", R.string.execution_virtual_display_title))
        assertEquals("Virtual", localizedString("en-US", R.string.execution_virtual_display_chip))
        assertEquals("虚拟屏", localizedString("zh-CN", R.string.execution_virtual_display_chip))
        assertEquals("虛擬螢幕", localizedString("zh-TW", R.string.execution_virtual_display_chip))
        assertEquals("Manual control", localizedString("en-US", R.string.execution_virtual_display_status_takeover))
        assertEquals("手动接管中", localizedString("zh-CN", R.string.execution_virtual_display_status_takeover))
        assertEquals("手動接管中", localizedString("zh-TW", R.string.execution_virtual_display_status_takeover))
        assertEquals(
            "LimbusCompany · Running",
            localizedFormattedString(
                "en-US",
                R.string.execution_virtual_display_text,
                "LimbusCompany",
                "Running",
            ),
        )
        assertEquals(
            "LimbusCompany · 运行中",
            localizedFormattedString(
                "zh-CN",
                R.string.execution_virtual_display_text,
                "LimbusCompany",
                "运行中",
            ),
        )

        assertEquals("Virtual display has ended.", localizedString("en-US", R.string.virtual_display_stage_ended))
        assertEquals("虚拟屏已结束。", localizedString("zh-CN", R.string.virtual_display_stage_ended))
        assertEquals("虛擬螢幕已結束。", localizedString("zh-TW", R.string.virtual_display_stage_ended))
        assertTrue(
            localizedString("en-US", R.string.virtual_display_stage_permission_required).contains("overlay"),
        )
        assertTrue(
            localizedString("zh-CN", R.string.virtual_display_stage_permission_required).contains("权限"),
        )
        assertTrue(
            localizedString("zh-TW", R.string.virtual_display_stage_permission_required).contains("權限"),
        )
    }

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

    private fun localizedQuantity(languageTag: String, resourceId: Int, quantity: Int): String {
        applyLocale(languageTag)
        return context.resources.getQuantityString(resourceId, quantity, quantity)
    }
}
