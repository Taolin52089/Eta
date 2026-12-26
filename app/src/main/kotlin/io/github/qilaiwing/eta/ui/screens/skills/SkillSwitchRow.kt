package io.github.qilaiwing.eta.ui.screens.skills

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
import io.github.qilaiwing.eta.ui.components.ItemDescriptionDialog
import io.github.qilaiwing.eta.ui.coui.EtaAnchoredMenu
import io.github.qilaiwing.eta.ui.coui.EtaIcon
import io.github.qilaiwing.eta.ui.coui.EtaIconButton
import io.github.qilaiwing.eta.ui.coui.EtaIconSizes
import io.github.qilaiwing.eta.ui.coui.EtaIcons
import io.github.qilaiwing.eta.ui.coui.EtaCouiText
import io.github.qilaiwing.eta.ui.coui.EtaItemTitle
import io.github.qilaiwing.eta.ui.coui.EtaMenuItem
import io.github.qilaiwing.eta.ui.coui.EtaSwitch
import io.github.qilaiwing.eta.ui.coui.EtaTheme
import io.github.qilaiwing.eta.ui.model.SkillItemUi

@Composable
internal fun SkillSwitchRow(
    skill: SkillItemUi,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    var showDescription by remember(skill.id) { mutableStateOf(false) }
    val description = skill.description.ifBlank { stringResource(R.string.skills_no_description) }
    var showMenu by remember { mutableStateOf(false) }
    val dark = CouiTheme.isDark
    val colors = EtaTheme.colors
    val viewDescriptionText = stringResource(R.string.ui_view_description)
    val deleteText = stringResource(R.string.ui_delete_3755f5)
    val menuItems = remember(description, enabled, onDelete, viewDescriptionText, deleteText) {
        buildList {
            add(
                EtaMenuItem(
                    value = SkillMenuAction.ViewDescription,
                    text = viewDescriptionText,
                    icon = EtaIcons.Info,
                ),
            )
            if (onDelete != null) {
                add(
                    EtaMenuItem(
                        value = SkillMenuAction.Delete,
                        text = deleteText,
                        icon = EtaIcons.Delete,
                        enabled = enabled,
                        dividerBefore = true,
                        contentColor = colors.error,
                    ),
                )
            }
        }
    }

    EtaAnchoredMenu(
        expanded = showMenu,
        onExpandedChange = { showMenu = it },
        items = menuItems,
        onItemClick = { item ->
            showMenu = false
            when (item.value) {
                SkillMenuAction.ViewDescription -> showDescription = true
                SkillMenuAction.Delete -> if (enabled) onDelete?.invoke()
            }
        },
    ) { openMenu ->
        Item(
            title = {
                Column {
                    EtaItemTitle(text = skill.name, enabled = enabled)
                    EtaCouiText(
                        text = description,
                        kind = CouiTextKind.ItemSummary,
                        color = if (enabled) colors.onSurfaceVariantSummary else colors.disabledOnSurface,
                        maxLines = 2,
                        softWrap = true,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            },
            trailing = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    EtaIconButton(
                        onClick = openMenu,
                        enabled = enabled,
                        minWidth = 40.dp,
                        minHeight = 40.dp,
                    ) {
                        EtaIcon(
                            imageVector = EtaIcons.More,
                            contentDescription = stringResource(R.string.skills_more_named, skill.name),
                            modifier = Modifier.size(EtaIconSizes.ListAction),
                            tint = if (enabled) colors.onSurfaceVariantActions else colors.disabledOnSurface,
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    EtaSwitch(
                        checked = skill.enabled,
                        onCheckedChange = onToggle,
                        enabled = enabled,
                        dark = dark,
                    )
                }
            },
            onClick = { if (enabled) onToggle(!skill.enabled) },
            enabled = enabled,
            dark = dark,
        )
    }
    ItemDescriptionDialog(
        show = showDescription,
        title = skill.name,
        description = description,
        onDismiss = { showDescription = false },
    )
}

private enum class SkillMenuAction {
    ViewDescription,
    Delete,
}
