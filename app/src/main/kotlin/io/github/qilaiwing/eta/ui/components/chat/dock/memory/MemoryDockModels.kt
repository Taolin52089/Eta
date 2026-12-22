package io.github.qilaiwing.eta.ui.components.chat.dock.memory

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import io.github.qilaiwing.eta.agent.model.provider.AgentModelClient
import io.github.qilaiwing.eta.data.repository.AgentMemorySnapshot

/**
 * 会话底栏记忆面板的输入。
 *
 * 记忆文件本身是全局的；这里只携带“当前会话”的上下文，用于展示会话摘要、
 * 压缩摘要和本会话的 memory_write 证据。切换会话时宿主应传入新的 id 与 history，
 * 面板据此重建控制器，避免把上一个会话的摘要或证据带进来。
 */
internal data class MemoryDockConversation(
    val id: String? = null,
    val title: String = "",
    /**
     * 当前会话的 transcript。为空时面板会从 conversation_context_checkpoints
     * 读取持久化 journal；宿主已有数据时优先传 journal（压缩前完整历史），
     * 只传 history 时压缩前的记忆写入证据可能缺失。
     */
    val history: List<AgentModelClient.ConversationMessage> = emptyList(),
    /** 覆盖运行时窗口；null 时由面板读取当前 RuntimeConfig。 */
    val contextWindow: Int? = null,
)

internal enum class MemoryDockEditorMode { Add, Edit }

internal data class MemoryDockEditorState(
    val sessionId: Long,
    val mode: MemoryDockEditorMode,
    val text: String,
    val initialText: String,
    val pinToCore: Boolean,
    val targetSectionTitle: String?,
    val originalContentKey: String?,
    val originalSectionTitle: String?,
    val originalKind: MemoryDockEntryKind? = null,
    val originalPrefix: String? = null,
    val isStale: Boolean = false,
    @StringRes val errorRes: Int? = null,
) {
    val isAdd: Boolean get() = mode == MemoryDockEditorMode.Add
}

internal enum class MemoryDockNoticeTone { Info, Success, Warning, Error }

internal enum class MemoryDockNoticeAction { Reload, RetryLoad, Dismiss }

internal data class MemoryDockNotice(
    @StringRes val messageRes: Int,
    val tone: MemoryDockNoticeTone = MemoryDockNoticeTone.Info,
    val args: List<Any> = emptyList(),
    @StringRes val actionRes: Int? = null,
    val action: MemoryDockNoticeAction? = null,
)

internal enum class MemoryDockSourceKind { Manual, Agent }

internal enum class MemoryDockOperation { Add, Edit, Append, Replace, Clear, Unknown }

internal data class MemoryDockSource(
    val kind: MemoryDockSourceKind,
    val operation: MemoryDockOperation,
    val recordedAtMillis: Long?,
    val conversationId: String?,
    val conversationTitle: String?,
    val turn: Int?,
    val isCurrentConversation: Boolean,
)

internal data class MemoryDockInjection(
    val coreContent: String,
    val coreTruncated: Boolean,
    val coreBudgetChars: Int,
    val revision: String,
    val byteSize: Int,
    val lineCount: Int,
)

internal data class MemoryDockSessionWrite(
    val mode: String,
    val turn: Int,
    val messageId: String,
    /** true 成功、false 失败、null 进行中或结果不可解析。 */
    val success: Boolean?,
    val contentKeys: Set<String>,
) {
    val operation: MemoryDockOperation
        get() = when (mode) {
            "append" -> MemoryDockOperation.Append
            "replace_range" -> MemoryDockOperation.Replace
            "clear" -> MemoryDockOperation.Clear
            else -> MemoryDockOperation.Unknown
        }
}

internal data class MemoryDockSessionScan(
    val messageCount: Int = 0,
    val userTurns: Int = 0,
    val toolCalls: Int = 0,
    val compactionSummary: String? = null,
    val compactionCoveredTurns: Int? = null,
    val writes: List<MemoryDockSessionWrite> = emptyList(),
) {
    val successfulWrites: List<MemoryDockSessionWrite> get() = writes.filter { it.success == true }
}

internal data class MemoryDockSessionSummary(
    val conversationId: String?,
    val title: String,
    val updatedAtMillis: Long?,
    val messageCount: Int,
    val userTurns: Int,
    val toolCalls: Int,
    val compactionSummary: String?,
    val compactionCoveredTurns: Int?,
    val writes: List<MemoryDockSessionWrite>,
    val coreContent: String,
    val coreTruncated: Boolean,
    val coreBudgetChars: Int,
    val revision: String,
    val byteSize: Int,
    val lineCount: Int,
    val hasHistory: Boolean,
) {
    val successfulWrites: Int get() = writes.count { it.success == true }

    companion object {
        fun empty(): MemoryDockSessionSummary = MemoryDockSessionSummary(
            conversationId = null,
            title = "",
            updatedAtMillis = null,
            messageCount = 0,
            userTurns = 0,
            toolCalls = 0,
            compactionSummary = null,
            compactionCoveredTurns = null,
            writes = emptyList(),
            coreContent = "",
            coreTruncated = false,
            coreBudgetChars = 0,
            revision = "",
            byteSize = 0,
            lineCount = 0,
            hasHistory = false,
        )
    }
}

internal enum class MemoryDockEntryKind { Bullet, Subheading, Paragraph }

@Immutable
internal data class MemoryDockEntry(
    val contentKey: String,
    val evidenceKeys: Set<String>,
    val rawText: String,
    val displayTitle: String,
    val displayBody: String,
    val editText: String,
    val prefix: String?,
    val kind: MemoryDockEntryKind,
    val sectionTitle: String,
    val isCore: Boolean,
    val startLine: Int,
    val endLine: Int,
    val charCount: Int,
) {
    val displayText: String
        get() = listOf(displayTitle, displayBody)
            .filter { it.isNotBlank() }
            .joinToString("\n")

    fun matches(query: String): Boolean =
        displayTitle.contains(query, ignoreCase = true) ||
            displayBody.contains(query, ignoreCase = true) ||
            rawText.contains(query, ignoreCase = true)
}

@Immutable
internal data class MemoryDockSection(
    val title: String,
    val headingLine: Int,
    val contentEndLine: Int,
    val isCore: Boolean,
    val entries: List<MemoryDockEntry>,
)

@Immutable
internal data class MemoryDockDocument(
    val content: String,
    val sections: List<MemoryDockSection>,
    val entries: List<MemoryDockEntry>,
) {
    val coreSection: MemoryDockSection?
        get() = sections.firstOrNull { it.isCore }

    val isEmpty: Boolean get() = entries.isEmpty()

    companion object {
        const val CORE_TITLE = "核心记忆"
        const val MANUAL_SECTION_TITLE = "手动记录"
        const val OTHER_SECTION_TITLE = "其他记忆"

        val Empty = MemoryDockDocument(content = "", sections = emptyList(), entries = emptyList())
    }
}

internal data class MemoryDockProvenanceRecord(
    val contentKey: String,
    val source: MemoryDockSourceKind,
    val operation: MemoryDockOperation,
    val recordedAtMillis: Long,
    val conversationId: String?,
    val conversationTitle: String?,
    val mode: String?,
)

internal data class MemoryDockProvenanceIndex(
    val records: Map<String, MemoryDockProvenanceRecord> = emptyMap(),
    val pinOrigins: Map<String, String> = emptyMap(),
) {
    companion object {
        val Empty = MemoryDockProvenanceIndex()
    }
}

@Immutable
internal data class MemoryDockUiState(
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val enabled: Boolean = true,
    val snapshot: AgentMemorySnapshot? = null,
    val document: MemoryDockDocument? = null,
    val context: MemoryDockInjection? = null,
    val session: MemoryDockSessionSummary = MemoryDockSessionSummary.empty(),
    val sources: Map<String, MemoryDockSource> = emptyMap(),
    val query: String = "",
    val expandedKeys: Set<String> = emptySet(),
    val sessionExpanded: Boolean = false,
    val editor: MemoryDockEditorState? = null,
    val deletingKey: String? = null,
    val notice: MemoryDockNotice? = null,
    @StringRes val loadErrorRes: Int? = null,
) {
    val isInitialLoading: Boolean get() = isLoading && document == null
}
