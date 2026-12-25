package io.github.qilaiwing.eta.agent.userform

import io.github.qilaiwing.eta.agent.runtime.ipc.AgentRuntimeWire
import org.json.JSONArray

/**
 * `ask_user_question` 的能力门控：
 * - 仅主对话 UI（agent_ui handoff 且非定时任务）暴露与可执行；
 * - 手动压缩沿用同一工具目录以保持前缀缓存，但执行时返回 unavailable；
 * - 语音浮层、外部入口、定时任务、子代理一律不暴露；误调用时执行器返回 unavailable。
 */
internal object UserQuestionAvailability {
    fun isExposedInCatalog(handoffSource: String?, scheduledRun: Boolean): Boolean =
        !scheduledRun && handoffSource == AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE

    fun isExecutable(operation: String, handoffSource: String?, scheduledRun: Boolean): Boolean =
        operation == AgentRuntimeWire.OP_CHAT && isExposedInCatalog(handoffSource, scheduledRun)

    fun withoutTool(tools: JSONArray, name: String): JSONArray = JSONArray().also { filtered ->
        for (index in 0 until tools.length()) {
            val tool = tools.getJSONObject(index)
            val toolName = tool.optJSONObject("function")?.optString("name").orEmpty()
            if (toolName != name) filtered.put(tool)
        }
    }

    fun withoutUserQuestion(tools: JSONArray): JSONArray =
        withoutTool(tools, AskUserQuestionToolCatalog.TOOL_NAME)

    /** 子代理永远不继承 ask_user_question，同时保留传入的定时任务等附加过滤。 */
    fun subagentToolFilter(base: ((JSONArray) -> JSONArray)? = null): (JSONArray) -> JSONArray =
        { source ->
            val filtered = base?.invoke(source) ?: source
            withoutUserQuestion(filtered)
        }

    fun containsUserQuestion(tools: JSONArray): Boolean =
        (0 until tools.length()).any { index ->
            tools.getJSONObject(index).optJSONObject("function")?.optString("name") ==
                AskUserQuestionToolCatalog.TOOL_NAME
        }
}
