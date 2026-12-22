package io.github.qilaiwing.eta.ui.components.chat.dock

/**
 * 共享面板能对当前会话做的动作。四个面板只依赖这一组回调，
 * 不直接持有聊天页或 ViewModel，避免切换会话后写错数据。
 */
internal class DockPanelActions(
    val insertIntoDraft: (String) -> Unit,
    val attachFilePaths: (List<String>) -> Unit,
    val jumpToMessage: (String) -> Unit,
    val scrollToBottom: () -> Unit,
    val openImageGallery: () -> Unit,
    val closePanel: () -> Unit,
)
