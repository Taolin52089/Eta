package io.github.qilaiwing.eta.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.ui.coui.EtaIcon
import io.github.qilaiwing.eta.ui.coui.EtaIconSizes
import io.github.qilaiwing.eta.ui.coui.EtaIcons
import io.github.qilaiwing.eta.ui.coui.EtaText
import io.github.qilaiwing.eta.ui.coui.EtaTheme
import io.github.qilaiwing.eta.ui.model.PermissionHealthUiState
import io.github.qilaiwing.eta.ui.model.PermissionStatusUi

@Composable
fun PermissionHealthCard(
    state: PermissionHealthUiState,
    onOpenPermissions: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val issueCount = state.items.count { it.status != PermissionStatusUi.Available }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(EtaTheme.colors.surfaceContainer)
            .clickable(role = Role.Button, onClick = onOpenPermissions)
            .padding(16.dp),
    ) {
        run {
            Row(verticalAlignment = Alignment.CenterVertically) {
                EtaText(
                    text = stringResource(R.string.ui_permission_health_3048bb),
                    modifier = Modifier.weight(1f),
                    style = EtaTheme.textStyles.headline1,
                    color = EtaTheme.colors.onSurfaceContainer,
                )
                EtaText(
                    text = if (issueCount == 0) {
                        stringResource(R.string.permission_health_ok)
                    } else {
                        pluralStringResource(R.plurals.permission_health_issues, issueCount, issueCount)
                    },
                    style = EtaTheme.textStyles.body2,
                    color = if (issueCount == 0) {
                        EtaTheme.colors.onSurfaceVariantActions
                    } else {
                        StatusWarning
                    },
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            state.items.take(3).forEach { item ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PermissionStatusIcon(item.status)
                    EtaText(
                        text = item.title,
                        modifier = Modifier.weight(1f),
                        style = EtaTheme.textStyles.body2,
                        color = EtaTheme.colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    EtaText(
                        text = statusLabel(item.status),
                        style = EtaTheme.textStyles.footnote1,
                        color = EtaTheme.colors.onSurfaceVariantActions,
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun PermissionStatusIcon(status: PermissionStatusUi) {
    val tint = when (status) {
        PermissionStatusUi.Available -> StatusSuccess
        PermissionStatusUi.Warning -> StatusWarning
        PermissionStatusUi.Missing,
        PermissionStatusUi.Disabled -> EtaTheme.colors.onSurfaceVariantActions
    }
    when (status) {
        PermissionStatusUi.Available -> EtaIcon(
            imageVector = EtaIcons.Ok,
            contentDescription = null,
            modifier = Modifier.size(EtaIconSizes.Meta),
            tint = tint,
        )
        PermissionStatusUi.Warning -> EtaIcon(
            imageVector = EtaIcons.Error2,
            contentDescription = null,
            modifier = Modifier.size(EtaIconSizes.Meta),
            tint = tint,
        )
        PermissionStatusUi.Missing,
        PermissionStatusUi.Disabled -> EtaIcon(
            imageVector = EtaIcons.Close1,
            contentDescription = null,
            modifier = Modifier.size(EtaIconSizes.Meta),
            tint = tint,
        )
    }
}

@Composable
private fun statusLabel(status: PermissionStatusUi): String = stringResource(when (status) {
    PermissionStatusUi.Available -> R.string.permission_status_ok
    PermissionStatusUi.Missing -> R.string.permission_status_missing
    PermissionStatusUi.Warning -> R.string.permission_status_warning
    PermissionStatusUi.Disabled -> R.string.permission_status_disabled
})
