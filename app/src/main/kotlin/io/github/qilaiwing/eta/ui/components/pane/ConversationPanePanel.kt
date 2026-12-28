package io.github.qilaiwing.eta.ui.components.pane

import io.github.qilaiwing.eta.ui.coui.EtaHorizontalDivider
import io.github.qilaiwing.eta.ui.coui.EtaIconSizes
import io.github.qilaiwing.eta.ui.coui.EtaIcons
import androidx.compose.ui.graphics.vector.ImageVector

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastRoundToInt
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.ui.model.ConversationPaneUiState
import io.github.qilaiwing.eta.ui.model.ConversationSummaryUi
import io.github.qilaiwing.eta.ui.model.ProjectSummaryUi
import io.github.qilaiwing.eta.ui.state.ConversationTimeBucket
import io.github.qilaiwing.eta.ui.state.ConversationTimeSections
import java.util.TimeZone
import io.github.qilaiwing.eta.ui.coui.EtaIcon
import io.github.qilaiwing.eta.ui.coui.EtaText

import io.github.qilaiwing.eta.ui.coui.etaSurface
import io.github.qilaiwing.eta.ui.coui.EtaTheme
import io.github.qilaiwing.eta.ui.coui.EtaAnchoredMenu
import io.github.qilaiwing.eta.ui.coui.EtaMenuItem
import com.itos.coui.checkbox.Checkbox
import com.itos.coui.checkbox.CouiCheckboxDefaults
import com.itos.coui.theme.CouiTheme
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import io.github.qilaiwing.eta.ui.components.CharacterAvatar
import io.github.qilaiwing.eta.ui.components.color
import io.github.qilaiwing.eta.ui.components.label
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

@Stable
private class PaneBarInsets(
    initialTop: Dp = 0.dp,
    initialBottom: Dp = 0.dp,
) {
    var top by mutableStateOf(initialTop)
    var bottom by mutableStateOf(initialBottom)

    companion object {
        // 璺敱鍒囨崲鐭殏绂诲満閲嶅缓鍚庝繚鐣欐渶杩戜竴娆℃祴寰楃殑椤?搴曟爮楂樺害锛岄伩鍏嶅垪琛ㄥ唴杈硅窛涓庡簳鏍忔ā绯婇甯у綊闆惰烦鍙樸€?
        val Saver: Saver<PaneBarInsets, Any> = listSaver(
            save = { listOf(it.top.value, it.bottom.value) },
            restore = { saved ->
                PaneBarInsets(
                    initialTop = saved.getOrElse(0) { 0f }.dp,
                    initialBottom = saved.getOrElse(1) { 0f }.dp,
                )
            },
        )
    }
}

@Composable
internal fun ConversationPanePanel(
    state: ConversationPaneUiState,
    width: Dp,
    listState: LazyListState,
    isRevealed: Boolean,
    hasPermissionAttention: Boolean,
    onSearchChange: (String) -> Unit,
    onConversationSelected: (String) -> Unit,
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
    onOpenTerminal: () -> Unit = {},
    onConversationMoveToProject: (ConversationSummaryUi) -> Unit = {},
    onConversationRemoveFromProject: (ConversationSummaryUi) -> Unit = {},
    onConversationsMoveToProject: (List<ConversationSummaryUi>, () -> Unit) -> Unit = { _, _ -> },
    onOpenSettings: () -> Unit,
    onOpenModelProviders: () -> Unit,
    onOpenScheduledTasks: () -> Unit = {},
    onOpenPermissions: () -> Unit,
    showEdgeBorder: Boolean = true,
    nowMillis: Long = System.currentTimeMillis(),
    timeZone: TimeZone = TimeZone.getDefault(),
    modifier: Modifier = Modifier,
) {
    // state.conversations 宸茬敱 AgentAppState 鎸夋爣棰樸€侀瑙堜笌娑堟伅鍐呭杩囨护銆?
    val query = state.searchQuery.trim()
    val isSearching = query.isNotBlank()
    val pinnedConversations = remember(state.conversations) {
        state.conversations.filter { it.isPinned }
    }
    val historyConversations = remember(state.conversations, isSearching) {
        if (isSearching) {
            state.conversations.filterNot { it.isPinned }
        } else {
            // 闈炴悳绱㈡ā寮忎笅锛岄」鐩唴瀵硅瘽鐩存帴鏀剁撼鍦ㄥ搴斿彲鎶樺彔椤圭洰鏂囦欢澶逛笅锛屽巻鍙插璇濆彧灞曠ず鐙珛瀵硅瘽銆?
            state.conversations.filter { !it.isPinned && it.projectId == null }
        }
    }
    val conversationsByProjectId = remember(state.conversations) {
        state.conversations
            .filter { it.projectId != null }
            .groupBy { requireNotNull(it.projectId) }
    }
    val containerColor = conversationPaneContainerColor()
    val barInsets = rememberSaveable(saver = PaneBarInsets.Saver) { PaneBarInsets() }
    val keyboard = LocalSoftwareKeyboardController.current
    val blurFadeDistancePx = with(LocalDensity.current) { 24.dp.toPx() }.coerceAtLeast(1f)
    // 浠呭湪鍒楄〃瀹為檯婊氱椤?搴曡竟鏃惰繛缁贰鍏ユ笎杩涙ā绯婏紝闈欐鍦ㄨ竟鐣屾椂淇濇寔绱ц嚧闂磋窛涓斾笉琚寤舵ā绯婅浼ゃ€?
    val topBlurAlphaProvider: () -> Float = {
        if (listState.firstVisibleItemIndex > 0) 1f
        else (listState.firstVisibleItemScrollOffset / blurFadeDistancePx).coerceIn(0f, 1f)
    }
    val bottomBlurAlphaProvider: () -> Float = {
        val layoutInfo = listState.layoutInfo
        val lastItem = layoutInfo.visibleItemsInfo.lastOrNull()
        val total = layoutInfo.totalItemsCount
        when {
            lastItem == null || total == 0 -> 0f
            lastItem.index < total - 1 -> 1f
            else -> {
                val contentBottom = lastItem.offset + lastItem.size + layoutInfo.afterContentPadding
                ((contentBottom - layoutInfo.viewportEndOffset) / blurFadeDistancePx).coerceIn(0f, 1f)
            }
        }
    }

    var pinnedExpanded by rememberSaveable { mutableStateOf(true) }
    var projectsExpanded by rememberSaveable { mutableStateOf(true) }
    val timeSectionCollapseState = rememberSaveable(
        saver = ConversationTimeSectionCollapseState.Saver,
    ) {
        ConversationTimeSectionCollapseState()
    }
    val historyTimeSections = remember(historyConversations, isSearching, nowMillis, timeZone.id) {
        if (isSearching) {
            emptyList()
        } else {
            ConversationTimeSections.partition(
                items = historyConversations,
                updatedAtMillis = ConversationSummaryUi::updatedAtMillis,
                nowMillis = nowMillis,
                timeZone = timeZone,
            )
        }
    }
    val selectedHistoryBucket = remember(
        historyConversations,
        state.selectedConversationId,
        isSearching,
        nowMillis,
        timeZone.id,
    ) {
        if (isSearching) {
            null
        } else {
            historyConversations
                .firstOrNull { it.id == state.selectedConversationId }
                ?.let { conversation ->
                    ConversationTimeSections.bucketFor(
                        timestampMillis = conversation.updatedAtMillis,
                        nowMillis = nowMillis,
                        timeZone = timeZone,
                    )
                }
        }
    }
    LaunchedEffect(state.selectedConversationId, selectedHistoryBucket) {
        selectedHistoryBucket?.let(timeSectionCollapseState::expand)
    }
    var expandedProjectIds by rememberSaveable { mutableStateOf(listOfNotNull(state.activeProjectId)) }
    var showAllProjectIds by rememberSaveable { mutableStateOf(emptyList<String>()) }
    LaunchedEffect(state.activeProjectId) {
        val activeId = state.activeProjectId ?: return@LaunchedEffect
        if (activeId !in expandedProjectIds) {
            expandedProjectIds = expandedProjectIds + activeId
        }
    }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    // 鍔ㄧ敾鍊间粎閫氳繃 lambda 鍦ㄥ竷灞€/缁樺埗闃舵璇诲彇锛岄伩鍏嶈繘鍑哄閫夋湡闂存暣涓?LazyColumn 閫愬抚閲嶇粍銆?
    val selectionProgressState = animateFloatAsState(
        targetValue = if (selectionMode) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.92f, stiffness = 420f),
        label = "PaneSelectionProgress",
    )
    val isSelectionTransitionActive by remember {
        derivedStateOf { selectionMode || selectionProgressState.value > 0.005f }
    }
    val selectionProgressProvider: () -> Float = { selectionProgressState.value }
    val visibleConversationIds = remember(
        pinnedConversations,
        historyConversations,
        conversationsByProjectId,
        state.projects,
        isSearching,
        projectsExpanded,
        expandedProjectIds,
        showAllProjectIds,
    ) {
        linkedSetOf<String>().apply {
            pinnedConversations.forEach { add(it.id) }
            if (!isSearching && projectsExpanded) {
                state.projects.forEach { project ->
                    if (project.id in expandedProjectIds) {
                        val list = conversationsByProjectId[project.id].orEmpty()
                        val visible = if (project.id in showAllProjectIds) list else list.take(PROJECT_COLLAPSED_PREVIEW_LIMIT)
                        visible.forEach { add(it.id) }
                    }
                }
            }
            historyConversations.forEach { add(it.id) }
        }
    }
    LaunchedEffect(isRevealed) {
        if (!isRevealed && selectionMode) {
            selectionMode = false
        }
    }
    // 绛夐€€鍦哄脊绨у畬鍏ㄨ惤瀹氬悗鍐嶆竻绌哄凡閫夐泦鍚堬紝閬垮厤閫€鍦洪甯цЕ鍙?Checkbox 鍐呴儴鍙栨秷鍕鹃€夎烦鍙樸€?
    LaunchedEffect(isSelectionTransitionActive) {
        if (!isSelectionTransitionActive && selectedIds.isNotEmpty()) {
            selectedIds = emptySet()
        }
    }
    LaunchedEffect(visibleConversationIds, selectionMode) {
        if (!selectionMode) return@LaunchedEffect
        val kept = selectedIds.intersect(visibleConversationIds)
        if (kept != selectedIds) selectedIds = kept
        if (visibleConversationIds.isEmpty()) {
            selectionMode = false
        }
    }
    val exitSelectionMode: () -> Unit = {
        selectionMode = false
    }
    val allSelected = visibleConversationIds.isNotEmpty() && selectedIds.size == visibleConversationIds.size
    val toggleSelectAll: () -> Unit = {
        selectedIds = if (allSelected) emptySet() else visibleConversationIds
    }
    val requestBatchMove: () -> Unit = {
        val targets = state.conversations.filter { it.id in selectedIds }
        if (targets.isNotEmpty()) {
            onConversationsMoveToProject(targets, exitSelectionMode)
        }
    }
    val requestBatchDelete: () -> Unit = {
        val targets = state.conversations.filter { it.id in selectedIds }
        if (targets.isNotEmpty()) {
            onConversationsDelete(targets, exitSelectionMode)
        }
    }
    val historyRow: @Composable (ConversationSummaryUi, Boolean) -> Unit = { conversation, showProjectBadge ->
        val isChecked = conversation.id in selectedIds
        ConversationHistoryRow(
            conversation = conversation,
            isCurrentConversation = conversation.id == state.selectedConversationId,
            showProjectBadge = showProjectBadge,
            selectionMode = selectionMode,
            keepSelectionSlot = isSelectionTransitionActive,
            selectionProgress = selectionProgressProvider,
            checked = isChecked,
            onClick = {
                if (selectionMode) {
                    selectedIds = if (isChecked) {
                        selectedIds - conversation.id
                    } else {
                        selectedIds + conversation.id
                    }
                } else {
                    onConversationSelected(conversation.id)
                }
            },
            onTogglePin = { onConversationTogglePin(conversation) },
            onRename = { onConversationRename(conversation) },
            onMoveToProject = { onConversationMoveToProject(conversation) },
            onRemoveFromProject = { onConversationRemoveFromProject(conversation) },
            onExport = { onConversationExport(conversation) },
            onEnterSelectionMode = {
                selectionMode = true
                selectedIds = setOf(conversation.id)
            },
            onDelete = { onConversationDelete(conversation) },
        )
    }
    val selectionBackState = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(
        state = selectionBackState,
        isBackEnabled = isRevealed && selectionMode,
        onBackCompleted = exitSelectionMode,
    )

    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) keyboard?.hide()
    }
    val flingBehavior = androidx.compose.foundation.gestures.ScrollableDefaults.flingBehavior()

    Box(
        modifier = modifier
            .width(width)
            .fillMaxHeight()
            .background(containerColor),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // 娴嬮噺椤舵爮涓庡簳鏍忕湡瀹為珮搴︼紙鍚畨鍏ㄥ尯涓?IME锛夊悓姝ョ粰婊氬姩鐢诲竷锛涙ā绯婂眰闅忔粴鍔ㄨ窛绂诲姩鎬佹贰鍏ワ紝鏃犻渶澶氬灚澶栧欢绌虹櫧銆?
            Layout(
                modifier = Modifier.fillMaxSize(),
                content = {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(containerColor),
                    ) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .clipToBounds()
                                .windowInsetsPadding(
                                    WindowInsets.safeDrawing.only(WindowInsetsSides.Left),
                                ),
                            contentPadding = PaddingValues(
                                top = barInsets.top + 4.dp,
                                bottom = barInsets.bottom + 4.dp,
                            ),
                            verticalArrangement = Arrangement.spacedBy(ConversationPanelMetrics.RowGap),
                            flingBehavior = flingBehavior,
                            overscrollEffect = rememberCouiOverscrollEffect(),
                        ) {
                            if (!isSearching) {
                                // 澶氶€夋湡闂翠繚鐣欏揩鎹峰叆鍙ｅ崰浣嶅苟鏌斿拰闄嶆潈锛岄伩鍏?LazyColumn 棣栭」鍒犳彃寮曞彂婊氬姩閿氱偣璺冲姩銆?
                                item(key = "pane_shortcuts") {
                                    PaneShortcutsSection(
                                        enabled = !selectionMode,
                                        selectionProgress = selectionProgressProvider,
                                        onOpenModelProviders = onOpenModelProviders,
                                        onOpenScheduledTasks = onOpenScheduledTasks,
                                    )
                                }
                            }

                            if (pinnedConversations.isNotEmpty()) {
                                val showPinnedItems = pinnedExpanded || selectionMode
                                item(key = "section-pinned") {
                                    PaneSectionHeader(
                                        label = stringResource(R.string.conversation_section_pinned),
                                        isFirstSection = true,
                                        hasShortcutsAbove = !isSearching,
                                        collapsible = !selectionMode,
                                        expanded = showPinnedItems,
                                        onToggleExpand = { pinnedExpanded = !pinnedExpanded },
                                    )
                                }
                                if (showPinnedItems) {
                                    items(
                                        items = pinnedConversations,
                                        key = { it.id },
                                    ) { conversation ->
                                        val isChecked = conversation.id in selectedIds
                                        ConversationHistoryRow(
                                            conversation = conversation,
                                            isCurrentConversation = conversation.id == state.selectedConversationId,
                                            showProjectBadge = isSearching || conversation.projectName != null,
                                            selectionMode = selectionMode,
                                            keepSelectionSlot = isSelectionTransitionActive,
                                            selectionProgress = selectionProgressProvider,
                                            checked = isChecked,
                                                                            onClick = {
                                                if (selectionMode) {
                                                    selectedIds = if (isChecked) {
                                                        selectedIds - conversation.id
                                                    } else {
                                                        selectedIds + conversation.id
                                                    }
                                                } else {
                                                    onConversationSelected(conversation.id)
                                                }
                                            },
                                            onTogglePin = { onConversationTogglePin(conversation) },
                                            onRename = { onConversationRename(conversation) },
                                            onMoveToProject = { onConversationMoveToProject(conversation) },
                                            onRemoveFromProject = { onConversationRemoveFromProject(conversation) },
                                            onExport = { onConversationExport(conversation) },
                                            onEnterSelectionMode = {
                                                selectionMode = true
                                                selectedIds = setOf(conversation.id)
                                            },
                                            onDelete = { onConversationDelete(conversation) },
                                        )
                                    }
                                }
                            }

                            if (!isSearching) {
                                item(key = "section-projects") {
                                    PaneSectionHeader(
                                        label = stringResource(R.string.project_section_title),
                                        isFirstSection = pinnedConversations.isEmpty(),
                                        hasShortcutsAbove = true,
                                        collapsible = !selectionMode,
                                        expanded = projectsExpanded,
                                        dimmedBySelection = selectionProgressProvider,
                                        onToggleExpand = { projectsExpanded = !projectsExpanded },
                                        trailingAction = if (state.projects.isNotEmpty()) {
                                            {
                                                val createLabel = stringResource(R.string.project_create)
                                                Box(
                                                    modifier = Modifier.size(20.dp),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .requiredSize(32.dp)
                                                            .clip(CircleShape)
                                                            .clickable(
                                                                enabled = !selectionMode,
                                                                role = Role.Button,
                                                                onClickLabel = createLabel,
                                                                onClick = onCreateProject,
                                                            ),
                                                        contentAlignment = Alignment.Center,
                                                    ) {
                                                        EtaIcon(
                                                            imageVector = EtaIcons.AddFolder,
                                                            contentDescription = createLabel,
                                                            modifier = Modifier.size(EtaIconSizes.Inline),
                                                            tint = EtaTheme.colors.onSurfaceVariantSummary,
                                                        )
                                                    }
                                                }
                                            }
                                        } else null,
                                    )
                                }
                                if (projectsExpanded) {
                                    if (state.projects.isEmpty()) {
                                        item(key = "project_create_row") {
                                            PaneCreateProjectRow(
                                                enabled = !selectionMode,
                                                selectionProgress = selectionProgressProvider,
                                                onClick = onCreateProject,
                                            )
                                        }
                                    } else {
                                        state.projects.forEach { project ->
                                            val isProjectExpanded = project.id in expandedProjectIds
                                            val isDraftActive = state.selectedConversationId == null &&
                                                state.activeProjectId == project.id
                                            val isActiveProject = state.activeProjectId == project.id
                                            val allProjectChats = conversationsByProjectId[project.id].orEmpty()
                                            item(key = "project-${project.id}") {
                                                PaneProjectRow(
                                                    project = project,
                                                    expanded = isProjectExpanded,
                                                    isDraftActive = !selectionMode && isDraftActive,
                                                    isActiveProject = !selectionMode && isActiveProject,
                                                    enabled = !selectionMode,
                                                    selectionProgress = selectionProgressProvider,
                                                                                            onToggleExpand = {
                                                        expandedProjectIds = if (isProjectExpanded) {
                                                            expandedProjectIds - project.id
                                                        } else {
                                                            expandedProjectIds + project.id
                                                        }
                                                    },
                                                    onNewConversation = {
                                                        if (project.id !in expandedProjectIds) {
                                                            expandedProjectIds = expandedProjectIds + project.id
                                                        }
                                                        onProjectNewConversation(project.id)
                                                    },
                                                    onEdit = { onProjectEdit(project.id) },
                                                    onOpenFiles = onOpenWorkspaceFiles,
                                                    onOpenTerminal = onOpenTerminal,
                                                    onDelete = { onProjectDelete(project.id) },
                                                )
                                            }
                                            if (isProjectExpanded) {
                                                if (allProjectChats.isEmpty()) {
                                                    item(key = "project-empty-${project.id}") {
                                                        PaneProjectEmptyRow(
                                                            enabled = !selectionMode,
                                                            selectionProgress = selectionProgressProvider,
                                                            onClick = { onProjectNewConversation(project.id) },
                                                        )
                                                    }
                                                } else {
                                                    val showingAll = project.id in showAllProjectIds
                                                    val visibleChats = if (showingAll) {
                                                        allProjectChats
                                                    } else {
                                                        allProjectChats.take(PROJECT_COLLAPSED_PREVIEW_LIMIT)
                                                    }
                                                    items(
                                                        items = visibleChats,
                                                        key = { "project-${project.id}-${it.id}" },
                                                    ) { conversation ->
                                                        val isChecked = conversation.id in selectedIds
                                                        ConversationHistoryRow(
                                                            conversation = conversation,
                                                            isCurrentConversation = conversation.id == state.selectedConversationId,
                                                            showProjectBadge = false,
                                                            leadingIndent = ProjectChildIndent,
                                                            selectionMode = selectionMode,
                                                            keepSelectionSlot = isSelectionTransitionActive,
                                                            selectionProgress = selectionProgressProvider,
                                                            checked = isChecked,
                                                                                                            onClick = {
                                                                if (selectionMode) {
                                                                    selectedIds = if (isChecked) {
                                                                        selectedIds - conversation.id
                                                                    } else {
                                                                        selectedIds + conversation.id
                                                                    }
                                                                } else {
                                                                    onConversationSelected(conversation.id)
                                                                }
                                                            },
                                                            onTogglePin = { onConversationTogglePin(conversation) },
                                                            onRename = { onConversationRename(conversation) },
                                                            onMoveToProject = { onConversationMoveToProject(conversation) },
                                                            onRemoveFromProject = { onConversationRemoveFromProject(conversation) },
                                                            onExport = { onConversationExport(conversation) },
                                                            onEnterSelectionMode = {
                                                                selectionMode = true
                                                                selectedIds = setOf(conversation.id)
                                                            },
                                                            onDelete = { onConversationDelete(conversation) },
                                                        )
                                                    }
                                                    val hiddenCount = allProjectChats.size - PROJECT_COLLAPSED_PREVIEW_LIMIT
                                                    if (hiddenCount > 0) {
                                                        item(key = "project-more-${project.id}") {
                                                            PaneProjectMoreRow(
                                                                showingAll = showingAll,
                                                                hiddenCount = hiddenCount,
                                                                enabled = !selectionMode,
                                                                selectionProgress = selectionProgressProvider,
                                                                onClick = {
                                                                    showAllProjectIds = if (showingAll) {
                                                                        showAllProjectIds - project.id
                                                                    } else {
                                                                        showAllProjectIds + project.id
                                                                    }
                                                                },
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (historyConversations.isNotEmpty()) {
                                item(key = "section-history") {
                                    PaneSectionHeader(
                                        label = stringResource(R.string.conversation_section_history),
                                        isFirstSection = isSearching && pinnedConversations.isEmpty(),
                                        hasShortcutsAbove = !isSearching,
                                        collapsible = false,
                                        expanded = true,
                                        onToggleExpand = {},
                                    )
                                }
                                if (isSearching) {
                                    // 鎼滅储鎬佷繚鎸佺幇鏈夊钩閾虹粨鏋滀笌椤圭洰寰芥爣锛屼笉鍙犲姞鏃堕棿鍒嗗尯銆?
                                    items(
                                        items = historyConversations,
                                        key = { it.id },
                                    ) { conversation ->
                                        historyRow(conversation, true)
                                    }
                                } else {
                                    historyTimeSections.forEach { section ->
                                        val bucket = section.bucket
                                        val sectionExpanded = selectionMode ||
                                            !timeSectionCollapseState.isCollapsed(bucket)
                                        item(key = "section-history-${bucket.storageKey}") {
                                            PaneSectionHeader(
                                                label = stringResource(bucket.labelRes()),
                                                isFirstSection = false,
                                                hasShortcutsAbove = true,
                                                nested = true,
                                                collapsible = !selectionMode,
                                                expanded = sectionExpanded,
                                                onToggleExpand = {
                                                    timeSectionCollapseState.toggle(bucket)
                                                },
                                            )
                                        }
                                        if (sectionExpanded) {
                                            items(
                                                items = section.conversations,
                                                key = { it.id },
                                            ) { conversation ->
                                                historyRow(conversation, false)
                                            }
                                        }
                                    }
                                }
                            } else if (pinnedConversations.isEmpty() && (isSearching || state.projects.isEmpty())) {
                                item(key = "pane_empty_conversations") {
                                    EmptyConversations(isSearching = isSearching)
                                }
                            }
                        }
                    }
                    ConversationPaneTopBar(
                        containerColor = containerColor,
                        backdropAlpha = topBlurAlphaProvider,
                        selectionMode = selectionMode,
                        keepBothBarsMounted = isSelectionTransitionActive,
                        selectionProgress = selectionProgressProvider,
                        selectedCount = selectedIds.size,
                        allSelected = allSelected,
                        onCancelSelection = exitSelectionMode,
                        onToggleSelectAll = toggleSelectAll,
                    )
                    ConversationPaneBottomDock(
                        query = state.searchQuery,
                        isRevealed = isRevealed,
                        hasPermissionAttention = hasPermissionAttention,
                        containerColor = containerColor,
                                    onSearchChange = onSearchChange,
                        onOpenPermissions = onOpenPermissions,
                        onOpenSettings = onOpenSettings,
                        backdropAlpha = bottomBlurAlphaProvider,
                        selectionMode = selectionMode,
                        keepBothBarsMounted = isSelectionTransitionActive,
                        selectionProgress = selectionProgressProvider,
                        selectedCount = selectedIds.size,
                        onBatchMove = requestBatchMove,
                        onBatchDelete = requestBatchDelete,
                    )
                },
            ) { measurables, constraints ->
                val looseConstraints = constraints.copy(minWidth = 0, minHeight = 0)
                val topBar = measurables[1].measure(looseConstraints)
                val bottomDock = measurables[2].measure(looseConstraints)
                val topDp = topBar.height.toDp()
                val bottomDp = bottomDock.height.toDp()
                if (barInsets.top != topDp) barInsets.top = topDp
                if (barInsets.bottom != bottomDp) barInsets.bottom = bottomDp
                val body = measurables[0].measure(constraints)
                layout(constraints.maxWidth, constraints.maxHeight) {
                    body.placeRelative(0, 0)
                    topBar.placeRelative(0, 0)
                    bottomDock.placeRelative(0, constraints.maxHeight - bottomDock.height)
                }
            }

            if (showEdgeBorder) {
                // 渚ф爮鐗╃悊鍙充晶缁嗗井鏀惰竟锛屼繚璇佹祬/娣?绾粦妯″紡涓嬩笌鍙充晶鑱婂ぉ鑸炲彴濮嬬粓淇濇寔鍒╄惤杈圭晫銆?
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight()
                        .width(0.5.dp)
                        .background(conversationPaneEdgeBorderColor()),
                )
            }
        }
    }
}

private data class PaneShortcutEntry(
    val icon: ImageVector,
    val title: String,
    val onClick: () -> Unit,
)

@Composable
private fun PaneShortcutsSection(
    enabled: Boolean,
    selectionProgress: () -> Float,
    onOpenModelProviders: () -> Unit,
    onOpenScheduledTasks: () -> Unit,
) {
    val colors = EtaTheme.colors
    val entries = listOf(
        PaneShortcutEntry(
            icon = EtaIcons.Processor,
            title = stringResource(R.string.conversation_dock_models),
            onClick = onOpenModelProviders,
        ),
        PaneShortcutEntry(
            icon = EtaIcons.Waiting,
            title = stringResource(R.string.route_scheduled_tasks),
            onClick = onOpenScheduledTasks,
        ),
    )

    val cardColor = conversationPaneCardColor()
    val dividerColor = colors.dividerLine.copy(alpha = 0.45f)
    val dividerStartPadding = ConversationPanelMetrics.RowHorizontalPadding +
        ConversationPanelMetrics.ShortcutIconSize +
        ConversationPanelMetrics.ShortcutIconGap

    // 顶部固定功能入口收拢为一张 COUI 圆角分组卡片，与下方动态对话树清晰分层。
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ConversationPanelMetrics.PaneHorizontalPadding)
            .graphicsLayer {
                alpha = 1f - 0.58f * selectionProgress()
            }
            .etaSurface(
                color = cardColor,
                cornerRadius = ConversationPanelMetrics.ShortcutCardCornerRadius,
            ),
    ) {
        entries.forEachIndexed { index, entry ->
            val interactionSource = remember { MutableInteractionSource() }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(ConversationPanelMetrics.ShortcutRowHeight)
                    .clickable(
                        interactionSource = interactionSource,
                        indication = LocalIndication.current,
                        enabled = enabled,
                        role = Role.Button,
                        onClick = entry.onClick,
                    )
                    .padding(horizontal = ConversationPanelMetrics.RowHorizontalPadding),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EtaIcon(
                    imageVector = (entry.icon),
                    contentDescription = null,
                    modifier = Modifier.size(EtaIconSizes.ListAction),
                    tint = colors.onSurface.copy(alpha = 0.88f),
                )
                Spacer(Modifier.width(ConversationPanelMetrics.ShortcutIconGap))
                EtaText(
                    text = entry.title,
                    style = EtaTheme.textStyles.body1.copy(fontSize = 15.5.sp),
                    fontWeight = FontWeight.Normal,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                EtaIcon(
                    imageVector = EtaIcons.ChevronForward,
                    contentDescription = null,
                    modifier = Modifier.size(EtaIconSizes.Meta),
                    tint = colors.onSurfaceVariantActions,
                )
            }
            if (index < entries.lastIndex) {
                EtaHorizontalDivider(
                    modifier = Modifier.padding(
                        start = dividerStartPadding,
                        end = ConversationPanelMetrics.RowHorizontalPadding,
                    ),
                    thickness = 0.5.dp,
                    color = dividerColor,
                )
            }
        }
    }
}

private const val PROJECT_COLLAPSED_PREVIEW_LIMIT = 5
// 瀛愬璇濆乏缂╄繘瀵归綈涓婃柟椤圭洰鏂囦欢澶瑰悕鐨勬枃瀛楅杈圭紭锛團older 22dp + 闂磋窛 13dp锛夈€?
private val ProjectChildIndent = ConversationPanelMetrics.ShortcutIconSize + ConversationPanelMetrics.ShortcutIconGap

internal class ConversationTimeSectionCollapseState(
    initialCollapsedKeys: Collection<String> = emptyList(),
) {
    var collapsedKeys by mutableStateOf(initialCollapsedKeys.toList())
        private set

    fun isCollapsed(bucket: ConversationTimeBucket): Boolean =
        bucket.storageKey in collapsedKeys

    fun toggle(bucket: ConversationTimeBucket) {
        val key = bucket.storageKey
        collapsedKeys = if (key in collapsedKeys) collapsedKeys - key else collapsedKeys + key
    }

    fun expand(bucket: ConversationTimeBucket) {
        val key = bucket.storageKey
        if (key in collapsedKeys) collapsedKeys = collapsedKeys - key
    }

    companion object {
        // 浠呮寔涔呭寲涓庤瑷€鏃犲叧鐨勭ǔ瀹?bucket key锛岄伩鍏?locale / 閰嶇疆鍙樺寲鍚庢姌鍙犵姸鎬侀敊浣嶃€?
        val Saver: Saver<ConversationTimeSectionCollapseState, Any> = listSaver(
            save = { it.collapsedKeys },
            restore = { ConversationTimeSectionCollapseState(it) },
        )
    }
}

private fun ConversationTimeBucket.labelRes(): Int = when (this) {
    ConversationTimeBucket.TODAY -> R.string.conversation_section_today
    ConversationTimeBucket.YESTERDAY -> R.string.conversation_section_yesterday
    ConversationTimeBucket.LAST_7_DAYS -> R.string.conversation_section_last_7_days
    ConversationTimeBucket.EARLIER -> R.string.conversation_section_earlier
}

@Composable
private fun PaneSectionHeader(
    label: String,
    isFirstSection: Boolean,
    hasShortcutsAbove: Boolean,
    nested: Boolean = false,
    collapsible: Boolean = false,
    expanded: Boolean = true,
    dimmedBySelection: (() -> Float)? = null,
    onToggleExpand: () -> Unit = {},
    trailingAction: (@Composable () -> Unit)? = null,
) {
    val topPadding = when {
        nested -> ConversationPanelMetrics.NestedSectionTopPadding
        isFirstSection && hasShortcutsAbove -> ConversationPanelMetrics.FirstSectionTopPadding
        isFirstSection -> 4.dp
        else -> ConversationPanelMetrics.SectionTopPadding
    }
    val horizontalInset = ConversationPanelMetrics.PaneHorizontalPadding +
        ConversationPanelMetrics.RowHorizontalPadding
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 0f else -90f,
        animationSpec = spring(dampingRatio = 0.9f, stiffness = 460f),
        label = "SectionChevronRotation",
    )
    val headerColor = EtaTheme.colors.onSurfaceVariantSummary

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (dimmedBySelection != null) {
                    Modifier.graphicsLayer { alpha = 1f - 0.52f * dimmedBySelection() }
                } else {
                    Modifier
                },
            )
            .padding(
                start = horizontalInset,
                top = topPadding,
                end = horizontalInset,
                bottom = ConversationPanelMetrics.SectionBottomPadding,
            )
            .height(20.dp)
            .semantics { heading() },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .then(
                    if (collapsible) {
                        Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button,
                            onClick = onToggleExpand,
                        )
                    } else {
                        Modifier
                    },
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            EtaText(
                text = label,
                style = EtaTheme.textStyles.footnote1.copy(fontSize = 13.sp),
                fontWeight = FontWeight.Medium,
                color = headerColor,
            )
            if (collapsible) {
                Spacer(Modifier.width(4.dp))
                EtaIcon(
                    imageVector = EtaIcons.ExpandList,
                    contentDescription = null,
                    modifier = Modifier
                        .size(EtaIconSizes.Meta)
                        .graphicsLayer { rotationZ = chevronRotation },
                    tint = headerColor.copy(alpha = headerColor.alpha * 0.85f),
                )
            }
        }
        if (trailingAction != null) {
            Spacer(Modifier.weight(1f))
            trailingAction()
        }
    }
}

@Composable
private fun PaneCreateProjectRow(
    enabled: Boolean,
    selectionProgress: () -> Float,
    onClick: () -> Unit,
) {
    val colors = EtaTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ConversationPanelMetrics.PaneHorizontalPadding)
            .graphicsLayer { alpha = 1f - 0.52f * selectionProgress() },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = ConversationPanelMetrics.RowMinHeight)
                .etaSurface(color = Color.Transparent, cornerRadius = ConversationPanelMetrics.RowCornerRadius)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick,
                )
                .padding(horizontal = ConversationPanelMetrics.RowHorizontalPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            EtaIcon(
                imageVector = EtaIcons.AddFolder,
                contentDescription = null,
                modifier = Modifier.size(EtaIconSizes.ListAction),
                tint = colors.onSurface.copy(alpha = 0.82f),
            )
            Spacer(Modifier.width(ConversationPanelMetrics.ShortcutIconGap))
            EtaText(
                text = stringResource(R.string.project_create),
                style = EtaTheme.textStyles.body1.copy(fontSize = 15.5.sp),
                fontWeight = FontWeight.Normal,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PaneProjectRow(
    project: ProjectSummaryUi,
    expanded: Boolean,
    isDraftActive: Boolean,
    isActiveProject: Boolean,
    enabled: Boolean,
    selectionProgress: () -> Float,
    onToggleExpand: () -> Unit,
    onNewConversation: () -> Unit,
    onEdit: () -> Unit,
    onOpenFiles: () -> Unit,
    onOpenTerminal: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = EtaTheme.colors
    val isDark = colors.surface.luminance() < 0.5f
    val hapticFeedback = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    var showMenu by remember { mutableStateOf(false) }
    val showMoreButton = expanded || isActiveProject
    val selectedRowColor = if (isDark) Color.White.copy(alpha = 0.09f) else conversationPaneCardColor()
    val highlightAlpha by animateFloatAsState(
        targetValue = if (isDraftActive) 1f else 0f,
        animationSpec = tween(140),
        label = "PaneProjectRowHighlight",
    )
    val pressAlpha by animateFloatAsState(
        targetValue = if (isPressed && enabled) {
            if (isDark) 0.06f else 0.045f
        } else {
            0f
        },
        animationSpec = tween(durationMillis = if (isPressed) 60 else 90),
        label = "PaneProjectRowPress",
    )
    val bg = resolvePaneRowBackground(
        activeColor = selectedRowColor,
        highlightAlpha = highlightAlpha,
        pressColor = if (isDark) Color.White else Color.Black,
        pressAlpha = if (isPressed || !isDraftActive) pressAlpha else 0f,
    )
    // 灞曞紑鎬佷笅灏嗘枃浠跺す鏍囬 softly 闄嶆潈锛岃涓嬫柟缂╄繘灞曞紑鐨勫瓙瀵硅瘽鎴愪负娓呮櫚鐒︾偣銆?
    val labelColor = when {
        isDraftActive -> colors.onSurface
        expanded -> colors.onSurfaceVariantSummary
        else -> colors.onSurface
    }
    val folderTint = when {
        isDraftActive -> colors.primary
        expanded -> colors.onSurfaceVariantSummary.let { it.copy(alpha = it.alpha * 0.85f) }
        else -> colors.onSurface.copy(alpha = 0.82f)
    }
    val actionTint = colors.onSurfaceVariantActions
    val moreLabel = stringResource(R.string.action_more)
    val newChatLabel = stringResource(R.string.project_new_chat_desc, project.name)
    val editText = stringResource(R.string.project_edit)
    val openFilesText = stringResource(R.string.project_hub_open_files)
    val openTerminalText = stringResource(R.string.project_hub_open_terminal)
    val deleteText = stringResource(R.string.project_delete)
    val menuItems = buildList {
        add(EtaMenuItem<() -> Unit>(value = onEdit, text = editText, icon = EtaIcons.Edit))
        if (!project.workingDirLabel.isNullOrBlank()) {
            add(EtaMenuItem(value = onOpenFiles, text = openFilesText, icon = EtaIcons.Folder))
            add(EtaMenuItem(value = onOpenTerminal, text = openTerminalText, icon = EtaIcons.Computer))
        }
        add(
            EtaMenuItem(
                value = onDelete,
                text = deleteText,
                icon = EtaIcons.Delete,
                dividerBefore = true,
                contentColor = colors.error,
            ),
        )
    }

    EtaAnchoredMenu(
        expanded = showMenu && enabled,
        onExpandedChange = { open ->
            if (open && enabled) showMenu = true else if (!open) showMenu = false
        },
        items = menuItems,
        onItemClick = { item ->
            showMenu = false
            item.value()
        },
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ConversationPanelMetrics.PaneHorizontalPadding)
            .graphicsLayer { alpha = 1f - 0.52f * selectionProgress() },
    ) { openMenu ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = ConversationPanelMetrics.RowMinHeight)
                .etaSurface(color = bg, cornerRadius = ConversationPanelMetrics.RowCornerRadius)
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = null,
                    enabled = enabled,
                    onClick = onToggleExpand,
                    onLongClick = {
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                        openMenu()
                    },
                )
                .padding(start = ConversationPanelMetrics.RowHorizontalPadding, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            EtaIcon(
                imageVector = EtaIcons.Folder,
                contentDescription = null,
                modifier = Modifier.size(EtaIconSizes.ListAction),
                tint = folderTint,
            )
            Spacer(Modifier.width(ConversationPanelMetrics.ShortcutIconGap))
            EtaText(
                text = project.name,
                style = EtaTheme.textStyles.body1.copy(fontSize = 15.5.sp),
                fontWeight = if (isDraftActive) FontWeight.Medium else FontWeight.Normal,
                color = labelColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (showMoreButton) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .clickable(
                            enabled = enabled,
                            role = Role.Button,
                            onClickLabel = moreLabel,
                            onClick = openMenu,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    EtaIcon(
                        imageVector = EtaIcons.More,
                        contentDescription = moreLabel,
                        modifier = Modifier.size(EtaIconSizes.Inline),
                        tint = actionTint,
                    )
                }
            }
            Spacer(Modifier.width(2.dp))
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .clickable(
                        enabled = enabled,
                        role = Role.Button,
                        onClickLabel = newChatLabel,
                        onClick = onNewConversation,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                EtaIcon(
                    imageVector = EtaIcons.Add,
                    contentDescription = newChatLabel,
                    modifier = Modifier.size(EtaIconSizes.Inline),
                    tint = actionTint,
                )
            }
        }
    }
}

@Composable
private fun PaneProjectEmptyRow(
    enabled: Boolean,
    selectionProgress: () -> Float,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ConversationPanelMetrics.PaneHorizontalPadding)
            .graphicsLayer { alpha = 1f - 0.52f * selectionProgress() }
            .heightIn(min = 38.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(
                start = ConversationPanelMetrics.RowHorizontalPadding + ProjectChildIndent,
                end = ConversationPanelMetrics.RowHorizontalPadding,
                top = 6.dp,
                bottom = 8.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val emptySummaryColor = EtaTheme.colors.onSurfaceVariantSummary
        EtaText(
            text = stringResource(R.string.project_empty_chats),
            style = EtaTheme.textStyles.footnote1.copy(fontSize = 13.sp),
            color = emptySummaryColor.copy(alpha = emptySummaryColor.alpha * 0.75f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PaneProjectMoreRow(
    showingAll: Boolean,
    hiddenCount: Int,
    enabled: Boolean,
    selectionProgress: () -> Float,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ConversationPanelMetrics.PaneHorizontalPadding)
            .graphicsLayer { alpha = 1f - 0.52f * selectionProgress() }
            .heightIn(min = 36.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(
                start = ConversationPanelMetrics.RowHorizontalPadding + ProjectChildIndent,
                end = ConversationPanelMetrics.RowHorizontalPadding,
                top = 6.dp,
                bottom = 6.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EtaText(
            text = if (showingAll) {
                stringResource(R.string.project_show_less)
            } else {
                stringResource(R.string.project_show_more, hiddenCount)
            },
            style = EtaTheme.textStyles.footnote1.copy(
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
            ),
            color = EtaTheme.colors.onSurfaceVariantSummary,
            maxLines = 1,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ConversationHistoryRow(
    conversation: ConversationSummaryUi,
    isCurrentConversation: Boolean,
    showProjectBadge: Boolean,
    leadingIndent: Dp = 0.dp,
    selectionMode: Boolean,
    keepSelectionSlot: Boolean,
    selectionProgress: () -> Float,
    checked: Boolean,
    onClick: () -> Unit,
    onTogglePin: () -> Unit,
    onRename: () -> Unit,
    onMoveToProject: () -> Unit,
    onRemoveFromProject: () -> Unit,
    onExport: () -> Unit,
    onEnterSelectionMode: () -> Unit,
    onDelete: () -> Unit,
) {
    var showActionMenu by remember { mutableStateOf(false) }
    val hapticFeedback = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val colors = EtaTheme.colors
    val isDark = colors.surface.luminance() < 0.5f
    val selected = !selectionMode && isCurrentConversation
    val isHighlighted = if (selectionMode) checked else selected

    // 鍚岃壊鐩搁€忔槑搴﹁繃娓★細閬垮厤娴呰壊绾櫧鍧椾笌 Color.Transparent锛堥€忔槑榛?#00000000锛夊湪 Oklab 鎻掑€兼椂缁忕敱娣辩伆/榛戠伆闂幇銆?
    val activeColor = when {
        selectionMode -> colors.primary.copy(alpha = if (isDark) 0.16f else 0.09f)
        isDark -> Color.White.copy(alpha = 0.09f)
        else -> conversationPaneCardColor()
    }
    val highlightAlpha by animateFloatAsState(
        targetValue = if (isHighlighted) 1f else 0f,
        animationSpec = tween(140),
        label = "PaneRowHighlight",
    )
    // 浠呮寜浣忔湡闂寸粰鍑鸿交閲忔寜鍘嬫€侊紱鏉炬墜鍒囧叆閫変腑鎬佹椂绔嬪埢褰掗浂锛岄伩鍏嶅欢杩熼噴鏀炬殫灞傜洊鍦ㄧ函鐧芥诞鍧椾笂銆?
    val pressAlpha by animateFloatAsState(
        targetValue = if (isPressed) {
            if (isDark) 0.06f else 0.045f
        } else {
            0f
        },
        animationSpec = tween(durationMillis = if (isPressed) 60 else 90),
        label = "PaneRowPress",
    )
    val rowBackground = resolvePaneRowBackground(
        activeColor = activeColor,
        highlightAlpha = highlightAlpha,
        pressColor = if (isDark) Color.White else Color.Black,
        pressAlpha = if (isPressed || !selected) pressAlpha else 0f,
    )
    val rowModifier = Modifier.etaSurface(
        color = rowBackground,
        cornerRadius = ConversationPanelMetrics.RowCornerRadius,
    )

    val titleColor = colors.onSurface
    val summaryColor = colors.onSurfaceVariantSummary
    val accentColor = colors.primary
    val avatarBorderColor = if (isDark) {
        Color.White.copy(alpha = 0.14f)
    } else {
        Color.Black.copy(alpha = 0.08f)
    }
    val pinText = stringResource(
        if (conversation.isPinned) {
            R.string.action_unpin_conversation
        } else {
            R.string.action_pin_conversation
        },
    )
    val renameText = stringResource(R.string.action_rename)
    val moveText = stringResource(R.string.project_move_action)
    val removeFromProjectText = stringResource(R.string.project_remove_action)
    val exportText = stringResource(R.string.action_export)
    val multiSelectText = stringResource(R.string.action_multi_select)
    val deleteText = stringResource(R.string.action_delete)
    val menuItems = buildList {
        add(EtaMenuItem<() -> Unit>(value = onTogglePin, text = pinText, icon = EtaIcons.Bookmark))
        add(EtaMenuItem(value = onRename, text = renameText, icon = EtaIcons.Edit))
        add(EtaMenuItem(value = onMoveToProject, text = moveText, icon = EtaIcons.MoveFile))
        if (conversation.projectId != null) {
            add(EtaMenuItem(value = onRemoveFromProject, text = removeFromProjectText, icon = EtaIcons.Remove2))
        }
        add(EtaMenuItem(value = onExport, text = exportText, icon = EtaIcons.Download))
        add(EtaMenuItem(value = onEnterSelectionMode, text = multiSelectText, icon = EtaIcons.MultiSelect))
        add(
            EtaMenuItem(
                value = onDelete,
                text = deleteText,
                icon = EtaIcons.Delete,
                dividerBefore = true,
                contentColor = colors.error,
            ),
        )
    }

    EtaAnchoredMenu(
        expanded = showActionMenu && !selectionMode,
        onExpandedChange = { open ->
            if (open && !selectionMode) showActionMenu = true else if (!open) showActionMenu = false
        },
        items = menuItems,
        onItemClick = { item ->
            showActionMenu = false
            item.value()
        },
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ConversationPanelMetrics.PaneHorizontalPadding),
    ) { openMenu ->
        // 绾靛悜鍐呰竟璺濆彧鏀惧湪鏂囨湰鍒椾笂锛屼繚璇?Checkbox(26dp) 涓庢洿澶氭寜閽?28dp) 杩涘嚭鏃惰楂樻亽瀹氫负 46dp锛屽交搴曟秷闄ゅ垪琛ㄦ姈鍔ㄣ€?
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = ConversationPanelMetrics.RowMinHeight)
                .then(rowModifier)
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onClick,
                    onLongClick = if (selectionMode) {
                        null
                    } else {
                        {
                            hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                            openMenu()
                        }
                    },
                )
                .padding(
                    start = ConversationPanelMetrics.RowHorizontalPadding + leadingIndent,
                    end = if (isCurrentConversation) 8.dp else ConversationPanelMetrics.RowHorizontalPadding,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (keepSelectionSlot) {
                Box(
                    modifier = Modifier.layout { measurable, constraints ->
                        val p = selectionProgress().coerceIn(0f, 1f)
                        val placeable = measurable.measure(constraints.copy(minWidth = 0))
                        val slotWidth = ((placeable.width + 11.dp.roundToPx()) * p).fastRoundToInt()
                        layout(slotWidth, placeable.height) {
                            placeable.placeRelativeWithLayer(0, 0) {
                                alpha = p
                                val scale = 0.72f + 0.28f * p
                                scaleX = scale
                                scaleY = scale
                            }
                        }
                    },
                ) {
                    Checkbox(
                        modifier = Modifier.size(26.dp),
                        checked = checked,
                        enabled = true,
                        colors = CouiCheckboxDefaults.colors(
                            checked = CouiTheme.colorSchemeFor(isDark).checkboxAccent,
                            dark = isDark,
                        ),
                    )
                }
            }

            if (conversation.characterName != null) {
                CharacterAvatar(
                    name = conversation.characterName,
                    avatarPath = conversation.characterAvatarPath,
                    size = ConversationPanelMetrics.CharacterAvatarSize,
                    shape = CircleShape,
                    borderWidth = 0.5.dp,
                    borderColor = avatarBorderColor,
                )
                Spacer(Modifier.width(ConversationPanelMetrics.CharacterAvatarGap))
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = ConversationPanelMetrics.RowVerticalPadding),
            ) {
                val title = conversation.title.ifBlank { conversation.preview }
                EtaText(
                    text = title,
                    color = titleColor,
                    style = EtaTheme.textStyles.body1.copy(fontSize = 15.5.sp),
                    fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                // 鏍囬涓庤鑹插悕鐩稿悓锛堝灏氭湭鍙戣捣棣栬疆瀵硅瘽鐨勮鑹蹭細璇濓級鏃朵笉鍐嶉噸澶嶇浜岃銆?
                val subtitle = listOfNotNull(
                    conversation.characterName?.takeIf { it != title },
                    conversation.projectName?.takeIf { showProjectBadge },
                ).joinToString(" 路 ")
                if (subtitle.isNotEmpty()) {
                    EtaText(
                        text = subtitle,
                        style = EtaTheme.textStyles.footnote1.copy(fontSize = 12.sp),
                        color = summaryColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                conversation.runStatus?.let { status ->
                    EtaText(
                        text = status,
                        style = EtaTheme.textStyles.footnote1.copy(fontSize = 12.sp),
                        color = accentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }

            if (conversation.isActiveRun) {
                Box(
                    modifier = Modifier
                        .padding(start = ConversationPanelMetrics.ActiveDotGap)
                        .size(ConversationPanelMetrics.ActiveDotSize)
                        .clip(CircleShape)
                        .background(accentColor),
                )
            }

            if (isCurrentConversation) {
                val moreLabel = stringResource(R.string.action_more)
                Box(
                    modifier = Modifier
                        .then(if (selectionMode) Modifier.clearAndSetSemantics {} else Modifier)
                        .layout { measurable, constraints ->
                            val p = (1f - selectionProgress()).coerceIn(0f, 1f)
                            val placeable = measurable.measure(constraints.copy(minWidth = 0))
                            val slotWidth = ((placeable.width + 4.dp.roundToPx()) * p).fastRoundToInt()
                            layout(slotWidth, placeable.height) {
                                placeable.placeRelativeWithLayer(slotWidth - placeable.width, 0) {
                                    alpha = p
                                    val scale = 0.75f + 0.25f * p
                                    scaleX = scale
                                    scaleY = scale
                                }
                            }
                        }
                        .size(28.dp)
                        .clip(CircleShape)
                        .clickable(
                            enabled = !selectionMode,
                            role = Role.Button,
                            onClickLabel = moreLabel,
                        ) {
                            openMenu()
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    EtaIcon(
                        imageVector = EtaIcons.More,
                        contentDescription = moreLabel,
                        modifier = Modifier.size(EtaIconSizes.ListAction),
                        tint = summaryColor,
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyConversations(isSearching: Boolean) {
    val primaryTextColor = EtaTheme.colors.onSurfaceVariantSummary
    val secondaryTextColor = primaryTextColor.copy(alpha = primaryTextColor.alpha * 0.78f)
    val badgeBg = conversationPaneCardColor()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                horizontal = ConversationPanelMetrics.PaneHorizontalPadding + 12.dp,
                vertical = ConversationPanelMetrics.EmptyVerticalPadding,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .etaSurface(color = badgeBg, cornerRadius = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (isSearching) {
                EtaIcon(
                    imageVector = EtaIcons.Search,
                    contentDescription = null,
                    modifier = Modifier.size(EtaIconSizes.Standard),
                    tint = secondaryTextColor,
                )
            } else {
                EtaIcon(
                    imageVector = ConversationPaneIcons.BrandEta,
                    contentDescription = null,
                    modifier = Modifier.size(EtaIconSizes.ListAction),
                    tint = secondaryTextColor,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        EtaText(
            text = stringResource(
                if (isSearching) R.string.conversation_no_results else R.string.conversation_empty,
            ),
            color = primaryTextColor,
            style = EtaTheme.textStyles.body2,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
        )
        if (!isSearching) {
            Spacer(Modifier.height(4.dp))
            EtaText(
                text = stringResource(R.string.conversation_empty_hint),
                color = secondaryTextColor,
                style = EtaTheme.textStyles.footnote1.copy(fontSize = 12.sp),
                textAlign = TextAlign.Center,
            )
        }
    }
}

internal fun resolvePaneRowBackground(
    activeColor: Color,
    highlightAlpha: Float,
    pressColor: Color,
    pressAlpha: Float,
): Color {
    val base = activeColor.copy(alpha = activeColor.alpha * highlightAlpha.coerceIn(0f, 1f))
    val overlayAlpha = pressAlpha.coerceIn(0f, 1f)
    return when {
        overlayAlpha <= 0.001f -> base
        base.alpha <= 0.001f -> pressColor.copy(alpha = overlayAlpha)
        else -> pressColor.copy(alpha = overlayAlpha).compositeOver(base)
    }
}
