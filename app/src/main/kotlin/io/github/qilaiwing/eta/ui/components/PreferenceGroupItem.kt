package io.github.qilaiwing.eta.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.qilaiwing.eta.ui.coui.EtaTheme
import io.github.qilaiwing.eta.ui.coui.etaSurface

/** 列表分组连续卡片容器：仅首尾绘制连续圆角，保持懒加载条目独立参与重组。 */
@Composable
internal fun PreferenceGroupItem(
    isFirst: Boolean,
    isLast: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val colors = EtaTheme.colors
    val radius = 16.dp
    val surface = if (isFirst || isLast) {
        Modifier.etaSurface(
            color = colors.surfaceContainer,
            topStart = if (isFirst) radius else 0.dp,
            topEnd = if (isFirst) radius else 0.dp,
            bottomStart = if (isLast) radius else 0.dp,
            bottomEnd = if (isLast) radius else 0.dp,
        )
    } else {
        Modifier.background(colors.surfaceContainer)
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(bottom = if (isLast) 12.dp else 0.dp)
            .then(surface),
    ) {
        content()
    }
}
