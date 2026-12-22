package io.github.qilaiwing.eta.ui.components.chat.dock.tasks

import io.github.qilaiwing.eta.data.model.ScheduledTask
import io.github.qilaiwing.eta.data.model.ScheduledTaskRun
import io.github.qilaiwing.eta.data.model.ScheduledTaskRunStatus

/**
 * 任务中心的纯数据投影。
 *
 * 只做合并、去重、筛选、排序和底栏状态计算，不依赖 Android，便于 JVM 单测覆盖
 * “定时运行同时出现在 runtime 与本地记录”“后台命令从运行中变成历史”等边界。
 */
internal object TasksDockProjection {
    const val MAX_HISTORY_ROWS = 60

    fun view(
        tasks: List<ScheduledTask>,
        runs: List<ScheduledTaskRun>,
        activeTaskIds: Set<String>,
        chatRuns: List<TasksDockChatRun>,
        runtimePhases: Map<String, TasksDockRunPhase>,
        jobs: List<TasksDockBackgroundJob>,
        filter: TasksDockFilter,
        query: String,
        historyLimit: Int = MAX_HISTORY_ROWS,
    ): TasksDockView {
        val taskById = tasks.associateBy { it.id }
        val runningRunByTask = runs
            .filter { it.status == ScheduledTaskRunStatus.RUNNING }
            .groupBy { it.taskId }
            .mapValues { (_, list) -> list.maxBy { it.startedAt } }
        // 执行器登记优先；本地 RUNNING 记录用于覆盖刚写入 run、尚未出现在登记集合的瞬间。
        val runningTaskIds = buildSet {
            activeTaskIds.forEach { id -> if (id in taskById) add(id) }
            runningRunByTask.keys.forEach { id -> if (id in taskById) add(id) }
        }

        fun taskRow(task: ScheduledTask, running: Boolean): TasksDockRow.TaskRow {
            val run = runningRunByTask[task.id]
            return TasksDockRow.TaskRow(
                task = task,
                run = run,
                phase = run?.let { runtimePhases[it.id] },
                running = running,
            )
        }

        val runningTaskRows = runningTaskIds
            .mapNotNull(taskById::get)
            .map { taskRow(it, running = true) }
            .sortedByDescending { it.run?.startedAt ?: 0L }
        val chatRows = chatRuns.map { TasksDockRow.ChatRow(it) }
        val runningRows = runningTaskRows + chatRows

        val scheduledRows = tasks
            .filterNot { it.id in runningTaskIds }
            .map { taskRow(it, running = false) }

        val runningJobs = jobs.filter { it.running }
        val finishedJobs = jobs.filterNot { it.running }
        val runningJobRows = runningJobs
            .sortedByDescending { it.startedAt }
            .map { TasksDockRow.JobRow(it) }
        val allJobRows = jobs
            .sortedWith(compareByDescending<TasksDockBackgroundJob> { it.running }.thenByDescending { it.startedAt })
            .map { TasksDockRow.JobRow(it) }

        // 历史只收终态：定时任务 run 与已结束的后台命令；运行中的记录留在各自分区。
        val historyCandidates = buildList<TasksDockRow> {
            runs.forEach { run ->
                if (run.status == ScheduledTaskRunStatus.RUNNING) return@forEach
                val task = taskById[run.taskId] ?: return@forEach
                add(TasksDockRow.HistoryRunRow(task, run))
            }
            finishedJobs.forEach { job -> add(TasksDockRow.JobRow(job)) }
        }
        val cappedHistory = historyCandidates
            .sortedByDescending { it.sortTime }
            .take(historyLimit.coerceAtLeast(0))
        val historyTruncated = historyCandidates.size > cappedHistory.size

        val failedRows = buildList<TasksDockRow> {
            tasks.forEach { task ->
                val row = taskRow(task, running = task.id in runningTaskIds)
                if (row.failed) add(row)
            }
            historyCandidates.forEach { row -> if (row.failed) add(row) }
        }.distinctBy { it.key }.sortedByDescending { it.sortTime }
        val cappedFailed = failedRows.take(historyLimit.coerceAtLeast(0))
        val failedTruncated = failedRows.size > cappedFailed.size

        val counts = TasksDockCounts(
            running = runningTaskRows.size + chatRows.size + runningJobRows.size,
            scheduled = tasks.size,
            background = jobs.size,
            history = historyCandidates.size,
            failed = failedRows.size,
            all = runningTaskRows.size + chatRows.size + scheduledRows.size +
                runningJobRows.size + cappedHistory.size,
        )

        val matchedRunning = runningRows.filter { it.matches(query) }
        val matchedScheduled = scheduledRows.filter { it.matches(query) }
        val matchedRunningJobs = runningJobRows.filter { it.matches(query) }
        val matchedAllJobs = allJobRows.filter { it.matches(query) }
        val matchedHistory = cappedHistory.filter { it.matches(query) }
        val matchedFailed = cappedFailed.filter { it.matches(query) }

        val sections = when (filter) {
            TasksDockFilter.All -> listOf(
                TasksDockSection.Running to matchedRunning,
                TasksDockSection.Scheduled to matchedScheduled,
                TasksDockSection.Background to matchedRunningJobs,
                TasksDockSection.History to matchedHistory,
            )

            // 运行中视角额外纳入后台命令，后台分区本身只列运行中的命令，避免与历史重复。
            TasksDockFilter.Running -> listOf(
                TasksDockSection.Running to (matchedRunning + matchedRunningJobs),
            )

            // 定时视角展示全部任务（含正在运行的任务），因为这是任务清单而不是实时列表。
            TasksDockFilter.Scheduled -> listOf(
                TasksDockSection.Scheduled to tasks
                    .map { taskRow(it, running = it.id in runningTaskIds) }
                    .filter { it.matches(query) },
            )

            TasksDockFilter.Background -> listOf(
                TasksDockSection.Background to matchedAllJobs,
            )

            TasksDockFilter.History -> listOf(
                TasksDockSection.History to matchedHistory,
            )

            TasksDockFilter.Failed -> listOf(
                TasksDockSection.Failed to matchedFailed,
            )
        }.mapNotNull { (section, rows) ->
            if (rows.isEmpty()) null else TasksDockSectionRows(section, rows)
        }

        return TasksDockView(
            sections = sections,
            counts = counts,
            historyTruncated = historyTruncated,
            failedTruncated = failedTruncated,
        )
    }

    /**
     * 把 Runtime 的活动运行拆成“定时任务阶段”和“其他运行”。
     *
     * 定时任务同时有本地 `scheduled_task_runs` 记录和 Runtime 运行快照；这里按 runId 与
     * handoff 来源双重去重，避免同一个执行在任务中心出现两次。
     */
    fun splitRuntimeRuns(
        runtimeRuns: List<TasksDockRuntimeRun>,
        scheduledRunIds: Set<String>,
        scheduledSource: String,
    ): TasksDockRuntimeSplit {
        val phases = LinkedHashMap<String, TasksDockRunPhase>()
        val chat = ArrayList<TasksDockRuntimeRun>(runtimeRuns.size)
        runtimeRuns.forEach { run ->
            if (run.source == scheduledSource || run.runId in scheduledRunIds) {
                phases[run.runId] = run.phase
            } else {
                chat += run
            }
        }
        return TasksDockRuntimeSplit(phases = phases, chatRuns = chat)
    }

    /** 底栏图标状态：计数、需要处理数量、下次运行；运行中只给动态圈，不伪造完成度。 */
    fun badge(
        tasks: List<ScheduledTask>,
        activeTaskIds: Set<String>,
        chatRuns: List<TasksDockChatRun>,
        jobs: List<TasksDockBackgroundJob>,
        nowMs: Long,
    ): TasksDockBadge {
        val taskById = tasks.associateBy { it.id }
        val runningTaskIds = activeTaskIds.filterTo(LinkedHashSet()) { it in taskById }
        val backgroundRunning = jobs.count { it.running }
        val runningCount = runningTaskIds.size + chatRuns.size + backgroundRunning
        val nextRunAt = tasks
            .asSequence()
            .filter { it.enabled }
            .mapNotNull { it.nextRunAt }
            .minOrNull()
        val failureCount = tasks.count { task ->
            task.id !in runningTaskIds &&
                (task.autoDisabledReason != null || task.lastStatus?.countsAsFailure == true)
        } + jobs.count { it.failed }

        return TasksDockBadge(
            runningCount = runningCount,
            scheduledRunning = runningTaskIds.size,
            chatRunning = chatRuns.size,
            backgroundRunning = backgroundRunning,
            failureCount = failureCount,
            nextRunAt = nextRunAt,
            // 没有真实完成度来源：运行中统一用动态圈，超时上限只做文案，绝不换算成百分比。
            progress = if (runningCount > 0) -1f else null,
            updatedAt = nowMs,
        )
    }

    /**
     * 合并“全局最近执行”和“仍在运行的任务执行”。
     *
     * 最近记录有上限，长时间运行的任务可能早已跌出窗口；运行中的记录必须额外补回来，
     * 再按 runId 去重并按开始时间倒序。
     */
    fun mergeRuns(
        recent: List<ScheduledTaskRun>,
        running: List<ScheduledTaskRun>,
    ): List<ScheduledTaskRun> =
        (recent + running)
            .distinctBy { it.id }
            .sortedByDescending { it.startedAt }

    /**
     * 判断一条后台命令是否与已结束任务的“重新执行”目标重复。
     *
     * 同一条命令、目录、身份和环境已经有运行中的记录时，不再启动第二条；
     * 调用方还需单独判断目标 jobId 自身是否仍在运行（记录可能尚未刷新到界面状态）。
     */
    fun isDuplicateRunningJob(
        job: TasksDockBackgroundJob,
        running: List<TasksDockBackgroundJob>,
    ): Boolean = running.any { other ->
        other.running &&
            other.id != job.id &&
            other.command == job.command &&
            other.cwd == job.cwd &&
            other.identity == job.identity &&
            other.environment == job.environment
    }

    fun matchesQuery(text: String, query: String): Boolean {
        val tokens = query.trim().lowercase().split(WHITESPACE).filter(String::isNotEmpty)
        if (tokens.isEmpty()) return true
        val haystack = text.lowercase()
        return tokens.all(haystack::contains)
    }
}

internal fun TasksDockRow.matches(query: String): Boolean {
    if (query.isBlank()) return true
    val text = when (this) {
        is TasksDockRow.TaskRow -> listOf(task.name, task.prompt, run?.summary.orEmpty()).joinToString(" ")
        is TasksDockRow.ChatRow -> listOf(run.title, run.conversationId).joinToString(" ")
        is TasksDockRow.JobRow -> listOf(job.description, job.command, job.cwd, job.identity).joinToString(" ")
        is TasksDockRow.HistoryRunRow -> listOf(task.name, task.prompt, run.summary).joinToString(" ")
    }
    return TasksDockProjection.matchesQuery(text, query)
}

private val WHITESPACE = Regex("\\s+")
