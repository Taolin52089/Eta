package io.github.qilaiwing.eta.ui.screens.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.itos.coui.layout.Item
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.tool.AgentToolCapabilities
import io.github.qilaiwing.eta.agent.tool.RootRequirement
import io.github.qilaiwing.eta.ui.components.ItemDescriptionDialog
import io.github.qilaiwing.eta.ui.coui.EtaIcon
import io.github.qilaiwing.eta.ui.coui.EtaIconSizes
import io.github.qilaiwing.eta.ui.coui.EtaIcons
import io.github.qilaiwing.eta.ui.coui.EtaCouiText
import io.github.qilaiwing.eta.ui.coui.EtaItemTitle
import io.github.qilaiwing.eta.ui.coui.EtaSwitch
import io.github.qilaiwing.eta.ui.coui.EtaTheme
import io.github.qilaiwing.eta.ui.model.AgentToolsAction
import io.github.qilaiwing.eta.ui.model.ToolItemUi
import io.github.qilaiwing.eta.ui.model.actualToolName
import io.github.qilaiwing.eta.ui.model.toolCardAction
import io.github.qilaiwing.eta.ui.model.toolCardRequirement

@Composable
internal fun ToolSwitchRow(
    tool: ToolItemUi,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    rootGranted: Boolean,
    capabilities: AgentToolCapabilities,
    onAction: (AgentToolsAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showDescription by remember(tool.id) { mutableStateOf(false) }
    val description = if (!rootGranted && tool.id == "terminal") {
        stringResource(R.string.capability_terminal_ordinary_summary)
    } else {
        tool.summary
    }
    val requirementText = toolRequirementText(tool.id, rootGranted, capabilities)
    val fullDescription = listOfNotNull(description, requirementText).joinToString("\n\n")
    val action = toolCardAction(tool.id, capabilities)
    val actionLabel = when (action) {
        AgentToolsAction.OpenWebToolsSettings -> stringResource(R.string.web_tools_configure_action)
        AgentToolsAction.OpenImageGenSettings -> stringResource(R.string.image_gen_configure_action)
        AgentToolsAction.OpenBrowser -> stringResource(R.string.action_open_browser)
        AgentToolsAction.OpenPermissions -> stringResource(R.string.tools_manage_permissions)
        AgentToolsAction.OpenEnhancements -> null
        else -> null
    }
    val dark = CouiTheme.isDark
    val colors = EtaTheme.colors
    Item(
        modifier = modifier,
        title = {
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    EtaItemTitle(
                        text = tool.title,
                    )
                    if (requirementText != null) {
                        Box(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .clip(RoundedCornerShape(6.dp))
                                .background(colors.onSurface.copy(alpha = 0.06f))
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = requirementText,
                                kind = CouiTextKind.ItemSummary,
                                color = colors.onSurfaceVariantSummary,
                                maxLines = 1,
                                modifier = Modifier.basicMarquee(),
                            )
                        }
                    }
                }
                EtaCouiText(
                    text = description,
                    kind = CouiTextKind.ItemSummary,
                    color = colors.onSurfaceVariantSummary,
                    maxLines = 2,
                    softWrap = true,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
                if (action != null && actionLabel != null) {
                    Row(
                        modifier = Modifier
                            .padding(top = 4.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(role = Role.Button) { onAction(action) }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            text = actionLabel,
                            kind = CouiTextKind.ItemValue,
                            color = colors.primary,
                            maxLines = 1,
                        )
                        EtaIcon(
                            imageVector = EtaIcons.ChevronForward,
                            contentDescription = null,
                            modifier = Modifier.size(EtaIconSizes.Meta),
                            tint = colors.primary,
                        )
                    }
                }
            }
        },
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button) { showDescription = true },
                    contentAlignment = Alignment.Center,
                ) {
                    EtaIcon(
                        imageVector = EtaIcons.Info,
                        contentDescription = stringResource(R.string.ui_description_named, tool.title),
                        modifier = Modifier.size(EtaIconSizes.Inline),
                        tint = colors.onSurfaceVariantActions,
                    )
                }
                Spacer(Modifier.width(4.dp))
                EtaSwitch(
                    checked = checked,
                    onCheckedChange = onCheckedChange,
                    dark = dark,
                )
            }
        },
        onClick = { onCheckedChange(!checked) },
        dark = dark,
    )

    ItemDescriptionDialog(
        show = showDescription,
        title = tool.title,
        description = fullDescription,
        onDismiss = { showDescription = false },
    )
}

@Composable
private fun toolRequirementText(id: String, rootGranted: Boolean, capabilities: AgentToolCapabilities): String? {
    val requirement = toolCardRequirement(id)
    val unavailableCode = capabilities.unavailableCode(actualToolName(id))
    return when {
        !rootGranted && requirement.rootRequirement == RootRequirement.REQUIRED -> stringResource(R.string.capability_root_required)
        !capabilities.accessibilityAvailable && requirement.accessibility -> stringResource(R.string.capability_accessibility_required)
        unavailableCode == "NOTIFICATION_ACCESS_REQUIRED" -> stringResource(R.string.capability_notification_access_required)
        unavailableCode == "APP_USAGE_ACCESS_REQUIRED" -> stringResource(R.string.capability_usage_access_required)
        unavailableCode == "LOCATION_PERMISSION_REQUIRED" -> stringResource(R.string.capability_location_access_required)
        requirement.colorOs -> stringResource(R.string.capability_coloros_required)
        !rootGranted && requirement.rootRequirement == RootRequirement.PARTIAL -> stringResource(R.string.capability_root_partial)
        else -> null
    }
}
