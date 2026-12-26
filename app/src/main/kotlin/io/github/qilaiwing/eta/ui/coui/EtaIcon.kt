package io.github.qilaiwing.eta.ui.coui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.itos.coui.icon.Icon as CouiIcon
import com.itos.coui.theme.CouiTheme

/**
 * Eta 图标包装：统一走 COUI 的 `Icon`（`com.itos.coui.icon.Icon`），
 * 默认着色取当前 COUI 内容色（随 COUI 组件内容槽与 Eta 主题同步）。
 *
 * 图标来源统一从 [EtaIcons] 或 `CouiIcons`（COUI 专属系统图标）获取。
 * 未传 `size` 时沿用 COUI `Icon` 的 24dp 默认尺寸（对应 [EtaIconSizes.Standard]）；
 * 需要其他语义档位时通过 `modifier = Modifier.size(EtaIconSizes.*)` 指定，不要为单个图标补偿尺寸。
 */
@Composable
fun EtaIcon(
    imageVector: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = CouiTheme.contentColor,
) {
    CouiIcon(
        modifier = modifier,
        imageVector = imageVector,
        contentDescription = contentDescription,
        tint = tint,
    )
}
