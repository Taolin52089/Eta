package io.github.qilaiwing.eta.agent.runtime

import android.content.res.Resources
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.overlay.AgentOverlayStatus
import io.github.qilaiwing.eta.agent.overlay.localizedText
import io.github.qilaiwing.eta.agent.virtualdisplay.VirtualDisplaySnapshot

/** 执行通知渠道 ID；虚拟屏流体云可用性探测也复用该渠道。 */
internal const val EXECUTION_NOTIFICATION_CHANNEL = "eta_execution"

/** 等待用户填写的候选表单通知信息；由 UI 状态同步到执行通知服务。 */
internal data class PendingUserFormNotice(
    val conversationId: String,
    val requestId: String,
    val title: String,
    val questionCount: Int,
)

/**
 * 进入通知/流体云的虚拟屏离散状态。
 * 故意不包含 frame/frameSequence，避免逐帧刷新触发通知限流。
 */
internal data class VirtualDisplayNotice(
    val active: Boolean = false,
    val appName: String = "",
    val packageName: String = "",
    val userControlling: Boolean = false,
    val materializingToMain: Boolean = false,
) {
    fun signature(): String =
        "$active|${appName.trim()}|${packageName.trim()}|$userControlling|$materializingToMain"

    companion object {
        fun from(snapshot: VirtualDisplaySnapshot): VirtualDisplayNotice? {
            if (!snapshot.active) return null
            return VirtualDisplayNotice(
                active = true,
                appName = snapshot.appName,
                packageName = snapshot.packageName,
                userControlling = snapshot.userControlling,
                materializingToMain = snapshot.materializingToMain,
            )
        }
    }
}

/**
 * 执行通知的展示内容：
 * - Agent 运行（Live Update）：标题展示模型名（定时任务展示任务名），正文展示当前进展，胶囊只放状态词；
 *   不含用户提问原文，锁屏与亮屏展示一致。
 * - 等待填写候选表单（Live Update / 流体云）：run 结束后保留同一实时通知，提示表单标题与问题数；
 *   锁屏正文只显示通用提示，点按回到对应会话并展开表单。
 * - 后台终端命令（普通通知）：正文可能含命令内容，`public*` 字段用于锁屏脱敏。
 *
 * 正文必须始终非空：ColorOS 流体云按字段重排，但 HyperOS、MagicOS 等直接使用 AOSP 模板，
 * 仅有标题的提升态卡片在这些系统上容易排版错位。
 */
internal data class ExecutionNotificationContent(
    val kind: Kind,
    val title: String,
    val text: String,
    val publicTitle: String,
    val publicText: String,
    /** 状态栏胶囊短文本；Agent run 与等待表单通知申请提升。 */
    val chipText: String?,
) {
    enum class Kind {
        AGENT_RUN,
        /** run 已结束，等待用户填写候选表单；复用实时通知/流体云持续提示。 */
        AWAITING_USER_FORM,
        /** 流体云模式下的活动虚拟屏状态与临时舞台入口；锁屏与解锁均展示应用名和状态。 */
        VIRTUAL_DISPLAY,
        /** 仅剩后台命令在跑：展示命令摘要并直达终端，强停后幸存的 root 命令也能被识别与停止。 */
        BACKGROUND_COMMANDS,
        TASKS,
    }

    companion object {
        fun of(
            resources: Resources,
            status: AgentOverlayStatus?,
            taskCount: Int,
            taskTitle: String,
            backgroundCommands: List<String> = emptyList(),
            pendingUserForm: PendingUserFormNotice? = null,
            virtualDisplay: VirtualDisplayNotice? = null,
        ): ExecutionNotificationContent {
            val defaultTitle = resources.getString(R.string.execution_title)
            if (status == null) {
                if (pendingUserForm != null && pendingUserForm.questionCount > 0) {
                    val title = resources.getString(R.string.execution_form_waiting_title)
                    val formTitle = pendingUserForm.title.trim()
                        .ifBlank { resources.getString(R.string.user_form_title_default) }
                    val countText = resources.getQuantityString(
                        R.plurals.trace_arg_ask_user_question_questions,
                        pendingUserForm.questionCount,
                        pendingUserForm.questionCount,
                    )
                    val text = resources.getString(
                        R.string.user_form_header_summary,
                        executionTaskSummary(formTitle),
                        countText,
                    )
                    return ExecutionNotificationContent(
                        kind = Kind.AWAITING_USER_FORM,
                        title = title,
                        text = text,
                        publicTitle = title,
                        publicText = resources.getString(R.string.execution_form_waiting_public_text),
                        chipText = resources.getString(R.string.execution_chip_waiting_form),
                    )
                }
                if (virtualDisplay?.active == true) {
                    return virtualDisplayContent(resources, virtualDisplay)
                }
                // 后台命令共用一个租约；还有终端会话等其他任务时，停止按钮会一并结束它们，不能只展示后台命令。
                if (backgroundCommands.isNotEmpty() && taskCount == 1) {
                    val title = resources.getQuantityString(
                        R.plurals.execution_bg_cmd_running, backgroundCommands.size, backgroundCommands.size,
                    )
                    val hint = resources.getString(R.string.execution_bg_cmd_open_hint)
                    val text = executionTaskSummary(backgroundCommands.joinToString(" · ", transform = ::executionTaskSummary))
                    return ExecutionNotificationContent(
                        Kind.BACKGROUND_COMMANDS, title, text.ifBlank { hint }, title, hint, chipText = null,
                    )
                }
                val summary = resources.getQuantityString(R.plurals.execution_summary, taskCount, taskCount)
                return ExecutionNotificationContent(Kind.TASKS, defaultTitle, summary, defaultTitle, summary, chipText = null)
            }
            if (virtualDisplay?.active == true) {
                return virtualDisplayContent(resources, virtualDisplay)
            }
            val chip = status.chipText(resources)
            val title = if (taskCount > 1) {
                resources.getQuantityString(R.plurals.execution_title_tasks, taskCount, taskCount)
            } else {
                taskTitle.ifBlank { defaultTitle }
            }
            val text = status.localizedText(resources)
            return ExecutionNotificationContent(
                kind = Kind.AGENT_RUN,
                title = title,
                text = text,
                publicTitle = title,
                publicText = text,
                chipText = chip,
            )
        }

        private fun virtualDisplayContent(
            resources: Resources,
            notice: VirtualDisplayNotice,
        ): ExecutionNotificationContent {
            val title = resources.getString(R.string.execution_virtual_display_title)
            val appLabel = executionTaskSummary(notice.appName)
                .ifBlank { executionTaskSummary(notice.packageName) }
                .ifBlank { resources.getString(R.string.execution_virtual_display_generic_app) }
            val (statusText, chipText) = when {
                notice.materializingToMain -> resources.getString(R.string.execution_virtual_display_status_handoff) to
                    resources.getString(R.string.execution_virtual_display_chip_handoff)
                notice.userControlling -> resources.getString(R.string.execution_virtual_display_status_takeover) to
                    resources.getString(R.string.execution_virtual_display_chip_takeover)
                else -> resources.getString(R.string.execution_virtual_display_status_running) to
                    resources.getString(R.string.execution_virtual_display_chip)
            }
            val text = resources.getString(R.string.execution_virtual_display_text, appLabel, statusText)
            return ExecutionNotificationContent(
                kind = Kind.VIRTUAL_DISPLAY,
                title = title,
                text = text,
                // 虚拟屏状态不做锁屏脱敏：锁屏 publicVersion 与主通知一致展示应用名与状态。
                publicTitle = title,
                publicText = text,
                chipText = chipText,
            )
        }

        /** 状态栏胶囊约 7 个字符可完整显示；工具名等具体动作只留在正文。 */
        private fun AgentOverlayStatus.chipText(resources: Resources): String = when (this) {
            is AgentOverlayStatus.RunningTool, is AgentOverlayStatus.HostedToolRunning ->
                resources.getString(R.string.execution_chip_running)
            AgentOverlayStatus.Paused -> resources.getString(R.string.overlay_paused)
            AgentOverlayStatus.Stopping -> resources.getString(R.string.overlay_stopping)
            AgentOverlayStatus.GeneratingAnswer -> resources.getString(R.string.execution_chip_answering)
            else -> resources.getString(R.string.overlay_reasoning)
        }
    }
}

/** 优先展示用户可见的模型显示名；未配置时取模型 ID 末段（去掉 provider/ 前缀）。 */
internal fun executionModelLabel(modelDisplayName: String, model: String): String {
    val preferred = executionTaskSummary(modelDisplayName)
    if (preferred.isNotEmpty()) return preferred
    return executionTaskSummary(model.trim().substringAfterLast('/'))
}

/** 取首个非空行并折叠空白，按码点截断；通知标题单行展示，过长原文没有意义且会放大刷新签名。 */
internal fun executionTaskSummary(text: String): String {
    val line = text.lineSequence().map(String::trim).firstOrNull(String::isNotEmpty) ?: return ""
    val collapsed = line.replace(WHITESPACE, " ")
    if (collapsed.codePointCount(0, collapsed.length) <= MAX_TASK_SUMMARY_CODE_POINTS) return collapsed
    return collapsed.substring(0, collapsed.offsetByCodePoints(0, MAX_TASK_SUMMARY_CODE_POINTS)).trimEnd() + "…"
}

private const val MAX_TASK_SUMMARY_CODE_POINTS = 48
private val WHITESPACE = Regex("\\s+")
