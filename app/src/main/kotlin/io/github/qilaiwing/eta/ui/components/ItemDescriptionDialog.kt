package io.github.qilaiwing.eta.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.itos.coui.dialog.CouiDialogAction
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.ui.coui.EtaDialog

/**
 * 只读说明弹窗：COUI 底部（大屏居中）弹窗，正文随标题与操作区分离滚动，单个「关闭」操作。
 */
@Composable
internal fun ItemDescriptionDialog(
    show: Boolean,
    title: String,
    description: String,
    onDismiss: () -> Unit,
) {
    var retainedTitle by remember { mutableStateOf(title) }
    var retainedDescription by remember { mutableStateOf(description) }
    if (show) {
        retainedTitle = title
        retainedDescription = description
    }
    val closeText = stringResource(R.string.action_close)
    EtaDialog(
        visible = show,
        title = retainedTitle,
        message = retainedDescription,
        onDismissRequest = onDismiss,
        confirmAction = CouiDialogAction(text = closeText, onClick = onDismiss),
    )
}
