package io.github.qilaiwing.eta.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.icon.Icon
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.textfield.TextField
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.terminal.TerminalDirectoryBrowser
import io.github.qilaiwing.eta.ui.coui.EtaDialog
import io.github.qilaiwing.eta.ui.coui.EtaIcons
import io.github.qilaiwing.eta.ui.coui.EtaLoadingIndicator
import io.github.qilaiwing.eta.ui.coui.EtaTheme

/** 目录浏览快捷入口（例如工作区根目录、Linux 文件系统或手机存储）。 */
internal data class DirectoryShortcut(val label: String, val path: String)

/**
 * 应 用 内 目 录 选 择 弹 窗 ： 使 用 COUI `Dialog` 常 驻 承 载 标 题 / 正 文 / 操 作 区 ，
 * 正文包含路径输入框、快捷入口与子目录列表；每次打开都从 [initialPath] 重新开始浏览。
 */
@Composable
internal fun DirectoryBrowserDialog(
    show: Boolean,
    title: String,
    initialPath: String,
    shortcuts: List<DirectoryShortcut>,
    list: suspend (String) -> TerminalDirectoryBrowser.Listing,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
    extraAction: (@Composable () -> Unit)? = null,
) {
    val start = remember(show, initialPath) {
        TerminalDirectoryBrowser.normalizeDirectory(initialPath) ?: "/"
    }
    var path by remember(show, initialPath) { mutableStateOf(start) }
    val pathInput = remember(show, initialPath) { TextFieldState(start) }
    var listing by remember(show, initialPath) {
        mutableStateOf<TerminalDirectoryBrowser.Listing?>(null)
    }

    fun navigateTo(target: String) {
        val normalized = TerminalDirectoryBrowser.normalizeDirectory(target) ?: return
        path = normalized
        pathInput.setTextAndPlaceCursorAtEnd(normalized)
    }

    LaunchedEffect(show, path) {
        if (!show) return@LaunchedEffect
        listing = null
        listing = list(path)
    }

    val current = listing
    val selectText = stringResource(R.string.directory_browser_select)
    val cancelText = stringResource(R.string.action_cancel)
    EtaDialog(
        visible = show,
        title = title,
        onDismissRequest = onDismiss,
        confirmAction = CouiDialogAction(
            text = selectText,
            onClick = { if (current is TerminalDirectoryBrowser.Listing.Success) onSelect(path) },
            enabled = current is TerminalDirectoryBrowser.Listing.Success,
        ),
        dismissAction = CouiDialogAction(text = cancelText, onClick = onDismiss),
    ) {
        DirectoryBrowserBody(
            pathInput = pathInput,
            onNavigate = ::navigateTo,
            shortcuts = shortcuts,
            extraAction = extraAction,
            current = current,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DirectoryBrowserBody(
    pathInput: TextFieldState,
    onNavigate: (String) -> Unit,
    shortcuts: List<DirectoryShortcut>,
    extraAction: (@Composable () -> Unit)?,
    current: TerminalDirectoryBrowser.Listing?,
) {
    val colors = EtaTheme.colors
    val pathText = pathInput.text.toString()
    Column(modifier = Modifier.fillMaxWidth().padding(top = 14.dp)) {
        TextField(
            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
            state = pathInput,
            title = stringResource(R.string.shared_folders_path_label),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
            onKeyboardAction = KeyboardActionHandler { onNavigate(pathInput.text.toString()) },
            textStyle = EtaTheme.textStyles.main.copy(fontFamily = EtaMonospace),
        )
        if (shortcuts.isNotEmpty() || extraAction != null) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(top = 8.dp),
            ) {
                shortcuts.forEach { shortcut ->
                    ChoiceChip(
                        text = shortcut.label,
                        selected = pathText == shortcut.path,
                        onClick = { onNavigate(shortcut.path) },
                    )
                }
                extraAction?.invoke()
            }
        }
        if (current is TerminalDirectoryBrowser.Listing.Failure) {
            BasicText(
                text = stringResource(current.reason.messageRes()),
                style = EtaTheme.textStyles.footnote1.copy(color = colors.error),
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 280.dp)
                .padding(top = 8.dp),
        ) {
            TerminalDirectoryBrowser.parentOf(pathText)?.let { parent ->
                item(key = "..") { DirectoryRow(label = "../", onClick = { onNavigate(parent) }) }
            }
            when (current) {
                null -> item(key = "loading") {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        EtaLoadingIndicator(size = 20.dp)
                    }
                }
                is TerminalDirectoryBrowser.Listing.Failure -> Unit
                is TerminalDirectoryBrowser.Listing.Success -> if (current.directories.isEmpty()) {
                    item(key = "empty") {
                        Text(
                            text = stringResource(R.string.shared_folders_picker_no_subfolders),
                            kind = CouiTextKind.ItemSummary,
                            color = colors.onSurfaceVariantSummary,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 12.dp),
                        )
                    }
                } else {
                    items(current.directories, key = { it }) { name ->
                        DirectoryRow(
                            label = name,
                            onClick = { onNavigate(pathText.trimEnd('/') + "/" + name) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DirectoryRow(label: String, onClick: () -> Unit) {
    val colors = EtaTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 6.dp),
    ) {
        Icon(
            imageVector = EtaIcons.Folder,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = colors.primary,
        )
        BasicText(
            text = label,
            style = EtaTheme.textStyles.body2.copy(fontFamily = EtaMonospace, color = colors.onSurface),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun TerminalDirectoryBrowser.Reason.messageRes(): Int = when (this) {
    TerminalDirectoryBrowser.Reason.LINUX_NOT_READY -> R.string.directory_browser_linux_not_ready
    TerminalDirectoryBrowser.Reason.ROOT_REQUIRED -> R.string.directory_browser_root_required
    TerminalDirectoryBrowser.Reason.UNREADABLE -> R.string.shared_folders_browse_unavailable
}
