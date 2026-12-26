package io.github.qilaiwing.eta.ui.app

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.itos.coui.layout.Scaffold
import io.github.qilaiwing.eta.ui.coui.EtaAnchoredMenu
import io.github.qilaiwing.eta.ui.coui.EtaMenuItem
import com.itos.coui.theme.CouiTheme
import com.itos.coui.topappbar.CouiTopAppBarDefaults
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.data.model.ReasoningEffort
import io.github.qilaiwing.eta.data.model.TtsProvider
import io.github.qilaiwing.eta.data.repository.SpeechSettingsRepository
import io.github.qilaiwing.eta.ui.components.AdaptiveTopAppBar
import io.github.qilaiwing.eta.ui.components.AgentTopBarChatHeader
import io.github.qilaiwing.eta.ui.components.ChatImagePreviewHost
import io.github.qilaiwing.eta.ui.components.EtaTopBarIconButton
import io.github.qilaiwing.eta.ui.components.LocalChatImagePreviewer
import io.github.qilaiwing.eta.ui.components.RoleplayChatUi
import io.github.qilaiwing.eta.ui.components.TopBarBackButton
import io.github.qilaiwing.eta.ui.components.TopBarBackdrop
import io.github.qilaiwing.eta.ui.components.couiHorizontalScaffoldInsets
import io.github.qilaiwing.eta.ui.components.pane.ConversationPaneState
import io.github.qilaiwing.eta.ui.components.pane.ConversationSidePaneScaffold
import io.github.qilaiwing.eta.ui.coui.EtaIcons
import io.github.qilaiwing.eta.ui.coui.EtaTheme
import io.github.qilaiwing.eta.ui.layout.DockedConversationPaneMinWidth
import io.github.qilaiwing.eta.ui.layout.rememberIsWideScreen
import io.github.qilaiwing.eta.ui.layout.rememberWindowWidthDp
import io.github.qilaiwing.eta.ui.model.AgentModelPickerUiState
import io.github.qilaiwing.eta.ui.model.ConversationPaneUiState
import io.github.qilaiwing.eta.ui.model.ConversationSummaryUi
import io.github.qilaiwing.eta.ui.navigation.AppRoute
import kotlinx.coroutines.launch

/**
 * Agent App 统一壳层（COUI）：
 *
 * - 负责全局 COUI Scaffold、状态栏/横向安全边距与顶层工具栏。
 * - 首页工具栏保留历史入口、聊天标题与 COUI 溢出菜单，保持聊天舞台干净。
 * - 非首页子路由统一提供返回按钮与标题；Settings 由标准二级页骨架自己提供 TopAppBar。
 */
@Composable
internal fun AgentAppShell(
    currentRoute: AppRoute?,
    isCurrentRoute: Boolean,
    conversationPaneState: ConversationPaneUiState?,
    conversationPaneController: ConversationPaneState,
    onBack: () -> Unit,
    onSearchConversations: (String) -> Unit,
    onNewConversation: () -> Unit,
    onOpenTerminal: () -> Unit,
    onOpenBrowser: () -> Unit,
    onSelectConversation: (String) -> Unit,
    onConversationTogglePin: (ConversationSummaryUi) -> Unit,
    onConversationRename: (ConversationSummaryUi) -> Unit,
    onConversationExport: (ConversationSummaryUi) -> Unit,
    onConversationDelete: (ConversationSummaryUi) -> Unit,
    onConversationsDelete: (List<ConversationSummaryUi>, () -> Unit) -> Unit = { _, _ -> },
    onCreateProject: () -> Unit = {},
    onProjectNewConversation: (String) -> Unit = {},
    onProjectEdit: (String) -> Unit = {},
    onProjectDelete: (String) -> Unit = {},
    onOpenWorkspaceFiles: () -> Unit = {},
    onConversationMoveToProject: (ConversationSummaryUi) -> Unit = {},
    onConversationRemoveFromProject: (ConversationSummaryUi) -> Unit = {},
    onConversationsMoveToProject: (List<ConversationSummaryUi>, () -> Unit) -> Unit = { _, _ -> },
    onOpenScheduledTasks: () -> Unit = {},
    onOpenPermissions: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenModelProviders: () -> Unit,
    modifier: Modifier = Modifier,
    homeTitle: String? = null,
    homeCharacter: RoleplayChatUi? = null,
    homeModelPickerState: AgentModelPickerUiState? = null,
    isHomeStreaming: Boolean = false,
    homeReasoningEffort: ReasoningEffort = ReasoningEffort.DEFAULT,
    homeAvailableReasoningEfforts: List<ReasoningEffort> = emptyList(),
    onHomeReasoningEffortChange: (ReasoningEffort) -> Unit = {},
    hasPermissionAttention: Boolean = false,
    onHomeModelSelected: (String) -> Unit = {},
    onOpenCharacter: () -> Unit = {},
    onHomeNewConversationInContext: (() -> Unit)? = null,
    onEditCurrentProject: (() -> Unit)? = null,
    isDockedPaneExpanded: Boolean = true,
    onToggleDockedPane: (() -> Unit)? = null,
    content: @Composable (PaddingValues) -> Unit,
) {
    val isDockedMode = conversationPaneState != null &&
        currentRoute is AppRoute.Home &&
        rememberWindowWidthDp() >= DockedConversationPaneMinWidth
    val paneScope = rememberCoroutineScope()
    val handleToggleConversationPane: () -> Unit = {
        if (isDockedMode && onToggleDockedPane != null) {
            onToggleDockedPane()
        } else {
            paneScope.launch {
                if (conversationPaneController.isOpen || conversationPaneController.isRevealed) {
                    conversationPaneController.close()
                } else {
                    conversationPaneController.open()
                }
            }
        }
    }

    val pageContent: @Composable () -> Unit = {
        // 首页顶栏固定高度，不参与折叠；未绑定顶栏的滚动行为会吞掉聊天列表的单向滑动。
        val scrollBehavior = CouiTopAppBarDefaults.exitUntilCollapsedScrollBehavior(canScroll = { true })
        val surfaceColor = EtaTheme.colors.surface
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = surfaceColor,
            windowInsets = couiHorizontalScaffoldInsets(),
            topBar = {
                if (currentRoute !is AppRoute.Settings) {
                    AgentTopBar(
                        route = currentRoute,
                        isCurrentRoute = isCurrentRoute,
                        scrollBehavior = scrollBehavior.takeIf { currentRoute !is AppRoute.Home },
                        onBack = onBack,
                        onOpenConversationPane = handleToggleConversationPane,
                        isDockedSidebarExpanded = isDockedMode && isDockedPaneExpanded,
                        onNewConversation = onHomeNewConversationInContext ?: onNewConversation,
                        onOpenTerminal = onOpenTerminal,
                        onOpenBrowser = onOpenBrowser,
                        homeTitle = homeTitle,
                        homeCharacter = homeCharacter,
                        homeModelPickerState = homeModelPickerState,
                        isHomeStreaming = isHomeStreaming,
                        homeReasoningEffort = homeReasoningEffort,
                        homeAvailableReasoningEfforts = homeAvailableReasoningEfforts,
                        onHomeReasoningEffortChange = onHomeReasoningEffortChange,
                        onHomeModelSelected = onHomeModelSelected,
                        onOpenCharacter = onOpenCharacter,
                        onEditCurrentProject = onEditCurrentProject,
                    )
                }
            },
        ) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (currentRoute !is AppRoute.Home) {
                            Modifier.nestedScroll(scrollBehavior.nestedScrollConnection)
                        } else {
                            Modifier
                        },
                    ),
            ) {
                content(padding)
            }
        }
    }

    val shellContent: @Composable () -> Unit = {
        if (conversationPaneState != null && currentRoute is AppRoute.Home) {
            ConversationSidePaneScaffold(
                state = conversationPaneState,
                paneState = conversationPaneController,
                backHandlerEnabled = isCurrentRoute,
                onSearchChange = onSearchConversations,
                onNewConversation = onNewConversation,
                onConversationSelected = onSelectConversation,
                onConversationTogglePin = onConversationTogglePin,
                onConversationRename = onConversationRename,
                onConversationExport = onConversationExport,
                onConversationDelete = onConversationDelete,
                onConversationsDelete = onConversationsDelete,
                onCreateProject = onCreateProject,
                onProjectNewConversation = onProjectNewConversation,
                onProjectEdit = onProjectEdit,
                onProjectDelete = onProjectDelete,
                onOpenWorkspaceFiles = onOpenWorkspaceFiles,
                onOpenTerminal = onOpenTerminal,
                onConversationMoveToProject = onConversationMoveToProject,
                onConversationRemoveFromProject = onConversationRemoveFromProject,
                onConversationsMoveToProject = onConversationsMoveToProject,
                onOpenSettings = onOpenSettings,
                onOpenModelProviders = onOpenModelProviders,
                onOpenScheduledTasks = onOpenScheduledTasks,
                onOpenPermissions = onOpenPermissions,
                hasPermissionAttention = hasPermissionAttention,
                dockedExpanded = isDockedPaneExpanded,
                onToggleDocked = onToggleDockedPane,
            ) {
                pageContent()
            }
        } else {
            pageContent()
        }
    }

    if (LocalChatImagePreviewer.current != null) {
        Box(modifier = modifier.fillMaxSize()) {
            shellContent()
        }
    } else {
        ChatImagePreviewHost(modifier = modifier) {
            shellContent()
        }
    }
}

@Composable
private fun AgentTopBar(
    route: AppRoute?,
    isCurrentRoute: Boolean,
    scrollBehavior: com.itos.coui.topappbar.CouiTopAppBarScrollBehavior?,
    onBack: () -> Unit,
    onOpenConversationPane: () -> Unit,
    isDockedSidebarExpanded: Boolean,
    onNewConversation: () -> Unit,
    onOpenTerminal: () -> Unit,
    onOpenBrowser: () -> Unit,
    homeTitle: String?,
    homeCharacter: RoleplayChatUi?,
    homeModelPickerState: AgentModelPickerUiState?,
    isHomeStreaming: Boolean,
    homeReasoningEffort: ReasoningEffort,
    homeAvailableReasoningEfforts: List<ReasoningEffort>,
    onHomeReasoningEffortChange: (ReasoningEffort) -> Unit,
    onHomeModelSelected: (String) -> Unit,
    onOpenCharacter: () -> Unit,
    onEditCurrentProject: (() -> Unit)? = null,
) {
    val isHome = route is AppRoute.Home
    if (isHome && homeModelPickerState != null) {
        HomeTopBar(
            isCurrentRoute = isCurrentRoute,
            onOpenConversationPane = onOpenConversationPane,
            isDockedSidebarExpanded = isDockedSidebarExpanded,
            onNewConversation = onNewConversation,
            onOpenTerminal = onOpenTerminal,
            onOpenBrowser = onOpenBrowser,
            onEditCurrentProject = onEditCurrentProject,
        ) {
            AgentTopBarChatHeader(
                conversationTitle = homeTitle,
                character = homeCharacter,
                state = homeModelPickerState,
                isStreaming = isHomeStreaming,
                onModelSelected = onHomeModelSelected,
                onOpenCharacter = onOpenCharacter,
                reasoningEffort = homeReasoningEffort,
                availableReasoningEfforts = homeAvailableReasoningEfforts,
                onReasoningEffortChange = onHomeReasoningEffortChange,
            )
        }
        return
    }

    AdaptiveTopAppBar(
        title = titleForRoute(route),
        expandable = route !is AppRoute.Terminal && !rememberIsWideScreen(),
        scrollBehavior = scrollBehavior,
        navigationIcon = { TopBarBackButton(onClick = onBack) },
        actions = {},
    )
}

@Composable
private fun HomeTopBar(
    isCurrentRoute: Boolean,
    onOpenConversationPane: () -> Unit,
    isDockedSidebarExpanded: Boolean,
    onNewConversation: () -> Unit,
    onOpenTerminal: () -> Unit,
    onOpenBrowser: () -> Unit,
    onEditCurrentProject: (() -> Unit)? = null,
    centerContent: @Composable () -> Unit,
) {
    val surfaceColor = EtaTheme.colors.surface
    val sidebarIconTint by animateColorAsState(
        targetValue = if (isDockedSidebarExpanded) {
            CouiTheme.colorScheme.accent
        } else {
            EtaTheme.colors.onSurface
        },
        animationSpec = tween(durationMillis = 180),
        label = "HomeSidebarButtonTint",
    )
    TopBarBackdrop(
        modifier = Modifier.fillMaxWidth(),
        backgroundColor = surfaceColor,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Top))
                .height(60.dp)
                .pointerInput(Unit) {
                    detectTapGestures { }
                }
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            EtaTopBarIconButton(
                icon = EtaIcons.Sidebar,
                contentDescription = stringResource(R.string.action_conversation_history),
                onClick = onOpenConversationPane,
                tint = sidebarIconTint,
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                centerContent()
            }
            TopBarOverflowMenu(
                isCurrentRoute = isCurrentRoute,
                onNewConversation = onNewConversation,
                onOpenTerminal = onOpenTerminal,
                onOpenBrowser = onOpenBrowser,
                onEditCurrentProject = onEditCurrentProject,
            )
        }
    }
}

private enum class OverflowAction {
    NewConversation,
    EditProject,
    Terminal,
    Browser,
    ToggleAutoRead,
}

@Composable
private fun TopBarOverflowMenu(
    isCurrentRoute: Boolean,
    onNewConversation: () -> Unit,
    onOpenTerminal: () -> Unit,
    onOpenBrowser: () -> Unit,
    onEditCurrentProject: (() -> Unit)? = null,
) {
    var showMenu by remember { mutableStateOf(false) }
    LaunchedEffect(isCurrentRoute) {
        if (!isCurrentRoute) showMenu = false
    }
    val scope = rememberCoroutineScope()
    val speechSettings by remember { SpeechSettingsRepository.settingsFlow() }.collectAsStateWithLifecycle(initialValue = null)
    val hasSpeechPlayback = speechSettings?.let { it.tts != TtsProvider.NONE } == true
    val autoReadEnabled = speechSettings?.chatAutoSpeak == true
    val newConversationText = stringResource(R.string.action_new_conversation)
    val editProjectText = stringResource(R.string.project_edit)
    val openTerminalText = stringResource(R.string.action_open_terminal)
    val openBrowserText = stringResource(R.string.action_open_browser)
    val autoReadText = stringResource(
        if (autoReadEnabled) R.string.speech_disable_auto_read else R.string.speech_enable_auto_read,
    )
    val menuItems = buildList<EtaMenuItem<OverflowAction>> {
        add(
            EtaMenuItem(
                value = OverflowAction.NewConversation,
                text = newConversationText,
                icon = EtaIcons.NewMessage,
            ),
        )
        if (onEditCurrentProject != null) {
            add(
                EtaMenuItem(
                    value = OverflowAction.EditProject,
                    text = editProjectText,
                    icon = EtaIcons.Edit,
                ),
            )
        }
        add(
            EtaMenuItem(
                value = OverflowAction.Terminal,
                text = openTerminalText,
                icon = EtaIcons.Computer,
            ),
        )
        add(
            EtaMenuItem(
                value = OverflowAction.Browser,
                text = openBrowserText,
                icon = EtaIcons.GlobalVpn,
            ),
        )
        if (hasSpeechPlayback) {
            add(
                EtaMenuItem(
                    value = OverflowAction.ToggleAutoRead,
                    text = autoReadText,
                    icon = if (autoReadEnabled) EtaIcons.VolumeUp else EtaIcons.VolumeOff,
                ),
            )
        }
    }

    EtaAnchoredMenu(
        expanded = showMenu && isCurrentRoute,
        onExpandedChange = { showMenu = it },
        items = menuItems,
        onItemClick = { item ->
            showMenu = false
            when (item.value) {
                OverflowAction.NewConversation -> onNewConversation()
                OverflowAction.EditProject -> onEditCurrentProject?.invoke()
                OverflowAction.Terminal -> onOpenTerminal()
                OverflowAction.Browser -> onOpenBrowser()
                OverflowAction.ToggleAutoRead -> {
                    speechSettings?.let { current ->
                        scope.launch {
                            SpeechSettingsRepository.save(current.copy(chatAutoSpeak = !current.chatAutoSpeak))
                        }
                    }
                }
            }
        },
    ) { open ->
        EtaTopBarIconButton(
            icon = EtaIcons.More,
            contentDescription = stringResource(R.string.action_more),
            onClick = { if (isCurrentRoute) open() else showMenu = true },
            tint = EtaTheme.colors.onSurface,
        )
    }
}

@Composable
private fun titleForRoute(route: AppRoute?): String = when (route) {
    is AppRoute.Home, is AppRoute.Browser -> ""
    is AppRoute.Terminal -> stringResource(R.string.route_terminal)
    is AppRoute.Tools -> stringResource(R.string.route_tools)
    is AppRoute.WebToolsSettings -> stringResource(R.string.web_tools_settings_title)
    is AppRoute.AppInspectSettings -> stringResource(R.string.app_inspect_settings_title)
    is AppRoute.ImageGenSettings -> stringResource(R.string.image_gen_settings_title)
    is AppRoute.ImageGenGallery -> stringResource(R.string.image_gen_gallery_title)
    is AppRoute.Skills -> stringResource(R.string.route_skills)
    is AppRoute.ScheduledTasks -> stringResource(R.string.route_scheduled_tasks)
    is AppRoute.ScheduledTaskDetail -> stringResource(R.string.route_scheduled_task_detail)
    is AppRoute.ScheduledTaskEditor -> stringResource(
        if (route.taskId.isNullOrBlank()) R.string.route_scheduled_task_new else R.string.route_scheduled_task_edit,
    )
    is AppRoute.Subagents -> stringResource(R.string.ui_misc_route_subagents)
    is AppRoute.ConversationTitleSettings -> stringResource(R.string.conversation_title_settings_title)
    is AppRoute.AssistantOverlaySettings -> stringResource(R.string.assistant_overlay_settings_title)
    is AppRoute.Characters -> stringResource(R.string.conversation_dock_characters)
    is AppRoute.CharacterDetail -> stringResource(R.string.ui_misc_route_character_detail)
    is AppRoute.CharacterEditor -> stringResource(R.string.ui_misc_route_character_editor)
    is AppRoute.CharacterPersona -> stringResource(R.string.ui_misc_route_character_persona)
    is AppRoute.CharacterMemory -> stringResource(R.string.ui_misc_route_character_memory)
    is AppRoute.Permissions -> stringResource(R.string.route_permissions)
    is AppRoute.SystemEnhance -> stringResource(R.string.route_system_enhancements)
    is AppRoute.Settings -> stringResource(R.string.route_settings)
    is AppRoute.SpeechSettings -> stringResource(R.string.speech_settings_title)
    is AppRoute.SpeechRecognition -> stringResource(R.string.speech_recognition_title)
    is AppRoute.SpeechSynthesis -> stringResource(R.string.speech_synthesis_title)
    is AppRoute.SpeechOss -> stringResource(R.string.speech_oss_title)
    is AppRoute.AppearanceSettings -> stringResource(R.string.appearance_title)
    is AppRoute.DataBackup -> stringResource(R.string.data_backup_title)
    is AppRoute.Memory -> stringResource(R.string.route_memory)
    is AppRoute.LinuxEnvironment -> stringResource(R.string.route_linux_environment)
    is AppRoute.Workspace -> stringResource(R.string.capability_workspace)
    is AppRoute.SharedFolders -> stringResource(R.string.route_shared_folders)
    is AppRoute.LinuxFiles -> stringResource(R.string.route_linux_files)
    is AppRoute.ModelProviders -> stringResource(R.string.route_model_providers)
    is AppRoute.CommunityCatalog -> stringResource(R.string.catalog_i18n_title)
    is AppRoute.CommunityCatalogProvider -> stringResource(R.string.catalog_i18n_select_models)
    is AppRoute.McpServers -> stringResource(R.string.route_mcp_servers)
    is AppRoute.McpServerDetail -> stringResource(R.string.route_mcp_server_detail)
    is AppRoute.McpServerHost -> stringResource(R.string.mcp_host_title)
    is AppRoute.McpServerCalls -> stringResource(R.string.mcp_host_calls)
    is AppRoute.ModelProviderDetail -> stringResource(R.string.route_provider_details)
    is AppRoute.ModelProviderNew -> stringResource(R.string.route_new_provider)
    is AppRoute.ModelEditor -> stringResource(
        if (route.modelId.isNullOrBlank()) R.string.page_add_model_532a64 else R.string.page_edit_model_29e31e,
    )
    null -> stringResource(R.string.app_name)
}
