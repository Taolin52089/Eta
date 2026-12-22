package io.github.qilaiwing.eta.ui.components.chat.dock.tasks

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.scheduler.ScheduledTaskScheduleCalculator
import io.github.qilaiwing.eta.data.model.ScheduledTaskRunStatus
import io.github.qilaiwing.eta.ui.components.ChoiceChip
import io.github.qilaiwing.eta.ui.components.EtaMonospace
import io.github.qilaiwing.eta.ui.components.ListEmptyState
import io.github.qilaiwing.eta.ui.components.PreferenceGroupItem
import io.github.qilaiwing.eta.ui.components.StatusError
import io.github.qilaiwing.eta.ui.components.StatusIdle
import io.github.qilaiwing.eta.ui.components.StatusRunning
import io.github.qilaiwing.eta.ui.components.StatusSuccess
import io.github.qilaiwing.eta.ui.components.StatusWarning
import io.github.qilaiwing.eta.ui.components.glassOverlayFieldBackgroundColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.InputField
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Alarm
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Document
import top.yukonga.miuix.kmp.icon.symbol.Error2
import top.yukonga.miuix.kmp.icon.symbol.NoNetwork1
import top.yukonga.miuix.kmp.icon.symbol.Notes
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.icon.symbol.Processor
import top.yukonga.miuix.kmp.icon.symbol.Prohibit
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.icon.symbol.SearchBoxClear
import top.yukonga.miuix.kmp.icon.symbol.Tasks
import top.yukonga.miuix.kmp.icon.symbol.Waiting
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 会话底栏「任务」面板正文。
 *
 * 宿主负责玻璃面板外壳、标题、关闭、上滑全屏/下滑收起手势和键盘避让；这里只输出有界高度内的正文，
 * `modifier` 会被原样接收并需要由宿主给出有界高度（`DockPanelScaffold` 已传入 `weight(1f)`）。
 *
 * 数据来自 [TasksDockCenter] 的现有真实来源：Room 定时任务与执行记录、执行器活动登记、
 * Runtime IPC 活动运行、`terminal-daemons.json` 后台命令。切换会话时搜索词、筛选和滚动位置
 * 按 [conversationKey] 隔离，不会把上一条会话的浏览状态带进来。
 *
 * 运行中的 Agent run 目前没有暂停/恢复的 IPC 接口，因此只提供真实可用的“停止”；
 * 定时任务的“暂停/恢复”作用于后续排期，不影响已经在跑的那一次执行。
 *
 * @param conversationKey 当前会话标识，仅用于面板内浏览状态隔离；任务本身是全局的。
 * @param modifier 由外壳提供的有界高度修饰符。
 * @param navigation 宿主导航回调；未提供的入口不会渲染，避免出现点了没反应的按钮。
 */
@Composable
internal fun TasksDockContent(
    conversationKey: String?,
    modifier: Modifier = Modifier,
    navigation: TasksDockNavigation = TasksDockNavigation(),
) {
    val context = LocalContext.current
    val state by TasksDockCenter.state.collectAsStateWithLifecycle()
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val clearSearchLabel = stringResource(R.string.dock_tasks_search_clear)

    var query by rememberSaveable(conversationKey) { mutableStateOf("") }
    var filterName by rememberSaveable(conversationKey) { mutableStateOf(TasksDockFilter.All.name) }
    val filter = TasksDockFilter.entries.firstOrNull { it.name == filterName } ?: TasksDockFilter.All
    val listState = rememberSaveable(conversationKey, saver = LazyListState.Saver) { LazyListState() }
    var expandedJobId by remember(conversationKey) { mutableStateOf<String?>(null) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    DisposableEffect(context) {
        TasksDockCenter.ensureStarted(context)
        TasksDockCenter.setPanelVisible(true)
        onDispose { TasksDockCenter.setPanelVisible(false) }
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000L)
            nowMs = System.currentTimeMillis()
        }
    }
    LaunchedEffect(query, filter) {
        runCatching { listState.scrollToItem(0) }
    }
    LaunchedEffect(state.notice?.id) {
        val id = state.notice?.id ?: return@LaunchedEffect
        delay(4_000L)
        TasksDockCenter.dismissNotice(id)
    }

    val view = remember(
        state.tasks,
        state.runs,
        state.activeTaskIds,
        state.chatRuns,
        state.runtimePhases,
        state.backgroundJobs,
        filter,
        query,
    ) {
        TasksDockProjection.view(
            tasks = state.tasks,
            runs = state.runs,
            activeTaskIds = state.activeTaskIds,
            chatRuns = state.chatRuns,
            runtimePhases = state.runtimePhases,
            jobs = state.backgroundJobs,
            filter = filter,
            query = query,
        )
    }
    val nextRunAt = remember(state.tasks) {
        state.tasks.asSequence()
            .filter { it.enabled }
            .mapNotNull { it.nextRunAt }
            .minOrNull()
    }

    Column(modifier = modifier.fillMaxWidth()) {
        TasksDockHeader(
            counts = view.counts,
            nextRunAt = nextRunAt,
            nowMs = nowMs,
            refreshing = state.isRefreshingBackground,
            onRefresh = { TasksDockCenter.refresh(probeBackground = true) },
        )
        InputField(
            query = query,
            onQueryChange = { query = it },
            onSearch = {
                keyboard?.hide()
                focusManager.clearFocus()
            },
            expanded = false,
            onExpandedChange = {},
            label = stringResource(R.string.dock_tasks_search_hint),
            color = glassOverlayFieldBackgroundColor(),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            trailingIcon = {
                if (query.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .size(28.dp)
                            .semantics {
                                contentDescription = clearSearchLabel
                            }
                            .clickable(role = Role.Button) { query = "" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.SearchBoxClear),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                        )
                    }
                }
            },
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(items = TasksDockFilter.entries, key = { it.name }) { entry ->
                val count = entry.count(view.counts)
                ChoiceChip(
                    text = if (count > 0) {
                        "${stringResource(entry.labelRes())} $count"
                    } else {
                        stringResource(entry.labelRes())
                    },
                    selected = entry == filter,
                    enabled = entry == TasksDockFilter.All || count > 0,
                    onClick = { filterName = entry.name },
                )
            }
        }
        val notice = state.notice
        if (notice != null) {
            TasksDockNoticeRow(notice = notice)
        }
        val loadErrorRes = state.loadErrorRes

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            when {
                loadErrorRes != null -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState()),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        ListEmptyState(
                            title = stringResource(R.string.dock_tasks_error_title),
                            summary = stringResource(loadErrorRes),
                            icon = MiuixIcons.Symbol.NoNetwork1,
                            action = {
                                TextButton(
                                    text = stringResource(R.string.dock_tasks_retry),
                                    onClick = { TasksDockCenter.retry() },
                                    colors = ButtonDefaults.textButtonColorsPrimary(),
                                )
                            },
                        )
                    }
                }

                state.isLoading && state.tasks.isEmpty() && state.backgroundJobs.isEmpty() -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        Column(
                            modifier = Modifier.padding(vertical = 36.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            InfiniteProgressIndicator(size = 24.dp)
                            Text(
                                text = stringResource(R.string.dock_tasks_loading),
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }

                view.isEmpty -> {
                    TasksDockEmptyState(
                        filter = filter,
                        searching = query.isNotBlank(),
                        navigation = navigation,
                    )
                }

                else -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 8.dp),
                    ) {
                        view.sections.forEach { section ->
                            item(key = "header-${section.section.name}") {
                                TasksDockSectionTitle(section.section)
                            }
                            itemsIndexed(
                                items = section.rows,
                                key = { _, row -> row.key },
                            ) { index, row ->
                                PreferenceGroupItem(
                                    isFirst = index == 0,
                                    isLast = index == section.rows.lastIndex,
                                ) {
                                    TasksDockRowContent(
                                        row = row,
                                        nowMs = nowMs,
                                        navigation = navigation,
                                        expandedJobId = expandedJobId,
                                        rerunningJobIds = state.rerunningJobIds,
                                        onToggleJobLogs = { id ->
                                            expandedJobId = if (expandedJobId == id) null else id
                                        },
                                    )
                                }
                            }
                        }
                        if (((filter == TasksDockFilter.All || filter == TasksDockFilter.History) &&
                                view.historyTruncated) ||
                            (filter == TasksDockFilter.Failed && view.failedTruncated)
                        ) {
                            item(key = "history-truncated") {
                                Text(
                                    text = stringResource(
                                        R.string.dock_tasks_history_truncated,
                                        TasksDockProjection.MAX_HISTORY_ROWS,
                                    ),
                                    style = MiuixTheme.textStyles.footnote2.copy(
                                        fontSize = 11.sp,
                                        lineHeight = 15.sp,
                                    ),
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                                )
                            }
                        }
                        if (filter == TasksDockFilter.All || filter == TasksDockFilter.Scheduled) {
                            item(key = "footer") {
                                TasksDockFooter(navigation = navigation)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 宿主导航入口；为 null 的入口不会渲染按钮。 */
internal data class TasksDockNavigation(
    val openScheduledTask: ((String) -> Unit)? = null,
    val openScheduledRun: ((
        runId: String,
        archiveConversationKey: String,
        taskTitle: String,
        taskPrompt: String,
        isRunning: Boolean,
    ) -> Unit)? = null,
    val openConversation: ((String) -> Unit)? = null,
    val openScheduledTasks: (() -> Unit)? = null,
    val createScheduledTask: (() -> Unit)? = null,
    val openTerminal: (() -> Unit)? = null,
)

@Composable
private fun TasksDockHeader(
    counts: TasksDockCounts,
    nextRunAt: Long?,
    nowMs: Long,
    refreshing: Boolean,
    onRefresh: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val runningText = if (counts.running > 0) {
        stringResource(R.string.dock_tasks_summary_running, counts.running)
    } else {
        stringResource(R.string.dock_tasks_summary_idle)
    }
    val nextText = nextRunAt?.let { next ->
        stringResource(
            R.string.dock_tasks_summary_next,
            ScheduledTaskScheduleCalculator.formatNextRunLabel(next, nowMs),
        )
    }
    val attentionText = if (counts.failed > 0) {
        stringResource(R.string.dock_tasks_summary_attention, counts.failed)
    } else {
        null
    }
    val summary = listOfNotNull(runningText, nextText, attentionText).joinToString(" · ")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 8.dp, top = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .squircleBackground(
                    color = if (counts.running > 0) StatusRunning else StatusIdle,
                    cornerRadius = 4.dp,
                ),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = summary,
            style = MiuixTheme.textStyles.footnote1.copy(fontSize = 12.sp, lineHeight = 16.sp),
            color = colors.onSurfaceVariantSummary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (refreshing) {
            Box(
                modifier = Modifier.size(36.dp),
                contentAlignment = Alignment.Center,
            ) {
                InfiniteProgressIndicator(size = 16.dp)
            }
        } else {
            IconButton(
                onClick = onRefresh,
                minWidth = 36.dp,
                minHeight = 36.dp,
            ) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Refresh),
                    contentDescription = stringResource(R.string.dock_tasks_refresh_desc),
                    modifier = Modifier.size(17.dp),
                    tint = colors.onSurfaceVariantSummary,
                )
            }
        }
    }
}

@Composable
private fun TasksDockNoticeRow(notice: TasksDockNotice) {
    val colors = MiuixTheme.colorScheme
    val toneColor = when (notice.tone) {
        TasksDockNoticeTone.Info -> colors.primary
        TasksDockNoticeTone.Success -> StatusSuccess
        TasksDockNoticeTone.Warning -> StatusWarning
        TasksDockNoticeTone.Error -> colors.error
    }
    val icon = when (notice.tone) {
        TasksDockNoticeTone.Error -> MiuixIcons.Symbol.Error2
        TasksDockNoticeTone.Success -> MiuixIcons.Symbol.Tasks
        else -> MiuixIcons.Symbol.Waiting
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .squircleSurface(color = toneColor.copy(alpha = 0.10f), cornerRadius = 10.dp)
            .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = rememberSymbolPainter(icon),
            contentDescription = null,
            modifier = Modifier.size(15.dp),
            tint = toneColor,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = stringResource(notice.messageRes, *notice.args.toTypedArray()),
            style = MiuixTheme.textStyles.footnote1.copy(fontSize = 12.sp, lineHeight = 16.sp),
            color = colors.onSurface,
            modifier = Modifier.weight(1f),
        )
        IconButton(
            onClick = { TasksDockCenter.dismissNotice(notice.id) },
            minWidth = 32.dp,
            minHeight = 32.dp,
        ) {
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.Close1),
                contentDescription = stringResource(R.string.action_close),
                modifier = Modifier.size(15.dp),
                tint = colors.onSurfaceVariantSummary,
            )
        }
    }
}

@Composable
private fun TasksDockSectionTitle(section: TasksDockSection) {
    Text(
        text = stringResource(section.titleRes()),
        style = MiuixTheme.textStyles.footnote1.copy(
            fontSize = 12.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.Medium,
        ),
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        modifier = Modifier
            .semantics { heading() }
            .padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 6.dp),
    )
}

@Composable
private fun TasksDockRowContent(
    row: TasksDockRow,
    nowMs: Long,
    navigation: TasksDockNavigation,
    expandedJobId: String?,
    rerunningJobIds: Set<String>,
    onToggleJobLogs: (String) -> Unit,
) {
    when (row) {
        is TasksDockRow.TaskRow -> TasksDockTaskRow(
            row = row,
            nowMs = nowMs,
            navigation = navigation,
        )

        is TasksDockRow.ChatRow -> TasksDockChatRow(
            row = row,
            navigation = navigation,
        )

        is TasksDockRow.JobRow -> TasksDockJobRow(
            row = row,
            nowMs = nowMs,
            expanded = expandedJobId == row.job.id,
            rerunning = row.job.id in rerunningJobIds,
            onToggleLogs = { onToggleJobLogs(row.job.id) },
        )

        is TasksDockRow.HistoryRunRow -> TasksDockHistoryRunRow(
            row = row,
            nowMs = nowMs,
            navigation = navigation,
        )
    }
}

@Composable
private fun TasksDockTaskRow(
    row: TasksDockRow.TaskRow,
    nowMs: Long,
    navigation: TasksDockNavigation,
) {
    val colors = MiuixTheme.colorScheme
    val scope = rememberCoroutineScope()
    val task = row.task
    val running = row.running
    val archiveKey = row.run?.archiveConversationKey?.takeIf { it.isNotBlank() }
    val runId = row.run?.id
    val openRun = navigation.openScheduledRun
    val openTask = navigation.openScheduledTask
    val openAction: (() -> Unit)? = when {
        archiveKey != null && runId != null && openRun != null -> {
            { openRun(runId, archiveKey, task.name, task.prompt, true) }
        }

        openTask != null -> {
            { openTask(task.id) }
        }

        else -> null
    }
    val scheduleText = ScheduledTaskScheduleCalculator.describeSchedule(task.schedule)
    val nextText = if (task.enabled && task.nextRunAt != null) {
        stringResource(
            R.string.dock_tasks_meta_next,
            ScheduledTaskScheduleCalculator.formatNextRunLabel(task.nextRunAt, nowMs),
        )
    } else {
        stringResource(R.string.dock_tasks_badge_paused_schedule)
    }
    val statusText = if (running) {
        val phaseText = runPhaseLabel(row.phase)
        val elapsed = row.run?.let { (nowMs - it.startedAt).coerceAtLeast(0L) }
        val elapsedLabel = elapsed?.let(TasksDockFormatting::formatDuration)
            ?.takeIf { it.isNotEmpty() }
            ?.let { stringResource(R.string.dock_tasks_meta_elapsed, it) }
        // 时间上限只作为参考文案，不换算成完成百分比。
        val budget = TasksDockFormatting.formatDuration(task.timeoutSeconds * 1_000L)
            .takeIf { it.isNotEmpty() }
            ?.let { stringResource(R.string.dock_tasks_meta_budget, it) }
        listOfNotNull(phaseText, elapsedLabel, budget).joinToString(" · ")
    } else {
        val lastTime = TasksDockFormatting.formatTimestamp(task.lastRunAt, nowMs)
        val lastLabel = if (lastTime.isNotEmpty()) {
            stringResource(R.string.dock_tasks_meta_last, lastTime)
        } else {
            null
        }
        val statusLabel = TasksDockFormatting.statusLabel(task.lastStatus, runningNow = false)
        val summary = task.lastSummary.trim().take(60).takeIf { it.isNotEmpty() }
        listOfNotNull(lastLabel, statusLabel, summary).joinToString(" · ")
    }
    val dotColor = taskDotColor(row)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (openAction != null) {
                    Modifier.clickable(role = Role.Button, onClick = openAction)
                } else {
                    Modifier
                },
            )
            .padding(start = 14.dp, end = 6.dp, top = 11.dp, bottom = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StatusDot(color = dotColor)
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = task.name.ifBlank { stringResource(R.string.dock_tasks_unnamed_task) },
                    style = MiuixTheme.textStyles.body1.copy(
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (running) {
                    Spacer(Modifier.width(6.dp))
                    TasksDockInlineBadge(
                        text = stringResource(R.string.dock_tasks_status_running),
                        color = colors.primary,
                    )
                } else if (!task.enabled) {
                    Spacer(Modifier.width(6.dp))
                    TasksDockInlineBadge(
                        text = stringResource(R.string.dock_tasks_badge_paused_schedule),
                        color = colors.onSurfaceVariantSummary,
                    )
                }
            }
            Text(
                text = "$scheduleText · $nextText",
                style = MiuixTheme.textStyles.footnote1.copy(fontSize = 12.sp, lineHeight = 16.sp),
                color = colors.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 1.dp),
            )
            Text(
                text = if (running) statusText else task.autoDisabledReason ?: statusText,
                style = MiuixTheme.textStyles.footnote2.copy(fontSize = 11.sp, lineHeight = 15.sp),
                color = if (!running && (task.autoDisabledReason != null || row.failed)) {
                    colors.error
                } else {
                    colors.onSurfaceVariantSummary
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 1.dp),
            )
        }
        IconButton(
            onClick = {
                scope.launch {
                    if (running) {
                        TasksDockCenter.stopScheduledTask(task.id)
                    } else {
                        TasksDockCenter.runScheduledTask(task.id)
                    }
                }
            },
            minWidth = 36.dp,
            minHeight = 36.dp,
        ) {
            Icon(
                painter = rememberSymbolPainter(
                    if (running) MiuixIcons.Symbol.Prohibit else MiuixIcons.Symbol.Play,
                ),
                contentDescription = stringResource(
                    if (running) R.string.dock_tasks_action_stop else R.string.dock_tasks_action_run_now,
                ),
                modifier = Modifier.size(18.dp),
                tint = if (running) colors.error else colors.primary,
            )
        }
        val switchLabel = stringResource(
            if (task.enabled) R.string.dock_tasks_disable_named else R.string.dock_tasks_enable_named,
            task.name,
        )
        Switch(
            checked = task.enabled,
            onCheckedChange = { enabled ->
                scope.launch { TasksDockCenter.setTaskEnabled(task.id, enabled) }
            },
            modifier = Modifier.semantics { contentDescription = switchLabel },
        )
    }
}

@Composable
private fun TasksDockChatRow(
    row: TasksDockRow.ChatRow,
    navigation: TasksDockNavigation,
) {
    val colors = MiuixTheme.colorScheme
    val scope = rememberCoroutineScope()
    val run = row.run
    val phaseText = runPhaseLabel(run.phase)
    val open = navigation.openConversation
    val openAction: (() -> Unit)? = if (open != null && run.conversationId.isNotBlank()) {
        { open(run.conversationId) }
    } else {
        null
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (openAction != null) {
                    Modifier.clickable(role = Role.Button, onClick = openAction)
                } else {
                    Modifier
                },
            )
            .padding(start = 14.dp, end = 6.dp, top = 11.dp, bottom = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StatusDot(color = StatusRunning)
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = run.title.ifBlank { stringResource(run.titleRes) },
                style = MiuixTheme.textStyles.body1.copy(
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Medium,
                ),
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(R.string.dock_tasks_meta_phase, phaseText),
                style = MiuixTheme.textStyles.footnote1.copy(fontSize = 12.sp, lineHeight = 16.sp),
                color = colors.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 1.dp),
            )
        }
        if (openAction != null) {
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.ChevronForward),
                contentDescription = null,
                modifier = Modifier.size(15.dp),
                tint = colors.onSurfaceVariantActions,
            )
        }
        IconButton(
            onClick = { scope.launch { TasksDockCenter.stopChatRun(run.runId) } },
            minWidth = 36.dp,
            minHeight = 36.dp,
        ) {
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.Prohibit),
                contentDescription = stringResource(R.string.dock_tasks_action_stop),
                modifier = Modifier.size(18.dp),
                tint = colors.error,
            )
        }
    }
}

@Composable
private fun TasksDockJobRow(
    row: TasksDockRow.JobRow,
    nowMs: Long,
    expanded: Boolean,
    rerunning: Boolean,
    onToggleLogs: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val scope = rememberCoroutineScope()
    val job = row.job
    var logsText by remember(job.id) { mutableStateOf<String?>(null) }
    var logsLoaded by remember(job.id) { mutableStateOf(false) }
    LaunchedEffect(expanded, job.id) {
        if (expanded && !logsLoaded) {
            logsText = TasksDockCenter.readBackgroundLogs(job.id)
            logsLoaded = true
        }
    }
    val environmentLabel = job.environment.wireName.replaceFirstChar { char ->
        if (char.isLowerCase()) char.titlecase() else char.toString()
    }
    val statusText = jobStatusLabel(job.status)
    val elapsedLabel = if (job.running) {
        val elapsed = TasksDockFormatting.formatDuration((nowMs - job.startedAt).coerceAtLeast(0L))
        elapsed.takeIf { it.isNotEmpty() }?.let { stringResource(R.string.dock_tasks_meta_elapsed, it) }
    } else {
        val exitCode = job.exitCode
        if (exitCode != null && job.status != TasksDockJobStatus.TimedOut) {
            stringResource(R.string.dock_tasks_meta_exit_code, exitCode)
        } else {
            null
        }
    }
    val budgetLabel = if (job.running && job.timeoutBudgetMs > 0L) {
        TasksDockFormatting.formatDuration(job.timeoutBudgetMs)
            .takeIf { it.isNotEmpty() }
            ?.let { stringResource(R.string.dock_tasks_meta_budget, it) }
    } else {
        null
    }
    val meta = listOfNotNull(environmentLabel, job.identity, statusText, elapsedLabel, budgetLabel)
        .joinToString(" · ")
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onToggleLogs)
            .padding(start = 14.dp, end = 6.dp, top = 11.dp, bottom = 11.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusDot(color = jobDotColor(job))
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = job.description.ifBlank { job.command },
                    style = MiuixTheme.textStyles.body2.copy(
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        fontFamily = EtaMonospace,
                    ),
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (job.description.isNotBlank() && job.description != job.command) {
                    Text(
                        text = job.command,
                        style = MiuixTheme.textStyles.footnote2.copy(
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            fontFamily = EtaMonospace,
                        ),
                        color = colors.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 1.dp),
                    )
                }
                Text(
                    text = meta,
                    style = MiuixTheme.textStyles.footnote2.copy(fontSize = 11.sp, lineHeight = 15.sp),
                    color = if (job.failed) colors.error else colors.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 1.dp),
                )
            }
            IconButton(
                onClick = onToggleLogs,
                minWidth = 36.dp,
                minHeight = 36.dp,
            ) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Document),
                    contentDescription = stringResource(
                        if (expanded) R.string.dock_tasks_action_hide_logs else R.string.dock_tasks_action_logs,
                    ),
                    modifier = Modifier.size(18.dp),
                    tint = if (expanded) colors.primary else colors.onSurfaceVariantActions,
                )
            }
            if (job.running) {
                IconButton(
                    onClick = { scope.launch { TasksDockCenter.stopBackgroundJob(job.id) } },
                    minWidth = 36.dp,
                    minHeight = 36.dp,
                ) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Prohibit),
                        contentDescription = stringResource(R.string.dock_tasks_action_stop),
                        modifier = Modifier.size(18.dp),
                        tint = colors.error,
                    )
                }
            } else {
                IconButton(
                    onClick = { scope.launch { TasksDockCenter.rerunBackgroundJob(job.id) } },
                    enabled = !rerunning,
                    minWidth = 36.dp,
                    minHeight = 36.dp,
                ) {
                    if (rerunning) {
                        InfiniteProgressIndicator(size = 14.dp)
                    } else {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Refresh),
                            contentDescription = stringResource(R.string.dock_tasks_action_rerun),
                            modifier = Modifier.size(18.dp),
                            tint = colors.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        }
        if (expanded) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp, end = 8.dp)
                    .heightIn(max = 180.dp)
                    .squircleSurface(color = colors.surface, cornerRadius = 10.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(10.dp),
            ) {
                val text = when {
                    !logsLoaded -> stringResource(R.string.dock_tasks_logs_loading)
                    logsText == null -> stringResource(R.string.dock_tasks_logs_failed)
                    logsText.isNullOrBlank() -> stringResource(R.string.dock_tasks_logs_empty)
                    else -> logsText.orEmpty()
                }
                Text(
                    text = text,
                    style = MiuixTheme.textStyles.footnote2.copy(
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        fontFamily = EtaMonospace,
                    ),
                    color = colors.onSurface.copy(alpha = 0.86f),
                )
            }
        }
    }
}

@Composable
private fun TasksDockHistoryRunRow(
    row: TasksDockRow.HistoryRunRow,
    nowMs: Long,
    navigation: TasksDockNavigation,
) {
    val colors = MiuixTheme.colorScheme
    val scope = rememberCoroutineScope()
    val run = row.run
    val task = row.task
    val archiveKey = run.archiveConversationKey?.takeIf { it.isNotBlank() }
    val openRun = navigation.openScheduledRun
    val openTask = navigation.openScheduledTask
    val openAction: (() -> Unit)? = when {
        archiveKey != null && openRun != null -> {
            { openRun(run.id, archiveKey, task.name, task.prompt, false) }
        }

        openTask != null -> {
            { openTask(task.id) }
        }

        else -> null
    }
    val headline = buildString {
        append(TasksDockFormatting.statusLabel(run.status, runningNow = false))
        append(" · ")
        append(TasksDockFormatting.triggerLabel(run.triggerSource))
        val duration = TasksDockFormatting.formatDuration(run.durationMs)
        if (duration.isNotEmpty()) {
            append(" · ")
            append(duration)
        }
        val time = TasksDockFormatting.formatTimestamp(run.startedAt, nowMs)
        if (time.isNotEmpty()) {
            append(" · ")
            append(time)
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (openAction != null) {
                    Modifier.clickable(role = Role.Button, onClick = openAction)
                } else {
                    Modifier
                },
            )
            .padding(start = 14.dp, end = 6.dp, top = 11.dp, bottom = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StatusDot(
            color = when {
                run.status.countsAsFailure -> StatusError
                run.status == ScheduledTaskRunStatus.DELIVERED -> StatusSuccess
                run.status == ScheduledTaskRunStatus.SKIPPED -> StatusWarning
                else -> StatusIdle
            },
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = task.name.ifBlank { stringResource(R.string.dock_tasks_unnamed_task) },
                style = MiuixTheme.textStyles.body1.copy(
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Medium,
                ),
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = headline,
                style = MiuixTheme.textStyles.footnote1.copy(fontSize = 12.sp, lineHeight = 16.sp),
                color = if (run.status.countsAsFailure) colors.error else colors.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 1.dp),
            )
            if (run.summary.isNotBlank()) {
                Text(
                    text = run.summary,
                    style = MiuixTheme.textStyles.footnote2.copy(fontSize = 11.sp, lineHeight = 15.sp),
                    color = colors.onSurfaceVariantSummary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 1.dp),
                )
            }
        }
        if (openAction != null) {
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.ChevronForward),
                contentDescription = null,
                modifier = Modifier.size(15.dp),
                tint = colors.onSurfaceVariantActions,
            )
        }
        IconButton(
            onClick = { scope.launch { TasksDockCenter.runScheduledTask(task.id) } },
            minWidth = 36.dp,
            minHeight = 36.dp,
        ) {
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.Refresh),
                contentDescription = stringResource(R.string.dock_tasks_action_rerun),
                modifier = Modifier.size(18.dp),
                tint = colors.onSurfaceVariantSummary,
            )
        }
    }
}

@Composable
private fun TasksDockEmptyState(
    filter: TasksDockFilter,
    searching: Boolean,
    navigation: TasksDockNavigation,
) {
    val kind = when {
        searching -> EmptyKind.Search
        filter == TasksDockFilter.Running -> EmptyKind.Running
        filter == TasksDockFilter.Scheduled -> EmptyKind.Scheduled
        filter == TasksDockFilter.Background -> EmptyKind.Background
        filter == TasksDockFilter.History -> EmptyKind.History
        filter == TasksDockFilter.Failed -> EmptyKind.Failed
        else -> EmptyKind.All
    }
    val title: String
    val summary: String
    val icon: VariableSymbol
    when (kind) {
        EmptyKind.All -> {
            title = stringResource(R.string.dock_tasks_empty_all_title)
            summary = stringResource(R.string.dock_tasks_empty_all_summary)
            icon = MiuixIcons.Symbol.Tasks
        }

        EmptyKind.Running -> {
            title = stringResource(R.string.dock_tasks_empty_running_title)
            summary = stringResource(R.string.dock_tasks_empty_running_summary)
            icon = MiuixIcons.Symbol.Waiting
        }

        EmptyKind.Scheduled -> {
            title = stringResource(R.string.dock_tasks_empty_scheduled_title)
            summary = stringResource(R.string.dock_tasks_empty_scheduled_summary)
            icon = MiuixIcons.Symbol.Alarm
        }

        EmptyKind.Background -> {
            title = stringResource(R.string.dock_tasks_empty_background_title)
            summary = stringResource(R.string.dock_tasks_empty_background_summary)
            icon = MiuixIcons.Symbol.Processor
        }

        EmptyKind.History -> {
            title = stringResource(R.string.dock_tasks_empty_history_title)
            summary = stringResource(R.string.dock_tasks_empty_history_summary)
            icon = MiuixIcons.Symbol.Notes
        }

        EmptyKind.Failed -> {
            title = stringResource(R.string.dock_tasks_empty_failed_title)
            summary = stringResource(R.string.dock_tasks_empty_failed_summary)
            icon = MiuixIcons.Symbol.Error2
        }

        EmptyKind.Search -> {
            title = stringResource(R.string.dock_tasks_empty_search_title)
            summary = stringResource(R.string.dock_tasks_empty_search_summary)
            icon = MiuixIcons.Symbol.Search
        }
    }
    val create = navigation.createScheduledTask
    val manage = navigation.openScheduledTasks
    val terminal = navigation.openTerminal
    val action: (@Composable () -> Unit)? = when {
        kind == EmptyKind.Search -> null
        kind == EmptyKind.Background && terminal != null -> {
            {
                TextButton(
                    text = stringResource(R.string.dock_tasks_action_open_terminal),
                    onClick = terminal,
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }

        kind == EmptyKind.History || kind == EmptyKind.Failed -> null
        create != null || manage != null -> {
            {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (create != null) {
                        TextButton(
                            text = stringResource(R.string.dock_tasks_action_create),
                            onClick = create,
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                        )
                    }
                    if (manage != null) {
                        TextButton(
                            text = stringResource(R.string.dock_tasks_action_manage),
                            onClick = manage,
                        )
                    }
                }
            }
        }

        else -> null
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        contentAlignment = Alignment.TopCenter,
    ) {
        ListEmptyState(
            title = title,
            summary = summary,
            icon = icon,
            action = action,
        )
    }
}

@Composable
private fun TasksDockFooter(navigation: TasksDockNavigation) {
    val entries = buildList<Triple<VariableSymbol, Int, () -> Unit>> {
        navigation.createScheduledTask?.let { action ->
            add(Triple(MiuixIcons.Symbol.Add, R.string.dock_tasks_action_create, action))
        }
        navigation.openScheduledTasks?.let { action ->
            add(Triple(MiuixIcons.Symbol.Waiting, R.string.dock_tasks_action_manage, action))
        }
        navigation.openTerminal?.let { action ->
            add(Triple(MiuixIcons.Symbol.Processor, R.string.dock_tasks_action_open_terminal, action))
        }
    }
    if (entries.isEmpty()) return
    PreferenceGroupItem(isFirst = true, isLast = true) {
        entries.forEach { (icon, labelRes, action) ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClick = action)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .squircleBackground(
                            color = MiuixTheme.colorScheme.surfaceContainerHigh,
                            cornerRadius = 9.dp,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = rememberSymbolPainter(icon),
                        contentDescription = null,
                        modifier = Modifier.size(17.dp),
                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = stringResource(labelRes),
                    style = MiuixTheme.textStyles.body1.copy(
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    color = MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.ChevronForward),
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                )
            }
        }
    }
}

@Composable
private fun TasksDockInlineBadge(text: String, color: Color) {
    Text(
        text = text,
        style = MiuixTheme.textStyles.footnote2.copy(fontSize = 10.sp, lineHeight = 13.sp),
        color = color,
        maxLines = 1,
        modifier = Modifier
            .squircleSurface(
                color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.07f),
                cornerRadius = 6.dp,
            )
            .padding(horizontal = 5.dp, vertical = 1.dp),
    )
}

@Composable
private fun StatusDot(color: Color) {
    Box(
        modifier = Modifier
            .size(8.dp)
            .squircleBackground(color = color, cornerRadius = 4.dp),
    )
}

@Composable
private fun runPhaseLabel(phase: TasksDockRunPhase?): String = stringResource(
    when (phase) {
        TasksDockRunPhase.Preparing -> R.string.dock_tasks_status_preparing
        TasksDockRunPhase.WaitingForGui -> R.string.dock_tasks_status_waiting_gui
        TasksDockRunPhase.Paused -> R.string.dock_tasks_status_paused_gui
        TasksDockRunPhase.Committing -> R.string.dock_tasks_status_committing
        TasksDockRunPhase.Running, null -> R.string.dock_tasks_status_running
    },
)

@Composable
private fun jobStatusLabel(status: TasksDockJobStatus): String = stringResource(
    when (status) {
        TasksDockJobStatus.Running -> R.string.dock_tasks_meta_job_running
        TasksDockJobStatus.Completed -> R.string.dock_tasks_meta_job_completed
        TasksDockJobStatus.Failed -> R.string.dock_tasks_meta_job_failed
        TasksDockJobStatus.TimedOut -> R.string.dock_tasks_meta_job_timed_out
        TasksDockJobStatus.Stopped -> R.string.dock_tasks_meta_job_stopped
        TasksDockJobStatus.Interrupted -> R.string.dock_tasks_meta_job_interrupted
    },
)

@Composable
private fun jobDotColor(job: TasksDockBackgroundJob): Color = when {
    job.running -> StatusRunning
    job.failed -> StatusError
    job.status == TasksDockJobStatus.Completed -> StatusSuccess
    job.status == TasksDockJobStatus.Stopped -> StatusWarning
    else -> StatusIdle
}

@Composable
private fun taskDotColor(row: TasksDockRow.TaskRow): Color = when {
    row.running -> StatusRunning
    row.task.autoDisabledReason != null ||
        row.task.lastStatus?.countsAsFailure == true -> StatusError
    row.task.lastStatus == ScheduledTaskRunStatus.DELIVERED -> StatusSuccess
    row.task.lastStatus == ScheduledTaskRunStatus.SKIPPED -> StatusWarning
    else -> StatusIdle
}

private fun TasksDockFilter.labelRes(): Int = when (this) {
    TasksDockFilter.All -> R.string.dock_tasks_filter_all
    TasksDockFilter.Running -> R.string.dock_tasks_filter_running
    TasksDockFilter.Scheduled -> R.string.dock_tasks_filter_scheduled
    TasksDockFilter.Background -> R.string.dock_tasks_filter_background
    TasksDockFilter.History -> R.string.dock_tasks_filter_history
    TasksDockFilter.Failed -> R.string.dock_tasks_filter_failed
}

private fun TasksDockFilter.count(counts: TasksDockCounts): Int = when (this) {
    TasksDockFilter.All -> counts.all
    TasksDockFilter.Running -> counts.running
    TasksDockFilter.Scheduled -> counts.scheduled
    TasksDockFilter.Background -> counts.background
    TasksDockFilter.History -> counts.history
    TasksDockFilter.Failed -> counts.failed
}

private fun TasksDockSection.titleRes(): Int = when (this) {
    TasksDockSection.Running -> R.string.dock_tasks_section_running
    TasksDockSection.Scheduled -> R.string.dock_tasks_section_scheduled
    TasksDockSection.Background -> R.string.dock_tasks_section_background
    TasksDockSection.History -> R.string.dock_tasks_section_history
    TasksDockSection.Failed -> R.string.dock_tasks_section_failed
}

private enum class EmptyKind { All, Running, Scheduled, Background, History, Failed, Search }
