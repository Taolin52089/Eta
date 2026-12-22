package io.github.qilaiwing.eta.ui.components.chat.dock.tasks

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import io.github.qilaiwing.eta.agent.terminal.TerminalEnvironment
import io.github.qilaiwing.eta.data.model.ScheduledTask
import io.github.qilaiwing.eta.data.model.ScheduledTaskRun

/**
 * 任务中心视图筛选。
 *
 * 每个筛选都是同一批真实来源的一种“视角”，不引入额外数据：
 * 运行中、定时任务、后台命令、执行历史、需要处理（失败/自动熔断）。
 */
internal enum class TasksDockFilter {
    All,
    Running,
    Scheduled,
    Background,
    History,
    Failed,
}

/** 列表分区；顺序即“全部”视图中的展示顺序。 */
internal enum class TasksDockSection {
    Running,
    Scheduled,
    Background,
    History,
    Failed,
}

/**
 * Runtime 公布的单次运行阶段，只来自 [io.github.qilaiwing.eta.agent.runtime.ipc.AgentRuntimeWire.RunPhase]。
 *
 * 任务中心不推断百分比，只用阶段说明“现在在做什么”。
 */
internal enum class TasksDockRunPhase {
    Preparing,
    Running,
    WaitingForGui,
    Paused,
    Committing,
}

/** 后台命令记录（`terminal_job`）的终态；与 [io.github.qilaiwing.eta.agent.terminal.DetachedTask.commandStatus] 对齐。 */
internal enum class TasksDockJobStatus {
    Running,
    Completed,
    Failed,
    TimedOut,
    Stopped,
    Interrupted,
}

/**
 * 一条后台命令记录。
 *
 * 数据来自 `DetachedTaskSupervisor` 的 `terminal-daemons.json`（与终端页、Agent 工具共用同一份记录），
 * 只保留任务中心展示和操作需要的字段。
 */
@Immutable
internal data class TasksDockBackgroundJob(
    val id: String,
    val command: String,
    val description: String,
    val identity: String,
    val environment: TerminalEnvironment,
    val cwd: String,
    val running: Boolean,
    val startedAt: Long,
    val completedAt: Long?,
    val exitCode: Int?,
    val endReason: String?,
    val timeoutMs: Long,
    val status: TasksDockJobStatus,
) {
    val failed: Boolean
        get() = status == TasksDockJobStatus.Failed ||
            status == TasksDockJobStatus.TimedOut ||
            status == TasksDockJobStatus.Interrupted

    val finishedAt: Long get() = completedAt ?: startedAt

    /** 只对声明了硬超时的命令展示时间预算，未声明时进度未知。 */
    val timeoutBudgetMs: Long get() = timeoutMs.coerceAtLeast(0L)
}

/**
 * 一条正在运行的 Agent run（非定时任务来源）。
 *
 * 会话标题从 `conversations` 表按需读取；外部入口（语音、第三方助手）在归档导入前没有本地会话行，
 * 此时回落到 [titleRes]。
 */
@Immutable
internal data class TasksDockChatRun(
    val runId: String,
    val conversationId: String,
    val title: String,
    @StringRes val titleRes: Int,
    val phase: TasksDockRunPhase,
    val operation: String,
    val source: String,
)

/**
 * Runtime 活动运行的纯数据投影，用于在无 Android 环境验证“定时运行不会被当成聊天运行”的去重规则。
 */
@Immutable
internal data class TasksDockRuntimeRun(
    val runId: String,
    val conversationId: String,
    val phase: TasksDockRunPhase,
    val operation: String,
    val source: String,
)

internal data class TasksDockRuntimeSplit(
    val phases: Map<String, TasksDockRunPhase> = emptyMap(),
    val chatRuns: List<TasksDockRuntimeRun> = emptyList(),
)

/** 任务中心的一行；同一份数据在不同筛选下只会出现一次。 */
internal sealed interface TasksDockRow {
    val key: String

    val sortTime: Long

    val failed: Boolean

    /**
     * 定时任务行。[running] 为真时 [run] 可能仍为空（已登记执行、尚未写入 run 记录），
     * 此时展示“准备中”而不是伪造进度。
     */
    data class TaskRow(
        val task: ScheduledTask,
        val run: ScheduledTaskRun?,
        val phase: TasksDockRunPhase?,
        val running: Boolean,
    ) : TasksDockRow {
        override val key: String get() = "task-${task.id}"
        override val sortTime: Long get() = run?.startedAt ?: task.lastRunAt ?: task.createdAt
        override val failed: Boolean
            get() = !running &&
                (task.autoDisabledReason != null || task.lastStatus?.countsAsFailure == true)
    }

    data class ChatRow(val run: TasksDockChatRun) : TasksDockRow {
        override val key: String get() = "chat-${run.runId}"
        override val sortTime: Long get() = Long.MAX_VALUE
        override val failed: Boolean get() = false
    }

    data class JobRow(val job: TasksDockBackgroundJob) : TasksDockRow {
        override val key: String get() = "job-${job.id}"
        override val sortTime: Long get() = job.startedAt
        override val failed: Boolean get() = job.failed
    }

    data class HistoryRunRow(
        val task: ScheduledTask,
        val run: ScheduledTaskRun,
    ) : TasksDockRow {
        override val key: String get() = "history-run-${run.id}"
        override val sortTime: Long get() = run.finishedAt ?: run.startedAt
        override val failed: Boolean get() = run.status.countsAsFailure
    }
}

@Immutable
internal data class TasksDockSectionRows(
    val section: TasksDockSection,
    val rows: List<TasksDockRow>,
)

@Immutable
internal data class TasksDockCounts(
    val running: Int = 0,
    val scheduled: Int = 0,
    val background: Int = 0,
    val history: Int = 0,
    val failed: Int = 0,
    val all: Int = 0,
)

/**
 * 一个筛选下的完整投影。
 *
 * [historyTruncated] 表示执行历史超过展示上限，列表底部会说明只显示最近一段。
 */
@Immutable
internal data class TasksDockView(
    val sections: List<TasksDockSectionRows> = emptyList(),
    val counts: TasksDockCounts = TasksDockCounts(),
    val historyTruncated: Boolean = false,
    val failedTruncated: Boolean = false,
) {
    val isEmpty: Boolean get() = sections.all { it.rows.isEmpty() }
}

/**
 * 底栏任务图标使用的轻量状态。
 *
 * [progress] 语义与 `ChatDockBar(taskProgress = ...)` 一致：
 * - `null`：空闲，不画进度环；
 * - 负数：有任务在跑，画运行中的动态圈；
 * - `0..1`：保留给未来的真实进度来源。
 *
 * 目前任务中心没有可确定的完成度，**不会**用“已用时间 / 超时上限”充当百分比；
 * 运行中统一返回负值，时间上限只作为文案展示。
 */
@Immutable
internal data class TasksDockBadge(
    val runningCount: Int = 0,
    val scheduledRunning: Int = 0,
    val chatRunning: Int = 0,
    val backgroundRunning: Int = 0,
    val failureCount: Int = 0,
    val nextRunAt: Long? = null,
    val progress: Float? = null,
    val updatedAt: Long = 0L,
)

@Immutable
internal data class TasksDockUiState(
    val isLoading: Boolean = true,
    val loadErrorRes: Int? = null,
    val tasks: List<ScheduledTask> = emptyList(),
    val runs: List<ScheduledTaskRun> = emptyList(),
    val activeTaskIds: Set<String> = emptySet(),
    val chatRuns: List<TasksDockChatRun> = emptyList(),
    val runtimePhases: Map<String, TasksDockRunPhase> = emptyMap(),
    val backgroundJobs: List<TasksDockBackgroundJob> = emptyList(),
    val rerunningJobIds: Set<String> = emptySet(),
    val isRefreshingBackground: Boolean = false,
    val notice: TasksDockNotice? = null,
)

internal enum class TasksDockNoticeTone {
    Info,
    Success,
    Warning,
    Error,
}

/** 一次性操作结果提示；[id] 用于让同一文案的连续操作仍能重新计时。 */
internal data class TasksDockNotice(
    @StringRes val messageRes: Int,
    val args: List<Any> = emptyList(),
    val tone: TasksDockNoticeTone = TasksDockNoticeTone.Info,
    val id: Long = System.nanoTime(),
)
