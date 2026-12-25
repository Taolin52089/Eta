package io.github.qilaiwing.eta.agent.overlay

import io.github.qilaiwing.eta.agent.runtime.ipc.AgentEvent
import io.github.qilaiwing.eta.agent.runtime.ipc.AgentRuntimeWire
import io.github.qilaiwing.eta.agent.runtime.GuiControlStatus
import io.github.qilaiwing.eta.agent.tool.AgentConsolidatedTools
import io.github.qilaiwing.eta.agent.tool.AgentToolRequirements

/** 浮窗只跟随实际手机操作权；模型正在生成工具参数不表示已经可以操作前台。 */
internal object AgentOverlayVisibilityPolicy {
    fun shouldRevealFor(event: AgentEvent): Boolean = when (event) {
        is AgentEvent.GuiControlChanged -> event.status == GuiControlStatus.Acquired
        is AgentEvent.ToolFinished -> isForegroundOperationTool(event.name)
        is AgentEvent.ToolImagesAttached -> isForegroundOperationTool(event.toolName)
        else -> false
    }

    fun shouldDismissEntrySurfaceFor(event: AgentEvent): Boolean =
        event is AgentEvent.GuiControlChanged && event.status == GuiControlStatus.Acquired

    internal fun isForegroundOperationTool(name: String?): Boolean =
        AgentToolRequirements.requiresGuiControl(name)

    internal fun requiresEntrySurfaceDismissal(name: String?): Boolean =
        AgentToolRequirements.requiresGuiControl(name) || AgentToolRequirements.hasForegroundIntentFallback(name)

    internal fun shouldRecordForegroundExecution(
        event: AgentEvent,
        entrySurfaceReady: Boolean,
        usedGuiOverlay: Boolean = false,
    ): Boolean = entrySurfaceReady && event is AgentEvent.ToolFinished &&
        event.success != false &&
        (requiresEntrySurfaceDismissal(event.name) || (usedGuiOverlay && event.name == AgentConsolidatedTools.ALARM.name))

    /**
     * App 自身聊天页发起的任务，当用户仍停留在 Eta 前台且未启用后台虚拟屏时不再叠加系统浮窗，
     * 避免遮挡已经在展示实时过程的对话流；若后台虚拟屏已激活，则保留顶部微缩镜胶囊供用户随时展开查看或接管。
     */
    internal fun shouldSuppressOverlayInEtaUi(
        handoffSource: String?,
        etaUiInForeground: Boolean,
        virtualDisplayActive: Boolean = false,
    ): Boolean = !virtualDisplayActive &&
        etaUiInForeground &&
        handoffSource == AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE

    internal fun shouldShowResultCard(
        hasExecutedForegroundTool: Boolean,
        handoffSource: String?,
        etaUiInForeground: Boolean,
    ): Boolean = hasExecutedForegroundTool && !shouldSuppressOverlayInEtaUi(handoffSource, etaUiInForeground, virtualDisplayActive = false)

    /**
     * 决定是否撤销执行通知的 Live Update（灵动岛 / 流体云）提升，仅保留普通前台通知。
     * 只有物理屏上真实显示的 Eta 浮窗（运行胶囊、结果卡片）才与系统顶栏胶囊互斥：
     * GUI 操作权持有、历史 GUI 工具记录、虚拟屏已激活但微缩胶囊尚未实际显示、
     * 目标 run 正在收尾等运行态/粘滞状态都不构成抑制条件；否则在 Eta 聊天页移除浮窗、
     * 单次 GUI 工具结束或虚拟屏未显示胶囊时会长期丢失流体云提升。
     * 静默定时任务由 publishExecutionState 单独折叠为无状态通知，不依赖本判断。
     */
    internal fun shouldSuppressLiveUpdate(
        capsuleVisible: Boolean,
        resultCardVisible: Boolean,
    ): Boolean = capsuleVisible || resultCardVisible
}
