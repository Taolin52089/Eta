package io.github.qilaiwing.eta.ui.coui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * EtaIcons 的统一显示尺寸 token（纯数值，不依赖 Composable 上下文）。
 *
 * 图标矢量的光学主体已统一到 24×24 viewport 的约 16–19.5 单位，因此调用方不再需要为不同
 * 图标单独补偿尺寸；按语义场景选用以下五档即可：
 *
 * - [Meta]：元数据、徽标、紧凑标签，16dp（不建议低于 14dp）；
 * - [Inline]：正文/卡片行内状态与操作，18dp；
 * - [ListAction]：列表项尾部动作、输入框尾随图标、紧凑工具栏，20dp；
 * - [Standard]：顶栏、对话框、导航与默认图标尺寸，24dp；
 * - [Emphasis]：空状态、媒体播放主按钮、强调卡片，28dp。
 */
object EtaIconSizes {
    val Meta: Dp = 16.dp
    val Inline: Dp = 18.dp
    val ListAction: Dp = 20.dp
    val Standard: Dp = 24.dp
    val Emphasis: Dp = 28.dp
}
