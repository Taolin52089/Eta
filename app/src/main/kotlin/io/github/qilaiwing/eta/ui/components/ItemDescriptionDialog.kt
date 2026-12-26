package io.github.qilaiwing.eta.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.itos.coui.button.CouiButtonDefaults
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.dialog.CouiDialogAction
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.ui.coui.EtaDialog
import io.github.qilaiwing.eta.ui.coui.EtaTheme

/**
 * 只读说明弹窗：COUI 底部（大屏居中）弹窗，正文随标题与操作区分离滚动，默认单个「关闭」操作。
 * 传入 [onDelete] 时追加 error 色「删除」操作，点击后先关闭说明弹窗再执行删除回调（由调用方接管确认流程）。
 */
@Composable
internal fun ItemDescriptionDialog(
    show: Boolean,
    title: String,
    description: String,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)? = null,
    deleteEnabled: Boolean = true,
) {
    var retainedTitle by remember { mutableStateOf(title) }
    var retainedDescription by remember { mutableStateOf(description) }
    if (show) {
        retainedTitle = title
        retainedDescription = description
    }
    val closeText = stringResource(R.string.action_close)
    val deleteText = stringResource(R.string.ui_delete_3755f5)
    val deleteColors = CouiButtonDefaults.primaryColors(EtaTheme.colors.error)
    EtaDialog(
        visible = show,
        title = retainedTitle,
        message = retainedDescription,
        onDismissRequest = onDismiss,
        confirmAction = CouiDialogAction(text = closeText, onClick = onDismiss),
        neutralAction = onDelete?.let { delete ->
            CouiDialogAction(
                text = deleteText,
                onClick = {
                    onDismiss()
                    delete()
                },
                enabled = deleteEnabled,
                style = CouiButtonStyle.Primary,
                colors = deleteColors,
            )
        },
    )
}
