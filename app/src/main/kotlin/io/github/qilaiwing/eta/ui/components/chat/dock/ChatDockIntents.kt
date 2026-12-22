package io.github.qilaiwing.eta.ui.components.chat.dock

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * 底栏面板到当前聊天页的一次性指令。
 *
 * 带上 [conversationKey]，聊天页只在 key 一致时执行，避免面板打开期间切换会话后
 * 把草稿或定位指令写到另一条会话。
 */
internal sealed interface ChatDockIntent {
    val conversationKey: String?

    data class InsertDraft(
        override val conversationKey: String?,
        val text: String,
    ) : ChatDockIntent

    data class JumpToMessage(
        override val conversationKey: String?,
        val messageId: String,
    ) : ChatDockIntent

    data class ScrollToBottom(
        override val conversationKey: String?,
    ) : ChatDockIntent

    data class CancelJump(
        override val conversationKey: String?,
    ) : ChatDockIntent
}

internal object ChatDockIntents {
    private val mutableEvents = MutableSharedFlow<ChatDockIntent>(
        extraBufferCapacity = 16,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    val events: SharedFlow<ChatDockIntent> = mutableEvents.asSharedFlow()

    fun insertIntoDraft(conversationKey: String?, text: String) {
        if (text.isEmpty()) return
        mutableEvents.tryEmit(ChatDockIntent.InsertDraft(conversationKey, text))
    }

    fun jumpToMessage(conversationKey: String?, messageId: String) {
        if (messageId.isBlank()) return
        mutableEvents.tryEmit(ChatDockIntent.JumpToMessage(conversationKey, messageId))
    }

    fun scrollToBottom(conversationKey: String?) {
        mutableEvents.tryEmit(ChatDockIntent.ScrollToBottom(conversationKey))
    }

    fun cancelJump(conversationKey: String?) {
        mutableEvents.tryEmit(ChatDockIntent.CancelJump(conversationKey))
    }
}
