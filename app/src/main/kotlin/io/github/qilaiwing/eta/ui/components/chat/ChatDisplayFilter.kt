package io.github.qilaiwing.eta.ui.components.chat

import io.github.qilaiwing.eta.ui.model.AgentChatMessageUi
import io.github.qilaiwing.eta.ui.model.AgentMessageUi
import io.github.qilaiwing.eta.ui.model.ThinkingMessageUi
import io.github.qilaiwing.eta.ui.model.ToolActivityMessageUi
import io.github.qilaiwing.eta.ui.model.ToolSummaryMessageUi
import io.github.qilaiwing.eta.ui.model.UserMessageUi

/**
 * 会话 UI 显示过滤：只影响展示，不修改持久化消息、模型上下文或推理配置。
 * 关闭思考过程时，思考和全部工具过程条目在进入时间线投影前一起隐藏，
 * 避免残留空工作过程、摘要计数、孤立节点或任务进度。
 */
internal fun AgentChatMessageUi.isThinkingProcessMessage(): Boolean = when (this) {
    is ThinkingMessageUi, is ToolSummaryMessageUi, is ToolActivityMessageUi -> true
    else -> false
}

internal fun List<AgentChatMessageUi>.filterForChatDisplay(
    showThinkingProcess: Boolean,
    dropBlankAssistant: Boolean = true,
): List<AgentChatMessageUi> = filterNot { message ->
    (message is UserMessageUi && message.hiddenFromUi) ||
        (dropBlankAssistant && message is AgentMessageUi && message.content.isBlank()) ||
        (!showThinkingProcess && message.isThinkingProcessMessage())
}

/**
 * 显式三点占位判断：空 AgentMessageUi 已被过滤，因此等待首段正文时需要独立判定。
 * - 关闭思考显示时，只要仍在运行且没有正在流式增长的正文，就显示三点占位；
 * - 开启思考显示时保持工作过程优先，仅在本轮尚无任何工作过程/正文时显示三点占位。
 */
internal fun shouldShowStreamingPlaceholder(
    visibleMessages: List<AgentChatMessageUi>,
    isStreaming: Boolean,
    showThinkingProcess: Boolean,
): Boolean {
    if (!isStreaming) return false
    val last = visibleMessages.lastOrNull()
    if (last is AgentMessageUi && last.isStreaming && last.content.isNotBlank()) return false
    if (!showThinkingProcess) return true
    return last == null || last is UserMessageUi
}
