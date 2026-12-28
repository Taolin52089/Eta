package io.github.qilaiwing.eta.ui.coui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.itos.coui.shape.CouiShape

/**
 * COUI 原生视觉的连续圆角修饰符，替代旧 Miuix `squircle*` 扩展。
 * 统一半径默认使用 COUI `CouiShape` 连续曲率，与 Group/Menu 圆角同族；
 * 四角分别设置的过载因 CouiShape 不支持分角，保持 `RoundedCornerShape`。
 */
fun Modifier.etaSurface(
    color: Color,
    cornerRadius: Dp = 12.dp,
    shape: Shape = CouiShape(cornerRadius),
): Modifier = clip(shape).background(color, shape)

fun Modifier.etaSurface(
    color: Color,
    topStart: Dp,
    topEnd: Dp,
    bottomStart: Dp,
    bottomEnd: Dp,
): Modifier {
    val shape = RoundedCornerShape(
        topStart = topStart,
        topEnd = topEnd,
        bottomEnd = bottomEnd,
        bottomStart = bottomStart,
    )
    return clip(shape).background(color, shape)
}

fun Modifier.etaBackground(
    color: Color,
    cornerRadius: Dp = 12.dp,
    shape: Shape = CouiShape(cornerRadius),
): Modifier = background(color, shape)

fun Modifier.etaBorder(
    width: Dp,
    color: Color,
    cornerRadius: Dp = 12.dp,
    shape: Shape = CouiShape(cornerRadius),
): Modifier = border(width, color, shape)

fun Modifier.etaClip(
    cornerRadius: Dp = 12.dp,
    shape: Shape = CouiShape(cornerRadius),
): Modifier = clip(shape)

/** 列表/卡片内部分隔线：替代旧 HorizontalDivider，使用 Eta 分隔线语义色。 */
@Composable
fun EtaHorizontalDivider(
    modifier: Modifier = Modifier,
    thickness: Dp = 0.5.dp,
    color: Color = EtaTheme.colors.dividerLine,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(thickness)
            .background(color),
    )
}
