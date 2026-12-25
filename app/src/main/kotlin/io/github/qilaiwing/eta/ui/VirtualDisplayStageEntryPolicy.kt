package io.github.qilaiwing.eta.ui

internal sealed interface VirtualDisplayStageEntryDecision {
    data object OpenStage : VirtualDisplayStageEntryDecision
    data class OpenConversation(
        val conversationId: String,
        val showPermissionHint: Boolean,
    ) : VirtualDisplayStageEntryDecision
    data class OpenHome(val showPermissionHint: Boolean) : VirtualDisplayStageEntryDecision
    data object Ended : VirtualDisplayStageEntryDecision
}

/** 流体云通知点击入口的纯决策：展开临时舞台、会话回退、主界面回退或结束提示。 */
internal object VirtualDisplayStageEntryPolicy {
    fun resolve(
        snapshotActive: Boolean,
        conversationId: String?,
        stageOpened: Boolean,
    ): VirtualDisplayStageEntryDecision {
        val conversation = conversationId?.trim()?.takeIf { it.isNotEmpty() }
        if (!snapshotActive) {
            return if (conversation != null) {
                VirtualDisplayStageEntryDecision.OpenConversation(conversation, showPermissionHint = false)
            } else {
                VirtualDisplayStageEntryDecision.Ended
            }
        }
        if (stageOpened) return VirtualDisplayStageEntryDecision.OpenStage
        return if (conversation != null) {
            VirtualDisplayStageEntryDecision.OpenConversation(conversation, showPermissionHint = true)
        } else {
            VirtualDisplayStageEntryDecision.OpenHome(showPermissionHint = true)
        }
    }
}
