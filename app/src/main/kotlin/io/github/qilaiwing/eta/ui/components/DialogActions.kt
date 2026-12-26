package io.github.qilaiwing.eta.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.itos.coui.button.CouiButtonDefaults
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.ui.coui.EtaButton
import io.github.qilaiwing.eta.ui.coui.EtaTheme

/**
 * 弹窗底部操作按钮行：取消在左、确认在右，平分整行。
 *
 * 使用 COUI `Button`（Secondary / Primary / 破坏性强调色），可直接放入 COUI `Dialog` 正文，
 * 也兼容仍在旧弹窗正文内的页面，迁移后统一由 COUI `Dialog` 的 `confirmAction` / `dismissAction` 取代。
 *
 * @param confirmText 确认按钮文案。
 * @param onCancel 取消回调。
 * @param onConfirm 确认回调。
 * @param modifier 根修饰符。
 * @param cancelText 取消按钮文案。
 * @param cancelEnabled 取消按钮是否可用。
 * @param confirmEnabled 确认按钮是否可用。
 * @param destructive 确认是否为破坏性操作（使用 error 配色）。
 * @param showCancel 是否显示左侧取消按钮；只读提示弹窗可只保留单个关闭/确认按钮。
 */
@Composable
fun DialogActions(
    confirmText: String,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    cancelText: String? = null,
    cancelEnabled: Boolean = true,
    confirmEnabled: Boolean = true,
    destructive: Boolean = false,
    showCancel: Boolean = true,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (showCancel) {
            val cancelColors = CouiButtonDefaults.secondaryColors()
            EtaButton(
                modifier = Modifier.weight(1f),
                onClick = onCancel,
                enabled = cancelEnabled,
                style = CouiButtonStyle.Secondary,
                colors = cancelColors,
            ) {
                Text(
                    text = cancelText ?: stringResource(R.string.action_cancel),
                    kind = CouiTextKind.Button,
                    color = if (cancelEnabled) cancelColors.content else cancelColors.disabledContent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        val confirmColors = if (destructive) {
            CouiButtonDefaults.primaryColors(EtaTheme.colors.error)
        } else {
            CouiButtonDefaults.primaryColors()
        }
        EtaButton(
            modifier = Modifier.weight(1f),
            onClick = onConfirm,
            enabled = confirmEnabled,
            style = CouiButtonStyle.Primary,
            colors = confirmColors,
        ) {
            Text(
                text = confirmText,
                kind = CouiTextKind.Button,
                color = if (confirmEnabled) confirmColors.content else confirmColors.disabledContent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
