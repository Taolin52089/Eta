package io.github.qilaiwing.eta.ui.components.chat.dock.tasks

import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.core.AppStrings
import io.github.qilaiwing.eta.data.model.ScheduledTaskRunStatus
import io.github.qilaiwing.eta.data.model.ScheduledTaskTriggerSource
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 任务面板自己的文案格式化。
 *
 * 与定时任务页共用同一套状态语义，但文案资源归本模块所有（`dock_tasks_*`），
 * 避免底栏组件反向依赖设置页的格式化实现。
 */
internal object TasksDockFormatting {
    private val TIME_ONLY_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("HH:mm", Locale.US)

    fun statusLabel(status: ScheduledTaskRunStatus?, runningNow: Boolean): String {
        if (runningNow || status == ScheduledTaskRunStatus.RUNNING) {
            return AppStrings.get(R.string.dock_tasks_status_running, "运行中")
        }
        return when (status) {
            ScheduledTaskRunStatus.DELIVERED ->
                AppStrings.get(R.string.dock_tasks_status_delivered, "已送达")

            ScheduledTaskRunStatus.NO_CHANGE ->
                AppStrings.get(R.string.dock_tasks_status_no_change, "无变化")

            ScheduledTaskRunStatus.SKIPPED ->
                AppStrings.get(R.string.dock_tasks_status_skipped, "已跳过")

            ScheduledTaskRunStatus.FAILED ->
                AppStrings.get(R.string.dock_tasks_status_failed, "执行失败")

            ScheduledTaskRunStatus.TIMEOUT ->
                AppStrings.get(R.string.dock_tasks_status_timeout, "已超时")

            ScheduledTaskRunStatus.CANCELLED ->
                AppStrings.get(R.string.dock_tasks_status_cancelled, "已停止")

            ScheduledTaskRunStatus.RUNNING ->
                AppStrings.get(R.string.dock_tasks_status_running, "运行中")

            null ->
                AppStrings.get(R.string.dock_tasks_status_never_run, "尚未运行")
        }
    }

    fun triggerLabel(source: ScheduledTaskTriggerSource): String = when (source) {
        ScheduledTaskTriggerSource.SCHEDULE ->
            AppStrings.get(R.string.dock_tasks_trigger_schedule, "定时触发")

        ScheduledTaskTriggerSource.MANUAL ->
            AppStrings.get(R.string.dock_tasks_trigger_manual, "手动触发")

        ScheduledTaskTriggerSource.MISFIRE_CATCHUP ->
            AppStrings.get(R.string.dock_tasks_trigger_catchup, "延迟补跑")
    }

    fun formatTimestamp(epochMs: Long?, nowMs: Long = System.currentTimeMillis()): String {
        if (epochMs == null || epochMs <= 0L) return ""
        val zone = ZoneId.systemDefault()
        val nowDate = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        val target = Instant.ofEpochMilli(epochMs).atZone(zone)
        val hhmm = target.format(TIME_ONLY_FORMATTER)
        return when {
            target.toLocalDate() == nowDate ->
                AppStrings.get(R.string.dock_tasks_timestamp_today, "今天 %1\$s", hhmm)

            target.toLocalDate() == nowDate.minusDays(1) ->
                AppStrings.get(R.string.dock_tasks_timestamp_yesterday, "昨天 %1\$s", hhmm)

            else -> AppStrings.get(
                R.string.dock_tasks_date_time_short,
                "%1\$d月%2\$d日 %3\$s",
                target.monthValue,
                target.dayOfMonth,
                hhmm,
            )
        }
    }

    fun formatDuration(durationMs: Long?): String {
        if (durationMs == null || durationMs < 0L) return ""
        val seconds = durationMs / 1_000L
        return when {
            seconds < 1L -> AppStrings.get(R.string.dock_tasks_duration_under_1s, "<1 秒")
            seconds < 60L -> AppStrings.get(R.string.dock_tasks_duration_seconds, "%1\$d 秒", seconds)
            else -> AppStrings.get(
                R.string.dock_tasks_duration_minutes_seconds,
                "%1\$d 分 %2\$d 秒",
                seconds / 60L,
                seconds % 60L,
            )
        }
    }
}
