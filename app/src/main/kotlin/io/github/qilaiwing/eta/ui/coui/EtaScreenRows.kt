package io.github.qilaiwing.eta.ui.coui

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text

/** COUI 分组标题：用于独立于 Group 之外的区块标题（替代旧 SmallTitle）。 */
@Composable
fun EtaSectionTitle(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        modifier = modifier.padding(horizontal = 28.dp, vertical = 8.dp),
        text = text,
        kind = CouiTextKind.GroupTitle,
        color = EtaTheme.colors.onSurfaceVariantSummary,
        textAlign = TextAlign.Start,
    )
}
