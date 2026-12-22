package io.github.qilaiwing.eta.ui.components.chat.dock

import io.github.qilaiwing.eta.R
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.MemoryFunction
import top.yukonga.miuix.kmp.icon.symbol.Messages
import top.yukonga.miuix.kmp.icon.symbol.Rocket
import top.yukonga.miuix.kmp.icon.symbol.Store
import top.yukonga.miuix.kmp.icon.symbol.Tasks
import top.yukonga.miuix.kmp.symbol.VariableSymbol

/**
 * 会话页底部五个固定入口。第一项永远是当前会话，其余四项打开统一底部面板。
 * 顺序即显示顺序：会话、技能、任务、记忆、资源库。
 */
internal enum class ChatDockDestination {
    Chat,
    Skills,
    Tasks,
    Memory,
    Library,
}

internal val ChatDockDestination.opensPanel: Boolean
    get() = this != ChatDockDestination.Chat

internal fun ChatDockDestination.labelRes(): Int = when (this) {
    ChatDockDestination.Chat -> R.string.dock_chat
    ChatDockDestination.Skills -> R.string.dock_skills
    ChatDockDestination.Tasks -> R.string.dock_tasks
    ChatDockDestination.Memory -> R.string.dock_memory
    ChatDockDestination.Library -> R.string.dock_library
}

internal fun ChatDockDestination.icon(): VariableSymbol = when (this) {
    ChatDockDestination.Chat -> MiuixIcons.Symbol.Messages
    ChatDockDestination.Skills -> MiuixIcons.Symbol.Rocket
    ChatDockDestination.Tasks -> MiuixIcons.Symbol.Tasks
    ChatDockDestination.Memory -> MiuixIcons.Symbol.MemoryFunction
    ChatDockDestination.Library -> MiuixIcons.Symbol.Store
}
