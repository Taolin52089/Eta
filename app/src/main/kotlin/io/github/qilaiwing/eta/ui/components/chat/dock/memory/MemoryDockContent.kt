@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package io.github.qilaiwing.eta.ui.components.chat.dock.memory

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.delete
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.model.provider.AgentModelClient
import io.github.qilaiwing.eta.data.repository.AgentMemoryStore
import io.github.qilaiwing.eta.ui.components.EtaMonospace
import io.github.qilaiwing.eta.ui.components.ListEmptyState
import io.github.qilaiwing.eta.ui.components.StatusError
import io.github.qilaiwing.eta.ui.components.StatusSuccess
import io.github.qilaiwing.eta.ui.components.StatusWarning
import io.github.qilaiwing.eta.ui.components.rememberDraftTextFieldState
import java.text.DateFormat
import java.util.Date
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.InputField
import top.yukonga.miuix.kmp.basic.SearchBar
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Bookmark
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.icon.symbol.MemoryFunction
import top.yukonga.miuix.kmp.icon.symbol.Messages
import top.yukonga.miuix.kmp.icon.symbol.Notes
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 会话底栏「记忆」面板正文。
 *
 * 宿主提供有界高度的玻璃面板外壳、标题、关闭与手势；这里只渲染正文并接收
 * [Modifier]。数据直接来自 MEMORY.md、当前会话 history 和记忆来源旁车文件，
 * 不使用页面 backdrop，也不自采样背景。
 */
@Composable
internal fun MemoryDockContent(
    conversation: MemoryDockConversation,
    modifier: Modifier = Modifier,
) {
    val appContext = LocalContext.current.applicationContext
    val controller = remember(conversation.id) {
        MemoryDockController(appContext, conversation)
    }
    DisposableEffect(controller) {
        onDispose { controller.close() }
    }
    LaunchedEffect(controller) {
        controller.refresh()
    }
    LaunchedEffect(
        conversation.id,
        conversation.title,
        conversation.history.size,
        conversation.history.lastOrNull()?.messageId,
    ) {
        controller.updateConversation(conversation)
    }
    MemoryDockPanel(
        state = controller.uiState,
        controller = controller,
        modifier = modifier,
    )
}

/**
 * 只传会话 key 的便捷入口：标题和持久化 journal 由面板自行从数据库读取。
 * 宿主已有当前 journal 时优先传 [history]，可让本会话的摘要和 memory_write
 * 证据随聊天实时更新；只传压缩后的 history 时，压缩前的写入证据可能缺失。
 */
@Composable
internal fun MemoryDockContent(
    conversationKey: String?,
    modifier: Modifier = Modifier,
    conversationTitle: String = "",
    history: List<AgentModelClient.ConversationMessage> = emptyList(),
) {
    MemoryDockContent(
        conversation = MemoryDockConversation(
            id = conversationKey,
            title = conversationTitle,
            history = history,
        ),
        modifier = modifier,
    )
}

@Composable
private fun MemoryDockPanel(
    state: MemoryDockUiState,
    controller: MemoryDockController,
    modifier: Modifier,
) {
    val dateTime = rememberDateTimeFormatter()
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp),
    ) {
        MemoryDockSearchRow(state, controller)
        state.editor?.let { editor ->
            key(editor.sessionId) {
                MemoryDockEditorCard(editor, state, controller)
            }
        }
        state.notice?.let { notice ->
            MemoryDockNoticeBanner(notice, controller, Modifier.padding(top = 8.dp))
        }
        when {
            state.isInitialLoading -> MemoryDockLoading(Modifier.weight(1f))
            state.loadErrorRes != null && state.document == null -> MemoryDockLoadError(
                summaryRes = state.loadErrorRes ?: R.string.dock_memory_error_summary,
                onRetry = controller::refresh,
                modifier = Modifier.weight(1f),
            )
            state.document == null -> MemoryDockLoading(Modifier.weight(1f))
            else -> MemoryDockList(state, controller, dateTime, Modifier.weight(1f))
        }
    }
}

@Composable
private fun MemoryDockSearchRow(
    state: MemoryDockUiState,
    controller: MemoryDockController,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SearchBar(
            modifier = Modifier.weight(1f),
            insideMargin = DpSize(0.dp, 0.dp),
            expanded = false,
            onExpandedChange = {},
            inputField = {
                InputField(
                    query = state.query,
                    onQueryChange = controller::updateQuery,
                    onSearch = {},
                    expanded = false,
                    onExpandedChange = {},
                    label = stringResource(R.string.dock_memory_search_hint),
                )
            },
            content = {},
        )
        Spacer(Modifier.width(8.dp))
        MemoryDockCircleButton(
            icon = MiuixIcons.Symbol.Add,
            description = stringResource(R.string.dock_memory_add),
            enabled = !state.isSaving,
            onClick = { controller.startAdd(sectionTitle = null, pinToCore = false) },
        )
        Spacer(Modifier.width(6.dp))
        MemoryDockCircleButton(
            icon = MiuixIcons.Symbol.Refresh,
            description = stringResource(R.string.dock_memory_refresh),
            enabled = !state.isLoading && !state.isSaving,
            onClick = controller::refresh,
        )
    }
}

@Composable
private fun MemoryDockCircleButton(
    icon: VariableSymbol,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Box(
        modifier = Modifier
            .size(40.dp)
            .squircleBackground(colors.surfaceContainer, 12.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = rememberSymbolPainter(icon),
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = if (enabled) colors.onSurface else colors.disabledOnSurface,
        )
    }
}

@Composable
private fun MemoryDockNoticeBanner(
    notice: MemoryDockNotice,
    controller: MemoryDockController,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val error = StatusError
    val toneColor = when (notice.tone) {
        MemoryDockNoticeTone.Info -> colors.primary
        MemoryDockNoticeTone.Success -> StatusSuccess
        MemoryDockNoticeTone.Warning -> StatusWarning
        MemoryDockNoticeTone.Error -> error
    }
    val isDark = colors.surface.luminance() < 0.5f
    val dismissDescription = stringResource(R.string.dock_memory_notice_dismiss)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .squircleSurface(toneColor.copy(alpha = if (isDark) 0.14f else 0.08f), 12.dp)
            .squircleBorder(0.5.dp, toneColor.copy(alpha = 0.28f), 12.dp)
            .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            painter = rememberSymbolPainter(
                if (notice.tone == MemoryDockNoticeTone.Success) MiuixIcons.Symbol.Ok else MiuixIcons.Symbol.Info,
            ),
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = toneColor,
        )
        Text(
            text = stringResource(notice.messageRes, *notice.args.toTypedArray()),
            style = MiuixTheme.textStyles.footnote1,
            color = colors.onSurface,
            modifier = Modifier.weight(1f),
        )
        notice.actionRes?.let { actionRes ->
            TextButton(
                text = stringResource(actionRes),
                onClick = {
                    when (notice.action) {
                        MemoryDockNoticeAction.Reload,
                        MemoryDockNoticeAction.RetryLoad -> {
                            controller.dismissNotice()
                            controller.refresh()
                        }
                        MemoryDockNoticeAction.Dismiss -> controller.dismissNotice()
                        null -> Unit
                    }
                },
                minHeight = 32.dp,
                insideMargin = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
            )
        }
        Box(
            modifier = Modifier
                .size(28.dp)
                .clickable(role = Role.Button) { controller.dismissNotice() }
                .semantics { contentDescription = dismissDescription },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.Close1),
                contentDescription = null,
                modifier = Modifier.size(15.dp),
                tint = colors.onSurfaceVariantSummary,
            )
        }
    }
}

@Composable
private fun MemoryDockList(
    state: MemoryDockUiState,
    controller: MemoryDockController,
    dateTime: DateFormat,
    modifier: Modifier = Modifier,
) {
    val document = state.document ?: return
    val query = state.query.trim()
    val filtered = remember(document, query) { filterDocument(document, query) }
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "status") {
            MemoryDockStatusCard(state, controller)
        }
        item(key = "session") {
            MemoryDockSessionCard(state, controller, dateTime)
        }
        when {
            document.isEmpty && query.isBlank() -> item(key = "empty") {
                MemoryDockEmptyState(document, controller)
            }
            query.isNotBlank() && filtered.entries.isEmpty() -> item(key = "search-empty") {
                MemoryDockSearchEmptyState(controller)
            }
            else -> {
                val core = filtered.sections.firstOrNull { it.isCore }
                if (core != null || query.isBlank()) {
                    item(key = "pinned") {
                        MemoryDockPinnedSection(core, state, controller, dateTime)
                    }
                }
                filtered.sections.filter { !it.isCore }.forEach { section ->
                    item(key = "section:${section.title}:${section.headingLine}") {
                        MemoryDockSectionCard(
                            section = section,
                            displayTitle = sectionDisplayTitle(section.title),
                            subtitle = null,
                            isCore = false,
                            state = state,
                            controller = controller,
                            dateTime = dateTime,
                            sectionTitleForAdd = section.title,
                        )
                    }
                }
            }
        }
        item(key = "footer") {
            MemoryDockFooter()
        }
    }
}

private fun filterDocument(document: MemoryDockDocument, query: String): MemoryDockDocument {
    if (query.isBlank()) return document
    val sections = document.sections.mapNotNull { section ->
        val matches = if (section.title.contains(query, ignoreCase = true)) {
            section.entries
        } else {
            section.entries.filter { it.matches(query) }
        }
        if (matches.isEmpty()) null else section.copy(entries = matches)
    }
    return document.copy(sections = sections, entries = sections.flatMap { it.entries })
}

@Composable
internal fun MemoryDockStatusCard(
    state: MemoryDockUiState,
    controller: MemoryDockController,
) {
    val colors = MiuixTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .squircleSurface(colors.surfaceContainer, 16.dp)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.MemoryFunction),
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = colors.primary,
            )
            Spacer(Modifier.width(8.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(
                        if (state.enabled) R.string.dock_memory_status_on else R.string.dock_memory_status_off,
                    ),
                    style = MiuixTheme.textStyles.body1,
                    fontWeight = FontWeight.Medium,
                    color = colors.onSurface,
                )
                Text(
                    text = stringResource(
                        if (state.enabled) {
                            R.string.dock_memory_status_on_summary
                        } else {
                            R.string.dock_memory_status_off_warning
                        },
                    ),
                    style = MiuixTheme.textStyles.footnote1,
                    color = colors.onSurfaceVariantSummary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (state.isLoading) {
                InfiniteProgressIndicator(size = 18.dp)
            } else {
                val toggleDescription = stringResource(R.string.dock_memory_status_toggle_desc)
                Switch(
                    checked = state.enabled,
                    onCheckedChange = controller::setEnabled,
                    enabled = !state.isSaving,
                    modifier = Modifier.semantics { contentDescription = toggleDescription },
                )
            }
        }
        HorizontalDivider(
            thickness = 0.5.dp,
            color = colors.dividerLine.copy(alpha = 0.45f),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "MEMORY.md",
                style = MiuixTheme.textStyles.footnote1,
                fontWeight = FontWeight.Medium,
                color = colors.onSurface,
            )
            Text(
                text = stringResource(
                    R.string.dock_memory_status_usage,
                    formatBytes(state.snapshot?.byteSize ?: 0),
                    formatBytes(AgentMemoryStore.MAX_FILE_BYTES),
                ),
                style = MiuixTheme.textStyles.footnote1,
                color = colors.onSurfaceVariantSummary,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(
                    R.string.dock_memory_status_core_budget,
                    state.context?.coreBudgetChars ?: 0,
                ),
                style = MiuixTheme.textStyles.footnote1,
                color = colors.onSurfaceVariantSummary,
            )
            Text(
                text = stringResource(
                    R.string.dock_memory_status_items,
                    state.document?.entries?.size ?: 0,
                ),
                style = MiuixTheme.textStyles.footnote1,
                color = colors.onSurfaceVariantSummary,
            )
        }
        if (state.context?.coreTruncated == true) {
            Text(
                text = stringResource(R.string.dock_memory_status_core_over),
                style = MiuixTheme.textStyles.footnote2,
                color = StatusWarning,
            )
        }
    }
}

@Composable
private fun MemoryDockSessionCard(
    state: MemoryDockUiState,
    controller: MemoryDockController,
    dateTime: DateFormat,
) {
    val colors = MiuixTheme.colorScheme
    val session = state.session
    val hasConversation = !session.conversationId.isNullOrBlank()
    val untitledConversation = stringResource(R.string.dock_memory_session_untitled)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .squircleSurface(colors.surfaceContainer, 16.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (hasConversation) {
                        Modifier.clickable(role = Role.Button) { controller.toggleSessionExpanded() }
                    } else {
                        Modifier
                    },
                )
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.Messages),
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = colors.primary,
            )
            Spacer(Modifier.width(8.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(
                        if (hasConversation) R.string.dock_memory_session_title else R.string.dock_memory_session_empty_title,
                    ),
                    style = MiuixTheme.textStyles.body1,
                    fontWeight = FontWeight.Medium,
                    color = colors.onSurface,
                )
                Text(
                    text = if (hasConversation) {
                        session.title.ifBlank { untitledConversation }
                    } else {
                        stringResource(R.string.dock_memory_session_empty_summary)
                    },
                    style = MiuixTheme.textStyles.footnote1,
                    color = colors.onSurfaceVariantSummary,
                    maxLines = if (hasConversation) 1 else 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (hasConversation) {
                    Text(
                        text = sessionSummaryLine(session),
                        style = MiuixTheme.textStyles.footnote2,
                        color = colors.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (hasConversation) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.ChevronForward),
                    contentDescription = null,
                    modifier = Modifier
                        .size(16.dp)
                        .rotate(if (state.sessionExpanded) 90f else 0f),
                    tint = colors.onSurfaceVariantActions,
                )
            }
        }
        if (hasConversation && state.sessionExpanded) {
            HorizontalDivider(
                thickness = 0.5.dp,
                color = colors.dividerLine.copy(alpha = 0.45f),
            )
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (session.hasHistory) {
                    Text(
                        text = stringResource(
                            R.string.dock_memory_session_stats,
                            session.messageCount,
                            session.userTurns,
                            session.toolCalls,
                        ),
                        style = MiuixTheme.textStyles.footnote1,
                        color = colors.onSurfaceVariantSummary,
                    )
                } else {
                    Text(
                        text = stringResource(R.string.dock_memory_session_no_history),
                        style = MiuixTheme.textStyles.footnote1,
                        color = colors.onSurfaceVariantSummary,
                    )
                }
                session.updatedAtMillis?.let { updated ->
                    Text(
                        text = stringResource(
                            R.string.dock_memory_session_updated,
                            formatTime(updated, dateTime),
                        ),
                        style = MiuixTheme.textStyles.footnote2,
                        color = colors.onSurfaceVariantSummary,
                    )
                }
                SessionCoreBlock(session, state.enabled)
                if (session.hasHistory) {
                    SessionCompactionBlock(session)
                    SessionWritesBlock(session)
                }
                Text(
                    text = stringResource(R.string.dock_memory_session_note),
                    style = MiuixTheme.textStyles.footnote2,
                    color = colors.onSurfaceVariantSummary,
                )
            }
        }
    }
}

@Composable
private fun sessionSummaryLine(session: MemoryDockSessionSummary): String =
    if (!session.hasHistory) {
        stringResource(R.string.dock_memory_session_no_history)
    } else {
        stringResource(
            R.string.dock_memory_session_stats_short,
            session.messageCount,
            session.userTurns,
        )
    }

@Composable
private fun SessionCoreBlock(
    session: MemoryDockSessionSummary,
    enabled: Boolean,
) {
    val colors = MiuixTheme.colorScheme
    var expanded by remember(session.conversationId, session.revision) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = stringResource(R.string.dock_memory_session_core),
            style = MiuixTheme.textStyles.footnote1,
            fontWeight = FontWeight.Medium,
            color = colors.onSurface,
        )
        if (!enabled) {
            Text(
                text = stringResource(R.string.dock_memory_session_core_disabled),
                style = MiuixTheme.textStyles.footnote2,
                color = StatusWarning,
            )
        }
        if (session.coreContent.isBlank()) {
            Text(
                text = stringResource(R.string.dock_memory_session_core_empty),
                style = MiuixTheme.textStyles.footnote2,
                color = colors.onSurfaceVariantSummary,
            )
        } else {
            SelectionContainer {
                Text(
                    text = session.coreContent,
                    style = MiuixTheme.textStyles.footnote1.copy(
                        fontFamily = EtaMonospace,
                        lineHeight = 18.sp,
                    ),
                    color = colors.onSurfaceVariantSummary,
                    maxLines = if (expanded) 80 else 6,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (session.coreContent.length > CORE_PREVIEW_CHARS ||
                session.coreContent.count { it == '\n' } > 5
            ) {
                TextButton(
                    text = stringResource(
                        if (expanded) R.string.dock_memory_session_show_less else R.string.dock_memory_session_show_more,
                    ),
                    onClick = { expanded = !expanded },
                    minHeight = 28.dp,
                    insideMargin = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                )
            }
            if (session.coreTruncated) {
                Text(
                    text = stringResource(R.string.dock_memory_session_core_truncated),
                    style = MiuixTheme.textStyles.footnote2,
                    color = StatusWarning,
                )
            }
            Text(
                text = stringResource(
                    R.string.dock_memory_session_revision,
                    shortRevision(session.revision),
                    formatBytes(session.byteSize),
                ),
                style = MiuixTheme.textStyles.footnote2,
                color = colors.onSurfaceVariantSummary,
            )
        }
    }
}

@Composable
private fun SessionCompactionBlock(session: MemoryDockSessionSummary) {
    val colors = MiuixTheme.colorScheme
    var expanded by remember(session.conversationId, session.compactionSummary) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = stringResource(R.string.dock_memory_session_compaction),
            style = MiuixTheme.textStyles.footnote1,
            fontWeight = FontWeight.Medium,
            color = colors.onSurface,
        )
        val summary = session.compactionSummary
        if (summary.isNullOrBlank()) {
            Text(
                text = stringResource(R.string.dock_memory_session_no_compaction),
                style = MiuixTheme.textStyles.footnote2,
                color = colors.onSurfaceVariantSummary,
            )
        } else {
            Text(
                text = summary,
                style = MiuixTheme.textStyles.footnote1,
                color = colors.onSurfaceVariantSummary,
                maxLines = if (expanded) 80 else 4,
                overflow = TextOverflow.Ellipsis,
            )
            if (summary.length > COMPACTION_PREVIEW_CHARS ||
                summary.count { it == '\n' } > 3
            ) {
                TextButton(
                    text = stringResource(
                        if (expanded) R.string.dock_memory_session_show_less else R.string.dock_memory_session_show_more,
                    ),
                    onClick = { expanded = !expanded },
                    minHeight = 28.dp,
                    insideMargin = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                )
            }
            session.compactionCoveredTurns?.let { turns ->
                Text(
                    text = stringResource(R.string.dock_memory_session_compaction_covered, turns),
                    style = MiuixTheme.textStyles.footnote2,
                    color = colors.onSurfaceVariantSummary,
                )
            }
        }
    }
}

@Composable
private fun SessionWritesBlock(session: MemoryDockSessionSummary) {
    val colors = MiuixTheme.colorScheme
    val errorColor = StatusError
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.dock_memory_session_writes),
                style = MiuixTheme.textStyles.footnote1,
                fontWeight = FontWeight.Medium,
                color = colors.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = session.writes.size.toString(),
                style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                color = colors.onSurfaceVariantSummary,
            )
        }
        if (session.writes.isEmpty()) {
            Text(
                text = stringResource(R.string.dock_memory_session_no_writes),
                style = MiuixTheme.textStyles.footnote2,
                color = colors.onSurfaceVariantSummary,
            )
        } else {
            session.writes.asReversed().take(MAX_SESSION_WRITES).forEach { write ->
                val statusColor = when (write.success) {
                    true -> StatusSuccess
                    false -> errorColor
                    null -> colors.onSurfaceVariantSummary
                }
                val status = stringResource(
                    when (write.success) {
                        true -> R.string.dock_memory_session_write_success
                        false -> R.string.dock_memory_session_write_failed
                        null -> R.string.dock_memory_session_write_pending
                    },
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        painter = rememberSymbolPainter(
                            when (write.success) {
                                true -> MiuixIcons.Symbol.Ok
                                false -> MiuixIcons.Symbol.Close1
                                null -> MiuixIcons.Symbol.MemoryFunction
                            },
                        ),
                        contentDescription = null,
                        modifier = Modifier.size(12.dp),
                        tint = statusColor,
                    )
                    Text(
                        text = stringResource(
                            R.string.dock_memory_session_write_line,
                            write.operation.sessionWriteLabel(),
                            write.turn,
                        ) + " · " + status,
                        style = MiuixTheme.textStyles.footnote2,
                        color = colors.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            val hidden = session.writes.size - MAX_SESSION_WRITES
            if (hidden > 0) {
                Text(
                    text = stringResource(R.string.dock_memory_session_writes_more, hidden),
                    style = MiuixTheme.textStyles.footnote2,
                    color = colors.onSurfaceVariantSummary,
                )
            }
        }
    }
}

@Composable
private fun MemoryDockPinnedSection(
    section: MemoryDockSection?,
    state: MemoryDockUiState,
    controller: MemoryDockController,
    dateTime: DateFormat,
) {
    MemoryDockSectionCard(
        section = section,
        displayTitle = stringResource(R.string.dock_memory_pinned_title),
        subtitle = stringResource(R.string.dock_memory_pinned_subtitle),
        isCore = true,
        state = state,
        controller = controller,
        dateTime = dateTime,
        emptyTitle = stringResource(R.string.dock_memory_pinned_empty_title),
        emptySummary = stringResource(R.string.dock_memory_pinned_empty_summary),
        sectionTitleForAdd = MemoryDockDocument.CORE_TITLE,
    )
}

@Composable
private fun MemoryDockSectionCard(
    section: MemoryDockSection?,
    displayTitle: String,
    subtitle: String?,
    isCore: Boolean,
    state: MemoryDockUiState,
    controller: MemoryDockController,
    dateTime: DateFormat,
    sectionTitleForAdd: String,
    emptyTitle: String? = null,
    emptySummary: String? = null,
) {
    val colors = MiuixTheme.colorScheme
    val entries = section?.entries.orEmpty()
    var visibleCount by remember(section?.title, section?.headingLine) {
        mutableStateOf(SECTION_ENTRY_PREVIEW)
    }
    val visibleEntries = entries.take(visibleCount)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .squircleSurface(colors.surfaceContainer, 16.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = rememberSymbolPainter(
                    if (isCore) MiuixIcons.Symbol.Bookmark else MiuixIcons.Symbol.Notes,
                ),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = if (isCore) colors.primary else colors.onSurfaceVariantSummary,
            )
            Spacer(Modifier.width(8.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(
                    text = displayTitle,
                    style = MiuixTheme.textStyles.body1,
                    fontWeight = FontWeight.Medium,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                subtitle?.let {
                    Text(
                        text = it,
                        style = MiuixTheme.textStyles.footnote2,
                        color = colors.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (entries.isNotEmpty()) {
                Text(
                    text = entries.size.toString(),
                    style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                    color = colors.onSurfaceVariantSummary,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
            MemoryDockSmallIconButton(
                icon = MiuixIcons.Symbol.Add,
                description = stringResource(R.string.dock_memory_add_to_section, displayTitle),
                enabled = !state.isSaving,
                onClick = { controller.startAdd(sectionTitleForAdd, isCore) },
            )
        }
        HorizontalDivider(
            thickness = 0.5.dp,
            color = colors.dividerLine.copy(alpha = 0.45f),
        )
        if (entries.isEmpty()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = emptyTitle ?: stringResource(R.string.dock_memory_section_empty),
                    style = MiuixTheme.textStyles.body2,
                    color = colors.onSurfaceVariantSummary,
                )
                emptySummary?.let {
                    Text(
                        text = it,
                        style = MiuixTheme.textStyles.footnote2,
                        color = colors.onSurfaceVariantSummary,
                    )
                }
            }
        } else {
            visibleEntries.forEachIndexed { index, entry ->
                if (index > 0) {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 14.dp),
                        thickness = 0.5.dp,
                        color = colors.dividerLine.copy(alpha = 0.4f),
                    )
                }
                MemoryDockEntryRow(entry, state, controller, dateTime)
            }
            if (visibleEntries.size < entries.size) {
                val remaining = entries.size - visibleEntries.size
                TextButton(
                    text = stringResource(
                        R.string.dock_memory_section_show_more,
                        minOf(remaining, SECTION_ENTRY_STEP),
                    ),
                    onClick = {
                        visibleCount = minOf(visibleCount + SECTION_ENTRY_STEP, entries.size)
                    },
                    minHeight = 36.dp,
                    insideMargin = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier.padding(start = 6.dp, bottom = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun MemoryDockSmallIconButton(
    icon: VariableSymbol,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Box(
        modifier = Modifier
            .size(32.dp)
            .squircleBackground(colors.surfaceContainerHigh, 10.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = rememberSymbolPainter(icon),
            contentDescription = null,
            modifier = Modifier.size(17.dp),
            tint = if (enabled) colors.onSurface else colors.disabledOnSurface,
        )
    }
}

@Composable
private fun MemoryDockEntryRow(
    entry: MemoryDockEntry,
    state: MemoryDockUiState,
    controller: MemoryDockController,
    dateTime: DateFormat,
) {
    val colors = MiuixTheme.colorScheme
    val expanded = entry.contentKey in state.expandedKeys
    val source = state.sources[entry.contentKey]
    val deleting = state.deletingKey == entry.contentKey
    val expandLabel = stringResource(
        if (expanded) R.string.dock_memory_collapse_item else R.string.dock_memory_expand_item,
        entry.displayTitle,
    )
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClickLabel = expandLabel) {
                    controller.toggleExpanded(entry.contentKey)
                }
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = entry.displayTitle,
                    style = MiuixTheme.textStyles.body1,
                    fontWeight = FontWeight.Medium,
                    color = colors.onSurface,
                    maxLines = if (expanded) 8 else 3,
                    overflow = TextOverflow.Ellipsis,
                )
                if (entry.displayBody.isNotBlank()) {
                    Text(
                        text = entry.displayBody,
                        style = MiuixTheme.textStyles.footnote1,
                        color = colors.onSurfaceVariantSummary,
                        maxLines = if (expanded) 12 else 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (entry.isCore) {
                        MemoryDockBadge(
                            text = stringResource(R.string.dock_memory_pinned_badge),
                            icon = MiuixIcons.Symbol.Bookmark,
                            tint = colors.primary,
                        )
                    }
                    source?.let {
                        MemoryDockBadge(
                            text = stringResource(
                                if (it.kind == MemoryDockSourceKind.Manual) {
                                    R.string.dock_memory_manual_badge
                                } else {
                                    R.string.dock_memory_auto_badge
                                },
                            ),
                            icon = if (it.kind == MemoryDockSourceKind.Manual) {
                                MiuixIcons.Symbol.Notes
                            } else {
                                MiuixIcons.Symbol.MemoryFunction
                            },
                            tint = if (it.kind == MemoryDockSourceKind.Manual) {
                                colors.onSurfaceVariantSummary
                            } else {
                                colors.primary
                            },
                        )
                    }
                }
                source?.let { entrySource ->
                    sourceShortLine(entrySource, dateTime)?.let { line ->
                        Text(
                            text = line,
                            style = MiuixTheme.textStyles.footnote2,
                            color = colors.onSurfaceVariantSummary.copy(alpha = 0.86f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.ChevronForward),
                contentDescription = null,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(15.dp)
                    .rotate(if (expanded) 90f else 0f),
                tint = colors.onSurfaceVariantActions,
            )
        }
        if (expanded) {
            HorizontalDivider(
                thickness = 0.5.dp,
                color = colors.dividerLine.copy(alpha = 0.4f),
            )
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SelectionContainer {
                    Text(
                        text = entry.displayText,
                        style = MiuixTheme.textStyles.body2,
                        color = colors.onSurface,
                    )
                }
                MemoryDockSourceBlock(entry, source, dateTime)
                MemoryDockEntryActions(entry, state, controller, deleting)
            }
        }
    }
}

@Composable
private fun MemoryDockBadge(
    text: String,
    icon: VariableSymbol,
    tint: Color,
) {
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .squircleBackground(colors.surfaceContainerHigh, 6.dp)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(
            painter = rememberSymbolPainter(icon),
            contentDescription = null,
            modifier = Modifier.size(10.dp),
            tint = tint,
        )
        Text(
            text = text,
            style = MiuixTheme.textStyles.footnote2,
            color = tint,
            maxLines = 1,
        )
    }
}

@Composable
private fun MemoryDockSourceBlock(
    entry: MemoryDockEntry,
    source: MemoryDockSource?,
    dateTime: DateFormat,
) {
    val colors = MiuixTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (source != null) {
            Text(
                text = stringResource(R.string.dock_memory_source_title),
                style = MiuixTheme.textStyles.footnote1,
                fontWeight = FontWeight.Medium,
                color = colors.onSurface,
            )
            sourceDescription(source, dateTime)?.let { description ->
                Text(
                    text = description,
                    style = MiuixTheme.textStyles.footnote2,
                    color = colors.onSurfaceVariantSummary,
                )
            }
            if (source.kind == MemoryDockSourceKind.Agent &&
                source.operation in setOf(
                    MemoryDockOperation.Append,
                    MemoryDockOperation.Replace,
                    MemoryDockOperation.Clear,
                )
            ) {
                Text(
                    text = stringResource(
                        R.string.dock_memory_source_mode,
                        source.operation.sourceModeLabel(),
                    ),
                    style = MiuixTheme.textStyles.footnote2,
                    color = colors.onSurfaceVariantSummary,
                )
            }
        }
        Text(
            text = stringResource(R.string.dock_memory_why_title),
            style = MiuixTheme.textStyles.footnote1,
            fontWeight = FontWeight.Medium,
            color = colors.onSurface,
        )
        val why = if (source == null) {
            if (entry.isCore) {
                stringResource(R.string.dock_memory_why_pinned)
            } else {
                stringResource(R.string.dock_memory_why_unknown)
            }
        } else if (source.kind == MemoryDockSourceKind.Manual) {
            stringResource(R.string.dock_memory_why_manual)
        } else {
            stringResource(R.string.dock_memory_why_agent)
        }
        Text(
            text = why,
            style = MiuixTheme.textStyles.footnote2,
            color = colors.onSurfaceVariantSummary,
        )
        if (entry.isCore && source != null) {
            Text(
                text = stringResource(R.string.dock_memory_why_pinned),
                style = MiuixTheme.textStyles.footnote2,
                color = colors.primary,
            )
        }
    }
}

@Composable
private fun MemoryDockEntryActions(
    entry: MemoryDockEntry,
    state: MemoryDockUiState,
    controller: MemoryDockController,
    deleting: Boolean,
) {
    val colors = MiuixTheme.colorScheme
    if (deleting) {
        MemoryDockDeleteConfirm(entry, controller, Modifier.fillMaxWidth())
    } else {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            TextButton(
                text = stringResource(
                    if (entry.isCore) R.string.dock_memory_unpin else R.string.dock_memory_pin,
                ),
                onClick = { controller.togglePin(entry) },
                enabled = !state.isSaving,
                minHeight = 32.dp,
                insideMargin = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
            )
            TextButton(
                text = stringResource(R.string.dock_memory_edit),
                onClick = { controller.startEdit(entry) },
                enabled = !state.isSaving,
                minHeight = 32.dp,
                insideMargin = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
            )
            TextButton(
                text = stringResource(R.string.dock_memory_delete),
                onClick = { controller.requestDelete(entry.contentKey) },
                enabled = !state.isSaving,
                minHeight = 32.dp,
                insideMargin = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                colors = ButtonDefaults.textButtonColors(textColor = colors.error),
            )
        }
    }
}

@Composable
private fun MemoryDockDeleteConfirm(
    entry: MemoryDockEntry,
    controller: MemoryDockController,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val error = StatusError
    val fallbackTitle = stringResource(R.string.dock_memory_untitled_item)
    val itemTitle = entry.displayTitle.ifBlank { fallbackTitle }.take(80)
    Column(
        modifier = modifier
            .squircleSurface(error.copy(alpha = 0.08f), 12.dp)
            .squircleBorder(0.5.dp, error.copy(alpha = 0.3f), 12.dp)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = stringResource(R.string.dock_memory_delete_confirm_title),
            style = MiuixTheme.textStyles.body2,
            fontWeight = FontWeight.Medium,
            color = colors.onSurface,
        )
        Text(
            text = stringResource(R.string.dock_memory_delete_confirm_body, itemTitle),
            style = MiuixTheme.textStyles.footnote2,
            color = colors.onSurfaceVariantSummary,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(
                text = stringResource(R.string.dock_memory_delete_confirm_keep),
                onClick = controller::cancelDelete,
                minHeight = 32.dp,
                insideMargin = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
            )
            TextButton(
                text = stringResource(R.string.dock_memory_delete_confirm_action),
                onClick = controller::confirmDelete,
                minHeight = 32.dp,
                insideMargin = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                colors = ButtonDefaults.textButtonColors(textColor = error),
            )
        }
    }
}

@Composable
private fun MemoryDockEditorCard(
    editor: MemoryDockEditorState,
    state: MemoryDockUiState,
    controller: MemoryDockController,
) {
    val colors = MiuixTheme.colorScheme
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    var confirmDiscard by remember { mutableStateOf(false) }
    val textState = rememberDraftTextFieldState(editor.text, controller::updateEditorText)
    val charLimit = maxOf(MAX_EDITOR_CHARS, editor.initialText.length)
    val inputTransformation = remember(charLimit) { editorLengthLimit(charLimit) }
    val isTopLevelHeading = editor.text.trimStart().startsWith("# ") &&
        (editor.isAdd || editor.originalKind != MemoryDockEntryKind.Bullet)
    val destination = when {
        isTopLevelHeading -> stringResource(R.string.dock_memory_editor_section_new)
        editor.isAdd && editor.pinToCore -> stringResource(R.string.dock_memory_section_core)
        editor.isAdd && editor.targetSectionTitle != null -> sectionDisplayTitle(editor.targetSectionTitle)
        editor.isAdd -> stringResource(R.string.dock_memory_section_manual)
        else -> sectionDisplayTitle(editor.originalSectionTitle)
    }
    val showPinSwitch = editor.isAdd &&
        !isTopLevelHeading &&
        editor.targetSectionTitle != MemoryDockDocument.CORE_TITLE
    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
        keyboard?.show()
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .squircleSurface(colors.surfaceContainer, 16.dp)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(
                    if (editor.isAdd) R.string.dock_memory_editor_add_title else R.string.dock_memory_editor_edit_title,
                ),
                style = MiuixTheme.textStyles.body1,
                fontWeight = FontWeight.Medium,
                color = colors.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stringResource(
                    R.string.dock_memory_editor_chars,
                    editor.text.length,
                    charLimit,
                ),
                style = MiuixTheme.textStyles.footnote2,
                color = colors.onSurfaceVariantSummary,
            )
        }
        TextField(
            state = textState,
            lineLimits = TextFieldLineLimits.MultiLine(
                minHeightInLines = 3,
                maxHeightInLines = 4,
            ),
            inputTransformation = inputTransformation,
            label = stringResource(R.string.dock_memory_editor_text_label),
            enabled = !state.isSaving,
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester),
        )
        if (showPinSwitch) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.dock_memory_editor_pin),
                    style = MiuixTheme.textStyles.body2,
                    color = colors.onSurface,
                    modifier = Modifier.weight(1f),
                )
                val pinDescription = stringResource(R.string.dock_memory_editor_pin)
                Switch(
                    checked = editor.pinToCore,
                    onCheckedChange = controller::setEditorPin,
                    enabled = !state.isSaving,
                    modifier = Modifier.semantics { contentDescription = pinDescription },
                )
            }
        }
        Text(
            text = stringResource(R.string.dock_memory_editor_section, destination),
            style = MiuixTheme.textStyles.footnote1,
            color = colors.onSurfaceVariantSummary,
        )
        if (editor.isStale) {
            Text(
                text = stringResource(R.string.dock_memory_editor_stale),
                style = MiuixTheme.textStyles.footnote1,
                color = StatusWarning,
            )
        }
        editor.errorRes?.let { errorRes ->
            Text(
                text = stringResource(errorRes),
                style = MiuixTheme.textStyles.footnote1,
                color = colors.error,
            )
        }
        if (confirmDiscard) {
            Text(
                text = stringResource(R.string.dock_memory_editor_discard_title),
                style = MiuixTheme.textStyles.body2,
                fontWeight = FontWeight.Medium,
                color = colors.onSurface,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    text = stringResource(R.string.dock_memory_editor_discard_keep),
                    onClick = { confirmDiscard = false },
                    enabled = !state.isSaving,
                    minHeight = 32.dp,
                    insideMargin = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                )
                TextButton(
                    text = stringResource(R.string.dock_memory_editor_discard_action),
                    onClick = {
                        confirmDiscard = false
                        controller.cancelEditor()
                    },
                    enabled = !state.isSaving,
                    minHeight = 32.dp,
                    insideMargin = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    colors = ButtonDefaults.textButtonColors(textColor = colors.error),
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(
                    text = stringResource(R.string.dock_memory_editor_cancel),
                    onClick = {
                        if (editor.text.trim() == editor.initialText.trim()) {
                            controller.cancelEditor()
                        } else {
                            confirmDiscard = true
                        }
                    },
                    enabled = !state.isSaving,
                    minHeight = 32.dp,
                    insideMargin = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                )
                TextButton(
                    text = stringResource(
                        if (state.isSaving) R.string.dock_memory_editor_saving else R.string.dock_memory_editor_save,
                    ),
                    onClick = {
                        focusManager.clearFocus()
                        keyboard?.hide()
                        controller.saveEditor()
                    },
                    enabled = !state.isSaving && editor.text.isNotBlank(),
                    minHeight = 32.dp,
                    insideMargin = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
        Text(
            text = stringResource(
                when {
                    isTopLevelHeading -> R.string.dock_memory_editor_top_heading
                    editor.pinToCore -> R.string.dock_memory_editor_hint_core
                    else -> R.string.dock_memory_editor_hint_manual
                },
            ),
            style = MiuixTheme.textStyles.footnote2,
            color = colors.onSurfaceVariantSummary,
        )
    }
}

@Composable
private fun MemoryDockEmptyState(
    document: MemoryDockDocument,
    controller: MemoryDockController,
) {
    val coreExists = document.coreSection != null
    ListEmptyState(
        title = stringResource(R.string.dock_memory_empty_title),
        summary = stringResource(R.string.dock_memory_empty_summary),
        icon = MiuixIcons.Symbol.MemoryFunction,
        action = {
            TextButton(
                text = stringResource(R.string.dock_memory_empty_action),
                onClick = {
                    controller.startAdd(
                        sectionTitle = if (coreExists) MemoryDockDocument.CORE_TITLE else null,
                        pinToCore = coreExists,
                    )
                },
                colors = ButtonDefaults.textButtonColorsPrimary(),
            )
        },
    )
}

@Composable
private fun MemoryDockSearchEmptyState(controller: MemoryDockController) {
    ListEmptyState(
        title = stringResource(R.string.dock_memory_search_empty_title),
        summary = stringResource(R.string.dock_memory_search_empty_summary),
        icon = MiuixIcons.Symbol.Search,
        action = {
            TextButton(
                text = stringResource(R.string.dock_memory_search_clear),
                onClick = { controller.updateQuery("") },
            )
        },
    )
}

@Composable
private fun MemoryDockLoadError(
    @androidx.annotation.StringRes summaryRes: Int,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ListEmptyState(
        title = stringResource(R.string.dock_memory_error_title),
        summary = stringResource(summaryRes),
        icon = MiuixIcons.Symbol.MemoryFunction,
        action = {
            TextButton(
                text = stringResource(R.string.dock_memory_retry),
                onClick = onRetry,
            )
        },
        modifier = modifier,
    )
}

@Composable
private fun MemoryDockLoading(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        InfiniteProgressIndicator(size = 24.dp)
        Text(
            text = stringResource(R.string.dock_memory_loading),
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}

@Composable
private fun MemoryDockFooter() {
    val colors = MiuixTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = stringResource(R.string.dock_memory_footer_core),
            style = MiuixTheme.textStyles.footnote2,
            color = colors.onSurfaceVariantSummary,
        )
        Text(
            text = stringResource(R.string.dock_memory_footer_privacy),
            style = MiuixTheme.textStyles.footnote2,
            color = colors.onSurfaceVariantSummary,
        )
        Text(
            text = stringResource(R.string.dock_memory_footer_source),
            style = MiuixTheme.textStyles.footnote2,
            color = colors.onSurfaceVariantSummary,
        )
    }
}

@Composable
private fun sectionDisplayTitle(title: String?): String = when (title) {
    null, "" -> stringResource(R.string.dock_memory_untitled_section)
    MemoryDockDocument.CORE_TITLE -> stringResource(R.string.dock_memory_section_core)
    MemoryDockDocument.MANUAL_SECTION_TITLE -> stringResource(R.string.dock_memory_section_manual)
    MemoryDockDocument.OTHER_SECTION_TITLE -> stringResource(R.string.dock_memory_section_other)
    else -> title.orEmpty()
}

@Composable
private fun sourceShortLine(source: MemoryDockSource, dateTime: DateFormat): String? {
    val time = source.recordedAtMillis?.let { formatTime(it, dateTime) }
    return when (source.kind) {
        MemoryDockSourceKind.Manual -> when {
            time == null -> null
            source.operation == MemoryDockOperation.Edit -> stringResource(
                R.string.dock_memory_source_short_manual_edit,
                time,
            )
            else -> stringResource(R.string.dock_memory_source_short_manual_add, time)
        }
        MemoryDockSourceKind.Agent -> when {
            source.turn != null -> stringResource(R.string.dock_memory_source_short_agent_turn, source.turn)
            time != null -> stringResource(R.string.dock_memory_source_short_agent_time, time)
            else -> null
        }
    }
}

@Composable
private fun sourceDescription(source: MemoryDockSource, dateTime: DateFormat): String? {
    val time = source.recordedAtMillis?.let { formatTime(it, dateTime) }
    return when (source.kind) {
        MemoryDockSourceKind.Manual -> when {
            time == null -> null
            source.operation == MemoryDockOperation.Edit -> stringResource(
                R.string.dock_memory_source_manual_edit,
                time,
            )
            else -> stringResource(R.string.dock_memory_source_manual_add, time)
        }
        MemoryDockSourceKind.Agent -> when {
            source.isCurrentConversation && source.turn != null -> stringResource(
                R.string.dock_memory_source_agent_turn,
                source.turn,
            )
            source.isCurrentConversation && time != null -> stringResource(
                R.string.dock_memory_source_agent_this_time,
                time,
            )
            source.isCurrentConversation -> stringResource(R.string.dock_memory_source_agent_this)
            !source.conversationTitle.isNullOrBlank() && time != null -> stringResource(
                R.string.dock_memory_source_agent_other_title,
                source.conversationTitle.orEmpty(),
                time,
            )
            time != null -> stringResource(R.string.dock_memory_source_agent_other_no_title, time)
            else -> stringResource(R.string.dock_memory_source_agent_other_no_time)
        }
    }
}

@Composable
private fun MemoryDockOperation.sourceModeLabel(): String = stringResource(
    when (this) {
        MemoryDockOperation.Append -> R.string.dock_memory_source_mode_append
        MemoryDockOperation.Replace -> R.string.dock_memory_source_mode_replace
        MemoryDockOperation.Clear -> R.string.dock_memory_source_mode_clear
        else -> R.string.dock_memory_source_mode_unknown
    },
)

@Composable
private fun MemoryDockOperation.sessionWriteLabel(): String = stringResource(
    when (this) {
        MemoryDockOperation.Append -> R.string.dock_memory_session_write_append
        MemoryDockOperation.Replace -> R.string.dock_memory_session_write_replace
        MemoryDockOperation.Clear -> R.string.dock_memory_session_write_clear
        else -> R.string.dock_memory_session_write_unknown
    },
)

@Composable
private fun rememberDateTimeFormatter(): DateFormat {
    val locale = LocalContext.current.resources.configuration.locales[0]
    return remember(locale) {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale)
    }
}

private fun formatTime(millis: Long, formatter: DateFormat): String = formatter.format(Date(millis))

private fun shortRevision(revision: String): String = revision.take(8).ifBlank { "—" }

private fun formatBytes(bytes: Int): String = when {
    bytes < 1_024 -> "$bytes B"
    bytes < 1_024 * 1_024 -> "%.1f KiB".format(bytes / 1_024.0)
    bytes % (1_024 * 1_024) == 0 -> "${bytes / (1_024 * 1_024)} MiB"
    else -> "%.2f MiB".format(bytes / (1_024.0 * 1_024.0))
}

private const val MAX_EDITOR_CHARS = 32_000
private const val CORE_PREVIEW_CHARS = 320
private const val COMPACTION_PREVIEW_CHARS = 200
private const val MAX_SESSION_WRITES = 5
private const val SECTION_ENTRY_PREVIEW = 20
private const val SECTION_ENTRY_STEP = 50

/** 只限制长度，不裁剪空白，避免输入空格时被逐字删除。 */
private fun editorLengthLimit(limit: Int): InputTransformation = InputTransformation {
    if (length > limit) delete(limit, length)
}
