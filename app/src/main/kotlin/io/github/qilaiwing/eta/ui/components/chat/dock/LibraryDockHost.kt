package io.github.qilaiwing.eta.ui.components.chat.dock

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.ui.components.chat.dock.library.LibraryDockContent
import io.github.qilaiwing.eta.ui.components.chat.dock.library.LibraryReference
import io.github.qilaiwing.eta.ui.model.AgentChatMessageUi
import io.github.qilaiwing.eta.ui.model.AgentMessageUi
import io.github.qilaiwing.eta.ui.model.ThinkingMessageUi
import io.github.qilaiwing.eta.ui.model.ToolActivityMessageUi
import io.github.qilaiwing.eta.ui.model.UserMessageUi
import io.github.qilaiwing.eta.ui.state.AgentConversationStore
import kotlinx.coroutines.CancellationException

/**
 * 资源库面板的宿主侧数据加载。
 *
 * 资源库需要当前会话的**全量**消息，而不是聊天页窗口里的最近几条；打开时从
 * [AgentConversationStore.loadAllMessages] 读取，并把聊天页内存里尚未落盘的最新消息合并进来。
 * 会话切换、面板关闭或重试都会取消上一轮加载，避免把旧会话的结果写进新会话。
 */
@Composable
internal fun LibraryDockHost(
    conversationKey: String?,
    windowMessages: List<AgentChatMessageUi>,
    onReferenceResource: (LibraryReference) -> Unit,
    onJumpToMessage: (String) -> Unit,
    modifier: Modifier,
    onPreviewImage: ((List<String>, Int) -> Unit)? = null,
) {
    val context = LocalContext.current
    val key = conversationKey.orEmpty()
    var loadedMessages by remember(key) { mutableStateOf<List<AgentChatMessageUi>>(emptyList()) }
    var conversationLoaded by remember(key) { mutableStateOf(false) }
    var errorMessage by remember(key) { mutableStateOf<String?>(null) }
    var reload by remember(key) { mutableIntStateOf(0) }

    LaunchedEffect(key, reload) {
        if (key.isBlank()) {
            loadedMessages = emptyList()
            errorMessage = null
            conversationLoaded = true
            return@LaunchedEffect
        }
        conversationLoaded = false
        errorMessage = null
        try {
            loadedMessages = AgentConversationStore.loadAllMessages(context, key)
            conversationLoaded = true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            loadedMessages = emptyList()
            errorMessage = error.localizedMessage?.takeIf(String::isNotBlank)
                ?: context.getString(R.string.dock_library_error_title)
            conversationLoaded = true
        }
    }

    // 刚生成、尚未落盘的消息只在聊天页内存里；数据库全量结果 + 当前窗口去重合并。
    val messages = remember(loadedMessages, windowMessages, errorMessage) {
        if (errorMessage != null) emptyList() else mergeLibraryMessages(loadedMessages, windowMessages)
    }

    LibraryDockContent(
        conversationKey = key,
        messages = messages,
        onReferenceResource = onReferenceResource,
        onJumpToMessage = onJumpToMessage,
        modifier = modifier,
        conversationLoaded = conversationLoaded,
        errorMessage = errorMessage,
        onRefresh = { reload += 1 },
        onPreviewImage = onPreviewImage,
    )
}

private fun mergeLibraryMessages(
    loaded: List<AgentChatMessageUi>,
    window: List<AgentChatMessageUi>,
): List<AgentChatMessageUi> {
    if (window.isEmpty()) return loaded
    val merged = LinkedHashMap<String, AgentChatMessageUi>(loaded.size + window.size)
    loaded.forEach { message -> merged[message.id] = message }
    // 同 id 以持久化版本为底，只接收窗口里更完整/更新的字段，避免被聊天页卸载后的截断副本覆盖。
    window.forEach { message ->
        val persisted = merged[message.id]
        merged[message.id] = if (persisted == null) message else mergeLibraryMessage(persisted, message)
    }
    return merged.values.toList()
}

/**
 * 合并同一条消息的数据库版本和聊天页内存版本。
 *
 * 聊天页卸载会话时会把 `command`、长文本截短；内存里也可能有数据库尚未落盘的最新流式内容。
 * 因此逐字段取更完整的一份，而不是整条覆盖。
 */
private fun mergeLibraryMessage(
    persisted: AgentChatMessageUi,
    window: AgentChatMessageUi,
): AgentChatMessageUi = when {
    persisted is ToolActivityMessageUi && window is ToolActivityMessageUi -> persisted.copy(
        status = window.status,
        argumentsSummary = fullerText(persisted.argumentsSummary, window.argumentsSummary)
            ?: persisted.argumentsSummary,
        command = fullerText(persisted.command, window.command),
        resultSummary = fullerText(persisted.resultSummary, window.resultSummary),
        imageCount = maxOf(persisted.imageCount, window.imageCount),
    )
    persisted is AgentMessageUi && window is AgentMessageUi -> persisted.copy(
        content = fullerText(persisted.content, window.content) ?: persisted.content,
        isStreaming = window.isStreaming,
        usage = window.usage ?: persisted.usage,
        sources = window.sources.ifEmpty { persisted.sources },
    )
    persisted is ThinkingMessageUi && window is ThinkingMessageUi -> persisted.copy(
        content = fullerText(persisted.content, window.content) ?: persisted.content,
        isStreaming = window.isStreaming,
        elapsedSeconds = window.elapsedSeconds ?: persisted.elapsedSeconds,
    )
    persisted is UserMessageUi && window is UserMessageUi -> persisted.copy(
        content = fullerText(persisted.content, window.content) ?: persisted.content,
        images = window.images.ifEmpty { persisted.images },
        isEdited = persisted.isEdited || window.isEdited,
    )
    else -> persisted
}

private fun fullerText(persisted: String?, window: String?): String? = when {
    window == null -> persisted
    persisted == null -> window
    window.length >= persisted.length -> window
    else -> persisted
}
