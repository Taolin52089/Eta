package io.github.qilaiwing.eta.ui.screens.permissions

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.ui.components.ScaffoldPage
import io.github.qilaiwing.eta.ui.components.color
import io.github.qilaiwing.eta.ui.components.label
import io.github.qilaiwing.eta.ui.coui.EtaDivider
import io.github.qilaiwing.eta.ui.coui.EtaNavItem
import io.github.qilaiwing.eta.ui.coui.EtaSettingsGroup
import io.github.qilaiwing.eta.ui.model.PermissionGroupUi
import io.github.qilaiwing.eta.ui.model.PermissionHealthAction
import io.github.qilaiwing.eta.ui.model.PermissionHealthItemUi
import io.github.qilaiwing.eta.ui.model.PermissionHealthUiState

@Composable
fun PermissionHealthScreen(
    state: PermissionHealthUiState,
    onAction: (PermissionHealthAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    ScaffoldPage(
        title = stringResource(R.string.ui_permission_health_3048bb),
        onBack = { onAction(PermissionHealthAction.NavigateBack) },
        modifier = modifier,
    ) {
        PermissionGroupUi.entries.forEach { group ->
            val groupItems = state.items.filter { it.group == group }
            if (groupItems.isNotEmpty()) {
                item(key = "group_${group.name}") {
                    EtaSettingsGroup(title = stringResource(group.titleRes())) {
                        groupItems.forEachIndexed { index, item ->
                            if (index > 0) {
                                EtaDivider()
                            }
                            PermissionItemRow(
                                item = item,
                                onActionClick = { onAction(PermissionHealthAction.OpenItemAction(item.id)) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionItemRow(
    item: PermissionHealthItemUi,
    onActionClick: () -> Unit,
) {
    EtaNavItem(
        title = item.title,
        summary = item.summary.takeIf { it.isNotBlank() },
        onClick = onActionClick,
        value = item.status.label(),
        valueColor = item.status.color(),
    )
}

@StringRes
private fun PermissionGroupUi.titleRes(): Int = when (this) {
    PermissionGroupUi.Core -> R.string.permissions_group_core
    PermissionGroupUi.Data -> R.string.permissions_group_data
    PermissionGroupUi.Advanced -> R.string.permissions_group_advanced
}
