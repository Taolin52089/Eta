package io.github.qilaiwing.eta.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.qilaiwing.eta.ui.coui.EtaText
import io.github.qilaiwing.eta.ui.coui.EtaTheme

@Composable
fun FooterHint(
    text: String,
    modifier: Modifier = Modifier,
) {
    EtaText(
        text = text,
        style = EtaTheme.textStyles.body2,
        color = EtaTheme.colors.onSurfaceVariantSummary,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 12.dp),
    )
}
