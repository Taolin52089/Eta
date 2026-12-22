package io.github.qilaiwing.eta.ui.components.chat.dock.memory

import io.github.qilaiwing.eta.agent.model.provider.AgentModelClient
import org.json.JSONArray
import org.json.JSONObject

/**
 * 只读取当前会话传入的 transcript，提取压缩摘要与本会话成功的 memory_write。
 *
 * 这里不推断模型动机，也不从其他会话拼凑来源：一条自动记忆只有在当前会话里
 * 找到成功的 memory_write、且写入正文与条目匹配时，才会显示“自动记忆”来源。
 */
internal object MemoryDockSessionEvidence {
    private const val COMPACTION_PREFIX = "[Eta 上下文摘要"

    fun scan(history: List<AgentModelClient.ConversationMessage>): MemoryDockSessionScan {
        if (history.isEmpty()) return MemoryDockSessionScan()

        val toolResults = mutableMapOf<String, String>()
        history.forEach { message ->
            if (message.role == "tool" && message.toolCallId.isNotBlank()) {
                toolResults[message.toolCallId] = message.content
            }
        }

        val writes = mutableListOf<MemoryDockSessionWrite>()
        var userTurns = 0
        var toolCalls = 0
        var compactionSummary: String? = null
        var compactionCoveredTurns: Int? = null

        history.forEachIndexed { index, message ->
            if (message.role == "user") userTurns++
            val calls = parseToolCalls(message.toolCallsJson)
            toolCalls += calls.size
            calls.filter { it.name == "memory_write" }.forEach { call ->
                val args = parseArguments(call.argumentsJson)
                val mode = args?.optString("mode").orEmpty()
                val content = args?.optString("content").orEmpty()
                val success = parseSuccess(toolResults[call.id])
                val keys = if (content.isBlank()) {
                    emptySet()
                } else {
                    MemoryDockDocumentParser.fragmentEntries(content)
                        .map { it.contentKey }
                        .toSet()
                }
                writes += MemoryDockSessionWrite(
                    mode = mode,
                    turn = userTurns.coerceAtLeast(1),
                    messageId = message.messageId.ifBlank { "history-$index" },
                    success = success,
                    contentKeys = keys,
                )
            }
            if (isCompaction(message)) {
                val cleaned = stripCompactionHeader(message.content)
                if (cleaned.isNotBlank()) {
                    compactionSummary = cleaned
                    compactionCoveredTurns = message.compactedUserTurns.takeIf { it > 0 }
                        ?: message.summaryThroughUserTurn.takeIf { it > 0 }
                        ?: compactionCoveredTurns
                }
            }
        }

        return MemoryDockSessionScan(
            messageCount = history.size,
            userTurns = userTurns,
            toolCalls = toolCalls,
            compactionSummary = compactionSummary,
            compactionCoveredTurns = compactionCoveredTurns,
            writes = writes,
        )
    }

    private fun parseToolCalls(raw: String): List<Call> {
        if (raw.isBlank()) return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val obj = array.optJSONObject(index) ?: return@mapNotNull null
            val function = obj.optJSONObject("function")
            val name = function?.optString("name").orEmpty().ifBlank { obj.optString("name") }
            if (name.isBlank()) return@mapNotNull null
            val argumentsValue = function?.opt("arguments") ?: obj.opt("arguments")
            val arguments = when (argumentsValue) {
                is String -> argumentsValue
                is JSONObject -> argumentsValue.toString()
                else -> ""
            }
            Call(
                id = obj.optString("id"),
                name = name,
                argumentsJson = arguments,
            )
        }
    }

    private fun parseArguments(raw: String): JSONObject? =
        if (raw.isBlank()) null else runCatching { JSONObject(raw) }.getOrNull()

    private fun parseSuccess(content: String?): Boolean? {
        if (content.isNullOrBlank()) return null
        val json = runCatching { JSONObject(content) }.getOrNull() ?: return null
        if (!json.has("ok")) return null
        return json.optBoolean("ok")
    }

    private fun isCompaction(message: AgentModelClient.ConversationMessage): Boolean =
        message.contextSummary ||
            message.compactedUserTurns > 0 ||
            message.compactionArchiveId.isNotBlank() ||
            message.content.startsWith(COMPACTION_PREFIX)

    private fun stripCompactionHeader(content: String): String {
        val trimmed = content.trim()
        if (!trimmed.startsWith(COMPACTION_PREFIX)) return trimmed
        val headerEnd = trimmed.indexOf("]\n")
        return if (headerEnd >= 0) trimmed.substring(headerEnd + 2).trim() else trimmed
    }

    private data class Call(
        val id: String,
        val name: String,
        val argumentsJson: String,
    )
}
