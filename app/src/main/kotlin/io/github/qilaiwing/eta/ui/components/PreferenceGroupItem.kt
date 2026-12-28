package io.github.qilaiwing.eta.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.dp
import com.itos.coui.layout.CouiPageDefaults
import io.github.qilaiwing.eta.ui.coui.rememberEtaPageColors

/**
 * 列表分组连续卡片容器：使用 COUI 页面 token（16dp 横向边距、24dp 圆角、Group 卡片色），
 * 仅首尾绘制圆角，保持懒加载条目独立参与重组。单项时使用 COUI 原生连续曲率形状；
 * 首/末项因 CouiShape 不支持分角，使用同半径 RoundedCornerShape。
 */
@Composable
internal fun PreferenceGroupItem(
    isFirst: Boolean,
    isLast: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val radius = CouiPageDefaults.shape.radius
    val shape = when {
        isFirst && isLast -> CouiPageDefaults.shape
        isFirst -> RoundedCornerShape(topStart = radius, topEnd = radius)
        isLast -> RoundedCornerShape(bottomStart = radius, bottomEnd = radius)
        else -> RectangleShape
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = CouiPageDefaults.horizontalMargin)
            .padding(bottom = if (isLast) 12.dp else 0.dp)
            .clip(shape)
            .background(rememberEtaPageColors().card),
    ) {
        content()
    }
}
