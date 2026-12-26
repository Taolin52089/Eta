package io.github.qilaiwing.eta.ui.screens.skills

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.itos.coui.layout.Item
import com.itos.coui.text.CouiTextKind
import com.itos.coui.theme.CouiTheme
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.ui.components.ItemDescriptionDialog
import io.github.qilaiwing.eta.ui.coui.EtaCouiText
import io.github.qilaiwing.eta.ui.coui.EtaItemTitle
import io.github.qilaiwing.eta.ui.coui.EtaSwitch
import io.github.qilaiwing.eta.ui.coui.EtaTheme
import io.github.qilaiwing.eta.ui.model.SkillItemUi

/**
 * 技能行：点击行弹出说明（不切换开关），开关仅由行尾 [EtaSwitch] 控制；
 * 用户技能的删除入口放在说明弹窗内（[onDelete] 非空时展示），内置技能不展示删除。
 */
@Composable
internal fun SkillSwitchRow(
    skill: SkillItemUi,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    var showDescription by remember(skill.id) { mutableStateOf(false) }
    val description = skill.description.ifBlank { stringResource(R.string.skills_no_description) }
    val dark = CouiTheme.isDark
    val colors = EtaTheme.colors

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
            EtaSwitch(
                checked = skill.enabled,
                onCheckedChange = { target -> if (enabled) onToggle(target) },
                enabled = enabled,
                dark = dark,
            )
        },
        onClick = { showDescription = true },
        // 即使操作进行中（开关与删除暂禁用），仍允许点开说明。
        enabled = true,
        dark = dark,
    )
    ItemDescriptionDialog(
        show = showDescription,
        title = skill.name,
        description = description,
        onDismiss = { showDescription = false },
        onDelete = onDelete?.let { delete ->
            {
                showDescription = false
                if (enabled) delete()
            }
        },
        deleteEnabled = enabled,
    )
}
