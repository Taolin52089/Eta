package io.github.qilaiwing.eta.ui.components.chat.dock

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource

/**
 * 底栏面板宿主：保留最后一次面板目标，让 GlassBottomSheet 的退出动画期间仍有正文可画。
 * 正文按 [conversationKey] 重建，切换会话或旋转后不会复用上一条会话的数据。
 */
@Composable
internal fun DockPanelHost(
    target: ChatDockDestination?,
    conversationKey: String?,
    actions: DockPanelActions,
    onDismiss: () -> Unit,
    onDismissFinished: (() -> Unit)? = null,
    content: @Composable (ChatDockDestination, DockPanelActions, Modifier) -> Unit,
) {
    var retainedTarget by remember { mutableStateOf<ChatDockDestination?>(target) }
    LaunchedEffect(target) {
        if (target != null) retainedTarget = target
    }
    val shown = target ?: retainedTarget ?: return
    DockPanelScaffold(
        show = target != null,
        title = stringResource(shown.labelRes()),
        onDismiss = onDismiss,
        onDismissFinished = onDismissFinished,
    ) { modifier ->
        key(shown, conversationKey) {
            content(shown, actions, modifier)
        }
    }
}
