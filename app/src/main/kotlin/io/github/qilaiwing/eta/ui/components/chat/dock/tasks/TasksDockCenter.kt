package io.github.qilaiwing.eta.ui.components.chat.dock.tasks

import android.app.NotificationManager
import android.content.Context
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.runtime.ipc.AgentRuntimeClient
import io.github.qilaiwing.eta.agent.runtime.ipc.AgentRuntimeWire
import io.github.qilaiwing.eta.agent.scheduler.ScheduledTaskRunner
import io.github.qilaiwing.eta.agent.terminal.DetachedTask
import io.github.qilaiwing.eta.agent.terminal.DetachedTaskSupervisor
import io.github.qilaiwing.eta.agent.terminal.toDetachedTask
import io.github.qilaiwing.eta.agent.terminal.TerminalRuntime
import io.github.qilaiwing.eta.agent.terminal.linux.LinuxEnvironmentPaths
import io.github.qilaiwing.eta.agent.terminal.linux.SharedFolderMounts
import io.github.qilaiwing.eta.core.AndroidAgentLogger
import io.github.qilaiwing.eta.core.safeLogType
import io.github.qilaiwing.eta.data.db.EtaDatabase
import io.github.qilaiwing.eta.data.model.ScheduledTaskRunStatus
import io.github.qilaiwing.eta.data.repository.ScheduledTaskRepository
import io.github.qilaiwing.eta.ui.components.ansiPlainText
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * 任务中心的进程级数据源与操作入口。
 *
 * 数据全部来自工程现有来源：
 * - 定时任务与执行历史：`ScheduledTaskRepository`（Room `scheduled_tasks` / `scheduled_task_runs`）；
 * - 运行中定时执行：`ScheduledTaskRunner.activeTaskIds`（同一进程内的真实执行登记）；
 * - 其他 Agent run：`AgentRuntimeClient.queryActiveRuns()`（Runtime IPC）；
 * - 后台命令：`DetachedTaskSupervisor.records()` 的 `terminal-daemons.json`（与终端页共用，只读）；
 * - 会话标题：`ConversationDao.conversationMetadataRow`。
 *
 * 去重规则：
 * - 定时任务的 Runtime 快照按 runId 合并进本地 run，不作为“聊天运行”重复展示；
 * - 运行中的后台命令只出现在“后台”分区，结束后才进入“执行历史”；
 * - 需要处理的数量按任务最新状态与后台命令记录统计，不重复计同一次失败。
 *
 * 生命周期：
 * - 面板关闭时不加载执行历史、不探活后台进程，只保留 Room 任务流、执行登记和轻量记录文件检查；
 * - 执行历史只在面板可见时按“全局最近记录 + 仍在运行记录”加载一次/定时刷新；
 * - Runtime IPC 仅在面板可见、宿主提示或确有运行迹象时查询，空闲不绑定 Runtime。
 */
internal object TasksDockCenter {
    private const val PANEL_TICK_MS = 3_000L
    private const val IDLE_TICK_MS = 8_000L
    private const val RECENT_RUNS_LIMIT = 200
    private const val MAX_BACKGROUND_RECORDS = 24
    private const val MAX_RECORDS_FILE_BYTES = 512L * 1024L
    private const val MAX_JOB_MESSAGE_CHARS = 160

    /**
     * 与 `AgentExecutionService.NOTIFICATION_ID` 保持一致。
     *
     * 该常量目前是 private；这里仅把它当作“Runtime 可能正在跑”的廉价提示，
     * 失效时只会退化为不主动轮询，不影响定时任务和后台命令的实时状态。
     */
    private const val EXECUTION_NOTIFICATION_ID = 1107

    private val _state = MutableStateFlow(TasksDockUiState())
    val state: StateFlow<TasksDockUiState> = _state.asStateFlow()

    private val _badge = MutableStateFlow(TasksDockBadge())
    val badge: StateFlow<TasksDockBadge> = _badge.asStateFlow()

    private val startLock = Any()
    private val runsMutex = Mutex()
    private val backgroundRefreshing = AtomicBoolean(false)
    private val chatRefreshing = AtomicBoolean(false)
    private val rerunningJobs = ConcurrentHashMap.newKeySet<String>()
    private val rerunningCommands = ConcurrentHashMap.newKeySet<String>()

    @Volatile private var started = false
    @Volatile private var appContext: Context? = null
    @Volatile private var scope: CoroutineScope? = null
    @Volatile private var supervisor: DetachedTaskSupervisor? = null
    @Volatile private var panelVisible = false
    @Volatile private var chatRunsHint = false

    private var tasksJob: Job? = null
    @Volatile private var lastRecordsStamp: Long = Long.MIN_VALUE
    @Volatile private var panelTick = 0L

    /** 幂等启动；宿主应在聊天页首次组合时调用一次，面板内部也会兜底调用。 */
    fun ensureStarted(context: Context) {
        if (started) return
        synchronized(startLock) {
            if (started) return
            val app = context.applicationContext
            val newSupervisor = newSupervisor(app)
            val newScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            appContext = app
            supervisor = newSupervisor
            scope = newScope
            started = true
            tasksJob = newScope.launch { observeTasks(app) }
            newScope.launch { observeActiveTaskIds() }
            newScope.launch { tickLoop() }
            newScope.launch { refreshBackground(probe = false) }
        }
    }

    fun stop() {
        synchronized(startLock) {
            started = false
            tasksJob?.cancel()
            tasksJob = null
            scope?.cancel()
            scope = null
            appContext = null
            supervisor = null
            panelVisible = false
            chatRunsHint = false
            rerunningJobs.clear()
            rerunningCommands.clear()
            lastRecordsStamp = Long.MIN_VALUE
            panelTick = 0L
            _state.value = TasksDockUiState()
            _badge.value = TasksDockBadge()
        }
    }

    /** 读取失败后由面板重试：重建任务流订阅，并做一次后台探活。 */
    fun retry() {
        val context = appContext ?: return
        val currentScope = scope ?: return
        synchronized(startLock) {
            tasksJob?.cancel()
            _state.update { it.copy(isLoading = true, loadErrorRes = null) }
            tasksJob = currentScope.launch { observeTasks(context) }
        }
        refresh(probeBackground = true)
    }

    /** 面板可见时提高刷新频率，并在打开时做一次进程探活；关闭时释放已加载的历史。 */
    fun setPanelVisible(visible: Boolean) {
        if (panelVisible == visible) return
        panelVisible = visible
        panelTick = 0L
        if (visible) {
            refresh(probeBackground = true)
        } else {
            // 面板关闭后不再需要执行历史；保留任务流/执行登记/后台记录即可维持底栏状态。
            _state.update { if (it.runs.isEmpty()) it else it.copy(runs = emptyList()) }
        }
    }

    /**
     * 宿主可选提示：自己的聊天状态里已有活动 run 时置真，让底栏状态无需等待 Runtime 轮询。
     * 传 false 只是恢复默认探测，不会隐藏仍在运行的 run。
     */
    fun setChatRunsHint(active: Boolean) {
        if (chatRunsHint == active) return
        chatRunsHint = active
        if (active) {
            scope?.launch {
                refreshChatRuns()
                publishBadge()
            }
        }
    }

    fun refresh(probeBackground: Boolean = true) {
        val currentScope = scope ?: return
        currentScope.launch {
            refreshBackground(probe = probeBackground)
            refreshChatRuns()
            reloadRuns()
            publishBadge()
        }
    }

    fun dismissNotice(id: Long) {
        _state.update { state -> if (state.notice?.id == id) state.copy(notice = null) else state }
    }

    suspend fun setTaskEnabled(taskId: String, enabled: Boolean) {
        val context = appContext ?: return
        val updated = withContext(Dispatchers.IO) {
            runCatching { ScheduledTaskRepository.setEnabled(taskId, enabled, context = context) }.getOrNull()
        }
        notify(
            if (updated != null) {
                if (enabled) R.string.dock_tasks_notice_enabled else R.string.dock_tasks_notice_disabled
            } else {
                R.string.dock_tasks_notice_toggle_failed
            },
            tone = when {
                updated == null -> TasksDockNoticeTone.Error
                enabled -> TasksDockNoticeTone.Success
                else -> TasksDockNoticeTone.Info
            },
        )
        reloadRuns()
        publishBadge()
    }

    suspend fun runScheduledTask(taskId: String) {
        val context = appContext ?: return
        when (withContext(Dispatchers.IO) { ScheduledTaskRunner.triggerManualRun(context, taskId) }) {
            ScheduledTaskRunner.ManualTriggerResult.Started -> notify(
                R.string.dock_tasks_notice_started,
                tone = TasksDockNoticeTone.Success,
            )

            ScheduledTaskRunner.ManualTriggerResult.AlreadyRunning -> notify(
                R.string.dock_tasks_notice_already_running,
                tone = TasksDockNoticeTone.Warning,
            )

            ScheduledTaskRunner.ManualTriggerResult.NotFound -> notify(
                R.string.dock_tasks_notice_task_missing,
                tone = TasksDockNoticeTone.Error,
            )
        }
        reloadRuns()
        publishBadge()
    }

    suspend fun stopScheduledTask(taskId: String) {
        val context = appContext ?: return
        val stopping = ScheduledTaskRunner.cancelRunningTask(context, taskId)
        notify(
            if (stopping) R.string.dock_tasks_notice_stopping else R.string.dock_tasks_notice_stop_sent,
            tone = if (stopping) TasksDockNoticeTone.Warning else TasksDockNoticeTone.Info,
        )
        scheduleRunsReload(delayMs = 600L)
    }

    suspend fun stopChatRun(runId: String) {
        val context = appContext ?: return
        withContext(Dispatchers.IO) {
            runCatching { AgentRuntimeClient(context, AndroidAgentLogger).cancelRun(runId) }
                .onFailure { failure ->
                    AndroidAgentLogger.warn("Tasks dock cancel run failed: type=${failure.safeLogType()}")
                }
        }
        notify(R.string.dock_tasks_notice_stop_sent, tone = TasksDockNoticeTone.Info)
        scope?.launch {
            delay(600L)
            refreshChatRuns()
            publishBadge()
        }
    }

    suspend fun stopBackgroundJob(jobId: String) {
        val stopped = withContext(Dispatchers.IO) {
            runCatching { supervisor?.stop(jobId) == true }.getOrDefault(false)
        }
        notify(
            if (stopped) R.string.dock_tasks_notice_job_stopped else R.string.dock_tasks_notice_job_stop_failed,
            tone = if (stopped) TasksDockNoticeTone.Success else TasksDockNoticeTone.Error,
        )
        refreshBackground(probe = false)
        publishBadge()
    }

    /**
     * 用同一条命令重新启动后台任务；复用 `TerminalRuntime` 的租约与完成通知链路。
     *
     * 防误触/重复启动：
     * - 只允许对已结束的记录重新执行；
     * - 同一 jobId 的重复点击在 in-flight 期间直接忽略；
     * - 启动前再读一次记录文件，目标记录仍在运行或已有同命令/目录/身份/环境的运行中记录时不启动。
     */
    suspend fun rerunBackgroundJob(jobId: String) {
        val context = appContext ?: return
        val job = _state.value.backgroundJobs.firstOrNull { it.id == jobId } ?: return
        if (job.running) return
        if (!rerunningJobs.add(jobId)) return
        val commandKey = job.commandKey()
        if (!rerunningCommands.add(commandKey)) {
            rerunningJobs.remove(jobId)
            notify(
                R.string.dock_tasks_notice_job_already_running,
                tone = TasksDockNoticeTone.Warning,
            )
            return
        }
        _state.update { it.copy(rerunningJobIds = rerunningJobs.toSet()) }
        try {
            val launcher = supervisor ?: return
            val liveJobs = withContext(Dispatchers.IO) {
                runCatching { launcher.list().map { it.task } }
                    .getOrDefault(emptyList())
                    .filter { it.commandTask }
                    .map { record -> toDockJob(record) }
            }
            if (liveJobs.any { it.id == jobId && it.running } ||
                TasksDockProjection.isDuplicateRunningJob(job, liveJobs)
            ) {
                notify(
                    R.string.dock_tasks_notice_job_already_running,
                    tone = TasksDockNoticeTone.Warning,
                )
                refreshBackground(probe = false)
                return
            }
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    TerminalRuntime.backgroundJobs(context).start(
                        launcher = launcher,
                        command = job.command,
                        cwd = job.cwd,
                        identity = job.identity,
                        environment = job.environment,
                        description = job.description,
                        timeoutMs = job.timeoutMs,
                    )
                }.getOrNull()
            }
            val payload = result?.let { raw -> runCatching { JSONObject(raw) }.getOrNull() }
            if (payload?.optBoolean("ok") == true) {
                notify(R.string.dock_tasks_notice_job_started, tone = TasksDockNoticeTone.Success)
            } else {
                val message = payload?.optString("message").orEmpty()
                    .take(MAX_JOB_MESSAGE_CHARS)
                    .ifBlank { "-" }
                notify(
                    R.string.dock_tasks_notice_job_start_failed,
                    args = listOf(message),
                    tone = TasksDockNoticeTone.Error,
                )
            }
            refreshBackground(probe = false)
            publishBadge()
        } finally {
            rerunningJobs.remove(jobId)
            rerunningCommands.remove(commandKey)
            _state.update { it.copy(rerunningJobIds = rerunningJobs.toSet()) }
        }
    }

    /** 读取后台命令输出尾部；null 表示读取失败，空串表示还没有输出。 */
    suspend fun readBackgroundLogs(jobId: String): String? = withContext(Dispatchers.IO) {
        val result = runCatching { supervisor?.readLogs(jobId) }.getOrNull() ?: return@withContext null
        if (!result.ok) return@withContext null
        ansiPlainText(result.text.trimEnd()).ifBlank { "" }
    }

    private suspend fun observeTasks(context: Context) {
        ScheduledTaskRepository.observeTasks(context)
            .catch { failure ->
                AndroidAgentLogger.warn("Tasks dock task flow failed: type=${failure.safeLogType()}")
                _state.update { it.copy(isLoading = false, loadErrorRes = R.string.dock_tasks_error_load) }
            }
            .collect { tasks ->
                _state.update { it.copy(tasks = tasks, isLoading = false, loadErrorRes = null) }
                reloadRuns()
                publishBadge()
            }
    }

    private suspend fun observeActiveTaskIds() {
        ScheduledTaskRunner.activeTaskIds.collect { ids ->
            if (_state.value.activeTaskIds == ids) return@collect
            _state.update { it.copy(activeTaskIds = ids) }
            reloadRuns()
            publishBadge()
        }
    }

    private suspend fun reloadRuns() {
        // 面板关闭时不加载执行历史：底栏状态只需要任务流、执行登记和后台记录。
        if (!panelVisible) {
            if (_state.value.runs.isNotEmpty()) _state.update { it.copy(runs = emptyList()) }
            return
        }
        val context = appContext ?: return
        runsMutex.withLock {
            val runs = withContext(Dispatchers.IO) {
                val recent = runCatching {
                    ScheduledTaskRepository.recentRuns(RECENT_RUNS_LIMIT, context)
                }.getOrDefault(emptyList())
                val running = runCatching {
                    ScheduledTaskRepository.runningRuns(context)
                }.getOrDefault(emptyList())
                TasksDockProjection.mergeRuns(recent, running)
            }
            _state.update { if (it.runs == runs) it else it.copy(runs = runs) }
        }
    }

    private fun scheduleRunsReload(delayMs: Long) {
        scope?.launch {
            delay(delayMs)
            reloadRuns()
            publishBadge()
        }
    }

    private suspend fun tickLoop() {
        while (currentCoroutineContext().isActive) {
            delay(if (panelVisible) PANEL_TICK_MS else IDLE_TICK_MS)
            refreshBackground(probe = false)
            if (panelVisible) {
                // 全局近期记录每 6 秒兜底刷新一次；run 开始/结束会由任务流即时触发。
                panelTick += 1L
                if (panelTick % 2L == 1L) reloadRuns()
            }
            if (shouldPollRuntime()) {
                refreshChatRuns()
            } else if (_state.value.chatRuns.isNotEmpty() || _state.value.runtimePhases.isNotEmpty()) {
                _state.update { it.copy(chatRuns = emptyList(), runtimePhases = emptyMap()) }
            }
            publishBadge()
        }
    }

    private fun shouldPollRuntime(): Boolean {
        if (panelVisible || chatRunsHint) return true
        if (_state.value.activeTaskIds.isNotEmpty()) return true
        if (_state.value.chatRuns.isNotEmpty()) return true
        return executionNotificationVisible()
    }

    private fun executionNotificationVisible(): Boolean {
        val context = appContext ?: return false
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        return runCatching {
            manager.activeNotifications.any { it.id == EXECUTION_NOTIFICATION_ID }
        }.getOrDefault(false)
    }

    private suspend fun refreshChatRuns() {
        val context = appContext ?: return
        if (!chatRefreshing.compareAndSet(false, true)) return
        try {
            val query = withContext(Dispatchers.IO) {
                runCatching { AgentRuntimeClient(context, AndroidAgentLogger).queryActiveRuns() }
                    .getOrDefault(AgentRuntimeClient.ActiveRunsQuery.Unavailable)
            }
            val snapshots = when (query) {
                is AgentRuntimeClient.ActiveRunsQuery.Known -> query.runs
                AgentRuntimeClient.ActiveRunsQuery.Unavailable -> emptyList()
            }
            val scheduledRunIds = _state.value.runs
                .filter { it.status == ScheduledTaskRunStatus.RUNNING }
                .mapTo(HashSet()) { it.id }
            val split = TasksDockProjection.splitRuntimeRuns(
                runtimeRuns = snapshots.map { snapshot ->
                    TasksDockRuntimeRun(
                        runId = snapshot.runId,
                        conversationId = snapshot.conversationId,
                        phase = snapshot.phase.toDockPhase(),
                        operation = snapshot.operation,
                        source = snapshot.handoffSource,
                    )
                },
                scheduledRunIds = scheduledRunIds,
                scheduledSource = AgentRuntimeWire.SCHEDULED_TASK_HANDOFF_SOURCE,
            )
            val chatRuns = withContext(Dispatchers.IO) {
                split.chatRuns.map { run ->
                    val title = run.conversationId
                        .takeIf { it.isNotBlank() }
                        ?.let { id ->
                            runCatching {
                                EtaDatabase.get(context).conversationDao().conversationMetadataRow(id)?.title
                            }.getOrNull()
                        }
                        .orEmpty()
                    TasksDockChatRun(
                        runId = run.runId,
                        conversationId = run.conversationId,
                        title = title,
                        titleRes = run.source.titleRes(),
                        phase = run.phase,
                        operation = run.operation,
                        source = run.source,
                    )
                }
            }
            _state.update { state ->
                if (state.chatRuns == chatRuns && state.runtimePhases == split.phases) {
                    state
                } else {
                    state.copy(chatRuns = chatRuns, runtimePhases = split.phases)
                }
            }
        } finally {
            chatRefreshing.set(false)
        }
    }

    private suspend fun refreshBackground(probe: Boolean) {
        val context = appContext ?: return
        val stampBeforeRead = recordsStamp(context)
        if (!probe) {
            val file = DetachedTaskSupervisor.defaultRecordsFile(context)
            val readable = file.isFile && file.length() in 1L..MAX_RECORDS_FILE_BYTES
            if (!readable) {
                if (_state.value.backgroundJobs.isNotEmpty()) {
                    _state.update { it.copy(backgroundJobs = emptyList()) }
                    publishBadge()
                }
                return
            }
            // 文件未变化时不重复解析；记录只会在任务开始/结束/清理时重写。
            if (stampBeforeRead == lastRecordsStamp) return
        }
        if (!backgroundRefreshing.compareAndSet(false, true)) return
        if (probe) _state.update { it.copy(isRefreshingBackground = true) }
        try {
            val records = withContext(Dispatchers.IO) {
                val activeSupervisor = supervisor
                if (activeSupervisor == null) {
                    emptyList()
                } else if (probe) {
                    runCatching { activeSupervisor.list().map { status -> status.task } }
                        .onFailure { failure ->
                            AndroidAgentLogger.warn("Tasks dock daemon probe failed: type=${failure.safeLogType()}")
                        }
                        .getOrDefault(emptyList())
                } else {
                    readRecordedTasks(context)
                }
            }
            // 读取前的时间戳：若读取期间记录被重写，下一轮会再读一次，不会漏掉新状态。
            lastRecordsStamp = stampBeforeRead
            val jobs = records
                .asSequence()
                // 任务中心只收 Agent 的后台命令（terminal_job）；终端守护进程仍由终端页的守护任务列表管理。
                .filter { it.commandTask }
                .sortedByDescending { it.startedAt }
                .take(MAX_BACKGROUND_RECORDS)
                .map { task -> toDockJob(task) }
                .toList()
            _state.update { if (it.backgroundJobs == jobs) it else it.copy(backgroundJobs = jobs) }
            publishBadge()
        } finally {
            if (probe) _state.update { it.copy(isRefreshingBackground = false) }
            backgroundRefreshing.set(false)
        }
    }

    /**
     * 轻量读取记录文件，复用 [DetachedTaskSupervisor.records] 的解码，不启动探活进程。
     *
     * 常规刷新只读文件；面板打开/手动刷新时才走一次 [DetachedTaskSupervisor.list] 校正死亡记录。
     */
    private fun readRecordedTasks(context: Context): List<DetachedTask> {
        val file = DetachedTaskSupervisor.defaultRecordsFile(context)
        if (!file.isFile) return emptyList()
        return runCatching {
            val array = org.json.JSONArray(file.readText())
            (0 until array.length()).map { index -> array.getJSONObject(index).toDetachedTask() }
        }
            .onFailure { failure ->
                AndroidAgentLogger.warn("Tasks dock records read failed: type=${failure.safeLogType()}")
            }
            .getOrDefault(emptyList())
    }

    private fun recordsStamp(context: Context): Long {
        val file = DetachedTaskSupervisor.defaultRecordsFile(context)
        return if (file.isFile) file.lastModified() else Long.MIN_VALUE
    }

    private fun toDockJob(task: DetachedTask): TasksDockBackgroundJob = TasksDockBackgroundJob(
        id = task.id,
        command = task.command,
        description = task.description,
        identity = task.identity,
        environment = task.environment,
        cwd = task.cwd,
        running = task.completedAt == null,
        startedAt = task.startedAt,
        completedAt = task.completedAt,
        exitCode = task.exitCode,
        endReason = task.endReason,
        timeoutMs = task.timeoutMs,
        status = task.toDockStatus(),
    )

    private fun DetachedTask.toDockStatus(): TasksDockJobStatus = when {
        completedAt == null -> TasksDockJobStatus.Running
        endReason == "timed_out" -> TasksDockJobStatus.TimedOut
        endReason == "stopped" -> TasksDockJobStatus.Stopped
        endReason == "interrupted" -> TasksDockJobStatus.Interrupted
        exitCode == 0 -> TasksDockJobStatus.Completed
        else -> TasksDockJobStatus.Failed
    }

    private fun publishBadge() {
        val state = _state.value
        _badge.value = TasksDockProjection.badge(
            tasks = state.tasks,
            activeTaskIds = state.activeTaskIds,
            chatRuns = state.chatRuns,
            jobs = state.backgroundJobs,
            nowMs = System.currentTimeMillis(),
        )
    }

    private fun notify(
        messageRes: Int,
        args: List<Any> = emptyList(),
        tone: TasksDockNoticeTone = TasksDockNoticeTone.Info,
    ) {
        _state.update { it.copy(notice = TasksDockNotice(messageRes, args, tone)) }
    }

    private fun TasksDockBackgroundJob.commandKey(): String =
        listOf(identity, environment.wireName, cwd, command).joinToString("\u0000")

    private fun newSupervisor(context: Context): DetachedTaskSupervisor = DetachedTaskSupervisor(
        logger = AndroidAgentLogger,
        recordsFile = DetachedTaskSupervisor.defaultRecordsFile(context),
        linuxRootfsPathProvider = { environment ->
            environment.linuxDistribution?.let { distribution ->
                LinuxEnvironmentPaths.rootfsDir(context, distribution).absolutePath
            }
        },
        linuxSharedMountsProvider = { SharedFolderMounts.current() },
        rootAvailable = { TerminalRuntime.rootAvailable },
    )

    private fun AgentRuntimeWire.RunPhase.toDockPhase(): TasksDockRunPhase = when (this) {
        AgentRuntimeWire.RunPhase.Preparing -> TasksDockRunPhase.Preparing
        AgentRuntimeWire.RunPhase.Running -> TasksDockRunPhase.Running
        AgentRuntimeWire.RunPhase.WaitingForGui -> TasksDockRunPhase.WaitingForGui
        AgentRuntimeWire.RunPhase.Paused -> TasksDockRunPhase.Paused
        AgentRuntimeWire.RunPhase.Committing -> TasksDockRunPhase.Committing
    }

    private fun String.titleRes(): Int = when (this) {
        AgentRuntimeWire.ETA_VOICE_HANDOFF_SOURCE -> R.string.dock_tasks_voice_title
        AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE -> R.string.dock_tasks_chat_title
        else -> R.string.dock_tasks_external_title
    }
}
