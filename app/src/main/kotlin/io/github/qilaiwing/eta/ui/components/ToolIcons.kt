package io.github.qilaiwing.eta.ui.components
import io.github.qilaiwing.eta.ui.coui.EtaIcons
import androidx.compose.ui.graphics.vector.ImageVector


internal fun iconForTool(toolId: String): ImageVector = when (toolId) {
    "observe", "observe_screen" -> EtaIcons.Scan
    "click", "tap", "tap_element" -> EtaIcons.HapticIntensity
    "tap_area" -> EtaIcons.Location
    "long_press", "long_press_element" -> EtaIcons.HapticIntensity
    "swipe" -> EtaIcons.Sort1
    "scroll", "scroll_element" -> EtaIcons.Sort1
    "clipboard", "paste_text" -> EtaIcons.Paste
    "get_clipboard", "set_clipboard" -> EtaIcons.Paste
    "type_text", "input_text" -> EtaIcons.Keyboard
    "replace_text" -> EtaIcons.Replace
    "clear_text" -> EtaIcons.Clear
    "wait", "wait_text", "wait_for_text", "wait_for_package" -> EtaIcons.Waiting
    "search_apps" -> EtaIcons.Search
    "get_current_context" -> EtaIcons.MyDevice
    "open_app", "launch_app" -> EtaIcons.GridView
    "open_uri" -> EtaIcons.Forward
    "browser_use", "网页浏览", "網頁瀏覽", "Web browsing", "Browse web" -> EtaIcons.GlobalVpn
    "web_search", "web_search_call", "网页搜索", "網頁搜尋", "Web search" -> EtaIcons.Search
    "browser_read" -> EtaIcons.BookCourseSchedule
    "fetch_url" -> EtaIcons.Document
    "browser_interact" -> EtaIcons.HapticIntensity
    "browser_screenshot" -> EtaIcons.ScreenCapture
    "file_search", "file_search_call", "文件搜索", "檔案搜尋", "File search" -> EtaIcons.Search
    "code_interpreter", "code_interpreter_call", "代码执行", "程式碼執行", "Code execution", "Code interpreter" ->
        EtaIcons.Processor
    "computer", "computer_call", "计算机操作", "電腦操作", "Computer use" -> EtaIcons.Computer
    "jm_manga" -> EtaIcons.BookCourseSchedule
    "pixiv" -> EtaIcons.Image
    "image_generation", "image_generation_call", "generate_image", "图像生成", "影像生成", "圖片生成", "Image generation" ->
        EtaIcons.Image
    "mcp_call", "MCP 工具", "MCP tool" -> EtaIcons.MoreConnections
    "memory_get", "memory_write", "character_memory_get", "character_memory_write" ->
        EtaIcons.MemoryFunction
    "release_gui" -> EtaIcons.MyDevice
    "present_to_user" -> EtaIcons.Forward
    "press_key" -> EtaIcons.Keyboard
    "open_system_panel" -> EtaIcons.SmallWindow
    "read_image" -> EtaIcons.Image
    "skills_list", "skills_read", "skills_read_resource",
    "skills_list_curated", "skills_inspect_github", "skills_install_from_github",
        -> EtaIcons.Widget
    "device_info", "device_status", "set_device_state", "get_device_environment" ->
        EtaIcons.MyDevice
    "device_control", "get_setting", "set_setting" -> EtaIcons.Settings
    "calendar", "search_calendar_events" -> EtaIcons.Date
    "alarm", "set_alarm", "set_timer", "list_alarms", "list_active_timers" ->
        EtaIcons.Alarm
    "note", "search_notes", "search_coloros_notes" -> EtaIcons.Notes
    "personal_search" -> EtaIcons.Search
    "personal_activity", "get_health_summary", "recent_app_activity", "app_usage_summary" ->
        EtaIcons.DigitalStatistics
    "read_credentials", "read_sms_code" -> EtaIcons.Key
    "network_info", "wifi_credentials" -> EtaIcons.Wlan
    "media_control" -> EtaIcons.Play
    "set_volume" -> EtaIcons.VolumeUp
    "top_memory_apps", "top_storage_apps" -> EtaIcons.Layers
    "recent_notifications", "search_notification_history" -> EtaIcons.Notifications
    "inspect_app", "app_inspect", "app_state_control" -> EtaIcons.Security2
    "get_logcat" -> EtaIcons.File
    "get_current_location", "search_saved_places" -> EtaIcons.Location
    "search_contacts" -> EtaIcons.Contacts
    "search_call_history" -> EtaIcons.Phone
    "search_messages" -> EtaIcons.Annotation
    "search_media", "search_qq_chat_images", "search_wechat_chat_images" ->
        EtaIcons.Image
    "search_audio" -> EtaIcons.Music1
    "search_recordings", "search_coloros_recordings", "search_recording_summaries" ->
        EtaIcons.Mic
    "search_files" -> EtaIcons.Folder
    "search_downloads" -> EtaIcons.Download
    "search_clipboard_history" -> EtaIcons.Paste
    "search_system_memories", "search_coloros_memories" -> EtaIcons.MemoryFunction
    "search_personal_orders" -> EtaIcons.Store
    "terminal", "terminal_job", "terminal_daemon", "run_command" -> EtaIcons.Computer
    "subagent", "subagent_profile" -> EtaIcons.SharedMembers
    "update_task_list" -> EtaIcons.Tasks
    "ask_user_question" -> EtaIcons.Annotation
    "read_file", "stat_file" -> EtaIcons.File
    "write_file", "edit_file" -> EtaIcons.Edit
    "list_directory", "glob_files", "grep_files" -> EtaIcons.Folder
    else -> when {
        toolId in io.github.qilaiwing.eta.agent.context.PersonalSearchTools.names -> EtaIcons.DigitalStatistics
        toolId in io.github.qilaiwing.eta.agent.model.catalog.AgentPhoneToolCatalog.names -> when {
            "calendar" in toolId -> EtaIcons.Date
            "alarm" in toolId -> EtaIcons.Alarm
            "note" in toolId -> EtaIcons.Notes
            else -> EtaIcons.MyDevice
        }
        toolId.startsWith("mcp_") -> EtaIcons.MoreConnections
        else -> EtaIcons.Maintenance
    }
}
