package io.github.qilaiwing.eta.ui.components.pane

import android.app.Application
import android.content.res.Configuration
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.data.model.AppearanceSettings
import io.github.qilaiwing.eta.data.model.AppearanceThemeMode
import io.github.qilaiwing.eta.ui.app.AgentAppTheme
import io.github.qilaiwing.eta.ui.model.ConversationModeUi
import io.github.qilaiwing.eta.ui.model.ConversationPaneUiState
import io.github.qilaiwing.eta.ui.model.ConversationSummaryUi
import io.github.qilaiwing.eta.ui.model.ProjectSummaryUi
import io.github.qilaiwing.eta.ui.state.ConversationTimeBucket
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowLooper
import io.github.qilaiwing.eta.ui.components.label
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36])
@LooperMode(LooperMode.Mode.PAUSED)
class ConversationPanePanelTest {

    @Suppress("DEPRECATION")
    @Before
    fun resetLocaleForEnglishAssertions() {
        val resources = RuntimeEnvironment.getApplication().resources
        val configuration = Configuration(resources.configuration).apply {
            setLocale(Locale.US)
        }
        resources.updateConfiguration(configuration, resources.displayMetrics)
    }

    @Test
    fun sidePaneComposesAcrossThemeModesAndHandlesNavigationActions() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = controller.get()
        val frameClock = BroadcastFrameClock()
        val recomposeScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + frameClock)
        val recomposer = Recomposer(recomposeScope.coroutineContext)

        var appearance by mutableStateOf(
            AppearanceSettings(themeMode = AppearanceThemeMode.LIGHT),
        )
        var paneState by mutableStateOf(
            ConversationPaneUiState(
                conversations = listOf(
                    ConversationSummaryUi(
                        id = "conv-pinned",
                        title = "置顶系统调试",
                        preview = "检查权限",
                        timeLabel = "今天",
                        updatedAtMillis = System.currentTimeMillis(),
                        mode = ConversationModeUi.Chat,
                        isPinned = true,
                    ),
                    ConversationSummaryUi(
                        id = "conv-today",
                        title = "你好，你是谁呀",
                        preview = "我是 Eta",
                        timeLabel = "今天",
                        updatedAtMillis = System.currentTimeMillis(),
                        mode = ConversationModeUi.Chat,
                        isActiveRun = true,
                        runStatus = "思考中",
                    ),
                    ConversationSummaryUi(
                        id = "conv-role",
                        title = "清晨咖啡馆",
                        preview = "早安",
                        timeLabel = "昨天",
                        updatedAtMillis = 1_000L,
                        mode = ConversationModeUi.Chat,
                        characterName = "林岚",
                    ),
                ),
                selectedConversationId = "conv-today",
                searchQuery = "",
            ),
        )
        var hasPermissionAttention by mutableStateOf(true)
        var composedQuery by mutableStateOf("")
        var composedAttention by mutableStateOf(true)

        var selectedConversation: String? = null
        var modelsClicks = 0
        var scheduledTasksClicks = 0
        var permissionsClicks = 0
        var settingsClicks = 0

        try {
            mountWithDeterministicRecomposer(activity, recomposeScope, recomposer) {
                AgentAppTheme(appearance = appearance) {
                    composedQuery = paneState.searchQuery
                    composedAttention = hasPermissionAttention
                    val paneController = rememberConversationPaneState(initialOpen = true)
                    ConversationSidePaneScaffold(
                        state = paneState,
                        paneState = paneController,
                        backHandlerEnabled = true,
                        onSearchChange = { query ->
                            paneState = paneState.copy(searchQuery = query)
                        },
                        onConversationSelected = { selectedConversation = it },
                        onConversationTogglePin = {},
                        onConversationRename = {},
                        onConversationExport = {},
                        onConversationDelete = {},
                        onOpenSettings = { settingsClicks++ },
                        onOpenModelProviders = { modelsClicks++ },
                        onOpenScheduledTasks = { scheduledTasksClicks++ },
                        onOpenPermissions = { permissionsClicks++ },
                        hasPermissionAttention = hasPermissionAttention,
                    ) {
                        Box(Modifier.fillMaxSize())
                    }
                }
            }

            val modelsLabel = activity.getString(R.string.conversation_dock_models)
            val scheduledLabel = activity.getString(R.string.route_scheduled_tasks)
            val newConversationLabel = activity.getString(R.string.action_new_conversation)
            for (theme in listOf(AppearanceThemeMode.LIGHT, AppearanceThemeMode.DARK)) {
                appearance = AppearanceSettings(themeMode = theme)
                pumpFrames(activity, frameClock)

                val allTexts = collectAllTexts(activity)
                assertTrue(
                    "Expected shortcuts models entry for $theme",
                    allTexts.any { it == modelsLabel },
                )
                assertTrue(
                    "Expected shortcuts scheduled tasks entry for $theme",
                    allTexts.any { it == scheduledLabel },
                )
                assertTrue(
                    "Expected conversation title for $theme",
                    allTexts.any { it == "你好，你是谁呀" },
                )
                assertFalse(
                    "Pane top bar new conversation button should be removed for $theme: $allTexts",
                    allTexts.any { it == newConversationLabel },
                )
            }

            // 切回浅色验证快捷入口、底栏与列表项交互
            appearance = AppearanceSettings(themeMode = AppearanceThemeMode.LIGHT)
            pumpFrames(activity, frameClock)

            clickByLabel(activity, modelsLabel)
            clickByLabel(activity, scheduledLabel)
            clickByLabel(activity, activity.getString(R.string.conversation_permission_attention))
            clickByLabel(activity, activity.getString(R.string.route_settings))
            clickByLabel(activity, "置顶系统调试")

            assertEquals(1, modelsClicks)
            assertEquals(1, scheduledTasksClicks)
            assertEquals(1, permissionsClicks)
            assertEquals(1, settingsClicks)
            assertEquals("conv-pinned", selectedConversation)

            // 权限全部就绪后描述切换为正常“权限”，搜索时快捷入口收起以聚焦结果
            hasPermissionAttention = false
            paneState = paneState.copy(searchQuery = "咖啡")
            pumpFrames(activity, frameClock)

            assertEquals(false, composedAttention)
            assertEquals("咖啡", composedQuery)

            val searchTexts = collectAllTexts(activity)
            assertFalse(
                "Shortcuts should hide while searching: $searchTexts",
                searchTexts.any { it == scheduledLabel },
            )
            assertTrue(
                "Healthy permission button should use default label",
                searchTexts.any { it == activity.getString(R.string.route_permissions) },
            )

            // 点击清空按钮恢复快捷入口展示
            clickByLabel(activity, activity.getString(R.string.page_clear_84fcd7))
            pumpFrames(activity, frameClock)
            assertEquals("", paneState.searchQuery)
            val restoredTexts = collectAllTexts(activity)
            assertTrue(
                "Shortcuts should reappear after clearing search",
                restoredTexts.any { it == scheduledLabel },
            )

            // 深色模式下同样验证快捷入口与底栏圆形按钮点击
            appearance = AppearanceSettings(themeMode = AppearanceThemeMode.DARK)
            pumpFrames(activity, frameClock)
            clickByLabel(activity, modelsLabel)
            clickByLabel(activity, scheduledLabel)
            clickByLabel(activity, activity.getString(R.string.route_permissions))
            clickByLabel(activity, activity.getString(R.string.route_settings))
            assertEquals(2, modelsClicks)
            assertEquals(2, scheduledTasksClicks)
            assertEquals(2, permissionsClicks)
            assertEquals(2, settingsClicks)
        } finally {
            recomposer.cancel()
            recomposeScope.cancel()
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
            controller.pause().stop().destroy()
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
        }
    }

    @Test
    fun sidePaneShowsEmptyStateWhenNoConversationsExist() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = controller.get()
        val frameClock = BroadcastFrameClock()
        val recomposeScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + frameClock)
        val recomposer = Recomposer(recomposeScope.coroutineContext)
        var conversations by mutableStateOf(
            listOf(
                ConversationSummaryUi(
                    id = "conv-1",
                    title = "临时对话",
                    preview = "测试",
                    timeLabel = "今天",
                    updatedAtMillis = System.currentTimeMillis(),
                    mode = ConversationModeUi.Chat,
                ),
            ),
        )

        try {
            mountWithDeterministicRecomposer(activity, recomposeScope, recomposer) {
                AgentAppTheme(
                    appearance = AppearanceSettings(themeMode = AppearanceThemeMode.LIGHT),
                ) {
                    ConversationSidePaneScaffold(
                        state = ConversationPaneUiState(
                            conversations = conversations,
                            selectedConversationId = conversations.firstOrNull()?.id,
                            searchQuery = "",
                        ),
                        paneState = rememberConversationPaneState(initialOpen = true),
                        backHandlerEnabled = true,
                        onSearchChange = {},
                        onConversationSelected = {},
                        onConversationTogglePin = {},
                        onConversationRename = {},
                        onConversationExport = {},
                        onConversationDelete = {},
                        onOpenSettings = {},
                        onOpenModelProviders = {},
                        onOpenPermissions = {},
                    ) {
                        Box(Modifier.fillMaxSize())
                    }
                }
            }
            pumpFrames(activity, frameClock)
            assertTrue(collectAllTexts(activity).any { it == "临时对话" })

            conversations = emptyList()
            pumpFrames(activity, frameClock)
            val emptyTexts = collectAllTexts(activity)
            assertTrue(
                "Empty state title should be shown: $emptyTexts",
                emptyTexts.any { it == activity.getString(R.string.conversation_empty) },
            )
            assertTrue(
                "Empty state hint should be shown: $emptyTexts",
                emptyTexts.any { it == activity.getString(R.string.conversation_empty_hint) },
            )
        } finally {
            recomposer.cancel()
            recomposeScope.cancel()
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
            controller.pause().stop().destroy()
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
        }
    }

    @Test
    fun roleplayConversationRowRendersNonZeroAvatarInSelectedAndUnselectedStates() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = controller.get()
        val frameClock = BroadcastFrameClock()
        val recomposeScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + frameClock)
        val recomposer = Recomposer(recomposeScope.coroutineContext)
        var selectedId by mutableStateOf<String?>("conv-other")
        val conversations = listOf(
            ConversationSummaryUi(
                id = "conv-other",
                title = "普通会话",
                preview = "你好",
                timeLabel = "今天",
                updatedAtMillis = System.currentTimeMillis(),
                mode = ConversationModeUi.Chat,
            ),
            ConversationSummaryUi(
                id = "conv-role",
                title = "清晨咖啡馆",
                preview = "早安",
                timeLabel = "今天",
                updatedAtMillis = System.currentTimeMillis() - 1_000L,
                mode = ConversationModeUi.Chat,
                characterName = "林岚",
            ),
        )

        try {
            mountWithDeterministicRecomposer(activity, recomposeScope, recomposer) {
                AgentAppTheme(
                    appearance = AppearanceSettings(themeMode = AppearanceThemeMode.LIGHT),
                ) {
                    ConversationSidePaneScaffold(
                        state = ConversationPaneUiState(
                            conversations = conversations,
                            selectedConversationId = selectedId,
                            searchQuery = "",
                        ),
                        paneState = rememberConversationPaneState(initialOpen = true),
                        backHandlerEnabled = true,
                        onSearchChange = {},
                        onConversationSelected = {},
                        onConversationTogglePin = {},
                        onConversationRename = {},
                        onConversationExport = {},
                        onConversationDelete = {},
                        onOpenSettings = {},
                        onOpenModelProviders = {},
                        onOpenPermissions = {},
                    ) {
                        Box(Modifier.fillMaxSize())
                    }
                }
            }

            for (selection in listOf("conv-other", "conv-role")) {
                selectedId = selection
                pumpFrames(activity, frameClock)
                val avatarNode = collectActivitySemanticsNodes(activity, unmerged = true)
                    .firstOrNull { node ->
                        node.config.getOrNull(SemanticsProperties.Text)
                            .orEmpty()
                            .any { it.text == "林" }
                    }
                assertTrue(
                    "Expected monogram avatar node for selection=$selection",
                    avatarNode != null,
                )
                val bounds = avatarNode!!.boundsInWindow
                assertTrue(
                    "Expected non-zero avatar bounds for selection=$selection, got $bounds",
                    bounds.width > 0f && bounds.height > 0f,
                )
            }
        } finally {
            recomposer.cancel()
            recomposeScope.cancel()
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
            controller.pause().stop().destroy()
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
        }
    }

    @Test
    fun sidePaneSearchCoordinatesButtonsFocusAndBack() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = controller.get()
        val frameClock = BroadcastFrameClock()
        val recomposeScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + frameClock)
        val recomposer = Recomposer(recomposeScope.coroutineContext)

        var paneState by mutableStateOf(
            ConversationPaneUiState(
                conversations = listOf(
                    ConversationSummaryUi(
                        id = "conv-1",
                        title = "周末计划",
                        preview = "整理清单",
                        timeLabel = "今天",
                        updatedAtMillis = System.currentTimeMillis(),
                        mode = ConversationModeUi.Chat,
                    ),
                ),
                selectedConversationId = "conv-1",
                searchQuery = "",
            ),
        )
        val paneController = ConversationPaneState(initialOpen = true)
        var permissionsClicks = 0
        var settingsClicks = 0

        try {
            mountWithDeterministicRecomposer(activity, recomposeScope, recomposer) {
                AgentAppTheme(appearance = AppearanceSettings(themeMode = AppearanceThemeMode.LIGHT)) {
                    ConversationSidePaneScaffold(
                        state = paneState,
                        paneState = paneController,
                        backHandlerEnabled = true,
                        onSearchChange = { query -> paneState = paneState.copy(searchQuery = query) },
                        onConversationSelected = {},
                        onConversationTogglePin = {},
                        onConversationRename = {},
                        onConversationExport = {},
                        onConversationDelete = {},
                        onOpenSettings = { settingsClicks++ },
                        onOpenModelProviders = {},
                        onOpenPermissions = { permissionsClicks++ },
                        hasPermissionAttention = false,
                    ) {
                        Box(Modifier.fillMaxSize())
                    }
                }
            }
            controller.windowFocusChanged(true)

            val permissionsLabel = activity.getString(R.string.route_permissions)
            val settingsLabel = activity.getString(R.string.route_settings)
            val cancelLabel = activity.getString(R.string.action_cancel)

            repeat(8) { pumpFrames(activity, frameClock) }

            // 收起态：权限、设置按钮可见可点，取消按钮不展示
            val collapsedTexts = collectAllTexts(activity)
            assertTrue("Expected permissions button collapsed", collapsedTexts.any { it == permissionsLabel })
            assertTrue("Expected settings button collapsed", collapsedTexts.any { it == settingsLabel })
            assertFalse("Cancel button should stay hidden when collapsed", collapsedTexts.any { it == cancelLabel })

            // 点击搜索输入框展开搜索：取消按钮出现，权限/设置按钮退出语义与交互范围
            val searchInput = collectActivitySemanticsNodes(activity).first { node ->
                node.config.contains(SemanticsActions.SetText)
            }
            searchInput.config[SemanticsActions.OnClick].action?.invoke()
            repeat(12) { pumpFrames(activity, frameClock) }

            val expandedTexts = collectAllTexts(activity)
            assertTrue("Expected cancel button when search expanded: $expandedTexts", expandedTexts.any { it == cancelLabel })
            assertFalse("Permissions button should hide when search expanded", expandedTexts.any { it == permissionsLabel })
            assertFalse("Settings button should hide when search expanded", expandedTexts.any { it == settingsLabel })

            // 输入查询后点击取消：清空查询并恢复权限/设置按钮
            paneState = paneState.copy(searchQuery = "周末")
            pumpFrames(activity, frameClock)
            clickByLabel(activity, cancelLabel)
            repeat(12) { pumpFrames(activity, frameClock) }

            assertEquals("Query should clear on cancel", "", paneState.searchQuery)
            val restoredTexts = collectAllTexts(activity)
            assertTrue(
                "Permissions button should return after cancel: $restoredTexts",
                restoredTexts.any { it == permissionsLabel },
            )
            assertTrue(
                "Settings button should return after cancel: $restoredTexts",
                restoredTexts.any { it == settingsLabel },
            )

            // 再次展开并用系统返回收起：返回优先关闭搜索，不关闭侧栏
            val searchInputAgain = collectActivitySemanticsNodes(activity).first { node ->
                node.config.contains(SemanticsActions.SetText)
            }
            searchInputAgain.config[SemanticsActions.OnClick].action?.invoke()
            repeat(12) { pumpFrames(activity, frameClock) }
            activity.onBackPressedDispatcher.onBackPressed()
            repeat(12) { pumpFrames(activity, frameClock) }

            assertTrue("Back while searching should not dismiss side pane", paneController.isOpen)
            val afterBackTexts = collectAllTexts(activity)
            assertTrue(
                "Permissions button should return after back: $afterBackTexts",
                afterBackTexts.any { it == permissionsLabel },
            )
            assertTrue(
                "Settings button should return after back: $afterBackTexts",
                afterBackTexts.any { it == settingsLabel },
            )

            assertEquals(0, permissionsClicks)
            assertEquals(0, settingsClicks)
        } finally {
            recomposer.cancel()
            recomposeScope.cancel()
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
            controller.pause().stop().destroy()
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
        }
    }

    @Test
    fun sidePaneSearchShowsQueryTextAndClickableClearButton() = withPaneTest {
            activity, frameClock, scope, recomposer ->
        val allConversations = listOf(
            conversationSummary("conv-1", "周末计划", FIXED_NOW_MILLIS - 10_000L),
            conversationSummary("conv-2", "咖啡记录", FIXED_NOW_MILLIS - 20_000L),
        )
        var paneState by mutableStateOf(
            ConversationPaneUiState(
                conversations = allConversations,
                selectedConversationId = "conv-1",
                searchQuery = "",
            ),
        )
        mountPaneForTest(
            activity = activity,
            frameClock = frameClock,
            scope = scope,
            recomposer = recomposer,
            state = { paneState },
            onSearchChange = { rawQuery ->
                val query = rawQuery.trim()
                paneState = paneState.copy(
                    searchQuery = rawQuery,
                    conversations = if (query.isBlank()) {
                        allConversations
                    } else {
                        allConversations.filter { it.title.contains(query) || it.preview.contains(query) }
                    },
                )
            },
        )
        repeat(6) { pumpFrames(activity, frameClock) }

        val placeholder = activity.getString(R.string.conversation_search_hint)
        val clearDescription = activity.getString(R.string.page_clear_84fcd7)
        val cancelLabel = activity.getString(R.string.action_cancel)

        // 收起态仅显示占位符，空查询时不渲染清除按钮。
        val collapsedTexts = collectAllTexts(activity)
        assertTrue("Expected placeholder before search: $collapsedTexts", collapsedTexts.contains(placeholder))
        assertTrue(
            "Clear button must stay hidden for empty query",
            collectActivitySemanticsNodes(activity).none { node ->
                node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().contains(clearDescription)
            },
        )

        // 无障碍点击输入框展开搜索。
        val collapsedField = collectActivitySemanticsNodes(activity).first { node ->
            node.config.contains(SemanticsActions.SetText)
        }
        assertEquals(true, collapsedField.config[SemanticsActions.OnClick].action?.invoke())
        repeat(8) { pumpFrames(activity, frameClock) }
        assertTrue(
            "Cancel button should appear when expanded",
            collectAllTexts(activity).contains(cancelLabel),
        )

        // 输入查询：输入节点暴露真实文本、占位符隐藏、列表按查询过滤。
        val expandedField = collectActivitySemanticsNodes(activity).first { node ->
            node.config.contains(SemanticsActions.SetText)
        }
        assertEquals(
            true,
            expandedField.config[SemanticsActions.SetText].action?.invoke(AnnotatedString("咖啡")),
        )
        repeat(6) { pumpFrames(activity, frameClock) }
        assertEquals("咖啡", paneState.searchQuery)

        val queryField = collectActivitySemanticsNodes(activity).first { node ->
            node.config.contains(SemanticsActions.SetText)
        }
        assertEquals(
            "Search field must expose the typed query text",
            "咖啡",
            queryField.config.getOrNull(SemanticsProperties.EditableText)?.text,
        )
        assertTrue(
            "Search query text must be laid out with non-zero bounds: ${queryField.boundsInWindow}",
            queryField.boundsInWindow.width > 0f && queryField.boundsInWindow.height > 0f,
        )
        val filteredTexts = collectAllTexts(activity)
        assertFalse("Placeholder must hide once query is non-empty: $filteredTexts", filteredTexts.contains(placeholder))
        assertTrue("Filtered result should remain visible: $filteredTexts", filteredTexts.contains("咖啡记录"))
        assertFalse("Non-matching conversation should be filtered out: $filteredTexts", filteredTexts.contains("周末计划"))

        // SearchBoxClear 必须可见、 bounds 非 0 且可点击清空。
        val clearNode = collectActivitySemanticsNodes(activity).firstOrNull { node ->
            node.config.contains(SemanticsActions.OnClick) &&
                node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it == clearDescription }
        } ?: error("Expected clickable clear button with description '$clearDescription'")
        assertTrue(
            "Clear button must have non-zero bounds (not clipped): ${clearNode.boundsInWindow}",
            clearNode.boundsInWindow.width > 0f && clearNode.boundsInWindow.height > 0f,
        )
        assertEquals(true, clearNode.config[SemanticsActions.OnClick].action?.invoke())
        repeat(6) { pumpFrames(activity, frameClock) }

        assertEquals("Clear button must reset query", "", paneState.searchQuery)
        val clearedField = collectActivitySemanticsNodes(activity).first { node ->
            node.config.contains(SemanticsActions.SetText)
        }
        assertEquals("", clearedField.config.getOrNull(SemanticsProperties.EditableText)?.text)
        val restoredTexts = collectAllTexts(activity)
        assertTrue("Placeholder should return after clearing: $restoredTexts", restoredTexts.contains(placeholder))
        assertTrue("All conversations should reappear after clearing: $restoredTexts", restoredTexts.contains("周末计划"))
        assertTrue(restoredTexts.contains("咖啡记录"))
        assertTrue("Search should stay expanded after clearing", restoredTexts.contains(cancelLabel))
    }

    @Test
    fun sidePaneMultiSelectAllowsBatchDeleteAndBackExitsSelection() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = controller.get()
        val frameClock = BroadcastFrameClock()
        val recomposeScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + frameClock)
        val recomposer = Recomposer(recomposeScope.coroutineContext)

        val conversations = listOf(
            ConversationSummaryUi(
                id = "conv-1",
                title = "第一条对话",
                preview = "内容一",
                timeLabel = "今天",
                updatedAtMillis = System.currentTimeMillis(),
                mode = ConversationModeUi.Chat,
            ),
            ConversationSummaryUi(
                id = "conv-2",
                title = "第二条对话",
                preview = "内容二",
                timeLabel = "今天",
                updatedAtMillis = System.currentTimeMillis() - 1_000L,
                mode = ConversationModeUi.Chat,
            ),
        )
        var paneState by mutableStateOf(
            ConversationPaneUiState(
                conversations = conversations,
                selectedConversationId = "conv-1",
                searchQuery = "",
            ),
        )
        val paneController = ConversationPaneState(initialOpen = true)
        var deletedIds: List<String> = emptyList()

        try {
            mountWithDeterministicRecomposer(activity, recomposeScope, recomposer) {
                AgentAppTheme(appearance = AppearanceSettings(themeMode = AppearanceThemeMode.LIGHT)) {
                    ConversationSidePaneScaffold(
                        state = paneState,
                        paneState = paneController,
                        backHandlerEnabled = true,
                        onSearchChange = {},
                        onConversationSelected = {},
                        onConversationTogglePin = {},
                        onConversationRename = {},
                        onConversationExport = {},
                        onConversationDelete = {},
                        onConversationsDelete = { targets, onConfirmed ->
                            deletedIds = targets.map { it.id }
                            paneState = paneState.copy(
                                conversations = paneState.conversations.filterNot { it.id in deletedIds },
                            )
                            onConfirmed()
                        },
                        onOpenSettings = {},
                        onOpenModelProviders = {},
                        onOpenPermissions = {},
                    ) {
                        Box(Modifier.fillMaxSize())
                    }
                }
            }
            repeat(6) { pumpFrames(activity, frameClock) }

            fun rowTopY(title: String): Float =
                collectActivitySemanticsNodes(activity)
                    .first { node ->
                        node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == title }
                    }
                    .boundsInWindow.top

            val beforeFirstY = rowTopY("第一条对话")
            val beforeSecondY = rowTopY("第二条对话")

            // 通过选中行的「更多」菜单进入多选模式
            clickByLabel(activity, activity.getString(R.string.action_more))
            repeat(6) { pumpFrames(activity, frameClock) }
            clickByLabel(activity, activity.getString(R.string.action_multi_select))
            repeat(10) { pumpFrames(activity, frameClock) }

            val selectAllLabel = activity.getString(R.string.conversation_select_all)
            assertTrue("Expected select all action in multi-select mode", collectAllTexts(activity).any { it == selectAllLabel })
            assertEquals("Row 1 Y must stay invariant entering selection", beforeFirstY, rowTopY("第一条对话"), 0.01f)
            assertEquals("Row 2 Y must stay invariant entering selection", beforeSecondY, rowTopY("第二条对话"), 0.01f)

            // 取消退出多选：每一帧及最终静止态纵向坐标均不跳动
            clickByLabel(activity, activity.getString(R.string.action_cancel))
            repeat(12) {
                pumpFrames(activity, frameClock)
                assertEquals("Row 1 Y must not jitter during exit", beforeFirstY, rowTopY("第一条对话"), 0.01f)
                assertEquals("Row 2 Y must not jitter during exit", beforeSecondY, rowTopY("第二条对话"), 0.01f)
            }
            assertFalse("Should exit selection mode after cancel", collectAllTexts(activity).any { it == selectAllLabel })

            // 再次进入多选，点击全选并触发批量删除
            clickByLabel(activity, activity.getString(R.string.action_more))
            repeat(6) { pumpFrames(activity, frameClock) }
            clickByLabel(activity, activity.getString(R.string.action_multi_select))
            repeat(8) { pumpFrames(activity, frameClock) }
            clickByLabel(activity, selectAllLabel)
            repeat(4) { pumpFrames(activity, frameClock) }
            val deleteTwoLabel = activity.resources.getQuantityString(R.plurals.conversation_batch_delete_action, 2, 2)
            clickByLabel(activity, deleteTwoLabel)
            repeat(6) { pumpFrames(activity, frameClock) }

            assertEquals(listOf("conv-1", "conv-2"), deletedIds)
            assertTrue("Multi-select batch delete should keep side pane open", paneController.isOpen)
            assertFalse("Should exit selection mode after confirm", collectAllTexts(activity).any { it == selectAllLabel })
        } finally {
            recomposer.cancel()
            recomposeScope.cancel()
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
            controller.pause().stop().destroy()
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
        }
    }

    @Test
    fun projectSectionExpandsInlineChatsSupportsNewChatAndBatchMove() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        val frameClock = BroadcastFrameClock()
        val recomposeScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + frameClock)
        val recomposer = Recomposer(recomposeScope.coroutineContext)

        val conversations = listOf(
            ConversationSummaryUi(
                id = "conv-project",
                title = "项目内开发讨论",
                preview = "编写 Kotlin 模块",
                timeLabel = "今天",
                updatedAtMillis = System.currentTimeMillis(),
                mode = ConversationModeUi.Chat,
                projectId = "proj-1",
                projectName = "Eta 客户端",
            ),
            ConversationSummaryUi(
                id = "conv-plain",
                title = "日常随手问",
                preview = "今天天气",
                timeLabel = "今天",
                updatedAtMillis = System.currentTimeMillis() - 1_000L,
                mode = ConversationModeUi.Chat,
            ),
        )
        var paneState by mutableStateOf(
            ConversationPaneUiState(
                conversations = conversations,
                selectedConversationId = "conv-plain",
                searchQuery = "",
                projects = listOf(
                    ProjectSummaryUi(
                        id = "proj-1",
                        name = "Eta 客户端",
                        workingDirLabel = "/workspace/eta",
                        conversationCount = 1,
                    ),
                ),
            ),
        )
        var selectedConversationId: String? = null
        var newProjectChatId: String? = null
        var createProjectClicked = false
        var batchMovedIds: List<String> = emptyList()

        try {
            mountWithDeterministicRecomposer(activity, recomposeScope, recomposer) {
                AgentAppTheme(appearance = AppearanceSettings(themeMode = AppearanceThemeMode.LIGHT)) {
                    ConversationSidePaneScaffold(
                        state = paneState,
                        paneState = rememberConversationPaneState(initialOpen = true),
                        backHandlerEnabled = true,
                        onSearchChange = {},
                        onConversationSelected = { selectedConversationId = it },
                        onConversationTogglePin = {},
                        onConversationRename = {},
                        onConversationExport = {},
                        onConversationDelete = {},
                        onCreateProject = { createProjectClicked = true },
                        onProjectNewConversation = { newProjectChatId = it },
                        onConversationsMoveToProject = { targets, onDone ->
                            batchMovedIds = targets.map { it.id }
                            onDone()
                        },
                        onOpenSettings = {},
                        onOpenModelProviders = {},
                        onOpenPermissions = {},
                    ) {
                        Box(Modifier.fillMaxSize())
                    }
                }
            }
            repeat(6) { pumpFrames(activity, frameClock) }

            val initialTexts = collectAllTexts(activity)
            assertTrue("Expected project section", initialTexts.contains(activity.getString(R.string.project_section_title)))
            assertTrue("Expected project item", initialTexts.contains("Eta 客户端"))
            assertTrue("Expected standalone chat in history", initialTexts.contains("日常随手问"))
            assertFalse("Collapsed project chat should stay hidden until expanded", initialTexts.contains("项目内开发讨论"))

            // 标题右侧新建项目按钮
            clickByLabel(activity, activity.getString(R.string.project_create))
            assertEquals(true, createProjectClicked)

            // 点击项目行右侧 + 直接在该项目下新建对话
            clickByLabel(activity, activity.getString(R.string.project_new_chat_desc, "Eta 客户端"))
            repeat(6) { pumpFrames(activity, frameClock) }
            assertEquals("proj-1", newProjectChatId)

            // 项目已展开，子对话直接可见且点击直达对话
            val expandedTexts = collectAllTexts(activity)
            assertTrue("Expanded project chat must appear inline", expandedTexts.contains("项目内开发讨论"))
            clickByLabel(activity, "项目内开发讨论")
            assertEquals("conv-project", selectedConversationId)

            // 再次点击项目行折叠子对话
            clickByLabel(activity, "Eta 客户端")
            repeat(6) { pumpFrames(activity, frameClock) }
            assertFalse("Re-collapsed project chat should hide again", collectAllTexts(activity).contains("项目内开发讨论"))

            // 进入多选模式并触发底部「移动」
            clickByLabel(activity, activity.getString(R.string.action_more))
            repeat(6) { pumpFrames(activity, frameClock) }
            clickByLabel(activity, activity.getString(R.string.action_multi_select))
            repeat(10) { pumpFrames(activity, frameClock) }
            clickByLabel(activity, activity.getString(R.string.project_move_batch_action))
            repeat(10) { pumpFrames(activity, frameClock) }
            assertEquals(listOf("conv-plain"), batchMovedIds)

            // 搜索态下项目内对话应当可见并带出项目名
            paneState = paneState.copy(searchQuery = "项目")
            repeat(12) { pumpFrames(activity, frameClock) }
            val searchTexts = collectAllTexts(activity)
            assertTrue(
                "Project chat must appear in search results: $searchTexts",
                searchTexts.contains("项目内开发讨论"),
            )
            assertTrue(
                "Project label must appear in search results: $searchTexts",
                searchTexts.contains("Eta 客户端"),
            )
        } finally {
            recomposer.cancel()
            recomposeScope.cancel()
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
            controller.pause().stop().destroy()
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
        }
    }

    @Test
    fun historySectionGroupsUnprojectedConversationsByTimeAndHidesEmptyBuckets() = withPaneTest {
            activity, frameClock, scope, recomposer ->
        var paneState by mutableStateOf(
            ConversationPaneUiState(
                conversations = listOf(
                    conversationSummary("conv-today-new", "今天新会话", FIXED_NOW_MILLIS - 60_000L),
                    conversationSummary("conv-today-old", "今天旧会话", FIXED_NOW_MILLIS - 120_000L),
                    conversationSummary("conv-yesterday", "昨天会话", utcMillis(2026, Calendar.JULY, 3, 23, 0)),
                    conversationSummary("conv-last7", "近七天会话", utcMillis(2026, Calendar.JUNE, 29, 8, 0)),
                    conversationSummary("conv-earlier", "更早会话", utcMillis(2026, Calendar.JUNE, 20, 8, 0)),
                    conversationSummary("conv-invalid", "异常时间会话", 0L),
                ),
                selectedConversationId = "conv-today-new",
                searchQuery = "",
            ),
        )
        mountPaneForTest(activity, frameClock, scope, recomposer, state = { paneState })
        repeat(6) { pumpFrames(activity, frameClock) }

        val todayLabel = activity.getString(R.string.conversation_section_today)
        val yesterdayLabel = activity.getString(R.string.conversation_section_yesterday)
        val last7Label = activity.getString(R.string.conversation_section_last_7_days)
        val earlierLabel = activity.getString(R.string.conversation_section_earlier)
        val texts = collectAllTexts(activity)
        for (label in listOf(todayLabel, yesterdayLabel, last7Label, earlierLabel)) {
            assertTrue("Expected time section header $label: $texts", texts.contains(label))
        }
        assertTrue(nodeTopY(activity, todayLabel) < nodeTopY(activity, yesterdayLabel))
        assertTrue(nodeTopY(activity, yesterdayLabel) < nodeTopY(activity, last7Label))
        assertTrue(nodeTopY(activity, last7Label) < nodeTopY(activity, earlierLabel))
        assertTrue(nodeTopY(activity, "今天新会话") < nodeTopY(activity, "今天旧会话"))
        assertTrue(nodeTopY(activity, "今天旧会话") < nodeTopY(activity, yesterdayLabel))
        assertTrue(nodeTopY(activity, "昨天会话") < nodeTopY(activity, last7Label))
        assertTrue(nodeTopY(activity, "近七天会话") < nodeTopY(activity, earlierLabel))
        assertTrue(nodeTopY(activity, "更早会话") < nodeTopY(activity, "异常时间会话"))

        paneState = paneState.copy(
            conversations = paneState.conversations.filterNot { it.id == "conv-last7" },
        )
        repeat(6) { pumpFrames(activity, frameClock) }
        val filteredTexts = collectAllTexts(activity)
        assertFalse("Empty Last 7 days bucket must be hidden: $filteredTexts", filteredTexts.contains(last7Label))
        assertFalse(filteredTexts.contains("近七天会话"))
        assertTrue(filteredTexts.contains(todayLabel))
        assertTrue(filteredTexts.contains(yesterdayLabel))
        assertTrue(filteredTexts.contains(earlierLabel))
    }

    @Test
    fun timeSectionCollapseStateTogglesAndPersistsStableKeysAcrossLocaleChanges() = withPaneTest {
            activity, frameClock, scope, recomposer ->
        var paneState by mutableStateOf(
            ConversationPaneUiState(
                conversations = listOf(
                    conversationSummary("conv-today", "今天会话", FIXED_NOW_MILLIS - 60_000L),
                    conversationSummary("conv-yesterday", "昨天会话", utcMillis(2026, Calendar.JULY, 3, 9, 0)),
                ),
                selectedConversationId = "conv-today",
                searchQuery = "",
            ),
        )
        mountPaneForTest(activity, frameClock, scope, recomposer, state = { paneState })
        repeat(6) { pumpFrames(activity, frameClock) }

        val todayLabel = activity.getString(R.string.conversation_section_today)
        clickByLabel(activity, todayLabel)
        repeat(4) { pumpFrames(activity, frameClock) }
        val collapsedTexts = collectAllTexts(activity)
        assertTrue(collapsedTexts.contains(todayLabel))
        assertFalse("Collapsed Today items should be hidden", collapsedTexts.contains("今天会话"))
        assertTrue("Other buckets stay expanded", collapsedTexts.contains("昨天会话"))

        // 折叠状态下切换 locale 并重组：标题本地化更新，折叠状态不丢失。
        @Suppress("DEPRECATION")
        val resources = activity.resources
        val zhConfig = Configuration(resources.configuration).apply {
            setLocale(Locale.SIMPLIFIED_CHINESE)
        }
        @Suppress("DEPRECATION")
        resources.updateConfiguration(zhConfig, resources.displayMetrics)
        paneState = paneState.copy(selectedConversationId = "conv-yesterday")
        repeat(6) { pumpFrames(activity, frameClock) }
        val zhTodayLabel = activity.getString(R.string.conversation_section_today)
        assertEquals("今天", zhTodayLabel)
        val localizedTexts = collectAllTexts(activity)
        assertTrue(localizedTexts.contains(zhTodayLabel))
        assertFalse("Collapsed state must survive locale change", localizedTexts.contains("今天会话"))
        assertTrue(localizedTexts.contains("昨天会话"))

        clickByLabel(activity, zhTodayLabel)
        repeat(4) { pumpFrames(activity, frameClock) }
        assertTrue(collectAllTexts(activity).contains("今天会话"))

        val state = ConversationTimeSectionCollapseState()
        state.toggle(ConversationTimeBucket.TODAY)
        state.toggle(ConversationTimeBucket.EARLIER)
        val saved = with(ConversationTimeSectionCollapseState.Saver) {
            SaverScope { true }.save(state)
        }
        assertEquals(listOf("today", "earlier"), saved)
        val restored = requireNotNull(
            ConversationTimeSectionCollapseState.Saver.restore(requireNotNull(saved)),
        )
        assertTrue(restored.isCollapsed(ConversationTimeBucket.TODAY))
        assertFalse(restored.isCollapsed(ConversationTimeBucket.YESTERDAY))
        assertTrue(restored.isCollapsed(ConversationTimeBucket.EARLIER))
        restored.expand(ConversationTimeBucket.TODAY)
        assertFalse(restored.isCollapsed(ConversationTimeBucket.TODAY))
    }

    @Test
    fun selectedUnprojectedConversationSectionAutoExpandsOnSelectionChange() = withPaneTest {
            activity, frameClock, scope, recomposer ->
        var paneState by mutableStateOf(
            ConversationPaneUiState(
                conversations = listOf(
                    conversationSummary("conv-today", "今天会话", FIXED_NOW_MILLIS - 60_000L),
                    conversationSummary("conv-yesterday-1", "昨天会话一", utcMillis(2026, Calendar.JULY, 3, 23, 0)),
                    conversationSummary("conv-yesterday-2", "昨天会话二", utcMillis(2026, Calendar.JULY, 3, 20, 0)),
                ),
                selectedConversationId = "conv-today",
                searchQuery = "",
            ),
        )
        mountPaneForTest(activity, frameClock, scope, recomposer, state = { paneState })
        repeat(6) { pumpFrames(activity, frameClock) }

        val yesterdayLabel = activity.getString(R.string.conversation_section_yesterday)
        clickByLabel(activity, yesterdayLabel)
        repeat(4) { pumpFrames(activity, frameClock) }
        assertFalse(collectAllTexts(activity).contains("昨天会话一"))

        paneState = paneState.copy(selectedConversationId = "conv-yesterday-1")
        repeat(6) { pumpFrames(activity, frameClock) }
        assertTrue(
            "Selected conversation's section should auto-expand",
            collectAllTexts(activity).contains("昨天会话一"),
        )

        // 用户手动折叠后保持折叠，直到再次切换选中会话。
        clickByLabel(activity, yesterdayLabel)
        repeat(4) { pumpFrames(activity, frameClock) }
        assertFalse(collectAllTexts(activity).contains("昨天会话一"))

        paneState = paneState.copy(selectedConversationId = "conv-yesterday-2")
        repeat(6) { pumpFrames(activity, frameClock) }
        val expandedTexts = collectAllTexts(activity)
        assertTrue("Selection change within same bucket should auto-expand", expandedTexts.contains("昨天会话二"))
        assertTrue(expandedTexts.contains("昨天会话一"))
    }

    @Test
    fun searchModeKeepsFlatHistoryWithoutTimeSections() = withPaneTest {
            activity, frameClock, scope, recomposer ->
        var paneState by mutableStateOf(
            ConversationPaneUiState(
                conversations = listOf(
                    conversationSummary("conv-pinned", "置顶会话", FIXED_NOW_MILLIS - 10_000L, isPinned = true),
                    conversationSummary(
                        "conv-project",
                        "项目内会话",
                        utcMillis(2026, Calendar.JULY, 3, 10, 0),
                        projectId = "proj-1",
                        projectName = "Eta 客户端",
                    ),
                    conversationSummary("conv-plain-today", "今天独立会话", FIXED_NOW_MILLIS - 60_000L),
                    conversationSummary("conv-plain-yesterday", "昨天独立会话", utcMillis(2026, Calendar.JULY, 3, 9, 0)),
                ),
                selectedConversationId = "conv-plain-today",
                searchQuery = "",
                projects = listOf(
                    ProjectSummaryUi(id = "proj-1", name = "Eta 客户端", conversationCount = 1),
                ),
            ),
        )
        mountPaneForTest(activity, frameClock, scope, recomposer, state = { paneState })
        repeat(6) { pumpFrames(activity, frameClock) }

        val initialTexts = collectAllTexts(activity)
        assertTrue(initialTexts.contains(activity.getString(R.string.conversation_section_today)))
        assertFalse(initialTexts.contains("项目内会话"))

        paneState = paneState.copy(searchQuery = "会话")
        repeat(6) { pumpFrames(activity, frameClock) }
        val searchTexts = collectAllTexts(activity)
        for (label in listOf(
            activity.getString(R.string.conversation_section_today),
            activity.getString(R.string.conversation_section_yesterday),
            activity.getString(R.string.conversation_section_last_7_days),
            activity.getString(R.string.conversation_section_earlier),
        )) {
            assertFalse("Search mode must not show time section $label", searchTexts.contains(label))
        }
        assertTrue(searchTexts.contains("项目内会话"))
        assertTrue("Search results should keep project badge", searchTexts.contains("Eta 客户端"))
        assertTrue(searchTexts.contains("今天独立会话"))
        assertTrue(searchTexts.contains("昨天独立会话"))
        assertTrue(searchTexts.contains("置顶会话"))
        assertFalse(searchTexts.contains(activity.getString(R.string.project_section_title)))
    }

    @Test
    fun pinnedAndProjectConversationsAreNotRepeatedInTimeSections() = withPaneTest {
            activity, frameClock, scope, recomposer ->
        var paneState by mutableStateOf(
            ConversationPaneUiState(
                conversations = listOf(
                    conversationSummary("conv-pinned", "置顶会话", FIXED_NOW_MILLIS - 10_000L, isPinned = true),
                    conversationSummary(
                        "conv-project",
                        "项目内会话",
                        FIXED_NOW_MILLIS - 20_000L,
                        projectId = "proj-1",
                        projectName = "Eta 客户端",
                    ),
                    conversationSummary("conv-plain", "独立会话", FIXED_NOW_MILLIS - 60_000L),
                ),
                selectedConversationId = "conv-plain",
                searchQuery = "",
                projects = listOf(
                    ProjectSummaryUi(id = "proj-1", name = "Eta 客户端", conversationCount = 1),
                ),
            ),
        )
        mountPaneForTest(activity, frameClock, scope, recomposer, state = { paneState })
        repeat(6) { pumpFrames(activity, frameClock) }
        clickByLabel(activity, "Eta 客户端")
        repeat(6) { pumpFrames(activity, frameClock) }

        val texts = collectAllTexts(activity)
        assertEquals(1, texts.count { it == "置顶会话" })
        assertEquals(1, texts.count { it == "项目内会话" })
        assertEquals(1, texts.count { it == "独立会话" })
        val historyTop = nodeTopY(activity, activity.getString(R.string.conversation_section_history))
        assertTrue(nodeTopY(activity, "项目内会话") < historyTop)
        assertTrue(nodeTopY(activity, "独立会话") > nodeTopY(activity, activity.getString(R.string.conversation_section_today)))
    }

    @Test
    fun historyEmptyStateIgnoresPinnedAndProjectConversations() = withPaneTest {
            activity, frameClock, scope, recomposer ->
        var paneState by mutableStateOf(
            ConversationPaneUiState(
                conversations = listOf(
                    conversationSummary("conv-pinned", "置顶会话", FIXED_NOW_MILLIS - 10_000L, isPinned = true),
                    conversationSummary(
                        "conv-project",
                        "项目内会话",
                        FIXED_NOW_MILLIS - 20_000L,
                        projectId = "proj-1",
                        projectName = "Eta 客户端",
                    ),
                ),
                selectedConversationId = "conv-pinned",
                searchQuery = "",
                projects = listOf(
                    ProjectSummaryUi(id = "proj-1", name = "Eta 客户端", conversationCount = 1),
                ),
            ),
        )
        mountPaneForTest(activity, frameClock, scope, recomposer, state = { paneState })
        repeat(6) { pumpFrames(activity, frameClock) }

        val texts = collectAllTexts(activity)
        assertFalse(texts.contains(activity.getString(R.string.conversation_section_history)))
        assertFalse(texts.contains(activity.getString(R.string.conversation_section_today)))
        assertFalse(texts.contains(activity.getString(R.string.conversation_empty)))
        assertFalse(texts.contains(activity.getString(R.string.conversation_empty_hint)))
        assertTrue(texts.contains("置顶会话"))
        assertTrue(texts.contains("Eta 客户端"))

        paneState = paneState.copy(
            conversations = listOf(paneState.conversations.first()),
            projects = emptyList(),
        )
        repeat(4) { pumpFrames(activity, frameClock) }
        val pinnedOnlyTexts = collectAllTexts(activity)
        assertFalse(pinnedOnlyTexts.contains(activity.getString(R.string.conversation_empty)))
        assertFalse(pinnedOnlyTexts.contains(activity.getString(R.string.conversation_section_history)))
    }

    @Test
    fun multiSelectForcesTimeSectionsExpandedAndSelectAllIncludesEveryConversation() = withPaneTest {
            activity, frameClock, scope, recomposer ->
        var paneState by mutableStateOf(
            ConversationPaneUiState(
                conversations = listOf(
                    conversationSummary("conv-today", "今天会话", FIXED_NOW_MILLIS - 60_000L),
                    conversationSummary("conv-yesterday", "昨天会话", utcMillis(2026, Calendar.JULY, 3, 9, 0)),
                    conversationSummary("conv-last7", "近七天会话", utcMillis(2026, Calendar.JUNE, 29, 9, 0)),
                    conversationSummary("conv-earlier", "更早会话", utcMillis(2026, Calendar.JUNE, 20, 9, 0)),
                ),
                selectedConversationId = "conv-today",
                searchQuery = "",
            ),
        )
        var deletedIds: List<String> = emptyList()
        mountPaneForTest(
            activity = activity,
            frameClock = frameClock,
            scope = scope,
            recomposer = recomposer,
            state = { paneState },
            onConversationsDelete = { targets, onConfirmed ->
                deletedIds = targets.map { it.id }
                onConfirmed()
            },
        )
        repeat(6) { pumpFrames(activity, frameClock) }

        val yesterdayLabel = activity.getString(R.string.conversation_section_yesterday)
        val earlierLabel = activity.getString(R.string.conversation_section_earlier)
        clickByLabel(activity, yesterdayLabel)
        clickByLabel(activity, earlierLabel)
        repeat(4) { pumpFrames(activity, frameClock) }
        val collapsedTexts = collectAllTexts(activity)
        assertFalse(collapsedTexts.contains("昨天会话"))
        assertFalse(collapsedTexts.contains("更早会话"))

        clickByLabel(activity, activity.getString(R.string.action_more))
        repeat(6) { pumpFrames(activity, frameClock) }
        clickByLabel(activity, activity.getString(R.string.action_multi_select))
        repeat(10) { pumpFrames(activity, frameClock) }

        val selectAllLabel = activity.getString(R.string.conversation_select_all)
        val selectionTexts = collectAllTexts(activity)
        assertTrue(selectionTexts.contains(selectAllLabel))
        assertTrue("Collapsed section must force expand in multi-select", selectionTexts.contains("昨天会话"))
        assertTrue("Collapsed section must force expand in multi-select", selectionTexts.contains("更早会话"))

        clickByLabel(activity, selectAllLabel)
        repeat(4) { pumpFrames(activity, frameClock) }
        val deleteFourLabel = activity.resources.getQuantityString(
            R.plurals.conversation_batch_delete_action,
            4,
            4,
        )
        clickByLabel(activity, deleteFourLabel)
        repeat(6) { pumpFrames(activity, frameClock) }

        assertEquals(4, deletedIds.size)
        assertEquals(
            setOf("conv-today", "conv-yesterday", "conv-last7", "conv-earlier"),
            deletedIds.toSet(),
        )
        val afterTexts = collectAllTexts(activity)
        assertFalse(afterTexts.contains(selectAllLabel))
        assertFalse("Previously collapsed section should collapse again", afterTexts.contains("昨天会话"))
        assertFalse("Previously collapsed section should collapse again", afterTexts.contains("更早会话"))
        assertTrue(afterTexts.contains("今天会话"))
    }

    private fun withPaneTest(
        block: (ComponentActivity, BroadcastFrameClock, CoroutineScope, Recomposer) -> Unit,
    ) {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = controller.get()
        val frameClock = BroadcastFrameClock()
        val recomposeScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + frameClock)
        val recomposer = Recomposer(recomposeScope.coroutineContext)
        try {
            block(activity, frameClock, recomposeScope, recomposer)
        } finally {
            recomposer.cancel()
            recomposeScope.cancel()
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
            controller.pause().stop().destroy()
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
        }
    }

    private fun mountPaneForTest(
        activity: ComponentActivity,
        frameClock: BroadcastFrameClock,
        scope: CoroutineScope,
        recomposer: Recomposer,
        state: () -> ConversationPaneUiState,
        nowMillis: Long = FIXED_NOW_MILLIS,
        timeZone: TimeZone = FIXED_TIME_ZONE,
        onConversationSelected: (String) -> Unit = {},
        onConversationsDelete: (List<ConversationSummaryUi>, () -> Unit) -> Unit = { _, _ -> },
        onSearchChange: (String) -> Unit = {},
    ) {
        mountWithDeterministicRecomposer(activity, scope, recomposer) {
            AgentAppTheme(appearance = AppearanceSettings(themeMode = AppearanceThemeMode.LIGHT)) {
                ConversationSidePaneScaffold(
                    state = state(),
                    paneState = rememberConversationPaneState(initialOpen = true),
                    backHandlerEnabled = true,
                    onSearchChange = onSearchChange,
                    onConversationSelected = onConversationSelected,
                    onConversationTogglePin = {},
                    onConversationRename = {},
                    onConversationExport = {},
                    onConversationDelete = {},
                    onConversationsDelete = onConversationsDelete,
                    onOpenSettings = {},
                    onOpenModelProviders = {},
                    onOpenPermissions = {},
                    nowMillis = nowMillis,
                    timeZone = timeZone,
                ) {
                    Box(Modifier.fillMaxSize())
                }
            }
        }
    }

    private fun conversationSummary(
        id: String,
        title: String,
        updatedAtMillis: Long,
        isPinned: Boolean = false,
        projectId: String? = null,
        projectName: String? = null,
    ): ConversationSummaryUi = ConversationSummaryUi(
        id = id,
        title = title,
        preview = "预览",
        timeLabel = "今天",
        updatedAtMillis = updatedAtMillis,
        mode = ConversationModeUi.Chat,
        isPinned = isPinned,
        projectId = projectId,
        projectName = projectName,
    )

    private fun nodeTopY(activity: ComponentActivity, text: String): Float =
        collectActivitySemanticsNodes(activity)
            .first { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == text }
            }
            .boundsInWindow.top

    private companion object {
        val FIXED_TIME_ZONE: TimeZone = TimeZone.getTimeZone("UTC")
        val FIXED_NOW_MILLIS: Long = utcMillis(2026, Calendar.JULY, 4, 12, 0)

        fun utcMillis(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
            Calendar.getInstance(FIXED_TIME_ZONE).apply {
                clear()
                set(year, month, day, hour, minute, 0)
            }.timeInMillis
    }

    private fun mountWithDeterministicRecomposer(
        activity: ComponentActivity,
        scope: CoroutineScope,
        recomposer: Recomposer,
        content: @Composable () -> Unit,
    ) {
        scope.launch { recomposer.runRecomposeAndApplyChanges() }
        val composeView = ComposeView(activity).apply {
            setParentCompositionContext(recomposer)
            setContent(content)
        }
        activity.setContentView(composeView)
    }

    private fun collectAllTexts(activity: ComponentActivity): List<String> =
        collectActivitySemanticsNodes(activity).flatMap { node ->
            (node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }) +
                node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
        }

    private fun clickByLabel(activity: ComponentActivity, label: String) {
        val nodes = collectActivitySemanticsNodes(activity)
        val target = nodes.firstOrNull { node ->
            node.config.contains(SemanticsActions.OnClick) && (
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label } ||
                    node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it == label }
                )
        } ?: error("Expected clickable node with label '$label'")
        val clicked = target.config[SemanticsActions.OnClick].action?.invoke()
        assertEquals(true, clicked)
    }

    private fun pumpFrames(activity: ComponentActivity, frameClock: BroadcastFrameClock) {
        val looper = shadowOf(Looper.getMainLooper())
        repeat(4) {
            Snapshot.sendApplyNotifications()
            looper.idle()
            ShadowLooper.idleMainLooper(16, TimeUnit.MILLISECONDS)
            frameClock.sendFrame(SystemClock.uptimeMillis() * 1_000_000L)
            measureAndLayoutActivity(activity)
            looper.idle()
        }
    }

    private fun measureAndLayoutActivity(activity: ComponentActivity) {
        val decor = activity.window.decorView
        forceLayoutTree(decor)
        val widthSpec = View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY)
        val heightSpec = View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY)
        decor.measure(widthSpec, heightSpec)
        decor.layout(0, 0, 1080, 2400)
    }

    private fun forceLayoutTree(view: View) {
        view.forceLayout()
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                forceLayoutTree(view.getChildAt(i))
            }
        }
    }

    private fun collectActivitySemanticsNodes(
        activity: ComponentActivity,
        unmerged: Boolean = false,
    ): List<SemanticsNode> {
        val result = mutableListOf<SemanticsNode>()
        val wmg = Class.forName("android.view.WindowManagerGlobal").getMethod("getInstance").invoke(null)
        @Suppress("UNCHECKED_CAST")
        val views = wmg.javaClass.getDeclaredField("mViews").apply { isAccessible = true }.get(wmg) as List<*>
        val roots = views.filterIsInstance<View>() + activity.window.decorView
        roots.distinct().forEach { root -> result += collectSemanticsNodes(root, unmerged) }
        return result
    }

    private fun collectSemanticsNodes(root: View, unmerged: Boolean = false): List<SemanticsNode> {
        val result = mutableListOf<SemanticsNode>()
        fun visitView(view: View) {
            if (view is AbstractComposeView) {
                val child = view.getChildAt(0)
                if (child != null) {
                    runCatching {
                        val ownerField = child.javaClass.getMethod("getSemanticsOwner")
                        val semanticsOwner = ownerField.invoke(child)
                        val rootMethod = if (unmerged) "getUnmergedRootSemanticsNode" else "getRootSemanticsNode"
                        val rootNode = semanticsOwner.javaClass
                            .getMethod(rootMethod)
                            .invoke(semanticsOwner) as SemanticsNode
                        fun collect(node: SemanticsNode) {
                            result.add(node)
                            node.children.forEach(::collect)
                        }
                        collect(rootNode)
                    }
                }
            }
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) {
                    visitView(view.getChildAt(i))
                }
            }
        }
        visitView(root)
        return result
    }
}
