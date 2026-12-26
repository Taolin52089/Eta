package io.github.qilaiwing.eta.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.ui.coui.EtaIcon
import io.github.qilaiwing.eta.ui.coui.EtaIconSizes
import io.github.qilaiwing.eta.ui.coui.EtaIcons
import io.github.qilaiwing.eta.ui.coui.EtaLoadingIndicator
import io.github.qilaiwing.eta.ui.coui.EtaText
import io.github.qilaiwing.eta.ui.coui.EtaTextButton
import io.github.qilaiwing.eta.ui.coui.EtaTheme
import io.github.qilaiwing.eta.ui.model.ActiveRunSummaryUi
import io.github.qilaiwing.eta.ui.model.RunStatusUi

@Composable
fun AgentStatusCard(
    activeRun: ActiveRunSummaryUi,
    onOpenRun: () -> Unit,
    onStopRun: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(EtaTheme.colors.surfaceContainer)
            .clickable(role = Role.Button, onClick = onOpenRun)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusIndicator(status = activeRun.status)
            Spacer(modifier = Modifier.width(10.dp))
            EtaText(
                text = activeRun.title,
                modifier = Modifier.weight(1f),
                style = EtaTheme.textStyles.headline1,
                color = EtaTheme.colors.onSurfaceContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        EtaText(
            text = activeRun.currentStep,
            style = EtaTheme.textStyles.body2,
            color = EtaTheme.colors.onSurfaceVariantSummary,
        )
        Spacer(modifier = Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            EtaText(
                text = activeRun.elapsedLabel,
                modifier = Modifier.weight(1f),
                style = EtaTheme.textStyles.footnote1,
                color = EtaTheme.colors.onSurfaceVariantActions,
            )
            if (activeRun.status == RunStatusUi.Running) {
                EtaTextButton(
                    text = stringResource(R.string.ui_stop_a17f70),
                    onClick = onStopRun,
                )
            }
        }
    }
}

@Composable
private fun StatusIndicator(status: RunStatusUi) {
    when (status) {
        RunStatusUi.Running -> EtaLoadingIndicator(
            size = 18.dp,
            color = EtaTheme.colors.primary,
        )
        RunStatusUi.Success -> EtaIcon(
            imageVector = EtaIcons.Ok,
            contentDescription = null,
            modifier = Modifier.size(EtaIconSizes.Inline),
            tint = StatusSuccess,
        )
        RunStatusUi.Failed -> EtaIcon(
            imageVector = EtaIcons.Close1,
            contentDescription = null,
            modifier = Modifier.size(EtaIconSizes.Inline),
            tint = StatusError,
        )
        RunStatusUi.Cancelled -> EtaIcon(
            imageVector = EtaIcons.More,
            contentDescription = null,
            modifier = Modifier.size(EtaIconSizes.Inline),
            tint = EtaTheme.colors.onSurfaceVariantActions,
        )
    }
}
