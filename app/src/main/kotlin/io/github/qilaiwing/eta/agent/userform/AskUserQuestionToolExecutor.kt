package io.github.qilaiwing.eta.agent.userform

import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.model.provider.AgentModelClient
import io.github.qilaiwing.eta.config.Prefs
import io.github.qilaiwing.eta.core.AppStrings

/**
 * `ask_user_question` 执行器：校验参数 → 登记待填写表单 → 立即返回 awaiting_user。
 *
 * - 不再阻塞 run 线程等待用户输入：模型收到工具结果后结束当前回答，run 正常完成；
 * - 表单在 run 结束且无进行中运行时由输入栏上方展示；用户提交后答案作为下一条用户消息进入下一轮；
 * - requestId = "$runId:${toolCall.id}"；同 requestId 已终态由 Broker 返回缓存结果，同 run 第二个请求返回忙碌；
 * - 跳过/取消由本地表单生命周期与 Broker CAS 收敛，无需唤醒工具线程。
 */
internal class AskUserQuestionToolExecutor(
    private val runId: String,
    private val broker: PendingInputBroker = PendingInputBroker.get(),
    private val isAvailable: () -> Boolean = { true },
    private val isEnabled: () -> Boolean = { Prefs.isToolEnabled(AskUserQuestionToolCatalog.TOOL_NAME) },
) : AgentModelClient.ToolExecutor {
    override fun execute(toolCall: AgentModelClient.ToolCall): AgentModelClient.ToolResult {
        val spec = try {
            UserFormCodec.parseSpec(toolCall.argumentsJson)
        } catch (failure: UserFormValidationException) {
            return AgentModelClient.ToolResult(
                content = AskUserQuestionResultCodec.invalidArgument(
                    failure.message ?: "参数不合法",
                ),
            )
        }
        val requestId = "$runId:${toolCall.id}"
        if (!isEnabled()) {
            return unavailableResult(
                runId = runId,
                toolCall = toolCall,
                spec = spec,
                code = AskUserQuestionResultCodec.CODE_DISABLED,
                message = AppStrings.get(R.string.user_form_msg_disabled, "工具 ask_user_question 已在工具列表中关闭"),
            )
        }
        if (!isAvailable()) {
            return unavailableResult(
                runId = runId,
                toolCall = toolCall,
                spec = spec,
                code = AskUserQuestionResultCodec.CODE_UNAVAILABLE,
                message = AppStrings.get(R.string.user_form_msg_unavailable, "当前环境无法向用户提问"),
            )
        }
        val state = when (val opened = broker.open(requestId, runId, toolCall.id, spec)) {
            is PendingInputBroker.OpenOutcome.Cached -> opened.state
            is PendingInputBroker.OpenOutcome.Rejected -> {
                return unavailableResult(
                    runId = runId,
                    toolCall = toolCall,
                    spec = spec,
                    code = opened.code,
                    message = opened.message,
                )
            }
            is PendingInputBroker.OpenOutcome.Pending -> broker.stateOf(requestId)
                ?: UserFormLiveState(
                    requestId = requestId,
                    runId = runId,
                    toolCallId = toolCall.id,
                    state = UserFormState.PENDING,
                    spec = spec,
                )
        }
        return resultFromState(state = state, fallbackSpec = spec, toolCallId = toolCall.id)
    }

    private fun resultFromState(
        state: UserFormLiveState,
        fallbackSpec: UserFormSpec?,
        toolCallId: String,
    ): AgentModelClient.ToolResult {
        val spec = state.spec ?: fallbackSpec
        val message = defaultMessage(state.state)
        val content = AskUserQuestionResultCodec.contentJson(
            requestId = state.requestId,
            state = state.state,
            answers = state.answers,
            message = message,
            code = AskUserQuestionResultCodec.codeFor(state.state),
            spec = spec,
        )
        val command = AskUserQuestionResultCodec.commandPayload(
            requestId = state.requestId,
            state = state.state,
            spec = spec,
            answers = state.answers,
            message = message,
            runId = runId,
            toolCallId = toolCallId,
        )
        return AgentModelClient.ToolResult(content = content, command = command)
    }

    private fun unavailableResult(
        runId: String,
        toolCall: AgentModelClient.ToolCall,
        spec: UserFormSpec?,
        code: String,
        message: String,
    ): AgentModelClient.ToolResult {
        val requestId = "$runId:${toolCall.id}"
        val content = AskUserQuestionResultCodec.contentJson(
            requestId = requestId,
            state = UserFormState.UNAVAILABLE,
            answers = emptyList(),
            message = message,
            code = code,
        )
        val command = AskUserQuestionResultCodec.commandPayload(
            requestId = requestId,
            state = UserFormState.UNAVAILABLE,
            spec = spec,
            message = message,
            runId = runId,
            toolCallId = toolCall.id,
        )
        return AgentModelClient.ToolResult(content = content, command = command)
    }

    private fun defaultMessage(state: UserFormState): String = when (state) {
        UserFormState.PENDING -> AppStrings.get(
            R.string.user_form_msg_awaiting,
            "表单已展示给用户，等待用户填写。用户答案会作为下一条用户消息发送；请结束当前回答，不要编造答案或重复提问。",
        )
        UserFormState.ANSWERED -> AppStrings.get(R.string.user_form_msg_answered, "用户已回答")
        UserFormState.SKIPPED -> AppStrings.get(R.string.user_form_msg_skipped, "用户跳过了这次提问")
        UserFormState.CANCELLED -> AppStrings.get(R.string.user_form_msg_cancelled, "用户取消了这次提问")
        UserFormState.UNAVAILABLE -> AppStrings.get(R.string.user_form_msg_unavailable, "当前环境无法向用户提问")
    }

    companion object {
        /** 子代理/无 UI 等不暴露的上下文误调用时返回结构化 unavailable，不登记 Broker。 */
        fun unavailableToolResult(
            runId: String,
            toolCall: AgentModelClient.ToolCall,
            code: String,
            message: String,
        ): AgentModelClient.ToolResult {
            val spec = runCatching { UserFormCodec.parseSpec(toolCall.argumentsJson) }.getOrNull()
            val requestId = "$runId:${toolCall.id}"
            val content = AskUserQuestionResultCodec.contentJson(
                requestId = requestId,
                state = UserFormState.UNAVAILABLE,
                answers = emptyList(),
                message = message,
                code = code,
            )
            val command = AskUserQuestionResultCodec.commandPayload(
                requestId = requestId,
                state = UserFormState.UNAVAILABLE,
                spec = spec,
                message = message,
                runId = runId,
                toolCallId = toolCall.id,
            )
            return AgentModelClient.ToolResult(content = content, command = command)
        }
    }
}
